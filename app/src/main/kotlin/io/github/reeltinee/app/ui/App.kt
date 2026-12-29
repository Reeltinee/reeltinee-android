package io.github.reeltinee.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Tab
import androidx.tv.material3.TabDefaults
import androidx.tv.material3.TabRow
import androidx.tv.material3.TabRowDefaults
import androidx.tv.material3.Text
import io.github.reeltinee.app.Phase
import io.github.reeltinee.app.Session
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.ClientError
import androidx.compose.ui.input.pointer.pointerInput
import io.github.reeltinee.app.api.Programme
import io.github.reeltinee.app.ui.screens.DetailScreen
import io.github.reeltinee.app.ui.screens.GuideCategoriesScreen
import io.github.reeltinee.app.ui.screens.GuideCategoryEditor
import io.github.reeltinee.app.ui.screens.LocalGuideCategories
import io.github.reeltinee.app.ui.screens.HomeScreen
import io.github.reeltinee.app.ui.screens.CollectionScreen
import io.github.reeltinee.app.ui.screens.FavoritesScreen
import io.github.reeltinee.app.ui.screens.MoviesTab
import io.github.reeltinee.app.ui.screens.ShowsTab
import io.github.reeltinee.app.ui.screens.LiveScreen
import io.github.reeltinee.app.ui.screens.PairScreen
import io.github.reeltinee.app.ui.screens.PeopleSteps
import io.github.reeltinee.app.ui.screens.PhonePersonButton
import io.github.reeltinee.app.ui.screens.SwitchPersonButton
import io.github.reeltinee.app.ui.screens.WhoIsWatching
import io.github.reeltinee.app.ui.screens.PlayerScreen
import io.github.reeltinee.app.ui.screens.SearchScreen
import io.github.reeltinee.app.ui.screens.ServerScreen
import io.github.reeltinee.app.ui.screens.SettingsScreen
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch

/** What plays: a channel live (with the guide's channels to zap through), a past program, or a title. */
sealed interface Play {
    /** [fromPreview]: the channels screen's preview player goes fullscreen as it is (LivePreview). */
    data class Live(val channel: Channel, val lineup: List<Channel>, val fromPreview: Boolean = false) : Play
    data class Catchup(val channel: Channel, val programme: Programme) : Play
    data class Title(
        val ref: String,
        val title: String,
        val subtitle: String?,
        val startMs: Long,
        val image: String? = null,
        val episode: Boolean = false,
        val attribution: String? = null,
    ) : Play
}

sealed interface Route {
    data class Detail(val ref: String) : Route
    data class Player(val play: Play) : Route
    /** The guide categories editor, from Settings or the guide. */
    data object GuideCategories : Route
    /** Every favorite film and show (Home's See all), on [kind]'s chip ("movie", "series"; null: films first). */
    data class Favorites(val kind: String?) : Route
    /** A collection's page with its hero band (Home's Collections row). */
    data class Collection(val ref: String, val name: String) : Route
}

/** What a screen may do beyond itself. */
class Nav(
    val open: (Route) -> Unit,
    val back: () -> Unit,
    /** A call answered "signed out". */
    val onError: (Throwable) -> Unit,
)

val LocalNav = androidx.compose.runtime.staticCompositionLocalOf<Nav> { error("no nav") }

/** Counts returns to the tabs from a screen on top, for screens that reload then. */
val LocalReturns = androidx.compose.runtime.compositionLocalOf { 0 }

/** Whether the server has the sports view (1.17.0): an older one answers 404 and Sports stays hidden. */
val LocalSportsAvailable = androidx.compose.runtime.compositionLocalOf { false }

/**
 * A Kids profile is watching: Record, Keep and problem reports are hidden (client-api.md; the
 * server refuses them anyway). Kids see the same screens otherwise.
 */
val LocalPermissions = androidx.compose.runtime.compositionLocalOf<io.github.reeltinee.app.api.Permissions?> { null }
val LocalKids = androidx.compose.runtime.compositionLocalOf { false }

/** A screen (a detail, the player) covers the tabs: what refreshes on its own waits until it closes. */
val LocalCovered = androidx.compose.runtime.compositionLocalOf { false }

