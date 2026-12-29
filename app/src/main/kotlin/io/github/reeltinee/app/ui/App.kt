package io.github.reeltinee.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import io.github.reeltinee.app.Phase
import io.github.reeltinee.app.Session
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.DvrInfo
import io.github.reeltinee.app.api.Permissions
import io.github.reeltinee.app.api.Programme
import io.github.reeltinee.app.playback.PlayWarmup
import io.github.reeltinee.app.playback.PlayerController
import io.github.reeltinee.app.playback.WatchNext
import io.github.reeltinee.app.playback.Watching
import kotlinx.coroutines.launch
import io.github.reeltinee.app.playback.WarmupGate
import io.github.reeltinee.app.ui.screens.CollectionScreen
import io.github.reeltinee.app.ui.screens.dvrFor
import io.github.reeltinee.app.ui.screens.ContinueWatchingScreen
import io.github.reeltinee.app.ui.screens.DetailScreen
import io.github.reeltinee.app.ui.screens.FavoritesScreen
import io.github.reeltinee.app.ui.screens.GuideCategoriesScreen
import io.github.reeltinee.app.ui.screens.GuideCategoryEditor
import io.github.reeltinee.app.ui.screens.HomeStore
import io.github.reeltinee.app.ui.screens.HomeTilesScreen
import io.github.reeltinee.app.ui.screens.LivePreview
import io.github.reeltinee.app.ui.screens.LiveScreen
import io.github.reeltinee.app.ui.screens.LiveTv
import io.github.reeltinee.app.ui.screens.ChannelLineup
import io.github.reeltinee.app.ui.screens.LiveTvPrefs
import io.github.reeltinee.app.ui.screens.LocalGuideCategories
import io.github.reeltinee.app.ui.screens.LocalHomeStore
import io.github.reeltinee.app.ui.screens.LocalLivePreview
import io.github.reeltinee.app.ui.screens.LocalLiveTv
import io.github.reeltinee.app.ui.screens.LocalLiveTvPrefs
import io.github.reeltinee.app.ui.screens.MoviesTab
import io.github.reeltinee.app.ui.screens.PairScreen
import io.github.reeltinee.app.ui.screens.PeopleSteps
import io.github.reeltinee.app.ui.screens.PlayerScreen
import io.github.reeltinee.app.ui.screens.SearchScreen
import io.github.reeltinee.app.ui.screens.ServerScreen
import io.github.reeltinee.app.ui.screens.SettingsScreen
import io.github.reeltinee.app.ui.screens.ShowsTab
import io.github.reeltinee.app.ui.screens.SuggestionsScreen
import io.github.reeltinee.app.ui.screens.TileKind
import io.github.reeltinee.app.ui.screens.TilePresence
import io.github.reeltinee.app.ui.screens.WhoIsWatching
import kotlinx.coroutines.delay

/** What plays: a channel live (with the guide's channels to zap through), a past program, or a title. */
sealed interface Play {
    /** [fromPreview]: the channels screen's preview player goes fullscreen as it is (LivePreview). */
    data class Live(
        val channel: Channel,
        val lineup: ChannelLineup,
        val fromPreview: Boolean = false,
        val recording: io.github.reeltinee.app.api.Recording? = null,
        val fromChannels: Boolean = fromPreview,
    ) : Play {
        constructor(
            channel: Channel, lineup: List<Channel>, fromPreview: Boolean = false,
            recording: io.github.reeltinee.app.api.Recording? = null, fromChannels: Boolean = fromPreview,
        ) : this(channel, ChannelLineup.fixed(lineup), fromPreview, recording, fromChannels)
    }
    data class Catchup(val channel: Channel, val programme: Programme, val lineup: ChannelLineup = ChannelLineup(emptyList())) : Play {
        constructor(channel: Channel, programme: Programme, lineup: List<Channel>) :
            this(channel, programme, ChannelLineup.fixed(lineup))
    }
    data class Title(
        val ref: String,
        val title: String,
        val subtitle: String?,
        val startMs: Long,
        val image: String? = null,
        val episode: Boolean = false,
        val attribution: String? = null,
        val fromLink: Boolean = false,
    ) : Play
}

sealed interface Route {
    data class Detail(val ref: String, val originRect: Rect? = null) : Route
    data class Player(val play: Play) : Route
    /** The guide categories editor, from Settings or the guide. */
    data object GuideCategories : Route
    /** Every saved movie and show, on [kind]'s tab ("movie", "series"; null: all saved). */
    data class Favorites(val kind: String?) : Route
    /** A collection's page with its titles. */
    data class Collection(val ref: String, val name: String) : Route
}

/** Embedded Guide, Sports and Recordings replace playback. Back must never recreate it. */
internal fun MutableList<Route>.openRoute(next: Route) {
    if (lastOrNull() is Route.Player) removeAt(lastIndex)
    add(next)
}

