package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.CollectionDetail
import io.github.reeltinee.app.api.HomeRow
import io.github.reeltinee.app.api.LibraryCollection
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.LibraryLanding
import io.github.reeltinee.app.ui.ArtSize
import io.github.reeltinee.app.ui.Backdrop
import io.github.reeltinee.app.ui.Centered
import io.github.reeltinee.app.ui.Gutter
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.LocalReturns
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.PosterCard
import io.github.reeltinee.app.ui.PosterShape
import io.github.reeltinee.app.ui.RemoteImage
import io.github.reeltinee.app.ui.Route
import io.github.reeltinee.app.ui.cardBorder
import io.github.reeltinee.app.ui.cardGlow
import io.github.reeltinee.app.ui.cardScale
import io.github.reeltinee.app.ui.load
import io.github.reeltinee.app.ui.tap

/** Home's Favorites row: how many it shows before its See all tile (owner, 2026-12-11: "about 8"). */
internal const val FAVORITES_ON_HOME = 8

/** The poster grid's column width on a TV and on a phone. */
private fun gridWidth(phone: Boolean) = if (phone) 110.dp else 150.dp

/**
 * Favorites, from Home's See all: every favorite film and show (GET /favorites, not Home's
 * twenty), with Films and Shows chips. Favorite channels stay in Live TV. It stays composed,
 * [covered], under a title opened from it, and asks again when it's back on top.
 */
@Composable
fun FavoritesScreen(kind: String?, covered: Boolean = false) {
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val returns = LocalReturns.current
    val brand = LocalBrand.current
    val phone = LocalPhone.current
    var films by remember { mutableStateOf<List<LibraryItem>?>(null) }
    var shows by remember { mutableStateOf<List<LibraryItem>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    // Films first, unless the page was opened for shows or the person has only shows.
    var chosen by rememberSaveable { mutableStateOf(kind) }
    LaunchedEffect(client, returns, covered) {
        if (covered) return@LaunchedEffect
        nav.load { client.allFavorites("movie") }.onSuccess { films = it }.onFailure { message = it.message ?: "Couldn't load your favorites." }
        nav.load { client.allFavorites("series") }.onSuccess { shows = it }.onFailure { message = it.message ?: "Couldn't load your favorites." }
    }
    val f = films
    val s = shows
    if (f == null || s == null) {
        Centered(message ?: "Loading…")
        return
    }
    if (f.isEmpty() && s.isEmpty()) {
        Centered("No favorites yet. Favorite a film or show from its page and it shows up here.")
        return
    }
    val part = FavoritesModel.part(chosen, f.size, s.size)
    val items = if (part == "series") s else f
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (phone) return@LaunchedEffect
        repeat(5) { withFrameNanos { }; if (runCatching { first.requestFocus() }.getOrDefault(false)) return@LaunchedEffect }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(gridWidth(phone)),
        modifier = Modifier.fillMaxSize().focusRestorer().testTag("favorites.grid"),
        contentPadding = PaddingValues(start = Gutter, end = Gutter, top = 24.dp, bottom = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(if (phone) 12.dp else 20.dp),
        verticalArrangement = Arrangement.spacedBy(if (phone) 12.dp else 20.dp),
    ) {
        item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
            Text("Favorites", style = MaterialTheme.typography.displaySmall, color = brand.text)
        }
        item(key = "chips", span = { GridItemSpan(maxLineSpan) }) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                Box(if (part == "movie") Modifier.focusRequester(first) else Modifier) {
                    CategoryChip("Films · ${f.size}", part == "movie") { chosen = "movie" }
                }
                Box(if (part == "series") Modifier.focusRequester(first) else Modifier) {
                    CategoryChip("Shows · ${s.size}", part == "series") { chosen = "series" }
                }
            }
        }
        if (items.isEmpty()) {
            item(key = "none", span = { GridItemSpan(maxLineSpan) }) {
                Text(if (part == "series") "No favorite shows yet." else "No favorite films yet.", style = MaterialTheme.typography.bodyLarge, color = brand.textMuted)
            }
        }
        items(items, key = { "fav-${it.ref}" }) { item ->
            PosterCard(item, onClick = { nav.open(Route.Detail(item.ref)) }, onFocus = {}, width = gridWidth(phone))
        }
    }
}

/** What the Favorites page and rows decide, kept apart from the screens for tests. */
internal object FavoritesModel {
    /** The chip shown: the one asked for, else Films, or Shows when there are no favorite films. */
    fun part(chosen: String?, films: Int, shows: Int): String = when {
        chosen == "movie" || chosen == "series" -> chosen
        films == 0 && shows > 0 -> "series"
        else -> "movie"
    }

    /** Home's Favorites row: the first [FAVORITES_ON_HOME], and whether a See all tile follows (more, or any at all). */
    fun homeRow(all: List<LibraryItem>): Pair<List<LibraryItem>, Boolean> = all.take(FAVORITES_ON_HOME) to all.isNotEmpty()

    /** The library's curated lists for Home: the landing's stream_source_ shelves, each under its own name, empty ones left out. */
    fun featuredLists(landing: LibraryLanding?): List<HomeRow> =
        landing?.streamNow.orEmpty().filter { it.id.startsWith("stream_source_") && it.items.isNotEmpty() }

