package io.github.reeltinee.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import io.github.reeltinee.app.ui.PlaceActionWord
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.reeltinee.app.Session
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.HomeRowPref
import io.github.reeltinee.app.api.HomeRows
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.LibraryLanding
import io.github.reeltinee.app.api.Me
import io.github.reeltinee.app.api.NowNext
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.api.scheduledBy
import io.github.reeltinee.app.ui.ArtSize
import io.github.reeltinee.app.ui.Bricolage
import io.github.reeltinee.app.ui.BricolageDisplay
import io.github.reeltinee.app.ui.HighlightedTitle
import io.github.reeltinee.app.ui.rememberCardHighlight
import io.github.reeltinee.app.ui.trackCard
import io.github.reeltinee.app.ui.Caption
import io.github.reeltinee.app.ui.Centered
import io.github.reeltinee.app.ui.ChoiceButton
import io.github.reeltinee.app.ui.ChoiceDialog
import io.github.reeltinee.app.ui.CurrentLayoutPlan
import io.github.reeltinee.app.ui.touchWallColumns
import io.github.reeltinee.app.ui.DesignTokens
import io.github.reeltinee.app.ui.FocusFrameState
import io.github.reeltinee.app.ui.Format
import io.github.reeltinee.app.ui.Gutter
import io.github.reeltinee.app.ui.IsTallTablet
import io.github.reeltinee.app.ui.LayoutPlan
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalCovered
import io.github.reeltinee.app.ui.LocalFocusFrame
import io.github.reeltinee.app.ui.LocalKids
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.LocalReadyNotices
import io.github.reeltinee.app.ui.LocalReturns
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.LocalDvrEnabled
import io.github.reeltinee.app.ui.LocalSportsAvailable
import io.github.reeltinee.app.ui.Play
import io.github.reeltinee.app.ui.RemoteImage
import io.github.reeltinee.app.ui.Route
import io.github.reeltinee.app.ui.Shelf
import io.github.reeltinee.app.ui.SidePanelInfo
import io.github.reeltinee.app.ui.SlidingFocusOverlay
import io.github.reeltinee.app.ui.TileMotion
import io.github.reeltinee.app.ui.TitleFacts
import io.github.reeltinee.app.ui.TvPlaceWallScaffold
import io.github.reeltinee.app.ui.WallPosterCard
import io.github.reeltinee.app.ui.WallWideCard
import io.github.reeltinee.app.ui.focusFrameTarget
import io.github.reeltinee.app.ui.isReduceMotion
import io.github.reeltinee.app.ui.load
import io.github.reeltinee.app.ui.prefetchArt
import io.github.reeltinee.app.ui.screens.HomeModel.Card
import io.github.reeltinee.app.ui.suggestionsBadge
import io.github.reeltinee.app.ui.tileClickable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.Instant

/**
 * Shared state for Home's seven tiles and the Continue watching / Suggestions places, kept across
 * tile opens so returning to Home never flashes or refetches from scratch.
 */