/**
 * The app's places, as Apple TV has them since the top bar modeled on Fjord:
 * Home, Live TV, Movies and Shows in the bar's pill (a phone's tabs),
 * then Search and Settings on their own at the right (a phone's header). Sports and Recordings are
 * parts of Live TV.
 */
enum class Section(val label: String) { Home("Home"), Live("Live TV"), Movies("Movies"), Shows("Shows"), Search("Search"), Settings("Settings") }

/** The pill's places (a phone's tabs). */
internal val PILL: List<Section> = listOf(Section.Home, Section.Live, Section.Movies, Section.Shows)

/**
 * The place a stored section name opens, and the Live TV part it asks for: the old Library tab is
 * Movies, the old Sports tab Live TV with Sports open; anything unknown is Home.
 */
internal fun sectionFor(name: String?): Pair<Section, String?> = when (name) {
    "Library" -> Section.Movies to null
    "Sports" -> Section.Live to "Sports"
    else -> (Section.entries.firstOrNull { it.name == name } ?: Section.Home) to null
}

@Composable
fun ReeltineeApp(session: Session) {
    val brand = LocalBrand.current
    Box(Modifier.fillMaxSize().background(brand.background)) {
        when (session.phase) {
            Phase.NoServer -> ServerScreen(session)
            Phase.SignedOut -> ProvideServices(session.client) { PairScreen(session) }
            // Nobody's Home loads behind "Who's watching?"; each person's screens start afresh.
            Phase.SignedIn -> if (session.picker != null) WhoIsWatching(session)
            else androidx.compose.runtime.key(session.current?.key) { ProvideServices(session.client) { SignedIn(session) } }
        }
    }
    if (session.phase == Phase.SignedIn) PeopleSteps(session)
    // A TV sign-in waits behind "Who's watching?" and its PIN: approving signs the TV in as the
    // session's person, who hasn't been let in yet.
    if (LocalPhone.current && !approvalWaits(session.phase, session.picker, session.step)) {
        session.pendingPair?.let { link ->
            androidx.compose.runtime.key(link) { PairApprovalDialog(session, link) }
        }
    }
    LaunchedEffect(session.server) { session.checkServer() }
}