    /** The library's collections that hold something, for Home's Collections row. */
    fun collections(landing: LibraryLanding?): List<LibraryCollection> =
        landing?.collections.orEmpty().filter { (it.count ?: 1) > 0 }.distinctBy { it.ref }
}

/** The See all tile that ends Home's Favorites row: a poster-sized card with the count. */
@Composable
internal fun SeeAllCard(count: Int?, modifier: Modifier = Modifier, onFocus: () -> Unit = {}, onClick: () -> Unit) {
    val brand = LocalBrand.current
    Card(
        onClick = onClick,
        modifier = modifier.width(120.dp).aspectRatio(2f / 3f).tap(onClick).onFocusChanged { if (it.isFocused) onFocus() }
            .semantics { contentDescription = "See all favorites" }.testTag("favorites.seeAll"),
        shape = CardDefaults.shape(PosterShape),
        colors = CardDefaults.colors(containerColor = brand.surfaceRaised),
        scale = cardScale(),
        border = cardBorder(PosterShape),
        glow = cardGlow(),
    ) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("›", style = MaterialTheme.typography.headlineMedium, color = brand.text)
            Text("See all", style = MaterialTheme.typography.titleMedium, color = brand.text)
            if (count != null) Text(count.toString(), style = MaterialTheme.typography.bodyMedium, color = brand.textMuted)
        }
    }
}

/** A collection's card on Home: its poster with its name under it, opening the collection's page. */
@Composable
internal fun CollectionCard(c: LibraryCollection, modifier: Modifier = Modifier, onFocus: () -> Unit = {}, onClick: () -> Unit) {
    val brand = LocalBrand.current
    Column(modifier.width(120.dp)) {
        Card(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).tap(onClick).onFocusChanged { if (it.isFocused) onFocus() }
                .semantics { contentDescription = c.name },
            shape = CardDefaults.shape(PosterShape),
            colors = CardDefaults.colors(containerColor = brand.surface),
            scale = cardScale(),
            border = cardBorder(PosterShape),
            glow = cardGlow(),
        ) {
            Box(Modifier.fillMaxSize()) {
                Text(c.name, style = MaterialTheme.typography.titleSmall, color = brand.textMuted, modifier = Modifier.align(Alignment.Center).padding(12.dp), maxLines = 3)
                RemoteImage(c.poster, Modifier.fillMaxSize(), size = ArtSize.Poster)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(c.name, style = MaterialTheme.typography.bodySmall, color = brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        c.count?.let { Text(if (it == 1) "1 title" else "$it titles", style = MaterialTheme.typography.bodySmall, color = brand.textMuted, maxLines = 1) }
    }
}

/**
 * A collection's page (server 1.18.0): its wide artwork behind the name, the count and the
 * description (the hero band, as a title's page has it), then its titles as a poster grid.
 */
@Composable
fun CollectionScreen(ref: String, name: String) {
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val brand = LocalBrand.current
    val phone = LocalPhone.current
    var detail by remember(ref) { mutableStateOf<CollectionDetail?>(null) }
    var message by remember(ref) { mutableStateOf<String?>(null) }
    LaunchedEffect(client, ref) {
        nav.load { client.collection(ref) }.onSuccess { detail = it }.onFailure { message = it.message ?: "Couldn't load this collection." }
    }
    val d = detail
    if (d == null) {
        Centered(message ?: "Loading…")
        return
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(d) {
        if (phone) return@LaunchedEffect
        repeat(5) { withFrameNanos { }; if (runCatching { first.requestFocus() }.getOrDefault(false)) return@LaunchedEffect }
    }
    Box(Modifier.fillMaxSize()) {
        if (!d.backdrop.isNullOrBlank()) Backdrop(d.backdrop, heightFraction = 0.62f)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(gridWidth(phone)),
            modifier = Modifier.fillMaxSize().focusRestorer().testTag("collection.grid"),
            contentPadding = PaddingValues(start = Gutter, end = Gutter, top = 32.dp, bottom = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(if (phone) 12.dp else 20.dp),
            verticalArrangement = Arrangement.spacedBy(if (phone) 12.dp else 20.dp),
        ) {
            item(key = "hero", span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth(if (phone) 1f else 0.55f).padding(top = if (phone) 0.dp else 40.dp, bottom = 16.dp)) {
                    Text("COLLECTION", style = MaterialTheme.typography.labelMedium, color = brand.highlight)
                    Text(d.name.ifBlank { name }, style = MaterialTheme.typography.displaySmall, color = brand.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val count = d.count ?: d.items.size
                    Text(if (count == 1) "1 title" else "$count titles", style = MaterialTheme.typography.bodyLarge, color = brand.textMuted)
                    d.overview?.takeIf { it.isNotBlank() }?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = brand.text, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (d.items.isEmpty()) {
                item(key = "none", span = { GridItemSpan(maxLineSpan) }) {
                    Text("Nothing in this collection that you can watch.", style = MaterialTheme.typography.bodyLarge, color = brand.textMuted)
                }
            }
            val items = d.items.distinctBy { it.ref }
            items(items, key = { "c-${it.ref}" }) { item ->
                PosterCard(
                    item, onClick = { nav.open(Route.Detail(item.ref)) }, onFocus = {}, width = gridWidth(phone),
                    modifier = if (item == items.first()) Modifier.focusRequester(first) else Modifier,
                )
            }
        }
    }
}