@Stable
class HomeStore(
    private val client: ReeltineeClient,
    private val scope: CoroutineScope,
    private val onError: (Throwable) -> Unit,
) {
    var home by mutableStateOf<HomeRows?>(null)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var loadedOnce by mutableStateOf(false)
        private set
    var rowPrefs by mutableStateOf<List<HomeRowPref>?>(null)
        private set
    var me by mutableStateOf<Me?>(null)
        private set
    var landingFailed by mutableStateOf(false)
        private set
    private var recordingsPresent by mutableStateOf(false)
    val missingSuggestions: Boolean get() = libraryConnected && landingFailed &&
        shownRows.any { it == HomeRowOrder.FEATURED_LISTS || it == HomeRowOrder.COLLECTIONS }
    var landing by mutableStateOf<LibraryLanding?>(null)
        private set
    var nn by mutableStateOf<Map<String, NowNext>>(emptyMap())
        private set
    var moviesSample by mutableStateOf<List<LibraryItem>>(emptyList())
        private set
    var moviesHasMore by mutableStateOf(false)
        private set
    var showsSample by mutableStateOf<List<LibraryItem>>(emptyList())
        private set
    var showsHasMore by mutableStateOf(false)
        private set
    var moviesProbed by mutableStateOf(false)
        private set
    var showsProbed by mutableStateOf(false)
        private set
    var moviesFailed by mutableStateOf(false)
        private set
    var showsFailed by mutableStateOf(false)
        private set
    val details = mutableStateMapOf<String, Pair<String?, String?>>()
    var firstRun by mutableStateOf<FirstRunState?>(null)
    var firstRunOffered by mutableStateOf(false)
        private set
    var reloads by mutableIntStateOf(0)
        private set

    val dismissals = ReadyDismissals(scope) { id ->
        try {
            client.dismissNotice(id)
        } catch (e: Exception) {
            if (e is io.github.reeltinee.app.api.ClientError.SignedOut) onError(e)
            throw e
        }
    }

    val shownRows: List<String> get() = HomeRowOrder.visible(rowPrefs)

    val libraryConnected: Boolean get() = me?.library != "not_connected"

    val continueCards: List<Card>
        get() = if (HomeRowOrder.CONTINUE_WATCHING !in shownRows) emptyList() else
            HomeModel.continueCards(home).filter { libraryConnected || (it is Card.Resume && it.item.kind == "recording") }

    internal val suggestionEntries: List<SuggestionEntry>
        get() = buildSuggestionEntries(home, landing, shownRows, dismissals.dismissed)
            .filter { libraryConnected || it.item.kind == "recording" }

    val lastChannelRef: String? get() = HomeModel.lastChannelRef(home)

    val lastChannelNow: NowNext? get() = lastChannelRef?.let { nn[it] }

    private var guideFailed by mutableStateOf(false)
    private var guideFirst by mutableStateOf<Channel?>(null)

    /** The channel the Live TV tile shows and plays while program information loads. */
    val featuredChannel: Channel? get() = HomeModel.featuredChannel(home, nn, guideFirst)

    /** Every known channel from Home for Search while the guide loads. */
    fun liveLineup(): List<Channel> {
        val refs = (HomeModel.recentChannelRefs(home) + HomeModel.favoriteChannelRefs(home) + HomeModel.yourChannelRefs(home)).distinct()
        return refs.mapNotNull { r ->
            nn[r]?.let { it.channel.copy(now = it.now) }
                ?: home?.rows.orEmpty().asSequence().flatMap { it.items.asSequence() }
                    .firstOrNull { it.isChannel && it.ref == r }?.asChannel()
        }
    }

    val moviesPosters: List<LibraryItem>
        get() = moviesSample.ifEmpty {
            (HomeModel.newFilms(home) + HomeModel.topRatedUnseen(home).filter { it.kind == "movie" }).distinctBy { it.ref }
        }

    val showsPosters: List<LibraryItem>
        get() = showsSample.ifEmpty {
            (HomeModel.newEpisodes(home) + HomeModel.startSeries(home)).distinctBy { it.ref }
        }

    val savedPosters: List<LibraryItem>
        get() = HomeModel.favoriteTitles(home)

    val suggestionsPosters: List<LibraryItem>
        get() = if (libraryConnected) HomeModel.suggestionsPosters(home, shownRows, dismissals.dismissed, limit = 3, landing = landing)
        else suggestionEntries.take(3).map { it.item }

    fun tileFailed(kind: TileKind): Boolean = when (kind) {
        TileKind.Live -> guideFailed
        TileKind.Suggestions -> missingSuggestions && suggestionEntries.isEmpty()
        TileKind.Movies -> moviesFailed && moviesPosters.isEmpty()
        TileKind.Shows -> showsFailed && showsPosters.isEmpty()
        else -> false
    }

    /** Which tiles exist right now; while loading or failed, all tiles remain visible so none vanish mid-load. */
    fun presence(): TilePresence {
        if (!loadedOnce || home == null) return TilePresence.Loading
        val lib = libraryConnected
        val hasLive = guideFailed || featuredChannel != null
        val hasCont = continueCards.isNotEmpty()
        val hasSugg = missingSuggestions || (HomeModel.hasSuggestionRows(shownRows) && suggestionEntries.isNotEmpty())
        val hasMovies = lib && (!moviesProbed || moviesFailed || moviesPosters.isNotEmpty())
        val hasShows = lib && (!showsProbed || showsFailed || showsPosters.isNotEmpty())
        val hasSaved = hasLive || hasMovies || hasShows || savedPosters.isNotEmpty() || recordingsPresent ||
            home?.rows.orEmpty().any { row -> row.items.any { it.kind == "recording" } }
        return TilePresence(
            live = hasLive,
            cont = hasCont,
            suggestions = hasSugg,
            movies = hasMovies,
            shows = hasShows,
            saved = hasSaved,
        )
    }

    fun retry() {
        reloads++
    }

    suspend fun refresh() {
        coroutineScope {
            val prefsJob = async { try { client.preferences() } catch (e: CancellationException) { throw e } catch (_: Exception) { null } }
            val whoJob = async { try { client.me() } catch (e: CancellationException) { throw e } catch (_: Exception) { null } }
            val moviesJob = async { runCatching { client.titles("movies", "added", limit = 40) }.onFailure { if (it is CancellationException) throw it } }
            val showsJob = async { runCatching { client.titles("series", "added", limit = 40) }.onFailure { if (it is CancellationException) throw it } }
            val landingJob = async { try { client.landing(null) } catch (e: CancellationException) { throw e } catch (_: Exception) { null } }
            val homeResult = runCatching { client.home() }.onFailure {
                if (it is CancellationException) throw it
                onError(it)
            }
            val p = prefsJob.await()
            rowPrefs = p?.homeRows ?: rowPrefs
            me = whoJob.await() ?: me
            moviesJob.await()
                .onSuccess { page ->
                    moviesSample = page.items
                    moviesHasMore = !page.next.isNullOrEmpty()
                    moviesProbed = true
                    moviesFailed = false
                }
                .onFailure {
                    moviesFailed = true
                }
            showsJob.await()
                .onSuccess { page ->
                    showsSample = page.items
                    showsHasMore = !page.next.isNullOrEmpty()
                    showsProbed = true
                    showsFailed = false
                }
                .onFailure {
                    showsFailed = true
                }
            val result = landingJob.await()
            landingFailed = result == null
            if (result != null) landing = result
            homeResult.getOrNull()?.let { rows ->
                val fallback = if (HomeModel.lastChannelRef(rows) == null) {
                    val now = Instant.now()
                    val (from, to) = LiveTv.window(now)
                    firstGuideChannel(from, to, now)
                } else null
                guideFailed = fallback?.isFailure == true
                guideFirst = fallback?.getOrNull()
            }
            homeResult
                .onSuccess { home = it; loadError = null; loadedOnce = true }
                .onFailure { loadError = it.message ?: "Couldn't load"; loadedOnce = true }
            val got = homeResult.getOrNull()
            // A household can keep recordings after losing its last live channel and library.
            if (got != null && !HomeModel.hasChannels(got) &&
                (!libraryConnected || (moviesSample.isEmpty() && showsSample.isEmpty()))) {
                try {
                    recordingsPresent = client.dvrRecordings().isNotEmpty()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Leave a path to the recording list and its retry control.
                    recordingsPresent = true
                }
            }
            if (!firstRunOffered && got != null && p != null && FirstRunModel.wants(p, me, FirstRunModel.favoriteChannels(got))) {
                firstRunOffered = true
                firstRun = FirstRunState(client.firstRunApi(), p)
            }
        }
    }

    private suspend fun firstGuideChannel(from: Instant, to: Instant, now: Instant): Result<Channel?> =
        runCatching {
            client.guide(from, to, null, null, limit = 50).channels.firstOrNull()?.let { it.channel.copy(now = LiveTv.on(it, now)) }
        }.onFailure {
            if (it is CancellationException) throw it
            onError(it)
        }

    suspend fun loadNowNextLoop() {
        val h = home ?: return
        // A retry can change the first visible channel without changing the Home rows.
        snapshotFlow { HomeModel.lastChannelRef(h) ?: guideFirst?.ref }.collectLatest { first ->
            val refs = (listOfNotNull(first) + HomeModel.liveRefs(h) + HomeModel.favoriteChannelRefs(h)).distinct().take(12)
            if (refs.isNotEmpty()) refreshPrograms(refs)
        }
    }

    private suspend fun refreshPrograms(refs: List<String>) {
        val gate = Semaphore(6)
        while (true) {
            val got = coroutineScope {
                refs.map { r ->
                    async {
                        gate.withPermit {
                            try { r to client.nowNext(r) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                        }
                    }
                }.awaitAll()
            }.filterNotNull().toMap()
            nn = HomeModel.mergeNowNext(refs, nn, got)
            delay(HomeModel.refreshInMs(nn.values, Instant.now(), failed = got.size < refs.size))
        }
    }

    suspend fun loadContinueBackdrops() {
        val refs = continueCards.take(8).mapNotNull {
            when (it) {
                is Card.Resume -> it.item.ref
                is Card.Next -> it.item.ref
                is Card.Live -> null
            }
        }.distinct()
        val gate = Semaphore(4)
        coroutineScope {
            for (ref in refs) {
                if (details.containsKey(ref)) continue
                launch {
                    gate.withPermit {
                        runCatching { client.item(ref) }.onSuccess { details[ref] = it.backdrop to it.overview }
                    }
                }
            }
        }
    }
}

val LocalHomeStore = staticCompositionLocalOf<HomeStore> { error("no home store") }

/**
 * Color Tiles Home: seven colored tiles on TV (1920x1080 plan scaled to screen) and phone
 * (single-screen stack on normal phones, scrolling when small or with large text).
 */
@Composable
fun HomeTilesScreen(
    session: Session,
    active: Boolean,
    restoreTarget: Any?,
    onRestored: () -> Unit,
    onTileRect: (TileKind, Rect) -> Unit,
    onOpenTile: (TileKind, Rect?) -> Unit,
    onOpenLiveTab: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val store = LocalHomeStore.current
    val brand = LocalBrand.current
    val phone = LocalPhone.current
    val notices = LocalReadyNotices.current
    val sports = LocalSportsAvailable.current
    val recordings = LocalDvrEnabled.current != false
    val nav = LocalNav.current

    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = Instant.now() } }

    // Live TV long-press menu: Channels, Guide, Sports, Recordings.
    var liveMenuOpen by remember { mutableStateOf(false) }

    val presence = store.presence()
    val tileRects = remember { mutableStateMapOf<TileKind, Rect>() }
    val failed = store.loadError != null && store.home == null
    val noSources = store.loadedOnce && store.home != null && !presence.live && !presence.movies && !presence.shows
    val notice = remember(store.me, noSources) {
        if (noSources) FirstRunModel.noSourcesNotice(store.me) else FirstRunModel.notice(store.me)
    }

    val liveStart = LocalLiveTvPrefs.current?.start
    fun activateTile(kind: TileKind, playKey: Boolean = false) {
        if ((failed || store.tileFailed(kind)) && kind != TileKind.Search) {
            store.retry()
            return
        }
        if (kind == TileKind.Live) {
            val ch = store.featuredChannel
            val page = liveTilePage(phone, liveStart, ch != null, playKey)
            if (page == null && ch != null) {
                nav.open(Route.Player(Play.Live(ch, listOf(ch))))
            } else {
                onOpenLiveTab(page ?: LiveTvPrefs.GUIDE)
            }
            return
        }
        onOpenTile(kind, tileRects[kind])
    }

    store.firstRun?.let { st ->
        FirstRunDialog(st, onClosed = {
            store.firstRun = null
            store.retry()
        })
    }

    if (liveMenuOpen) {
        val featured = store.featuredChannel
        val firstChoice = remember { FocusRequester() }
        ChoiceDialog("Live TV", onDismiss = { liveMenuOpen = false }) {
            if (!phone && featured != null && !failed && !store.tileFailed(TileKind.Live)) {
                ChoiceButton("Play ${featured.title}") {
                    liveMenuOpen = false
                    activateTile(TileKind.Live, playKey = true)
                }
            }
            ChoiceButton("Channels", firstChoice) { liveMenuOpen = false; onOpenLiveTab("Channels") }
            ChoiceButton("Guide") { liveMenuOpen = false; onOpenLiveTab("Guide") }
            if (sports) ChoiceButton("Sports") { liveMenuOpen = false; onOpenLiveTab("Sports") }
            if (recordings) ChoiceButton("Recordings") { liveMenuOpen = false; onOpenLiveTab("Recordings") }
            ChoiceButton("Close") { liveMenuOpen = false }
        }
    }

    val visibleUnseen = notices?.visibleCount(store.suggestionEntries.mapNotNull { it.readyItem?.ready?.id }) ?: 0
    // Wide landscape tablets use the TV 7-tile plan; upright tablets & phones use the phone plan.
    val usePhonePlan = CurrentLayoutPlan != LayoutPlan.Tv
    if (usePhonePlan) {
        PhoneHomeTiles(
            session = session,
            store = store,
            presence = presence,
            now = now,
            readyUnseen = visibleUnseen,
            notice = notice,
            failed = failed,
            onTileRect = { k, r -> tileRects[k] = r; onTileRect(k, r) },
            onActivate = { activateTile(it) },
            onLiveHold = { liveMenuOpen = true },
            onOpenSettings = onOpenSettings,
        )
    } else {
        TvHomeTiles(
            session = session,
            store = store,
            presence = presence,
            now = now,
            readyUnseen = visibleUnseen,
            notice = notice,
            failed = failed,
            active = active && !liveMenuOpen && store.firstRun == null,
            restoreTarget = restoreTarget,
            onRestored = onRestored,
            onPlayLive = { activateTile(TileKind.Live, playKey = true) },
            onTileRect = { k, r -> tileRects[k] = r; onTileRect(k, r) },
            onActivate = { activateTile(it) },
            onLiveHold = { liveMenuOpen = true },
            onOpenSettings = onOpenSettings,
        )
    }
}

