package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.ui.ArtSize
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.RemoteImage

/**
 * The fullscreen player's channel switcher (Fjord parity, section A): a list over the left of
 * the picture that never stops it. Select switches channel and the list stays; Left opens the
 * categories (a chosen one starts at its first channel); Right or Back closes it.
 */
@Composable
internal fun ChannelSwitcher(
    lineup: List<Channel>,
    playing: String?,
    modifier: Modifier,
    onPick: (Channel) -> Unit,
    onLineup: (List<Channel>) -> Unit,
    onClose: () -> Unit,
) {
    val brand = LocalBrand.current
    val tv = LocalLiveTv.current
    var categories by remember { mutableStateOf(false) }
    // A category chosen here: its channels replace the list once they come.
    var waitingFor by remember { mutableStateOf<Int?>(null) }
    val current = remember { FocusRequester() }
    val firstCategory = remember { FocusRequester() }
    // Live TV started from Home, the guide or Sports: the categories and favorites load here too.
    LaunchedEffect(tv) { tv?.start() }
    // The list is Live TV's shown category (from Channels, or chosen here): it pages on like Channels.
    val follows = tv != null && followsRows(lineup, tv.rows?.map { it.channel.ref })
    LaunchedEffect(tv?.rows?.size) {
        val rows = tv?.rows ?: return@LaunchedEffect
        if (rows.size > lineup.size && followsRows(lineup, rows.map { it.channel.ref })) onLineup(tv.lineup())
    }
    LaunchedEffect(tv?.loads, waitingFor) {
        val w = waitingFor ?: return@LaunchedEffect
        if (tv == null || tv.loads == w || tv.rows == null) return@LaunchedEffect
        waitingFor = null
        val next = tv.lineup()
        if (next.isNotEmpty()) {
            onLineup(next)
            onPick(next.first())
        }
        categories = false
    }
    Column(
        modifier.fillMaxHeight().width(360.dp).background(brand.background.copy(alpha = 0.92f)).padding(start = 32.dp, end = 16.dp, top = 28.dp, bottom = 20.dp)
            .testTag("switcher")
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionLeft -> { if (!categories && tv != null) categories = true; true }
                    Key.DirectionRight -> { if (categories) categories = false else onClose(); true }
                    else -> false
                }
            },
    ) {
        Text(if (categories) "CATEGORIES" else "CHANNELS", style = MaterialTheme.typography.labelSmall, color = brand.textMuted, modifier = Modifier.padding(bottom = 8.dp))
        if (categories && tv != null) {
            val entries = remember(tv.categories, tv.favorites, tv.recent) { categoryEntries(tv.categories, tv.favorites.size, tv.recent.size) }
            LaunchedEffect(Unit) { withFrameNanos { }; runCatching { firstCategory.requestFocus() } }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                itemsIndexed(entries, key = { _, e -> e.id ?: "\u0000all" }) { i, e ->
                    SwitcherRow(
                        if (i == 0) Modifier.focusRequester(firstCategory) else Modifier, "switcher.category.${e.id ?: "all"}",
                        onClick = {
                            val shown = tv.lineup()
                            if (e.id == tv.category && tv.rows != null && shown.isNotEmpty()) {
                                // Already loaded: its channels at once.
                                onLineup(shown)
                                onPick(shown.first())
                                categories = false
                            } else {
                                waitingFor = tv.loads
                                tv.choose(e.id)
                            }
                        },
                    ) {
                        Text(e.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        e.count?.let { Text("$it", style = MaterialTheme.typography.bodySmall, color = brand.textMuted) }
                    }
                }
            }
            return@Column
        }
        val state = rememberLazyListState(initialFirstVisibleItemIndex = (lineup.indexOfFirst { it.ref == playing } - 3).coerceAtLeast(0))
        // A new list takes focus to the channel playing; a page added at its end leaves focus where it is.
        LaunchedEffect(lineup.firstOrNull()?.ref) { withFrameNanos { }; runCatching { current.requestFocus() } }
        LaunchedEffect(state, follows) {
            if (!follows) return@LaunchedEffect
            snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to state.layoutInfo.totalItemsCount }.collect { (last, total) ->
                if (last >= total - NEAR_END) tv?.loadMore()
            }
        }
        val focusAt = lineup.indexOfFirst { it.ref == playing }.coerceAtLeast(0)
        LazyColumn(state = state, verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            itemsIndexed(lineup, key = { _, c -> c.ref }) { i, c ->
                SwitcherRow(if (i == focusAt) Modifier.focusRequester(current) else Modifier, "switcher.channel.${c.ref}", onClick = { onPick(c) }) {
                    Text(c.numberText ?: "", style = MaterialTheme.typography.labelLarge, color = brand.textMuted, maxLines = 1, modifier = Modifier.width(36.dp))
                    Box(Modifier.size(48.dp, 30.dp), contentAlignment = Alignment.Center) { RemoteImage(c.image, Modifier.fillMaxSize(), ContentScale.Fit, size = ArtSize.Logo) }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        c.now?.title?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = brand.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    if (c.ref == playing) Text("▶", style = MaterialTheme.typography.labelLarge, color = brand.live)
                }
            }
        }
    }
}

private const val NEAR_END = 10

/** Whether [lineup] is Live TV's shown rows (or their first pages), in their order. */
internal fun followsRows(lineup: List<Channel>, rows: List<String>?): Boolean =
    rows != null && lineup.isNotEmpty() && lineup.size <= rows.size && lineup.indices.all { lineup[it].ref == rows[it] }

@Composable
private fun SwitcherRow(modifier: Modifier, tag: String, onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val brand = LocalBrand.current
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(52.dp).testTag(tag),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.dp, brand.focus))),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = brand.text,
            focusedContainerColor = brand.surfaceRaised, focusedContentColor = brand.text,
        ),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}
