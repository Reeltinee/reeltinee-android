package io.github.reeltinee.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.LibraryLanding
import io.github.reeltinee.app.ui.Backdrop
import io.github.reeltinee.app.ui.Centered
import io.github.reeltinee.app.ui.Format
import io.github.reeltinee.app.ui.Gutter
import io.github.reeltinee.app.ui.sideRoom
import io.github.reeltinee.app.ui.LiveBadge
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalReturns
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.Play
import io.github.reeltinee.app.ui.PosterCard
import io.github.reeltinee.app.ui.Route
import io.github.reeltinee.app.ui.Shelf
import io.github.reeltinee.app.ui.WideCard
import io.github.reeltinee.app.ui.load
import io.github.reeltinee.app.api.HomeRows
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.focus.onFocusChanged
import io.github.reeltinee.app.ui.ArtSize
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.Caption
import java.time.Instant

/** What the immersive area shows for the focused card. */
@Immutable
data class Hero(
    val eyebrow: String?,
    val title: String,
    val meta: String?,
    val overview: String?,
    val image: String?,
    val live: Boolean = false,
)

enum class RowStyle { Posters, Wide, Channels }

@Immutable
data class BrowseRow(
    val key: String, val title: String, val items: List<LibraryItem>, val style: RowStyle,
    /** Shown beside the title ("Top rated 40"), for the Films and Shows tabs' first rows. */
    val count: Int? = null,
)

private fun heroOf(item: LibraryItem, now: Instant): Hero {
    if (item.isChannel) {
        val p = item.now
        return Hero(
            eyebrow = "ON NOW · ${item.title}",
            title = p?.title ?: item.title,
            meta = p?.let { Format.span(it.startAt, it.stopAt) },
            overview = p?.description,
            image = p?.backdrop ?: p?.image,
            live = true,
        )
    }
    val meta = listOfNotNull(item.year?.toString(), item.genres?.firstOrNull(), Format.rating(item.ratings?.imdb)).joinToString("  ·  ")
    return Hero(
        eyebrow = when (item.kind) { "series" -> "SHOW"; "episode" -> item.seriesTitle?.uppercase(); else -> "FILM" },
        title = item.title,
        meta = meta.ifEmpty { null },
        overview = null,
        image = null,
    )
}

/**
 * Google TV's browse pattern: the focused card's art and story fill the top of the
 * screen, and shelves of cards scroll beneath it.
 */
