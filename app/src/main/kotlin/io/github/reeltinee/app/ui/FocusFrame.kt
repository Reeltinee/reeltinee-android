package io.github.reeltinee.app.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch
import kotlin.math.PI

/** Motion timings and critically damped spring factory (no bounce, damping ratio 1). */
object TileMotion {
    const val FOCUS_RESPONSE = 0.24f
    const val OPEN_RESPONSE = 0.45f
    const val PANEL_RESPONSE = 0.20f
    const val CHANNEL_RESPONSE = 0.50f
    const val REDUCE_MOTION_FADE_MS = 150

    /** Critically damped spring whose settling time tracks [responseSeconds]. */
    fun springSpec(responseSeconds: Float): SpringSpec<Float> {
        val omega = (2.0 * PI / responseSeconds.coerceAtLeast(0.05f)).toFloat()
        return spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = omega * omega)
    }
}

/** Whether the system has animations turned off (Reduce Motion). */
fun isReduceMotion(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}.getOrDefault(false)

/** The focused element's bounds and style in host coordinates. */
@Immutable
data class FocusTarget(
    val rect: Rect,
    val cornerRadiusPx: Float,
    val color: Color? = null,
)

/**
 * Holds the single sliding focus frame's target on a TV screen. Focusable items report their
 * bounds via [focusFrameTarget]; [SlidingFocusOverlay] animates and draws the frame in the draw
 * phase without recomposing items.
 */
@Stable
class FocusFrameState {
    internal var hostOrigin by mutableStateOf(Offset.Zero)
    var target by mutableStateOf<FocusTarget?>(null)
        private set
    private var owner: Any? = null

    fun setHost(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) hostOrigin = coordinates.boundsInRoot().topLeft
    }

    fun focus(key: Any, rectInRoot: Rect, cornerRadiusPx: Float, color: Color? = null) {
        owner = key
        target = FocusTarget(rectInRoot.translate(-hostOrigin.x, -hostOrigin.y), cornerRadiusPx, color)
    }

    fun updateIfFocused(key: Any, rectInRoot: Rect, cornerRadiusPx: Float, color: Color? = null) {
        if (owner == key) {
            target = FocusTarget(rectInRoot.translate(-hostOrigin.x, -hostOrigin.y), cornerRadiusPx, color)
        }
    }

    fun blur(key: Any) {
        if (owner == key) {
            owner = null
            target = null
        }
    }

    fun clear() {
        owner = null
        target = null
    }
}

val LocalFocusFrame = staticCompositionLocalOf<FocusFrameState?> { null }

/**
 * Registers a focusable item with [state] so the single sliding focus line moves around it.
 * Updates bounds cleanly when focused or scrolled; draws no per-card border.
 */
@Composable
fun Modifier.focusFrameTarget(
    key: Any,
    cornerRadius: Dp,
    state: FocusFrameState? = LocalFocusFrame.current,
    color: Color? = null,
): Modifier {
    if (state == null) return this
    val radiusPx = with(LocalDensity.current) { cornerRadius.toPx() }
    var coords by remember(key) { mutableStateOf<LayoutCoordinates?>(null) }
    var focused by remember(key) { mutableStateOf(false) }
    return this
        .onGloballyPositioned { c ->
            coords = c
            if (focused && c.isAttached) {
                state.focus(key, c.boundsInRoot(), radiusPx, color)
            }
        }
        .onFocusChanged { f ->
            focused = f.isFocused
            if (f.isFocused) {
                coords?.takeIf { it.isAttached }?.let { c ->
                    state.focus(key, c.boundsInRoot(), radiusPx, color)
                }
            } else {
                state.blur(key)
            }
        }
}

/**
 * One drawn focus line for the entire screen: a cream (or ink on Search) rounded outline, 6 px
 * wide and 7 px away from the focused item, sliding with a critically damped 0.24 s spring.
 * Reads animation values only inside [Canvas], avoiding recomposition while sliding.
 */