@Composable
private fun SignedIn(session: Session) {
    val routes = remember { mutableStateListOf<Route>() }
    val returns = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    // The open place by name; an old name (Library, Sports) lands where that place moved.
    var sectionName by rememberSaveable { androidx.compose.runtime.mutableStateOf(Section.Home.name) }
    val (section, oldRequest) = sectionFor(sectionName)
    // A Live TV part asked for from outside (the old Sports address), handed to Live TV once.
    var liveRequest by remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    LaunchedEffect(oldRequest) { if (oldRequest != null) { liveRequest = oldRequest; sectionName = section.name } }
    val activity = androidx.activity.compose.LocalActivity.current
    val nav = remember {
        Nav(
            open = { routes.add(it) },
            back = {
                if (routes.isNotEmpty()) routes.removeAt(routes.lastIndex)
                // Back on the tabs: what's on them (Continue watching) may have moved.
                if (routes.isEmpty()) returns.intValue++
            },
            onError = { if (it is ClientError.SignedOut) session.lostSession() },
        )
    }
    val phone = LocalPhone.current
    // Whether the server has the sports view: a 404 from an older server hides Sports everywhere.
    var sports by remember(session.client) { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(session.client, returns.intValue) {
        if (!sports) sports = runCatching { session.client.sports(live = true) != null }.getOrDefault(false)
    }
    // Settings on a Kids profile: a grown-up's PIN first (KidsLock), then it opens.
    val open: (Section) -> Unit = { if (it != Section.Settings || session.mayOpenSettings()) sectionName = it.name }
    LaunchedEffect(session.pendingSettings) {
        if (session.pendingSettings) { session.pendingSettings = false; sectionName = Section.Settings.name }
    }
    // Leaving Settings locks it again; Settings restored on a Kids profile without the PIN shows Home.
    var wasSettings by remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(section) {
        if (wasSettings && section != Section.Settings) session.leftSettings()
        wasSettings = section == Section.Settings
    }
    LaunchedEffect(section, session.locked, session.settingsUnlocked, session.pendingSettings) {
        if (section == Section.Settings && session.locked && !session.settingsUnlocked && !session.pendingSettings) sectionName = Section.Home.name
    }
    val tabFocus = remember { FocusRequester() }
    // Down from any tab lands in that tab's screen, on its first control (Live TV: Guide | Recordings),
    // wherever that control sits under the bar.
    val contentFocus = remember { FocusRequester() }
    var tabsFocused by remember { androidx.compose.runtime.mutableStateOf(false) }

    // The Home tab's badge: asked when the app comes to the foreground, then every few minutes while it's open.
    val client = LocalServices.current.client
    val notices = remember(client) { ReadyNotices(client) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(notices, lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                notices.refresh()
                if (!notices.supported) break
                kotlinx.coroutines.delay(ReadyNotices.REFRESH_MS)
            }
        }
    }
    val badge = homeBadge(notices.unseen, homeIsOpen = section == Section.Home)

    // Google TV's Continue watching row opens the player where the viewer stopped.
    LaunchedEffect(session.pendingPlay) {
        session.pendingPlay?.let { routes.clear(); routes.add(Route.Player(it)); session.pendingPlay = null }
    }

    // The guide categories editor's state lives as long as the sign-in, so a save lands after the editor closes.
    val sessionScope = rememberCoroutineScope()
    val guideCategories = remember(client) {
        GuideCategoryEditor(
            sessionScope,
            loadPrefs = { client.preferences() },
            loadAll = { client.allChannelCategories() },
            save = { client.setGuideCategories(it) },
            onError = { nav.onError(it) },
        )
    }

    // Live TV's channels screen: its lists, and the one preview player the fullscreen player borrows.
    val context = androidx.compose.ui.platform.LocalContext.current
    val liveTv = remember(client) {
        io.github.reeltinee.app.ui.screens.LiveTv(
            sessionScope,
            loadCategories = { client.channelCategories() },
            loadHome = { client.home() },
            loadGuide = { from, to, category, cursor -> client.guide(from, to, category, cursor, io.github.reeltinee.app.ui.screens.GuidePaging.PAGE) },
            onError = { nav.onError(it) },
        )
    }
    val livePreview = remember(client) {
        io.github.reeltinee.app.ui.screens.LivePreview {
            io.github.reeltinee.app.playback.PlayerController(context, client, session.profile, session.scope, nav.onError, owner = { session.current?.key })
        }
    }
    androidx.compose.runtime.DisposableEffect(livePreview) { onDispose { livePreview.release() } }
    val liveTvPrefs = remember { io.github.reeltinee.app.ui.screens.LiveTvPrefs(context) }
    // Warming a likely play up (a title page open a moment, a Continue Watching card pointed at).
    val titleWarmup = remember(client) {
        TitleWarmup(
            io.github.reeltinee.app.playback.PlayWarmup(
                session.server, send = { client.preparePlay(it) },
                allowed = { io.github.reeltinee.app.playback.WarmupGate.allowed(context) },
            ),
        ) { session.profile }
    }

    androidx.compose.runtime.CompositionLocalProvider(
        LocalNav provides nav, LocalReturns provides returns.intValue, LocalKids provides (session.current?.kids == true), LocalPermissions provides session.permissions, LocalGuideCategories provides guideCategories, LocalSportsAvailable provides sports, LocalReadyNotices provides notices,
        io.github.reeltinee.app.ui.screens.LocalLiveTv provides liveTv,
        io.github.reeltinee.app.ui.screens.LocalLivePreview provides livePreview,
        io.github.reeltinee.app.ui.screens.LocalLiveTvPrefs provides liveTvPrefs,
        LocalTitleWarmup provides titleWarmup,
    ) {
        val top = routes.lastOrNull()
        // Registered before the screens, so a screen's own Back (the player's overlay) comes first.
        // Google TV's Back: a screen on top closes; in a tab, focus goes back up to the tabs;
        // on the tabs, back to Home; on Home's tab, the app goes to the background.
        BackHandler(enabled = top == null) {
            when {
                // A phone: Back goes to Home, then leaves.
                phone && section != Section.Home -> open(Section.Home)
                phone -> activity?.moveTaskToBack(true)
                !tabsFocused -> runCatching { tabFocus.requestFocus() }
                section != Section.Home -> open(Section.Home)
                else -> activity?.moveTaskToBack(true)
            }
        }
        BackHandler(enabled = top != null) { nav.back() }
        // Closing the last screen on top gives focus back to the card or program it was opened
        // from, not the first tab; the content keeps that place (focusRestorer).
        var covering by remember { androidx.compose.runtime.mutableStateOf(false) }
        LaunchedEffect(top == null) {
            if (top == null && covering) { withFrameNanos { }; runCatching { contentFocus.requestFocus() } }
            covering = top != null
        }
        // The tabs stay composed under a detail or the player, so focus and scroll come back as they were.
        Box(Modifier.fillMaxSize()) {
            // Under a screen on top, the tabs keep their state but are neither drawn nor read out (TalkBack).
            val covered = if (top != null) Modifier.clearAndSetSemantics { }.graphicsLayer { alpha = 0f } else Modifier
            androidx.compose.runtime.CompositionLocalProvider(LocalCovered provides (top != null)) {
            Column(Modifier.fillMaxSize().then(covered)) {
                // A phone: the brand at the top, the tabs at the bottom under a thumb.
                if (phone) PhoneHeader(session, section, open)
                else TopBar(session, section, open, tabFocus, contentFocus, onFocusChanged = { tabsFocused = it }, badge = badge, unseen = notices.unseen)
                Box(Modifier.fillMaxWidth().weight(1f).focusRequester(contentFocus).focusRestorer().focusGroup()) {
                    when (section) {
                        Section.Home -> HomeScreen()
                        Section.Live -> LiveScreen(liveRequest) { liveRequest = null }
                        Section.Movies -> MoviesTab()
                        Section.Shows -> ShowsTab()
                        Section.Search -> SearchScreen()
                        Section.Settings -> if (!session.locked || session.settingsUnlocked) SettingsScreen(session)
                    }
                }
                if (phone) BottomBar(section, open, badge = badge, unseen = notices.unseen)
            }
            }
            // Favorites stays composed, hidden, under a title opened from it, as the tabs do, so Back
            // finds the grid where it was (its scroll and the card it opened), not built afresh.
            val favorites = routes.lastOrNull { it is Route.Favorites } as Route.Favorites?
            if (favorites != null) {
                val shown = top is Route.Favorites
                ScreenOnTop(favorites, shown, phone) {
                    androidx.compose.runtime.key(favorites) { FavoritesScreen(favorites.kind, covered = !shown) }
                }
            }
            if (top != null && top !is Route.Favorites) {
                ScreenOnTop(top, shown = true, phone) {
                    when (top) {
                        is Route.Detail -> androidx.compose.runtime.key(top) { DetailScreen(top.ref) }
                        is Route.Player -> androidx.compose.runtime.key(top) { PlayerScreen(top.play, session) }
                        Route.GuideCategories -> GuideCategoriesScreen()
                        is Route.Favorites -> {}
                        is Route.Collection -> androidx.compose.runtime.key(top) { CollectionScreen(top.ref, top.name) }
                    }
                }
            }
        }
    }
}

