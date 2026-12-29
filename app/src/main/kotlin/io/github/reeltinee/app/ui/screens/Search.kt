package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backspace
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.DialogueHit
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.Recording
import io.github.reeltinee.app.api.SearchResult
import io.github.reeltinee.app.ui.ArtSize
import io.github.reeltinee.app.ui.Bricolage
import io.github.reeltinee.app.ui.BricolageDisplay
import io.github.reeltinee.app.ui.CardTitle
import io.github.reeltinee.app.ui.DesignTokens
import io.github.reeltinee.app.ui.FocusFrameState
import io.github.reeltinee.app.ui.Format
import io.github.reeltinee.app.ui.Gutter
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalFocusFrame
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.Play
import io.github.reeltinee.app.ui.RemoteImage
import io.github.reeltinee.app.ui.Route
import io.github.reeltinee.app.ui.SlidingFocusOverlay
import io.github.reeltinee.app.ui.cardDescription
import io.github.reeltinee.app.ui.cardTitle
import io.github.reeltinee.app.ui.focusFrameTarget
import io.github.reeltinee.app.ui.load
import io.github.reeltinee.app.ui.rememberCardHighlight
import io.github.reeltinee.app.ui.revealCardOnFocus
import io.github.reeltinee.app.ui.searchChip
import io.github.reeltinee.app.ui.searchSecondaryText
import io.github.reeltinee.app.ui.tileClickable
import io.github.reeltinee.app.ui.trackCard
import io.github.reeltinee.app.ui.touchWallColumns
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.reeltinee.app.ui.LocalCovered
import io.github.reeltinee.app.ui.LocalDvrEnabled
import io.github.reeltinee.app.ui.LocalReturns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant

/** Typing pause before sending search requests (movies, shows, channels, and dialogue). */
internal const val SEARCH_DEBOUNCE_MS = 250L

/** Filters known live channels and what is airing now by query [q]. */
internal fun filterMatchingChannels(channels: List<Channel>, q: String): List<Channel> {
    val needle = q.trim().lowercase()
    if (needle.isEmpty()) return emptyList()
    return channels.distinctBy { it.ref }.filter { ch ->
        ch.title.lowercase().contains(needle) ||
            (ch.numberText?.lowercase()?.contains(needle) == true) ||
            (ch.now?.title?.lowercase()?.contains(needle) == true)
    }
}

/** /search only accepts movie, series and channel. Match the profile's playable recordings locally. */
internal fun matchingRecordings(rows: List<Recording>, query: String): List<LibraryItem> {
    val q = query.trim()
    if (q.isEmpty()) return emptyList()
    return rows.mapNotNull { r ->
        val ref = r.item ?: return@mapNotNull null
        if (!r.title.contains(q, ignoreCase = true)) return@mapNotNull null
        LibraryItem(ref, "recording", r.title, image = r.channelImage, positionMs = r.positionMs,
            durationMs = r.durationMs, owner = r.owner, mine = r.mine)
    }.distinctBy { it.ref }
}

/** Applies a single TV on-screen keyboard key press to [current]. */
internal fun applySearchKey(current: String, key: String): String = when (key) {
    "BACK" -> current.dropLast(1)
    "CLEAR" -> ""
    "SPACE" -> if (current.isEmpty() || current.endsWith(' ')) current else "$current "
    else -> current + key
}

private val TV_KEY_ROWS: List<List<String>> = listOf(
    listOf("A", "B", "C", "D", "E", "F"),
    listOf("G", "H", "I", "J", "K", "L"),
    listOf("M", "N", "O", "P", "Q", "R"),
    listOf("S", "T", "U", "V", "W", "X"),
    listOf("Y", "Z", "0", "1", "2", "3"),
    listOf("4", "5", "6", "7", "8", "9"),
)

/**
 * Color Tiles Search on cream ground ([Brand.tileSearch]) with high-contrast ink text
 * ([Brand.tileSearchText]) and an ink focus line. TV shows the letters on the left and live
 * rearranging results beside them; phone shows the search field at the top with results below.
 * Searches movies, shows, live channels on now, and dialogue Lines after a 250 ms pause.
 */
