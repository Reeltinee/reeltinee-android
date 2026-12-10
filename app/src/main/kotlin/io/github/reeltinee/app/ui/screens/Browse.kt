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
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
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
data class BrowseRow(val key: String, val title: String, val items: List<LibraryItem>, val style: RowStyle)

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
    var focused by remember { mutableStateOf<LibraryItem?>(null) }
    val details = remember { mutableStateMapOf<String, Pair<String?, String?>>() }
    val now = remember { Instant.now() }

    // The first card leads until something is focused.
    val lead = focused ?: rows.firstOrNull()?.items?.firstOrNull()
    var hero = lead?.let { heroOf(it, now) }
    if (lead != null && !lead.isChannel) {
        details[lead.ref]?.let { (backdrop, overview) -> hero = hero?.copy(image = backdrop ?: lead.image, overview = overview) }
    }
    // A short pause before asking for the art, so a fast scroll doesn't ask for every card.
    LaunchedEffect(lead?.ref) {
        val item = lead ?: return@LaunchedEffect
        if (item.isChannel || details.containsKey(item.ref)) return@LaunchedEffect
        delay(250)
        nav.load { client.item(item.ref) }.onSuccess { details[item.ref] = it.backdrop to it.overview }
    }

    Box(Modifier.fillMaxSize()) {
        Backdrop(hero?.image)
        if (rows.isEmpty()) {
            Centered(empty ?: "Loading…")
            return@Box
        }
        Column(Modifier.fillMaxSize()) {
            AnimatedContent(hero, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "hero") { h ->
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
            val list = rememberLazyListState()
            // Coming down from the tabs lands on the first card, as on Google TV; coming back, where it was.
            val first = remember { FocusRequester() }
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize().focusRestorer(first).fadeTop(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(rows.distinctBy { it.key }, key = { it.key }) { row ->
                    val lineup = remember(row) { row.items.filter { it.isChannel }.map { it.asChannel() } }
                    Shelf(row.title, Modifier.focusRestorer()) {
                        itemsIndexed(row.items.distinctBy { it.ref }, key = { _, it -> it.ref }) { index, item ->
                            val entry = if (row.key == rows.first().key && index == 0) Modifier.focusRequester(first) else Modifier
                            val open = {
                                when {
                                    item.isChannel -> nav.open(Route.Player(Play.Live(item.asChannel(), lineup)))
                                    item.kind == "episode" || (row.style == RowStyle.Wide && item.playable) ->
                                        nav.open(Route.Player(Play.Title(item.ref, item.title, item.seriesTitle, item.positionMs ?: 0, item.image, item.kind == "episode")))
                                    else -> nav.open(Route.Detail(item.ref))
                                }
                            }
                            when (row.style) {
                                RowStyle.Posters -> PosterCard(item, onClick = open, onFocus = { focused = item }, modifier = entry)
                                RowStyle.Wide -> WideCard(
                                    title = item.title,
                                    subtitle = if (item.kind == "episode" && (item.positionMs ?: 0) <= 0) item.seriesTitle
                                        else item.durationMs?.let { d -> "${Format.minutes((d - (item.positionMs ?: 0)).coerceAtLeast(0))} left" },
                                    image = details[item.ref]?.first ?: item.image,
                                    onClick = open, onFocus = { focused = item }, progress = item.watched, modifier = entry,
                                )
                                RowStyle.Channels -> WideCard(
                                    title = item.now?.title ?: item.title,
                                    subtitle = listOfNotNull(item.asChannel().numberText, item.title).joinToString("  "),
                                    image = item.now?.let { HomeModel.liveArt(it).path },
                                    imageLandscapeOnly = item.now?.let { HomeModel.liveArt(it).landscapeOnly } ?: false,
                                    onClick = open, onFocus = { focused = item },
                                    progress = item.now?.let { p -> fraction(p.startAt, p.stopAt, now) },
                                    badge = "LIVE", logo = item.image, modifier = entry,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

fun fraction(a: Instant, b: Instant, now: Instant): Float {
    val total = (b.toEpochMilli() - a.toEpochMilli()).toFloat()
    if (total <= 0) return 0f
    return ((now.toEpochMilli() - a.toEpochMilli()) / total).coerceIn(0f, 1f)
}

/**
 * The landing's Stream now shelves (Top rated to stream, one per Discover source, then
 * by genre) as Library rows, empty ones left out. Each title's poster says STREAM.
 */
fun streamRows(landing: LibraryLanding?): List<BrowseRow> =
    landing?.streamNow.orEmpty().filter { it.items.isNotEmpty() }
        .map { BrowseRow("stream-${it.id}", it.title, it.items, RowStyle.Posters) }

/**
 * Films or series as Google TV shows a catalog: recently added, top rated, what streams
 * (the web's and iOS's Stream now shelves), then a shelf per genre.
 */
@Composable
fun LibraryScreen(path: String, key: String) {
    val nav = LocalNav.current
    val client = LocalServices.current.client
    var rows by remember(key) { mutableStateOf<List<BrowseRow>>(emptyList()) }
    var empty by remember(key) { mutableStateOf<String?>(null) }
    LaunchedEffect(client, key) {
        val kind = if (path == "movies") "movie" else "series"
        val out = mutableListOf<BrowseRow>()
        // Asked together, shown in order: Recently added, Top rated, Stream now, then the genres' shelves.
        coroutineScope {
            val added = async { nav.load { client.titles(path, "added") } }
            val rated = async { nav.load { client.titles(path, "rating") } }
            val landingAsk = async { nav.load { client.landing(kind) } }
            added.await().onSuccess { if (it.items.isNotEmpty()) out += BrowseRow("added", "Recently added", it.items, RowStyle.Posters) }
                .onFailure { empty = it.message ?: "Couldn't reach your server." }
            rated.await().onSuccess { if (it.items.isNotEmpty()) out += BrowseRow("rating", "Top rated", it.items, RowStyle.Posters) }
            rows = out.toList()
            val landing = landingAsk.await().getOrNull()
            out += streamRows(landing)
            rows = out.toList()
            val genres = landing?.genres.orEmpty().sortedByDescending { it.count ?: 0 }.take(8)
            val shelves = genres.map { g -> g to async { nav.load { client.titles(path, "rating", genre = g.name) } } }
            for ((g, shelf) in shelves) {
                shelf.await().onSuccess {
                    if (it.items.isNotEmpty()) { out += BrowseRow("g-${g.name}", g.name, it.items, RowStyle.Posters); rows = out.toList() }
                }
            }
        }
        if (out.isEmpty() && empty == null) empty = if (path == "movies") "No films on your server yet." else "No shows on your server yet."
    }
    BrowseScreen(rows, empty)
}


/** Rows scrolled up under the hero fade out instead of being cut through their titles. */
fun Modifier.fadeTop(): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        if (size.height <= 0f) return@drawWithContent
        drawRect(Brush.verticalGradient(0f to Color.Transparent, 48.dp.toPx() / size.height to Color.Black), blendMode = BlendMode.DstIn)
    }
