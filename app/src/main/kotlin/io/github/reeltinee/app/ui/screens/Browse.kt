package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import io.github.reeltinee.app.ui.touchWallColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.HomeRows
import io.github.reeltinee.app.api.ItemDetail
import io.github.reeltinee.app.api.LandingGenre
import io.github.reeltinee.app.api.LibraryCollection
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.LibraryLanding
import io.github.reeltinee.app.ui.ArtSize
import io.github.reeltinee.app.ui.Centered
import io.github.reeltinee.app.ui.ChoiceButton
import io.github.reeltinee.app.ui.ChoiceDialog
import io.github.reeltinee.app.ui.ChoiceButtonRow
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.LocalReturns
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.PhoneUnderlineTabs
import io.github.reeltinee.app.ui.PlaceActionWord
import io.github.reeltinee.app.ui.PlaceTab
import io.github.reeltinee.app.ui.Route
import io.github.reeltinee.app.ui.SidePanelInfo
import io.github.reeltinee.app.ui.TitleFacts
import io.github.reeltinee.app.ui.TvPlaceWallScaffold
import io.github.reeltinee.app.ui.WallPosterCard
import io.github.reeltinee.app.ui.focusFrameTarget
import io.github.reeltinee.app.ui.load
import io.github.reeltinee.app.ui.prefetchArt
import kotlinx.coroutines.flow.collectLatest
import java.time.Instant

enum class RowStyle { Posters, Wide, Channels }

@Immutable
data class BrowseRow(
    val key: String, val title: String, val items: List<LibraryItem>, val style: RowStyle,
    val count: Int? = null,
)

/** Sorting choices for Movies and Shows walls, matching the server's `sort` query parameter. */
enum class LibrarySort(val api: String, val label: String) {
    Title("title", "Title"),
    Added("added", "Recently added"),
    Year("year", "Year"),
    Rating("rating", "Rating"),
}

/** Pure helpers for the Movies and Shows flat-color walls (unit-tested). */
internal object LibraryWallModel {
    const val TAB_ALL = "__all"
    const val TAB_STREAM = "__stream"
    const val TAB_COMING_SOON = "__coming_soon"
    const val TAB_COLLECTIONS = "__collections"

    fun tabs(
        genres: List<LandingGenre>,
        hasStreamNow: Boolean,
        hasCollections: Boolean,
        hasComingSoon: Boolean = false,
    ): List<PlaceTab> = buildList {
        add(PlaceTab(TAB_ALL, "All"))
        genres.sortedByDescending { it.count ?: 0 }.distinctBy { it.name }.forEach { g ->
            if (g.name.isNotBlank()) add(PlaceTab("genre:${g.name}", g.name))
        }
        if (hasStreamNow) add(PlaceTab(TAB_STREAM, "Stream now"))
        if (hasComingSoon) add(PlaceTab(TAB_COMING_SOON, "Coming soon"))
        if (hasCollections) add(PlaceTab(TAB_COLLECTIONS, "Collections"))
    }

    fun genreForTab(tabKey: String): String? =
        if (tabKey.startsWith("genre:")) tabKey.removePrefix("genre:") else null

    fun nearEnd(scrolling: Boolean, last: Int?, count: Int): Boolean =
        scrolling && count > 0 && last != null && last >= count - 13

    private fun decadeOf(year: Int) = if (year < 1970) 0 else (year / 10) * 10

    fun decades(items: List<LibraryItem>): List<Int> =
        items.mapNotNull { it.year?.takeIf { y -> y >= 1900 }?.let(::decadeOf) }
            .distinct()
            .sortedDescending()

    fun applyFilters(
        items: List<LibraryItem>,
        savedRefs: Set<String>,
        savedOnly: Boolean,
        decade: Int?,
    ): List<LibraryItem> = items.filter { item ->
        val okSaved = !savedOnly || item.ref in savedRefs
        val okDecade = decade == null || item.year?.let(::decadeOf) == decade
        okSaved && okDecade
    }