@Composable
fun BrowseScreen(rows: List<BrowseRow>, empty: String?) {
    val brand = LocalBrand.current
    val nav = LocalNav.current
    val client = LocalServices.current.client
    // The focused card, read only by the hero and the backdrop once focus rests (Fjord parity,
    // section C): a held D-pad redraws neither the page nor the rows.
    val focus = remember { FocusedCard() }
    LaunchedEffect(focus) { focus.settle() }
    val details = remember { mutableStateMapOf<String, Pair<String?, String?>>() }
    val now = remember { Instant.now() }
    val first = rows.firstOrNull()?.items?.firstOrNull()
    // The first card leads until something is focused.
    val heroFor: (LibraryItem?) -> Hero? = { lead ->
        var hero = lead?.let { heroOf(it, now) }
        if (lead != null && !lead.isChannel) {
            details[lead.ref]?.let { (backdrop, overview) -> hero = hero?.copy(image = backdrop ?: lead.image, overview = overview) }
        }
        hero
    }
    // Asked once focus rests on a card, so a fast scroll doesn't ask for every card.
    LaunchedEffect(focus, first) {
        snapshotFlow { focus.rested as? LibraryItem ?: first }.collectLatest { item ->
            if (item == null || item.isChannel || details.containsKey(item.ref)) return@collectLatest
            delay(100)
            nav.load { client.item(item.ref) }.onSuccess { details[item.ref] = it.backdrop to it.overview }
        }
    }

    Box(Modifier.fillMaxSize()) {
        RestedBackdrop { heroFor(focus.rested as? LibraryItem ?: first)?.image }
        if (rows.isEmpty()) {
            Centered(empty ?: "Loading…")
            return@Box
        }
        Column(Modifier.fillMaxSize()) {
            HeroText { heroFor(focus.rested as? LibraryItem ?: first) }
            
            val list = rememberLazyListState()
            // Coming down from the tabs lands on the first card, as on Google TV; coming back, where it was.
            val first = remember { FocusRequester() }
            // Rows added above (Home's shelves arriving late): the list keeps its place by key, so
            // focus stays on its card; with focus elsewhere it goes back to the top to show them.
            var listFocused by remember { mutableStateOf(false) }
            val topKey = rows.firstOrNull()?.key
            LaunchedEffect(topKey) { if (!listFocused && list.firstVisibleItemIndex > 0) list.scrollToItem(0) }
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize().onFocusChanged { listFocused = it.hasFocus }.focusRestorer(first).fadeTop(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(rows.distinctBy { it.key }, key = { it.key }) { row ->
                    val lineup = remember(row) { row.items.filter { it.isChannel }.map { it.asChannel() } }
                    val cards = remember(row) { row.items.distinctBy { it.ref } }
                    // The row's focused card, read only by its caption.
                    val at = remember { mutableIntStateOf(0) }
                    val wide = row.style != RowStyle.Posters
                    val phone = LocalPhone.current
                    Shelf(
                        row.title, Modifier.focusRestorer(),
                        caption = if (wide && !phone) { { cards.getOrNull(at.intValue)?.let { browseCaption(it, row.style) } } } else null,
                        art = remember(cards) { cards.take(16).map { if (row.style == RowStyle.Channels) it.now?.let { p -> HomeModel.liveArt(p).path } else it.image } },
                        artSize = if (wide) ArtSize.Wide else ArtSize.Poster,
                        count = row.count,
                    ) {
                        itemsIndexed(cards, key = { _, it -> it.ref }) { index, item ->
                            val entry = if (row.key == rows.first().key && index == 0) Modifier.focusRequester(first) else Modifier
                            val open = {
                                when {
                                    item.isChannel -> nav.open(Route.Player(Play.Live(item.asChannel(), lineup)))
                                    item.kind == "episode" || (row.style == RowStyle.Wide && item.playable) ->
                                        nav.open(Route.Player(Play.Title(item.ref, item.title, item.seriesTitle, item.positionMs ?: 0, item.image, item.kind == "episode")))
                                    else -> nav.open(Route.Detail(item.ref))
                                }
                            }
                            Box(Modifier.onFocusChanged { if (it.hasFocus && at.intValue != index) at.intValue = index }) { when (row.style) {
                                RowStyle.Posters -> PosterCard(item, onClick = open, onFocus = { focus.value = item }, modifier = entry)
                                RowStyle.Wide -> WideCard(
                                    title = item.title,
                                    subtitle = if (item.kind == "episode" && (item.positionMs ?: 0) <= 0) item.seriesTitle
                                        else item.durationMs?.let { d -> "${Format.minutes((d - (item.positionMs ?: 0)).coerceAtLeast(0))} left" },
                                    image = details[item.ref]?.first ?: item.image,
                                    onClick = open, onFocus = { focus.value = item }, progress = item.watched, modifier = entry, captions = LocalPhone.current,
                                )
                                RowStyle.Channels -> WideCard(
                                    title = item.now?.title ?: item.title,
                                    subtitle = listOfNotNull(item.asChannel().numberText, item.title).joinToString("  "),
                                    image = item.now?.let { HomeModel.liveArt(it).path },
                                    imageLandscapeOnly = item.now?.let { HomeModel.liveArt(it).landscapeOnly } ?: false,
                                    onClick = open, onFocus = { focus.value = item },
                                    progress = item.now?.let { p -> fraction(p.startAt, p.stopAt, now) },
                                    badge = "LIVE", logo = item.image, modifier = entry, captions = LocalPhone.current,
                                )
                            } }
                        }
                    }
                }
            }
        }
    }
}

