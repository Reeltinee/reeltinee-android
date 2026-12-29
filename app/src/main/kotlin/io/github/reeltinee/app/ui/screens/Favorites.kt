package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.CollectionDetail
import io.github.reeltinee.app.api.HomeRow
import io.github.reeltinee.app.api.ItemDetail
import io.github.reeltinee.app.api.LibraryCollection
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.LibraryLanding
import io.github.reeltinee.app.api.NowNext
import io.github.reeltinee.app.api.Recording
import io.github.reeltinee.app.api.name
import io.github.reeltinee.app.api.scheduledBy
import io.github.reeltinee.app.ui.ArtSize
import io.github.reeltinee.app.ui.BricolageDisplay
import io.github.reeltinee.app.ui.CANCEL_REFUSED
import io.github.reeltinee.app.ui.Centered
import io.github.reeltinee.app.ui.ChoiceButton
import io.github.reeltinee.app.ui.ChoiceDialog
import io.github.reeltinee.app.ui.Format
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.placeSecondary
import io.github.reeltinee.app.ui.LocalDvr
import io.github.reeltinee.app.ui.LocalDvrEnabled
import io.github.reeltinee.app.ui.PhoneUnderlineTabs
import io.github.reeltinee.app.ui.LocalDvrRetry
import io.github.reeltinee.app.ui.touchWallColumns
import io.github.reeltinee.app.ui.touchCardCount
import io.github.reeltinee.app.ui.CurrentLayoutPlan
import io.github.reeltinee.app.ui.LayoutPlan
import kotlinx.coroutines.delay
import io.github.reeltinee.app.ui.mayChange
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.LocalReturns
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.PlaceActionWord
import io.github.reeltinee.app.ui.PlaceTab
import io.github.reeltinee.app.ui.Play
import io.github.reeltinee.app.ui.Removal
import io.github.reeltinee.app.ui.RemovalDialog
import io.github.reeltinee.app.ui.RemovalRequest
import io.github.reeltinee.app.ui.Route
import io.github.reeltinee.app.ui.SidePanelInfo
import io.github.reeltinee.app.ui.TitleFacts
import io.github.reeltinee.app.ui.TvPlaceWallScaffold
import io.github.reeltinee.app.ui.WallPosterCard
import io.github.reeltinee.app.ui.WallWideCard
import io.github.reeltinee.app.ui.cancelRefused
import io.github.reeltinee.app.ui.focusFrameTarget
import io.github.reeltinee.app.ui.cardParts
import io.github.reeltinee.app.ui.load
import io.github.reeltinee.app.ui.prefetchArt
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.time.Instant

/** Legacy home favorites preview count, kept for unit-test compatibility. */
internal const val FAVORITES_ON_HOME = 8

/** At a program boundary the previous program must not linger while the guide refreshes. */
internal fun NowNext.at(time: Instant): NowNext = copy(
    now = HomeModel.airing(now, time) ?: HomeModel.airing(next, time),
)

/** Saved place tab keys and pure rules (unit-tested). */
internal object SavedModel {
    const val TAB_TITLES = "titles"
    const val TAB_CHANNELS = "channels"
    const val TAB_RECORDINGS = "recordings"

    val filters = listOf(PlaceTab("all", "All"), PlaceTab("movie", "Movies"), PlaceTab("series", "Shows"))
    val tabs = listOf(
        PlaceTab(TAB_TITLES, "Movies and shows"),
        PlaceTab(TAB_CHANNELS, "Channels"),
        PlaceTab(TAB_RECORDINGS, "Recordings"),
    )
}

