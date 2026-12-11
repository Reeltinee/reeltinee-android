package io.github.reeltinee.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.DeviceProfile
import io.github.reeltinee.app.api.Me
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.api.ServerCompat
import io.github.reeltinee.app.api.TokenStore
import io.github.reeltinee.app.playback.Profiles
import io.github.reeltinee.app.playback.WatchNext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

enum class Phase { NoServer, SignedOut, SignedIn }

/**
 * Whether choosing [chosen] (already normalized) keeps the sign-in on [current]: it's the same
 * server, however it was typed. Change server leaves the phase at NoServer, so the phase is no
 * guide to whether the viewer is still signed in there.
 */
internal fun keepsSignIn(current: String, chosen: String): Boolean =
    current.isNotEmpty() && ServerCompat.normalize(current) == chosen

enum class ThemeChoice(val label: String) { MidCentury("Mid-Century Modern"), Sunset("Sunset Matinee") }

/** A screen of the people flow, over whatever is showing. */
sealed interface PeopleStep {
    /** The side panel from the top bar's Switch person. */
    data object Panel : PeopleStep
    /** A person's PIN before switching to them; [client] is theirs. */
    data class Pin(val person: Person, val client: ReeltineeClient) : PeopleStep
    /** Pairing another person's account to this TV. */
    data object Add : PeopleStep
}

/** A pairing in progress: its own client, whose token goes to the person once approved. */
class Pairing(val client: ReeltineeClient, internal val tokens: TokenStore)

/**
 * Which Reeltinee server the app talks to, who on this TV is signed in there, and who's
 * watching. The app has no built-in server: on first run the viewer types their own.
 * Each person keeps their own refresh token; the client sends only the current person's.
 */
class Session(private val context: Context, demo: Demo.Mode?) {
    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val demoMode = demo
    private val baseHttp: OkHttpClient = Demo.http(context, demo)
    private val store: ProfileStore =
        if (demo != null) ProfileStore(KeyValue.Memory(), Sealer.None) else ProfileStore(PrefsKeyValue(context), KeystoreSealer)

    /** The person [client] was made for: it sends only their tokens. */
    // Before init, which sets it.
    private var clientKey: String? = null

    var server by mutableStateOf("")
        private set
    var client by mutableStateOf(ReeltineeClient.forAddress("https://invalid.invalid", TokenStore.Memory(), baseHttp))
        private set
    var phase by mutableStateOf(Phase.NoServer)
        private set

    /** The people on this TV, and the one watching now (null: nobody, so sign-in). */
    var people by mutableStateOf(store.people)
        private set
    var current by mutableStateOf(store.current)
        private set
    var askOnLaunch by mutableStateOf(store.askOnLaunch)
        private set

    /**
     * Set while "Who's watching?" stands in front of Home: the person it opens focused on.
     * Nobody's Home loads behind it.
     */
    var picker by mutableStateOf<String?>(null)
        private set

    /** The people flow's screen over the app, if any. */
    var step by mutableStateOf<PeopleStep?>(null)
        private set

    /** Set when the chosen server is too old (or speaks another API version) for this app. */
    var unsupported by mutableStateOf<String?>(null)
        private set

    var theme by mutableStateOf(
        if (demo?.sunset == true) ThemeChoice.Sunset
        else ThemeChoice.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: ThemeChoice.MidCentury,
    )
        private set

    /** Subtitle brightness over HDR video on this device, in percent (HdrSubtitles). */
    var hdrSubtitleBrightness by mutableStateOf(
        io.github.reeltinee.app.playback.HdrSubtitles.choice(prefs.getInt("hdr_subtitle_brightness", -1).takeIf { it >= 0 }),
    )
        private set

    /** For work that outlives a screen: the last stop of a playback. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val profile: DeviceProfile by lazy { Profiles.from(Profiles.readOrBasic { Profiles.read(context) }) }

    init {
        if (demo != null) {
            if (!demo.noServer) {
                if (demo.signedIn) store.select(store.add(Me("u1", "demo", "Morgan"), "demo-refresh"))
                adopt(Demo.SERVER)
            }
        } else {
            prefs.getString("server", null)?.let(::adopt) ?: store.clear()
            // The device profile reads every codec and the display: done here, off the main
            // thread, it's ready when the first play asks (a read meanwhile waits for it).
            scope.launch(Dispatchers.Default) { profile }
        }
        sync()
        // At launch: straight into Home as the last person, unless the setting asks or they have a PIN.
        picker = LaunchRule.pickerFocus(store.people, store.currentKey, store.askOnLaunch)
        if (phase == Phase.SignedIn) scope.launch { refreshCurrent() }
    }

    private fun sync() {
        people = store.people
        current = store.current
        askOnLaunch = store.askOnLaunch
    }

    private fun newClient(key: String?): ReeltineeClient =
        ReeltineeClient.forAddress(server, key?.let(store::tokens) ?: TokenStore.Memory(), baseHttp, allowAssets = demoMode != null)

    /** [key]'s client: the app's own for the person watching, else one of theirs for a moment. */
    private fun clientFor(key: String?): ReeltineeClient =
        if (key != null && key == clientKey && !client.retired) client else newClient(key)