    fun activeFilterCount(
        sort: LibrarySort,
        savedOnly: Boolean,
        decade: Int?,
        unwatchedOnly: Boolean = false,
    ): Int =
        (if (sort != LibrarySort.Title) 1 else 0) +
            (if (unwatchedOnly) 1 else 0) +
            (if (savedOnly) 1 else 0) +
            (if (decade != null) 1 else 0)
}

fun fraction(a: Instant, b: Instant, now: Instant): Float {
    val total = (b.toEpochMilli() - a.toEpochMilli()).toFloat()
    if (total <= 0) return 0f
    return ((now.toEpochMilli() - a.toEpochMilli()) / total).coerceIn(0f, 1f)
}

/**
 * The landing's Stream now shelves (Top rated to stream, then by genre), empty ones left out.
 * Curated lists (stream_source_) are Suggestions' Featured lists.
 */
fun streamRows(landing: LibraryLanding?): List<BrowseRow> =
    landing?.streamNow.orEmpty().filter { it.items.isNotEmpty() && !it.id.startsWith("stream_source_") }
        .map { BrowseRow("stream-${it.id}", it.title, it.items, RowStyle.Posters) }

/**
 * First shelves of a kind (Trending now, Top rated, Because you watched), kept for compatibility.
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

/** Saved shelf helper for movies or shows. */
fun favoritesShelf(favorites: List<LibraryItem>): List<BrowseRow> {
    val items = favorites.distinctBy { it.ref }
    return if (items.isEmpty()) emptyList() else listOf(BrowseRow("favorites", "Saved", items, RowStyle.Posters, items.size))
}

/**
 * Movies or Shows place on one flat tile color: All first, then the genres, Stream now, and
 * Collections along the top; one Filter button at the end of the line for sorting, Saved only, and
 * decade. TV puts the 6-across poster wall on the left and the darkened side panel on the right;
 * phone shows a 3-across poster wall.
 */
