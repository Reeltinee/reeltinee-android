package io.github.reeltinee.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.ui.compose.PlayerSurface
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.Category
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.GuideRow
import io.github.reeltinee.app.ui.ArtSize
import io.github.reeltinee.app.ui.ChoiceButton
import io.github.reeltinee.app.ui.ChoiceDialog
import io.github.reeltinee.app.ui.DesignTokens
import io.github.reeltinee.app.ui.Format
import io.github.reeltinee.app.ui.Gutter
import io.github.reeltinee.app.ui.LiveBadge
import io.github.reeltinee.app.ui.CardTitle
import io.github.reeltinee.app.ui.HighlightedTitle
import io.github.reeltinee.app.ui.rememberCardHighlight
import io.github.reeltinee.app.ui.trackCard
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalCovered
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.Play
import io.github.reeltinee.app.ui.RemoteImage
import io.github.reeltinee.app.ui.Route
import io.github.reeltinee.app.ui.load
import io.github.reeltinee.app.ui.prefetchArt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.time.Instant

/** Focus rests this long on a channel before its preview starts, so a held D-pad tunes nothing it passes. */
internal const val PREVIEW_REST_MS = 700L
/** And this long on a category before its channels load. */
internal const val CATEGORY_REST_MS = 500L
/** A preview left alone this long stops: nobody is watching it. */
private const val SAVED_REST_MS = 800L
private const val HIDDEN_ROW = "\u0000hidden"
internal const val PREVIEW_IDLE_MS = 20L * 60 * 1000

/** Personal rows in the member’s order, All channels, then guide categories. */
internal data class CategoryEntry(val id: String?, val name: String, val count: Int?, val icon: String? = null)

internal fun categoryEntries(
    tv: List<Category>, favorites: Int, recent: Int, yours: Int = 0, order: List<String> = HomeRowOrder.DEFAULT,
): List<CategoryEntry> = buildList {
    for (id in order) when (id) {
        HomeRowOrder.FAVORITE_CHANNELS -> add(CategoryEntry(LiveTv.FAVORITES, "Saved", favorites, "star"))
        HomeRowOrder.RECENT_CHANNELS -> if (recent > 0) add(CategoryEntry(LiveTv.RECENT, "Recently watched", recent, "recent"))
        HomeRowOrder.YOUR_CHANNELS -> if (yours > 0) add(CategoryEntry(LiveTv.YOURS, "Your channels", yours))
    }
    // No count: a channel can be in several categories, or in none.
    add(CategoryEntry(null, "All channels", null))
    tv.distinctBy { it.id }.forEach { add(CategoryEntry(it.id, it.name, it.items)) }
}

/**
 * Phone now-and-next channel list on ink: wide program thumbnail with progress bar, bold program
 * title (or channel name when there is no guide data), channel number & name, time left, and
 * channel logo on the right. Used both as the phone Live TV Channels page and beneath the video
 * while watching live TV on a phone.
 */