/** What a screen may do beyond itself. */
class Nav(
    val open: (Route) -> Unit,
    val back: () -> Unit,
    /** A call answered "signed out". */
    val onError: (Throwable) -> Unit,
)

val LocalNav = staticCompositionLocalOf<Nav> { error("no nav") }

/** Counts returns from a screen on top, for screens that reload then. */
val LocalReturns = compositionLocalOf { 0 }

/** Whether the server has the sports view (1.17.0): an older one answers 404 and Sports stays hidden. */
val LocalSportsAvailable = compositionLocalOf { false }

/**
 * A Kids profile is watching: Record, Keep and problem reports are hidden (client-api.md; the
 * server refuses them anyway). Kids see the same screens otherwise.
 */
val LocalPermissions = compositionLocalOf<Permissions?> { null }
val LocalKids = compositionLocalOf { false }

/** Change permissions only. The server filters the recordings each profile can watch. */
internal val LocalDvr = compositionLocalOf { DvrInfo() }
/** Only an explicit disabled DVR hides Recordings. Loading and retry states are still reachable. */
internal val LocalDvrEnabled = compositionLocalOf<Boolean?> { null }
internal val LocalRecordingPermissions = compositionLocalOf<Permissions?> { Permissions() }
internal val LocalDvrRetry = compositionLocalOf<(() -> Unit)?> { null }

internal fun DvrInfo.mayChange(canDelete: Boolean?) = canRecord && canDelete == true

internal val LocalSaveWatching = staticCompositionLocalOf<(Play.Title, PlayerController) -> Unit> { { _, _ -> } }

/** A screen (a detail, the player) covers the base layer: what refreshes on its own waits until it closes. */
val LocalCovered = compositionLocalOf { false }

/**
 * Every place in the Color Tiles app: Home's seven tiles plus Settings.
 */
enum class Section(val label: String) {
    Home("Home"),
    Live("Live TV"),
    Continue("Continue watching"),
    Suggestions("Suggestions"),
    Movies("Movies"),
    Shows("Shows"),
    Saved("Saved"),
    Search("Search"),
    Settings("Settings"),
}

/** The phone dock's six places, in order. */
internal val DOCK: List<Section> = listOf(Section.Home, Section.Live, Section.Movies, Section.Shows, Section.Saved, Section.Search)

/** The phone dock's visible items for [presence] (omits unavailable Live TV, Movies, or Shows). */
internal fun dockItems(presence: TilePresence): List<Section> = DOCK.filter { s ->
    when (s) {
        Section.Home, Section.Search -> true
        Section.Live -> presence.live
        Section.Movies -> presence.movies
        Section.Shows -> presence.shows
        Section.Saved -> presence.saved
        else -> false
    }
}

/**
 * The place a stored section name opens, and the Live TV part it asks for: the old Library tab is
 * Movies, the old Sports tab Live TV with Sports open, Favorites is Saved; anything unknown is Home.
 */
internal fun sectionFor(name: String?): Pair<Section, String?> = when (name) {
    "Library" -> Section.Movies to null
    "Sports" -> Section.Live to "Sports"
    "Favorites" -> Section.Saved to null
    else -> (Section.entries.firstOrNull { it.name == name } ?: Section.Home) to null
}

/** Maps a Home tile to its place [Section]. */
internal fun sectionOf(tile: TileKind): Section = when (tile) {
    TileKind.Live -> Section.Live
    TileKind.Continue -> Section.Continue
    TileKind.Suggestions -> Section.Suggestions
    TileKind.Movies -> Section.Movies
    TileKind.Shows -> Section.Shows
    TileKind.Saved -> Section.Saved
    TileKind.Search -> Section.Search
}

/** Maps a place [Section] back to its origin Home tile, or null for Home and Settings. */
internal fun tileOf(section: Section): TileKind? = when (section) {
    Section.Live -> TileKind.Live
    Section.Continue -> TileKind.Continue
    Section.Suggestions -> TileKind.Suggestions
    Section.Movies -> TileKind.Movies
    Section.Shows -> TileKind.Shows
    Section.Saved -> TileKind.Saved
    Section.Search -> TileKind.Search
    Section.Home, Section.Settings -> null
}

/** Determines what a system Back press should do so a second Back mid-close never exits the app. */
internal enum class BackAction { PopRoute, ClosePlace, FinishClosingPlace, ExitApp }

internal fun resolveBackAction(hasTopRoute: Boolean, placeOpen: Boolean, closingPlace: Boolean): BackAction = when {
    hasTopRoute -> BackAction.PopRoute
    placeOpen && closingPlace -> BackAction.FinishClosingPlace
    placeOpen -> BackAction.ClosePlace
    else -> BackAction.ExitApp
}

