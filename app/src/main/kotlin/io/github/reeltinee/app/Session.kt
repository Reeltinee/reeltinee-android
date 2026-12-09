package io.github.reeltinee.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.reeltinee.app.api.DeviceProfile
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.api.ServerCompat
import io.github.reeltinee.app.api.TokenStore
import io.github.reeltinee.app.playback.Profiles
import io.github.reeltinee.app.playback.WatchNext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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

/**
 * Which Reeltinee server the app talks to, and whether it's signed in there.
 * The app has no built-in server: on first run the viewer types their own.
 */
class Session(private val context: Context, demo: Demo.Mode?) {
    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val demoMode = demo
    private val baseHttp: OkHttpClient = Demo.http(context, demo)
    private val tokens: TokenStore = if (demo != null) TokenStore.Memory() else SealedTokenStore(context)

    var server by mutableStateOf("")
        private set
    var client by mutableStateOf(ReeltineeClient.forAddress("https://invalid.invalid", TokenStore.Memory(), baseHttp))
        private set
    var phase by mutableStateOf(Phase.NoServer)
        private set

    /** Set when the chosen server is too old (or speaks another API version) for this app. */
    var unsupported by mutableStateOf<String?>(null)
        private set

    var theme by mutableStateOf(
        if (demo?.sunset == true) ThemeChoice.Sunset
        else ThemeChoice.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: ThemeChoice.MidCentury,
    )
        private set

    /** For work that outlives a screen: the last stop of a playback. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val profile: DeviceProfile by lazy { Profiles.from(Profiles.read(context)) }

    init {
        if (demo != null) {
            if (!demo.noServer) {
                if (demo.signedIn) tokens.write("demo-refresh")
                adopt(Demo.SERVER)
            }
        } else {
            prefs.getString("server", null)?.let(::adopt) ?: tokens.write(null)
            // The device profile reads every codec and the display: done here, off the main
            // thread, it's ready when the first play asks (a read meanwhile waits for it).
            scope.launch(Dispatchers.Default) { profile }
        }
    }

    private fun adopt(address: String) {
        server = address
        val previous = client
        client = ReeltineeClient.forAddress(address, tokens, baseHttp, allowAssets = demoMode != null)
        // The old client shares the token store; it mustn't send this server's token to its own.
        previous.retire()
        phase = if (client.hasRefreshToken) Phase.SignedIn else Phase.SignedOut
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
        } catch (_: Exception) {
            return Choice.Refused("Couldn't reach $normalized. Check the address and your connection, then try again.", unreachable = true)
        }
        // The old server's sign-in ends there too, not only on this TV.
        if (client.hasRefreshToken) client.signOut()
        tokens.write(null)
        WatchNext.clear(context)
        prefs.edit().putString("server", normalized).apply()
        unsupported = null
        adopt(normalized)
        return Choice.Chosen
    }

    /** Asks the chosen server whether the app can use it. Being offline is no answer. */
    suspend fun checkServer() {
        if (phase == Phase.NoServer) return
        val asked = server
        val verdict = runCatching { client.compatibility() }.getOrNull() ?: return
        if (asked == server) unsupported = ServerCompat.message(verdict)
    }

    /** A TV sign-in to approve, from a TV's QR code scanned with this phone (reeltinee.app/pair). */
    var pendingPair by mutableStateOf<PairLink?>(null)

    /** A play asked for from outside the app (Google TV's Continue watching), once signed in. */
    var pendingPlay by mutableStateOf<io.github.reeltinee.app.ui.Play?>(null)

    fun signedIn() {
        phase = Phase.SignedIn
    }

    /** A call answered "signed out": the refresh token was revoked or lapsed. */
    fun lostSession() {
        if (phase != Phase.SignedIn) return
        phase = Phase.SignedOut
        // This account's titles go from the home screen too, as at Sign out (a shared TV).
        scope.launch { WatchNext.clear(context) }
    }

    suspend fun signOut() {
        client.signOut()
        WatchNext.clear(context)
        phase = Phase.SignedOut
    }

    fun changeServer() {
        phase = Phase.NoServer
    }

    /** Back from "Use another server" without choosing one: where the TV was. */
    fun keepServer() {
        if (server.isNotEmpty()) phase = if (client.hasRefreshToken) Phase.SignedIn else Phase.SignedOut
    }

    fun chooseTheme(choice: ThemeChoice) {
        theme = choice
        prefs.edit().putString("theme", choice.name).apply()
    }

    val deviceName: String
        get() = android.provider.Settings.Global.getString(context.contentResolver, "device_name")
            ?: android.os.Build.MODEL ?: "Android TV"
}