@Composable
fun FavoritesScreen(kind: String?, covered: Boolean = false) {
    val nav = LocalNav.current
    val services = LocalServices.current
    val client = services.client
    val context = LocalContext.current
    val store = LocalHomeStore.current
    val returns = LocalReturns.current
    val brand = LocalBrand.current
    val phone = LocalPhone.current
    val dvr = LocalDvr.current
    val scope = rememberCoroutineScope()

    val available = LocalDvrEnabled.current != false
    val tabs = if (available) SavedModel.tabs else SavedModel.tabs.dropLast(1)
    var titles by remember { mutableStateOf(emptyList<LibraryItem>()) }
    var titlesLoading by remember { mutableStateOf(true) }
    var partialTitleError by remember { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf(kind ?: "all") }
    var filtering by remember { mutableStateOf(false) }
    var retryTick by remember { mutableIntStateOf(0) }
    var recordings by remember { mutableStateOf<List<Recording>?>(null) }
    var recordingsFailed by remember { mutableStateOf(false) }
    val retryDvr = LocalDvrRetry.current
    val channelNow = remember(client) { mutableStateMapOf<String, NowNext>() }
    var dvrNotice by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<RemovalRequest?>(null) }
    var menuRecording by remember { mutableStateOf<Recording?>(null) }
    var removing by remember { mutableStateOf(false) }

    var selectedTab by rememberSaveable { mutableStateOf(SavedModel.TAB_TITLES) }

    val tv = LocalLiveTv.current
    val hidden = covered || io.github.reeltinee.app.ui.LocalCovered.current
    LaunchedEffect(available) {
        if (!available && selectedTab == SavedModel.TAB_RECORDINGS) selectedTab = SavedModel.TAB_TITLES
    }
    LaunchedEffect(client, returns, hidden, retryTick) {
        if (hidden) return@LaunchedEffect
        tv?.refreshFavorites()
        titlesLoading = true
        partialTitleError = null
        // The unfiltered endpoint preserves the order across movies and shows.
        nav.load {
            client.allFavorites(null) { page ->
                if (page.size >= titles.size) titles = page
            }
        }.onSuccess { titles = it }.onFailure { partialTitleError = "Couldn't load all saved titles." }
        titlesLoading = false
    }
    LaunchedEffect(client, returns, hidden, retryTick, available) {
        if (!hidden && available) {
            nav.load { client.dvrRecordings() }
                .onSuccess { recordings = it; recordingsFailed = false }
                .onFailure { recordingsFailed = true }
        }
    }
    val channelError = if (tv?.savedFailed == true) "Couldn't load all saved channels." else null
    val channelsLoading = tv?.savedChannels == null && channelError == null
    val allTitles = remember(titles, filter) {
        titles.filter { (it.kind == "movie" || it.kind == "series") && (filter == "all" || filter == it.kind) }
    }
    LaunchedEffect(allTitles) {
        prefetchArt(context, services, allTitles.take(24).map { it.image }, ArtSize.Poster)
    }

    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(hidden) {
        if (hidden) return@LaunchedEffect
        while (true) {
            now = Instant.now()
            delay(30_000)
        }
    }
    val savedChannels = tv?.savedChannels ?: remember(store.home) {
        store.home?.rows?.firstOrNull { it.id == "favorites" }?.items.orEmpty()
            .filter { it.isChannel }.distinctBy { it.ref }.map { it.asChannel() }
    }
    val hiddenChannels by client.hiddenChannels.collectAsState()
    val lineup = remember(savedChannels, hiddenChannels) {
        savedChannels.filterNot { it.ref in hiddenChannels.orEmpty() }
    }
    fun program(channel: Channel): NowNext =
        (store.nn[channel.ref] ?: channelNow[channel.ref] ?: NowNext(channel, channel.now)).at(now)

    // Only visible cards need program artwork. Never fan out one request per saved channel.
    @Composable
    fun visibleProgram(channel: Channel): NowNext {
        val entry = program(channel)
        if (!hidden && channel.ref !in store.nn && entry.now == null) {
            LaunchedEffect(channel.ref, now) {
                nav.load { client.nowNext(channel.ref) }.onSuccess { channelNow[channel.ref] = it }
            }
        }
        return entry
    }
    val savedRecordings = remember(recordings) { recordings.orEmpty().distinctBy { it.id } }
    val notices = recordingNotices()
    val recordingError = when {
        recordingsFailed -> "Couldn't load recordings."
        retryDvr != null -> "Couldn't check recording permissions."
        else -> null
    }
    val emptyMessage = when (selectedTab) {
        SavedModel.TAB_RECORDINGS -> if (recordings == null) "Loading…" else "No recordings yet."
        SavedModel.TAB_CHANNELS -> if (channelsLoading) "Loading…" else "No saved channels yet."
        else -> when {
            titlesLoading -> "Loading…"
            filter == "movie" -> "No saved movies yet."
            filter == "series" -> "No saved shows yet."
            else -> "No saved movies or shows yet."
        }
    }
    val tabError = when (selectedTab) {
        SavedModel.TAB_TITLES -> partialTitleError
        SavedModel.TAB_RECORDINGS -> recordingError
        SavedModel.TAB_CHANNELS -> channelError
        else -> null
    }
    fun retrySaved() {
        retryDvr?.invoke()
        retryTick++
    }

    fun requestRemove(recording: Recording) {
        if (removing || !dvr.mayChange(recording.canDelete)) return
        val removal = Removal.deleting(recording.state)
        confirm = RemovalRequest(removal, recording.title, Removal.scheduler(recording.mine, recording.owner?.name)) {
            if (!removing) {
                removing = true
                scope.launch {
                    try {
                        nav.load { client.deleteRecording(recording.id, onlyScheduled = removal == Removal.Cancel) }
                            .onSuccess { recordings = recordings.orEmpty().filterNot { it.id == recording.id } }
                            .onFailure { e ->
                                if (cancelRefused(e)) {
                                    dvrNotice = CANCEL_REFUSED
                                    nav.load { client.dvrRecordings() }.onSuccess { recordings = it }
                                } else {
                                    dvrNotice = "Couldn't ${if (removal == Removal.Cancel) "cancel" else "delete"} this recording. Try again later."
                                }
                            }
                    } finally {
                        removing = false
                    }
                }
            }
        }
    }

    fun requestStop(recording: Recording) {
        if (removing || !dvr.stop || !dvr.mayChange(recording.canDelete)) return
        confirm = RemovalRequest(Removal.Stop, recording.title, Removal.scheduler(recording.mine, recording.owner?.name)) {
            if (!removing) {
                removing = true
                scope.launch {
                    try {
                        nav.load { client.stopRecording(recording.id) }
                            .onSuccess { got ->
                                recordings = recordings.orEmpty().map { if (it.id == got.id) got else it }
                                nav.load { client.dvrRecordings() }.onSuccess { recordings = it }
                            }
                            .onFailure { dvrNotice = "Couldn't stop this recording. Try again later." }
                    } finally {
                        removing = false
                    }
                }
            }
        }
    }

    fun playRecording(r: Recording) {
        val ref = r.item ?: return
        nav.open(Route.Player(Play.Title(ref, r.title, r.channelName, r.positionMs ?: 0, attribution = scheduledBy(r.owner, r.mine))))
    }

    menuRecording?.let { r ->
        val first = remember { FocusRequester() }
        ChoiceDialog(r.title, onDismiss = { menuRecording = null }) {
            if (r.item == null) {
                Text(cardParts(recordingBadge(r.state), r.channelName, r.subtitle, r.description)
                    .joinToString(" · "), color = brand.text)
            }
            if (r.item != null) {
                ChoiceButton("Play", first) { menuRecording = null; playRecording(r) }
            }
            if (dvr.mayChange(r.canDelete) && dvr.stop && r.state == "recording") {
                ChoiceButton(Removal.Stop.action) { menuRecording = null; requestStop(r) }
            }
            if (dvr.mayChange(r.canDelete)) {
                ChoiceButton(Removal.deleting(r.state).action) { menuRecording = null; requestRemove(r) }
            }
            ChoiceButton("Close") { menuRecording = null }
        }
    }
    if (dvr.canRecord) confirm?.let { RemovalDialog(it) { confirm = null } }
    dvrNotice?.let { msg ->
        ChoiceDialog("Recordings", onDismiss = { dvrNotice = null }) {
            Text(msg, style = MaterialTheme.typography.bodyMedium, color = brand.textMuted)
            ChoiceButton("OK") { dvrNotice = null }
        }
    }

    val hasWallItems = when (selectedTab) {
        SavedModel.TAB_TITLES -> allTitles.isNotEmpty()
        SavedModel.TAB_CHANNELS -> lineup.isNotEmpty()
        else -> savedRecordings.isNotEmpty()
    }
    if (phone) {
        // Share the same scrolling grid between portrait posters and wider channel/recording cards.
        val compact = CurrentLayoutPlan == LayoutPlan.CompactPhone
        // Count both kinds of cards separately, then divide the row evenly for either kind.
        val density = LocalDensity.current
        val inset = 16.dp
        val gap = 10.dp
        val available = LocalWindowInfo.current.containerSize.width / density.density - 2 * inset.value
        val scale = density.fontScale.coerceAtLeast(1f)
        fun columns(minWidth: Int) = ((available + gap.value) / (minWidth * scale + gap.value)).toInt().coerceAtLeast(1)
        val posterColumns = if (compact) touchCardCount(3) else columns(140)
        val wideColumns = if (compact) touchCardCount(2) else columns(230)
        Column(Modifier.fillMaxSize().background(brand.tileSaved)) {
            PhoneUnderlineTabs(tabs, selectedTab, { selectedTab = it }, spacing = 10.dp)
            if (selectedTab == SavedModel.TAB_TITLES) {
                PhoneUnderlineTabs(SavedModel.filters, filter, { filter = it })
            }
            tabError?.let { err ->
                Row(Modifier.padding(horizontal = inset), verticalAlignment = Alignment.CenterVertically) {
                    Text(err, color = brand.text, modifier = Modifier.weight(1f))
                    PlaceActionWord("Try again", active = true, phone = true, onClick = ::retrySaved)
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(if (selectedTab == SavedModel.TAB_TITLES) posterColumns else wideColumns),
                modifier = Modifier.fillMaxSize().testTag("favorites.grid"),
                contentPadding = PaddingValues(start = inset, end = inset, top = 8.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                if (!hasWallItems && tabError == null) {
                    item(span = { GridItemSpan(maxLineSpan) }) { Text(emptyMessage, color = brand.placeSecondary) }
                }
                when (selectedTab) {
                    SavedModel.TAB_TITLES -> items(allTitles, key = { "fav-${it.ref}" }) { item ->
                        WallPosterCard(item, phone = true, focusKey = "fav-${item.ref}",
                            onClick = { rect -> nav.open(Route.Detail(item.ref, rect)) })
                    }
                    SavedModel.TAB_CHANNELS -> items(lineup, key = { "ch-${it.ref}" }) { channel ->
                        val entry = visibleProgram(channel)
                        PhoneSavedChannelCard(entry, now) {
                            nav.open(Route.Player(Play.Live(entry.channel.copy(now = entry.now), lineup)))
                        }
                    }
                    SavedModel.TAB_RECORDINGS -> items(savedRecordings, key = { "rec-${it.id}" }) { r ->
                        PhoneSavedRecordingCard(
                            r = r,
                            notice = notices[r.item],
                            onClick = { if (r.item != null) playRecording(r) else menuRecording = r },
                            onLongClick = if (dvr.mayChange(r.canDelete)) { { menuRecording = r } } else null,
                        )
                    }
                }
            }
        }
        return
    }

    // TV layout: Movies and shows / Channels / Recordings tabs + fixed 305 dp right side panel.
    val focus = remember { FocusedCard() }
    LaunchedEffect(focus) { focus.settle() }
    val details = remember { mutableStateMapOf<String, ItemDetail>() }

    val byRef = remember(allTitles) { allTitles.associateBy { it.ref } }
    val leadTitle = if (selectedTab == SavedModel.TAB_TITLES) allTitles.firstOrNull() else null
    LaunchedEffect(focus, byRef, selectedTab) {
        if (selectedTab != SavedModel.TAB_TITLES) return@LaunchedEffect
        snapshotFlow { byRef[(focus.rested as? LibraryItem)?.ref] ?: leadTitle }.collectLatest { item ->
            if (item == null || item.isChannel || details.containsKey(item.ref)) return@collectLatest
            nav.load { client.item(item.ref) }.onSuccess { details[item.ref] = it }
        }
    }

    val panelInfo: SidePanelInfo? = when (selectedTab) {
        SavedModel.TAB_TITLES -> {
            val item = byRef[(focus.rested as? LibraryItem)?.ref] ?: leadTitle
            item?.let { i ->
                val d = details[i.ref]
                SidePanelInfo(
                    key = "fav:${i.ref}",
                    title = d?.title ?: i.title,
                    wideImage = d?.backdrop ?: i.image,
                    logo = d?.logo,
                    facts = TitleFacts.of(
                        year = d?.year ?: i.year,
                        runtimeSeconds = d?.runtimeSeconds,
                        genres = d?.genres ?: i.genres,
                        imdb = d?.ratings?.imdb ?: i.ratings?.imdb,
                    ),
                    overview = d?.overview,
                )
            }
        }
        SavedModel.TAB_CHANNELS -> {
            val ref = (focus.rested as? NowNext)?.channel?.ref
            val ch = (lineup.firstOrNull { it.ref == ref } ?: lineup.firstOrNull())?.let(::program)
            ch?.let { entry ->
                val prog = HomeModel.airing(entry.now, now) ?: entry.now
                val chLine = cardParts(entry.channel.numberText, entry.channel.title).joinToString("  ")
                val span = prog?.let { Format.span(it.startAt, it.stopAt) }
                SidePanelInfo(
                    key = "ch:${entry.channel.ref}",
                    title = prog?.title ?: entry.channel.title,
                    wideImage = prog?.let { HomeModel.liveArt(it).path },
                    landscapeOnly = prog?.let { HomeModel.liveArt(it).landscapeOnly } ?: false,
                    why = chLine,
                    facts = span,
                    overview = prog?.description,
                )
            }
        }
        else -> {
            val rec = savedRecordings.firstOrNull { it.id == (focus.rested as? Recording)?.id } ?: savedRecordings.firstOrNull()
            rec?.let { r ->
                val left = Format.timeLeft(r.durationMs, r.positionMs)
                SidePanelInfo(
                    key = "rec:${r.id}",
                    title = r.title,
                    wideImage = r.channelImage,
                    why = r.channelName,
                    facts = cardParts(notices[r.item] ?: recordingBadge(r.state), r.subtitle?.takeIf { it.isNotBlank() } ?: left, scheduledBy(r.owner, r.mine)).joinToString(" · ").ifEmpty { null },
                    overview = r.description,
                )
            }
        }
    }

    val firstCard = remember { FocusRequester() }
    val tabsFocus = remember { FocusRequester() }
    if (filtering) {
        val current = remember { FocusRequester() }
        ChoiceDialog("Movies and shows", onDismiss = { filtering = false }) {
            SavedModel.filters.forEach { option ->
                ChoiceButton(option.label, current.takeIf { filter == option.key }) {
                    filter = option.key
                    focus.value = null
                    filtering = false
                }
            }
        }
    }
    val grid = rememberLazyGridState()
    val lostCard = when (val old = focus.value) {
        is LibraryItem -> old.ref !in byRef
        is NowNext -> lineup.none { it.ref == old.channel.ref }
        is Recording -> savedRecordings.none { it.id == old.id }
        else -> false
    }
    LaunchedEffect(selectedTab, filter, hasWallItems, lostCard, hidden) {
        if (hidden) return@LaunchedEffect
        if (lostCard) focus.value = null
        if (hasWallItems && focus.value != null) return@LaunchedEffect
        if (hasWallItems) grid.requestScrollToItem(0)
        val target = if (hasWallItems) firstCard else tabsFocus
        repeat(6) {
            withFrameNanos { }
            if (runCatching { target.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
    }

    TvPlaceWallScaffold(
        title = "Saved",
        background = brand.tileSaved,
        tabs = tabs,
        selectedTab = selectedTab,
        onSelectTab = {
            selectedTab = it
            focus.value = null
        },
        tabsFocusRequester = tabsFocus,
        wallFocusRequester = if (hasWallItems) FocusRequester.Default else null,
        trailingAction = if (tabError != null) {
            { frame ->
                PlaceActionWord(
                    label = "Try again",
                    active = true,
                    phone = false,
                    onClick = ::retrySaved,
                    modifier = Modifier.focusFrameTarget("saved.retry", 8.dp, frame),
                )
            }
        } else if (selectedTab == SavedModel.TAB_TITLES) {
            { frame ->
                PlaceActionWord(
                    label = SavedModel.filters.first { it.key == filter }.label,
                    active = filter != "all",
                    phone = false,
                    onClick = { filtering = true },
                    modifier = Modifier.focusFrameTarget("saved.filter", 8.dp, frame).testTag("saved.filter"),
                )
            }
        } else null,
        panel = panelInfo,
        emptyPanelText = tabError ?: emptyMessage,
    ) { frame ->
        when (selectedTab) {
            SavedModel.TAB_TITLES -> {
                if (allTitles.isEmpty()) {
                    Centered(partialTitleError ?: emptyMessage)
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(6),
                        state = grid,
                        modifier = Modifier.fillMaxSize().focusRestorer().testTag("favorites.grid"),
                        contentPadding = PaddingValues(start = 36.dp, end = 18.dp, top = 12.dp, bottom = 36.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        partialTitleError?.let { err ->
                            item(key = "tv-partial-err", span = { GridItemSpan(maxLineSpan) }) {
                                Text(err, style = MaterialTheme.typography.bodyMedium, color = brand.text, modifier = Modifier.padding(bottom = 6.dp))
                            }
                        }
                        itemsIndexed(allTitles, key = { _, i -> "fav-${i.ref}" }) { idx, item ->
                            val mod = if (idx == 0) Modifier.focusRequester(firstCard) else Modifier
                            WallPosterCard(
                                item = item,
                                phone = false,
                                focusKey = "fav-${item.ref}",
                                focusFrame = frame,
                                onFocus = { focus.value = item },
                                onClick = { rect -> nav.open(Route.Detail(item.ref, rect)) },
                                modifier = mod.focusProperties { if (idx < 6) up = tabsFocus },
                            )
                        }
                    }
                }
            }
            SavedModel.TAB_CHANNELS -> {
                if (lineup.isEmpty()) {
                    Centered(channelError ?: if (channelsLoading) "Loading…" else "No saved channels yet.")
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        state = grid,
                        modifier = Modifier.fillMaxSize().focusRestorer().testTag("favorites.channels"),
                        contentPadding = PaddingValues(start = 36.dp, end = 18.dp, top = 12.dp, bottom = 36.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        itemsIndexed(lineup, key = { _, e -> "ch-${e.ref}" }) { idx, channel ->
                            val entry = visibleProgram(channel)
                            val mod = if (idx == 0) Modifier.focusRequester(firstCard) else Modifier
                            val prog = HomeModel.airing(entry.now, now) ?: entry.now
                            val art = prog?.let { HomeModel.liveArt(it) }
                            WallWideCard(
                                title = prog?.title ?: entry.channel.title,
                                subtitle = cardParts(entry.channel.numberText, entry.channel.title).joinToString(" "),
                                image = art?.path,
                                landscapeOnly = art?.landscapeOnly ?: false,
                                phone = false,
                                focusKey = "ch-${entry.channel.ref}",
                                focusFrame = frame,
                                logo = entry.channel.image,
                                progress = prog?.let { HomeModel.fraction(it, now) },
                                onFocus = { focus.value = entry },
                                onClick = { nav.open(Route.Player(Play.Live(entry.channel.copy(now = entry.now), lineup))) },
                                modifier = mod.focusProperties { if (idx < 3) up = tabsFocus },
                            )
                        }
                    }
                }
            }
            else -> {
                if (savedRecordings.isEmpty()) {
                    Centered(recordingError ?: if (recordings == null) "Loading…" else "No recordings yet.")
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        state = grid,
                        modifier = Modifier.fillMaxSize().focusRestorer().testTag("favorites.recordings"),
                        contentPadding = PaddingValues(start = 36.dp, end = 18.dp, top = 12.dp, bottom = 36.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        itemsIndexed(savedRecordings, key = { _, r -> "rec-${r.id}" }) { idx, r ->
                            val mod = if (idx == 0) Modifier.focusRequester(firstCard) else Modifier
                            val left = Format.timeLeft(r.durationMs, r.positionMs)
                            WallWideCard(
                                title = r.title,
                                subtitle = cardParts(r.channelName, r.subtitle?.takeIf { it.isNotBlank() } ?: left).joinToString(" · ").ifEmpty { null },
                                image = null,
                                phone = false,
                                focusKey = "rec-${r.id}",
                                focusFrame = frame,
                                logo = r.channelImage,
                                badge = notices[r.item] ?: recordingBadge(r.state),
                                badgeLive = r.state == "recording",
                                progress = r.durationMs?.let { d -> if (d > 0 && (r.positionMs ?: 0) > 0) (r.positionMs!!.toFloat() / d).coerceAtMost(1f) else null },
                                onFocus = { focus.value = r },
                                onClick = { if (r.item != null) playRecording(r) else menuRecording = r },
                                onLongClick = if (dvr.mayChange(r.canDelete)) { { menuRecording = r } } else null,
                                modifier = mod.focusProperties { if (idx < 3) up = tabsFocus },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneSavedChannelCard(entry: NowNext, now: Instant, onClick: () -> Unit) {
    val prog = HomeModel.airing(entry.now, now) ?: entry.now
    val art = prog?.let { HomeModel.liveArt(it) }
    val chLine = cardParts(entry.channel.numberText, entry.channel.title).joinToString(" ")
    val left = prog?.let { p ->
        val rem = (p.stopAt.toEpochMilli() - now.toEpochMilli()).coerceAtLeast(0)
        if (rem > 0) "${Format.remaining(rem)} left" else null
    }
    WallWideCard(
        title = prog?.title ?: chLine,
        subtitle = cardParts(chLine.takeIf { prog != null }, left).joinToString("\n").ifEmpty { null },
        image = art?.path,
        landscapeOnly = art?.landscapeOnly ?: false,
        logo = entry.channel.image,
        phone = true,
        focusKey = entry.channel.ref,
        progress = prog?.let { HomeModel.fraction(it, now) },
        onClick = onClick,
    )
}

/** Finished-recording notices also travel with the playable recording outside Suggestions. */
@Composable
internal fun recordingNotices(): Map<String, String> {
    val store = LocalHomeStore.current
    return remember(store.home, store.dismissals.dismissed, store.libraryConnected) {
        if (store.libraryConnected) emptyMap() else HomeModel.readyForYou(store.home, store.dismissals.dismissed)
            .filter { it.kind == "recording" }
            .associate { it.ref to (it.ready?.body?.takeIf(String::isNotBlank) ?: "Recording finished") }
    }
}

@Composable
private fun PhoneSavedRecordingCard(r: Recording, notice: String?, onClick: () -> Unit, onLongClick: (() -> Unit)?) {
    val left = Format.timeLeft(r.durationMs, r.positionMs)
    WallWideCard(
        title = r.title,
        subtitle = cardParts(r.channelName, r.subtitle?.takeIf { it.isNotBlank() } ?: left).joinToString(" · ").ifEmpty { null },
        attribution = scheduledBy(r.owner, r.mine),
        image = null,
        logo = r.channelImage,
        badge = notice ?: recordingBadge(r.state),
        badgeLive = r.state == "recording",
        phone = true,
        focusKey = r.id,
        onClick = onClick,
        onLongClick = onLongClick,
    )
}

/** Pure helpers for saved rows, featured lists, and collections (unit-tested). */
internal object FavoritesModel {
    fun part(chosen: String?, films: Int, shows: Int): String = when {
        chosen == "movie" || chosen == "series" -> chosen
        films == 0 && shows > 0 -> "series"
        else -> "movie"
    }

    fun homeRow(all: List<LibraryItem>): Pair<List<LibraryItem>, Boolean> = all.take(FAVORITES_ON_HOME) to all.isNotEmpty()

    fun featuredLists(landing: LibraryLanding?): List<HomeRow> =
        landing?.streamNow.orEmpty().filter { it.id.startsWith("stream_source_") && it.items.isNotEmpty() }

    fun collections(landing: LibraryLanding?): List<LibraryCollection> =
        landing?.collections.orEmpty().filter { (it.count ?: 1) > 0 }.distinctBy { it.ref }
}

/**
 * A collection's page on flat [Brand.tileMovies]: its name, count, overview, and titles wall.
 */
@Composable
fun CollectionScreen(ref: String, name: String) {
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val brand = LocalBrand.current
    val phone = LocalPhone.current
    var detail by remember(ref) { mutableStateOf<CollectionDetail?>(null) }
    var message by remember(ref) { mutableStateOf<String?>(null) }
    var retry by remember(ref) { mutableIntStateOf(0) }
    LaunchedEffect(client, ref, retry) {
        message = null
        nav.load { client.collection(ref) }.onSuccess { detail = it }.onFailure { message = it.message ?: "Couldn't load this collection." }
    }
    if (phone) {
        Column(Modifier.fillMaxSize().background(brand.tileMovies)) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp), horizontalArrangement = Arrangement.End) {
                PlaceActionWord("Close", active = true, phone = true, onClick = nav.back,
                    modifier = Modifier.testTag("collection.close"))
            }
            CollectionContents(ref, name, detail, message) { retry++ }
        }
    } else CollectionContents(ref, name, detail, message) { retry++ }
}

@Composable
private fun CollectionContents(ref: String, name: String, d: CollectionDetail?, message: String?, retry: () -> Unit) {
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val brand = LocalBrand.current
    val phone = LocalPhone.current
    if (d == null) {
        Column(
            Modifier.fillMaxSize().background(brand.tileMovies),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(message ?: "Loading…", color = brand.text)
            if (message != null) ChoiceButton("Try again") { retry() }
        }
        return
    }
    val items = remember(d) { d.items.distinctBy { it.ref } }
    if (phone) {
        LazyVerticalGrid(
            columns = touchWallColumns(3),
            modifier = Modifier.fillMaxSize().background(brand.tileMovies).testTag("collection.grid"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "hero", span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(bottom = 12.dp)) {
                    Text(d.name.ifBlank { name }, fontFamily = BricolageDisplay, fontWeight = FontWeight.Bold, fontSize = 28.sp, letterSpacing = (-0.015).em, color = brand.text, maxLines = 2)
                    val count = d.count ?: items.size
                    Text(if (count == 1) "1 title" else "$count titles", style = MaterialTheme.typography.bodyMedium, color = brand.text.copy(alpha = 0.85f))
                    d.overview?.takeIf { it.isNotBlank() }?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = brand.text.copy(alpha = 0.92f), maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (items.isEmpty()) {
                item(key = "none", span = { GridItemSpan(maxLineSpan) }) {
                    Text("Nothing in this collection that you can watch.", style = MaterialTheme.typography.bodyLarge, color = brand.text.copy(alpha = 0.85f))
                }
            }
            items(items, key = { "c-${it.ref}" }) { item ->
                WallPosterCard(item = item, phone = true, focusKey = "c-${item.ref}", onClick = { rect -> nav.open(Route.Detail(item.ref, rect)) })
            }
        }
        return
    }

    val focus = remember(ref) { FocusedCard() }
    LaunchedEffect(focus) { focus.settle() }
    val details = remember(ref) { mutableStateMapOf<String, ItemDetail>() }
    val lead = items.firstOrNull()
    LaunchedEffect(focus, lead) {
        snapshotFlow { (focus.rested as? LibraryItem) ?: lead }.collectLatest { item ->
            if (item == null || details.containsKey(item.ref)) return@collectLatest
            nav.load { client.item(item.ref) }.onSuccess { details[item.ref] = it }
        }
    }
    val panelItem = (focus.rested as? LibraryItem) ?: lead
    val panelInfo = panelItem?.let { i ->
        val det = details[i.ref]
        SidePanelInfo(
            key = i.ref,
            title = det?.title ?: i.title,
            wideImage = det?.backdrop ?: d.backdrop ?: i.image,
            logo = det?.logo,
            why = if ((d.count ?: items.size) == 1) "1 title" else "${d.count ?: items.size} titles",
            facts = TitleFacts.of(year = det?.year ?: i.year, runtimeSeconds = det?.runtimeSeconds, genres = det?.genres ?: i.genres, imdb = det?.ratings?.imdb ?: i.ratings?.imdb),
            overview = d.overview ?: det?.overview,
        )
    }
    var lastTitle by rememberSaveable(ref) { mutableStateOf<String?>(null) }
    val first = remember(ref) { FocusRequester() }
    val grid = rememberLazyGridState()
    val target = remember(items) { items.indexOfFirst { it.ref == lastTitle }.coerceAtLeast(0) }
    LaunchedEffect(items.isNotEmpty()) {
        if (items.isEmpty()) return@LaunchedEffect
        withFrameNanos { }
        if (grid.layoutInfo.visibleItemsInfo.none { it.index == target }) grid.scrollToItem(target)
        repeat(6) {
            withFrameNanos { }
            if (runCatching { first.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
    }
    TvPlaceWallScaffold(
        title = d.name.ifBlank { name },
        background = brand.tileMovies,
        panel = panelInfo,
        emptyPanelText = d.overview ?: "Nothing in this collection that you can watch.",
    ) { frame ->
        if (items.isEmpty()) {
            Centered("Nothing in this collection that you can watch.")
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                state = grid,
                modifier = Modifier.fillMaxSize().focusRestorer(first).testTag("collection.grid"),
                contentPadding = PaddingValues(start = 36.dp, end = 18.dp, top = 12.dp, bottom = 36.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(items, key = { _, i -> "c-${i.ref}" }) { idx, item ->
                    WallPosterCard(
                        item = item,
                        phone = false,
                        focusKey = "c-${item.ref}",
                        focusFrame = frame,
                        onFocus = { focus.value = item; lastTitle = item.ref },
                        onClick = { rect -> lastTitle = item.ref; nav.open(Route.Detail(item.ref, rect)) },
                        modifier = if (idx == target) Modifier.focusRequester(first) else Modifier,
                    )
                }
            }
        }
    }
}