@Composable
fun SearchScreen() {
    val brand = LocalBrand.current
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val store = LocalHomeStore.current
    val liveTv = LocalLiveTv.current
    val phone = LocalPhone.current

    val ground = brand.tileSearch
    val ink = brand.tileSearchText
    val inkMuted = brand.searchSecondaryText
    val inkChip = brand.searchChip

    var text by rememberSaveable { mutableStateOf("") }
    var results by remember(text) { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var note by remember(text) { mutableStateOf<String?>(null) }

    // Home and a previously selected category may each have only a handful of channels.
    var guide by remember(client) { mutableStateOf(emptyList<Channel>()) }
    var complete by remember(client) { mutableStateOf(false) }
    var channelFailure by remember(client) { mutableStateOf(false) }
    var retry by remember { mutableStateOf(0) }
    val returns = LocalReturns.current
    val covered = LocalCovered.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(client, lifecycle, returns, covered, retry) {
        if (covered) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val from = Instant.now()
                channelFailure = false
                var latest = emptyList<Channel>()
                nav.load {
                    channelPages({ cursor ->
                        val page = client.guide(from, from.plusSeconds(60), category = null, cursor = cursor, limit = 500)
                        page.channels.map { row ->
                            row.channel.copy(now = LiveTv.on(row, from) ?: HomeModel.airing(row.channel.now, from))
                        } to page.next
                    }) { page ->
                        latest = page
                        // A retry may fail earlier than the last attempt. Keep those matches visible.
                        if (!complete && page.size >= guide.size) guide = page
                    }
                }.onSuccess {
                    guide = latest
                    complete = true
                }.onFailure {
                    channelFailure = true
                    guide = (latest + guide).distinctBy { it.ref }.map { it.copy(now = HomeModel.airing(it.now, from)) }
                }
                val end = guide.mapNotNull { it.now?.stopAt }.minOrNull()
                val remaining = (end?.toEpochMilli() ?: Long.MAX_VALUE) - System.currentTimeMillis()
                delay(remaining.coerceIn(5_000L, if (channelFailure) 60_000L else 900_000L))
            }
        }
    }
    val hiddenChannels by client.hiddenChannels.collectAsState()
    val knownChannels = remember(guide, complete, store.home, store.nn, liveTv?.rows, hiddenChannels) {
        val all = if (complete) guide else (guide + liveTv?.lineup().orEmpty() + store.liveLineup()).distinctBy { it.ref }
        all.filterNot { it.ref in hiddenChannels.orEmpty() }
    }
    var matchedChannels by remember(text) { mutableStateOf(emptyList<Channel>()) }
    LaunchedEffect(text, knownChannels) {
        val query = text
        matchedChannels = withContext(Dispatchers.Default) { filterMatchingChannels(knownChannels, query) }
    }

    var recordings by remember(client) { mutableStateOf(emptyList<Recording>()) }
    var recordingsFailed by remember(client) { mutableStateOf(false) }
    val available = LocalDvrEnabled.current != false
    LaunchedEffect(client, returns, covered, retry, available) {
        if (covered) return@LaunchedEffect
        recordingsFailed = false
        if (!available) recordings = emptyList()
        else nav.load { client.dvrRecordings() }.onSuccess { recordings = it }.onFailure { recordingsFailed = true }
    }
    val matches = remember(text, recordings) { matchingRecordings(recordings, text) }
    val titles = results + matches
    val openTitle: (LibraryItem, androidx.compose.ui.geometry.Rect?) -> Unit = { item, rect ->
        if (item.kind == "recording") openReady(nav, item, rect) else nav.open(Route.Detail(item.ref, rect))
    }

    // Spoken lines too, when the server has dialogue search on (404 dialogue_search_off hides them).
    var dialogueOn by remember(client) { mutableStateOf(false) }
    var lines by remember(text) { mutableStateOf<List<DialogueHit>>(emptyList()) }
    LaunchedEffect(client) {
        dialogueOn = try { client.serverInfo().hasDialogueSearch } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
    }
    LaunchedEffect(text, dialogueOn) {
        val q = text.trim()
        if (!dialogueOn || !DialogueSearch.valid(q)) { lines = emptyList(); return@LaunchedEffect }
        delay(DialogueSearch.DEBOUNCE_MS)
        lines = try {
            client.searchDialogue(q)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (DialogueSearch.off(e)) dialogueOn = false else nav.onError(e)
            emptyList()
        }
    }

    // Separate LaunchedEffect(text) cancels any in-flight search so an older answer never replaces a newer one.
    LaunchedEffect(text) {
        if (text.isBlank()) {
            results = emptyList()
            note = null
            return@LaunchedEffect
        }
        delay(SEARCH_DEBOUNCE_MS)
        val q = text.trim()
        nav.load {
            searchUntilComplete({ client.search(q) }) {
                results = it.items
                note = if (it.items.isEmpty() && matchedChannels.isEmpty()) STILL_SEARCHING else null
            }
        }
            .onSuccess {
                results = it.items
                note = if (it.items.isEmpty() && matchedChannels.isNotEmpty()) null else searchNote(q, it)
            }
            .onFailure {
                results = emptyList()
                note = it.message ?: "Couldn't search your server."
            }
    }

    val failure = when {
        text.isBlank() -> null
        recordingsFailed && channelFailure -> "Couldn't search all channels and recordings."
        channelFailure -> "Couldn't search all channels."
        recordingsFailed -> "Couldn't search recordings."
        else -> null
    }
    val message = failure?.let { "$it Try again" } ?: note?.takeUnless {
        (!complete || lines.isNotEmpty() || matchedChannels.isNotEmpty() || matches.isNotEmpty()) && it.startsWith("Nothing called")
    }
    if (phone) {
        PhoneSearchLayout(
            text = text,
            onTextChange = { text = it },
            note = message,
            retry = if (failure != null) ({ retry++ }) else null,
            channels = matchedChannels,
            results = titles,
            lines = lines,
            ground = ground,
            ink = ink,
            inkMuted = inkMuted,
            inkChip = inkChip,
            onOpenTitle = openTitle,
            onPlayChannel = { ch -> nav.open(Route.Player(Play.Live(ch, matchedChannels))) },
            onPlayLine = { hit -> nav.open(Route.Player(DialogueSearch.play(hit))) },
        )
    } else {
        TvSearchLayout(
            text = text,
            onTextChange = { text = it },
            onKey = { k -> text = applySearchKey(text, k) },
            note = message,
            retry = if (failure != null) ({ retry++ }) else null,
            channels = matchedChannels,
            results = titles,
            lines = lines,
            ground = ground,
            ink = ink,
            inkMuted = inkMuted,
            inkChip = inkChip,
            onOpenTitle = openTitle,
            onPlayChannel = { ch -> nav.open(Route.Player(Play.Live(ch, matchedChannels))) },
            onPlayLine = { hit -> nav.open(Route.Player(DialogueSearch.play(hit))) },
        )
    }
}

