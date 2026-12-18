package io.github.reeltinee.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import io.github.reeltinee.app.api.DeviceProfile
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.playback.PlayWarmup
import kotlinx.coroutines.delay

/** Warms a film's or episode's play up with the body Play would send (PlayWarmup). */
class TitleWarmup(private val warmup: PlayWarmup?, private val profile: () -> DeviceProfile) {
    suspend fun title(ref: String, startMs: Long) {
        val w = warmup ?: return
        if (w.off) return
        w.warm(ReeltineeClient.titleRequest(ref, profile(), startMs))
    }

    companion object {
        val NONE = TitleWarmup(null) { error("no profile") }
    }
}

val LocalTitleWarmup = staticCompositionLocalOf { TitleWarmup.NONE }

/**
 * Warms [ref]'s play from [startMs] once [active] has held for [dwellMs]; turning inactive (the
 * page closed, focus moved on, the card scrolled away) before then cancels it, as does a change of
 * what Play would start.
 */
@Composable
fun WarmPlay(ref: String?, startMs: Long, dwellMs: Long, active: Boolean = true) {
    val warmup = LocalTitleWarmup.current
    val covered = LocalCovered.current
    LaunchedEffect(ref, startMs, active && !covered) {
        if (ref == null || !active || covered) return@LaunchedEffect
        delay(dwellMs)
        warmup.title(ref, startMs)
    }
}

/**
 * A Continue Watching card that warms its play: on a TV while it holds focus for
 * [PlayWarmup.FOCUS_DWELL_MS]; on a phone, one of the row's first [PlayWarmup.PHONE_CARDS], while
 * it is in sight for [PlayWarmup.VISIBLE_DWELL_MS]. [ref] null (a channel) warms nothing.
 */
@Composable
fun WarmingCard(ref: String?, startMs: Long, index: Int, content: @Composable () -> Unit) {
    val phone = LocalPhone.current
    var focused by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    val watch = when {
        ref == null -> Modifier
        phone -> if (index < PlayWarmup.PHONE_CARDS) Modifier.onGloballyPositioned { c ->
            val b = c.boundsInWindow()
            visible = b.width > 0f && b.height > 0f
        } else Modifier
        else -> Modifier.onFocusChanged { focused = it.hasFocus }
    }
    Box(watch) { content() }
    if (phone) WarmPlay(ref, startMs, PlayWarmup.VISIBLE_DWELL_MS, active = visible && index < PlayWarmup.PHONE_CARDS)
    else WarmPlay(ref, startMs, PlayWarmup.FOCUS_DWELL_MS, active = focused)
}