/** A wide or channel card's caption, as its card used to say under it. */
private fun browseCaption(item: LibraryItem, style: RowStyle): Caption = when (style) {
    RowStyle.Channels -> Caption(item.now?.title ?: item.title, listOfNotNull(item.asChannel().numberText, item.title).joinToString("  "))
    else -> Caption(
        item.title,
        if (item.kind == "episode" && (item.positionMs ?: 0) <= 0) item.seriesTitle
        else item.durationMs?.let { d -> "${Format.minutes((d - (item.positionMs ?: 0)).coerceAtLeast(0))} left" },
    )
}

/** The backdrop of the card focus rested on. */
@Composable
private fun RestedBackdrop(image: () -> String?) {
    Backdrop(image())
}

/** The hero text for the card focus rested on. */
@Composable
private fun HeroText(hero: () -> Hero?) {
    val brand = LocalBrand.current
    AnimatedContent(hero(), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "hero") { h ->
                Column(Modifier.fillMaxWidth().height(176.dp).padding(start = Gutter, top = 16.dp, end = sideRoom(420.dp))) {
                    if (h == null) return@Column
                    Row {
                        if (h.live) { LiveBadge(); Spacer(Modifier.width(10.dp)) }
                        h.eyebrow?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = brand.highlight, maxLines = 1) }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(h.title, style = MaterialTheme.typography.displaySmall, color = brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    h.meta?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = brand.textMuted) }
                    Spacer(Modifier.height(8.dp))
                    h.overview?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = brand.text, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                }
            }
}

fun fraction(a: Instant, b: Instant, now: Instant): Float {
    val total = (b.toEpochMilli() - a.toEpochMilli()).toFloat()
    if (total <= 0) return 0f
    return ((now.toEpochMilli() - a.toEpochMilli()) / total).coerceIn(0f, 1f)
}

/**
 * The landing's Stream now shelves (Top rated to stream, then by genre) as Library rows, empty
 * ones left out. Each title's poster says STREAM. The curated lists (stream_source_) are Home's
 * Featured lists (owner, 2026-12-11: collections and lists belong on Home, not in the library).
 */
fun streamRows(landing: LibraryLanding?): List<BrowseRow> =
    landing?.streamNow.orEmpty().filter { it.items.isNotEmpty() && !it.id.startsWith("stream_source_") }
        .map { BrowseRow("stream-${it.id}", it.title, it.items, RowStyle.Posters) }

/**
 * The Films or Shows tab's first rows, as on Apple TV, each with its count: Trending now (the
 * sources' trending shelves of [kind], when a source has them), Top rated ([topRated], the
 * server's titles by rating), then each "Because you watched" row for a title of [kind]. A row
 * with nothing in it is left out.
 */
fun kindShelves(home: HomeRows?, kind: String, topRated: List<LibraryItem>): List<BrowseRow> {
    val out = mutableListOf<BrowseRow>()
    val trending = HomeModel.trending(home, kind)
    if (trending.isNotEmpty()) out += BrowseRow("trending", "Trending now", trending, RowStyle.Posters, trending.size)
    val rated = topRated.distinctBy { it.ref }
    if (rated.isNotEmpty()) out += BrowseRow("rating", "Top rated", rated, RowStyle.Posters, rated.size)
    for (b in HomeModel.becauseRows(home)) {
        val because = home?.rows?.firstOrNull { it.id == b.id }?.because ?: continue
        if (because.kind != kind) continue
        val items = b.items.distinctBy { it.ref }
        out += BrowseRow("because-${b.id}", b.title, items, RowStyle.Posters, items.size)
    }
    return out
}

/** Movies' or Shows' Favorites shelf: every favorite of the kind, with its count; none when there are none. */
fun favoritesShelf(favorites: List<LibraryItem>): List<BrowseRow> {
    val items = favorites.distinctBy { it.ref }
    return if (items.isEmpty()) emptyList() else listOf(BrowseRow("favorites", "Favorites", items, RowStyle.Posters, items.size))
}

