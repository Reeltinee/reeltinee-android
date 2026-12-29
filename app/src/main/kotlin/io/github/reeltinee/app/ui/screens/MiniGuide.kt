package io.github.reeltinee.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.GuideRow
import io.github.reeltinee.app.api.Programme
import io.github.reeltinee.app.ui.Format
import io.github.reeltinee.app.ui.HighlightedTitle
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.load
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant

internal const val MINI_GUIDE_IDLE_MS = 15_000L

/** The cursor follows a time across channels, even when programs start at different times. */
internal class MiniWindow(val now: Instant) {
    val start: Instant = floorHalfHour(now)
    val end: Instant = start.plusSeconds(7200)

    // A later page may hold the playing channel or its neighbor. Until then OK has no target.
    fun opening(rows: List<GuideRow>, playing: String?, step: Int, hasMore: Boolean = false): Int? {
        val index = rows.indexOfFirst { it.channel.ref == playing }
        if (hasMore && (index < 0 || index + step > rows.lastIndex)) return null
        return if (index < 0) 0 else (index + step).coerceIn(0, rows.lastIndex)
    }

    fun visible(size: Int, index: Int): IntRange {
        val top = (index - 1).coerceIn(0, (size - 3).coerceAtLeast(0))
        return top until minOf(top + 3, size)
    }

    fun blocks(row: GuideRow): List<Programme> =
        GuideWindow.overlapping(row.programmes.ifEmpty { listOfNotNull(row.channel.now) }, now, end)

    fun selected(row: GuideRow, at: Instant): Programme? {
        val items = blocks(row)
        return items.firstOrNull { it.stopAt > at } ?: items.lastOrNull()
    }

    fun move(row: GuideRow, at: Instant, step: Int): Instant {
        val items = blocks(row)
        val current = selected(row, at) ?: return now
        val target = items.getOrNull(items.indexOf(current) + step) ?: return at
        return maxOf(now, target.startAt)
    }

    fun fraction(at: Instant) = (Duration.between(start, at).toMillis() / 7_200_000f).coerceIn(0f, 1f)
}

