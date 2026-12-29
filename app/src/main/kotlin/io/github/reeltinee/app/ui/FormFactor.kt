package io.github.reeltinee.app.ui

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * One app for TVs and phones. On a TV (Google TV, Android TV) the screens are the D-pad ones;
 * on a phone or tablet the same screens take touch, with a bottom bar instead of the top tabs
 * and narrower margins.
 */
val LocalPhone = staticCompositionLocalOf { false }

/** Name the device independently of rotation and the layout used by a wide tablet. */
internal val DeviceWord: String
    @Composable @ReadOnlyComposable get() = when {
        !LocalPhone.current -> "TV"
        LocalConfiguration.current.smallestScreenWidthDp >= 600 -> "tablet"
        else -> "phone"
    }

/** Not a TV: no leanback, and the system isn't in TV mode. */
fun isPhone(context: Context): Boolean {
    val ui = context.getSystemService(UiModeManager::class.java)
    if (ui?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) return false
    return !context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}

/**
 * Responsive layout plan:
 * - [Tv]: Google TV / Android TV, or a wide tablet / desktop window (short side at least 600 dp and landscape).
 * - [TallTablet]: a tablet, unfolded foldable, or large tall window held upright (>= 520 dp wide
 *   and taller than wide) — uses the phone vertical plan with TV-like margins and larger text.
 * - [CompactPhone]: standard Android phone.
 */
enum class LayoutPlan { Tv, CompactPhone, TallTablet }

/** Pure window-size classifier (unit-tested). */
internal fun layoutPlanFor(isTv: Boolean, widthDp: Int, heightDp: Int): LayoutPlan = when {
    isTv -> LayoutPlan.Tv
    heightDp >= 600 && widthDp >= heightDp -> LayoutPlan.Tv
    widthDp >= 520 && heightDp > widthDp -> LayoutPlan.TallTablet
    else -> LayoutPlan.CompactPhone
}

/**
 * Current screen layout plan, reactive to rotation and foldable hinge changes.
 */
val CurrentLayoutPlan: LayoutPlan
    @Composable @ReadOnlyComposable get() {
        val cfg = LocalConfiguration.current
        return layoutPlanFor(isTv = !LocalPhone.current, widthDp = cfg.screenWidthDp, heightDp = cfg.screenHeightDp)
    }

/** Keep touch handling and the dock when a tablet has space for a wider wall. */
@Composable
internal fun touchWallColumns(phoneColumns: Int): GridCells = when (CurrentLayoutPlan) {
    LayoutPlan.CompactPhone -> GridCells.Fixed(touchCardCount(phoneColumns))
    else -> GridCells.Adaptive((if (phoneColumns == 2) 180.dp else 140.dp) * LocalDensity.current.fontScale.coerceAtLeast(1f))
}

/** Leave enough room for words as the viewer enlarges text. */
@Composable
internal fun touchCardCount(columns: Int): Int =
    if (LocalDensity.current.fontScale >= 1.4f) (columns - 1).coerceAtLeast(1) else columns

/** True when on an upright tablet, unfolded foldable, or tall large screen using the scaled phone plan. */
val IsTallTablet: Boolean
    @Composable @ReadOnlyComposable get() = CurrentLayoutPlan == LayoutPlan.TallTablet

/** The screen's side margin: Google TV's overscan-safe 48 dp, upright tablet's 28 dp, phone's 16 dp. */
val Gutter: Dp
    @Composable @ReadOnlyComposable get() = when (CurrentLayoutPlan) {
        LayoutPlan.Tv -> if (LocalPhone.current) 32.dp else 48.dp
        LayoutPlan.TallTablet -> 28.dp
        LayoutPlan.CompactPhone -> 16.dp
    }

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
