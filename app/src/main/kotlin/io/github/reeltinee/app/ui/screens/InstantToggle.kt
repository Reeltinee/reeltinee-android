package io.github.reeltinee.app.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * An on-off choice saved to the server (Favorite, Mark watched) that flips the moment it is
 * pressed. Saves go one at a time; a press while one is on its way waits behind it, and only the
 * newest wanted state is sent then (LatestSave). A failed newest save puts back what the server
 * has and says [failedMessage].
 */
class InstantToggle(
    initial: Boolean,
    private val failedMessage: String,
    private val put: suspend (Boolean) -> Unit,
) {
    private val save = LatestSave(initial)

    /** What the button shows: the newest wanted state. */
    var shown by mutableStateOf(initial)
        private set

    /** The line under the buttons after a failed save; cleared by the next press. */
    var error by mutableStateOf<String?>(null)
        private set

    /** Flips [shown] now and saves it in [scope]; [failed] hears every failure (a lost sign-in). */
    fun toggle(scope: CoroutineScope, failed: (Exception) -> Unit = {}): Job {
        val next = !shown
        shown = next
        error = null
        val n = save.ask()
        return scope.launch {
            save.send(n, next, failed, put)?.let {
                shown = it
                error = failedMessage
            }
        }
    }
}