    private fun adopt(address: String) {
        server = address
        val previous = client
        clientKey = store.currentKey
        client = newClient(clientKey)
        // The old client mustn't send this server's token to its own.
        previous.retire()
        phase = if (store.hasToken(store.currentKey)) Phase.SignedIn else Phase.SignedOut
    }

    /**
     * Makes [key] the person watching ([via]: a client of theirs already signed in, from a PIN
     * check), or nobody. Everything one person's screens held goes: their Home, rows, the
     * Continue watching row on Google TV's home screen. With [lock], "Who's watching?" first.
     */
    private fun become(key: String?, via: ReeltineeClient? = null, lock: Boolean = false) {
        val changed = key != clientKey
        val previous = client
        store.select(key)
        if (changed || via != null) {
            client = via ?: newClient(key)
            clientKey = key
            if (previous !== client) previous.retire()
        }
        if (changed) {
            pendingPlay = null
            scope.launch { WatchNext.clear(context) }
        }
        picker = if (lock) key ?: store.people.firstOrNull()?.key else null
        step = null
        phase = if (store.hasToken(store.currentKey)) Phase.SignedIn else Phase.SignedOut
        sync()
    }

    /** What the server says about the person watching now: their name, kids, PIN. */
    private suspend fun refreshCurrent() {
        val key = store.currentKey ?: return
        val asking = client
        val me = (try { asking.me() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }) ?: return
        if (asking === client) {
            store.update(key, me)
            sync()
        }
    }

    sealed interface Choice {
        data object Chosen : Choice
        data object NotAnAddress : Choice
        data class Refused(val message: String, val unreachable: Boolean = false) : Choice
    }

