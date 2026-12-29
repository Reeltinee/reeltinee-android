package io.github.reeltinee.app.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Dynamic clip shape reading [progress] inside [createOutline] so tile-to-page growth runs in the
 * graphicsLayer/draw pass without recomposing the page body.
 */
private class TileGrowShape(
    private val origin: () -> Rect?,
    private val progress: () -> Float,
    private val pullPx: () -> Float,
    private val startRadiusPx: Float,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val p = progress().coerceIn(0f, 1f)
        val pull = pullPx().coerceAtLeast(0f)
        val r = origin()
        if ((r == null || p >= 0.999f) && pull <= 0.5f) {
            return Outline.Rectangle(Rect(Offset.Zero, size))
        }
        val q = 1f - p
        val left = (r?.left ?: 0f) * q
        val top = (r?.top ?: 0f) * q
        val w = if (r != null) r.width + (size.width - r.width) * p else size.width
        val h = if (r != null) r.height + (size.height - r.height) * p else size.height
        val rad = maxOf(startRadiusPx * q, if (pull > 0f) (pull * 0.25f).coerceAtMost(32f * density.density) else 0f)
        return Outline.Rounded(RoundRect(left, top, left + w, top + h, CornerRadius(rad, rad)))
    }
}

/** Reverse from the frame the viewer grabbed, even during the opening spring. */
internal fun backProgress(start: Float, gesture: Float, distance: Float): Float =
    start * (1f - gesture.coerceIn(0f, 1f) * distance)

/**
 * Hosts an opened place page growing smoothly out of its [originRect] tile with a 0.45 s critically
 * damped spring, and shrinking back into its tile on Back, Close, pull-down (when content is at
 * top), or Android predictive back. All movement happens in graphicsLayer.
 */