/**
 * A screen on top of the tabs ([shown]), or one kept composed but hidden under another (Favorites
 * under a title opened from it): neither drawn, read out nor touched.
 */
@Composable
private fun ScreenOnTop(route: Route, shown: Boolean, phone: Boolean, content: @Composable () -> Unit) {
    // A screen on top keeps the remote to itself: focus never wanders to the tabs under it.
    // Focus moves here at once, so the remote never acts on the hidden tabs while it loads.
    val screenFocus = remember(route) { FocusRequester() }
    LaunchedEffect(route, shown) { if (shown) runCatching { screenFocus.requestFocus() } }
    // The box itself never keeps focus: holding it, no key reached the screen inside and
    // D-pad moves were all canceled, so the remote went dead on a real TV box.
    // Focus that lands on it goes on into the screen (a kept screen's focusRestorer: the card it opened).
    val focusManager = LocalFocusManager.current
    // A phone's detail page keeps clear of the status and navigation bars; the player takes the whole screen.
    val insets = if (phone && (route is Route.Detail || route is Route.GuideCategories || route is Route.Favorites || route is Route.Collection)) Modifier.background(LocalBrand.current.background).systemBarsPadding() else Modifier
    // It takes every touch too: the tabs under it are only transparent, so a tap on an empty
    // part of the screen on top would otherwise reach a hidden card or the bottom bar.
    Box(
        if (shown) {
            Modifier.fillMaxSize().then(insets).pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                .focusProperties { onExit = { cancelFocusChange() } }.focusRequester(screenFocus)
                .onFocusChanged { if (it.isFocused) runCatching { focusManager.moveFocus(FocusDirection.Enter) } }
                .focusable()
        } else {
            Modifier.fillMaxSize().then(insets).clearAndSetSemantics { }.graphicsLayer { alpha = 0f }
        },
    ) { content() }
}