    /** Switching servers signs out of the old one. The new one is asked for its version first. */
    suspend fun setServer(value: String): Choice {
        val normalized = (if (demoMode != null && value.isNotBlank()) Demo.SERVER else ServerCompat.normalize(value))
            ?: return Choice.NotAnAddress
        // The server already in use (Change server, then the same address): keep its sign-in.
        if (keepsSignIn(server, normalized)) {
            keepServer()
            return Choice.Chosen
        }
        val candidate = ReeltineeClient.forAddress(normalized, TokenStore.Memory(), baseHttp, allowAssets = demoMode != null)
        try {
            ServerCompat.message(candidate.compatibility())?.let { return Choice.Refused(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return Choice.Refused("Couldn't reach $normalized. Check the address and your connection, then try again.", unreachable = true)
        }
        // The old server's sign-ins end there too, not only on this TV.
        signOutEveryone()
        WatchNext.clear(context)
        prefs.edit().putString("server", normalized).apply()
        offeredServer = null
        unsupported = null
        picker = null
        step = null
        adopt(normalized)
        sync()
        return Choice.Chosen
    }

    /** Asks the chosen server whether the app can use it. Being offline is no answer. */
    suspend fun checkServer() {
        if (phase == Phase.NoServer) return
        val asked = server
        val verdict = (try { client.compatibility() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }) ?: return
        if (asked == server) unsupported = ServerCompat.message(verdict)
    }

    /**
     * A server address from a reeltinee.app/connect link, shown filled in on the server screen
     * for the viewer to confirm. Only before a server is chosen: a link never moves a set-up app
     * to another server.
     */
    var offeredServer by mutableStateOf<String?>(null)
        private set

    fun offerServer(origin: String) {
        if (phase == Phase.NoServer) offeredServer = origin
    }

    /** A TV sign-in to approve, from a TV's QR code scanned with this phone (reeltinee.app/pair). */
    var pendingPair by mutableStateOf<PairLink?>(null)

    /** A play asked for from outside the app (Google TV's Continue watching), once signed in. */
    var pendingPlay by mutableStateOf<io.github.reeltinee.app.ui.Play?>(null)

    /** A new pairing, with its own client: nobody's token goes along until it's approved. */
    fun newPairing(): Pairing {
        val tokens = TokenStore.Memory()
        return Pairing(ReeltineeClient.forAddress(server, tokens, baseHttp, allowAssets = demoMode != null), tokens)
    }

    /**
     * A pairing was approved: that account is added to this TV and watching now. An account
     * already on this TV isn't added twice: the TV switches to it, and the new sign-in ends.
     */
    suspend fun paired(pairing: Pairing, user: Me) {
        val me = try { pairing.client.me() } catch (e: CancellationException) { throw e } catch (_: Exception) { user }
        val existing = store.byId(me.id)
        if (existing != null) {
            pairing.client.signOut()
            pairing.client.retire()
            store.update(existing.key, me)
            become(existing.key)
            return
        }
        val token = pairing.tokens.read() ?: return
        pairing.client.retire()
        become(store.add(me, token))
    }

    fun openPanel() {
        step = PeopleStep.Panel
    }

    fun addPerson() {
        step = PeopleStep.Add
    }

    /** Back out of the people flow's screen; a PIN check's client is let go. */
    fun closeStep() {
        (step as? PeopleStep.Pin)?.client?.let { if (it !== client) it.retire() }
        step = null
    }

    /**
     * Someone picked [key] (the panel, or "Who's watching?"). A kids profile goes straight in;
     * anyone with a PIN is asked for it first, whoever is watching now, kids included. The
     * server is asked whether they have one now (it may have been set elsewhere).
     */
    suspend fun choose(key: String) {
        if (key == store.currentKey && picker == null) {
            step = null
            return
        }
        val person = store.find(key) ?: return
        val theirs = clientFor(key)
        val me = try {
            theirs.me()
        } catch (e: CancellationException) {
            throw e
        } catch (_: ClientError.SignedOut) {
            // Their sign-in ended (revoked, or unused for 30 days): they're added again with their phone.
            if (theirs !== client) theirs.retire()
            forget(key)
            return
        } catch (_: Exception) {
            null
        }
        if (me != null) store.update(key, me)
        sync()
        val now = store.find(key) ?: person
        if (now.kids || !now.pinSet) {
            become(key, via = theirs)
        } else {
            step = PeopleStep.Pin(now, theirs)
        }
    }

    /** Checks the PIN on the keypad; right, the TV switches to that person. */
    suspend fun enterPin(target: PeopleStep.Pin, pin: String): PinOutcome {
        val outcome = PinOutcome.from(
            try { target.client.verifyPin(pin); null } catch (e: CancellationException) { throw e } catch (e: Exception) { e },
        )
        when (outcome) {
            PinOutcome.Ok -> become(target.person.key, via = target.client)
            PinOutcome.SignedOut -> forget(target.person.key, keepStep = true)
            else -> {}
        }
        return outcome
    }

    fun chooseAskOnLaunch(on: Boolean) {
        store.setAskOnLaunch(on)
        sync()
    }

    /** The PIN of the person watching now: checked, then set or (null) turned off. */
    suspend fun checkPin(pin: String): PinOutcome =
        PinOutcome.from(try { client.verifyPin(pin); null } catch (e: CancellationException) { throw e } catch (e: Exception) { e })

    suspend fun changePin(pin: String?, currentPin: String?): PinOutcome {
        val key = store.currentKey ?: return PinOutcome.SignedOut
        val outcome = PinOutcome.from(
            try { client.setPin(pin, currentPin); null } catch (e: CancellationException) { throw e } catch (e: Exception) { e },
        )
        if (outcome == PinOutcome.Ok) {
            store.setPinSet(key, pin != null)
            sync()
            refreshCurrent()
        }
        return outcome
    }

    /** Removes [key] from this TV: their sign-in here ends. The person watching: on to another, or sign-in. */
    suspend fun remove(key: String) {
        val theirs = clientFor(key)
        theirs.signOut()
        if (theirs !== client) theirs.retire()
        forget(key)
    }

    /** [key] is gone from this TV (removed, or their sign-in ended). */
    private fun forget(key: String, keepStep: Boolean = false) {
        val wasCurrent = key == store.currentKey
        val wasPicking = picker != null
        store.remove(key)
        if (!wasCurrent) {
            if (wasPicking && store.people.none { it.key == picker }) picker = store.people.firstOrNull()?.key
            if (!keepStep) step = null
            sync()
            return
        }
        val next = store.people.firstOrNull { it.token != null }
        when {
            next == null -> become(null)
            // Someone with a PIN isn't walked into: "Who's watching?" instead.
            wasPicking || (next.pinSet && !next.kids) -> become(next.key, lock = true)
            else -> become(next.key)
        }
        if (keepStep) step = null
    }

    /** A call answered "signed out": the person watching's refresh token was revoked or lapsed. */
    fun lostSession() {
        if (phase != Phase.SignedIn) return
        // A late answer to a client let go at a switch: the person watching now is still signed in.
        if (client.hasRefreshToken) return
        store.currentKey?.let { forget(it) } ?: run { phase = Phase.SignedOut }
    }

    /** Sign out: everyone on this TV, not only the person watching. */
    suspend fun signOut() {
        signOutEveryone()
        WatchNext.clear(context)
        become(null)
    }

    private suspend fun signOutEveryone() {
        for (p in store.people) {
            val theirs = clientFor(p.key)
            theirs.signOut()
            if (theirs !== client) theirs.retire()
        }
        store.clear()
    }

    fun changeServer() {
        phase = Phase.NoServer
    }

    /** Back from "Use another server" without choosing one: where the TV was. */
    fun keepServer() {
        if (server.isNotEmpty()) phase = if (store.hasToken(store.currentKey)) Phase.SignedIn else Phase.SignedOut
    }

    fun chooseTheme(choice: ThemeChoice) {
        theme = choice
        prefs.edit().putString("theme", choice.name).apply()
    }

    fun chooseHdrSubtitleBrightness(percent: Int) {
        if (percent !in io.github.reeltinee.app.playback.HdrSubtitles.CHOICES) return
        hdrSubtitleBrightness = percent
        prefs.edit().putInt("hdr_subtitle_brightness", percent).apply()
    }

    val deviceName: String
        get() = android.provider.Settings.Global.getString(context.contentResolver, "device_name")
            ?: android.os.Build.MODEL ?: "Android TV"
}
