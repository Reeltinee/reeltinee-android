package io.github.reeltinee.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.focus.onFocusChanged
import io.github.reeltinee.app.ui.ArtSize
import io.github.reeltinee.app.ui.Caption
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.tv.material3.Icon
import io.github.reeltinee.app.ui.ChoiceButton
import io.github.reeltinee.app.ui.ChoiceDialog
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.LocalReadyNotices
import io.github.reeltinee.app.ui.tap
import io.github.reeltinee.app.ui.WideShape
import io.github.reeltinee.app.ui.cardBorder
import io.github.reeltinee.app.ui.cardGlow
import io.github.reeltinee.app.ui.cardScale
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.scheduledBy
import io.github.reeltinee.app.api.HomeRowPref
import io.github.reeltinee.app.api.HomeRows
import io.github.reeltinee.app.api.LibraryCollection
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.LibraryLanding
import io.github.reeltinee.app.api.Me
import io.github.reeltinee.app.api.NowNext
import io.github.reeltinee.app.api.SportsGame
import io.github.reeltinee.app.api.SportsView
import io.github.reeltinee.app.ui.LocalCovered
import io.github.reeltinee.app.ui.Centered
import io.github.reeltinee.app.ui.Format
import io.github.reeltinee.app.ui.Gutter
import io.github.reeltinee.app.ui.Portrait
import io.github.reeltinee.app.ui.sideRoom
import io.github.reeltinee.app.ui.LiveBadge
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalReturns
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.Play
import io.github.reeltinee.app.ui.PosterCard
import io.github.reeltinee.app.ui.ProgressLine
import io.github.reeltinee.app.ui.RemoteImage
import io.github.reeltinee.app.ui.Route
import io.github.reeltinee.app.ui.Shelf
import io.github.reeltinee.app.ui.WideCard
import io.github.reeltinee.app.ui.load
import io.github.reeltinee.app.ui.screens.HomeModel.Card
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.Instant

/** What the top of Home tells about the focused card. Its picture is 16:9 art only, never a poster. */
@Immutable
private data class Lead(
    val label: String,
    val live: Boolean,
    val title: String,
    val meta: String?,
    val image: String?,
    val progress: Float?,
    val story: String? = null,
    /** [image] may be a poster: show it only if it measures landscape. */
    val imageLandscapeOnly: Boolean = false,
)

/**
 * Home: Continue Watching, whose focused card fills the top of the screen with its art and
 * story, then (on a server that lists them) Recent channels, Favorite channels as logo tiles,
 * Trending movies and Trending shows (owner, 2026-12-10), then Ready for you (what the person waited for, when there is any), Unfinished series (then Start a series), Your channels, Favorites, Top rated you
 * haven't seen, New films and New episodes (owner, 2026-12-01). Up and Down move
 * between rows; Left and Right stay in a row.
 */