@Composable
fun SlidingFocusOverlay(
    state: FocusFrameState,
    modifier: Modifier = Modifier,
    defaultColor: Color = LocalBrand.current.focus,
    strokeWidth: Dp = DesignTokens.focusRingWidthTv,
    gap: Dp = DesignTokens.focusRingGapTv,
    active: Boolean = true,
) {
    val context = LocalContext.current
    val reduceMotion = remember(context) { isReduceMotion(context) }
    val density = LocalDensity.current
    val strokePx = with(density) { strokeWidth.toPx() }
    val gapPx = with(density) { gap.toPx() }

    val left = remember { Animatable(0f) }
    val top = remember { Animatable(0f) }
    val width = remember { Animatable(0f) }
    val height = remember { Animatable(0f) }
    val radius = remember { Animatable(0f) }
    val alpha = remember { Animatable(0f) }
    var hasSnapped by remember { mutableStateOf(false) }

    val target = if (active) state.target else null
    val drawColor = target?.color ?: defaultColor

    LaunchedEffect(target, reduceMotion) {
        if (target == null) {
            if (reduceMotion) alpha.snapTo(0f) else alpha.animateTo(0f, tween(120))
            hasSnapped = false
            return@LaunchedEffect
        }
        val r = target.rect
        if (reduceMotion || !hasSnapped) {
            left.snapTo(r.left)
            top.snapTo(r.top)
            width.snapTo(r.width)
            height.snapTo(r.height)
            radius.snapTo(target.cornerRadiusPx)
            hasSnapped = true
            if (reduceMotion) alpha.snapTo(1f) else alpha.animateTo(1f, tween(120))
        } else {
            val spec = TileMotion.springSpec(TileMotion.FOCUS_RESPONSE)
            launch { left.animateTo(r.left, spec) }
            launch { top.animateTo(r.top, spec) }
            launch { width.animateTo(r.width, spec) }
            launch { height.animateTo(r.height, spec) }
            launch { radius.animateTo(target.cornerRadiusPx, spec) }
            launch { alpha.animateTo(1f, tween(100)) }
        }
    }

    Canvas(modifier.fillMaxSize()) {
        val a = alpha.value
        val w = width.value
        val h = height.value
        if (a <= 0.01f || w <= 0f || h <= 0f) return@Canvas
        val outset = gapPx + strokePx / 2f
        val r = (radius.value + gapPx + strokePx / 2f).coerceAtLeast(0f)
        drawRoundRect(
            color = drawColor.copy(alpha = drawColor.alpha * a),
            topLeft = Offset(left.value - outset, top.value - outset),
            size = Size(w + outset * 2f, h + outset * 2f),
            cornerRadius = CornerRadius(r, r),
            style = Stroke(width = strokePx),
        )
    }
}

/**
 * Clickable + long-clickable for Color Tiles items on both TV and phone: on TV it stays focusable
 * immediately and answers D-pad Center / Enter short and long presses as well as touch/semantics.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.tileClickable(
    phone: Boolean,
    role: Role = Role.Button,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
): Modifier {
    val interactions = remember { MutableInteractionSource() }
    if (phone) {
        return this.combinedClickable(
            interactionSource = interactions,
            indication = null,
            role = role,
            onClick = onClick,
            onLongClick = onLongClick,
        )
    }
    var longPressed by remember { mutableStateOf(false) }
    return this
        .onKeyEvent { ev ->
            val confirm = ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter
            if (!confirm) return@onKeyEvent false
            when (ev.type) {
                KeyEventType.KeyDown -> {
                    if (ev.nativeKeyEvent.repeatCount == 0) longPressed = false
                    if (ev.nativeKeyEvent.isLongPress && onLongClick != null) {
                        longPressed = true
                        onLongClick()
                    }
                    true
                }
                KeyEventType.KeyUp -> {
                    val wasLong = longPressed
                    longPressed = false
                    if (!wasLong) onClick()
                    true
                }
                else -> false
            }
        }
        .focusable(interactionSource = interactions)
        .combinedClickable(
            interactionSource = interactions,
            indication = null,
            role = role,
            onClick = onClick,
            onLongClick = onLongClick,
        )
}
