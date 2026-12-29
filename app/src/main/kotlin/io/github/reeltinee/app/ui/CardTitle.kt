package io.github.reeltinee.app.ui

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextDirectionHeuristics
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal enum class Highlight { Focus, Hover, Press }

/** Keep the other highlights when a newer one takes over, so the last one still present resumes. */
internal class CardHighlights {
    private val owners = linkedMapOf<Highlight, CardHighlight>()

    fun update(card: CardHighlight, source: Highlight, present: Boolean) {
        if (!present && owners[source] !== card) return
        val previous = owners.values.lastOrNull()
        owners.remove(source)
        if (present) owners[source] = card
        val current = owners.values.lastOrNull()
        if (previous !== current) {
            previous?.active = false
            current?.active = true
        }
    }
}

internal val LocalCardHighlights = staticCompositionLocalOf<CardHighlights> { error("Missing card highlights") }
internal val LocalWrapTitles = staticCompositionLocalOf { false }

@Composable
internal fun wrapTitles(): Boolean {
    val context = LocalContext.current
    var wrap by remember(context) { mutableStateOf(isReduceMotion(context)) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { wrap = isReduceMotion(context) }
        }
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        context.contentResolver.registerContentObserver(uri, false, observer)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return wrap
}

internal class CardHighlight(private val highlights: CardHighlights) {
    var active by mutableStateOf(false)

    fun set(source: Highlight, present: Boolean) = highlights.update(this, source, present)
}

@Composable
internal fun rememberCardHighlight(): CardHighlight {
    val highlights = LocalCardHighlights.current
    val card = remember(highlights) { CardHighlight(highlights) }
    DisposableEffect(card) {
        onDispose { Highlight.entries.forEach { card.set(it, false) } }
    }
    return card
}

/** A mouse click has no hold timeout. Keep it out of the touch menu's long-press detector. */
@Composable
internal fun Modifier.cardClickable(phone: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)?): Modifier {
    val click by rememberUpdatedState(onClick)
    val target = if (onLongClick == null) this else pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            if (down.type == PointerType.Mouse && currentEvent.buttons.isPrimaryPressed) {
                down.consume()
                val up = waitForUpOrCancellation(pass = PointerEventPass.Initial) ?: return@awaitEachGesture
                up.consume()
                click()
            }
        }
    }
    return target.tileClickable(phone, onClick = onClick, onLongClick = onLongClick)
}

private const val HOLD_MILLIS = 500L

/** Only a finger's hold cancels the tap on release. Menus still see the down and lists keep all drag events. */
internal fun Modifier.trackCard(card: CardHighlight): Modifier =
    onFocusChanged { card.set(Highlight.Focus, it.hasFocus) }
        .pointerInput(card) {
            try {
                awaitPointerEventScope {
                    var downAt: Long? = null
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        when (event.type) {
                            PointerEventType.Enter -> card.set(Highlight.Hover, true)
                            PointerEventType.Press -> {
                                if (downAt == null) downAt = event.changes.first().uptimeMillis
                                card.set(Highlight.Press, true)
                            }
                            PointerEventType.Release -> {
                                val start = downAt
                                if (start != null) {
                                    for (change in event.changes) {
                                        if (change.type == PointerType.Touch && !change.pressed &&
                                            change.uptimeMillis - start >= HOLD_MILLIS
                                        ) change.consume()
                                    }
                                }
                                if (event.changes.none { it.pressed }) {
                                    downAt = null
                                    card.set(Highlight.Press, false)
                                }
                            }
                            PointerEventType.Exit, PointerEventType.Scroll -> {
                                card.set(Highlight.Hover, false)
                                card.set(Highlight.Press, false)
                            }
                            PointerEventType.Move -> {
                                val moved = awaitPointerEvent(PointerEventPass.Final)
                                // A scrolling parent has canceled the click. Leave it the up event for flinging.
                                if (moved.changes.any { it.pressed && it.isConsumed }) downAt = null
                                if (downAt == null || moved.changes.any {
                                    it.pressed && (it.position.x !in 0f..size.width.toFloat() ||
                                        it.position.y !in 0f..size.height.toFloat())
                                }) card.set(Highlight.Press, false)
                            }
                        }
                    }
                }
            } finally {
                card.set(Highlight.Hover, false)
                card.set(Highlight.Press, false)
            }
        }