@Composable
fun LibraryScreen(path: String, key: String) {
    val brand = LocalBrand.current
    val nav = LocalNav.current
    val services = LocalServices.current
    val client = services.client
    val context = LocalContext.current
    val phone = LocalPhone.current
    val returns = LocalReturns.current
    val kind = if (path == "movies") "movie" else "series"
    val placeTitle = if (path == "movies") "Movies" else "Shows"
    val placeBg = if (path == "movies") brand.tileMovies else brand.tileShows

    var landingFailed by remember(key) { mutableStateOf(false) }
    var landingRetry by remember(key) { mutableStateOf(0) }
    var landing by remember(key) { mutableStateOf<LibraryLanding?>(null) }
    var savedRefs by remember(key) { mutableStateOf<Set<String>>(emptySet()) }
    var selectedTab by rememberSaveable(key) { mutableStateOf(LibraryWallModel.TAB_ALL) }
    var sortName by rememberSaveable(key) { mutableStateOf(LibrarySort.Title.name) }
    val sort = LibrarySort.entries.firstOrNull { it.name == sortName } ?: LibrarySort.Title
    var savedOnly by rememberSaveable(key) { mutableStateOf(false) }
    var unwatchedOnly by rememberSaveable(key) { mutableStateOf(false) }
    var selectedDecade by rememberSaveable(key) { mutableStateOf<Int?>(null) }
    var filterOpen by remember { mutableStateOf(false) }

    var items by remember(key) { mutableStateOf<List<LibraryItem>?>(null) }
    var nextCursor by remember(key) { mutableStateOf<String?>(null) }
    var loadingMore by remember(key) { mutableStateOf(false) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    var pageError by remember(key) { mutableStateOf<String?>(null) }
    var retryTick by remember(key) { mutableIntStateOf(0) }
    var moreRequested by remember(key) { mutableStateOf(false) }
    var savedNext by remember(key) { mutableStateOf<String?>(null) }
    var savedError by remember(key) { mutableStateOf<String?>(null) }

    val focus = remember(key) { FocusedCard() }
    LaunchedEffect(focus) { focus.settle() }
    val details = remember(key) { mutableStateMapOf<String, ItemDetail>() }

    LaunchedEffect(client, key, returns, landingRetry) {
        nav.load { client.landing(kind) }
            .onSuccess { landing = it; landingFailed = false }
            .onFailure { landingFailed = true }
    }

    // /favorites has its own cursor and order. Intersect it with the sorted library wall,
    // keeping each subsequent page behind a scroll or the Load more button.
    LaunchedEffect(client, key, returns, savedOnly, retryTick) {
        savedError = null
        savedNext = null
        if (!savedOnly) return@LaunchedEffect
        nav.load { client.favorites(kind, limit = 500) }
            .onSuccess { page ->
                savedRefs = page.items.map { it.ref }.toSet()
                savedNext = page.next?.takeIf { it.isNotEmpty() }
            }
            .onFailure { savedError = "Couldn't load saved titles." }
    }

    val streamItems = remember(landing) {
        streamRows(landing).flatMap { it.items }.distinctBy { it.ref }
    }
    val comingSoonItems = remember(landing) {
        landing?.comingSoon?.items.orEmpty().distinctBy { it.ref }
    }
    val collections = remember(landing) { FavoritesModel.collections(landing) }
    val tabs = remember(landing, streamItems, comingSoonItems, collections) {
        LibraryWallModel.tabs(
            genres = landing?.genres.orEmpty(),
            hasStreamNow = streamItems.isNotEmpty(),
            hasCollections = collections.isNotEmpty(),
            hasComingSoon = comingSoonItems.isNotEmpty(),
        )
    }

    // Load titles whenever tab (All or a genre), sort, unwatched, or retry changes.
    // Clear previous tab/sort results immediately so failures never leave stale posters behind.
    val genre = LibraryWallModel.genreForTab(selectedTab)
    val isLandingTab = selectedTab == LibraryWallModel.TAB_STREAM ||
        selectedTab == LibraryWallModel.TAB_COMING_SOON ||
        selectedTab == LibraryWallModel.TAB_COLLECTIONS
    LaunchedEffect(client, key, genre, sort, unwatchedOnly, selectedDecade, selectedTab, retryTick) {
        items = null
        error = null
        pageError = null
        nextCursor = null
        focus.value = null
        if (isLandingTab) return@LaunchedEffect
        nav.load { client.titles(path, sort.api, genre = genre, limit = 60, unwatched = unwatchedOnly, decade = selectedDecade) }
            .onSuccess { page ->
                items = page.items.distinctBy { it.ref }
                nextCursor = page.next?.takeIf { it.isNotEmpty() }
                prefetchArt(context, services, page.items.take(24).map { it.image }, ArtSize.Poster)
            }
            .onFailure {
                items = emptyList()
                error = it.message ?: "Couldn't load ${placeTitle.lowercase()}."
            }
    }

    val rawItems = when (selectedTab) {
        LibraryWallModel.TAB_STREAM -> streamItems
        LibraryWallModel.TAB_COMING_SOON -> comingSoonItems
        LibraryWallModel.TAB_COLLECTIONS -> emptyList()
        else -> items.orEmpty()
    }
    val shownItems = remember(rawItems, savedRefs, savedOnly, selectedDecade) {
        LibraryWallModel.applyFilters(rawItems, savedRefs, savedOnly, selectedDecade)
    }
    val shelves = remember(landing, selectedTab, shownItems) {
        if (selectedTab != LibraryWallModel.TAB_STREAM) emptyList() else {
            val matching = shownItems.mapTo(hashSetOf()) { it.ref }
            streamRows(landing).mapNotNull { row ->
                val titles = row.items.filter { it.ref in matching }.distinctBy { it.ref }
                if (titles.isEmpty()) null else row.copy(items = titles)
            }
        }
    }
    // Use the whole library's facets, falling back to the loaded titles on earlier servers.
    var knownDecades by remember(key) { mutableStateOf(emptyList<Int>()) }
    LaunchedEffect(rawItems) {
        knownDecades = (knownDecades + LibraryWallModel.decades(rawItems)).distinct().sortedDescending()
    }
    val decades = landing?.decades?.map { it.decade }?.ifEmpty { null } ?: knownDecades
    val activeFilters = LibraryWallModel.activeFilterCount(
        if (isLandingTab) LibrarySort.Title else sort, savedOnly, selectedDecade, !isLandingTab && unwatchedOnly,
    )
    val filterLabel = if (activeFilters > 0) "Filter · $activeFilters" else "Filter"

    // Fetch full details (backdrop, logo, runtime, overview) 120 ms after TV focus rests.
    val leadItem = if (selectedTab == LibraryWallModel.TAB_COLLECTIONS) null else shownItems.firstOrNull()
    val leadCollection = if (selectedTab == LibraryWallModel.TAB_COLLECTIONS) collections.firstOrNull() else null
    LaunchedEffect(focus, leadItem) {
        if (phone) return@LaunchedEffect
        snapshotFlow { (focus.rested as? LibraryItem) ?: leadItem }.collectLatest { item ->
            if (item == null || item.isChannel || details.containsKey(item.ref)) return@collectLatest
            nav.load { client.item(item.ref) }.onSuccess { details[item.ref] = it }
        }
    }

    val panelInfo: SidePanelInfo? = when {
        selectedTab == LibraryWallModel.TAB_COLLECTIONS -> {
            val col = (focus.rested as? LibraryCollection) ?: leadCollection
            col?.let { c ->
                val cnt = c.count?.let { if (it == 1) "1 title" else "$it titles" }
                SidePanelInfo(
                    key = "col:${c.ref}",
                    title = c.name,
                    wideImage = c.poster,
                    facts = cnt,
                    overview = "Open this collection to browse all its titles.",
                )
            }
        }
        else -> {
            val item = (focus.rested as? LibraryItem)?.takeIf { it in shownItems } ?: leadItem
            item?.let { i ->
                val d = details[i.ref]
                SidePanelInfo(
                    key = i.ref,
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
    }

    if (filterOpen) {
        val firstChoice = remember { FocusRequester() }
        ChoiceDialog("Sort & filter", onDismiss = { filterOpen = false }) {
            if (!isLandingTab) {
                Text("Sort by", style = MaterialTheme.typography.titleSmall, color = brand.textMuted)
                ChoiceButtonRow {
                    LibrarySort.entries.forEachIndexed { idx, s ->
                        val mark = if (s == sort) "✓ " else ""
                        ChoiceButton("$mark${s.label}", if (idx == 0) firstChoice else null) {
                            sortName = s.name
                            filterOpen = false
                        }
                    }
                }
                Text("Filter", style = MaterialTheme.typography.titleSmall, color = brand.textMuted)
            }
            ChoiceButtonRow {
                if (!isLandingTab) {
                    ChoiceButton(if (unwatchedOnly) "✓ Unwatched" else "Unwatched") {
                        unwatchedOnly = !unwatchedOnly
                        filterOpen = false
                    }
                }
                ChoiceButton(if (savedOnly) "✓ Saved only" else "Saved only", firstChoice.takeIf { isLandingTab }) {
                    savedOnly = !savedOnly
                    filterOpen = false
                }
            }
            if (decades.size > 1 || selectedDecade != null) {
                Text("Decade", style = MaterialTheme.typography.titleSmall, color = brand.textMuted)
                ChoiceButtonRow {
                    ChoiceButton(if (selectedDecade == null) "✓ All years" else "All years") {
                        selectedDecade = null
                        filterOpen = false
                    }
                    decades.forEach { dec ->
                        val label = if (dec == 0) "Older" else "${dec}s"
                        ChoiceButton(if (selectedDecade == dec) "✓ $label" else label) {
                            selectedDecade = dec
                            filterOpen = false
                        }
                    }
                }
            }
            ChoiceButtonRow {
                if (activeFilters > 0) {
                    ChoiceButton("Reset filters") {
                        sortName = LibrarySort.Title.name
                        unwatchedOnly = false
                        savedOnly = false
                        selectedDecade = null
                        filterOpen = false
                    }
                }
                ChoiceButton("Done") { filterOpen = false }
            }
        }
    }

    val gridState = rememberLazyGridState()
    val hasNext = (nextCursor != null && !isLandingTab) || (savedOnly && savedNext != null)
    // Only actual movement can request a page. Recomposition after a response, including
    // a fully filtered page, must never advance either cursor by itself.
    LaunchedEffect(gridState, selectedTab, savedOnly, selectedDecade, sort, unwatchedOnly) {
        var previousIndex = gridState.firstVisibleItemIndex
        var previousOffset = gridState.firstVisibleItemScrollOffset
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                val forward = index > previousIndex || (index == previousIndex && offset > previousOffset)
                previousIndex = index
                previousOffset = offset
                val layout = gridState.layoutInfo
                val count = layout.totalItemsCount - 1 // exclude the footer
                val last = layout.visibleItemsInfo.lastOrNull()?.index
                if (!loadingMore && pageError == null && (nextCursor != null || savedNext != null) &&
                    LibraryWallModel.nearEnd(forward && gridState.isScrollInProgress, last, count)) moreRequested = true
            }
    }
    LaunchedEffect(moreRequested, genre, sort, unwatchedOnly, selectedTab, selectedDecade, savedOnly) {
        if (!moreRequested) return@LaunchedEffect
        loadingMore = true
        pageError = null
        try {
            val savedCursor = savedNext.takeIf { savedOnly }
            val cursor = savedCursor ?: nextCursor ?: return@LaunchedEffect
            nav.load {
                if (savedCursor != null) client.favorites(kind, cursor, limit = 500)
                else client.titles(path, sort.api, genre = genre, cursor = cursor, limit = 60, unwatched = unwatchedOnly, decade = selectedDecade)
            }.onSuccess { page ->
                val next = page.next?.takeIf { it.isNotEmpty() && it != cursor }
                if (savedCursor != null) {
                    savedRefs = savedRefs + page.items.map { it.ref }
                    savedNext = next
                } else {
                    items = (items.orEmpty() + page.items).distinctBy { it.ref }
                    nextCursor = next
                }
            }.onFailure { pageError = "Couldn't load more ${placeTitle.lowercase()}." }
        } finally {
            loadingMore = false
            moreRequested = false
        }
    }

    val wallError = error ?: savedError ?: pageError?.takeIf { shownItems.isEmpty() }
    val emptyPage = hasNext && shownItems.isEmpty()
    val moreLabel = when {
        wallError != null || pageError != null -> "Try again"
        loadingMore -> "Loading…"
        else -> "Load more"
    }
    fun retryWall() {
        if (error != null || savedError != null) retryTick++ else moreRequested = true
    }
    val emptyMessage = when {
        wallError != null -> wallError
        emptyPage -> "No matches on this page."
        items == null && !isLandingTab -> "Loading…"
        unwatchedOnly || savedOnly || selectedDecade != null -> "No matching ${placeTitle.lowercase()} for this filter."
        selectedTab == LibraryWallModel.TAB_COMING_SOON -> "Nothing coming soon."
        selectedTab == LibraryWallModel.TAB_COLLECTIONS -> "No collections yet."
        path == "movies" -> "No movies on your server yet."
        else -> "No shows on your server yet."
    }

    @Composable
    fun landingError() {
        if (landingFailed) {
            PlaceActionWord("Couldn't load all tabs. Try again", active = true, phone = phone,
                onClick = { landingRetry++ }, modifier = Modifier.padding(horizontal = 16.dp).testTag("library.retryTabs"))
        }
    }

    if (phone) {
        Column(Modifier.fillMaxSize().background(placeBg)) {
            landingError()
            PhoneUnderlineTabs(
                tabs = tabs,
                selectedTab = selectedTab,
                onSelectTab = { selectedTab = it },
                trailing = if (selectedTab != LibraryWallModel.TAB_COLLECTIONS) {
                    {
                        PlaceActionWord(
                            label = filterLabel,
                            active = activeFilters > 0,
                            phone = true,
                            onClick = { filterOpen = true },
                            modifier = Modifier.testTag("library.filter"),
                        )
                    }
                } else null,
            )
            if (selectedTab == LibraryWallModel.TAB_COLLECTIONS) {
                if (collections.isEmpty()) {
                    Centered(emptyMessage)
                } else {
                    LazyVerticalGrid(
                        columns = touchWallColumns(3),
                        modifier = Modifier.fillMaxSize().testTag("library.grid"),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        itemsIndexed(collections, key = { _, c -> "col-${c.ref}" }) { _, c ->
                            WallPosterCard(
                                item = LibraryItem(ref = c.ref, kind = "collection", title = c.name, image = c.poster),
                                phone = true,
                                focusKey = "col-${c.ref}",
                                caption = c.name,
                                onClick = { nav.open(Route.Collection(c.ref, c.name)) },
                            )
                        }
                    }
                }
            } else if (wallError != null || emptyPage) {
                Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(emptyMessage, style = MaterialTheme.typography.bodyLarge, color = brand.text)
                    Spacer(Modifier.height(12.dp))
                    PlaceActionWord(moreLabel, active = true, phone = true, onClick = ::retryWall)
                }
            } else if (shownItems.isEmpty()) {
                Centered(emptyMessage)
            } else {
                LazyVerticalGrid(
                    state = gridState,
                    columns = touchWallColumns(3),
                    modifier = Modifier.fillMaxSize().testTag("library.grid"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    libraryPosters(shownItems, shelves) { _, item, posterKey ->
                        WallPosterCard(
                            item = item,
                            phone = true,
                            focusKey = posterKey,
                            onClick = { rect -> nav.open(Route.Detail(item.ref, rect)) },
                        )
                    }
                    if (hasNext || pageError != null) {
                        item(key = "page-error", span = { GridItemSpan(maxLineSpan) }) {
                            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                pageError?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = brand.text) }
                                Spacer(Modifier.height(8.dp))
                                PlaceActionWord(moreLabel, active = true, phone = true, onClick = ::retryWall)
                            }
                        }
                    }
                }
            }
        }
        return
    }

    // TV layout: 6-across poster wall on the left + fixed 305 dp darkened right side panel.
    val firstCard = remember(key) { FocusRequester() }
    val tabsFocus = remember(key) { FocusRequester() }
    val filterFocus = remember(key) { FocusRequester() }
    var focusedOnce by remember(key) { mutableStateOf(false) }
    val hasWallItems = if (selectedTab == LibraryWallModel.TAB_COLLECTIONS) collections.isNotEmpty() else shownItems.isNotEmpty() && error == null

    // The first card may have scrolled out of composition. Let the grid restore its own focus.
    val downTarget = when {
        wallError != null || emptyPage -> firstCard
        hasWallItems -> FocusRequester.Default
        else -> FocusRequester.Cancel
    }
    LaunchedEffect(hasWallItems, selectedTab) {
        if (!hasWallItems) {
            // Empty wall: keep TV focus safely on the active tab so Down never hits an unattached requester.
            withFrameNanos { }
            runCatching { tabsFocus.requestFocus() }
            return@LaunchedEffect
        }
        if (focusedOnce) return@LaunchedEffect
        repeat(6) {
            withFrameNanos { }
            if (runCatching { firstCard.requestFocus() }.getOrDefault(false)) {
                focusedOnce = true
                return@LaunchedEffect
            }
        }
    }

    TvPlaceWallScaffold(
        title = placeTitle,
        background = placeBg,
        tabs = tabs,
        selectedTab = selectedTab,
        onSelectTab = {
            selectedTab = it
            focus.value = null
        },
        tabsFocusRequester = tabsFocus,
        wallFocusRequester = downTarget,
        trailingAction = if (selectedTab != LibraryWallModel.TAB_COLLECTIONS) {
            { frame ->
                PlaceActionWord(
                    label = filterLabel,
                    active = activeFilters > 0,
                    phone = false,
                    onClick = { filterOpen = true },
                    modifier = Modifier
                        .focusRequester(filterFocus)
                        .focusFrameTarget("library.filter", 8.dp, frame)
                        .focusProperties { down = downTarget }
                        .testTag("library.filter"),
                )
            }
        } else null,
        panel = panelInfo,
        emptyPanelText = emptyMessage,
    ) { frame ->
        Column(Modifier.fillMaxSize()) {
            landingError()
            if (selectedTab == LibraryWallModel.TAB_COLLECTIONS) {
                if (collections.isEmpty()) {
                    Centered(emptyMessage)
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(6),
                        modifier = Modifier.fillMaxSize().focusRestorer().testTag("library.grid"),
                        contentPadding = PaddingValues(start = 36.dp, end = 18.dp, top = 12.dp, bottom = 36.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(collections, key = { _, c -> "col-${c.ref}" }) { idx, c ->
                            val mod = if (idx == 0) Modifier.focusRequester(firstCard) else Modifier
                            WallPosterCard(
                                item = LibraryItem(ref = c.ref, kind = "collection", title = c.name, image = c.poster),
                                phone = false,
                                focusKey = "col-${c.ref}",
                                focusFrame = frame,
                                caption = c.name,
                                onFocus = { focus.value = c },
                                onClick = { nav.open(Route.Collection(c.ref, c.name)) },
                                modifier = mod.focusProperties { if (idx < 6) up = tabsFocus },
                            )
                        }
                    }
                }
            } else if (wallError != null || emptyPage) {
                Column(Modifier.fillMaxSize().padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(emptyMessage, style = MaterialTheme.typography.bodyLarge, color = brand.text)
                    Spacer(Modifier.height(12.dp))
                    PlaceActionWord(
                        label = moreLabel,
                        active = true,
                        phone = false,
                        onClick = ::retryWall,
                        modifier = Modifier.focusRequester(firstCard).focusFrameTarget("library.retry", 8.dp, frame).focusProperties { up = tabsFocus },
                    )
                }
            } else if (shownItems.isEmpty()) {
                Centered(emptyMessage)
            } else {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(6),
                    modifier = Modifier.fillMaxSize().focusRestorer().testTag("library.grid"),
                    contentPadding = PaddingValues(start = 36.dp, end = 18.dp, top = 12.dp, bottom = 36.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    libraryPosters(shownItems, shelves) { idx, item, posterKey ->
                        val mod = if (idx == 0) Modifier.focusRequester(firstCard) else Modifier
                        WallPosterCard(
                            item = item,
                            phone = false,
                            focusKey = posterKey,
                            focusFrame = frame,
                            onFocus = { focus.value = item },
                            onClick = { rect -> nav.open(Route.Detail(item.ref, rect)) },
                            modifier = mod.focusProperties { if (idx < 6) up = tabsFocus },
                        )
                    }
                    if (hasNext || pageError != null) {
                        item(key = "page-error", span = { GridItemSpan(maxLineSpan) }) {
                            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                pageError?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = brand.text) }
                                Spacer(Modifier.height(8.dp))
                                PlaceActionWord(
                                    label = moreLabel,
                                    active = true,
                                    phone = false,
                                    onClick = ::retryWall,
                                    modifier = Modifier.focusFrameTarget("library.pageRetry", 8.dp, frame),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Rows scrolled up under a header fade out instead of being cut through their titles. */
fun Modifier.fadeTop(): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        if (size.height <= 0f) return@drawWithContent
        drawRect(Brush.verticalGradient(0f to Color.Transparent, 48.dp.toPx() / size.height to Color.Black), blendMode = BlendMode.DstIn)
    }


/** A stream can belong to several named shelves. Keep a separate lazy key for each occurrence. */
private fun LazyGridScope.libraryPosters(
    titles: List<LibraryItem>,
    shelves: List<BrowseRow>,
    card: @Composable (Int, LibraryItem, String) -> Unit,
) {
    if (shelves.isEmpty()) {
        itemsIndexed(titles, key = { _, i -> i.ref }) { index, item -> card(index, item, item.ref) }
        return
    }
    shelves.forEachIndexed { shelf, row ->
        item(key = "heading-$shelf", span = { GridItemSpan(maxLineSpan) }) {
            Text(row.title, color = LocalBrand.current.text, style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(vertical = 6.dp))
        }
        itemsIndexed(row.items, key = { _, i -> "$shelf-${i.ref}" }) { index, item ->
            card(if (shelf == 0) index else index + 6, item, "$shelf-${item.ref}")
        }
    }
}
