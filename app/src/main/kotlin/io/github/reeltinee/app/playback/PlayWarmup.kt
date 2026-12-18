package io.github.reeltinee.app.playback

import android.content.Context
import android.net.ConnectivityManager
import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.PlayRequest
import io.github.reeltinee.app.api.PrepareResult
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException

/**
 * Warms a likely play up (POST /api/v1/playback/prepare): a title page open for a moment, a
 * Continue Watching card held in focus (a TV) or in sight (a phone). The server probes what it
 * would play, so Play starts sooner; nothing is made or counted. The body is the play's own
 * ([io.github.reeltinee.app.api.ReeltineeClient.titleRequest]).
 *
 * Kept light: one warm-up per item every [ITEM_GAP_MS], at most [PER_SECOND] a second, none on a
 * metered or data-saver connection or while something plays ([allowed]). A server without the
 * call (404, 405) isn't asked again while the app runs; any other failure is ignored.
 */
class PlayWarmup(
    /** The server's address: a server found without the call is remembered by it. */
    private val server: String,
    private val send: suspend (PlayRequest) -> PrepareResult,
    /** Whether the connection and the player let a warm-up go now ([WarmupGate]). */
    private val allowed: () -> Boolean = { true },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val throttle = WarmupThrottle(clock)

    /** Whether this server answered that it has no warm-up. */
    val off: Boolean get() = server in unsupported

    /**
     * Sends [request]'s warm-up if the gates and throttles let it; true when it went. Cancelling
     * the caller (the page closed, focus moved on) cancels the call.
     */
    suspend fun warm(request: PlayRequest): Boolean {
        if (off || !allowed() || !throttle.take(request.item)) return false
        try {
            send(request)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ClientError.Server) {
            if (e.status == 404 || e.status == 405) unsupported += server
        } catch (_: Exception) {
            // Busy (429), offline, signed out: a warm-up is only a hint; the play itself says what's wrong.
        }
        return true
    }

    companion object {
        /** How long after an item's warm-up another for it waits: the server keeps its probe 5 minutes. */
        const val ITEM_GAP_MS = 5 * 60_000L
        /** The most warm-ups a second, all items together. */
        const val PER_SECOND = 2
        /** A title page open this long warms its play. */
        const val DETAIL_DWELL_MS = 1_000L
        /** A TV: a Continue Watching card held in focus this long. */
        const val FOCUS_DWELL_MS = 500L
        /** A phone: one of the first [PHONE_CARDS] Continue Watching cards in sight this long. */
        const val VISIBLE_DWELL_MS = 2_000L
        const val PHONE_CARDS = 2

        /** Servers that answered 404 or 405, for as long as the app runs. */
        private val unsupported: MutableSet<String> = ConcurrentHashMap.newKeySet()

        /** Tests: forget the servers found without warm-ups. */
        internal fun forgetUnsupported() = unsupported.clear()
    }
}

/** Once per item every [PlayWarmup.ITEM_GAP_MS], and at most [PlayWarmup.PER_SECOND] in any second. */
class WarmupThrottle(private val clock: () -> Long) {
    private val lastByItem = HashMap<String, Long>()
    private val recent = ArrayDeque<Long>()

    /** Whether a warm-up for [item] may go now; counts it when it may. */
    @Synchronized
    fun take(item: String): Boolean {
        val now = clock()
        lastByItem[item]?.let { if (now - it < PlayWarmup.ITEM_GAP_MS) return false }
        while (recent.isNotEmpty() && now - recent.first() >= 1_000) recent.removeFirst()
        if (recent.size >= PlayWarmup.PER_SECOND) return false
        recent.addLast(now)
        lastByItem[item] = now
        // Forget items long past their gap, so a long evening's browsing doesn't keep them all.
        if (lastByItem.size > 256) lastByItem.entries.removeAll { now - it.value >= PlayWarmup.ITEM_GAP_MS }
        return true
    }
}

/** When a warm-up may go: never on a metered or data-saver connection, nor while something plays or casts. */
object WarmupGate {
    fun allowed(metered: Boolean, dataSaver: Boolean, playing: Boolean, casting: Boolean = false): Boolean =
        !metered && !dataSaver && !playing && !casting

    /** The device's connection and player now. The app doesn't cast, so casting never holds one back. */
    fun allowed(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val metered = runCatching { cm.isActiveNetworkMetered }.getOrDefault(true)
        val dataSaver = runCatching { cm.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED }.getOrDefault(false)
        return allowed(metered, dataSaver, NowPlaying.any)
    }
}

/** Whether any of the app's players (fullscreen or a preview) is playing now. */
object NowPlaying {
    private val players: MutableSet<Any> = ConcurrentHashMap.newKeySet()

    val any: Boolean get() = players.isNotEmpty()

    fun set(player: Any, playing: Boolean) {
        if (playing) players += player else players -= player
    }
}