/** The button speaks the full title once. Measure the printed line at the reader's chosen size. */
@Composable
internal fun CardTitle(title: String, color: Color, card: CardHighlight) {
    HighlightedTitle(
        title, color, card.active, if (LocalPhone.current) 15.sp else 14.sp,
        spokenByParent = true,
    )
}

/** A guide cursor or a focused control can highlight a title without adding another focus target. */
@Composable
internal fun HighlightedTitle(
    title: String,
    color: Color,
    active: Boolean,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    family: FontFamily = Bricolage,
    weight: FontWeight = FontWeight.SemiBold,
    spokenByParent: Boolean = false,
    fill: Boolean = true,
) {
    val phone = LocalPhone.current
    val wrap = LocalWrapTitles.current
    val span = if (fill) Modifier.fillMaxWidth() else Modifier
    // Use the first strong character, even when the app reads the other way.
    val rtl = remember(title) { TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(title, 0, title.length) }
    var width by remember { mutableIntStateOf(0) }
    var textWidth by remember { mutableIntStateOf(0) }
    val overflow = if (wrap || width == 0) 0 else (textWidth - width).coerceAtLeast(0)
    val highlighted = overflow > 0 && active && !LocalCovered.current && LocalWindowInfo.current.isWindowFocused
    var visible by remember(highlighted) { mutableStateOf(false) }
    val offset = if (highlighted && visible) {
        val speed = with(LocalDensity.current) { (if (phone) 30.dp else 60.dp).toPx() }
        val travel = remember(title, overflow, speed) { Animatable(0f) }
        LaunchedEffect(travel) {
            val duration = (1000f * overflow / speed).roundToInt().coerceAtLeast(1)
            while (true) {
                delay(1_000)
                travel.animateTo(overflow.toFloat(), tween(duration, easing = LinearEasing))
                delay(1_000)
                travel.snapTo(0f)
            }
        }
        travel
    } else null

    Box(
        modifier.then(span).onSizeChanged { width = it.width }.clipToBounds()
            .then(if (highlighted) Modifier.onGloballyPositioned { visible = !it.boundsInWindow().isEmpty } else Modifier)
            .then(if (overflow > 0) Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val x = offset?.value ?: 0f
                    val fade = 14.dp.toPx().coerceAtMost(size.width / 3)
                    val clippedLeft = if (rtl) overflow - x else x
                    if (clippedLeft > 0) drawRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), endX = fade),
                        blendMode = BlendMode.DstIn,
                    )
                    if (clippedLeft < overflow) drawRect(
                        Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - fade, endX = size.width),
                        blendMode = BlendMode.DstIn,
                    )
                } else Modifier),
    ) {
        Text(
            if (wrap) title else title.replace('\n', ' ').replace('\r', ' '),
            modifier = Modifier
                .then(if (wrap) Modifier else span
                    .wrapContentWidth(if (rtl) AbsoluteAlignment.Right else AbsoluteAlignment.Left, unbounded = true)
                    .onSizeChanged { textWidth = it.width }
                    .absoluteOffset {
                        val x = (offset?.value ?: 0f).roundToInt()
                        IntOffset(if (rtl) x else -x, 0)
                    })
                .then(if (spokenByParent) Modifier.semantics { hideFromAccessibility() } else Modifier),
            fontFamily = family,
            fontWeight = weight,
            fontSize = fontSize,
            lineHeight = 1.2.em,
            color = color,
            maxLines = if (wrap) Int.MAX_VALUE else 1,
        )
    }
}