@Composable
fun PhoneChannelsScreen(
    openGuide: () -> Unit = {},
    currentChannelRef: String? = null,
    openedLineup: List<Channel>? = null,
    onMore: (() -> Unit)? = null,
    embedded: Boolean = false,
    onPickChannel: ((Channel, List<Channel>) -> Unit)? = null,
) {
    val tv = LocalLiveTv.current ?: return
    val nav = LocalNav.current
    val brand = LocalBrand.current
    LaunchedEffect(tv, embedded) { if (!embedded) tv.start() }
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = Instant.now(); tv.freshen(now) } }

    val entries = tv.entries
    val rows = remember(tv.rows, openedLineup) {
        openedLineup?.map { ch -> GuideRow(ch, listOfNotNull(ch.now)) } ?: tv.rows
    }
    val lineup = remember(rows, now) { openedLineup ?: tv.lineup(now) }
    fun watch(ch: Channel) {
        if (onPickChannel != null) onPickChannel(ch, lineup)
        else nav.open(Route.Player(Play.Live(ch, lineup, fromChannels = true)))
    }
    var schedule by remember { mutableStateOf<Channel?>(null) }
    schedule?.let { channel ->
        val source = if (embedded) ChannelLineup.fixed(lineup) else tv.snapshot()
        ChannelSchedule(channel, source, dismiss = { schedule = null }, watch = { watch(channel) })
    }
    val listState = rememberLazyListState()
    LaunchedEffect(listState, rows?.size, onMore) {
        val count = rows?.size ?: return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
            if (last >= count - 8) {
                if (embedded) onMore?.invoke() else tv.loadMore()
            }
        }
    }

    Column(Modifier.fillMaxSize().background(brand.background).testTag("phone.channels")) {
        if (!embedded && entries.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Recently watched can arrive ahead of Saved. Anchor the strip by position
                // so the first chip stays visible as the initial requests finish.
                items(entries) { e ->
                    CategoryChip(e.name, e.id == tv.category) { tv.choose(e.id) }
                }
            }
        }
        if (!embedded && tv.loadFailed) {
            LiveLoadError(tv.message.orEmpty()) { tv.refresh() }
            return@Column
        }
        if (rows.isNullOrEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopCenter) {
                Text(tv.message ?: "Loading…", style = MaterialTheme.typography.bodyMedium, color = brand.textMuted)
            }
            return@Column
        }
        val shown = remember(rows, currentChannelRef, embedded) {
            if (embedded && currentChannelRef != null) rows.filterNot { it.channel.ref == currentChannelRef } else rows
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(shown, key = { it.channel.ref }) { row ->
                val on = LiveTv.on(row, now)
                val channelLine = listOfNotNull(row.channel.numberText, row.channel.title).joinToString(" ")
                val primaryTitle = on?.title ?: row.channel.title
                val timeLine = on?.let { LiveTv.minutesLeft(it, now) } ?: "Live"
                val highlight = rememberCardHighlight()
                val thumb = on?.backdrop ?: on?.image ?: row.channel.image
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .trackCard(highlight)
                        .combinedClickable(
                            role = Role.Button,
                            onClickLabel = "Watch ${row.channel.title}",
                            onLongClickLabel = "Channel schedule",
                            onLongClick = { schedule = row.channel },
                            onClick = { watch(row.channel.copy(now = on)) },
                        )
                        .padding(vertical = 2.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = "$primaryTitle, $channelLine, $timeLine"
                        }
                        .testTag("phone.channel.${row.channel.ref}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .width(108.dp)
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(DesignTokens.pictureRadiusPhone))
                            .background(brand.surfaceRaised),
                    ) {
                        RemoteImage(thumb, Modifier.fillMaxSize(), ContentScale.Crop, size = ArtSize.Wide)
                        if (on != null) {
                            Box(
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 5.dp)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.28f)),
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(LiveTv.progress(on, now))
                                        .background(brand.text),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        CardTitle(primaryTitle, brand.text, highlight)
                        Spacer(Modifier.height(2.dp))
                        HighlightedTitle(channelLine, brand.textMuted, false, 13.sp,
                            weight = FontWeight.Medium, spokenByParent = true)
                        HighlightedTitle(timeLine, brand.textMuted, false, 12.5.sp,
                            weight = FontWeight.Medium, spokenByParent = true)
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.size(40.dp, 28.dp), contentAlignment = Alignment.Center) {
                        RemoteImage(row.channel.image, Modifier.fillMaxSize(), ContentScale.Fit, size = ArtSize.Logo)
                    }
                }
            }
        }
    }
}

/** Whether [list] is in name order (the server's own order with nothing saved). */
internal fun sortedByName(list: List<Category>): Boolean {
    val names = list.map { it.name.lowercase() }
    return names == names.sorted()
}

/**
 * Live TV on a TV (Fjord parity, section A): categories on the left (Favorites first, with
 * counts), the chosen one's channels in the middle (number, logo, what's on, minutes left, a
 * thin progress line), and a live preview of the channel focus rests on at the right, with its
 * story and what's next. Select on the preview, or on the channel again, goes fullscreen on the
 * same player; Back restores focus with the tuner released. Categories are arranged here with the D-pad.
 */