@Composable
fun HomeScreen() {
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val returns = LocalReturns.current
    var home by remember { mutableStateOf<HomeRows?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    // The person's own row order (null: an older server, or not asked yet), set together with home.
    var rowPrefs by remember { mutableStateOf<List<HomeRowPref>?>(null) }
    var nn by remember { mutableStateOf<Map<String, NowNext>>(emptyMap()) }
    // Games on now (server 1.17.0): live games on the person's channels; null from an older server.
    var games by remember { mutableStateOf<SportsView?>(null) }
    // The library's landing (Featured lists and Collections, server PR 514); null until it answers or from a server without it.
    var landing by remember { mutableStateOf<LibraryLanding?>(null) }
    // Hidden until the preferences say otherwise, and kept hidden when they can't be read (no spoilers).
    var hideScores by remember { mutableStateOf(true) }
    // Games revealed by a long press while Home is up; never saved.
    var revealed by remember { mutableStateOf<Set<String>>(emptySet()) }
    val covered = LocalCovered.current
    // The clock the live cards draw from: their airtime bars move, and a program that ends leaves.
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = Instant.now() } }
    // Backdrops and stories of titles, asked once each.
    val details = remember { mutableStateMapOf<String, Pair<String?, String?>>() }
    val notices = LocalReadyNotices.current
    val scope = rememberCoroutineScope()
    // Ready for you notices dismissed here: their cards leave at once, before the server answers.
    val dismissals = remember(client) { ReadyDismissals(scope) { id -> nav.load { client.dismissNotice(id) }.getOrThrow() } }
    val dismissed = dismissals.dismissed
    // A dismiss the server didn't take: said under Home's rows for a few seconds.
    val dismissError = dismissals.error
    LaunchedEffect(dismissError) { if (dismissError != null) { kotlinx.coroutines.delay(5_000); dismissals.error = null } }
    // A Ready for you card the remote's long press asked to dismiss (TV).
    var askDismiss by remember { mutableStateOf<LibraryItem?>(null) }
    // Who's watching, asked with Home: the library notice and the first run read it.
    var me by remember { mutableStateOf<Me?>(null) }
    // The first run, once offered; it stays until it closes itself (saving changes the preferences under it).
    var firstRun by remember { mutableStateOf<FirstRunState?>(null) }
    var firstRunOffered by remember { mutableStateOf(false) }
    // Bumped to load Home again (after the first run).
    var reloads by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val phone = LocalPhone.current
    // Bumped to put the remote back on Home's first card (after a dialog).
    var refocus by remember { androidx.compose.runtime.mutableIntStateOf(0) }

    // The shown rows, in order. A failed preferences read leaves the default order (Home still loads).
    val shown = remember(rowPrefs) { HomeRowOrder.visible(rowPrefs) }
    LaunchedEffect(client, returns, reloads) {
        coroutineScope {
            val prefs = async { try { client.preferences() } catch (e: CancellationException) { throw e } catch (_: Exception) { null } }
            val who = async { try { client.me() } catch (e: CancellationException) { throw e } catch (_: Exception) { null } }
            val loaded = nav.load { client.home() }
            val p = prefs.await()
            rowPrefs = p?.homeRows
            hideScores = p?.sportsHideScores ?: hideScores
            me = who.await() ?: me
            loaded
                .onSuccess { home = it; message = null }
                .onFailure { message = it.message ?: "Couldn't reach your server." }
            val got = loaded.getOrNull()
            if (!firstRunOffered && got != null && p != null && FirstRunModel.wants(p, me, FirstRunModel.favoriteChannels(got))) {
                firstRunOffered = true
                firstRun = FirstRunState(client.firstRunApi(), p)
            }
        }
        // Home is on screen with its rows: what's ready is seen, and the tab's badge clears.
        if (home != null) notices?.markSeen()
    }
    // What's on the channels Home shows, asked again just after a program ends.
    LaunchedEffect(client, home, shown) {
        val h = home ?: return@LaunchedEffect
        // Only what a shown row needs: Continue Watching's live cards, the channel rows; each channel
        // once, though several rows may show it.
        val refs = ((if (HomeRowOrder.CONTINUE_WATCHING in shown) HomeModel.liveRefs(h) else emptyList()) +
            (if (HomeRowOrder.RECENT_CHANNELS in shown) HomeModel.recentChannelRefs(h) else emptyList()) +
            (if (HomeRowOrder.FAVORITE_CHANNELS in shown) HomeModel.favoriteChannelRefs(h) else emptyList()) +
            (if (HomeRowOrder.YOUR_CHANNELS in shown) HomeModel.yourChannelRefs(h, HomeModel.channelsTaken(h, shown)) else emptyList())).distinct()
        if (refs.isEmpty()) return@LaunchedEffect
        // Six asks at a time, so a long channel list doesn't flood the server.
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
            now = Instant.now()
            delay(HomeModel.refreshInMs(nn.values, now, failed = got.size < refs.size))
        }
    }

    // Featured lists and Collections come from the library's landing, asked only while one of them shows.
    LaunchedEffect(client, returns, reloads, shown) {
        if (HomeRowOrder.FEATURED_LISTS !in shown && HomeRowOrder.COLLECTIONS !in shown) return@LaunchedEffect
        landing = try { client.landing(null) } catch (e: CancellationException) { throw e } catch (_: Exception) { landing }
    }

    // The live games, every 30 s while some are on (2 minutes otherwise), not while the player covers Home.
    LaunchedEffect(client, shown, covered, returns) {
        if (HomeRowOrder.SPORTS_NOW !in shown || covered) return@LaunchedEffect
        while (true) {
            games = try { client.sports(live = true) } catch (e: CancellationException) { throw e } catch (_: Exception) { games }
            delay(SportsModel.refreshMs(games))
        }
    }
    // Games on now's logos at the card's badge size, as the games come (Sports.kt TeamBadge).
    val logoContext = androidx.compose.ui.platform.LocalContext.current
    val logoServices = LocalServices.current
    val logoDensity = androidx.compose.ui.platform.LocalDensity.current.density
    LaunchedEffect(games) {
        val g = games?.games ?: return@LaunchedEffect
        val px = listOf((26 * logoDensity).toInt())
        io.github.reeltinee.app.ui.prefetchSquare(logoContext, logoServices, SportsModel.logoPaths(g, px).map { it to SportsModel.logoSize(it) })
    }

    val h = home
    if (h == null) {
        Centered(message ?: "Loading…")
        return
    }
    firstRun?.let { st ->
        FirstRunDialog(st, onClosed = {
            firstRun = null
            reloads++
            if (!phone) refocus++
        })
    }
    val notice = remember(me) { FirstRunModel.notice(me) }
    // A hidden row is left empty, so nothing is built or asked for it.
    fun on(id: String) = id in shown
    val cont = remember(h, nn, now, shown) { if (on(HomeRowOrder.CONTINUE_WATCHING)) HomeModel.continueCards(h, nn, now) else emptyList() }
    // Owner, 2026-12-01: the next episodes, then series to start, so the row is never empty while the library has series.
    val seriesRow: List<SeriesRowCard> = remember(h, shown) {
        if (on(HomeRowOrder.UNFINISHED_SERIES)) HomeModel.unfinishedSeries(h).map { SeriesCard(it) } + HomeModel.startSeries(h).map { StartCard(it) } else emptyList()
    }
    val yours = remember(h, nn, now, shown) {
        if (on(HomeRowOrder.YOUR_CHANNELS)) HomeModel.yourChannels(h, nn, now, HomeModel.channelsTaken(h, shown)) else emptyList()
    }
    // The channel and trending rows (server PR 467): live now, the favorites as logo tiles, the sources' trending shelves.
    val recentChannels = remember(h, nn, now, shown) { if (on(HomeRowOrder.RECENT_CHANNELS)) HomeModel.liveCards(HomeModel.recentChannelRefs(h), nn, now) else emptyList() }
    val favoriteChannels = remember(h, nn, now, shown) { if (on(HomeRowOrder.FAVORITE_CHANNELS)) HomeModel.liveCards(HomeModel.favoriteChannelRefs(h), nn, now) else emptyList() }
    val trendingMovies = remember(h, shown) { if (on(HomeRowOrder.TRENDING_MOVIES)) HomeModel.trending(h, "movie") else emptyList() }
    val trendingShows = remember(h, shown) { if (on(HomeRowOrder.TRENDING_SHOWS)) HomeModel.trending(h, "series") else emptyList() }
    // About eight favorites, then a See all tile that opens every one (owner, 2026-12-11, reeltinee-ios issue 212).
    val favorites: List<Any> = remember(h, shown) {
        if (!on(HomeRowOrder.FAVORITES)) emptyList()
        else FavoritesModel.homeRow(HomeModel.favoriteTitles(h)).let { (items, more) -> if (more) items + SeeAll else items }
    }
    val featured = remember(landing, shown) { if (on(HomeRowOrder.FEATURED_LISTS)) FavoritesModel.featuredLists(landing) else emptyList() }
    val collections = remember(landing, shown) { if (on(HomeRowOrder.COLLECTIONS)) FavoritesModel.collections(landing) else emptyList() }
    val topRated = remember(h, shown) { if (on(HomeRowOrder.TOP_RATED)) HomeModel.topRatedUnseen(h) else emptyList() }
    val newFilms = remember(h, shown) { if (on(HomeRowOrder.NEW_FILMS)) HomeModel.newFilms(h) else emptyList() }
    val newEpisodes = remember(h, shown) { if (on(HomeRowOrder.NEW_EPISODES)) HomeModel.newEpisodes(h) else emptyList() }
    val because = remember(h, shown) { if (on(HomeRowOrder.BECAUSE_YOU_WATCHED)) HomeModel.becauseRows(h) else emptyList() }
    val pick = remember(h, shown) { if (on(HomeRowOrder.TODAYS_PICK)) HomeModel.todaysPick(h) else null }
    val sportsNow = remember(games, shown) { if (on(HomeRowOrder.SPORTS_NOW)) games?.games.orEmpty().filter { it.live && it.channels.isNotEmpty() } else emptyList() }
    val ready = remember(h, shown, dismissed) { if (on(HomeRowOrder.READY_FOR_YOU)) HomeModel.readyForYou(h, dismissed) else emptyList() }
    if (shown.isEmpty()) {
        NoticeAbove(notice) { Centered("You've hidden every row on Home. Show them again in Settings.") }
        return
    }
    if (ready.isEmpty() && cont.isEmpty() && seriesRow.isEmpty() && yours.isEmpty() && favorites.isEmpty() && topRated.isEmpty() &&
        newFilms.isEmpty() && newEpisodes.isEmpty() && because.isEmpty() && sportsNow.isEmpty() && pick == null &&
        recentChannels.isEmpty() && favoriteChannels.isEmpty() && trendingMovies.isEmpty() && trendingShows.isEmpty() &&
        featured.isEmpty() && collections.isEmpty()
    ) {
        NoticeAbove(notice) { Centered("Nothing here yet. Your server's films, shows and channels will show up here.") }
        return
    }
    // Every live card on Home, for channel up and down in the player.
    val lineup = remember(cont, yours, recentChannels, favoriteChannels) {
        (cont.filterIsInstance<Card.Live>() + recentChannels + favoriteChannels + yours).map { it.channel }.distinctBy { it.ref }
    }

    // Titles' backdrops for the 16:9 cards and the lead: Continue Watching and Unfinished series.
    LaunchedEffect(h, shown) {
        val refs = cont.mapNotNull { (it as? Card.Resume)?.item?.ref ?: (it as? Card.Next)?.item?.ref } +
            seriesRow.mapNotNull { (it as? SeriesCard)?.item?.series ?: (it as? StartCard)?.item?.ref }
        // Four at a time, so the row's first backdrops arrive without a queue of one-by-one requests.
        val gate = Semaphore(4)
        coroutineScope {
            for (ref in refs.distinct()) {
                if (details.containsKey(ref)) continue
                launch { gate.withPermit { nav.load { client.item(ref) }.onSuccess { details[ref] = it.backdrop to it.overview } } }
            }
        }
    }

    // The focused card, kept apart from this screen's own state: a focus move redraws the lead
    // and the row's caption, never the rows (Fjord parity, section C).
    val focus = remember { FocusedCard() }
    LaunchedEffect(focus) { focus.settle() }
    val leadOf: (Any?) -> Lead? = { f ->
        when (f) {
            is Card.Resume -> f.item.let { i ->
                val left = i.durationMs?.let { d -> "${Format.minutes((d - (i.positionMs ?: 0)).coerceAtLeast(0))} left" }
                Lead(listOfNotNull("RESUME", left?.uppercase()).joinToString(" · "), false, i.seriesTitle ?: i.title,
                    listOfNotNull(i.seriesTitle?.let { i.title }, i.year?.toString(), i.genres?.firstOrNull()).joinToString("  ·  ").ifEmpty { null },
                    details[i.ref]?.first ?: i.image.takeIf { i.kind == "episode" }, i.watched, details[i.ref]?.second)
            }
            is Card.Next -> f.item.let { i ->
                Lead("NEXT EPISODE", false, i.seriesTitle ?: i.title, episodeLine(i), details[i.ref]?.first ?: i.image, null, details[i.ref]?.second)
            }
            is Card.Live -> Lead("LIVE · ${f.channel.title}", true, f.now.title,
                listOfNotNull(Format.span(f.now.startAt, f.now.stopAt), f.next?.let { "next ${it.title}" }).joinToString("  ·  "),
                HomeModel.liveArt(f.now).path, HomeModel.fraction(f.now, now), f.now.description,
                imageLandscapeOnly = HomeModel.liveArt(f.now).landscapeOnly)
            is SeriesCard -> f.item.let { i ->
                Lead("UNFINISHED SERIES", false, i.seriesTitle ?: i.title, "Next: ${episodeLine(i)}", details[i.series]?.first ?: i.image, null, details[i.series]?.second)
            }
            is StartCard -> f.item.let { i ->
                Lead("START A SERIES", false, i.title, HomeModel.startLine(i), details[i.ref]?.first, null, details[i.ref]?.second)
            }
            is SportsGame -> Lead(
                f.league.ifBlank { SportsModel.sportLabel(f.sport) }.uppercase(), true, gameTitle(f),
                listOfNotNull(
                    if (f.scored) SportsModel.status(f, SportsModel.scoresShown(f, hideScores, revealed)) else "from the guide",
                    f.channels.firstOrNull()?.let { "On ${it.channel.title}" },
                ).joinToString("  ·  "),
                null, null,
            )
            is ReadyCard -> f.item.let { i ->
                Lead("READY FOR YOU", false, HomeModel.readyName(i), i.ready?.body?.ifBlank { null }, details[i.ref]?.first, null, details[i.ref]?.second)
            }
            is LibraryCollection -> Lead("COLLECTION", false, f.name, f.count?.let { if (it == 1) "1 title" else "$it titles" }, null, null)
            is LibraryItem -> Lead(if (f.kind == "series") "SHOW" else "FILM", false, f.title,
                listOfNotNull(f.year?.toString(), f.genres?.firstOrNull(), Format.rating(f.ratings?.imdb)).joinToString("  ·  ").ifEmpty { null },
                details[f.ref]?.first, null, details[f.ref]?.second)
            else -> null
        }
    }
    val fallback = cont.firstOrNull() ?: seriesRow.firstOrNull()
    // A poster focused below: ask for its backdrop once focus rests on it, so a fast scroll doesn't ask for every card.
    LaunchedEffect(focus) {
        snapshotFlow { focus.rested }.collectLatest { rested ->
            val f = rested as? LibraryItem ?: (rested as? ReadyCard)?.item ?: return@collectLatest
            if (details.containsKey(f.ref)) return@collectLatest
            delay(100)
            nav.load { client.item(f.ref) }.onSuccess { details[f.ref] = it.backdrop to it.overview }
        }
    }

    // Hides the card at once and tells the server; on a TV, focus goes back to Home's first card.
    fun dismiss(item: LibraryItem) {
        val id = item.ready?.id ?: return
        dismissals.dismiss(id)
        if ((focus.value as? ReadyCard)?.item == item) focus.value = null
        if (!phone) refocus++
    }

    val brand = LocalBrand.current
    Box(Modifier.fillMaxSize()) {
        HomeBackdrop { leadOf(focus.rested ?: fallback) }
        Column(Modifier.fillMaxSize()) {
            LeadText { leadOf(focus.rested ?: fallback) }

            // Coming down from the tabs lands on Continue Watching's first card; coming back, where it was.
            val first = remember { FocusRequester() }
            LaunchedEffect(refocus) {
                if (refocus == 0) return@LaunchedEffect
                withFrameNanos { }
                runCatching { first.requestFocus() }
            }
            LazyColumn(
                state = rememberLazyListState(),
                modifier = Modifier.fillMaxSize().focusRestorer(first).fadeTop(),
                // Below the fade at the top, so Continue Watching's heading reads in full.
                contentPadding = PaddingValues(top = 44.dp, bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                notice?.let { n -> item(key = "library-notice") { LibraryNotice(n) } }
                // The first row with something in it takes focus coming down from the tabs.
                val posters: Map<String, Pair<String, List<LibraryItem>>> = mapOf(
                    HomeRowOrder.TOP_RATED to ("top_rated" to topRated),
                    HomeRowOrder.NEW_FILMS to ("new_films" to newFilms), HomeRowOrder.NEW_EPISODES to ("new_episodes" to newEpisodes),
                    HomeRowOrder.TRENDING_MOVIES to ("trending_movies" to trendingMovies), HomeRowOrder.TRENDING_SHOWS to ("trending_shows" to trendingShows),
                )
                // Because you watched may be several shelves; each keeps its own key.
                val becauseKey = { r: HomeModel.BecauseRow -> "because-${r.id}" }
                val firstRow = shown.firstNotNullOfOrNull { id ->
                    when (id) {
                        HomeRowOrder.READY_FOR_YOU -> "ready".takeIf { ready.isNotEmpty() }
                        HomeRowOrder.CONTINUE_WATCHING -> "cw".takeIf { cont.isNotEmpty() }
                        HomeRowOrder.UNFINISHED_SERIES -> "unfinished".takeIf { seriesRow.isNotEmpty() }
                        HomeRowOrder.YOUR_CHANNELS -> "yours".takeIf { yours.isNotEmpty() }
                        HomeRowOrder.RECENT_CHANNELS -> "recent_channels".takeIf { recentChannels.isNotEmpty() }
                        HomeRowOrder.FAVORITE_CHANNELS -> "favorite_channels".takeIf { favoriteChannels.isNotEmpty() }
                        HomeRowOrder.SPORTS_NOW -> "sports".takeIf { sportsNow.isNotEmpty() }
                        HomeRowOrder.BECAUSE_YOU_WATCHED -> because.firstOrNull()?.let(becauseKey)
                        HomeRowOrder.TODAYS_PICK -> "pick".takeIf { pick != null }
                        HomeRowOrder.FAVORITES -> "favorites".takeIf { favorites.isNotEmpty() }
                        HomeRowOrder.FEATURED_LISTS -> featured.firstOrNull()?.let { "fl-${it.id}" }
                        HomeRowOrder.COLLECTIONS -> "collections".takeIf { collections.isNotEmpty() }
                        else -> posters[id]?.takeIf { it.second.isNotEmpty() }?.first
                    }
                }
                fun entry(key: String, i: Int) = if (i == 0 && key == firstRow) Modifier.focusRequester(first) else Modifier
                // The person's order; a hidden row is empty and draws nothing.
                for (id in shown) {
                    when (id) {
                        HomeRowOrder.READY_FOR_YOU -> row("ready", HomeRowOrder.label(id), ready, { "rd-${it.ready?.id}" }, art = { it.image }) { i, item ->
                            ReadyPoster(
                                item, modifier = entry("ready", i), onFocus = { focus.value = ReadyCard(item) },
                                onClick = { openReady(nav, item) }, onDismiss = { dismiss(item) }, onLongClick = { askDismiss = item },
                            )
                        }
                        HomeRowOrder.CONTINUE_WATCHING -> row("cw", HomeRowOrder.label(id), cont, { it.key }, ::continueCaption, { continueArt(it, details) }, ArtSize.Wide) { i, c ->
                            // Pointed at (a TV) or in sight (a phone): its play warms up.
                            val warm = HomeModel.warmTarget(c)
                            io.github.reeltinee.app.ui.WarmingCard(warm?.first, warm?.second ?: 0, i) {
                                ContinueCard(c, details, now, entry("cw", i), onFocus = { focus.value = c }) { open(nav, c, lineup) }
                            }
                        }
                        HomeRowOrder.UNFINISHED_SERIES -> row(
                            "unfinished", HomeRowOrder.label(id), seriesRow, { it.key },
                            caption = { card ->
                                when (card) {
                                    is SeriesCard -> Caption(card.item.seriesTitle ?: card.item.title, "Next: ${episodeLine(card.item)}")
                                    is StartCard -> Caption(card.item.title, HomeModel.startLine(card.item))
                                }
                            },
                            art = { card ->
                                when (card) {
                                    is SeriesCard -> details[card.item.series]?.first ?: card.item.image
                                    is StartCard -> details[card.item.ref]?.first ?: card.item.image
                                }
                            },
                            artSize = ArtSize.Wide,
                        ) { i, card ->
                            when (card) {
                                is SeriesCard -> card.item.let { item ->
                                    WideCard(
                                        title = item.seriesTitle ?: item.title, subtitle = "Next: ${episodeLine(item)}",
                                        image = details[item.series]?.first ?: item.image, modifier = entry("unfinished", i), captions = LocalPhone.current,
                                        onFocus = { focus.value = card }, onClick = { item.series?.let { nav.open(Route.Detail(it)) } },
                                    )
                                }
                                is StartCard -> card.item.let { item ->
                                    WideCard(
                                        title = item.title, subtitle = HomeModel.startLine(item),
                                        image = details[item.ref]?.first ?: item.image, modifier = entry("unfinished", i), captions = LocalPhone.current,
                                        onFocus = { focus.value = card }, onClick = { nav.open(Route.Detail(item.ref)) },
                                    )
                                }
                            }
                        }
                        HomeRowOrder.YOUR_CHANNELS -> row("yours", HomeRowOrder.label(id), yours, { it.key }, ::continueCaption, { continueArt(it, details) }, ArtSize.Wide) { i, c ->
                            ContinueCard(c, details, now, entry("yours", i), onFocus = { focus.value = c }) { open(nav, c, lineup) }
                        }
                        HomeRowOrder.RECENT_CHANNELS -> row(
                            "recent_channels", HomeRowOrder.label(id), recentChannels, { "rc-${it.key}" }, ::continueCaption, { continueArt(it, details) }, ArtSize.Wide,
                        ) { i, c ->
                            ContinueCard(c, details, now, entry("recent_channels", i), onFocus = { focus.value = c }) { open(nav, c, lineup) }
                        }
                        HomeRowOrder.FAVORITE_CHANNELS -> row(
                            "favorite_channels", HomeRowOrder.label(id), favoriteChannels, { "fc-${it.key}" }, ::continueCaption, { it.channel.image }, ArtSize.Tile,
                        ) { i, c ->
                            LogoTile(c, now, entry("favorite_channels", i), onFocus = { focus.value = c }) { open(nav, c, lineup) }
                        }
                        HomeRowOrder.SPORTS_NOW -> row("sports", HomeRowOrder.label(id), sportsNow, { "g-${it.id}" }) { i, g ->
                            HomeGameCard(
                                g, games, SportsModel.scoresShown(g, hideScores, revealed), entry("sports", i),
                                onFocus = { focus.value = g },
                                onReveal = { if (hideScores) revealed = SportsModel.reveal(revealed, g.id) },
                                onClick = { g.channels.firstOrNull()?.let { play(nav, it, g) } },
                            )
                        }
                        HomeRowOrder.BECAUSE_YOU_WATCHED -> {
                            for (b in because) {
                                val key = becauseKey(b)
                                row(key, b.title, b.items, { "p-${it.ref}" }, art = { it.image }) { i, item ->
                                    PosterCard(item, onClick = { nav.open(Route.Detail(item.ref)) }, onFocus = { focus.value = item }, modifier = entry(key, i))
                                }
                            }
                        }
                        HomeRowOrder.FAVORITES -> row(
                            "favorites", HomeRowOrder.label(id), favorites, { if (it is LibraryItem) "p-${it.ref}" else "see-all" }, art = { (it as? LibraryItem)?.image },
                        ) { i, x ->
                            if (x is LibraryItem) {
                                PosterCard(x, onClick = { nav.open(Route.Detail(x.ref)) }, onFocus = { focus.value = x }, modifier = entry("favorites", i))
                            } else {
                                SeeAllCard(null, entry("favorites", i), onFocus = { focus.value = null }) { nav.open(Route.Favorites(null)) }
                            }
                        }
                        // Each curated list its own shelf, under its own name (Christmas, Best Picture Winners).
                        HomeRowOrder.FEATURED_LISTS -> for (list in featured) {
                            val key = "fl-${list.id}"
                            row(key, list.title, list.items, { "p-${it.ref}" }, art = { it.image }) { i, item ->
                                PosterCard(item, onClick = { nav.open(Route.Detail(item.ref)) }, onFocus = { focus.value = item }, modifier = entry(key, i))
                            }
                        }
                        HomeRowOrder.COLLECTIONS -> row("collections", HomeRowOrder.label(id), collections, { "col-${it.ref}" }, art = { it.poster }) { i, c ->
                            CollectionCard(c, entry("collections", i), onFocus = { focus.value = c }) { nav.open(Route.Collection(c.ref, c.name)) }
                        }
                        HomeRowOrder.TODAYS_PICK -> pick?.let { p ->
                            row("pick", p.title, p.items, { "p-${it.ref}" }, art = { it.image }) { i, item ->
                                PosterCard(item, onClick = { nav.open(Route.Detail(item.ref)) }, onFocus = { focus.value = item }, modifier = entry("pick", i))
                            }
                        }
                        else -> posters[id]?.let { (key, items) ->
                            row(key, HomeRowOrder.label(id), items, { "p-${it.ref}" }, art = { it.image }) { i, item ->
                                PosterCard(item, onClick = { nav.open(Route.Detail(item.ref)) }, onFocus = { focus.value = item }, modifier = entry(key, i))
                            }
                        }
                    }
                }
            }
        }
        dismissError?.let {
            Text(
                it, style = MaterialTheme.typography.bodyMedium, color = brand.text,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp)
                    .clip(RoundedCornerShape(12.dp)).background(brand.surfaceRaised).padding(horizontal = 20.dp, vertical = 10.dp)
                    .testTag("home.dismiss-error"),
            )
        }
    }
    askDismiss?.let { item ->
        val cancel = remember(item) { FocusRequester() }
        ChoiceDialog(HomeModel.readyName(item), onDismiss = { askDismiss = null }) {
            ChoiceButton("Dismiss") { askDismiss = null; dismiss(item) }
            ChoiceButton("Cancel", cancel) { askDismiss = null }
        }
    }
}