/** Horizontal slide direction when moving between places from the phone dock (-1, 0, or 1). */
internal fun dockSlideDirection(from: Section, to: Section): Int {
    if (from == Section.Home || to == Section.Home || from == to) return 0
    val order = listOf(Section.Live, Section.Continue, Section.Suggestions, Section.Movies, Section.Shows, Section.Saved, Section.Search, Section.Settings)
    val a = order.indexOf(from)
    val b = order.indexOf(to)
    return if (a < 0 || b < 0) 0 else if (b > a) 1 else -1
}

@Composable
fun ReeltineeApp(session: Session) {
    val brand = LocalBrand.current
    Box(Modifier.fillMaxSize().background(brand.background)) {
        when (session.phase) {
            Phase.NoServer -> ServerScreen(session)
            Phase.SignedOut -> ProvideServices(session.client) { PairScreen(session) }
            // Nobody's Home loads behind "Who's watching?"; each person's screens start afresh.
            Phase.SignedIn -> key(session.current?.key) { SignedInProfile(session) }
        }
    }
    if (session.phase == Phase.SignedIn) PeopleSteps(session)
    // A TV sign-in waits behind "Who's watching?" and its PIN: approving signs the TV in as the
    // session's person, who hasn't been let in yet.
    if (LocalPhone.current && !approvalWaits(session.phase, session.picker, session.step)) {
        session.pendingPair?.let { link ->
            key(link) { PairApprovalDialog(session, link) }
        }
    }
    LaunchedEffect(session.server) { session.checkServer() }
}

/** The picker replaces the profile's pages. Keep its small player paused across that change,
 * but release it when the profile, client or sign-in changes. */
@Composable
private fun SignedInProfile(session: Session) {
    val client = session.client
    val context = LocalContext.current
    val phone = LocalPhone.current
    val inPip = LocalInPip.current
    // Snapshot the position before changing sources or releasing the ticket. A profile switch
    // can finish while the launcher update waits for the previous write.
    val saveWatching: (Play.Title, PlayerController) -> Unit = remember(client, context) {
        { title, controller ->
            if (controller.ticket != null && !client.isTrailer(title.ref)) {
                val position = if (controller.ended) 0L else controller.positionMs
                val w = Watching(title.ref, title.title, title.subtitle, title.image, title.episode, position, controller.durationMs)
                session.scope.launch {
                    WatchNext.update(context.applicationContext, client, w) { session.phase == Phase.SignedIn && session.client === client }
                }
            }
        }
    }

    // Phone in-app small player (never created on TV).
    val miniPlayer = remember(session.client, phone) { if (phone) MiniPlayerState(saveWatching = saveWatching) else null }
    DisposableEffect(miniPlayer) { onDispose { miniPlayer?.stop() } }
    // Anything that covers the small player (profile picker, PIN prompt, pair approval) pauses it so
    // two sounds never play at once.
    fun coversMiniPlayer() = session.picker != null || session.step != null || session.pendingPair != null
    val covered = coversMiniPlayer()
    LaunchedEffect(miniPlayer, miniPlayer?.active, covered) {
        if (covered) miniPlayer?.pauseForCover() else miniPlayer?.resumeAfterCover()
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, miniPlayer, inPip) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> miniPlayer?.onBackground(inPip)
                // The idle check can open the picker before Compose processes the cover change.
                Lifecycle.Event.ON_START -> miniPlayer?.onForeground(coveredNow = coversMiniPlayer())
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    if (session.picker != null) {
        WhoIsWatching(session)
    } else {
        CompositionLocalProvider(LocalMiniPlayer provides miniPlayer, LocalSaveWatching provides saveWatching) {
            ProvideServices(client) { SignedIn(session) }
        }
    }
}

// Save navigation identifiers only. Playback, its source and transient permission screens never reopen.
internal fun savedPages(routes: List<Route>): List<String> = routes.flatMap { route ->
    when (route) {
        is Route.Detail -> listOf("title", route.ref, "")
        is Route.Collection -> listOf("collection", route.ref, route.name)
        is Route.Favorites -> listOf("saved", route.kind.orEmpty(), "")
        else -> emptyList()
    }
}

internal fun restoredPages(saved: List<String>): List<Route> = saved.chunked(3).mapNotNull { entry ->
    if (entry.size != 3) return@mapNotNull null
    when (entry[0]) {
        "title" -> Route.Detail(entry[1])
        "collection" -> Route.Collection(entry[1], entry[2])
        "saved" -> Route.Favorites(entry[1].ifBlank { null })
        else -> null
    }
}

private val pagesSaver = listSaver<SnapshotStateList<Route>, String>(
    save = { savedPages(it) },
    restore = { mutableStateListOf<Route>().apply { addAll(restoredPages(it)) } },
)