@Composable
fun LiveChannelsScreen(openGuide: () -> Unit) {
    val tv = LocalLiveTv.current ?: return
    val preview = LocalLivePreview.current ?: return
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val editor = LocalGuideCategories.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(tv) { tv.start() }
    LaunchedEffect(editor) { editor.checkSupport() }
    // A save in the editor (here, in Settings or in the guide): the categories again, in their new order.
    LaunchedEffect(editor.saved) {
        if (editor.saved == 0) return@LaunchedEffect
        // Arranging saves on every step: refresh once the steps stop.
        delay(SAVED_REST_MS)
        tv.refresh(reloadRows = false)
    }
    var now by remember { mutableStateOf(Instant.now()) }
    // Each tick also fetches the rows again once their guide window is about to run out.
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = Instant.now(); tv.freshen(now) } }

    // The channel focus is on (set on each move, read by nobody's composition) and the one the
    // preview pane describes: the last one focus rested on.
    val focusRef = remember { mutableStateOf<String?>(null) }
    // Bumped to tune again and restart the 20-minute rest: back from fullscreen or the background.
    val wake = remember { mutableIntStateOf(0) }
    var restoreTo by remember { mutableStateOf<String?>(null) }
    var shownRef by remember { mutableStateOf<String?>(null) }
    val firstChannel = remember { FocusRequester() }
    val previewFocus = remember { FocusRequester() }
    // Only a category chosen with Select takes focus to its channels: opening Live TV leaves it where it was.
    var focusChannels by remember { mutableStateOf(false) }
    var arranging by remember { mutableStateOf(false) }
    var editorNavigated by remember(arranging) { mutableStateOf(false) }
    var afterArrange by remember { mutableStateOf(false) }
    var sideFocused by remember { mutableStateOf(false) }
    val categoriesFocus = remember { FocusRequester() }
    // Finished arranging: the side column is a new one, so focus goes to its categories.
    LaunchedEffect(afterArrange) {
        if (!afterArrange) return@LaunchedEffect
        afterArrange = false
        withFrameNanos { }
        runCatching { categoriesFocus.requestFocus() }
    }
    var favoriteFor by remember { mutableStateOf<GuideRow?>(null) }
    var scheduleFor by remember { mutableStateOf<GuideRow?>(null) }
    var sortChoice by remember { mutableStateOf(false) }

    val rows = tv.rows
    fun rowOf(ref: String?) = rows?.firstOrNull { it.channel.ref == ref }
    // The preview tunes once focus rests on a channel; a 20-minute rest with no move stops it.
    val covered = LocalCovered.current
    LaunchedEffect(tv, preview, covered) {
        if (covered) {
            preview.stop()
            return@LaunchedEffect
        }
        snapshotFlow { focusRef.value to wake.intValue }.collectLatest { (ref, _) ->
            if (ref != null) {
                delay(PREVIEW_REST_MS)
                val row = tv.rows?.firstOrNull { it.channel.ref == ref } ?: return@collectLatest
                shownRef = ref
                preview.tune(row.channel)
            }
            delay(PREVIEW_IDLE_MS)
            preview.stop()
        }
    }
    // Channels stays composed under fullscreen playback. Returning focus or resuming the app
    // is still the same visit, so neither clears Leave.
    DisposableEffect(preview) {
        preview.enterChannels()
        onDispose { preview.stop() }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, preview) {
        val observer = LifecycleEventObserver { _, e ->
            when (e) {
                // A tune still waiting for focus to rest must not start behind the launcher.
                Lifecycle.Event.ON_STOP -> preview.background()
                Lifecycle.Event.ON_START -> {
                    preview.resume()
                    now = Instant.now()
                    tv.freshen(now)
                    wake.intValue++
                }
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            // Leaving Live TV in the background mustn't leave the preview refusing tunes for good.
            preview.resume()
        }
    }
    // Back from fullscreen: the preview describes the channel playing (the switcher may have changed it), and focus goes back to it.
    var wasExpanded by remember { mutableStateOf(false) }
    val channelFocus = remember { HashMap<String, FocusRequester>() }
    LaunchedEffect(preview.expanded) {
        if (preview.expanded) { wasExpanded = true; return@LaunchedEffect }
        if (!wasExpanded) return@LaunchedEffect
        wasExpanded = false
        val ref = preview.channel?.ref ?: preview.last ?: return@LaunchedEffect
        if (rowOf(ref) == null) { preview.stop(); restoreTo = ""; return@LaunchedEffect }
        shownRef = ref
        focusRef.value = ref
        wake.intValue++
        restoreTo = ref
    }
    // A chosen category's first rows: focus goes to its first channel.
    LaunchedEffect(tv.loads) {
        if (!focusChannels) return@LaunchedEffect
        focusChannels = false
        if (tv.rows.isNullOrEmpty()) return@LaunchedEffect
        withFrameNanos { }
        runCatching { firstChannel.requestFocus() }
    }
    // Logos load ahead of the rows, at the size they're drawn.
    val context = LocalContext.current
    val services = LocalServices.current
    // Keyed on loads, not rows: a page appended doesn't fetch the first logos again.
    LaunchedEffect(tv.loads) { tv.rows?.let { r -> prefetchArt(context, services, r.take(40).map { it.channel.image }, ArtSize.Logo) } }

    fun expand(row: GuideRow) {
        preview.tune(row.channel, selected = true)
        // Set before the player's first frame, so nothing stops the decoder it borrows on the way.
        preview.expanded = true
        shownRef = row.channel.ref
        nav.open(Route.Player(Play.Live(row.channel, tv.lineup(), fromPreview = true)))
    }

    Row(
        // Down from the Channels | Guide chips lands on the channels. Not a focusRestorer: that sent
        // every focus request from outside (a Move tool, the categories) to its saved channel instead.
        Modifier.fillMaxSize().padding(start = Gutter, end = 24.dp, top = 8.dp).onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key in listOf(
                    Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.DirectionCenter,
                )) {
                if (arranging) editorNavigated = true
                preview.navigating()
            }
            false
        }.focusProperties {
            onEnter = {
                if (requestedFocusDirection == FocusDirection.Down && !tv.rows.isNullOrEmpty() &&
                    runCatching { firstChannel.requestFocus() }.getOrDefault(false)) cancelFocusChange()
            }
        }.focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(Modifier.width(212.dp).fillMaxHeight().onFocusChanged { sideFocused = it.hasFocus }.focusGroup()) {
            if (arranging) {
                ArrangeColumn(editor, inside = sideFocused, navigated = editorNavigated, onDone = { arranging = false; afterArrange = true })
            } else {
                SideColumn(
                    tv = tv, editable = editor.supported == true,
                    onSort = { sortChoice = true },
                    onGuide = { preview.stop(); openGuide() },
                    onUpdate = { tv.refresh(reloadRows = true); focusChannels = false },
                    onCategoryRest = {
                        if (it != tv.category) {
                            focusChannels = false
                            tv.choose(it)
                        }
                    },
                    onChoose = {
                        focusChannels = it != tv.category || tv.rows == null
                        if (focusChannels) tv.choose(it)
                        else if (!tv.rows.isNullOrEmpty()) runCatching { firstChannel.requestFocus() }
                    },
                    onArrange = { arranging = true },
                    categoriesFocus = categoriesFocus,
                )
            }
        }
        ChannelList(
            rows = rows, message = tv.message, now = now, firstChannel = firstChannel, channelFocus = channelFocus,
            onRetry = if (tv.loadFailed) ({ focusChannels = true; tv.refresh() }) else null,
            restoreTo = restoreTo, onRestored = { restoreTo = null },
            playing = preview.channel?.ref,
            onFocus = {
                if (restoreTo == null) preview.focused(it.channel.ref)
                focusRef.value = it.channel.ref
            },
            onSelect = { row -> expand(row) },
            onHold = { favoriteFor = it },
            onNearEnd = { tv.loadMore() },
            modifier = Modifier.width(340.dp).fillMaxHeight(),
        )
        PreviewPane(
            row = rowOf(shownRef), preview = preview, now = now, focus = previewFocus,
            onSelect = { rowOf(shownRef)?.let(::expand) },
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
    }

    scheduleFor?.let { row ->
        ChannelSchedule(row.channel, tv.snapshot(), dismiss = { scheduleFor = null }, watch = { expand(row) })
    }
    favoriteFor?.let { row ->
        val first = remember { FocusRequester() }
        val on = row.channel.ref in tv.favorites
        ChoiceDialog(row.channel.title, { favoriteFor = null }) {
            ChoiceButton(if (on) "Remove from Saved" else "Save", first) {
                favoriteFor = null
                scope.launch { nav.load { client.setFavorite(row.channel.ref, !on) }.onSuccess { tv.refresh(reloadRows = tv.category == LiveTv.FAVORITES) } }
            }
            ChoiceButton("Channel schedule") {
                favoriteFor = null
                scheduleFor = row
            }
            ChoiceButton("Cancel") { favoriteFor = null }
        }
    }
    if (sortChoice) {
        val first = remember { FocusRequester() }
        ChoiceDialog("Sort categories", { sortChoice = false }) {
            Text("Custom order lets you pin, move and hide categories with the remote.", color = LocalBrand.current.textMuted)
            ChoiceButton("By name", first) {
                sortChoice = false
                editor.sortByName()
            }
            ChoiceButton("Custom order") { sortChoice = false; arranging = true }
            ChoiceButton("Cancel") { sortChoice = false }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.SideColumn(
    tv: LiveTv,
    editable: Boolean,
    onSort: () -> Unit,
    onGuide: () -> Unit,
    onUpdate: () -> Unit,
    onCategoryRest: (String?) -> Unit,
    onChoose: (String?) -> Unit,
    onArrange: () -> Unit,
    categoriesFocus: FocusRequester,
) {
    val brand = LocalBrand.current
    if (editable) SideButton(if (sortedByName(tv.categories)) "Sort: By name" else "Sort: Custom order", null, small = true, onClick = onSort, tag = "channels.sort")
    SideButton("TV Guide", Icons.Outlined.GridView, detail = "What's on, and catch-up", onClick = onGuide, tag = "channels.guide")
    SideButton("Update channels", Icons.Outlined.Refresh, onClick = onUpdate, tag = "channels.update")
    Spacer(Modifier.height(8.dp))
    SectionLabel("Categories")
    val entries = tv.entries
    // Focus resting on a category shows its channels; Select also takes focus to them.
    val rest = remember { mutableStateOf<String?>(null) }
    val resting = remember { mutableStateOf(false) }
    LaunchedEffect(tv) {
        snapshotFlow { rest.value to resting.value }.collectLatest { (id, on) ->
            if (!on) return@collectLatest
            delay(CATEGORY_REST_MS)
            onCategoryRest(id)
        }
    }
    LazyColumn(Modifier.weight(1f).focusRequester(categoriesFocus).focusRestorer(), contentPadding = PaddingValues(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        itemsIndexed(entries, key = { _, e -> e.id ?: "\u0000all" }) { _, e ->
            val current = e.id == tv.category
            OutlineRow(
                onClick = { onChoose(e.id) },
                onLongClick = if (editable) onArrange else null,
                height = 44.dp,
                tag = "channels.category.${e.id ?: "all"}",
                onFocus = { focused -> if (focused) { rest.value = e.id; resting.value = true } else if (rest.value == e.id) resting.value = false },
            ) {
                Box(Modifier.width(3.dp).height(22.dp).clip(RoundedCornerShape(2.dp)).background(if (current) brand.focus else androidx.compose.ui.graphics.Color.Transparent))
                Spacer(Modifier.width(8.dp))
                when (e.icon) {
                    "star" -> Icon(Icons.Outlined.Star, null, Modifier.size(16.dp))
                    "recent" -> Icon(Icons.Outlined.History, null, Modifier.size(16.dp))
                }
                if (e.icon != null) Spacer(Modifier.width(6.dp))
                HighlightedTitle(e.name, brand.text, resting.value && rest.value == e.id,
                    MaterialTheme.typography.bodyMedium.fontSize, modifier = Modifier.weight(1f))
                e.count?.let { Text("$it", style = MaterialTheme.typography.bodySmall, color = brand.textMuted) }
            }
        }
    }
    if (editable) Text("Hold Select on a category to arrange", style = MaterialTheme.typography.bodySmall, color = brand.textMuted, modifier = Modifier.padding(vertical = 6.dp))
}

/**
 * Categories arranged in place with the D-pad: pin one to the top, move it (Up and Down,
 * Select to place, Back to cancel), or hide it into the collapsed Hidden row. Each change is
 * saved as it is made (GuideCategoryEditor: the newest wins, a failure puts back the server's).
 */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.ArrangeColumn(editor: GuideCategoryEditor, inside: Boolean, navigated: Boolean, onDone: () -> Unit) {
    val brand = LocalBrand.current
    LaunchedEffect(editor) { editor.load() }
    val saved = editor.list
    var picked by remember { mutableStateOf<String?>(null) }
    // The order while a category is picked up: shown at once, saved when it's placed.
    var draft by remember { mutableStateOf<List<Category>?>(null) }
    var hiddenOpen by remember { mutableStateOf(false) }
    val list = draft ?: saved
    val firstTool = remember { FocusRequester() }
    val hiddenToggle = remember { FocusRequester() }
    val moveFocus = remember { HashMap<String, FocusRequester>() }
    // A change removes or moves the focused tool: focus goes on to the next category's Move,
    // or to the Hidden row (always there once something is hidden).
    var focusNext by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(focusNext) {
        val id = focusNext ?: return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        val target = if (id == HIDDEN_ROW) hiddenToggle else moveFocus[id] ?: firstTool
        if (runCatching { target.requestFocus() }.isFailure) runCatching { hiddenToggle.requestFocus() }
        focusNext = null
    }
    BackHandler {
        if (picked != null) { picked = null; draft = null } else onDone()
    }
    // Focus inside the arrange column. The Sort dialog closing puts focus back where it was (the
    // Sort button, gone now) a frame or two later, so entry keeps asking until focus stays here.
    val insideNow by rememberUpdatedState(inside)
    LaunchedEffect(saved != null, navigated) {
        if (saved == null || navigated) return@LaunchedEffect
        var settled = 0
        repeat(30) {
            withFrameNanos { }
            if (insideNow) { if (++settled >= 3) return@LaunchedEffect; return@repeat }
            settled = 0
            // Every category hidden: no Move to start on, so the Hidden row.
            val ok = runCatching { firstTool.requestFocus() }.map { it != false }.getOrDefault(false)
            if (!ok) runCatching { hiddenToggle.requestFocus() }
        }
    }
    if (list == null) {
        Text(editor.error ?: "Loading…", color = brand.textMuted, modifier = Modifier.padding(12.dp))
        return
    }
    val shown = list.filter { it.hidden != true }
    val hidden = list.filter { it.hidden == true }
    if (hidden.isEmpty()) {
        Row(Modifier.height(40.dp).padding(horizontal = 12.dp).testTag("channels.hidden.none"), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.VisibilityOff, null, Modifier.size(16.dp), tint = brand.textMuted)
            Spacer(Modifier.width(8.dp))
            Text("Nothing hidden", style = MaterialTheme.typography.bodySmall, color = brand.textMuted)
        }
    } else {
        OutlineRow(onClick = { if (picked == null) hiddenOpen = !hiddenOpen }, height = 40.dp, tag = "channels.hidden.toggle", modifier = Modifier.focusRequester(hiddenToggle)) {
            Icon(Icons.Outlined.VisibilityOff, null, Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text("Hidden ${hidden.size}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(if (hiddenOpen) "▴" else "▾", style = MaterialTheme.typography.bodyMedium)
        }
        if (hiddenOpen) {
            for (c in hidden) {
                OutlineRow(onClick = { if (picked == null) { editor.change(GuideCategoryOrder.setHidden(list, c.id, false)); focusNext = if (hidden.size > 1) HIDDEN_ROW else c.id } }, height = 40.dp, tag = "channels.unhide.${c.id}") {
                    Icon(Icons.Outlined.Visibility, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(c.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("Show", style = MaterialTheme.typography.bodySmall, color = brand.textMuted)
                }
            }
        }
    }
    SectionLabel("Arrange categories")
    val state = rememberLazyListState()
    LazyColumn(Modifier.weight(1f), state = state, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        itemsIndexed(shown, key = { _, c -> c.id }) { i, c ->
            val isPicked = picked == c.id
            val locked = picked != null && !isPicked
            val moveRequester = remember(c.id) { FocusRequester() }
            // One requester a node: the first row's Move answers to firstTool.
            val requester = if (i == 0) firstTool else moveRequester
            DisposableEffect(requester) {
                moveFocus[c.id] = requester
                onDispose { moveFocus.remove(c.id, requester) }
            }
            Row(
                Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (isPicked) brand.surfaceRaised else androidx.compose.ui.graphics.Color.Transparent),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Tool(Icons.Outlined.PushPin, "Pin ${c.name} to the top", enabled = !locked && !isPicked && i > 0, tag = "channels.tool.${c.id}.pin") {
                    editor.change(GuideCategoryOrder.toTop(list, c.id))
                    focusNext = c.id
                }
                Tool(
                    Icons.Outlined.SwapVert, "Move ${c.name}", enabled = !locked && shown.size > 1, tag = "channels.tool.${c.id}.move",
                    modifier = Modifier.focusRequester(if (i == 0) firstTool else moveRequester).onPreviewKeyEvent { e ->
                        if (!isPicked || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            Key.DirectionUp, Key.DirectionDown -> {
                                val current = draft ?: list
                                draft = GuideCategoryOrder.move(current, c.id, if (e.key == Key.DirectionUp) -1 else 1, current.filter { it.hidden != true })
                                true
                            }
                            Key.DirectionLeft, Key.DirectionRight -> true
                            else -> false
                        }
                    },
                ) {
                    if (isPicked) {
                        draft?.let { editor.change(it) }
                        draft = null
                        picked = null
                    } else {
                        picked = c.id
                        draft = list
                    }
                }
                Tool(Icons.Outlined.VisibilityOff, "Hide ${c.name}", enabled = !locked && !isPicked, tag = "channels.tool.${c.id}.hide") {
                    editor.change(GuideCategoryOrder.setHidden(list, c.id, true))
                    focusNext = (shown.getOrNull(i + 1) ?: shown.getOrNull(i - 1))?.id ?: HIDDEN_ROW
                }
                Spacer(Modifier.width(6.dp))
                Text(c.name, style = MaterialTheme.typography.bodySmall, color = brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    val hint = if (picked != null) "Move · Select to place · Back to cancel" else "Back to finish"
    Row(Modifier.padding(vertical = 6.dp).testTag("channels.arrange.hint").semantics { contentDescription = hint }, verticalAlignment = Alignment.CenterVertically) {
        Icon(if (picked != null) Icons.Outlined.SwapVert else Icons.Outlined.ArrowDownward, null, Modifier.size(14.dp), tint = brand.textMuted)
        Spacer(Modifier.width(6.dp))
        Text(hint, style = MaterialTheme.typography.bodySmall, color = brand.textMuted)
    }
    editor.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = brand.live) }
}

@Composable
private fun Tool(icon: ImageVector, label: String, enabled: Boolean, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val brand = LocalBrand.current
    Surface(
        onClick = onClick, enabled = enabled,
        modifier = modifier.size(34.dp).testTag(tag).semantics { contentDescription = label },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.dp, brand.focus))),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = androidx.compose.ui.graphics.Color.Transparent, contentColor = brand.text,
            focusedContainerColor = brand.surfaceRaised, focusedContentColor = brand.text,
            disabledContainerColor = androidx.compose.ui.graphics.Color.Transparent, disabledContentColor = brand.textMuted.copy(alpha = 0.4f),
        ),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(16.dp)) }
    }
}

/** A failed initial read must remain distinguishable from an empty lineup. */
@Composable
internal fun LiveLoadError(message: String, retry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Text(message, color = LocalBrand.current.text, style = MaterialTheme.typography.bodyMedium)
        ChoiceButton("Try again", onClick = retry)
    }
}