/**
 * The card the remote is on, and the one it rested on. Moves set [value] alone; [rested]
 * follows once focus has stayed put a moment, and only the lead and the backdrop read it, so
 * a held D-pad running along a row changes neither the page nor the picture behind it.
 */
@androidx.compose.runtime.Stable
internal class FocusedCard {
    var value by mutableStateOf<Any?>(null)
    var rested by mutableStateOf<Any?>(null)
        private set

    /** Keeps [rested] [REST_MS] behind [value]; runs as long as the screen shows. */
    suspend fun settle() {
        snapshotFlow { value }.collectLatest { v ->
            if (rested != null) delay(REST_MS)
            rested = v
        }
    }

    companion object {
        const val REST_MS = 150L
    }
}

/** The full-width backdrop of the focused card, fading into the background downwards and to the left. */
@Composable
private fun HomeBackdrop(lead: () -> Lead?) {
    val brand = LocalBrand.current
    val l = lead()
    Crossfade(l?.let { it.image?.let { img -> HomeModel.Art(img, it.imageLandscapeOnly) } }, label = "backdrop") { art ->
        // Upright on a phone the art keeps its 16:9 instead of being cropped to a tall strip.
        Box(Modifier.fillMaxWidth().then(if (Portrait) Modifier.aspectRatio(16f / 9f) else Modifier.fillMaxHeight(0.7f))) {
            if (art != null) {
                RemoteImage(art.path, Modifier.fillMaxSize(), landscapeOnly = art.landscapeOnly, size = ArtSize.Backdrop)
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to brand.background, 0.5f to brand.background.copy(alpha = 0.4f), 1f to Color.Transparent)))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to brand.background)))
            }
        }
    }
}

