package io.github.reeltinee.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.DeviceProfile
import io.github.reeltinee.app.api.Me
import io.github.reeltinee.app.api.ProfileList
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.api.ServerCompat
import io.github.reeltinee.app.api.TokenStore
import io.github.reeltinee.app.playback.Profiles
import io.github.reeltinee.app.playback.WatchNext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

enum class Phase { NoServer, SignedOut, SignedIn }

/**
 * Whether choosing [chosen] (already normalized) keeps the sign-in on [current]: it's the same
 * server, however it was typed. Change server leaves the phase at NoServer, so the phase is no
 * guide to whether the viewer is still signed in there.
 */
internal fun keepsSignIn(current: String, chosen: String): Boolean =
    current.isNotEmpty() && ServerCompat.normalize(current) == chosen

enum class ThemeChoice(val label: String) {
    ColorTiles("Color Tiles"),
    MidCentury("Mid-Century Modern"),
    Sunset("Sunset Matinee"),
}

/**
 * Resolves the active theme from stored preferences: someone who explicitly chose a palette keeps
 * it; anyone who never chose gets Color Tiles.
 */
internal fun resolveTheme(saved: String?, demoSunset: Boolean = false): ThemeChoice = when {
    demoSunset -> ThemeChoice.Sunset
    else -> ThemeChoice.entries.firstOrNull { it.name == saved } ?: ThemeChoice.ColorTiles
}

/** A screen of the people flow, over whatever is showing. */
sealed interface PeopleStep {
    /** The side panel from the top bar's Switch person. */
    data object Panel : PeopleStep
    /** A person's PIN before switching to them; [client] is theirs. */
    data class Pin(val person: Person, val client: ReeltineeClient) : PeopleStep
    /** Pairing another person's account to this TV. */
    data object Add : PeopleStep
    /** On a Kids profile: a grown-up picks themself to open the kids lock for [why]. */
    data class Gate(val why: Unlock) : PeopleStep
    /** That grown-up's own PIN; [client] is theirs. */
    data class GatePin(val why: Unlock, val person: Person, val client: ReeltineeClient) : PeopleStep
    /** No grown-up on this TV has a PIN yet: this one chooses one, twice. */
    data class GateSetPin(val why: Unlock, val person: Person, val client: ReeltineeClient) : PeopleStep
    /** With household profiles: any grown-up's PIN on one keypad, checked by the server, opens [why]. */
    data class GrownUpPin(val why: Unlock) : PeopleStep
}

/** What a grown-up's PIN opens on a Kids profile. */
sealed interface Unlock {
    data object Settings : Unlock
    data object Add : Unlock
    /** Leaving the Kids profile for [person]; [client] is theirs (with profiles, the app's own). */
    data class Switch(val person: Person, val client: ReeltineeClient) : Unlock
    /** With profiles: signing this TV out from a Kids profile, which the server asks a grown-up's PIN for. */
    data object SignOut : Unlock
    data class ChangeServer(val address: String) : Unlock
}

/** A pairing in progress: its own client, whose token goes to the person once approved. */
class Pairing(val client: ReeltineeClient, internal val tokens: TokenStore, internal val server: String = "") {
    /** Whether this pairing was made with [current], the server in use: a sign-in from another mustn't be kept there. */
    fun belongsTo(current: String): Boolean = server.isNotEmpty() && server == current
}

/** An unknown path means legacy only when neither discovery nor the approval indicated profiles. */
internal suspend fun discoverHousehold(expected: Boolean, lookup: suspend () -> ProfileList): ProfileList? {
    repeat(3) { attempt ->
        try {
            return lookup()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ClientError.SignedOut) {
            // A revoked approval needs a new code. Retrying these credentials cannot help.
            throw e
        } catch (e: ClientError.Server) {
            if (e.status == 404 && (e.code == "profiles_off" || !expected)) return null
        } catch (_: Exception) {
            // A transport failure says nothing about profile support.
        }
        if (attempt < 2) kotlinx.coroutines.delay(1_000L * (attempt + 1))
    }
    throw Session.ProfileLookupFailed()
}

