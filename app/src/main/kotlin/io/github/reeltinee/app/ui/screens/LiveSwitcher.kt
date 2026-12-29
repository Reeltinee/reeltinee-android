package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Sports
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.ui.ArtSize
import io.github.reeltinee.app.ui.Bricolage
import io.github.reeltinee.app.ui.FocusFrameState
import io.github.reeltinee.app.ui.HighlightedTitle
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalFocusFrame
import io.github.reeltinee.app.ui.LocalDvrEnabled
import io.github.reeltinee.app.ui.LocalSportsAvailable
import io.github.reeltinee.app.ui.RemoteImage
import io.github.reeltinee.app.ui.SlidingFocusOverlay
import io.github.reeltinee.app.ui.focusFrameTarget
import io.github.reeltinee.app.ui.tileClickable
import java.time.Instant

/**
 * Color Tiles TV live channel list beside the shifted picture: Guide, Sports, Recordings,
 * Save/Saved, Controls, and Leave live TV along the top, with the channels standing at
 * the left under one sliding focus line. Selecting a channel tunes it and returns to full screen;
 * Left switches into categories; Right or Back returns to full screen.
 */
@Composable
internal fun ChannelSwitcher(
    initial: List<Channel>,
    playing: String?,
    saved: Boolean,
    now: Instant,
    modifier: Modifier = Modifier,
    tv: LiveTv?,
    pages: LiveTv?,
    onPick: (Channel, List<Channel>, LiveTv?) -> Unit,
    onGuide: () -> Unit,
    onToggleSave: () -> Unit,
    onControls: (() -> Unit)?,
    onLeave: () -> Unit,
    onOpenSports: (() -> Unit)? = null,
    onOpenRecordings: (() -> Unit)? = null,
    onClose: () -> Unit,
) {
    val brand = LocalBrand.current
    val sports = LocalSportsAvailable.current
    val recordings = LocalDvrEnabled.current != false
    val focusFrame = remember { FocusFrameState() }
    var categories by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }

    val listFocus = remember { FocusRequester() }
    val currentChannelFocus = remember { FocusRequester() }
    val firstActionFocus = remember { FocusRequester() }
    val firstCategoryFocus = remember { FocusRequester() }

    LaunchedEffect(tv, categories) { if (categories) tv?.start() }

    var browsing by remember { mutableStateOf(false) }
    val rows = tv?.rows
    // Search, Saved and a game can be a prefix of All channels by coincidence.
    // Only the list that supplied the rows may extend them.
    val paging = if (browsing) tv else pages
    val lineup = remember(initial, rows, browsing) {
        if (browsing && !rows.isNullOrEmpty()) tv!!.lineup() else initial
    }
    var schedule by remember { mutableStateOf<Channel?>(null) }
    schedule?.let { channel ->
        ChannelSchedule(
            channel, paging?.snapshot() ?: ChannelLineup.fixed(lineup),
            dismiss = { schedule = null }, watch = { onPick(channel, lineup, paging) },
        )
    }
    androidx.activity.compose.BackHandler(categories) {
        choosing = false
        categories = false
    }
    LaunchedEffect(rows, choosing, categories) {
        if (!categories || !choosing || rows == null) return@LaunchedEffect
        choosing = false
        if (rows.isNotEmpty()) {
            browsing = true
            categories = false
        }
    }

    val focusAt = remember(lineup, playing) { lineup.indexOfFirst { it.ref == playing }.coerceAtLeast(0) }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (focusAt - 3).coerceAtLeast(0))

    // A later page can bring the playing row into a list that already has focus.
    // Follow it once, unless the viewer has started navigating in the meantime.
    var moved by remember(categories) { mutableStateOf(false) }
    LaunchedEffect(lineup.firstOrNull()?.ref, categories, focusAt, moved) {
        if (!categories && !moved) {
            if (lineup.isNotEmpty()) state.scrollToItem((focusAt - 3).coerceAtLeast(0))
            repeat(4) {
                withFrameNanos { }
                if (runCatching { currentChannelFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            }
        }
    }
    LaunchedEffect(state, paging, categories) {
        if (paging == null || categories) return@LaunchedEffect
        snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to state.layoutInfo.totalItemsCount }.collect { (last, total) ->
            if (last >= total - NEAR_END) paging.loadMore()
        }
    }

    CompositionLocalProvider(LocalFocusFrame provides focusFrame) {
        Box(
            modifier
                .fillMaxSize()
                .onGloballyPositioned { focusFrame.setHost(it) }
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        (event.key == Key.DirectionUp || event.key == Key.DirectionDown)
                    ) moved = true
                    false
                }
                .testTag("switcher"),
        ) {
            // Top action bar: Guide, Sports, Recordings, Save/Saved, Controls, Leave live TV.
            LazyRow(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 36.dp, end = 36.dp, top = 26.dp)
                    .focusGroup()
                    .focusRestorer(firstActionFocus)
                    .focusProperties {
                        down = listFocus
                    },
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item(key = "guide") {
                    LiveActionButton(
                        label = "Guide",
                        icon = Icons.Outlined.GridView,
                        focusKey = "live.act.guide",
                        focusFrame = focusFrame,
                        onClick = onGuide,
                        modifier = Modifier.focusRequester(firstActionFocus).testTag("live.action.guide"),
                    )
                }
                if (sports && onOpenSports != null) {
                    item(key = "sports") {
                        LiveActionButton(
                            label = "Sports",
                            icon = Icons.Outlined.Sports,
                            focusKey = "live.act.sports",
                            focusFrame = focusFrame,
                            onClick = onOpenSports,
                            modifier = Modifier.testTag("live.action.sports"),
                        )
                    }
                }
                if (recordings && onOpenRecordings != null) {
                    item(key = "recordings") {
                        LiveActionButton(
                            label = "Recordings",
                            icon = Icons.Outlined.VideoLibrary,
                            focusKey = "live.act.recordings",
                            focusFrame = focusFrame,
                            onClick = onOpenRecordings,
                            modifier = Modifier.testTag("live.action.recordings"),
                        )
                    }
                }
                item(key = "save") {
                    LiveActionButton(
                        label = if (saved) "Saved" else "Save",
                        icon = if (saved) Icons.Filled.Check else Icons.Outlined.Add,
                        focusKey = "live.act.save",
                        focusFrame = focusFrame,
                        onClick = onToggleSave,
                        modifier = Modifier.testTag("live.action.save"),
                    )
                }
                if (onControls != null) item(key = "controls") {
                    LiveActionButton(
                        label = "Controls",
                        icon = Icons.Outlined.Tune,
                        focusKey = "live.act.controls",
                        focusFrame = focusFrame,
                        onClick = onControls,
                        modifier = Modifier.testTag("live.action.controls"),
                    )
                }
                item(key = "leave") {
                    LiveActionButton(
                        label = "Leave live TV",
                        icon = Icons.Filled.Stop,
                        focusKey = "live.act.leave",
                        focusFrame = focusFrame,
                        onClick = onLeave,
                        modifier = Modifier.testTag("live.action.leave"),
                    )
                }
            }

            // Left column: channels (or categories when Left is pressed).
            Column(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 36.dp, top = 80.dp, bottom = 20.dp)
                    .width(326.dp)
                    .fillMaxHeight()
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            Key.DirectionLeft -> { if (!categories && tv != null) categories = true; true }
                            Key.DirectionRight -> { if (categories) { choosing = false; categories = false } else onClose(); true }
                            else -> false
                        }
                    },
            ) {
                if (categories && tv != null) {
                    val entries = tv.entries
                    LaunchedEffect(Unit) {
                        withFrameNanos { }
                        runCatching { firstCategoryFocus.requestFocus() }
                    }
                    Text(
                        "Categories",
                        fontFamily = Bricolage,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = brand.textMuted,
                        modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
                    )
                    tv.message?.let { Text(it, color = brand.textMuted) }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().focusRequester(listFocus).focusRestorer().focusGroup()
                            .focusProperties { up = firstActionFocus },
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        itemsIndexed(entries, key = { _, e -> e.id ?: "\u0000all" }) { i, e ->
                            SwitcherRow(
                                modifier = Modifier
                                    .then(if (i == 0) Modifier.focusRequester(firstCategoryFocus) else Modifier)
                                    .focusFrameTarget("sw.cat.${e.id ?: "all"}", 10.dp, focusFrame),
                                tag = "switcher.category.${e.id ?: "all"}",
                                current = e.id == tv.category,
                                onClick = {
                                    choosing = true
                                    tv.choose(e.id)
                                },
                            ) { focused ->
                                HighlightedTitle(e.name, brand.text, focused, 15.sp, modifier = Modifier.weight(1f))
                                e.count?.let {
                                    Text(
                                        "$it",
                                        fontFamily = Bricolage,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 13.sp,
                                        color = brand.textMuted,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = state,
                        modifier = Modifier.fillMaxSize().focusRequester(listFocus).focusRestorer().focusGroup()
                            .focusProperties { up = firstActionFocus },
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                    ) {
                        itemsIndexed(lineup, key = { _, c -> c.ref }) { i, c ->
                            val isCurrent = c.ref == playing
                            val prog = c.now
                            val mainTitle = prog?.title?.takeIf { it.isNotBlank() } ?: c.title
                            val subLine = listOfNotNull(c.numberText, c.title).joinToString(" ")
                            val progress = prog?.let { LiveTv.progress(it, now) }
                            SwitcherRow(
                                modifier = Modifier
                                    .then(if (i == focusAt) Modifier.focusRequester(currentChannelFocus) else Modifier)
                                    .focusFrameTarget("sw.ch.${c.ref}", 10.dp, focusFrame),
                                tag = "switcher.channel.${c.ref}",
                                current = isCurrent,
                                onClick = { onPick(c, lineup, paging) },
                                onLongClick = { schedule = c },
                            ) { focused ->
                                Box(Modifier.size(40.dp, 28.dp), contentAlignment = Alignment.Center) {
                                    if (!c.image.isNullOrBlank()) {
                                        RemoteImage(c.image, Modifier.fillMaxSize(), ContentScale.Fit, size = ArtSize.Logo)
                                    } else {
                                        Icon(Icons.Outlined.LiveTv, contentDescription = null, tint = brand.textMuted, modifier = Modifier.size(20.dp))
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    HighlightedTitle(mainTitle, brand.text, focused && !state.isScrollInProgress, 15.sp, weight = FontWeight.Bold)
                                    HighlightedTitle(subLine, brand.textMuted, false, 12.5.sp, weight = FontWeight.Medium)
                                    if (progress != null) {
                                        Spacer(Modifier.height(5.dp))
                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .height(3.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(brand.text.copy(alpha = 0.22f)),
                                        ) {
                                            Box(
                                                Modifier
                                                    .fillMaxHeight()
                                                    .fillMaxWidth(progress)
                                                    .background(brand.text),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            SlidingFocusOverlay(
                state = focusFrame,
                defaultColor = brand.focus,
                active = true,
            )
        }
    }
}

private const val NEAR_END = 10

/** Whether [lineup] is Live TV's shown rows (or their first pages), in their order. */
internal fun followsRows(lineup: List<Channel>, rows: List<String>?): Boolean =
    rows != null && lineup.isNotEmpty() && lineup.size <= rows.size && lineup.indices.all { lineup[it].ref == rows[it] }

@Composable
private fun LiveActionButton(
    label: String,
    icon: ImageVector,
    focusKey: String,
    focusFrame: FocusFrameState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val brand = LocalBrand.current
    Row(
        modifier
            .height(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(brand.surfaceRaised)
            .focusFrameTarget(focusKey, 10.dp, focusFrame)
            .tileClickable(phone = false, onClick = onClick)
            .padding(horizontal = 14.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = label
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = brand.text, modifier = Modifier.size(16.dp))
        Text(
            label,
            fontFamily = Bricolage,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            color = brand.text,
            maxLines = 1,
        )
    }
}

@Composable
private fun SwitcherRow(
    modifier: Modifier,
    tag: String,
    current: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    content: @Composable RowScope.(Boolean) -> Unit,
) {
    val brand = LocalBrand.current
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(10.dp))
            .background(if (current) brand.surfaceRaised.copy(alpha = 0.85f) else Color.Transparent)
            .tileClickable(phone = false, onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        content = { content(focused) },
    )
}