@Composable
private fun SignedIn(session: Session) {
    val routes = rememberSaveable(saver = pagesSaver) { mutableStateListOf<Route>() }
    val pages = rememberSaveableStateHolder()
    fun clearPages() {
        for (depth in 1..routes.size) pages.removeState(depth)
        routes.clear()
    }
    val returns = remember { mutableIntStateOf(0) }
    var sectionName by rememberSaveable { mutableStateOf(Section.Home.name) }
    val (section, oldRequest) = sectionFor(sectionName)
    var liveRequest by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(oldRequest) { if (oldRequest != null) { liveRequest = oldRequest; sectionName = section.name } }

    // Tile origin rects and closing animation state for the tile-to-page movement.
    val tileRects = remember { mutableStateMapOf<TileKind, Rect>() }
    var closingPlace by remember { mutableStateOf(false) }
    var slideDirection by remember { mutableIntStateOf(0) }
    var restoreFocusTarget by remember { mutableStateOf<Any?>(null) }
    var lastOpenedOrigin by remember { mutableStateOf<Any?>(null) }

    val activity = androidx.activity.compose.LocalActivity.current
    val nav = remember {
        Nav(
            open = {
                if (sectionName == Section.Home.name && routes.isEmpty() && (it as? Route.Player)?.play is Play.Live) {
                    lastOpenedOrigin = TileKind.Live
                }
                routes.openRoute(it)
            },
            back = {
                if (routes.isNotEmpty()) {
                    pages.removeState(routes.size)
                    routes.removeAt(routes.lastIndex)
                }
                if (routes.isEmpty()) returns.intValue++
            },
            onError = { if (it is ClientError.SignedOut) session.lostSession() },
        )
    }
    val phone = LocalPhone.current

    var sports by remember(session.client) { mutableStateOf(false) }
    var dvrInfo by remember(session.client) { mutableStateOf<DvrInfo?>(null) }
    var dvrFailed by remember(session.client) { mutableStateOf(false) }
    var dvrRetry by remember(session.client) { mutableIntStateOf(0) }
    LaunchedEffect(session.client, returns.intValue) {
        if (!sports) sports = runCatching { session.client.supportsSports() }.getOrDefault(false)
    }
    LaunchedEffect(session.client, returns.intValue, dvrRetry) {
        nav.load { session.client.dvr() }
            .onSuccess { dvrInfo = it; dvrFailed = false }
            .onFailure { dvrInfo = null; dvrFailed = true }
    }
    val client = LocalServices.current.client
    val context = LocalContext.current
    val miniPlayer = LocalMiniPlayer.current
    val covered = session.step != null || session.pendingPair != null
    val small = miniPlayer?.controller
    if (!covered && small != null && miniPlayer.active) {
        io.github.reeltinee.app.ui.screens.PlaybackMonitor(small, small.live, miniPlayer::stop)
    }
    // Next episode continues right inside the small player without taking over the screen.
    LaunchedEffect(miniPlayer, miniPlayer?.active, small, small?.ended, small?.watch?.deadline, covered) {
        if (covered) return@LaunchedEffect
        val mp = miniPlayer ?: return@LaunchedEffect
        val c = mp.controller ?: return@LaunchedEffect
        if (!mp.active || !c.ended || c.watch.deadline != null) return@LaunchedEffect
        if ((mp.play as? Play.Live)?.recording != null) {
            mp.jumpToLive()
            return@LaunchedEffect
        }
        val t = mp.play as? Play.Title
        if (t == null || !t.episode) {
            mp.stop()
            return@LaunchedEffect
        }
        val upcoming = nav.load { nextEpisodeOf(session.client, t) }.getOrNull()
        if (!mp.active || mp.controller !== c) return@LaunchedEffect
        if (upcoming != null) {
            c.watch.timer.episodeAutoPlayed()
            mp.advanceToEpisode(upcoming)
        } else {
            mp.stop()
        }
    }

    fun openPlace(target: Section, fromDock: Boolean = false, liveTab: String? = null) {
        if (target == Section.Settings && !session.mayOpenSettings()) return
        clearPages()
        if (target == Section.Home) {
            if (section != Section.Home) closingPlace = true
            return
        }
        if (liveTab != null) liveRequest = liveTab
        slideDirection = if (fromDock) dockSlideDirection(section, target) else 0
        closingPlace = false
        lastOpenedOrigin = if (target == Section.Settings) "settings" else tileOf(target)
        sectionName = target.name
    }

    fun finishClosePlace() {
        closingPlace = false
        slideDirection = 0
        restoreFocusTarget = lastOpenedOrigin
        sectionName = Section.Home.name
        returns.intValue++
    }

    LaunchedEffect(session.pendingSettings) {
        if (session.pendingSettings) {
            session.pendingSettings = false
            closingPlace = false
            slideDirection = 0
            lastOpenedOrigin = "settings"
            sectionName = Section.Settings.name
        }
    }

    var wasSettings by remember { mutableStateOf(false) }
    LaunchedEffect(section) {
        if (wasSettings && section != Section.Settings) session.leftSettings()
        wasSettings = section == Section.Settings
    }
    LaunchedEffect(section, session.locked, session.settingsUnlocked, session.pendingSettings) {
        if (section == Section.Settings && session.locked && !session.settingsUnlocked && !session.pendingSettings) {
            sectionName = Section.Home.name
        }
    }

    val sessionScope = rememberCoroutineScope()
    val homeStore = remember(client) { HomeStore(client, sessionScope, nav.onError) }
    // A missing permission on a completed /me reply means legacy DVR permissions.
    // A pending or failed /me reply must not enable changes in the meantime.
    val permissions = session.permissions ?: homeStore.me?.permissions
    val recordingPermissions = permissions ?: if (homeStore.me == null) Permissions() else null
    val dvr = dvrFor(dvrInfo ?: DvrInfo(), session.current?.kids == true, recordingPermissions)
    LaunchedEffect(homeStore, returns.intValue, homeStore.reloads) { homeStore.refresh() }
    LaunchedEffect(homeStore, homeStore.home) { homeStore.loadNowNextLoop() }
    LaunchedEffect(homeStore, homeStore.home) { homeStore.loadContinueBackdrops() }

    val notices = remember(client) { ReadyNotices(client) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(notices, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                notices.refresh()
                if (!notices.supported) break
                delay(ReadyNotices.REFRESH_MS)
            }
        }
    }

    // Google TV's Continue watching row opens the player where the viewer stopped.
    LaunchedEffect(session.pendingPlay) {
        session.pendingPlay?.let { clearPages(); routes.add(Route.Player(it)); session.pendingPlay = null }
    }

    val guideCategories = remember(client) {
        GuideCategoryEditor(
            sessionScope,
            loadPrefs = { client.preferences() },
            loadAll = { client.allChannelCategories() },
            save = { client.setGuideCategories(it) },
            onError = { nav.onError(it) },
        )
    }

    val liveTv = remember(client) {
        LiveTv(
            sessionScope,
            loadCategories = { client.channelCategories() },
            loadHome = { client.home() },
            loadFavorites = { cursor -> client.favorites("channel", cursor, limit = 500) },
            rowOrder = { homeStore.shownRows },
            loadGuide = { from, to, category, cursor -> client.guide(from, to, category, cursor, io.github.reeltinee.app.ui.screens.GuidePaging.PAGE) },
            onError = { nav.onError(it) },
        )
    }
    // Channels can be opened directly from Home or Search before the Channels page ever starts.
    LaunchedEffect(liveTv) { liveTv.refreshFavorites() }
    LaunchedEffect(homeStore.rowPrefs) { liveTv.updateOrder(homeStore.shownRows) }
    val livePreview = remember(client) {
        LivePreview {
            PlayerController(context, client, session.profile, session.scope, nav.onError, owner = { session.current?.key }, ownership = session.playback)
        }
    }
    DisposableEffect(livePreview) { onDispose { livePreview.release() } }
    LaunchedEffect(client, liveTv, livePreview, miniPlayer) {
        client.hiddenChannels.collect { hidden ->
            if (hidden == null) return@collect
            liveTv.updateVisibility(hidden)
            if (livePreview.channel?.ref in hidden) livePreview.stop()
            val smallChannel = when (val play = miniPlayer?.play) {
                is Play.Live -> play.channel
                is Play.Catchup -> play.channel
                else -> null
            }
            if (smallChannel?.ref in hidden) miniPlayer?.stop()
        }
    }
    val liveTvPrefs = remember { LiveTvPrefs(context) }

    val titleWarmup = remember(client) {
        TitleWarmup(
            PlayWarmup(
                session.server, send = { client.preparePlay(it) },
                allowed = { WarmupGate.allowed(context) },
            ),
        ) { session.profile }
    }

    val clock by client.clockPreference.collectAsState()
    CompositionLocalProvider(
        LocalClock24 provides use24Hours(clock, android.text.format.DateFormat.is24HourFormat(context)),
        LocalCardHighlights provides remember { CardHighlights() },
        LocalWrapTitles provides wrapTitles(),
        LocalNav provides nav,
        LocalReturns provides returns.intValue,
        LocalKids provides (session.current?.kids == true),
        LocalPermissions provides permissions,
        LocalRecordingPermissions provides recordingPermissions,
        LocalDvr provides dvr,
        LocalDvrEnabled provides dvrInfo?.enabled,
        LocalDvrRetry provides if (dvrFailed) ({ dvrRetry++ }) else null,
        LocalGuideCategories provides guideCategories,
        LocalSportsAvailable provides sports,
        LocalReadyNotices provides notices,
        LocalLiveTv provides liveTv,
        LocalLivePreview provides livePreview,
        LocalLiveTvPrefs provides liveTvPrefs,
        LocalTitleWarmup provides titleWarmup,
        LocalHomeStore provides homeStore,
    ) {
        val top = routes.lastOrNull()
        val placeOpen = section != Section.Home

        // Back on Home itself moves the app to the background; pressing Back again while a place
        // is mid-close finishes returning to Home immediately instead of exiting the Activity.
        val action = resolveBackAction(top != null, placeOpen, closingPlace)
        BackHandler(enabled = action != BackAction.ClosePlace) {
            when (action) {
                BackAction.PopRoute -> nav.back()
                BackAction.FinishClosingPlace -> finishClosePlace()
                BackAction.ExitApp -> activity?.moveTaskToBack(true)
                BackAction.ClosePlace -> Unit // PlaceStage handles predictive Back.
            }
        }

        // When a route closes back onto Home (e.g. Live TV player opened from Home's Live TV tile),
        // restore TV focus directly to the tile that opened it.
        var wasRouteOnHome by remember { mutableStateOf(false) }
        LaunchedEffect(top == null, placeOpen) {
            if (top == null && !placeOpen && wasRouteOnHome) {
                restoreFocusTarget = lastOpenedOrigin ?: TileKind.Live
            }
            wasRouteOnHome = top != null && !placeOpen
        }

        val brand = LocalBrand.current
        val fontScale = LocalDensity.current.fontScale
        val showDockLabels = fontScale < 1.4f
        val dockHeight = if (showDockLabels) 66.dp + ((fontScale - 1f).coerceAtLeast(0f) * 20f).dp else 56.dp
        val detailSheetOnPhone = phone && top is Route.Detail
        val dockVisible = phone && (top == null || detailSheetOnPhone) && section != Section.Settings
        val dockPadding = if (dockVisible) {
            dockHeight + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        } else 0.dp

        // Reveal the real tiles from ink once, without delaying input or a pending play.
        var launched by rememberSaveable { mutableStateOf(false) }
        val reveal = remember { Animatable(if (launched || placeOpen || top != null) 1f else 0f) }
        val context = LocalContext.current
        LaunchedEffect(Unit) {
            if (isReduceMotion(context)) {
                reveal.animateTo(1f, androidx.compose.animation.core.tween(TileMotion.REDUCE_MOTION_FADE_MS))
            } else {
                reveal.animateTo(1f, TileMotion.springSpec(TileMotion.OPEN_RESPONSE))
            }
            launched = true
        }
        Box(Modifier.fillMaxSize()) {
            // Base layer: Home stays composed under open places and routes so tile positions and state stay ready.
            val homeCovered = placeOpen || top != null
            val placeOpaque = remember(section) { mutableStateOf(false) }
            CompositionLocalProvider(LocalCovered provides homeCovered) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(bottom = if (phone) dockHeight else 0.dp)
                        .graphicsLayer {
                            alpha = if (placeOpaque.value || (top != null && !detailSheetOnPhone)) 0f else reveal.value
                        }
                        .then(if (homeCovered && !closingPlace) Modifier.clearAndSetSemantics { } else Modifier),
                ) {
                    HomeTilesScreen(
                        session = session,
                        active = !homeCovered,
                        restoreTarget = restoreFocusTarget,
                        onRestored = { restoreFocusTarget = null },
                        onTileRect = { k, r -> tileRects[k] = r },
                        onOpenTile = { kind, rect ->
                            if (rect != null) tileRects[kind] = rect
                            lastOpenedOrigin = kind
                            openPlace(sectionOf(kind))
                        },
                        onOpenLiveTab = { tab ->
                            lastOpenedOrigin = TileKind.Live
                            openPlace(Section.Live, liveTab = tab)
                        },
                        onOpenSettings = { openPlace(Section.Settings) },
                    )
                }
            }

            // Opened place growing out of its tile (Settings stays on ink ground).
            if (placeOpen) {
                val placeBg = if (phone && section == Section.Live) brand.tileLive else placeBackground(brand, section)
                val placeFg = if (section == Section.Search) brand.tileSearchText else brand.text
                val origin = tileOf(section)?.let { tileRects[it] }
                val placeFocus = remember(section) { FocusRequester() }
                val focusManager = LocalFocusManager.current
                LaunchedEffect(section, top == null, closingPlace) {
                    if (!phone && top == null && !closingPlace) {
                        withFrameNanos { }
                        runCatching { placeFocus.requestFocus() }
                    }
                }
                val tvSplitPlace = !phone && (
                    section == Section.Continue || section == Section.Suggestions ||
                        section == Section.Movies || section == Section.Shows || section == Section.Saved
                    )
                CompositionLocalProvider(LocalCovered provides (top != null || closingPlace || covered)) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .then(
                                if (top != null) {
                                    Modifier.clearAndSetSemantics { }
                                        .then(if (detailSheetOnPhone) Modifier else Modifier.graphicsLayer { alpha = 0f })
                                } else {
                                    Modifier
                                        .focusProperties { onExit = { cancelFocusChange() } }
                                        .focusRequester(placeFocus)
                                        .onFocusChanged { if (it.isFocused) runCatching { focusManager.moveFocus(FocusDirection.Enter) } }
                                        .focusable()
                                },
                            ),
                    ) {
                        key(section) {
                            PlaceStage(
                                title = section.label,
                                background = placeBg,
                                foreground = placeFg,
                                originRect = origin,
                                phone = phone,
                                closing = closingPlace,
                                slideDirection = slideDirection,
                                showHeader = phone || (section != Section.Live && !tvSplitPlace),
                                handlesBack = top == null,
                                onOpaqueChange = { placeOpaque.value = it },
                                bottomDockPadding = dockPadding,
                                onRequestClose = { closingPlace = true },
                                onClosed = { finishClosePlace() },
                            ) {
                                when (section) {
                                    Section.Live -> LiveScreen(liveRequest) { liveRequest = null }
                                    Section.Continue -> ContinueWatchingScreen()
                                    Section.Suggestions -> SuggestionsScreen()
                                    Section.Movies -> MoviesTab()
                                    Section.Shows -> ShowsTab()
                                    Section.Saved -> FavoritesScreen(kind = null)
                                    Section.Search -> SearchScreen()
                                    Section.Settings -> if (!session.locked || session.settingsUnlocked) SettingsScreen(session)
                                    Section.Home -> {}
                                }
                            }
                        }
                    }
                }
            }

            // Routes on top (Detail, Player, GuideCategories, Favorites, Collection).
            // On phone, Detail is a sheet rising behind the dock so the dock remains reachable.
            val favorites = routes.lastOrNull { it is Route.Favorites } as Route.Favorites?
            if (favorites != null) {
                val shown = top is Route.Favorites
                ScreenOnTop(favorites, shown, phone) {
                    key(favorites) { FavoritesScreen(favorites.kind, covered = !shown) }
                }
            }
            if (top != null && top !is Route.Favorites) {
                ScreenOnTop(top, shown = true, phone) {
                    when (top) {
                        is Route.Detail -> pages.SaveableStateProvider(routes.size) { DetailScreen(top.ref, originRect = top.originRect, bottomDockPadding = dockPadding) }
                        is Route.Player -> key(top) {
                            PlayerScreen(
                                requested = top.play,
                                onLeaveLive = {
                                    lastOpenedOrigin = TileKind.Live
                                    openPlace(Section.Home)
                                    returns.intValue++
                                },
                                session = session,
                                onOpenLiveTab = { tab ->
                                    clearPages()
                                    livePreview.release()
                                    openPlace(Section.Live, liveTab = tab)
                                },
                            )
                        }
                        Route.GuideCategories -> GuideCategoriesScreen()
                        is Route.Favorites -> {}
                        is Route.Collection -> pages.SaveableStateProvider(routes.size) { CollectionScreen(top.ref, top.name) }
                    }
                }
            }

            // Keep the dock steady while a place opens over Home or closes back into its tile.
            if (phone) {
                PhoneDock(
                    activeSection = if (closingPlace) Section.Home else section,
                    presence = homeStore.presence(),
                    visible = dockVisible,
                    showLabels = showDockLabels,
                    dockHeight = dockHeight,
                    onSelect = { target ->
                        if (target == Section.Live) {
                            // The dock's Live TV opens the Channels page, not a channel.
                            openPlace(Section.Live, fromDock = placeOpen, liveTab = "Channels")
                        } else {
                            openPlace(target, fromDock = placeOpen)
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter).graphicsLayer { alpha = reveal.value },
                )
            }

            // Phone in-app small player above Home, places and the dock.
            if (phone && miniPlayer != null && top !is Route.Player) {
                MiniPlayerOverlay(
                    state = miniPlayer,
                    topInset = 56.dp,
                    bottomInset = if (dockVisible) dockPadding + 8.dp else 16.dp,
                    onExpand = { expandedPlay ->
                        nav.open(Route.Player(expandedPlay))
                    },
                )
            }
        }
    }
}