@Composable
private fun TvHomeTiles(
    session: Session,
    store: HomeStore,
    presence: TilePresence,
    now: Instant,
    readyUnseen: Int,
    notice: FirstRunModel.Notice?,
    failed: Boolean,
    active: Boolean,
    restoreTarget: Any?,
    onRestored: () -> Unit,
    onPlayLive: () -> Unit,
    onTileRect: (TileKind, Rect) -> Unit,
    onActivate: (TileKind) -> Unit,
    onLiveHold: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val brand = LocalBrand.current
    val focusFrame = remember { FocusFrameState() }
    val tileRequesters = remember { TileKind.entries.associateWith { FocusRequester() } }
    val personFocus = remember { FocusRequester() }
    val settingsFocus = remember { FocusRequester() }
    val tvRects = remember(presence) { HomeTileLayout.tvTiles(presence) }
    val visibleKinds = remember(tvRects) { tvRects.keys }
    val firstTile = remember(tvRects) { tvRects.keys.firstOrNull() ?: TileKind.Search }
    var focusedTile by remember { mutableStateOf<TileKind?>(null) }
    var initialFocused by remember { mutableStateOf(false) }

    // Initial focus lands on the first tile; returning from a closed page restores the tile or button
    // it came from (falling back to firstTile if that tile vanished); if the focused tile disappears
    // after Home refreshes, focus moves cleanly to firstTile instead of getting lost.
    LaunchedEffect(active, restoreTarget, firstTile, visibleKinds) {
        if (!active) return@LaunchedEffect
        val vanished = initialFocused && focusedTile != null && focusedTile !in visibleKinds
        val resolved = when {
            restoreTarget != null -> HomeTileLayout.resolveFocusTarget(restoreTarget, visibleKinds, firstTile)
            !initialFocused || vanished -> firstTile
            else -> null
        }
        val requester = when (resolved) {
            is TileKind -> tileRequesters[resolved]
            "settings" -> settingsFocus
            else -> null
        }
        if (requester != null) {
            repeat(6) {
                withFrameNanos { }
                if (runCatching { requester.requestFocus() }.getOrDefault(false)) {
                    initialFocused = true
                    if (resolved is TileKind) focusedTile = resolved
                    if (restoreTarget != null) onRestored()
                    return@LaunchedEffect
                }
            }
            if (restoreTarget != null) onRestored()
        }
    }

    val touch = LocalPhone.current

    CompositionLocalProvider(LocalFocusFrame provides focusFrame) {
        Box(
            Modifier
                .fillMaxSize()
                .background(brand.background)
                .onGloballyPositioned { focusFrame.setHost(it) },
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val u = minOf(maxWidth.value / HomeTileLayout.PLAN_W, maxHeight.value / HomeTileLayout.PLAN_H)
                val inset = (maxWidth - (HomeTileLayout.PLAN_W * u).dp) / 2
                val marginDp = inset + (HomeTileLayout.MARGIN * u).dp
                val topBarY = (30f * u).dp
                val topBarH = (70f * u).dp.coerceAtLeast(if (touch) 44.dp else 0.dp)
                val gap = (HomeTileLayout.GAP * u).dp
                Column(Modifier.fillMaxWidth().height(((HomeTileLayout.ROW2_Y + HomeTileLayout.ROW2_H) * u).dp)) {
                    // Top bar: wordmark left; person, Settings and clock right.
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = marginDp, end = marginDp, top = topBarY)
                            .height(topBarH)
                            .focusGroup(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(
                            painterResource(brand.wordmark),
                            contentDescription = "Reeltinee",
                            modifier = Modifier.height((64f * u).dp),
                        )
                        Spacer(Modifier.weight(1f))
                        val safeTile = if (focusedTile != null && focusedTile in visibleKinds) focusedTile!! else firstTile
                        val downTarget = tileRequesters.getValue(safeTile)
                        if (session.current != null) {
                            SwitchPersonButton(
                                session = session,
                                modifier = Modifier
                                    .focusRequester(personFocus)
                                    .focusFrameTarget("header.person", 50.dp, focusFrame)
                                    .focusProperties { down = downTarget }
                                    .testTag("topbar.person"),
                            )
                            Spacer(Modifier.width(12.dp))
                        }
                        HeaderSettingsButton(
                            onClick = onOpenSettings,
                            modifier = Modifier
                                .focusRequester(settingsFocus)
                                .focusFrameTarget("header.settings", 50.dp, focusFrame)
                                .focusProperties { down = downTarget },
                        )
                        Spacer(Modifier.width(16.dp))
                        Text(
                            text = Format.time(now),
                            fontFamily = Bricolage,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = (28f * u).sp,
                            color = brand.text,
                            modifier = Modifier.testTag("home.clock"),
                        )
                    }

                    Spacer(Modifier.height((HomeTileLayout.ROW1_Y * u).dp - topBarY - topBarH))
                    if (notice != null) {
                        LibraryNotice(notice, Modifier.padding(horizontal = marginDp))
                        Spacer(Modifier.height(gap))
                    }

                    // The notice uses vertical space only. Keep both edges and the gap on the TV plan.
                    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                        val firstHeight = (maxHeight - gap) * (HomeTileLayout.ROW1_H / (HomeTileLayout.ROW1_H + HomeTileLayout.ROW2_H))
                        val tileRadius = (24f * u).dp
                        tvRects.forEach { (kind, rect) ->
                            androidx.compose.runtime.key(kind) {
                                val xDp = inset + (rect.x * u).dp
                                val yDp = if (rect.y == HomeTileLayout.ROW1_Y) 0.dp else firstHeight + gap
                                val wDp = (rect.w * u).dp
                                val hDp = when (rect.h) {
                                    HomeTileLayout.ROW1_H -> firstHeight
                                    HomeTileLayout.ROW2_H -> maxHeight - firstHeight - gap
                                    else -> maxHeight
                                }
                                val upTile = HomeTileLayout.nearestTile(tvRects, kind, MoveDirection.Up)
                                val downTile = HomeTileLayout.nearestTile(tvRects, kind, MoveDirection.Down)
                                val leftTile = HomeTileLayout.nearestTile(tvRects, kind, MoveDirection.Left)
                                val rightTile = HomeTileLayout.nearestTile(tvRects, kind, MoveDirection.Right)

                                TileCard(
                                    kind = kind,
                                    store = store,
                                    presence = presence,
                                    now = now,
                                    readyUnseen = readyUnseen,
                                    failed = failed || store.tileFailed(kind),
                                    phone = false,
                                    tileWidth = wDp,
                                    tileHeight = hDp,
                                    cornerRadius = tileRadius,
                                    scale = u,
                                    onClick = { onActivate(kind) },
                                    onLongClick = if (kind == TileKind.Live) onLiveHold else null,
                                    modifier = Modifier
                                        .offset(x = xDp, y = yDp)
                                        .size(wDp, hDp)
                                        .onGloballyPositioned { c -> if (c.isAttached) onTileRect(kind, c.boundsInRoot()) }
                                        .onPreviewKeyEvent { event ->
                                            if (kind != TileKind.Live || !active ||
                                                (event.key != Key.MediaPlayPause && event.key != Key.MediaPlay)
                                            ) return@onPreviewKeyEvent false
                                            if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) onPlayLive()
                                            true
                                        }
                                        .focusRequester(tileRequesters.getValue(kind))
                                        .focusFrameTarget(kind, tileRadius, focusFrame)
                                        .onFocusChanged { if (it.isFocused) focusedTile = kind }
                                        .focusProperties {
                                            up = upTile?.let { tileRequesters[it] } ?: settingsFocus
                                            down = downTile?.let { tileRequesters[it] } ?: FocusRequester.Cancel
                                            left = leftTile?.let { tileRequesters[it] } ?: FocusRequester.Cancel
                                            right = rightTile?.let { tileRequesters[it] } ?: FocusRequester.Cancel
                                        },
                                )
                            }
                        }
                    }
                }
            }

            // Single sliding focus line over the entire Home screen.
            SlidingFocusOverlay(
                state = focusFrame,
                defaultColor = brand.focus,
                active = active && !touch,
            )
        }
    }
}

@Composable
private fun PhoneHomeTiles(
    session: Session,
    store: HomeStore,
    presence: TilePresence,
    now: Instant,
    readyUnseen: Int,
    notice: FirstRunModel.Notice?,
    failed: Boolean,
    onTileRect: (TileKind, Rect) -> Unit,
    onActivate: (TileKind) -> Unit,
    onLiveHold: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val brand = LocalBrand.current
    val paired = remember(presence) { HomeTileLayout.phoneRows(presence) }
    val fontScale = LocalDensity.current.fontScale
    val tallTablet = IsTallTablet

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(brand.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        val gap = if (tallTablet) 16.dp else 10.dp
        val sidePad = if (tallTablet) 28.dp else 10.dp
        val tileScale = if (tallTablet) 1.24f else 1f
        // Measure the longest single-line heading at the actual display cut and font scale.
        // A tall tablet can often still fit two at a size that needs a full row on a phone.
        val measure = rememberTextMeasurer()
        val title = (25f * tileScale).sp
        val heading = measure.measure(
            "Suggestions", style = TextStyle(fontFamily = BricolageDisplay, fontSize = title, letterSpacing = (-0.015).em),
            softWrap = false,
        ).size
        val density = LocalDensity.current
        val half = (maxWidth - sidePad * 2 - gap) / 2
        val stack = half < with(density) { heading.width.toDp() } + 28.dp * tileScale
        val rows = if (stack) paired.flatMap { row ->
            row.tiles.map { row.copy(tiles = listOf(it)) }
        } else paired
        val compactOrLargeFont = stack || maxHeight < 650.dp || fontScale > 1.15f
        val rowHeight = if (stack || fontScale > 1.15f) {
            138.dp + with(density) { heading.height.toDp() } * 2
        } else 156.dp

        Column(Modifier.fillMaxSize()) {
            // Top bar: wordmark left, person + Settings + clock right.
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = if (tallTablet) 28.dp else 14.dp, end = if (tallTablet) 28.dp else 14.dp, top = if (tallTablet) 14.dp else 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painterResource(brand.wordmark),
                    contentDescription = "Reeltinee",
                    modifier = Modifier.height(if (tallTablet) 36.dp else 30.dp),
                )
                Spacer(Modifier.weight(1f))
                if (session.current != null) {
                    PhonePersonButton(session)
                    Spacer(Modifier.width(8.dp))
                }
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onOpenSettings)
                        .semantics {
                            contentDescription = "Settings"
                            role = Role.Button
                        }
                        .testTag("topbar.Settings"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Settings, contentDescription = null, tint = brand.text, modifier = Modifier.size(if (tallTablet) 24.dp else 22.dp))
                }
                if (tallTablet || !stack) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = Format.time(now),
                        fontFamily = Bricolage,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = if (tallTablet) 18.sp else 15.sp,
                        color = brand.text,
                        modifier = Modifier.testTag("home.clock"),
                    )
                }
            }

            if (notice != null) {
                LibraryNotice(notice, Modifier.padding(horizontal = sidePad))
                Spacer(Modifier.height(gap))
            }

            // Share the space left by the measured header and notice, above the dock and system bars.
            Column(
                Modifier.fillMaxWidth().weight(1f)
                    .then(if (compactOrLargeFont) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(horizontal = sidePad),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                rows.forEach { row ->
                    val size = if (compactOrLargeFont) {
                        Modifier.height(if (row.tiles.singleOrNull()?.first == TileKind.Live) maxOf(190.dp, rowHeight) else rowHeight)
                    } else {
                        Modifier.weight(row.heightWeight)
                    }
                    PhoneTileRow(row, size, gap, tileScale, store, presence, now, readyUnseen, failed, onTileRect, onActivate, onLiveHold)
                }
            }
        }
    }
}