@Composable
private fun TvSearchLayout(
    text: String,
    onTextChange: (String) -> Unit,
    onKey: (String) -> Unit,
    note: String?,
    retry: (() -> Unit)?,
    channels: List<Channel>,
    results: List<LibraryItem>,
    lines: List<DialogueHit>,
    ground: Color,
    ink: Color,
    inkMuted: Color,
    inkChip: Color,
    onOpenTitle: (LibraryItem, androidx.compose.ui.geometry.Rect?) -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onPlayLine: (DialogueHit) -> Unit,
) {
    val focusFrame = remember { FocusFrameState() }
    val firstKeyFocus = remember { FocusRequester() }
    val firstResultFocus = remember { FocusRequester() }
    val hasResults = channels.isNotEmpty() || results.isNotEmpty() || lines.isNotEmpty()

    LaunchedEffect(Unit) {
        repeat(6) {
            withFrameNanos { }
            if (runCatching { firstKeyFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
    }

    CompositionLocalProvider(LocalFocusFrame provides focusFrame) {
        Box(
            Modifier
                .fillMaxSize()
                .background(ground)
                .onGloballyPositioned { focusFrame.setHost(it) }
                .testTag("search.screen"),
        ) {
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(start = 36.dp, end = 36.dp, top = 8.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                // Left side: query box + A-Z/0-9/Space/Backspace/Clear keyboard.
                Column(
                    Modifier
                        .width(296.dp)
                        .fillMaxHeight()
                        .focusGroup()
                        .focusRestorer(firstKeyFocus),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(inkChip)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("search.query"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Search, contentDescription = null, tint = inkMuted, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        // Up from the letters also gives access to the system keyboard and voice input.
                        BasicTextField(
                            value = text,
                            onValueChange = onTextChange,
                            singleLine = true,
                            modifier = Modifier.weight(1f).focusFrameTarget("search.input", 6.dp, focusFrame),
                            textStyle = MaterialTheme.typography.titleMedium.copy(color = ink),
                            cursorBrush = SolidColor(ink),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            decorationBox = { field ->
                                Box {
                                    if (text.isEmpty()) Text("Movies, shows and channels", color = inkMuted, fontSize = 15.sp)
                                    field()
                                }
                            },
                        )
                    }

                    Spacer(Modifier.height(2.dp))
                    TV_KEY_ROWS.forEachIndexed { rIdx, rowKeys ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            rowKeys.forEachIndexed { cIdx, label ->
                                val isFirst = rIdx == 0 && cIdx == 0
                                val isRightEdge = cIdx == rowKeys.lastIndex
                                TvSearchKey(
                                    label = label,
                                    ink = ink,
                                    inkChip = inkChip,
                                    focusKey = "key.$label",
                                    focusFrame = focusFrame,
                                    onClick = { onKey(label) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .then(if (isFirst) Modifier.focusRequester(firstKeyFocus) else Modifier)
                                        .then(
                                            if (isRightEdge && hasResults) Modifier.focusProperties { right = firstResultFocus }
                                            else Modifier,
                                        )
                                        .testTag("search.key.$label"),
                                )
                            }
                        }
                    }

                    // Bottom action row: Space, Backspace, Clear.
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TvSearchKey(
                            label = "Space",
                            ink = ink,
                            inkChip = inkChip,
                            focusKey = "key.SPACE",
                            focusFrame = focusFrame,
                            onClick = { onKey("SPACE") },
                            modifier = Modifier.weight(1.4f).testTag("search.key.space"),
                        )
                        TvSearchKey(
                            label = "Delete",
                            icon = Icons.Outlined.Backspace,
                            ink = ink,
                            inkChip = inkChip,
                            focusKey = "key.BACK",
                            focusFrame = focusFrame,
                            onClick = { onKey("BACK") },
                            modifier = Modifier.weight(1f).testTag("search.key.back"),
                        )
                        TvSearchKey(
                            label = "Clear",
                            ink = ink,
                            inkChip = inkChip,
                            focusKey = "key.CLEAR",
                            focusFrame = focusFrame,
                            onClick = { onKey("CLEAR") },
                            modifier = Modifier
                                .weight(1f)
                                .then(if (hasResults) Modifier.focusProperties { right = firstResultFocus } else Modifier)
                                .testTag("search.key.clear"),
                        )
                    }
                }

                // Right side: live-rearranging results (channels, movies & shows, dialogue Lines).
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    note?.let {
                        Text(
                            it,
                            fontFamily = Bricolage,
                            fontWeight = FontWeight.Medium,
                            fontSize = 15.sp,
                            color = inkMuted,
                            modifier = Modifier.searchRetry(retry).padding(bottom = 12.dp).testTag("search.note"),
                        )
                    }
                    if (hasResults) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            modifier = Modifier.fillMaxSize().focusRequester(firstResultFocus).focusRestorer(),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            if (channels.isNotEmpty()) {
                                item(key = "hdr-ch", span = { GridItemSpan(maxLineSpan) }) {
                                    Text(
                                        "On live TV",
                                        fontFamily = BricolageDisplay,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        letterSpacing = (-0.015).em,
                                        color = ink,
                                    )
                                }
                                itemsIndexed(channels, key = { _, c -> "ch-${c.ref}" }, span = { _, _ -> GridItemSpan(2) }) { idx, ch ->
                                    SearchChannelCard(
                                        channel = ch,
                                        ink = ink,
                                        inkMuted = inkMuted,
                                        inkChip = inkChip,
                                        phone = false,
                                        focusFrame = focusFrame,
                                        onClick = { onPlayChannel(ch) },
                                        modifier = Modifier.then(if (idx % 2 == 0) Modifier.focusProperties { left = firstKeyFocus } else Modifier),
                                    )
                                }
                            }
                            if (results.isNotEmpty()) {
                                if (channels.isNotEmpty()) {
                                    item(key = "hdr-titles", span = { GridItemSpan(maxLineSpan) }) {
                                        Text(
                                            if (results.any { it.kind == "recording" }) "Titles and recordings" else "Movies and shows",
                                            fontFamily = BricolageDisplay,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 18.sp,
                                            letterSpacing = (-0.015).em,
                                            color = ink,
                                            modifier = Modifier.padding(top = 6.dp),
                                        )
                                    }
                                }
                                val uniqueTitles = results.distinctBy { it.ref }
                                itemsIndexed(uniqueTitles, key = { _, it -> "res-${it.ref}" }) { idx, item ->
                                    SearchPosterCard(
                                        item = item,
                                        ink = ink,
                                        inkChip = inkChip,
                                        phone = false,
                                        focusFrame = focusFrame,
                                        onClick = { rect -> onOpenTitle(item, rect) },
                                        modifier = Modifier.then(if (idx % 4 == 0) Modifier.focusProperties { left = firstKeyFocus } else Modifier),
                                    )
                                }
                            }
                            if (lines.isNotEmpty()) {
                                item(key = "lines-heading", span = { GridItemSpan(maxLineSpan) }) {
                                    Text(
                                        "Lines",
                                        fontFamily = BricolageDisplay,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        letterSpacing = (-0.015).em,
                                        color = ink,
                                        modifier = Modifier.padding(top = 6.dp),
                                    )
                                }
                                val keys = uniqueKeys(lines.map { "line-${it.item.ref}-${it.startMs}" })
                                itemsIndexed(lines, key = { i, _ -> keys[i] }, span = { _, _ -> GridItemSpan(maxLineSpan) }) { _, hit ->
                                    DialogueRow(
                                        hit = hit,
                                        ink = ink,
                                        inkMuted = inkMuted,
                                        inkChip = inkChip,
                                        phone = false,
                                        focusFrame = focusFrame,
                                        onPlay = { onPlayLine(hit) },
                                        modifier = Modifier.focusProperties { left = firstKeyFocus },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Ink focus line on cream ground.
            SlidingFocusOverlay(
                state = focusFrame,
                defaultColor = ink,
                active = true,
            )
        }
    }
}

@Composable
private fun TvSearchKey(
    label: String,
    ink: Color,
    inkChip: Color,
    focusKey: String,
    focusFrame: FocusFrameState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    Box(
        modifier
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(inkChip)
            .focusFrameTarget(focusKey, 10.dp, focusFrame)
            .tileClickable(phone = false, onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = label
            },
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
        } else {
            Text(
                label,
                fontFamily = Bricolage,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = ink,
                maxLines = 1,
            )
        }
    }
}

private fun Modifier.searchRetry(retry: (() -> Unit)?): Modifier =
    if (retry == null) this else clickable(role = Role.Button, onClick = retry)

@Composable
private fun PhoneSearchLayout(
    text: String,
    onTextChange: (String) -> Unit,
    note: String?,
    retry: (() -> Unit)?,
    channels: List<Channel>,
    results: List<LibraryItem>,
    lines: List<DialogueHit>,
    ground: Color,
    ink: Color,
    inkMuted: Color,
    inkChip: Color,
    onOpenTitle: (LibraryItem, androidx.compose.ui.geometry.Rect?) -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onPlayLine: (DialogueHit) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val sidePad = Gutter
    Column(
        Modifier
            .fillMaxSize()
            .background(ground)
            .padding(top = 8.dp)
            .testTag("search.screen"),
    ) {
        BasicTextField(
            value = text,
            onValueChange = onTextChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.titleMedium.copy(
                fontFamily = Bricolage,
                fontWeight = FontWeight.SemiBold,
                color = ink,
            ),
            cursorBrush = SolidColor(ink),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier
                .padding(horizontal = sidePad)
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused }
                .testTag("search.field"),
            decorationBox = { inner ->
                Row(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(inkChip)
                        .border(
                            BorderStroke(if (focused) 2.5.dp else 1.dp, if (focused) ink else ink.copy(alpha = 0.22f)),
                            RoundedCornerShape(14.dp),
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Search, contentDescription = null, tint = inkMuted, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (text.isEmpty()) {
                            Text(
                                "Movies, shows and channels",
                                fontFamily = Bricolage,
                                fontWeight = FontWeight.Medium,
                                fontSize = 16.sp,
                                color = inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        inner()
                    }
                    if (text.isNotEmpty()) {
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button, onClickLabel = "Clear search") { onTextChange("") }
                                .semantics { contentDescription = "Clear search" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            },
        )
        note?.let {
            Text(
                it,
                fontFamily = Bricolage,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                color = inkMuted,
                modifier = Modifier.searchRetry(retry).padding(horizontal = sidePad, vertical = 14.dp).testTag("search.note"),
            )
        }
        LazyVerticalGrid(
            columns = touchWallColumns(3),
            contentPadding = PaddingValues(start = sidePad, end = sidePad, top = 6.dp, bottom = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (channels.isNotEmpty()) {
                item(key = "ph-ch-hdr", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "On live TV",
                        fontFamily = BricolageDisplay,
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                        letterSpacing = (-0.015).em,
                        color = ink,
                    )
                }
                items(channels, key = { "ch-${it.ref}" }, span = { GridItemSpan(maxLineSpan) }) { ch ->
                    SearchChannelCard(
                        channel = ch,
                        ink = ink,
                        inkMuted = inkMuted,
                        inkChip = inkChip,
                        phone = true,
                        focusFrame = null,
                        onClick = { onPlayChannel(ch) },
                    )
                }
            }
            if (results.isNotEmpty()) {
                if (channels.isNotEmpty()) {
                    item(key = "ph-titles-hdr", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            if (results.any { it.kind == "recording" }) "Titles and recordings" else "Movies and shows",
                            fontFamily = BricolageDisplay,
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp,
                            letterSpacing = (-0.015).em,
                            color = ink,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
                items(results.distinctBy { it.ref }, key = { "res-${it.ref}" }) { item ->
                    SearchPosterCard(
                        item = item,
                        ink = ink,
                        inkChip = inkChip,
                        phone = true,
                        focusFrame = null,
                        onClick = { rect -> onOpenTitle(item, rect) },
                    )
                }
            }
            if (lines.isNotEmpty()) {
                item(key = "lines-heading", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "Lines",
                        fontFamily = BricolageDisplay,
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                        letterSpacing = (-0.015).em,
                        color = ink,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                val keys = uniqueKeys(lines.map { "line-${it.item.ref}-${it.startMs}" })
                itemsIndexed(lines, key = { i, _ -> keys[i] }, span = { _, _ -> GridItemSpan(maxLineSpan) }) { _, hit ->
                    DialogueRow(
                        hit = hit,
                        ink = ink,
                        inkMuted = inkMuted,
                        inkChip = inkChip,
                        phone = true,
                        focusFrame = null,
                        onPlay = { onPlayLine(hit) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchChannelCard(
    channel: Channel,
    ink: Color,
    inkMuted: Color,
    inkChip: Color,
    phone: Boolean,
    focusFrame: FocusFrameState?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val prog = channel.now?.title?.takeIf { it.isNotBlank() } ?: channel.title
    val sub = listOfNotNull(channel.numberText, channel.title).joinToString(" ")
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(inkChip)
            .then(if (focusFrame != null) Modifier.focusFrameTarget("sch.${channel.ref}", 12.dp, focusFrame) else Modifier)
            .tileClickable(phone = phone, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = "$prog, $sub"
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp, 28.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(ink.copy(alpha = 0.85f)),
            contentAlignment = Alignment.Center,
        ) {
            if (!channel.image.isNullOrBlank()) {
                RemoteImage(channel.image, Modifier.fillMaxSize().padding(2.dp), ContentScale.Fit, size = ArtSize.Logo)
            } else {
                Icon(Icons.Outlined.LiveTv, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                prog,
                fontFamily = Bricolage,
                fontWeight = FontWeight.Bold,
                fontSize = 14.5.sp,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                sub,
                fontFamily = Bricolage,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                color = inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SearchPosterCard(
    item: LibraryItem,
    ink: Color,
    inkChip: Color,
    phone: Boolean,
    focusFrame: FocusFrameState?,
    onClick: (androidx.compose.ui.geometry.Rect?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val radius = if (phone) DesignTokens.pictureRadiusPhone else DesignTokens.pictureRadiusTv
    var bounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val title = item.cardTitle()
    val highlight = rememberCardHighlight()
    val action = Modifier.tileClickable(phone, onClick = { onClick(bounds) })
        .semantics { contentDescription = cardDescription(title) }
    Column(modifier.fillMaxWidth().trackCard(highlight).then(if (phone) action else Modifier).revealCardOnFocus(!phone)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(radius))
                .background(inkChip)
                .onGloballyPositioned { if (it.isAttached) bounds = it.boundsInRoot() }
                .then(if (focusFrame != null) Modifier.focusFrameTarget("sr.${item.ref}", radius, focusFrame) else Modifier)
                .then(if (phone) Modifier else action),
        ) {
            if (item.kind == "recording") {
                RemoteImage(item.image, Modifier.fillMaxSize().padding(8.dp), ContentScale.Fit, size = ArtSize.Logo)
                Text("Recording", color = ink, fontSize = 14.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(6.dp))
            } else RemoteImage(item.image, Modifier.fillMaxSize(), ContentScale.Crop, size = ArtSize.Poster)
        }
        if (title.isNotBlank()) {
            Spacer(Modifier.height(if (phone) 5.dp else 10.dp))
            CardTitle(title, ink, highlight)
        }
    }
}

/** One spoken line on cream ground: high-contrast ink text, where it's from, timestamp, and Play from here. */
@Composable
private fun DialogueRow(
    hit: DialogueHit,
    ink: Color,
    inkMuted: Color,
    inkChip: Color,
    phone: Boolean,
    focusFrame: FocusFrameState?,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(inkChip)
            .then(if (focusFrame != null) Modifier.focusFrameTarget("sline.${hit.item.ref}.${hit.startMs}", 12.dp, focusFrame) else Modifier)
            .tileClickable(phone = phone, onClick = onPlay)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("search.line"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                DialogueSearch.heading(hit.item),
                fontFamily = Bricolage,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            hit.before?.let {
                Text(it, fontFamily = Bricolage, fontSize = 14.sp, color = inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                hit.line,
                fontFamily = Bricolage,
                fontWeight = FontWeight.Bold,
                fontSize = 14.5.sp,
                color = ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            hit.after?.let {
                Text(it, fontFamily = Bricolage, fontSize = 14.sp, color = inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(Format.clock(hit.startMs), fontFamily = Bricolage, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = ink)
            Text("Play from here", fontFamily = Bricolage, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = inkMuted)
        }
    }
}

/** Search's Lines (GET /api/v1/search/dialogue): which queries go, and what a line plays. */
internal object DialogueSearch {
    /** How long typing must pause before the lines are asked for. */
    const val DEBOUNCE_MS = SEARCH_DEBOUNCE_MS

    /** The server takes 3 to 200 characters with at least 2 letters. */
    fun valid(q: String): Boolean = q.length in 3..200 && q.count { it.isLetter() } >= 2

    /** The server has dialogue search off (or is too old to have it): the section goes. */
    fun off(e: Throwable): Boolean = e is ClientError.Server && e.status == 404

    /** "Show · S1 · E3 · Episode" for an episode, "Movie (1999)" for a movie. */
    fun heading(item: LibraryItem): String {
        if (item.kind != "episode") return item.year?.let { "${item.title} ($it)" } ?: item.title
        val code = TitlePage.code(item.season?.toInt(), item.number?.toInt())
        return listOf(item.seriesTitle.orEmpty(), code, item.title).filter { it.isNotBlank() }.joinToString(" · ")
    }

    /** The play Play from here starts: the title, a little before the line ([DialogueHit.playFromMs]). */
    fun play(hit: DialogueHit): Play.Title {
        val i = hit.item
        val episode = i.kind == "episode"
        return Play.Title(i.ref, i.title, if (episode) i.seriesTitle else null, hit.playFromMs, i.image, episode)
    }
}

internal const val STILL_SEARCHING = "Still searching…"

/**
 * What the screen says under a search's last answer: a source still searching after the
 * retries (the server's incomplete) isn't "nothing called", and with results it's said too.
 */
internal fun searchNote(q: String, result: SearchResult): String? = when {
    result.items.isEmpty() && result.incomplete -> "A source is still searching for \"$q\". Try again in a moment."
    result.items.isEmpty() -> "Nothing called \"$q\"."
    result.incomplete -> "A source is still searching; more may show if you search again."
    else -> null
}
internal const val SEARCH_RETRIES = 3
internal const val SEARCH_RETRY_MS = 3_000L

/**
 * Asks again, a few times, while a source is still searching: the server answers a slow
 * source's search with what it has and `incomplete`, then keeps the late answer for the
 * next ask. [pending] shows each incomplete answer meanwhile.
 */
internal suspend fun searchUntilComplete(
    ask: suspend () -> SearchResult,
    pending: (SearchResult) -> Unit = {},
): SearchResult {
    var result = ask()
    var tries = 0
    while (result.incomplete && tries < SEARCH_RETRIES) {
        pending(result)
        delay(SEARCH_RETRY_MS)
        result = ask()
        tries++
    }
    return result
}