private fun placeBackground(brand: Brand, section: Section): Color = when (section) {
    Section.Continue -> brand.tileContinue
    Section.Suggestions -> brand.tileSuggestions
    Section.Movies -> brand.tileMovies
    Section.Shows -> brand.tileShows
    Section.Saved -> brand.tileSaved
    Section.Search -> brand.tileSearch
    Section.Live, Section.Settings, Section.Home -> brand.background
}

/**
 * Phone dock: Home, Live TV, Movies, Shows, Saved, Search, each icon on a chip of its tile's
 * color, with the active chip raised and underscored by a short line.
 */
@Composable
private fun PhoneDock(
    activeSection: Section,
    presence: TilePresence,
    visible: Boolean,
    showLabels: Boolean,
    dockHeight: Dp,
    onSelect: (Section) -> Unit,
    modifier: Modifier = Modifier,
) {
    val brand = LocalBrand.current
    val context = LocalContext.current
    val reduceMotion = remember(context) { isReduceMotion(context) }
    val density = LocalDensity.current
    val hideOffsetPx = with(density) { (dockHeight + 48.dp).toPx() }
    val slide = remember { Animatable(if (visible) 0f else 1f) }
    LaunchedEffect(visible, reduceMotion) {
        val target = if (visible) 0f else 1f
        if (reduceMotion) slide.snapTo(target)
        else slide.animateTo(target, TileMotion.springSpec(0.36f))
    }

    val items = remember(presence) { dockItems(presence) }
    Row(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationY = slide.value * hideOffsetPx
                alpha = (1f - slide.value * 0.4f).coerceIn(0f, 1f)
            }
            .background(brand.background)
            .navigationBarsPadding()
            .height(dockHeight)
            .padding(horizontal = 4.dp)
            .then(if (!visible) Modifier.clearAndSetSemantics { } else Modifier)
            .testTag("phone.dock"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { s ->
            val on = s == activeSection
            val chipBg = when (s) {
                Section.Home -> brand.surfaceRaised
                Section.Live -> brand.tileLive
                Section.Movies -> brand.tileMovies
                Section.Shows -> brand.tileShows
                Section.Saved -> brand.tileSaved
                Section.Search -> brand.tileSearch
                else -> brand.surfaceRaised
            }
            val chipFg = if (s == Section.Search) brand.tileSearchText else brand.text
            val icon = when (s) {
                Section.Home -> Icons.Outlined.Home
                Section.Live -> Icons.Outlined.LiveTv
                Section.Movies -> Icons.Outlined.Movie
                Section.Shows -> Icons.Outlined.VideoLibrary
                Section.Saved -> Icons.Outlined.BookmarkBorder
                else -> Icons.Outlined.Search
            }
            val lift = remember { Animatable(if (on) 1f else 0f) }
            LaunchedEffect(on, reduceMotion) {
                val target = if (on) 1f else 0f
                if (reduceMotion) lift.snapTo(target)
                else lift.animateTo(target, TileMotion.springSpec(0.22f))
            }
            val liftYPx = with(density) { 3.dp.toPx() }

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Tab,
                        enabled = visible,
                        onClick = { onSelect(s) },
                    )
                    .semantics(mergeDescendants = true) {
                        role = Role.Tab
                        selected = on
                        contentDescription = s.label
                    }
                    .testTag("dock.${s.name.lowercase()}"),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier
                            .size(width = 46.dp, height = 32.dp)
                            .graphicsLayer {
                                val f = lift.value
                                translationY = -liftYPx * f
                                val sc = 1f + 0.12f * f
                                scaleX = sc
                                scaleY = sc
                            }
                            .clip(RoundedCornerShape(10.dp))
                            .background(chipBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(icon, contentDescription = null, tint = chipFg, modifier = Modifier.size(20.dp))
                    }
                    if (showLabels) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            s.label,
                            fontFamily = Bricolage,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = brand.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (on) {
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 2.dp)
                            .size(width = 22.dp, height = 3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(brand.focus),
                    )
                }
            }
        }
    }
}

