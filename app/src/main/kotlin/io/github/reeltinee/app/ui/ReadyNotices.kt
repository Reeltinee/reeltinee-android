package io.github.reeltinee.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.reeltinee.app.api.ReeltineeClient
import kotlinx.coroutines.CancellationException

/**
 * The Home tab's count of new Ready for you notices. Asked when the app comes to the foreground
 * and every [REFRESH_MS] while it's open; cleared when Home marks them seen. A server without
 * notices (404) counts zero and is not asked again.
 */
class ReadyNotices(private val client: ReeltineeClient) {
    var unseen by mutableIntStateOf(0)
        private set

    /** False once the server answered 404: an older server, never asked again. */
    var supported = true
        private set

    // Bumped when Home marks things seen, so a count asked for before that can't bring the badge back.
    private var generation = 0

    suspend fun refresh() {
        if (!supported) return
        val asked = generation
        try {
            val notices = client.notices()
            if (asked != generation) return
            if (notices == null) {
                supported = false
                unseen = 0
            } else {
                unseen = notices.unseen.coerceAtLeast(0)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Offline or a passing error: keep the count shown, ask again next time.
        }
    }

    /** Home has shown the row: the badge clears at once and the server is told. */
    suspend fun markSeen() {
        if (!supported) return
        generation++
        unseen = 0
        try {
            if (!client.markNoticesSeen()) supported = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Best effort: the next refresh shows what the server still counts.
        }
    }

    companion object {
        const val REFRESH_MS = 3 * 60_000L
    }
}

/** The app's [ReadyNotices]; null outside the signed-in screens (and in previews). */
val LocalReadyNotices = staticCompositionLocalOf<ReadyNotices?> { null }

/** The Home tab badge's text: nothing at zero or while Home is the open tab, "9+" above nine. */
fun homeBadge(unseen: Int, homeIsOpen: Boolean): String? = when {
    homeIsOpen || unseen <= 0 -> null
    unseen > 9 -> "9+"
    else -> unseen.toString()
}

/** What TalkBack reads for the Home tab while it has a badge. */
fun homeTabDescription(unseen: Int): String = "Home, $unseen new for you"