@Composable
private fun TopBar(
    session: Session, section: Section, open: (Section) -> Unit, tabFocus: FocusRequester, contentFocus: FocusRequester, onFocusChanged: (Boolean) -> Unit,
    badge: String? = null, unseen: Int = 0,
) {
    val brand = LocalBrand.current
    val tab = PILL.indexOf(section)
    // The pill's tab with the remote's focus: the pill follows it while the row has focus.
    var focusedTab by remember { mutableIntStateOf(tab.coerceAtLeast(0)) }
    Row(
        Modifier.fillMaxWidth().padding(start = Gutter, end = Gutter, top = 20.dp, bottom = 4.dp).onFocusChanged { onFocusChanged(it.hasFocus) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(brand.wordmark), contentDescription = "Reeltinee", modifier = Modifier.height(30.dp))
        Spacer(Modifier.width(28.dp))
        TabRow(
            selectedTabIndex = tab.coerceAtLeast(0),
            modifier = Modifier.focusRequester(tabFocus).focusRestorer().testTag("topbar.pill"),
            indicator = { positions, focused ->
                // Search or Settings open: no pill under the tabs until the remote is on them.
                if (focused || tab >= 0) {
                    TabRowDefaults.PillIndicator(
                        currentTabPosition = positions[pillTab(tab.coerceAtLeast(0), focusedTab, focused).coerceIn(positions.indices)],
                        doesTabRowHaveFocus = focused,
                        activeColor = brand.focus,
                        inactiveColor = brand.surfaceRaised,
                    )
                }
            },
        ) {
            PILL.forEachIndexed { i, t ->
                Tab(
                    selected = i == tab,
                    // Each tab, not the row: a focus search starts from the focused tab.
                    modifier = Modifier.focusProperties { down = contentFocus }.onFocusChanged { if (it.isFocused) focusedTab = i },
                    // A tab opens on OK, not on focus, so passing along the bar reloads nothing.
                    onFocus = {},
                    onClick = { open(t) },
                    colors = TabDefaults.pillIndicatorTabColors(
                        contentColor = brand.textMuted,
                        selectedContentColor = brand.text,
                        focusedContentColor = brand.background,
                        focusedSelectedContentColor = brand.background,
                    ),
                ) {
                    // Words only: the four fit with room for Search, who's watching and Settings.
                    if (t == Section.Home && badge != null) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 6.dp).clearAndSetSemantics { contentDescription = homeTabDescription(unseen) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(t.label, style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.width(6.dp))
                            CountBadge(badge)
                        }
                    } else {
                        Text(t.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        // On their own at the right: Search, who's watching, Settings. They open on OK, not on focus.
        BarButton("Search", section == Section.Search, Modifier.focusProperties { down = contentFocus }) { open(Section.Search) }
        Spacer(Modifier.width(12.dp))
        SwitchPersonButton(session, Modifier.focusProperties { down = contentFocus }.testTag("topbar.person"))
        Spacer(Modifier.width(12.dp))
        BarButton("Settings", section == Section.Settings, Modifier.focusProperties { down = contentFocus }) { open(Section.Settings) }
    }
    // The tabs are laid out a frame or so after the bar (TabRow composes them as it measures),
    // and until then the buttons at the right are the bar's only focusables, so the window's first
    // focus lands there. Ask again each frame until the tabs take it.
    LaunchedEffect(Unit) {
        repeat(10) {
            if (runCatching { tabFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            withFrameNanos { }
        }
    }
}

/** Search or Settings at the right of the TV's bar: a round icon button, filled while its place is open. */
@Composable
private fun BarButton(label: String, open: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val brand = LocalBrand.current
    var focused by remember { androidx.compose.runtime.mutableStateOf(false) }
    Box(
        modifier.size(44.dp).clip(RoundedCornerShape(50)).background(if (focused) brand.focus else if (open) brand.surfaceRaised else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label; selected = open }.testTag("topbar.$label"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (label == "Search") Icons.Outlined.Search else Icons.Outlined.Settings, contentDescription = null,
            tint = if (focused) brand.background else if (open) brand.text else brand.textMuted, modifier = Modifier.size(22.dp),
        )
    }
}

/** A phone's header: the wordmark below the status bar, then search, the person watching and Settings. */
@Composable
private fun PhoneHeader(session: Session, section: Section, open: (Section) -> Unit) {
    val brand = LocalBrand.current
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = Gutter, end = Gutter, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(brand.wordmark), contentDescription = "Reeltinee", modifier = Modifier.height(26.dp))
        Spacer(Modifier.weight(1f))
        for (s in listOf(Section.Search, Section.Settings)) {
            if (s == Section.Settings) { PhonePersonButton(session); Spacer(Modifier.width(12.dp)) }
            val on = section == s
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(50)).background(if (on) brand.surfaceRaised else Color.Transparent).tap { open(s) }
                    .semantics { contentDescription = s.label; role = Role.Button; selected = on },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (s == Section.Search) Icons.Outlined.Search else Icons.Outlined.Settings, contentDescription = null, tint = if (on) brand.text else brand.textMuted, modifier = Modifier.size(22.dp))
            }
            if (s == Section.Search) Spacer(Modifier.width(12.dp))
        }
    }
}