@Composable
private fun PhoneTileRow(
    row: HomeTileLayout.PhoneRow,
    modifier: Modifier,
    gap: Dp,
    tileScale: Float,
    store: HomeStore,
    presence: TilePresence,
    now: Instant,
    readyUnseen: Int,
    failed: Boolean,
    onTileRect: (TileKind, Rect) -> Unit,
    onActivate: (TileKind) -> Unit,
    onLiveHold: () -> Unit,
) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        row.tiles.forEach { (kind, weight) ->
            BoxWithConstraints(Modifier.weight(weight).fillMaxHeight()) {
                TileCard(
                    kind = kind,
                    store = store,
                    presence = presence,
                    now = now,
                    readyUnseen = readyUnseen,
                    failed = failed || store.tileFailed(kind),
                    phone = true,
                    tileWidth = maxWidth,
                    tileHeight = maxHeight,
                    cornerRadius = if (tileScale > 1.1f) 22.dp else DesignTokens.tileRadiusPhone,
                    scale = tileScale,
                    onClick = { onActivate(kind) },
                    onLongClick = if (kind == TileKind.Live) onLiveHold else null,
                    modifier = Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { c -> if (c.isAttached) onTileRect(kind, c.boundsInRoot()) },
                )
            }
        }
    }
}

@Composable
private fun HeaderSettingsButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val brand = LocalBrand.current
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .size(if (LocalPhone.current) 44.dp else 36.dp)
            .clip(CircleShape)
            .background(if (focused) brand.focus else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .tileClickable(phone = LocalPhone.current, onClick = onClick)
            .semantics { contentDescription = "Settings" }
            .testTag("topbar.Settings"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Outlined.Settings,
            contentDescription = null,
            tint = if (focused) brand.background else brand.text,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** One Color Tiles card on Home (TV or Phone), with subtle focus fan motion purely in graphicsLayer. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TileCard(
    kind: TileKind,
    store: HomeStore,
    presence: TilePresence,
    now: Instant,
    readyUnseen: Int,
    failed: Boolean,
    phone: Boolean,
    tileWidth: Dp,
    tileHeight: Dp,
    cornerRadius: Dp,
    scale: Float,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val brand = LocalBrand.current
    val context = LocalContext.current
    val reduceMotion = remember(context) { isReduceMotion(context) }
    var focused by remember { mutableStateOf(false) }

    // Art lift/fan progress (0 = resting, 1 = focused), read only in graphicsLayer.
    val artFocus = remember { Animatable(0f) }
    LaunchedEffect(focused, reduceMotion) {
        if (phone || reduceMotion) artFocus.snapTo(0f)
        else artFocus.animateTo(if (focused) 1f else 0f, TileMotion.springSpec(0.34f))
    }

    val bg = when (kind) {
        TileKind.Live -> brand.surface
        TileKind.Continue -> brand.tileContinue
        TileKind.Suggestions -> brand.tileSuggestions
        TileKind.Movies -> brand.tileMovies
        TileKind.Shows -> brand.tileShows
        TileKind.Saved -> brand.tileSaved
        TileKind.Search -> brand.tileSearch
    }
    val fg = if (kind == TileKind.Search) brand.tileSearchText else brand.text

    val liveHighlight = if (kind == TileKind.Live) rememberCardHighlight() else null
    val liveChannel = if (kind == TileKind.Live) store.featuredChannel else null
    val liveProgram = liveChannel?.now
    val moviesCount = HomeTileLayout.countLine(store.moviesSample.size.takeUnless { store.moviesFailed }, "movie", "movies", store.moviesHasMore)
    val showsCount = HomeTileLayout.countLine(store.showsSample.size.takeUnless { store.showsFailed }, "show", "shows", store.showsHasMore)
    val searchLine = when {
        !presence.live && !presence.movies && !presence.shows -> if (presence.saved) "Recordings" else ""
        else -> HomeTileLayout.searchSubtitle(presence.live, presence.movies || presence.shows)
    }
    val firstContinue = store.continueCards.firstOrNull()?.let { c ->
        when (c) {
            is Card.Resume -> c.item.seriesTitle ?: c.item.title
            is Card.Next -> c.item.seriesTitle ?: c.item.title
            is Card.Live -> c.now.title
        }
    }
    val description = HomeTileLayout.tileDescription(
        kind = kind,
        channelName = liveChannel?.title,
        programTitle = liveProgram?.title,
        continueTitle = firstContinue,
        readyUnseen = if (kind == TileKind.Suggestions) readyUnseen else 0,
        countLabel = when (kind) {
            TileKind.Movies -> moviesCount
            TileKind.Shows -> showsCount
            else -> null
        },
        searchLine = if (kind == TileKind.Search) searchLine else null,
        failed = failed,
    )

    val titleSp = if (phone) (25f * scale).sp else (54f * scale).sp
    val titleLineHeight = if (phone) (26f * scale).sp else (57f * scale).sp
    val titlePadX = if (phone) (14f * scale).dp else (28f * scale).dp
    val titlePadY = if (phone) (10f * scale).dp else (22f * scale).dp

    Box(
        modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(bg)
            .onFocusChanged { focused = it.isFocused }
            .then(if (liveHighlight != null) Modifier.trackCard(liveHighlight) else Modifier)
            .tileClickable(phone = LocalPhone.current, onClick = onClick, onLongClick = onLongClick)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                role = Role.Button
            }
            .testTag("tile.${kind.name.lowercase()}"),
    ) {
        when (kind) {
            TileKind.Live -> LiveTileContent(
                channel = liveChannel,
                highlighted = liveHighlight?.active == true,
                program = liveProgram,
                now = now,
                failed = failed,
                phone = phone,
                scale = scale,
                titleSp = titleSp,
                cornerRadius = cornerRadius,
            )
            TileKind.Continue -> ContinueTileContent(
                cards = store.continueCards,
                details = store.details,
                failed = failed,
                phone = phone,
                scale = scale,
                titleSp = titleSp,
                titleLineHeight = titleLineHeight,
                titlePadX = titlePadX,
                titlePadY = titlePadY,
                artFocus = { artFocus.value },
            )
            TileKind.Suggestions -> SuggestionsTileContent(
                posters = store.suggestionsPosters,
                readyUnseen = readyUnseen,
                failed = failed,
                phone = phone,
                scale = scale,
                tileWidth = tileWidth,
                tileHeight = tileHeight,
                titleSp = titleSp,
                titlePadX = titlePadX,
                titlePadY = titlePadY,
                artFocus = { artFocus.value },
            )
            TileKind.Movies -> PosterFanTileContent(
                title = "Movies",
                count = moviesCount,
                posters = store.moviesPosters.take(if (phone) 3 else 4),
                angles = if (phone) listOf(5f, -3f, -6f) else listOf(4f, -3f, 3f, -5f),
                failed = failed,
                phone = phone,
                scale = scale,
                tileWidth = tileWidth,
                tileHeight = tileHeight,
                titleSp = titleSp,
                titlePadX = titlePadX,
                titlePadY = titlePadY,
                artFocus = { artFocus.value },
            )
            TileKind.Shows -> PosterFanTileContent(
                title = "Shows",
                count = showsCount,
                posters = store.showsPosters.take(if (phone) 2 else 3),
                angles = if (phone) listOf(5f, -4f) else listOf(5f, -3f, -7f),
                failed = failed,
                phone = phone,
                scale = scale,
                tileWidth = tileWidth,
                tileHeight = tileHeight,
                titleSp = titleSp,
                titlePadX = titlePadX,
                titlePadY = titlePadY,
                artFocus = { artFocus.value },
            )
            TileKind.Saved -> PosterFanTileContent(
                title = "Saved",
                count = null,
                posters = store.savedPosters.take(if (phone) 2 else 3),
                angles = if (phone) listOf(5f, -5f) else listOf(6f, 1f, -6f),
                failed = failed,
                phone = phone,
                scale = scale,
                tileWidth = tileWidth,
                tileHeight = tileHeight,
                titleSp = titleSp,
                titlePadX = titlePadX,
                titlePadY = titlePadY,
                artFocus = { artFocus.value },
            )
            TileKind.Search -> SearchTileContent(
                subtitle = searchLine,
                fg = fg,
                phone = phone,
                scale = scale,
                titleSp = titleSp,
                titlePadX = titlePadX,
                titlePadY = titlePadY,
            )
        }
    }
}

@Composable
private fun LiveTileContent(
    channel: Channel?,
    highlighted: Boolean,
    program: io.github.reeltinee.app.api.Programme?,
    now: Instant,
    failed: Boolean,
    phone: Boolean,
    scale: Float,
    titleSp: androidx.compose.ui.unit.TextUnit,
    cornerRadius: Dp,
) {
    val brand = LocalBrand.current
    Box(Modifier.fillMaxSize()) {
        // Featured channel's picture fills the tile.
        val art = program?.let { HomeModel.liveArt(it) }
        if (art?.path != null) {
            RemoteImage(art.path, Modifier.fillMaxSize(), landscapeOnly = art.landscapeOnly, size = ArtSize.Backdrop)
        } else {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.linearGradient(listOf(brand.surfaceRaised, brand.surface)),
                ),
            )
        }
        // Top-left "Live TV" corner badge on tileLive.
        Box(
            Modifier
                .align(Alignment.TopStart)
                .clip(RoundedCornerShape(bottomEnd = cornerRadius))
                .background(brand.tileLive)
                .padding(
                    start = if (phone) 14.dp else (32f * scale).dp,
                    end = if (phone) 16.dp else (34f * scale).dp,
                    top = if (phone) 9.dp else (20f * scale).dp,
                    bottom = if (phone) 10.dp else (22f * scale).dp,
                ),
        ) {
            Text(
                "Live TV",
                fontFamily = BricolageDisplay,
                fontSize = titleSp,
                letterSpacing = (-0.015f * titleSp.value).sp,
                color = brand.text,
                maxLines = 1,
            )
        }
        // Bottom-left ink label: channel mark, number and name, program, progress.
        val channelLine = channel?.let { c ->
            listOfNotNull(c.numberText, c.title).joinToString(" ")
        }
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .clip(RoundedCornerShape(topEnd = if (phone) 18.dp else cornerRadius))
                .background(brand.background)
                .padding(
                    start = if (phone) 12.dp else (26f * scale).dp,
                    end = if (phone) 18.dp else (40f * scale).dp,
                    top = if (phone) 10.dp else (22f * scale).dp,
                    bottom = if (phone) 10.dp else (22f * scale).dp,
                ),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (phone) 10.dp else (20f * scale).dp)) {
                channel?.image?.takeIf { it.isNotBlank() }?.let { logo ->
                    RemoteImage(
                        logo,
                        modifier = Modifier.size(if (phone) 32.dp else (72f * scale).dp, if (phone) 24.dp else (48f * scale).dp),
                        contentScale = ContentScale.Fit,
                        size = ArtSize.Logo,
                    )
                }
                Column {
                    HighlightedTitle(
                        if (failed) "Couldn't load" else channelLine ?: "Watch live",
                        brand.textMuted, false, if (phone) 14.sp else (26f * scale).sp,
                        weight = FontWeight.Medium, spokenByParent = true, fill = false,
                    )
                    HighlightedTitle(
                        if (failed) "Try again" else program?.title ?: channel?.title ?: "Open guide",
                        brand.text, highlighted, if (phone) 19.sp else (46f * scale).sp,
                        family = BricolageDisplay, spokenByParent = true, fill = false,
                    )
                    if (!failed && program != null) {
                        val frac = HomeModel.fraction(program, now)
                        Spacer(Modifier.height(if (phone) 4.dp else (10f * scale).dp))
                        TileProgressBar(frac, if (phone) Modifier.width(124.dp).height(4.dp)
                            else Modifier.width((380f * scale).dp).height((8f * scale).dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinueTileContent(
    cards: List<Card>,
    details: Map<String, Pair<String?, String?>>,
    failed: Boolean,
    phone: Boolean,
    scale: Float,
    titleSp: androidx.compose.ui.unit.TextUnit,
    titleLineHeight: androidx.compose.ui.unit.TextUnit,
    titlePadX: Dp,
    titlePadY: Dp,
    artFocus: () -> Float,
) {
    val brand = LocalBrand.current
    val liftPx = with(LocalDensity.current) { (10f * scale).dp.toPx() }
    Column(Modifier.fillMaxSize().padding(horizontal = titlePadX, vertical = titlePadY)) {
        Text(
            "Continue\nwatching",
            fontFamily = BricolageDisplay,
            fontSize = titleSp,
            lineHeight = titleLineHeight,
            letterSpacing = (-0.015f * titleSp.value).sp,
            color = brand.text,
            maxLines = 2,
        )
        if (failed) {
            Spacer(Modifier.height(6.dp))
            Text("Couldn't load", fontFamily = Bricolage, fontWeight = FontWeight.SemiBold, fontSize = if (phone) 14.sp else (24f * scale).sp, color = brand.textMuted)
            return@Column
        }
        Spacer(Modifier.height(if (phone) 8.dp else (18f * scale).dp))
        val shown = cards.take(if (phone) 1 else 2)
        val stack = Modifier.weight(1f).graphicsLayer { translationY = -liftPx * artFocus() }
        Column(stack, verticalArrangement = Arrangement.spacedBy(if (phone) 8.dp else (16f * scale).dp)) {
            shown.forEach { card ->
                val img = continueArt(card, details)
                val watched = (card as? Card.Resume)?.item?.watched
                val radius = if (phone) DesignTokens.pictureRadiusPhone else DesignTokens.pictureRadiusTv
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(radius))
                        .background(Color.Black.copy(alpha = 0.28f)),
                ) {
                    RemoteImage(img, Modifier.fillMaxSize(), size = ArtSize.Wide)
                    if (watched != null) {
                        TileProgressBar(
                            watched,
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = if (phone) 8.dp else (12f * scale).dp, vertical = if (phone) 7.dp else (10f * scale).dp)
                                .height(if (phone) 5.dp else (8f * scale).dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SuggestionsTileContent(
    posters: List<LibraryItem>,
    readyUnseen: Int,
    failed: Boolean,
    phone: Boolean,
    scale: Float,
    tileWidth: Dp,
    tileHeight: Dp,
    titleSp: androidx.compose.ui.unit.TextUnit,
    titlePadX: Dp,
    titlePadY: Dp,
    artFocus: () -> Float,
) {
    val brand = LocalBrand.current
    val badge = suggestionsBadge(readyUnseen, suggestionsOpen = false)
    val liftPx = with(LocalDensity.current) { (18f * scale).dp.toPx() }
    val spreadPx = with(LocalDensity.current) { (14f * scale).dp.toPx() }
    Box(Modifier.fillMaxSize()) {
        // Three posters fanned: left (-8 deg), right (+8 deg), center upright on top.
        if (!failed && posters.isNotEmpty()) {
            val baseW = if (phone) minOf(tileWidth * 0.44f, tileHeight * 0.48f) else minOf(tileWidth * 0.56f, (216f * scale).dp)
            val sideW = baseW * 0.88f
            val centerX = (tileWidth - baseW) / 2f
            val baseTop = if (phone) tileHeight * 0.34f else tileHeight * 0.28f
            val sideTop = baseTop + if (phone) 12.dp else (30f * scale).dp
            val specs = listOf(
                // Back-to-front draw order: right, left, center.
                Triple(2, Triple(centerX + baseW * 0.34f, sideTop, sideW), 8f),
                Triple(1, Triple(centerX - sideW * 0.42f, sideTop, sideW), -8f),
                Triple(0, Triple(centerX, baseTop, baseW), 0f),
            )
            specs.forEach { (idx, geom, angle) ->
                val item = posters.getOrNull(idx) ?: return@forEach
                val (px, py, pw) = geom
                val ph = pw * 1.5f
                val spreadSign = when (idx) { 1 -> -1f; 2 -> 1f; else -> 0f }
                FannedPoster(
                    item = item,
                    phone = phone,
                    modifier = Modifier
                        .offset(x = px, y = py)
                        .size(pw, ph)
                        .graphicsLayer {
                            val f = artFocus()
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            rotationZ = angle + spreadSign * 2f * f
                            translationX = spreadSign * spreadPx * f
                            translationY = -liftPx * f
                        },
                )
            }
        }
        @Composable
        fun Badge(number: String, modifier: Modifier = Modifier) {
            Box(
                modifier.clip(RoundedCornerShape(999.dp))
                    .background(brand.action)
                    .padding(horizontal = if (phone) 8.dp else 10.dp, vertical = if (phone) 2.dp else 3.dp)
                    .testTag("tile.suggestions.badge"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    number, fontFamily = Bricolage, fontWeight = FontWeight.Bold,
                    fontSize = if (phone) 13.sp else 14.sp, color = brand.actionText, maxLines = 1,
                )
            }
        }
        Column(Modifier.padding(start = titlePadX, end = titlePadX, top = titlePadY)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Suggestions",
                    fontFamily = BricolageDisplay,
                    fontSize = titleSp,
                    letterSpacing = (-0.015f * titleSp.value).sp,
                    color = brand.text,
                    maxLines = 1,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (!phone && badge != null) Badge(badge, Modifier.padding(start = 8.dp))
            }
            if (failed) {
                Text(
                    "Couldn't load",
                    fontFamily = Bricolage,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = if (phone) 14.sp else (24f * scale).sp,
                    color = brand.textMuted,
                    modifier = Modifier.padding(top = if (phone) 2.dp else (4f * scale).dp),
                )
            }
        }
        // On a narrow tile, the count must not take space from the heading.
        if (phone && badge != null) Badge(badge, Modifier.align(Alignment.BottomEnd).padding(10.dp))
    }
}

@Composable
private fun PosterFanTileContent(
    title: String,
    count: String?,
    posters: List<LibraryItem>,
    angles: List<Float>,
    failed: Boolean,
    phone: Boolean,
    scale: Float,
    tileWidth: Dp,
    tileHeight: Dp,
    titleSp: androidx.compose.ui.unit.TextUnit,
    titlePadX: Dp,
    titlePadY: Dp,
    artFocus: () -> Float,
) {
    val brand = LocalBrand.current
    val liftPx = with(LocalDensity.current) { (10f * scale).dp.toPx() }
    val shiftPx = with(LocalDensity.current) { (6f * scale).dp.toPx() }
    @Composable
    fun Heading() {
        Column(Modifier.padding(start = titlePadX, top = titlePadY)) {
            Text(
                title,
                fontFamily = BricolageDisplay,
                fontSize = titleSp,
                letterSpacing = (-0.015f * titleSp.value).sp,
                color = brand.text,
                maxLines = 1,
            )
            val sub = if (failed) "Couldn't load" else count
            if (sub != null && (!phone || failed)) {
                Spacer(Modifier.height(if (phone) 2.dp else (4f * scale).dp))
                Text(
                    sub,
                    fontFamily = Bricolage,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = if (phone) 14.sp else (25f * scale).sp,
                    color = brand.text.copy(alpha = 0.9f),
                    maxLines = 1,
                )
            }
        }
    }

    // Reserve the measured title and count before laying out the fan, including its focus lift.
    val stackCount = !phone && count != null
    Column(Modifier.fillMaxSize()) {
        if (stackCount) Heading()
        Box(Modifier.fillMaxSize()) {
            // Fanned posters along the bottom-right, clipped cleanly by the tile's lower edge.
            if (!failed && posters.isNotEmpty()) {
                val n = posters.size
                val posterW = if (phone) minOf(tileWidth * 0.46f, tileHeight * 0.50f) else (134f * scale).dp
                val posterH = posterW * 1.5f
                val step = if (phone) minOf(posterW * 0.75f, (tileWidth - posterW - 22.dp) / (n - 1).coerceAtLeast(1)) else when (n) {
                    4 -> (112f * scale).dp
                    3 -> (82f * scale).dp
                    else -> (78f * scale).dp
                }
                val rightInset = if (phone) 12.dp else (24f * scale).dp
                val yOffsets = if (phone) listOf(0.dp, 10.dp, 4.dp) else listOf(0.dp, (16f * scale).dp, (6f * scale).dp, (24f * scale).dp)
                val baseY = when {
                    phone -> tileHeight * 0.36f
                    stackCount -> (24f * scale).dp
                    else -> tileHeight * 0.31f
                }

                // Draw back-to-front so index 0 sits cleanest on top at the right.
                for (i in (n - 1) downTo 0) {
                    val item = posters[i]
                    val x = (tileWidth - posterW - rightInset - step * i).coerceAtLeast(8.dp)
                    val y = baseY + yOffsets[i % yOffsets.size]
                    val angle = angles[i % angles.size]
                    FannedPoster(
                        item = item,
                        phone = phone,
                        modifier = Modifier
                            .offset(x = x, y = y)
                            .size(posterW, posterH)
                            .graphicsLayer {
                                val f = artFocus()
                                transformOrigin = TransformOrigin(0.5f, 1f)
                                rotationZ = angle * (1f - 0.55f * f)
                                translationX = -shiftPx * i * f
                                translationY = -liftPx * f
                            },
                    )
                }
            }
            if (!stackCount) Heading()
        }
    }
}

@Composable
private fun FannedPoster(item: LibraryItem, phone: Boolean, modifier: Modifier = Modifier) {
    val radius = if (phone) DesignTokens.pictureRadiusPhone else DesignTokens.pictureRadiusTv
    Box(
        modifier
            .clip(RoundedCornerShape(radius))
            .background(Color.Black.copy(alpha = 0.32f)),
    ) {
        RemoteImage(item.image, Modifier.fillMaxSize(), size = ArtSize.Poster)
    }
}

@Composable
private fun SearchTileContent(
    subtitle: String,
    fg: Color,
    phone: Boolean,
    scale: Float,
    titleSp: androidx.compose.ui.unit.TextUnit,
    titlePadX: Dp,
    titlePadY: Dp,
) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = titlePadX, end = titlePadX, top = titlePadY)) {
            Text(
                "Search",
                fontFamily = BricolageDisplay,
                fontSize = titleSp,
                letterSpacing = (-0.015f * titleSp.value).sp,
                color = fg,
                maxLines = 1,
            )
            if (phone) {
                Text(subtitle, fontFamily = Bricolage, fontSize = 14.sp, lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold, color = fg)
            } else {
                Spacer(Modifier.height((6f * scale).dp))
                Text(
                    subtitle,
                    fontFamily = Bricolage,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (25f * scale).sp,
                    lineHeight = (31f * scale).sp,
                    color = fg,
                    maxLines = 2,
                )
            }
        }
        Icon(
            Icons.Outlined.Search,
            contentDescription = null,
            tint = fg,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = if (phone) 14.dp else (24f * scale).dp, bottom = if (phone) 12.dp else (18f * scale).dp)
                .size(if (phone) 32.dp else (106f * scale).dp),
        )
    }
}

@Composable
private fun TileProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    val brand = LocalBrand.current
    Box(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(brand.text.copy(alpha = 0.33f)),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(brand.progress),
        )
    }
}

// ---------- Continue watching and Suggestions places (Color Tiles walls + TV side panel)

/**
 * Continue watching place: resumed titles and next episodes (no live channel cards) on flat
 * [Brand.tileContinue]. TV shows a 3-across wide-card wall with the right side panel; phone shows
 * full-width 16:9 cards with progress bars. Long-press offers Play/Resume, Details, Save, Watched.
 */
@Composable
fun ContinueWatchingScreen() {
    val store = LocalHomeStore.current
    val brand = LocalBrand.current
    val nav = LocalNav.current
    val services = LocalServices.current
    val client = services.client
    val phone = LocalPhone.current
    val scope = rememberCoroutineScope()
    val cards = store.continueCards

    var menuCard by remember { mutableStateOf<Card?>(null) }
    val detailMap = remember(LocalReturns.current) { mutableStateMapOf<String, io.github.reeltinee.app.api.ItemDetail>() }

    fun cardItem(c: Card): LibraryItem? = when (c) {
        is Card.Resume -> c.item
        is Card.Next -> c.item
        is Card.Live -> null
    }

    fun detailRef(c: Card): String? = when (c) {
        is Card.Resume -> if (c.item.kind == "episode") c.item.series ?: c.item.ref else c.item.ref
        is Card.Next -> c.item.series ?: c.item.ref
        is Card.Live -> null
    }

    menuCard?.let { c ->
        val item = cardItem(c)
        val openRef = detailRef(c)
        LaunchedEffect(openRef) {
            if (openRef != null && !detailMap.containsKey(openRef)) {
                nav.load { client.item(openRef) }.onSuccess { detailMap[openRef] = it }
            }
        }
        val d = openRef?.let { detailMap[it] }
        val first = remember { FocusRequester() }
        ChoiceDialog(item?.seriesTitle?.takeIf { it.isNotBlank() } ?: item?.title ?: "Options", onDismiss = { menuCard = null }) {
            ChoiceButton(if (c is Card.Resume) "Resume from ${Format.clock(c.item.positionMs ?: 0)}" else "Play", first) {
                menuCard = null
                openContinue(nav, c)
            }
            if (openRef != null) {
                ChoiceButton("Details") {
                    menuCard = null
                    nav.open(Route.Detail(openRef))
                }
            }
            if (item != null && item.kind == "movie") {
                val alreadySaved = store.savedPosters.any { it.ref == item.ref }
                val favOn = d?.favorite ?: alreadySaved
                if (d != null || alreadySaved) ChoiceButton(if (favOn) "Remove from Saved" else "Save") {
                    menuCard = null
                    scope.launch {
                        nav.load { client.setFavorite(item.ref, !favOn) }.onSuccess { detailMap.remove(item.ref) }
                        store.retry()
                    }
                }
                ChoiceButton("Mark watched") {
                    menuCard = null
                    scope.launch {
                        runCatching { client.setPlayed(item.ref, true) }
                        store.retry()
                    }
                }
            }
            ChoiceButton("Close") { menuCard = null }
        }
    }

    if (phone) {
        if (cards.isEmpty()) {
            Centered("Nothing in progress right now.")
            return
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().background(brand.tileContinue).testTag("continue.grid"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            itemsIndexed(cards, key = { _, c -> c.key }) { idx, card ->
                val warm = HomeModel.warmTarget(card)
                io.github.reeltinee.app.ui.WarmingCard(warm?.first, warm?.second ?: 0, idx) {
                    val item = cardItem(card) ?: return@WarmingCard
                    val title = item.seriesTitle?.takeIf { it.isNotBlank() } ?: item.title
                    val subtitle = when (card) {
                        is Card.Resume -> resumeLine(item)
                        is Card.Next -> nextEpisodeLine(item)
                        is Card.Live -> null
                    }
                    WallWideCard(
                        title = title,
                        subtitle = subtitle,
                        image = continueArt(card, store.details),
                        phone = true,
                        focusKey = card.key,
                        progress = (card as? Card.Resume)?.item?.watched,
                        onClick = { openContinue(nav, card) },
                        onLongClick = { menuCard = card },
                    )
                }
            }
        }
        return
    }

    // TV layout: 3-across wide cards + fixed 305 dp right side panel.
    val focus = remember { FocusedCard() }
    LaunchedEffect(focus) { focus.settle() }
    val lead = cards.firstOrNull()
    LaunchedEffect(focus, cards, detailMap) {
        snapshotFlow { cards.firstOrNull { it.key == (focus.rested as? Card)?.key } ?: lead }.collectLatest { card ->
            val ref = card?.let(::detailRef) ?: return@collectLatest
            if (detailMap.containsKey(ref)) return@collectLatest
            nav.load { client.item(ref) }.onSuccess { detailMap[ref] = it }
        }
    }

    val panelCard = cards.firstOrNull { it.key == (focus.rested as? Card)?.key } ?: lead
    val panelInfo = panelCard?.let { c ->
        val item = cardItem(c) ?: return@let null
        val ref = detailRef(c)
        val d = ref?.let { detailMap[it] }
        val why = when (c) {
            is Card.Resume -> if (item.kind == "episode") episodeLine(item) else resumeLine(item)
            is Card.Next -> nextEpisodeLine(item)
            is Card.Live -> null
        }
        SidePanelInfo(
            key = c.key,
            title = d?.title?.takeIf { it.isNotBlank() } ?: HomeModel.readyName(item),
            wideImage = d?.backdrop ?: continueArt(c, store.details),
            logo = d?.logo,
            why = why,
            facts = TitleFacts.of(
                year = d?.year ?: item.year,
                runtimeSeconds = d?.runtimeSeconds,
                genres = d?.genres ?: item.genres,
                imdb = d?.ratings?.imdb ?: item.ratings?.imdb,
            ),
            overview = d?.overview ?: store.details[item.ref]?.second,
        )
    }

    val first = remember { FocusRequester() }
    val grid = rememberLazyGridState()
    val lostCard = (focus.value as? Card)?.let { old -> cards.none { it.key == old.key } } == true
    LaunchedEffect(cards.isNotEmpty(), lostCard) {
        if (cards.isEmpty()) return@LaunchedEffect
        if (lostCard) grid.requestScrollToItem(0)
        repeat(6) {
            withFrameNanos { }
            if (runCatching { first.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
    }

    TvPlaceWallScaffold(
        title = "Continue watching",
        background = brand.tileContinue,
        panel = panelInfo,
        emptyPanelText = "Nothing in progress right now. Start a movie or show and it appears here.",
    ) { frame ->
        if (cards.isEmpty()) {
            Centered("Nothing in progress right now.")
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                state = grid,
                modifier = Modifier.fillMaxSize().focusRestorer(first).testTag("continue.grid"),
                contentPadding = PaddingValues(start = 36.dp, end = 18.dp, top = 12.dp, bottom = 36.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                itemsIndexed(cards, key = { _, c -> c.key }) { idx, card ->
                    val mod = if (idx == 0) Modifier.focusRequester(first) else Modifier
                    val warm = HomeModel.warmTarget(card)
                    io.github.reeltinee.app.ui.WarmingCard(warm?.first, warm?.second ?: 0, idx) {
                        val item = cardItem(card) ?: return@WarmingCard
                        val title = item.seriesTitle?.takeIf { it.isNotBlank() } ?: item.title
                        val subtitle = when (card) {
                            is Card.Resume -> resumeLine(item)
                            is Card.Next -> nextEpisodeLine(item)
                            is Card.Live -> null
                        }
                        WallWideCard(
                            title = title,
                            subtitle = subtitle,
                            image = continueArt(card, store.details),
                            phone = false,
                            focusKey = card.key,
                            focusFrame = frame,
                            progress = (card as? Card.Resume)?.item?.watched,
                            onFocus = { focus.value = card },
                            onClick = { openContinue(nav, card) },
                            onLongClick = { menuCard = card },
                            modifier = mod,
                        )
                    }
                }
            }
        }
    }
}

/** One entry in the Suggestions tall-poster wall, paired with the reason it is suggested. */
internal data class SuggestionEntry(
    val key: String,
    val item: LibraryItem,
    val why: String,
    val detailRef: String? = item.ref,
    val collectionRef: String? = null,
    val readyItem: LibraryItem? = null,
)

/**
 * Builds the flat ordered Suggestions list respecting [shown] (`home_rows` order and hidden rows),
 * deduplicating titles while keeping each item's earliest reason.
 */
internal fun buildSuggestionEntries(
    home: HomeRows?,
    landing: LibraryLanding?,
    shown: List<String>,
    dismissed: Set<String>,
): List<SuggestionEntry> {
    if (home == null) return emptyList()
    val out = ArrayList<SuggestionEntry>()
    val seenRefs = HashMap<String, Int>()
    val seenNotices = mutableSetOf<String>()
    fun add(entry: SuggestionEntry) {
        val dedupe = entry.collectionRef?.let { "col:$it" } ?: entry.detailRef ?: entry.item.ref
        if (entry.readyItem != null && !seenNotices.add(entry.key)) return
        val index = seenRefs.putIfAbsent(dedupe, out.size)
        if (index == null) out += entry
        else if (entry.readyItem != null) {
            // Keep the earlier shelf position but never lose a notice or its Dismiss action.
            if (out[index].readyItem == null) out[index] = entry
            else if (out[index].key != entry.key) out += entry
        }
    }
    for (id in shown) {
        when (id) {
            HomeRowOrder.READY_FOR_YOU -> HomeModel.readyForYou(home, dismissed).forEach { item ->
                val why = item.ready?.body?.takeIf { it.isNotBlank() } ?: "Ready for you"
                add(SuggestionEntry("rd-${item.ready?.id}", item, why, detailRef = item.series ?: item.ref, readyItem = item))
            }
            HomeRowOrder.BECAUSE_YOU_WATCHED -> HomeModel.becauseRows(home).forEach { b ->
                b.items.forEach { item -> add(SuggestionEntry("b-${b.id}-${item.ref}", item, b.title)) }
            }
            HomeRowOrder.NEW_FILMS -> HomeModel.newFilms(home).forEach { item ->
                add(SuggestionEntry("nf-${item.ref}", item, "New movie"))
            }
            HomeRowOrder.NEW_EPISODES -> HomeModel.newEpisodes(home).forEach { item ->
                add(SuggestionEntry("ne-${item.ref}", item, "New episode"))
            }
            HomeRowOrder.TRENDING_MOVIES -> HomeModel.trending(home, "movie").forEach { item ->
                add(SuggestionEntry("tm-${item.ref}", item, "Trending"))
            }
            HomeRowOrder.TRENDING_SHOWS -> HomeModel.trending(home, "series").forEach { item ->
                add(SuggestionEntry("ts-${item.ref}", item, "Trending"))
            }
            HomeRowOrder.TOP_RATED -> HomeModel.topRatedUnseen(home).forEach { item ->
                add(SuggestionEntry("tr-${item.ref}", item, "Top rated"))
            }
            HomeRowOrder.UNFINISHED_SERIES -> {
                HomeModel.unfinishedSeries(home).forEach { item ->
                    val ref = item.series ?: item.ref
                    add(SuggestionEntry("us-${item.ref}", item.copy(title = HomeModel.readyName(item)), nextEpisodeLine(item), detailRef = ref))
                }
                HomeModel.startSeries(home).forEach { item ->
                    add(SuggestionEntry("ss-${item.ref}", item, HomeModel.startLine(item)))
                }
            }
            HomeRowOrder.TODAYS_PICK -> HomeModel.todaysPick(home)?.let { p ->
                p.items.forEach { item -> add(SuggestionEntry("tp-${item.ref}", item, p.title)) }
            }
            HomeRowOrder.FEATURED_LISTS -> FavoritesModel.featuredLists(landing).forEach { list ->
                list.items.forEach { item -> add(SuggestionEntry("fl-${list.id}-${item.ref}", item, list.title)) }
            }
            HomeRowOrder.COLLECTIONS -> FavoritesModel.collections(landing).forEach { c ->
                val stub = LibraryItem(ref = c.ref, kind = "collection", title = c.name, image = c.poster)
                add(SuggestionEntry("col-${c.ref}", stub, "Collection", detailRef = null, collectionRef = c.ref))
            }
        }
    }
    return out
}

/**
 * Suggestions place on flat [Brand.tileSuggestions]: respects the person's `home_rows` order and
 * hidden rows. TV shows a 4-across tall poster wall with "why" captions and the fixed 305 dp right
 * side panel; phone shows a 2-across tall poster wall. Opening Suggestions clears the Ready badge.
 */
@Composable
fun SuggestionsScreen() {
    val store = LocalHomeStore.current
    val nav = LocalNav.current
    val brand = LocalBrand.current
    val services = LocalServices.current
    val client = services.client
    val context = LocalContext.current
    val phone = LocalPhone.current
    val notices = LocalReadyNotices.current
    var askDismiss by remember { mutableStateOf<LibraryItem?>(null) }
    var refocus by remember { mutableIntStateOf(0) }


    val h = store.home
    if (h == null) {
        Centered(store.loadError ?: "Loading…")
        return
    }
    val entries = remember(h, store.landing, store.shownRows, store.dismissals.dismissed, store.libraryConnected) {
        store.suggestionEntries
    }
    LaunchedEffect(entries) {
        if (entries.any { it.readyItem != null }) notices?.markSeen()
        prefetchArt(context, services, entries.take(24).map { it.item.image }, ArtSize.Poster)
    }

    val dismissError = store.dismissals.error
    LaunchedEffect(dismissError) { if (dismissError != null) { delay(5_000); store.dismissals.error = null } }

    fun dismiss(item: LibraryItem) {
        val id = item.ready?.id ?: return
        store.dismissals.dismiss(id)
        if (!phone) refocus++
    }

    fun openEntry(entry: SuggestionEntry, rect: Rect?) {
        when {
            entry.collectionRef != null -> nav.open(Route.Collection(entry.collectionRef, entry.item.title))
            entry.readyItem != null -> openReady(nav, entry.readyItem, rect)
            entry.detailRef != null -> nav.open(Route.Detail(entry.detailRef, rect))
        }
    }

    askDismiss?.let { item ->
        val cancel = remember(item) { FocusRequester() }
        ChoiceDialog(HomeModel.readyName(item), onDismiss = { askDismiss = null }) {
            ChoiceButton("Dismiss") { askDismiss = null; dismiss(item) }
            ChoiceButton("Cancel", cancel) { askDismiss = null }
        }
    }

    if (phone) {
        Box(Modifier.fillMaxSize().background(brand.tileSuggestions)) {
            if (entries.isEmpty() && !store.missingSuggestions) {
                Centered("No suggestions right now.")
            } else {
                LazyVerticalGrid(
                    columns = touchWallColumns(2),
                    modifier = Modifier.fillMaxSize().testTag("suggestions.list"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (store.missingSuggestions) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                        PlaceActionWord("Couldn't load all suggestions. Try again", active = true, phone = true, onClick = store::retry)
                    }
                    itemsIndexed(entries, key = { _, e -> e.key }) { _, entry ->
                        WallPosterCard(
                            item = entry.item,
                            phone = true,
                            focusKey = entry.key,
                            caption = entry.why,
                            onClick = { rect -> openEntry(entry, rect) },
                            onDismiss = entry.readyItem?.let { r -> { dismiss(r) } },
                        )
                    }
                }
            }
            dismissError?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = brand.text,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 28.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(brand.surfaceRaised)
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .testTag("home.dismiss-error"),
                )
            }
        }
        return
    }

    // TV layout: 4-across tall posters with 1-line "why" caption + fixed 305 dp right side panel.
    val focus = remember { FocusedCard() }
    LaunchedEffect(focus) { focus.settle() }
    val details = remember { mutableStateMapOf<String, io.github.reeltinee.app.api.ItemDetail>() }
    val lead = entries.firstOrNull()

    LaunchedEffect(focus, entries) {
        snapshotFlow { entries.firstOrNull { it.key == (focus.rested as? SuggestionEntry)?.key } ?: lead }.collectLatest { entry ->
            val ref = entry?.detailRef ?: return@collectLatest
            if (details.containsKey(ref)) return@collectLatest
            nav.load { client.item(ref) }.onSuccess { details[ref] = it }
        }
    }

    val panelEntry = entries.firstOrNull { it.key == (focus.rested as? SuggestionEntry)?.key } ?: lead
    val panelInfo = panelEntry?.let { e ->
        val d = e.detailRef?.let { details[it] }
        SidePanelInfo(
            key = e.key,
            title = d?.title ?: e.item.title,
            wideImage = d?.backdrop ?: e.item.image,
            logo = d?.logo,
            why = e.why,
            facts = TitleFacts.of(
                year = d?.year ?: e.item.year,
                runtimeSeconds = d?.runtimeSeconds,
                genres = d?.genres ?: e.item.genres,
                imdb = d?.ratings?.imdb ?: e.item.ratings?.imdb,
            ),
            overview = d?.overview,
        )
    }

    val first = remember { FocusRequester() }
    val grid = rememberLazyGridState()
    LaunchedEffect(refocus, entries.isNotEmpty()) {
        if (entries.isEmpty()) return@LaunchedEffect
        if (refocus > 0) grid.requestScrollToItem(0)
        repeat(6) {
            withFrameNanos { }
            if (runCatching { first.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
    }

    Box(Modifier.fillMaxSize()) {
        TvPlaceWallScaffold(
            title = "Suggestions",
            background = brand.tileSuggestions,
            panel = panelInfo,
            trailingAction = if (store.missingSuggestions) {
                { frame ->
                    PlaceActionWord("Couldn't load all suggestions. Try again", active = true, phone = false,
                        onClick = store::retry, modifier = Modifier.focusFrameTarget("suggestions.retry", 8.dp, frame))
                }
            } else null,
            emptyPanelText = "No suggestions right now.",
        ) { frame ->
            if (entries.isEmpty()) {
                Centered(if (store.missingSuggestions) "Couldn't load suggestions." else "No suggestions right now.")
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    state = grid,
                    modifier = Modifier.fillMaxSize().focusRestorer(first).testTag("suggestions.list"),
                    contentPadding = PaddingValues(start = 36.dp, end = 18.dp, top = 12.dp, bottom = 36.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(entries, key = { _, e -> e.key }) { idx, entry ->
                        val mod = if (idx == 0) Modifier.focusRequester(first) else Modifier
                        WallPosterCard(
                            item = entry.item,
                            phone = false,
                            focusKey = entry.key,
                            focusFrame = frame,
                            caption = entry.why,
                            onFocus = { focus.value = entry },
                            onClick = { rect -> openEntry(entry, rect) },
                            onLongClick = entry.readyItem?.let { r -> { askDismiss = r } },
                            modifier = mod,
                        )
                    }
                }
            }
        }
        dismissError?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = brand.text,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 28.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(brand.surfaceRaised)
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .testTag("home.dismiss-error"),
            )
        }
    }
}

// ---------- Shared helpers kept intact for Browse, Search, and tests

/**
 * The card the remote is on, and the one it rested on. Moves set [value] alone; [rested]
 * follows once focus has stayed put a moment, so a held D-pad running along a row does not
 * thrash the detail panel or backdrop.
 */
@Stable
internal class FocusedCard {
    var value by mutableStateOf<Any?>(null)
    var rested by mutableStateOf<Any?>(null)
        private set

    suspend fun settle() {
        snapshotFlow { value }.collectLatest { v ->
            if (rested != null) delay(REST_MS)
            rested = v
        }
    }

    companion object {
        const val REST_MS = 120L
    }
}

internal fun openReady(nav: io.github.reeltinee.app.ui.Nav, item: LibraryItem, rect: Rect? = null) {
    if (item.kind == "episode" || item.kind == "recording") {
        nav.open(Route.Player(Play.Title(item.ref, item.title, item.seriesTitle, item.positionMs ?: 0, item.image, item.kind == "episode", scheduledBy(item.owner, item.mine))))
    } else {
        nav.open(Route.Detail(item.ref, rect))
    }
}

/** A resume card's line: the episode, when the server named its show, and the time left. */
internal fun resumeLine(i: LibraryItem): String? {
    val left = Format.timeLeft(i.durationMs, i.positionMs)
    val episode = when {
        i.kind != "episode" -> null
        i.seriesTitle.isNullOrBlank() -> TitlePage.code(i.season?.toInt(), i.number?.toInt())
        else -> episodeLine(i)
    }
    return listOfNotNull(episode?.ifEmpty { null }, left).joinToString(" · ").ifEmpty { null }
}

/** [keys] with any repeat made unique ("k", "k~2"): a key used twice in a lazy row crashes it. */
internal fun uniqueKeys(keys: List<String>): List<String> {
    val seen = HashMap<String, Int>()
    return keys.map { k ->
        val n = (seen[k] ?: 0) + 1
        seen[k] = n
        if (n == 1) k else "$k~$n"
    }
}

private fun nextEpisodeLine(item: LibraryItem): String =
    episodeLine(item).takeIf { it.isNotBlank() }?.let { "Next: $it" } ?: "Next episode"

internal fun episodeLine(i: LibraryItem): String {
    val se = listOfNotNull(i.season?.let { "S${it.toInt()}" }, i.number?.let { "E${it.toInt()}" }).joinToString(" · ")
    return listOf(se, i.title).filter { it.isNotBlank() }.joinToString(" · ")
}

private fun continueArt(c: Card, details: Map<String, Pair<String?, String?>>): String? = when (c) {
    is Card.Resume -> details[c.item.ref]?.first ?: c.item.image.takeIf { c.item.kind == "episode" } ?: c.item.image
    is Card.Next -> details[c.item.ref]?.first ?: c.item.image
    is Card.Live -> HomeModel.liveArt(c.now).path
}

private fun openContinue(nav: io.github.reeltinee.app.ui.Nav, c: Card) {
    when (c) {
        is Card.Resume -> nav.open(Route.Player(Play.Title(c.item.ref, c.item.title, c.item.seriesTitle, c.item.positionMs ?: 0, c.item.image, c.item.kind == "episode", scheduledBy(c.item.owner, c.item.mine))))
        is Card.Next -> nav.open(Route.Player(Play.Title(c.item.ref, c.item.title, c.item.seriesTitle, 0, c.item.image, episode = true)))
        is Card.Live -> {}
    }
}