/**
 * Films or series as Google TV shows a catalog: Trending now, Top rated and Because you
 * watched (kindShelves), recently added, what streams (the web's and iOS's Stream now
 * shelves), then a shelf per genre.
 */
@Composable
fun LibraryScreen(path: String, key: String) {
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val kind = if (path == "movies") "movie" else "series"
    // Every favorite of this kind, first (owner, 2026-12-11: not Home's twenty); asked again on
    // every return to the tabs, since a title page opened from here may have changed it.
    var favorites by remember(key) { mutableStateOf<List<LibraryItem>>(emptyList()) }
    // The other shelves, in order.
    var others by remember(key) { mutableStateOf<List<BrowseRow>>(emptyList()) }
    val rows = remember(favorites, others) { favoritesShelf(favorites) + others }
    var empty by remember(key) { mutableStateOf<String?>(null) }
    val returns = LocalReturns.current
    val firstReturns = remember(key) { returns }
    LaunchedEffect(client, key, returns) {
        // The first ask is the full load's, below.
        if (returns == firstReturns) return@LaunchedEffect
        favorites = try { client.allFavorites(kind) } catch (e: CancellationException) { throw e } catch (_: Exception) { return@LaunchedEffect }
    }
    LaunchedEffect(client, key) {
        // Asked together, each shown as it comes, in order: Trending now, Top rated, Because you
        // watched (kindShelves), then Recently added, Stream now and the genres' shelves.
        var home: HomeRows? = null
        var topRated = emptyList<LibraryItem>()
        val rest = mutableListOf<BrowseRow>()
        // All on the main thread, so the asks below never write these at once.
        fun show() { others = kindShelves(home, kind, topRated) + rest }
        coroutineScope {
            launch {
                favorites = try { client.allFavorites(kind) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
            }
            val added = async { nav.load { client.titles(path, "added") } }
            val rated = async { nav.load { client.titles(path, "rating") } }
            val landingAsk = async { nav.load { client.landing(kind) } }
            launch { topRated = rated.await().getOrNull()?.items.orEmpty(); show() }
            // Home's rows hold the trending shelves and Because you watched: they join at the top when
            // Home answers, never holding the other rows. A slow or failing Home leaves them out quietly.
            launch {
                home = withTimeoutOrNull(HOME_WAIT_MS) {
                    try { client.home() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                }
                if (home != null) show()
            }
            added.await().onSuccess { if (it.items.isNotEmpty()) rest += BrowseRow("added", "Recently added", it.items, RowStyle.Posters) }
                .onFailure { empty = it.message ?: "Couldn't reach your server." }
            show()
            val landing = landingAsk.await().getOrNull()
            rest += streamRows(landing)
            show()
            val genres = landing?.genres.orEmpty().sortedByDescending { it.count ?: 0 }.take(8)
            val shelves = genres.map { g -> g to async { nav.load { client.titles(path, "rating", genre = g.name) } } }
            for ((g, shelf) in shelves) {
                shelf.await().onSuccess {
                    if (it.items.isNotEmpty()) { rest += BrowseRow("g-${g.name}", g.name, it.items, RowStyle.Posters); show() }
                }
            }
        }
        if (favorites.isEmpty() && others.isEmpty() && empty == null) empty = if (path == "movies") "No films on your server yet." else "No shows on your server yet."
    }
    BrowseScreen(rows, empty)
}


/** How long the Films and Shows tabs wait for Home's rows before leaving their shelves out. */
private const val HOME_WAIT_MS = 4_000L

/** Rows scrolled up under the hero fade out instead of being cut through their titles. */
fun Modifier.fadeTop(): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        if (size.height <= 0f) return@drawWithContent
        drawRect(Brush.verticalGradient(0f to Color.Transparent, 48.dp.toPx() / size.height to Color.Black), blendMode = BlendMode.DstIn)
    }
