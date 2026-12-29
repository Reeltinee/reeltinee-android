package io.github.reeltinee.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.ClientError

/**
 * What stopping, canceling or deleting a recording or a series rule does: the question before it,
 * what it says, and the two answers. One place for the words, the same as on the web and the Apple
 * apps. Everything asks, your own recordings too: a deleted recording can't
 * come back, and a canceled one may not be schedulable again.
 */
internal enum class Removal(val question: String, val keep: String, val action: String) {
    Cancel("Cancel this recording?", "Keep", "Cancel recording"),
    Stop("Stop this recording?", "Keep recording", "Stop recording"),
    StopDelete("Stop and delete this recording?", "Keep recording", "Stop and delete"),
    Delete("Delete this recording?", "Keep", "Delete recording"),
    CancelSeries("Cancel recording rule?", "Keep rule", "Cancel rule");

    private fun effect(title: String): String = when (this) {
        Cancel -> "$title won't be recorded."
        Stop -> "What's recorded so far of $title is kept. The rest won't be recorded."
        StopDelete -> "What's recorded so far of $title is deleted. This can't be undone."
        Delete -> "$title is deleted. This can't be undone."
        CancelSeries -> "Upcoming recordings of $title will be canceled. Episodes already recorded stay."
    }

    /** [scheduler]: whose it is, when it's another member's. */
    fun detail(title: String, scheduler: String?): String =
        (if (scheduler == null) "" else "$scheduler scheduled this. This change affects everyone. ") + effect(title)

    companion object {
        /** What DELETE does to a recording in [state]: it deletes what one under way recorded so far. */
        fun deleting(state: String?): Removal = when (state) {
            "scheduled" -> Cancel
            "recording" -> StopDelete
            else -> Delete
        }

        /** The name in the question, or null for the member's own (or an older server that doesn't say). */
        fun scheduler(mine: Boolean?, owner: String?): String? = if (mine == false) owner ?: "Another member" else null
    }
}

/**
 * A cancellation the server refused: the recording is running, about to start, over, or no longer
 * the recorder's. Which one, only the recording itself says.
 */
internal fun cancelRefused(e: Throwable): Boolean = e is ClientError.Server && e.code == "recording_started"

internal const val CANCEL_REFUSED = "This recording can't be canceled now. Nothing was deleted."

/** A removal waiting for its answer. */
internal data class RemovalRequest(val removal: Removal, val title: String, val scheduler: String?, val perform: () -> Unit)

/** The question: the safe answer first, with the focus on a TV; Back keeps things as they are. */
@Composable
internal fun RemovalDialog(request: RemovalRequest, dismiss: () -> Unit) {
    val safe = remember { FocusRequester() }
    ChoiceDialog(request.removal.question, dismiss) {
        Text(request.removal.detail(request.title, request.scheduler), style = MaterialTheme.typography.bodyMedium, color = LocalBrand.current.textMuted)
        ChoiceButtonRow {
            ChoiceButton(request.removal.keep, safe, dismiss)
            ChoiceButton(request.removal.action) {
                dismiss()
                request.perform()
            }
        }
    }
}