/** The channels of the chosen category, one row each; focus draws an outline only. */
@Composable
private fun ChannelList(
    rows: List<GuideRow>?,
    message: String?,
    onRetry: (() -> Unit)?,
    now: Instant,
    firstChannel: FocusRequester,
    channelFocus: MutableMap<String, FocusRequester>,
    restoreTo: String?,
    onRestored: () -> Unit,
    playing: String?,
    onFocus: (GuideRow) -> Unit,
    onSelect: (GuideRow) -> Unit,
    onHold: (GuideRow) -> Unit,
    onNearEnd: () -> Unit,
    modifier: Modifier,
) {
    val brand = LocalBrand.current
    Column(modifier) {
        SectionLabel("Channels")
        if (onRetry != null) {
            LiveLoadError(message.orEmpty(), onRetry)
            return@Column
        }
        if (rows.isNullOrEmpty()) {
            Box(Modifier.fillMaxSize().padding(top = 24.dp), contentAlignment = Alignment.TopCenter) {
                Text(message ?: "Loading…", style = MaterialTheme.typography.bodyMedium, color = brand.textMuted)
            }
            return@Column
        }
        val state = rememberLazyListState()
        LaunchedEffect(state, rows.size) {
            snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
                if (last >= rows.size - 8) onNearEnd()
            }
        }
        // Back from fullscreen on a row that may be off screen (the switcher can pick any): scroll to it, then focus it.
        LaunchedEffect(restoreTo) {
            val ref = restoreTo ?: return@LaunchedEffect
            val i = rows.indexOfFirst { it.channel.ref == ref }
            if (i >= 0 && state.layoutInfo.visibleItemsInfo.none { it.index == i }) state.scrollToItem(i)
            // App puts focus back on its content (its last place, the row Select was pressed on) a frame
            // after the player closes, so this asks again for a few frames: the channel playing wins.
            repeat(6) {
                withFrameNanos { }
                val target = if (i >= 0) channelFocus[ref] else null
                if (target == null || !runCatching { target.requestFocus() }.getOrDefault(false)) runCatching { firstChannel.requestFocus() }
            }
            onRestored()
        }
        LazyColumn(Modifier.fillMaxSize().focusRestorer(firstChannel).testTag("channels.list"), state = state, verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            itemsIndexed(rows, key = { _, r -> r.channel.ref }) { i, row ->
                val requester = remember(row.channel.ref) { FocusRequester() }
                DisposableEffect(requester) {
                    channelFocus[row.channel.ref] = requester
                    onDispose { channelFocus.remove(row.channel.ref, requester) }
                }
                ChannelRow(
                    row, now, row.channel.ref == playing,
                    modifier = (if (i == 0) Modifier.focusRequester(firstChannel) else Modifier).focusRequester(requester),
                    onFocus = { onFocus(row) }, onClick = { onSelect(row) }, onLongClick = { onHold(row) },
                )
            }
        }
    }
}

