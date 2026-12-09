package io.github.reeltinee.app.ui

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * One app for TVs and phones. On a TV (Google TV, Android TV) the screens are the D-pad ones;
 * on a phone or tablet the same screens take touch, with a bottom bar instead of the top tabs
 * and narrower margins.
 */
val LocalPhone = staticCompositionLocalOf { false }

/** Not a TV: no leanback, and the system isn't in TV mode. */
fun isPhone(context: Context): Boolean {
    val ui = context.getSystemService(UiModeManager::class.java)
    if (ui?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) return false
    return !context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}

/** The screen's side margin: Google TV's overscan-safe 48 dp, a phone's 16 dp. */
val Gutter: Dp
    @Composable @ReadOnlyComposable get() = if (LocalPhone.current) 16.dp else 48.dp

/** A phone held upright. */
val Portrait: Boolean
    @Composable @ReadOnlyComposable get() = LocalPhone.current &&
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT

/**
 * The room a TV layout keeps free at the right of a text block (Home's and the guide's
 * headers): on a phone upright the text takes the width, held sideways about a third is kept.
 */
@Composable
@ReadOnlyComposable
fun sideRoom(tv: Dp): Dp = when {
    !LocalPhone.current -> tv
    Portrait -> Gutter
    else -> (LocalConfiguration.current.screenWidthDp * 0.35f).dp
}

/**
 * A tap presses it. Compose for TV's buttons, cards and tabs answer the remote only; this lets
 * a finger press them too. It takes no focus, so the D-pad is unchanged, and a drag (a row
 * scrolling) isn't a tap.
 */
fun Modifier.tap(onClick: () -> Unit): Modifier = composed {
    val latest by rememberUpdatedState(onClick)
    pointerInput(Unit) { detectTapGestures(onTap = { latest() }) }
}

/** [tap], and a long press on a touch screen runs [onLongPress] when there is one. */
fun Modifier.tapOrHold(onLongPress: (() -> Unit)?, onClick: () -> Unit): Modifier = composed {
    val latest by rememberUpdatedState(onClick)
    val long by rememberUpdatedState(onLongPress)
    pointerInput(onLongPress != null) {
        detectTapGestures(onTap = { latest() }, onLongPress = if (onLongPress == null) null else { _ -> long?.invoke() })
    }
}