/** What the top of Home says about the focused card: its label, title, line, story and progress. */
@Composable
private fun LeadText(lead: () -> Lead?) {
    val brand = LocalBrand.current
    AnimatedContent(lead(), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "lead") { l ->
        Column(Modifier.fillMaxWidth().height(180.dp).padding(start = Gutter, top = 12.dp, end = sideRoom(520.dp))) {
            if (l == null) return@Column
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (l.live) { LiveBadge(); Spacer(Modifier.width(10.dp)) }
                Text(l.label, style = MaterialTheme.typography.labelMedium, color = brand.highlight, maxLines = 1)
            }
            Spacer(Modifier.height(6.dp))
            Text(l.title, style = MaterialTheme.typography.displaySmall, color = brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            l.meta?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = brand.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            l.story?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = brand.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            l.progress?.let { p ->
                Spacer(Modifier.height(10.dp))
                Box(Modifier.width(320.dp)) { ProgressLine(p, color = if (l.live) brand.highlight else null) }
            }
        }
    }
}

/** Home's [notice], when there is one, above [content]. */
@Composable
private fun NoticeAbove(notice: FirstRunModel.Notice?, content: @Composable () -> Unit) {
    if (notice == null) return content()
    Column(Modifier.fillMaxSize().padding(top = 16.dp)) {
        LibraryNotice(notice)
        Box(Modifier.weight(1f)) { content() }
    }
}