/**
 * A channel's row: its number and logo, what's on and how long is left, and a thin line for how
 * far through it is. Its inputs change only with the minute, so a focus move redraws two rows.
 */
@Composable
private fun ChannelRow(row: GuideRow, now: Instant, playing: Boolean, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit, onLongClick: () -> Unit) {
    val brand = LocalBrand.current
    val on = LiveTv.on(row, now)
    var focused by remember { mutableStateOf(false) }
    OutlineRow(
        onClick = onClick, onLongClick = onLongClick, height = 58.dp, modifier = modifier,
        tag = "channels.channel.${row.channel.ref}", padding = 8.dp,
        onFocus = { focused = it; if (it) onFocus() },
    ) {
        Text(row.channel.numberText ?: "", style = MaterialTheme.typography.labelLarge, color = brand.textMuted, maxLines = 1, modifier = Modifier.width(36.dp))
        Box(Modifier.size(52.dp, 32.dp), contentAlignment = Alignment.Center) {
            RemoteImage(row.channel.image, Modifier.fillMaxSize(), ContentScale.Fit, size = ArtSize.Logo)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (playing) { LiveBadge("▶", live = true); Spacer(Modifier.width(6.dp)) }
                HighlightedTitle(on?.title ?: row.channel.title, brand.text, focused, MaterialTheme.typography.titleSmall.fontSize)
            }
            HighlightedTitle(
                listOfNotNull(row.channel.title.takeIf { on != null }, on?.let { LiveTv.minutesLeft(it, now) }).joinToString("  ·  "),
                brand.textMuted, false, MaterialTheme.typography.bodySmall.fontSize, weight = FontWeight.Normal,
            )
            if (on != null) {
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(2.dp).background(brand.surfaceRaised)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(LiveTv.progress(on, now)).background(brand.highlight))
                }
            }
        }
    }
}