/** An overlay with its own key focus. It never owns a player or sends a tune while browsing. */
@Composable
internal fun MiniGuide(
    initial: ChannelLineup,
    pages: LiveTv?,
    playing: String?,
    step: Int,
    onInput: () -> Unit,
    onClose: () -> Unit,
    onPick: (Channel, ChannelLineup) -> Unit,
    onZap: (Int) -> Unit,
    onPlayPause: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    val window = remember { MiniWindow(Instant.now()) }
    val scope = rememberCoroutineScope()
    val tv = LocalLiveTv.current
    val other = remember(tv) { tv?.browser(scope) }
    var changedGroup by remember { mutableStateOf(false) }
    var group by remember { mutableStateOf<Int?>(null) }
    val source = if (changedGroup) other else pages
    val list = if (changedGroup && other != null) other.snapshot() else initial
    val rows = list.rows
    val categories = other?.categories.orEmpty().ifEmpty { tv?.categories.orEmpty() }
    val groups = remember(categories) {
        guideGroups(categories, sports = false, recordings = false, editable = false)
    }
    var movedTo by remember { mutableStateOf<Int?>(null) }
    // The remote can send several keys between frames. Read the updated position for each
    // event so repeated arrows accumulate and Select tunes the row they reached.
    val opening = window.opening(rows, playing, step, list.cursor != null)
    fun currentIndex(): Int? {
        // A second Select during a category change must not tune from the previous rows.
        if (changedGroup && other?.category != list.category) return null
        return (movedTo ?: opening)?.coerceAtMost(rows.lastIndex.coerceAtLeast(0))
    }
    val cursor = currentIndex()
    val index = cursor ?: 0
    var at by remember { mutableStateOf(window.now) }
    var presses by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(presses) {
        delay(MINI_GUIDE_IDLE_MS)
        onClose()
    }
    BackHandler { onInput(); onClose() }
    LaunchedEffect(source, cursor, rows.size, list.cursor) {
        if (cursor == null || index >= rows.size - GuidePaging.AHEAD) source?.loadMore()
    }

    // Search and Saved can hand off just channel names. Fill in the visible rows from the
    // same guide query, also when a long play has outlasted the original guide window.
    val client = LocalServices.current.client
    val nav = LocalNav.current
    val extra = remember(list.category) { mutableStateMapOf<String, GuideRow>() }
    val visible = if (cursor == null) emptyList() else window.visible(rows.size, index).map { rows[it] }
    if (list.to == null || list.to < window.end) {
        LaunchedEffect(visible, list.category) {
            val missing = visible.map { it.channel.ref }.filterNot { it in extra }
            val category = list.category.takeUnless { personalGuideGroup(it) || it == LiveTv.YOURS }
            nav.load {
                GuidePaging.personal(missing) { page ->
                    client.guide(window.start, window.end, category, page, GuidePaging.PAGE)
                }
            }.onSuccess { fresh -> fresh.forEach { extra[it.channel.ref] = it } }
        }
    }
    val shown = visible.map { extra[it.channel.ref] ?: it }
    fun currentRow() = currentIndex()?.let { rows.getOrNull(it) }?.let { extra[it.channel.ref] ?: it }
    val row = currentRow()
    val selected = row?.let { window.selected(it, at) }
    val entry = group?.let { groups.getOrNull(it) }

    fun select() {
        val target = group?.let { groups.getOrNull(it) }
        if (target != null && other != null) {
            if (target.category != list.category) {
                changedGroup = true
                movedTo = 0
                at = window.now
                other.choose(target.category)
            }
            group = null
        } else {
            val picked = currentRow() ?: return
            onPick(picked.channel.copy(now = LiveTv.on(picked, window.now) ?: picked.channel.now), list)
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().focusRequester(focus)
            .onPreviewKeyEvent { event ->
                if (event.key == Key.Back) return@onPreviewKeyEvent false
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                onInput()
                presses++
                val position = currentIndex()
                when (event.key) {
                    Key.Escape -> onClose()
                    Key.ChannelUp -> onZap(1)
                    Key.ChannelDown -> onZap(-1)
                    Key.MediaPlayPause, Key.Spacebar -> onPlayPause()
                    Key.DirectionUp -> if (group == null && position != null) {
                        if (position > 0) movedTo = position - 1
                        else if (other != null) {
                            other.start()
                            group = groups.indexOfFirst { it.category == list.category }.coerceAtLeast(0)
                        }
                    }
                    Key.DirectionDown -> when {
                        group != null -> group = null
                        position != null && position < rows.lastIndex -> movedTo = position + 1
                        else -> source?.loadMore()
                    }
                    Key.DirectionLeft, Key.DirectionRight -> {
                        val direction = if (event.key == Key.DirectionLeft) -1 else 1
                        val current = group
                        if (current != null) group = (current + direction).coerceIn(0, groups.lastIndex.coerceAtLeast(0))
                        else currentRow()?.let { at = window.move(it, at, direction) }
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> select()
                    else -> return@onPreviewKeyEvent false
                }
                true
            }
            .focusable()
            .pointerInput(Unit) { detectTapGestures { onClose() } },
        contentAlignment = Alignment.BottomCenter,
    ) {
        val headingLimit = maxHeight / 2
        val short = maxHeight < 440.dp
        val compact = maxHeight < 300.dp
        val title = selected?.title ?: row?.channel?.title ?: source?.message ?: "Loading the guide"
        val info = listOfNotNull(row?.channel?.numberText, row?.channel?.title?.takeIf { selected != null },
            selected?.let { Format.span(it.startAt, it.stopAt) }).joinToString("  ")
        val heading = entry?.let { "‹  ${it.label}  ›" } ?: listOf(title, info).filter { it.isNotBlank() }.joinToString("   ·   ")
        val brand = LocalBrand.current
        val phone = LocalPhone.current
        Column(
            Modifier.fillMaxWidth().background(brand.background).navigationBarsPadding()
                .padding(horizontal = if (phone) 12.dp else 36.dp, vertical = if (short) 4.dp else 8.dp)
                .testTag("live.miniGuide")
                .clearAndSetSemantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = heading
                    if (entry != null || row != null) {
                        onClick(if (entry == null) "Watch live" else "Show channels") { select(); true }
                    }
                },
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            // A wrapped heading must leave room for the highlighted channel.
            HighlightedTitle(heading, brand.text, true, 17.sp,
                modifier = Modifier.heightIn(max = headingLimit).testTag("mini.heading"))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val channelWidth = maxWidth * (if (phone) 0.27f else 0.18f)
                val gridWidth = maxWidth - channelWidth
                val narrow = gridWidth < 360.dp || short
                val rowHeight = with(LocalDensity.current) { if (narrow) 21.sp.toDp() else 38.sp.toDp() }
                val clockHeight = with(LocalDensity.current) { 15.sp.toDp() }
                // In a short phone window at large font scales, the last row can be entirely
                // below the video. Keep the selection even when its neighbors do not fit.
                val fits = (rowHeight + 3.dp) * shown.size - 3.dp <= maxHeight
                val displayed = if (fits) shown else listOfNotNull(row)
                val showClock = !compact && (rowHeight + 3.dp) * displayed.size + clockHeight <= maxHeight
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (showClock) Row(Modifier.padding(start = channelWidth).fillMaxWidth()) {
                        for (i in 0 until 4 step (if (gridWidth < 360.dp) 2 else 1)) {
                            Text(Format.time(window.start.plusSeconds(1800L * i)), color = brand.textMuted,
                                fontSize = 12.sp, lineHeight = 15.sp, modifier = Modifier.weight(1f))
                        }
                    }
                    displayed.forEach { item ->
                        MiniRow(item, window, channelWidth, gridWidth, rowHeight, narrow, item.channel.ref == playing,
                            highlighted = entry == null && item == row, selected = selected)
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniRow(
    row: GuideRow,
    window: MiniWindow,
    channelWidth: Dp,
    gridWidth: Dp,
    height: Dp,
    narrow: Boolean,
    playing: Boolean,
    highlighted: Boolean,
    selected: Programme?,
) {
    val brand = LocalBrand.current
    val shape = RoundedCornerShape(7.dp)
    Row(Modifier.fillMaxWidth().height(height).testTag("mini.row.${row.channel.ref}")) {
        Box(
            Modifier.width(channelWidth).padding(end = 4.dp).fillMaxHeight().clip(shape)
                .background(if (playing) brand.guideNow else brand.surfaceRaised).padding(horizontal = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            HighlightedTitle(listOfNotNull(row.channel.numberText, row.channel.title).joinToString("  "), brand.text, false, 13.sp)
        }
        Box(Modifier.width(gridWidth).fillMaxHeight()) {
            val nowX = gridWidth * window.fraction(window.now)
            GuideNowLine(nowX)
            val blocks = window.blocks(row)
            val cells: List<Programme?> = if (blocks.isEmpty()) listOf(null) else blocks
            for (p in cells) {
                val x = gridWidth * window.fraction(p?.startAt ?: window.start)
                val end = gridWidth * window.fraction(p?.stopAt ?: window.end)
                val width = (end - x - 4.dp).coerceAtLeast(1.dp)
                val active = highlighted && selected == p
                val ink = if (active) brand.background else brand.text
                Box(
                    Modifier.offset(x = x).width(width).fillMaxHeight().clip(shape)
                        .background(if (active) brand.focus else guideCellColor(p == null || p.onAt(window.now)))
                        .then(if (active) Modifier.testTag("mini.selected.${row.channel.ref}") else Modifier),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (nowX >= x && nowX <= end) GuideNowLine(nowX - x)
                    Column(Modifier.padding(horizontal = 7.dp)) {
                        HighlightedTitle(p?.title ?: guideFallbackTitle(row.channel), ink, false, 14.sp)
                        if (!narrow && p != null && width > 135.dp) {
                            Text(Format.span(p.startAt, p.stopAt), color = ink, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
