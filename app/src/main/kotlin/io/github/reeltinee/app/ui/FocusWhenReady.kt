package io.github.reeltinee.app.ui

import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester

/** Gives the remote's focus to this target as soon as it is drawn. A list's row can be a few frames
 *  late, and one try too early would leave the screen with nothing highlighted. */
internal suspend fun FocusRequester.requestWhenReady(frames: Int = 30): Boolean {
    repeat(frames) {
        withFrameNanos { }
        if (runCatching { requestFocus() }.getOrDefault(false)) return true
    }
    return false
}