/** The live preview of the channel focus rested on, its story, and what's next. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun PreviewPane(row: GuideRow?, preview: LivePreview, now: Instant, focus: FocusRequester, onSelect: () -> Unit, modifier: Modifier) {
    val brand = LocalBrand.current
    val covered = LocalCovered.current
    var focused by remember { mutableStateOf(false) }
    Column(modifier) {
        SectionLabel("Preview")
        Surface(
            onClick = onSelect,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).focusRequester(focus)
                .onFocusChanged { focused = it.isFocused }.testTag("channels.preview"),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.dp, brand.focus))),
            colors = ClickableSurfaceDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Black, focusedContainerColor = androidx.compose.ui.graphics.Color.Black),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val c = preview.controller
                val showing = preview.channel
                // Under the fullscreen player the surface is its own: none here, and a SurfaceView would show through.
                if (c != null && showing != null && !covered && !preview.expanded) {
                    PlayerSurface(player = c.player, modifier = Modifier.aspectRatio(c.videoAspect))
                }
                val status = c?.message
                if (status != null && !c.playing) {
                    Text(status, color = brand.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.background(brand.background).padding(8.dp))
                } else if (c == null || !c.playing || showing?.ref != row?.channel?.ref) {
                    val logo = row?.channel?.image
                    if (logo != null) RemoteImage(logo, Modifier.size(120.dp, 72.dp), ContentScale.Fit, size = ArtSize.Logo)
                    else Text(if (row == null) "Pick a channel" else row.channel.title, color = brand.textMuted, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (row == null) return@Column
        val on = LiveTv.on(row, now)
        val next = LiveTv.upNext(row, now)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LiveBadge()
            Spacer(Modifier.width(8.dp))
            Text(listOfNotNull(row.channel.numberText, row.channel.title).joinToString("  "), style = MaterialTheme.typography.labelMedium, color = brand.highlight, maxLines = 1)
        }
        Spacer(Modifier.height(4.dp))
        HighlightedTitle(on?.title ?: row.channel.title, brand.text, focused, MaterialTheme.typography.titleLarge.fontSize)
        if (on != null) {
            Text("${Format.span(on.startAt, on.stopAt)}  ·  ${LiveTv.minutesLeft(on, now)}", style = MaterialTheme.typography.bodySmall, color = brand.textMuted)
            (on.description ?: on.subtitle)?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = brand.text, maxLines = 3)
            }
        }
        if (next != null) {
            Spacer(Modifier.height(8.dp))
            Text("Up next", style = MaterialTheme.typography.labelLarge, color = brand.textMuted)
            HighlightedTitle("${Format.time(next.startAt)}  ${next.title}", brand.text, false,
                MaterialTheme.typography.bodySmall.fontSize, weight = FontWeight.Normal)
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = LocalBrand.current.textMuted, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp, top = 2.dp))
}

@Composable
private fun SideButton(title: String, icon: ImageVector?, detail: String? = null, small: Boolean = false, tag: String, onClick: () -> Unit) {
    val brand = LocalBrand.current
    OutlineRow(onClick = onClick, height = if (small) 34.dp else if (detail != null) 52.dp else 42.dp, tag = tag) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(10.dp)) }
        Column {
            Text(title, style = if (small) MaterialTheme.typography.bodySmall else MaterialTheme.typography.titleSmall, maxLines = 1)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = brand.textMuted, maxLines = 1) }
        }
    }
}

/**
 * A row that takes focus without changing size (Fjord parity, section C): a thin outline and a
 * light fill, no scale, no glow.
 */
@Composable
private fun OutlineRow(
    onClick: () -> Unit,
    height: androidx.compose.ui.unit.Dp,
    tag: String,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onFocus: (Boolean) -> Unit = {},
    padding: androidx.compose.ui.unit.Dp = 12.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val brand = LocalBrand.current
    Surface(
        onClick = onClick, onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth().height(height).testTag(tag).onFocusChanged { onFocus(it.isFocused) },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.dp, brand.focus))),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = androidx.compose.ui.graphics.Color.Transparent, contentColor = brand.text,
            focusedContainerColor = brand.surfaceRaised, focusedContentColor = brand.text,
        ),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = padding), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}