/** A phone's tabs: the pill's four places, along the bottom under a thumb. */
@Composable
private fun BottomBar(section: Section, open: (Section) -> Unit, badge: String? = null, unseen: Int = 0) {
    val brand = LocalBrand.current
    Row(
        Modifier.fillMaxWidth().background(brand.surface).navigationBarsPadding().height(64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PILL.forEach { s ->
            val on = s == section
            val icon = when (s) {
                Section.Home -> Icons.Outlined.Home
                Section.Live -> Icons.Outlined.LiveTv
                Section.Movies -> Icons.Outlined.Movie
                else -> Icons.Outlined.VideoLibrary
            }
            // The Home tab with a badge reads "Home, 2 new for you" instead of its label and count.
            val badged = s == Section.Home && badge != null
            Column(
                Modifier.weight(1f).fillMaxHeight().tap { open(s) }
                    .semantics(mergeDescendants = true) {
                        role = Role.Tab; selected = on
                        if (badged) contentDescription = homeTabDescription(unseen)
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val inner = if (badged) Modifier.clearAndSetSemantics { } else Modifier
                Box(inner) {
                    Box(
                        Modifier.clip(RoundedCornerShape(16.dp)).background(if (on) brand.surfaceRaised else Color.Transparent).padding(horizontal = 18.dp, vertical = 4.dp),
                    ) { Icon(icon, contentDescription = null, tint = if (on) brand.text else brand.textMuted, modifier = Modifier.size(22.dp)) }
                    if (badged) badge?.let { CountBadge(it, Modifier.align(Alignment.TopEnd)) }
                }
                Spacer(Modifier.height(2.dp))
                Text(s.label, style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp), color = if (on) brand.text else brand.textMuted, maxLines = 1, modifier = inner)
            }
        }
    }
}

/** A small count on a tab ("3", "9+"): what's new for the person there. */
@Composable
private fun CountBadge(text: String, modifier: Modifier = Modifier) {
    val brand = LocalBrand.current
    Box(
        modifier.height(18.dp).clip(RoundedCornerShape(9.dp)).background(brand.action).padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp), color = brand.actionText, maxLines = 1)
    }
}

/**
 * Where the top bar's pill sits. While the row has focus it's under the
 * focused tab, the only one whose label is drawn for the pill (dark text on
 * brand.focus). Otherwise it's under the open tab. With the pill under the
 * open tab while focus moved on, the focused label was dark on no pill and
 * the open one cream on cream: both vanished.
 */
internal fun pillTab(selected: Int, focused: Int, rowHasFocus: Boolean): Int = if (rowHasFocus) focused else selected

/** Runs [block], handing a failure to the screen's error state and a lost sign-in to the app. */
suspend fun <T> Nav.load(block: suspend () -> T): Result<T> =
    runCatching { block() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; onError(it) }