/** A focused Ready for you card, apart from the same title in another row. */
private data class ReadyCard(val item: LibraryItem)

/**
 * A Ready for you card: the poster, its name, and why it's here in the accent color. On a phone
 * a small close button dismisses it; on a TV the remote's long press of OK offers Dismiss.
 */
@Composable
private fun ReadyPoster(item: LibraryItem, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit, onDismiss: () -> Unit, onLongClick: () -> Unit) {
    val brand = LocalBrand.current
    val phone = LocalPhone.current
    val name = HomeModel.readyName(item)
    val width = 120.dp
    Column(Modifier.width(width)) {
        Box {
            PosterCard(item, onClick = onClick, onFocus = onFocus, modifier = modifier, width = width, onLongClick = if (phone) null else onLongClick)
            if (phone) {
                Box(
                    Modifier.align(Alignment.TopEnd).size(40.dp).tap(onDismiss).semantics {
                        role = Role.Button
                        contentDescription = "Dismiss $name"
                        onClick { onDismiss(); true }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(26.dp).clip(CircleShape).background(brand.background.copy(alpha = 0.8f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Close, contentDescription = null, tint = brand.text, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(name, style = MaterialTheme.typography.titleSmall, color = brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        item.ready?.body?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = brand.accentText, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Opening a Ready for you card: an episode or a recording plays, a film or a series opens its page. */
private fun openReady(nav: io.github.reeltinee.app.ui.Nav, item: LibraryItem) {
    if (item.kind == "episode" || item.kind == "recording") {
        nav.open(Route.Player(Play.Title(item.ref, item.title, item.seriesTitle, item.positionMs ?: 0, item.image, item.kind == "episode", scheduledBy(item.owner, item.mine))))
    } else {
        nav.open(Route.Detail(item.ref))
    }
}

/** A card in the Unfinished series row: the next episode of a series, or a series to start. */
private sealed interface SeriesRowCard { val key: String }

/** An Unfinished series card's identity, apart from the same episode in Continue Watching. */
private data class SeriesCard(val item: LibraryItem) : SeriesRowCard { override val key get() = "s-${item.ref}" }

/** A Start a series card: an unwatched series, "Start S1 E1 · ★ 8.5". */
private data class StartCard(val item: LibraryItem) : SeriesRowCard { override val key get() = "st-${item.ref}" }

/** A resume card's line: the episode, when the server named its show, and the time left. */
internal fun resumeLine(i: LibraryItem): String? {
    val left = i.durationMs?.let { d -> "${Format.minutes((d - (i.positionMs ?: 0)).coerceAtLeast(0))} left" }
    val episode = if (i.kind == "episode" && i.seriesTitle != null) episodeLine(i) else null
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

internal fun episodeLine(i: LibraryItem): String {
    val se = listOfNotNull(i.season?.let { "S${it.toInt()}" }, i.number?.let { "E${it.toInt()}" }).joinToString(" · ")
    return listOf(se, i.title).filter { it.isNotEmpty() }.joinToString(" · ")
}

/**
 * A row of cards. Left and Right never leave it (focus doesn't jump sideways into another
 * row or up to the tabs); Up and Down move between rows; coming back lands where it was.
 * Each card is keyed by [itemKey], so focus and state follow a card when the row changes.
 */
private fun <T> LazyListScope.row(
    key: String, title: String, items: List<T>, itemKey: (T) -> String,
    /** The focused card's line under the row, for rows whose cards carry no text (Fjord parity, section C). */
    caption: ((T) -> Caption)? = null,
    /** Each card's picture, loaded ahead of the cards at [artSize]. */
    art: ((T) -> String?)? = null,
    artSize: ArtSize = ArtSize.Poster,
    card: @Composable (Int, T) -> Unit,
) {
    if (items.isEmpty()) return
    item(key = key) {
        // The row's focused card, read only by its caption.
        val at = remember { mutableIntStateOf(0) }
        val pictures = remember(items) { art?.let { a -> items.take(PREFETCH_CARDS).map(a) }.orEmpty() }
        Box(Modifier.focusProperties {
            onExit = { if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange() }
        }.focusGroup()) {
            Shelf(
                title, Modifier.focusRestorer(),
                // A phone has no focus: its cards keep their own lines.
                caption = caption?.takeUnless { LocalPhone.current }?.let { c -> { items.getOrNull(at.intValue)?.let(c) } },
                art = pictures, artSize = artSize,
            ) {
                val keys = uniqueKeys(items.map(itemKey))
                itemsIndexed(items, key = { i, _ -> keys[i] }) { i, it ->
                    Box(Modifier.onFocusChanged { f -> if (f.hasFocus && at.intValue != i) at.intValue = i }) { card(i, it) }
                }
            }
        }
    }
}

/** How many of a row's pictures load ahead: a screen's worth and more, not a long row's every card. */
private const val PREFETCH_CARDS = 16

/** A Continue Watching or channel card's caption: what its card used to say under it. */
private fun continueCaption(c: Card): Caption = when (c) {
    is Card.Resume -> Caption(c.item.seriesTitle ?: c.item.title, listOfNotNull(resumeLine(c.item), scheduledBy(c.item.owner, c.item.mine)).joinToString(" · ").ifEmpty { null })
    is Card.Next -> Caption(c.item.seriesTitle ?: c.item.title, episodeLine(c.item))
    is Card.Live -> Caption(c.now.title, listOfNotNull(c.channel.title, "Ends ${Format.time(c.now.stopAt)}", c.next?.let { "next ${it.title}" }).joinToString(" · "))
}

/** Each continue card's picture, as ContinueCard draws it. */
private fun continueArt(c: Card, details: Map<String, Pair<String?, String?>>): String? = when (c) {
    is Card.Resume -> details[c.item.ref]?.first ?: c.item.image.takeIf { c.item.kind == "episode" }
    is Card.Next -> details[c.item.ref]?.first ?: c.item.image
    is Card.Live -> HomeModel.liveArt(c.now).path
}

/**
 * A Favorite channels tile: the channel's logo on a plain ground (its name when it has none),
 * the same size focused or not; the row's caption says what's on.
 */
@Composable
private fun LogoTile(c: Card.Live, now: Instant, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val brand = LocalBrand.current
    var focused by remember { mutableStateOf(false) }
    androidx.tv.material3.Card(
        onClick = onClick,
        modifier = modifier.width(160.dp).aspectRatio(16f / 9f).tap(onClick).onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) onFocus()
        }.semantics { contentDescription = c.channel.title },
        shape = androidx.tv.material3.CardDefaults.shape(WideShape),
        colors = androidx.tv.material3.CardDefaults.colors(containerColor = brand.surface),
        scale = cardScale(),
        border = cardBorder(WideShape),
        glow = cardGlow(),
    ) {
        Box(Modifier.fillMaxSize().padding(14.dp), contentAlignment = Alignment.Center) {
            val logo = c.channel.image?.takeIf { it.isNotBlank() }
            if (logo == null) {
                Text(c.channel.title, style = MaterialTheme.typography.titleSmall, color = brand.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            } else {
                RemoteImage(logo, Modifier.fillMaxSize(), androidx.compose.ui.layout.ContentScale.Fit, size = ArtSize.Tile)
            }
        }
        // How far through what's on it is: the program itself is in the row's caption.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            ProgressLine(HomeModel.fraction(c.now, now), color = brand.highlight)
        }
    }
}

@Composable
private fun ContinueCard(c: Card, details: Map<String, Pair<String?, String?>>, now: Instant, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val brand = LocalBrand.current
    when (c) {
        is Card.Resume -> WideCard(
            // An episode leads with its show, then "S1 · E3 · Hades · 1h 2m left".
            title = c.item.seriesTitle ?: c.item.title,
            subtitle = resumeLine(c.item),
            attribution = scheduledBy(c.item.owner, c.item.mine),
            image = details[c.item.ref]?.first ?: c.item.image.takeIf { c.item.kind == "episode" },
            badge = "RESUME", badgeLive = false, progress = c.item.watched,
            onClick = onClick, onFocus = onFocus, modifier = modifier, captions = LocalPhone.current,
        )
        is Card.Next -> WideCard(
            title = c.item.seriesTitle ?: c.item.title, subtitle = episodeLine(c.item),
            image = details[c.item.ref]?.first ?: c.item.image,
            badge = "NEXT EPISODE", badgeLive = false,
            onClick = onClick, onFocus = onFocus, modifier = modifier, captions = LocalPhone.current,
        )
        is Card.Live -> WideCard(
            title = c.now.title,
            subtitle = listOfNotNull("Ends ${Format.time(c.now.stopAt)}", c.next?.let { "next ${it.title}" }).joinToString(" · "),
            image = HomeModel.liveArt(c.now).path, imageLandscapeOnly = HomeModel.liveArt(c.now).landscapeOnly, logo = c.channel.image,
            badge = "LIVE · ${c.channel.title}", progress = HomeModel.fraction(c.now, now), progressColor = brand.highlight,
            onClick = onClick, onFocus = onFocus, modifier = modifier, captions = LocalPhone.current,
        )
    }
}

private fun open(nav: io.github.reeltinee.app.ui.Nav, c: Card, lineup: List<io.github.reeltinee.app.api.Channel>) {
    when (c) {
        is Card.Resume -> nav.open(Route.Player(Play.Title(c.item.ref, c.item.title, c.item.seriesTitle, c.item.positionMs ?: 0, c.item.image, c.item.kind == "episode", scheduledBy(c.item.owner, c.item.mine))))
        is Card.Next -> nav.open(Route.Player(Play.Title(c.item.ref, c.item.title, c.item.seriesTitle, 0, c.item.image, true)))
        is Card.Live -> nav.open(Route.Player(Play.Live(c.channel, lineup)))
    }
}

/** The See all tile at the end of Home's Favorites row. */
private object SeeAll