/** A switch owns both the request and adoption of the new client. A second pick is ignored.
 * Signing out or moving to another server must wait and use the client the switch installed. */
internal class SessionChanges {
    private val lock = Mutex()
    val busy: Boolean get() = lock.isLocked

    suspend fun switch(block: suspend () -> PinOutcome): PinOutcome {
        if (!lock.tryLock()) return PinOutcome.Failed("A sign-in change is already in progress.")
        return try {
            withContext(NonCancellable) { block() }
        } finally {
            lock.unlock()
        }
    }

    suspend fun <T> replace(block: suspend () -> T): T = withContext(NonCancellable) {
        lock.withLock { block() }
    }
}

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
    private val changes = SessionChanges()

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
    var askAfterIdle by mutableStateOf(store.askAfterIdle)
        private set

    /**
     * Household profiles (server/docs/profiles.md): this TV holds one household sign-in, [people]
     * are the household's profiles, and switching is the server's. False: today's model, one
     * sign-in per person.
     */
    var household by mutableStateOf(store.isHousehold)
        private set

    var permissions by mutableStateOf<io.github.reeltinee.app.api.Permissions?>(null)
        private set

    private var exempt by mutableStateOf(store.kidsPinExempt)
    /** The household TV's grant: "kids" lists only kids profiles. */
    var grant by mutableStateOf(store.grant)
        private set

    /**
     * The server lists the `profiles` capability. A TV still holding one sign-in per person then
     * offers to pair once more for the household.
     */
    var profilesOn by mutableStateOf(prefs.getBoolean("profiles_on", false))
        private set

    /** Something to tell the viewer after a switch that didn't happen (offline, refused). */
    var notice by mutableStateOf<String?>(null)

    /** Settings opened with a grown-up's PIN on a Kids profile: open until the viewer leaves Settings. */
    var settingsUnlocked by mutableStateOf(false)
        private set

    /** Settings to open once a grown-up's PIN let them in; the app takes it and clears it. */
    var pendingSettings by mutableStateOf(false)

    /** Whether the kids lock holds now: a Kids profile watching, a grown-up on this TV. */
    val locked: Boolean get() = if (household) HouseholdLock.locked(current, exempt) else KidsLock.locked(people, current)

    /**
     * A Kids profile here and no grown-up with a PIN: the lock can't open until one sets it. With
     * profiles the server never lets that happen (a kids profile needs a grown-up PIN first).
     */
    val needsGrownUpPin: Boolean get() = !household && KidsLock.needsPin(people)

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

    var theme by mutableStateOf(resolveTheme(prefs.getString("theme", null), demo?.sunset == true))
        private set

    /** Subtitle brightness over HDR video on this device, in percent (HdrSubtitles). */
    var hdrSubtitleBrightness by mutableStateOf(
        io.github.reeltinee.app.playback.HdrSubtitles.choice(prefs.getInt("hdr_subtitle_brightness", -1).takeIf { it >= 0 }),
    )
        private set

    val playback = io.github.reeltinee.app.playback.PlaybackOwner()
    /** For work that outlives a screen, including the last stop of a playback. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val profile: DeviceProfile by lazy { Profiles.from(Profiles.readOrBasic { Profiles.read(context) }) }

    init {
        if (demo != null) {
            if (!demo.noServer) {
                val demoHousehold = Demo.household(demo)
                if (demo.signedIn && demoHousehold != null) {
                    store.startHousehold("demo-refresh~${demoHousehold.activeProfileId}", demoHousehold)
                } else if (demo.signedIn) {
                    val morgan = store.add(Me("u1", "demo", "Morgan", pinSet = demo.kids == "pin" || demo.kids == "grownup"), "demo-refresh")
                    // The kids lock's tests: Morgan, a grown-up, and Sam, a Kids profile watching
                    // ("grownup": Morgan watching, with a PIN).
                    val sam = if (demo.kids != null) store.add(Me("u2", "sam", "Sam", kids = true), "demo-refresh-sam") else null
                    store.select(if (demo.kids == "grownup") morgan else sam ?: morgan)
                }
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
        if (phase == Phase.SignedIn) scope.launch {
            refreshCurrent()
            refreshProfiles()
        }
    }

    private fun sync() {
        people = store.people
        current = store.current
        askOnLaunch = store.askOnLaunch
        askAfterIdle = store.askAfterIdle
        household = store.isHousehold
        grant = store.grant
        exempt = store.kidsPinExempt
    }

    private fun noteCapabilities(info: io.github.reeltinee.app.api.ServerInfo) {
        if (info.hasProfiles != profilesOn) {
            profilesOn = info.hasProfiles
            prefs.edit().putBoolean("profiles_on", info.hasProfiles).apply()
        }
    }

    /**
     * With profiles: what the server says about the household's profiles now. A server that
     * turned profiles off again (404 `profiles_off`) gets today's model back: the household's
     * sign-in is its login's one session, so it becomes a one-person list.
     */
    suspend fun refreshProfiles() {
        if (!store.isHousehold || switching) return
        val asking = client
        val list = try {
            asking.profiles()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ClientError.Server) {
            if (e.status == 404 && e.code == "profiles_off" && asking === client) leaveHousehold()
            return
        } catch (_: Exception) {
            return
        }
        if (asking !== client || switching) return
        store.setProfiles(list)
        if (picker != null && store.people.none { it.key == picker }) picker = store.currentKey ?: store.people.firstOrNull()?.key
        sync()
    }

    private suspend fun leaveHousehold() {
        val asking = client
        val me = (try { asking.me() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }) ?: return
        if (asking !== client || switching || !store.isHousehold) return
        permissions = null
        playback.finish()
        store.endHousehold(me)
        val previous = client
        clientKey = store.currentKey
        client = newClient(clientKey)
        previous.retire()
        picker = null
        step = null
        sync()
    }

    private fun newClient(key: String?): ReeltineeClient =
        ReeltineeClient.forAddress(server, key?.let(store::tokens) ?: TokenStore.Memory(), baseHttp, allowAssets = demoMode != null)

    /** [key]'s client: the app's own for the person watching, else one of theirs for a moment. */
    private fun clientFor(key: String?): ReeltineeClient =
        if (key != null && key == clientKey && !client.retired) client else newClient(key)

    private fun adopt(address: String) {
        permissions = null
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
            permissions = null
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
        settingsUnlocked = false
        pendingSettings = false
        phase = if (store.hasToken(store.currentKey)) Phase.SignedIn else Phase.SignedOut
        sync()
    }

    /** What the server says about the person watching now: their name, kids, PIN. */
    private suspend fun refreshCurrent() {
        val key = store.currentKey ?: return
        val asking = client
        val me = (try { asking.me() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }) ?: return
        if (asking === client && !switching) {
            permissions = me.permissions
            if (store.isHousehold) me.profile?.let { store.setActive(it.id, it, me.kidsPinExempt) } else store.update(key, me)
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
        return changes.replace {
            if (household && locked) {
                // Only a verified, different server needs a sign-out. Back and
                // the current address leave this TV's sign-in alone.
                keepServer()
                step = PeopleStep.GrownUpPin(Unlock.ChangeServer(normalized))
            } else {
                moveToServer(normalized)
            }
            Choice.Chosen
        }
    }

    /** Called under changes.replace, once the new address and any PIN are checked. */
    private suspend fun moveToServer(address: String, grownUpPin: String? = null) {
        signOutEveryone(grownUpPin)
        WatchNext.clear(context)
        offeredServer = null
        unsupported = null
        picker = null
        step = null
        profilesOn = false
        prefs.edit().putString("server", address).remove("profiles_on").apply()
        adopt(address)
        sync()
    }

    /** Asks the chosen server whether the app can use it. Being offline is no answer. */
    suspend fun checkServer() {
        if (phase == Phase.NoServer) return
        val asked = server
        val verdict = (try { client.compatibility() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }) ?: return
        if (asked == server) unsupported = ServerCompat.message(verdict)
        val info = (try { client.serverInfo() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }) ?: return
        if (asked == server) noteCapabilities(info)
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
        return Pairing(ReeltineeClient.forAddress(server, tokens, baseHttp, allowAssets = demoMode != null), tokens, server)
    }

    /**
     * A pairing was approved: that account is added to this TV and watching now. An account
     * already on this TV isn't added twice: the TV switches to it, keeping the new sign-in (the
     * old one may be why they paired again). A pairing made with another server than the one in
     * use now (Use another server while this was under way) is dropped.
     */
    suspend fun paired(pairing: Pairing, user: Me) {
        // A server with household profiles: this sign-in is the household's, and replaces every
        // per-person one on this TV (the one re-pairing before a household switches profiles on).
        val list = discoverHousehold(profilesOn || user.profile != null || user.household != null) { pairing.client.profiles() }
        if (!pairing.belongsTo(server)) { drop(pairing); return }
        list?.let { list ->
            changes.replace {
                if (!pairing.belongsTo(server)) {
                    drop(pairing)
                    return@replace
                }
                val token = pairing.tokens.read() ?: return@replace
                pairing.client.retire()
                signOutEveryone()
                WatchNext.clear(context)
                store.startHousehold(token, list)
                clientKey = null
                become(store.currentKey)
                scope.launch { refreshCurrent() }
            }
            return
        }
        val me = try { pairing.client.me() } catch (e: CancellationException) { throw e } catch (_: Exception) { user }
        if (!pairing.belongsTo(server)) { drop(pairing); return }
        playback.finish()
        val existing = store.byId(me.id)
        val token = pairing.tokens.read()
        if (existing != null) {
            if (token == null) {
                pairing.client.retire()
                store.update(existing.key, me)
                become(existing.key)
                return
            }
            // The fresh sign-in replaces the stored one, which ends on the server too (if it still works).
            val old = store.tokens(existing.key).read()
            pairing.client.retire()
            store.tokens(existing.key).write(token)
            store.update(existing.key, me)
            become(existing.key, via = newClient(existing.key))
            if (old != null && old != token) {
                val stale = ReeltineeClient.forAddress(server, TokenStore.Memory(old), baseHttp, allowAssets = demoMode != null)
                scope.launch {
                    try { stale.signOut() } catch (e: CancellationException) { throw e } catch (_: Exception) {}
                    stale.retire()
                }
            }
            return
        }
        token ?: return
        pairing.client.retire()
        become(store.add(me, token))
    }

    /** End an unclaimed approval on its original server, even after the screen is gone. */
    internal fun drop(pairing: Pairing) {
        val c = pairing.client
        scope.launch {
            try { c.signOut() } catch (e: CancellationException) { throw e } catch (_: Exception) {}
            c.retire()
        }
    }

    class ProfileLookupFailed : Exception()

    fun refreshHousehold() {
        if (household && phase == Phase.SignedIn) {
            scope.launch { refreshProfiles() }
            scope.launch { refreshCurrent() }
        }
    }

    fun openPanel() {
        refreshHousehold()
        step = PeopleStep.Panel
    }

    /** Add person: on a Kids profile, a grown-up's PIN first. */
    fun addPerson() {
        step = when {
            !locked -> PeopleStep.Add
            household -> PeopleStep.GrownUpPin(Unlock.Add)
            else -> PeopleStep.Gate(Unlock.Add)
        }
    }

    /**
     * Whether Settings may open now. On a Kids profile it asks for a grown-up's PIN instead,
     * then opens it ([pendingSettings]).
     */
    fun mayOpenSettings(): Boolean {
        if (!locked || settingsUnlocked) return true
        step = if (household) PeopleStep.GrownUpPin(Unlock.Settings) else PeopleStep.Gate(Unlock.Settings)
        return false
    }

    /** The viewer left Settings: on a Kids profile, the next visit asks again. */
    fun leftSettings() {
        settingsUnlocked = false
    }

    /** The clients a step holds that aren't the app's own. */
    private fun clientsOf(s: PeopleStep?): List<ReeltineeClient> = when (s) {
        is PeopleStep.Pin -> listOf(s.client)
        is PeopleStep.Gate -> listOfNotNull((s.why as? Unlock.Switch)?.client)
        is PeopleStep.GatePin -> listOfNotNull(s.client, (s.why as? Unlock.Switch)?.client)
        is PeopleStep.GateSetPin -> listOfNotNull(s.client, (s.why as? Unlock.Switch)?.client)
        is PeopleStep.GrownUpPin -> listOfNotNull((s.why as? Unlock.Switch)?.client)
        else -> emptyList()
    }.filter { it !== client }

    /** Back out of the people flow's screen; a PIN check's client is let go. */
    fun closeStep() {
        clientsOf(step).forEach { it.retire() }
        step = null
    }

    /**
     * On the kids lock's screen, grown-up [key] picked themself: their own PIN, or choosing one
     * when no grown-up on this TV has one yet.
     */
    suspend fun gateBy(gate: PeopleStep.Gate, key: String) {
        val person = store.find(key)?.takeIf { !it.kids } ?: return
        val theirs = clientFor(key)
        val me = try {
            theirs.me()
        } catch (e: CancellationException) {
            throw e
        } catch (_: ClientError.SignedOut) {
            if (theirs !== client) theirs.retire()
            forget(key, keepStep = true)
            return
        } catch (_: Exception) {
            null
        }
        if (me != null) store.update(key, me)
        sync()
        val now = store.find(key) ?: person
        if (step != gate) {
            if (theirs !== client) theirs.retire()
            return
        }
        step = if (now.pinSet) PeopleStep.GatePin(gate.why, now, theirs)
        else if (KidsLock.needsPin(store.people)) PeopleStep.GateSetPin(gate.why, now, theirs)
        // Another grown-up has a PIN now (set elsewhere): theirs is asked, not a new one.
        else {
            if (theirs !== client) theirs.retire()
            PeopleStep.Gate(gate.why)
        }
    }

    /** The grown-up's PIN on the kids lock's keypad; right, what it was asked for opens. */
    suspend fun enterGatePin(target: PeopleStep.GatePin, pin: String): PinOutcome {
        val outcome = PinOutcome.from(
            try { target.client.verifyPin(pin); null } catch (e: CancellationException) { throw e } catch (e: Exception) { e },
        )
        when (outcome) {
            PinOutcome.Ok -> {
                if (target.client !== client) target.client.retire()
                grant(target.why)
            }
            PinOutcome.SignedOut -> {
                if (target.client !== client) target.client.retire()
                forget(target.person.key, keepStep = true)
                step = PeopleStep.Gate(target.why)
            }
            else -> {}
        }
        return outcome
    }

    /** A grown-up chose the TV's first grown-up PIN on the kids lock's screen: saved, then what it was asked for opens. */
    suspend fun setGatePin(target: PeopleStep.GateSetPin, pin: String): PinOutcome {
        val outcome = PinOutcome.from(
            try { target.client.setPin(pin, null); null } catch (e: CancellationException) { throw e } catch (e: Exception) { e },
        )
        when (outcome) {
            PinOutcome.Ok -> {
                store.setPinSet(target.person.key, true)
                sync()
                if (target.client !== client) target.client.retire()
                grant(target.why)
            }
            PinOutcome.SignedOut -> {
                if (target.client !== client) target.client.retire()
                forget(target.person.key, keepStep = true)
                step = PeopleStep.Gate(target.why)
            }
            else -> {}
        }
        return outcome
    }

    private suspend fun switchPerson(key: String, via: ReeltineeClient) {
        if (via !== client) playback.finish()
        become(key, via = via)
    }

    private suspend fun grant(why: Unlock) {
        when (why) {
            Unlock.Settings -> {
                step = null
                settingsUnlocked = true
                pendingSettings = true
            }
            Unlock.Add -> step = PeopleStep.Add
            is Unlock.Switch -> switchPerson(why.person.key, via = why.client)
            // Old model: no gate asks for this (signing out needs no PIN there).
            Unlock.SignOut, is Unlock.ChangeServer -> step = null
        }
    }

    /**
     * With profiles: a grown-up's PIN on the one keypad. Switching sends it with the switch;
     * Settings and Add profile check it (`POST /profiles/grown-up-pin/verify`); signing out
     * checks it, then sends it with the sign-out.
     */
    suspend fun enterGrownUpPin(target: PeopleStep.GrownUpPin, pin: String): PinOutcome {
        val why = target.why
        if (why is Unlock.Switch) return switchTo(why.person, pin, keypad = true)
        val asking = client
        val outcome = PinOutcome.from(
            try { asking.verifyGrownUpPin(pin); null } catch (e: CancellationException) { throw e } catch (e: Exception) { e },
        )
        if (step != target || asking !== client) return outcome
        when (outcome) {
            PinOutcome.Ok -> when (why) {
                is Unlock.ChangeServer -> changes.replace {
                    if (asking === client && step == target) moveToServer(why.address, pin)
                }
                Unlock.SignOut -> signOut(grownUpPin = pin)
                else -> grant(why)
            }
            PinOutcome.SignedOut -> lostSession()
            else -> {}
        }
        return outcome
    }

    /**
     * With profiles: switches the household's session to [target] (`POST /profiles/switch`),
     * with [pin] when the rules ask for one. New tokens replace the old (the server ends the old
     * session at once), the profile's screens reload, and Google TV's Continue watching row is
     * cleared. Never offline: a switch that can't reach the server doesn't happen. [keypad]: a
     * PIN pad is showing, which shows the outcome itself.
     */
    private suspend fun switchTo(target: Person, pin: String?, keypad: Boolean = false): PinOutcome {
        return changes.switch { performSwitch(target, pin, keypad) }
    }

    private suspend fun performSwitch(target: Person, pin: String?, keypad: Boolean): PinOutcome {
        val asking = client
        val fresh = try {
            playback.parkForSwitch()
            asking.switchProfile(target.key, pin)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val outcome = PinOutcome.from(e)
            // The list here was out of date: the server asks for a PIN after all.
            val code = (e as? ClientError.Server)?.code
            when {
                asking !== client -> return outcome
                outcome == PinOutcome.SignedOut -> forgetSessionIfEnded()
                !keypad && code == "pin_required" -> step = PeopleStep.Pin(target, client)
                !keypad && code == "grown_up_pin_required" -> step = PeopleStep.GrownUpPin(Unlock.Switch(target, client))
                code == "profile_not_found" || code == "profile_not_allowed" -> {
                    step = null
                    notice = "${target.shownName} isn't on this device anymore."
                    scope.launch { refreshProfiles() }
                }
                !keypad -> notice = switchFailed(outcome)
            }
            return outcome
        }
        // The old client is retired by the switch; the new session's client starts with its access token.
        if (asking !== client) return PinOutcome.SignedOut
        playback.completeSwitch()
        store.setActive(target.key, fresh.user?.profile, fresh.user?.kidsPinExempt)
        permissions = fresh.user?.permissions
        val next = newClient(target.key).also { it.prime(fresh.accessToken, fresh.expiresIn) }
        clientKey = target.key
        client = next
        if (asking !== next) asking.retire()
        pendingPlay = null
        scope.launch { WatchNext.clear(context) }
        picker = null
        step = null
        settingsUnlocked = false
        pendingSettings = false
        phase = Phase.SignedIn
        sync()
        scope.launch { refreshProfiles() }
        return PinOutcome.Ok
    }

    private val switching get() = changes.busy

    private fun switchFailed(outcome: PinOutcome): String = when (outcome) {
        is PinOutcome.Failed -> "Couldn't switch: your server can't be reached. Switching profiles needs it, so try again when you're back online."
        else -> outcome.message ?: "Couldn't switch. Try again."
    }

    /**
     * Someone picked [key] (the panel, or "Who's watching?"). A kids profile goes straight in;
     * anyone with a PIN is asked for it first, whoever is watching now, kids included. The
     * server is asked whether they have one now (it may have been set elsewhere). Leaving a
     * Kids profile asks for a grown-up's PIN (KidsLock): the grown-up's own when it's them.
     */
    suspend fun choose(key: String) {
        if (switching) return
        if (key == store.currentKey && picker == null) {
            step = null
            return
        }
        val person = store.find(key) ?: return
        if (store.isHousehold) {
            when (HouseholdLock.switching(store.current, person, store.grant, store.kidsPinExempt)) {
                KidsLock.Switch.Straight -> if (key == store.currentKey) {
                    // "Who's watching?" on the active profile: no switch.
                    picker = null
                    step = null
                } else {
                    switchTo(person, null)
                }
                KidsLock.Switch.TheirPin -> step = PeopleStep.Pin(person, client)
                KidsLock.Switch.GrownUp -> step = PeopleStep.GrownUpPin(Unlock.Switch(person, client))
            }
            return
        }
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
        when (KidsLock.switching(store.people, store.current, now)) {
            KidsLock.Switch.Straight -> switchPerson(key, via = theirs)
            KidsLock.Switch.TheirPin -> step = PeopleStep.Pin(now, theirs)
            KidsLock.Switch.GrownUp -> step = PeopleStep.Gate(Unlock.Switch(now, theirs))
        }
    }

    /** Checks the PIN on the keypad; right, the TV switches to that person. */
    suspend fun enterPin(target: PeopleStep.Pin, pin: String): PinOutcome {
        if (store.isHousehold) {
            if (target.person.key != store.currentKey) return switchTo(target.person, pin, keypad = true)
            // The active profile at "Who's watching?": its PIN is checked, no switch.
            val outcome = PinOutcome.from(
                try { client.verifyPin(pin); null } catch (e: CancellationException) { throw e } catch (e: Exception) { e },
            )
            when (outcome) {
                PinOutcome.Ok -> {
                    picker = null
                    step = null
                }
                PinOutcome.SignedOut -> lostSession()
                else -> {}
            }
            return outcome
        }
        val outcome = PinOutcome.from(
            try { target.client.verifyPin(pin); null } catch (e: CancellationException) { throw e } catch (e: Exception) { e },
        )
        when (outcome) {
            PinOutcome.Ok -> switchPerson(target.person.key, via = target.client)
            PinOutcome.SignedOut -> forget(target.person.key, keepStep = true)
            else -> {}
        }
        return outcome
    }

    fun chooseAskOnLaunch(on: Boolean) {
        store.setAskOnLaunch(on)
        sync()
    }

    fun chooseAskAfterIdle(on: Boolean) {
        store.setAskAfterIdle(on)
        sync()
    }

    /** When the remote or a finger was last used here (IdleRule), kept across restarts. */
    private var lastActive = prefs.getLong("last_active", 0L)
    private var lastSaved = lastActive

    /** Foreground playback and system PiP count as watching. A parked player does not. */
    private var playing = false

    fun setPlaying(on: Boolean, nowMs: Long = System.currentTimeMillis()) {
        playing = on
        noteActive(nowMs)
    }

    /**
     * A key or touch: true when it found the TV idle long enough to ask "Who's watching?" again
     * (the press is then spent on the picker).
     */
    fun interacted(nowMs: Long = System.currentTimeMillis()): Boolean {
        val asked = checkIdle(nowMs)
        noteActive(nowMs)
        return asked
    }

    /** The app came to the foreground: "Who's watching?" if it sat idle long enough (the setting). */
    fun checkIdle(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (playing) {
            noteActive(nowMs)
            return false
        }
        if (phase != Phase.SignedIn || picker != null) return false
        if (!IdleRule.shouldAsk(store.askAfterIdle, store.people.size, lastActive, nowMs)) return false
        closeStep()
        settingsUnlocked = false
        pendingSettings = false
        picker = store.currentKey ?: store.people.firstOrNull()?.key
        refreshHousehold()
        noteActive(nowMs)
        return true
    }

    private fun noteActive(nowMs: Long) {
        lastActive = nowMs
        if (nowMs - lastSaved >= 60_000L || nowMs < lastSaved) {
            lastSaved = nowMs
            prefs.edit().putLong("last_active", nowMs).apply()
        }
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
        if (theirs === client) playback.finish()
        theirs.signOut()
        if (theirs !== client) theirs.retire()
        forget(key)
    }

    /** [key] is gone from this TV (removed, or their sign-in ended). */
    private fun forget(key: String, keepStep: Boolean = false) {
        if (store.isHousehold) {
            // The household's one sign-in ended: everyone here is signed out, so pairing again.
            store.clear()
            become(null)
            return
        }
        val wasCurrent = key == store.currentKey
        val wasKids = store.current?.kids == true
        val wasPicking = picker != null
        store.remove(key)
        if (!wasCurrent) {
            if (wasPicking && store.people.none { it.key == picker }) picker = store.people.firstOrNull()?.key
            if (!keepStep) step = null
            sync()
            return
        }
        val next = store.people.firstOrNull { it.token != null && it.kids && wasKids } ?: store.people.firstOrNull { it.token != null }
        when {
            next == null -> become(null)
            // A Kids profile's sign-in ended: another kid, or "Who's watching?", never a grown-up straight in.
            wasKids && !next.kids -> become(next.key, lock = true)
            // Someone with a PIN isn't walked into: "Who's watching?" instead.
            wasPicking || (next.pinSet && !next.kids) -> become(next.key, lock = true)
            else -> become(next.key)
        }
        if (keepStep) step = null
    }

    /** A call answered "signed out": the person watching's refresh token was revoked or lapsed. */
    fun lostSession() {
        if (phase != Phase.SignedIn) return
        // A call on the client a switch just retired, answered before the new client is in place.
        if (switching) return
        forgetSessionIfEnded()
    }

    private fun forgetSessionIfEnded() {
        // A late answer to a client let go at a switch: the person watching now is still signed in.
        if (client.hasRefreshToken) return
        store.currentKey?.let { forget(it) } ?: run { phase = Phase.SignedOut }
    }

    /**
     * Whether Sign out may go ahead now. With profiles, on a Kids profile, the server asks a
     * grown-up's PIN for it: the keypad comes up instead, then signs out.
     */
    fun maySignOut(): Boolean {
        if (!household || !locked) return true
        step = PeopleStep.GrownUpPin(Unlock.SignOut)
        return false
    }

    /** Sign out: everyone on this TV, not only the person watching. */
    suspend fun signOut(grownUpPin: String? = null) {
        changes.replace {
            // A pending switch may have just put a kid in front of the TV.
            if (grownUpPin == null && !maySignOut()) return@replace
            signOutEveryone(grownUpPin)
            WatchNext.clear(context)
            become(null)
        }
    }

    /**
     * Pair again for household profiles: everyone's sign-in here ends, and the sign-in screen's
     * pairing makes the household's one sign-in (a grown-up approves it for the household or kids).
     */
    suspend fun pairForHousehold() = signOut()

    private suspend fun signOutEveryone(grownUpPin: String? = null) {
        playback.finish()
        if (store.isHousehold) {
            val theirs = clientFor(store.currentKey)
            theirs.signOut(grownUpPin)
            if (theirs !== client) theirs.retire()
            store.clear()
            return
        }
        for (p in store.people) {
            val theirs = clientFor(p.key)
            theirs.signOut()
            if (theirs !== client) theirs.retire()
        }
        store.clear()
    }

    fun changeServer() {
        scope.launch {
            changes.replace { phase = Phase.NoServer }
        }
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