/**
 * A screen on top of the base layer ([shown]), or one kept composed but hidden under another
 * (Favorites under a title opened from it): neither drawn, read out nor touched.
 */
@Composable
private fun ScreenOnTop(route: Route, shown: Boolean, phone: Boolean, content: @Composable () -> Unit) {
    val screenFocus = remember(route) { FocusRequester() }
    LaunchedEffect(route, shown) { if (shown) runCatching { screenFocus.requestFocus() } }
    val focusManager = LocalFocusManager.current
    val insets = if (phone && (route is Route.GuideCategories || route is Route.Favorites || route is Route.Collection)) {
        Modifier.background(LocalBrand.current.background).systemBarsPadding()
    } else {
        Modifier
    }
    Box(
        if (shown) {
            Modifier.fillMaxSize().then(insets)
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusRequester(screenFocus)
                .onFocusChanged { if (it.isFocused) runCatching { focusManager.moveFocus(FocusDirection.Enter) } }
                .focusable()
        } else {
            Modifier.fillMaxSize().then(insets).clearAndSetSemantics { }.graphicsLayer { alpha = 0f }
        },
    ) { CompositionLocalProvider(LocalCovered provides !shown, content = content) }
}

/** Runs [block], handing a failure to the screen's error state and a lost sign-in to the app. */
suspend fun <T> Nav.load(block: suspend () -> T): Result<T> =
    runCatching { block() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; onError(it) }