@Composable
fun PlaceStage(
    title: String,
    background: Color,
    foreground: Color,
    originRect: Rect?,
    phone: Boolean,
    /** Whether closing is currently requested (triggers reverse animation before unmount). */
    closing: Boolean,
    /** Horizontal slide direction when switching places from the phone dock (-1, 0, or 1). */
    slideDirection: Int = 0,
    /** Whether this page should draw the standard Color Tiles place header (title + phone close). */
    showHeader: Boolean = true,
    /** False when a route (Detail/Player) covers this place, pausing back handling. */
    handlesBack: Boolean = true,
    /** Bottom inset to keep clear of the phone dock. */
    bottomDockPadding: androidx.compose.ui.unit.Dp = 0.dp,
    onOpaqueChange: (Boolean) -> Unit = {},
    onRequestClose: () -> Unit,
    onClosed: () -> Unit,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val reduceMotion = remember(context) { isReduceMotion(context) }
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val startRadiusPx = with(density) { (if (phone) DesignTokens.tileRadiusPhone else DesignTokens.tileRadiusTv).toPx() }
    val progress = remember { Animatable(if (originRect != null && !reduceMotion && slideDirection == 0) 0f else 1f) }
    val fade = remember { Animatable(if (reduceMotion) 0f else 1f) }
    val slideX = remember { Animatable(if (slideDirection != 0 && !reduceMotion) slideDirection.toFloat() else 0f) }
    var pullY by remember { mutableFloatStateOf(0f) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    // Home stays composed for its focus and geometry. Draw it only while it can show
    // through the opening, closing, slide or interactive Back gesture.
    val opaque = remember {
        androidx.compose.runtime.derivedStateOf {
            progress.value >= 0.999f && slideX.value == 0f && fade.value == 1f && pullY == 0f
        }
    }
    LaunchedEffect(Unit) {
        androidx.compose.runtime.snapshotFlow { opaque.value }.collect { onOpaqueChange(it) }
    }

    // Open movement (interruptible: if [closing] flips mid-flight, reverses cleanly from current progress).
    LaunchedEffect(closing, reduceMotion) {
        if (!closing) {
            if (reduceMotion) {
                progress.snapTo(1f)
                slideX.snapTo(0f)
                fade.animateTo(1f, tween(TileMotion.REDUCE_MOTION_FADE_MS))
            } else {
                launch { progress.animateTo(1f, TileMotion.springSpec(TileMotion.OPEN_RESPONSE)) }
                launch { slideX.animateTo(0f, TileMotion.springSpec(0.36f)) }
                launch { fade.snapTo(1f) }
            }
        } else {
            if (reduceMotion || originRect == null) {
                fade.animateTo(0f, tween(TileMotion.REDUCE_MOTION_FADE_MS))
            } else {
                progress.animateTo(0f, TileMotion.springSpec(TileMotion.OPEN_RESPONSE))
            }
            onClosed()
        }
    }

    // Predictive back on phone: follows the finger interactively, shrinking toward the tile.
    if (phone) {
        PredictiveBackHandler(enabled = handlesBack && !closing) { events ->
            val start = progress.value
            try {
                events.collect { event ->
                    if (!reduceMotion && originRect != null) {
                        val backP = event.progress.coerceIn(0f, 1f)
                        progress.snapTo(backProgress(start, backP, 0.45f))
                        pullY = backP * 120f
                    }
                }
                onRequestClose()
            } catch (e: CancellationException) {
                pullY = 0f
                if (!reduceMotion) {
                    scope.launch { progress.animateTo(1f, TileMotion.springSpec(0.32f)) }
                }
                throw e
            }
        }
    } else {
        BackHandler(enabled = handlesBack && !closing) { onRequestClose() }
    }

    // Pull-down-to-close on phone: only engages when vertical content is at top and never steals horizontal drags.
    val dismissThresholdPx = with(density) { 120.dp.toPx() }
    var pointerDown by remember { mutableStateOf(false) }
    val nestedPull = remember(phone, reduceMotion, closing) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!phone || reduceMotion || closing) return Offset.Zero
                // If already pulling down, pushing back up reduces pullY before scrolling content.
                if (pullY > 0f && available.y < 0f) {
                    val consumed = available.y.coerceAtLeast(-pullY)
                    pullY += consumed
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // Compose also labels keyboard focus scrolling as UserInput. Only a drag can pull the page.
                if (!phone || !pointerDown || reduceMotion || closing || source != NestedScrollSource.UserInput) return Offset.Zero
                // Unconsumed downward scroll means the child scroll container is at its top.
                if (available.y > 0f && kotlin.math.abs(available.y) > kotlin.math.abs(available.x)) {
                    pullY = (pullY + available.y * 0.65f).coerceAtLeast(0f)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!phone || pullY <= 0f) return Velocity.Zero
                if (pullY > dismissThresholdPx || available.y > 900f) {
                    pullY = 0f
                    onRequestClose()
                } else {
                    pullY = 0f
                }
                return available
            }
        }
    }

    val growShape = remember(originRect, startRadiusPx) {
        TileGrowShape(
            origin = { originRect },
            progress = { progress.value },
            pullPx = { pullY },
            startRadiusPx = startRadiusPx,
        )
    }

    val tallTablet = IsTallTablet
    val sidePad = if (phone) (if (tallTablet) 28.dp else 16.dp) else 36.dp
    val titleSizeSp = if (phone) (if (tallTablet) 34f else 30f) else 32f
    val tileTitlePadX = with(density) { (if (phone) (if (tallTablet) 20.dp else 14.dp) else 16.dp).toPx() }
    val tileTitlePadY = with(density) { (if (phone) (if (tallTablet) 14.dp else 10.dp) else 11.dp).toPx() }
    val pageTitleX = with(density) { sidePad.toPx() }
    val pageTitleY = with(density) { (if (phone) 16.dp else 24.dp).toPx() }
    val bodyGlidePx = with(density) { 28.dp.toPx() }

    // Scrim behind the growing/pulling page.
    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .graphicsLayer {
                val p = progress.value
                val pullFade = if (containerSize.height > 0) (1f - (pullY / (containerSize.height * 0.45f)).coerceIn(0f, 1f)) else 1f
                alpha = if (opaque.value) 0f else (p * fade.value * pullFade * 0.55f).coerceIn(0f, 0.55f)
            }
            .background(Color.Black),
    )

    // The place page itself: clip + scale + translate + fade all in graphicsLayer.
    Box(
        Modifier
            .fillMaxSize()
            .testTag("place.stage")
            .then(if (phone) Modifier.nestedScroll(nestedPull) else Modifier)
            .graphicsLayer {
                val h = size.height.coerceAtLeast(1f)
                val pullScale = if (pullY > 0f) (1f - (pullY / h * 0.28f).coerceAtMost(0.22f)) else 1f
                scaleX = pullScale
                scaleY = pullScale
                translationY = pullY * 0.72f
                translationX = slideX.value * size.width
                alpha = fade.value
                shape = growShape
                clip = true
            }
            .background(background)
            // Intercept touches so nothing leaks to Home underneath.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        pointerDown = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }
                    }
                }
            },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .then(if (phone) Modifier.statusBarsPadding() else Modifier)
                .padding(bottom = bottomDockPadding),
        ) {
            if (showHeader) {
                // Header bar: drag down on the header also closes on phone.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .then(
                            if (phone && !reduceMotion) {
                                Modifier.pointerInput(closing) {
                                    detectVerticalDragGestures(
                                        onDragEnd = {
                                            if (pullY > dismissThresholdPx) {
                                                pullY = 0f
                                                onRequestClose()
                                            } else {
                                                pullY = 0f
                                            }
                                        },
                                        onDragCancel = { pullY = 0f },
                                        onVerticalDrag = { _, dragAmount ->
                                            pullY = (pullY + dragAmount * 0.65f).coerceAtLeast(0f)
                                        },
                                    )
                                }
                            } else {
                                Modifier
                            },
                        )
                        .padding(
                            start = sidePad,
                            end = if (phone) (if (tallTablet) 24.dp else 12.dp) else 36.dp,
                            top = if (phone) 12.dp else 20.dp,
                            bottom = if (phone) 8.dp else 8.dp,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Place title glides from the tile's title corner to the page's top-left.
                    Text(
                        text = title,
                        fontFamily = BricolageDisplay,
                        fontSize = titleSizeSp.sp,
                        letterSpacing = (-0.015f * titleSizeSp).sp,
                        color = foreground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .graphicsLayer {
                                val r = originRect
                                val p = progress.value
                                if (r != null && p < 0.999f) {
                                    val q = 1f - p
                                    translationX = (r.left + tileTitlePadX - pageTitleX) * q
                                    translationY = (r.top + tileTitlePadY - pageTitleY) * q
                                }
                            },
                    )
                    if (phone) {
                        val closeBg = if (foreground == LocalBrand.current.tileSearchText) Color.Black.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.24f)
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(closeBg)
                                .graphicsLayer {
                                    alpha = ((progress.value - 0.5f) / 0.4f).coerceIn(0f, 1f)
                                }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = onRequestClose,
                                )
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "Close $title"
                                }
                                .testTag("place.close"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Outlined.KeyboardArrowDown,
                                contentDescription = null,
                                tint = foreground,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                }
            }
            // Body content fades in after 40% of the tile's growth, purely in graphicsLayer.
            val transitionState = remember(originRect) { PlaceTransitionState(originRect) { progress.value } }
            CompositionLocalProvider(LocalPlaceTransition provides transitionState) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .then(
                            if (showHeader) {
                                Modifier.graphicsLayer {
                                    val p = progress.value
                                    val bodyP = if (p >= 0.999f) 1f else ((p - 0.4f) / 0.6f).coerceIn(0f, 1f)
                                    alpha = bodyP
                                    translationY = (1f - bodyP) * bodyGlidePx
                                }
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    content()
                }
            }
        }
    }
}
