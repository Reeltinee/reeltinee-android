package io.github.reeltinee.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.reeltinee.app.api.ReeltineeClient
import kotlinx.coroutines.CancellationException

/**
 * The Suggestions tile's count of new Ready for you notices. Asked when the app comes to the
 * foreground and every [REFRESH_MS] while it's open; cleared when Suggestions is opened (not
 * Home). A server without notices (404) counts zero and is not asked again.
 */
class ReadyNotices(private val client: ReeltineeClient) {
    var unseen by mutableIntStateOf(0)
        private set

    private var unseenIds by mutableStateOf(emptySet<String>())

    fun visibleCount(ids: Collection<String>): Int =
        if (unseenIds.isEmpty()) minOf(unseen, ids.distinct().size)
        else minOf(unseen, ids.toSet().count { it in unseenIds })

    /** False once the server answered 404: an older server, never asked again. */
    var supported = true
        private set

    // Bumped when Suggestions marks things seen, so a count asked for before that can't bring the badge back.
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
                unseenIds = notices.items.filterNot { it.seen }.map { it.id }.toSet()
                unseen = notices.unseen.coerceAtLeast(0)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Offline or a passing error: keep the count shown, ask again next time.
        }
    }

    /** Suggestions has shown the Ready for you row: the badge clears at once and the server is told. */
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

/** The Suggestions tile badge's text: nothing at zero or while Suggestions is open, "9+" above nine. */
fun suggestionsBadge(unseen: Int, suggestionsOpen: Boolean): String? = when {
    suggestionsOpen || unseen <= 0 -> null
    unseen > 9 -> "9+"
    else -> unseen.toString()
}

/** What TalkBack reads for the Suggestions tile while it has a badge. */
fun suggestionsTileDescription(unseen: Int): String = "Suggestions, $unseen new for you"
