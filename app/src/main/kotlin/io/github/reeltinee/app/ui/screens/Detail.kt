package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import io.github.reeltinee.app.api.CastPerson
import io.github.reeltinee.app.api.ItemDetail
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.scheduledBy
import io.github.reeltinee.app.api.shownPeople
import io.github.reeltinee.app.ui.ArtSize
import io.github.reeltinee.app.ui.Backdrop
import io.github.reeltinee.app.ui.Centered
import io.github.reeltinee.app.ui.ChoiceButton
import io.github.reeltinee.app.ui.Format
import io.github.reeltinee.app.ui.Gutter
import io.github.reeltinee.app.ui.LiveBadge
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.Play
import io.github.reeltinee.app.ui.PosterCard
import io.github.reeltinee.app.ui.ProgressLine
import io.github.reeltinee.app.ui.RemoteImage
import io.github.reeltinee.app.ui.Route
import io.github.reeltinee.app.ui.Shelf
import io.github.reeltinee.app.ui.WideCard
import io.github.reeltinee.app.ui.load
import io.github.reeltinee.app.ui.sideRoom
import io.github.reeltinee.app.ui.tap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A film or show, as Apple TV's title pages are: its art fills the screen,
 * its logo art is the title (its name when it has none), one primary button (Play, or "Resume
 * S1 · E4") with Favorite beside it, then on a TV a show's seasons down the left and that
 * season's episodes on the right, the cast as round photos, and More like this.
 */
@Composable
fun DetailScreen(ref: String) {
    val mayReport = !io.github.reeltinee.app.ui.LocalKids.current && io.github.reeltinee.app.ui.LocalPermissions.current?.reportProblems != false
    val brand = LocalBrand.current
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val scope = rememberCoroutineScope()
    val phone = LocalPhone.current
    var detail by remember(ref) { mutableStateOf<ItemDetail?>(null) }
    var error by remember(ref) { mutableStateOf<String?>(null) }
    var similar by remember(ref) { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var seasons by remember(ref) { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var season by remember(ref) { mutableStateOf<LibraryItem?>(null) }
    var episodes by remember(ref) { mutableStateOf<List<LibraryItem>>(emptyList()) }
    // Each episode's details (story, air date, runtime, where it was left), asked as its row shows.
    val states = remember(ref) { mutableStateMapOf<String, ItemDetail>() }
    // Four details asks at a time across the rows, so a fast scroll doesn't flood the source.
    val gate = remember(ref) { Semaphore(4) }
    var next by remember(ref) { mutableStateOf<LibraryItem?>(null) }
    var reporting by remember(ref) { mutableStateOf(false) }
    val primary = remember { FocusRequester() }

    LaunchedEffect(ref) {
        nav.load { client.item(ref) }.onSuccess { detail = it }.onFailure { error = it.message ?: "Couldn't load this title." }
        val d = detail ?: return@LaunchedEffect
        if (d.kind == "series") {
            nav.load { client.seasons(ref) }.onSuccess { seasons = it; season = it.firstOrNull() }
            nav.load { client.nextEpisode(ref) }.onSuccess { next = it.item }
        }
        nav.load { client.similar(ref) }.onSuccess { similar = it }
    }
    LaunchedEffect(season?.ref) {
        // The previous season's episodes go at once: they mustn't stay playable under this season's heading.
        episodes = emptyList()
        val s = season ?: return@LaunchedEffect
        nav.load { client.episodes(ref, s.ref) }.onSuccess { episodes = it }
    }
    // Up next, worked out apart from the page: an episode's details arriving redraws the page
    // only when they change which episode it is or where it resumes.
    val upState = remember(ref) {
        derivedStateOf { if (detail?.kind == "series") TitlePage.upNext(next, episodes, states, season?.number?.toInt()) else null }
    }
    val up by upState
    val upTotal by remember(ref) { derivedStateOf { upState.value?.let { TitlePage.totalMs(it.episode, states[it.episode.ref]) } } }
    // Up next's own details (its runtime for the bar), even when its row isn't on screen.
    up?.episode?.ref?.let { EpisodeDetails(it, states, gate) }

    Box(Modifier.fillMaxSize().background(brand.background)) {
        val d = detail
        if (d == null) {
            Centered(error ?: "Loading…")
            return@Box
        }
        // Favorite and Mark watched flip at once and save in turn; the saves outlive the page.
        val saveScope = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycleScope
        val favorite = remember(d.ref) { InstantToggle(d.favorite == true, TitlePage.FAVORITE_FAILED) { client.setFavorite(d.ref, it) } }
        val watched = remember(d.ref) { InstantToggle(d.played == true, TitlePage.WATCHED_FAILED) { client.setPlayed(d.ref, it) } }
        val playedNow = if (d.kind == "movie") watched.shown else d.played == true
        // A moment on the page warms up what its Play would start.
        TitlePage.warmTarget(d.kind, d.ref, if (playedNow) 0L else (d.resumeSeconds ?: 0) * 1000, up)?.let { (r, at) ->
            io.github.reeltinee.app.ui.WarmPlay(r, at, io.github.reeltinee.app.playback.PlayWarmup.DETAIL_DWELL_MS)
        }
        val seasonNumber = season?.number?.toInt()
        val playEpisode = { e: LibraryItem, at: Long -> nav.open(Route.Player(Play.Title(e.ref, e.title, d.title, at, e.image, episode = true))) }
        Backdrop(d.backdrop ?: d.image, heightFraction = 1f)
        LazyColumn(Modifier.fillMaxSize().focusRestorer(), contentPadding = PaddingValues(top = 48.dp, bottom = 48.dp)) {
            item(key = "head") {
                Column(Modifier.padding(start = Gutter, end = sideRoom(380.dp)).fillMaxWidth()) {
                    Text(if (d.kind == "series") "SHOW" else if (d.kind == "episode") "EPISODE" else "FILM", style = MaterialTheme.typography.labelMedium, color = brand.highlight)
                    Spacer(Modifier.height(6.dp))
                    TitleArt(d)
                    val meta = listOfNotNull(
                        d.year?.toString(),
                        d.runtimeSeconds?.let { Format.minutes(it * 1000) },
                        d.genres?.take(2)?.joinToString(", "),
                        Format.rating(d.ratings?.imdb),
                    ).joinToString("  ·  ")
                    scheduledBy(d.owner, d.mine)?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = brand.textMuted)
                    }
                    Text(meta, style = MaterialTheme.typography.titleSmall, color = brand.textMuted)
                    if (d.streams == true) {
                        Text(STREAMS_LINE, style = MaterialTheme.typography.bodyMedium, color = brand.textMuted)
                    }
                    Spacer(Modifier.height(14.dp))
                    d.overview?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = brand.text, maxLines = 4, overflow = TextOverflow.Ellipsis) }
                    Spacer(Modifier.height(24.dp))
                    // The one primary button, then the quieter ones: From the start, Favorite, Mark watched.
                    val resume = if (playedNow) 0L else (d.resumeSeconds ?: 0) * 1000
                    TitleActions(Modifier.focusRestorer()) {
                        when {
                            d.kind == "series" -> {
                                // Without /next, upNext falls back to the loaded episodes (the first unwatched,
                                // else the first); with none loaded yet the button shows it can't play.
                                val u = up
                                ActionButton(
                                    TitlePage.primaryLabel(u?.resumeMs ?: 0, u?.let { TitlePage.code(it.season, it.episode.number?.toInt()) }.orEmpty(), u?.again == true),
                                    Icons.Filled.PlayArrow, primary = true, enabled = u != null, modifier = Modifier.focusRequester(primary),
                                ) { u?.let { playEpisode(it.episode, it.resumeMs) } }
                            }
                            resume > 0 -> {
                                val code = if (d.kind == "episode") TitlePage.code(d.season?.toInt(), d.number?.toInt()) else ""
                                ActionButton(TitlePage.primaryLabel(resume, code), Icons.Filled.PlayArrow, primary = true, modifier = Modifier.focusRequester(primary)) {
                                    nav.open(Route.Player(Play.Title(d.ref, d.title, null, resume, d.image, episode = d.kind == "episode")))
                                }
                                ActionButton("From the start", Icons.Outlined.Replay) { nav.open(Route.Player(Play.Title(d.ref, d.title, null, 0, d.image, episode = d.kind == "episode"))) }
                            }
                            else -> ActionButton("Play", Icons.Filled.PlayArrow, primary = true, modifier = Modifier.focusRequester(primary)) {
                                nav.open(Route.Player(Play.Title(d.ref, d.title, null, 0, d.image, episode = d.kind == "episode")))
                            }
                        }
                        // "Favorite", whether on or not (the app's name for My List); the heart says which.
                        val fav = favorite.shown
                        ActionButton(
                            "Favorite", if (fav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            modifier = Modifier.semantics { stateDescription = if (fav) "In your favorites" else "Not in your favorites" },
                        ) { favorite.toggle(saveScope) { nav.onError(it) } }
                        if (d.kind == "movie") {
                            val played = watched.shown
                            ActionButton(if (played) "Watched" else "Mark watched", if (played) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle) {
                                watched.toggle(saveScope) { nav.onError(it) }
                            }
                        }
                    }
                    (favorite.error ?: watched.error)?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = brand.accentText)
                    }
                    // How far through and how long is left, under the button that resumes it.
                    val at = if (d.kind == "series") up?.resumeMs ?: 0 else resume
                    val total = if (d.kind == "series") upTotal else d.runtimeSeconds?.times(1000)
                    if (at > 0 && total != null && total > at) {
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.width(240.dp).clip(RoundedCornerShape(2.dp))) { ProgressLine(at.toFloat() / total) }
                            Spacer(Modifier.width(10.dp))
                            Text("${Format.minutes(total - at)} left", style = MaterialTheme.typography.bodySmall, color = brand.textMuted)
                        }
                    }
                    // Kids report nothing to the people who run the media (client-api.md).
                    if (d.reportIssue && mayReport) {
                        Spacer(Modifier.height(12.dp))
                        ChoiceButton("Report a problem") { reporting = true }
                    }
                }
            }
            if (seasons.isNotEmpty()) {
                if (phone) {
                    // A phone keeps the simpler layout: seasons as chips, then the season's episodes in a row.
                    item(key = "season-chips") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = Gutter, vertical = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(seasons.distinctBy { it.ref }, key = { it.ref }) { s ->
                                SeasonChip(TitlePage.seasonName(s), s.ref == season?.ref) { season = s }
                            }
                        }
                    }
                    item(key = "episode-row") {
                        Shelf(season?.let { TitlePage.seasonName(it) } ?: "Episodes") {
                            items(episodes.distinctBy { it.ref }, key = { it.ref }) { e ->
                                EpisodeDetails(e.ref, states, gate)
                                WideCard(
                                    title = "${e.number?.toInt()?.let { "$it. " } ?: ""}${e.title}",
                                    subtitle = TitlePage.episodeFacts(e, states[e.ref]),
                                    image = e.image,
                                    onClick = { playEpisode(e, TitlePage.resumeMs(e, states[e.ref])) },
                                    onFocus = {},
                                    progress = TitlePage.progress(e, states[e.ref]),
                                )
                            }
                        }
                    }
                } else {
                    item(key = "seasons-episodes") {
                        SeasonsAndEpisodes(
                            seasons.distinctBy { it.ref }, season, episodes.distinctBy { it.ref }, states, gate, seasonNumber,
                            onSeason = { season = it }, onPlay = { e -> playEpisode(e, TitlePage.resumeMs(e, states[e.ref])) },
                        )
                    }
                }
            }
            val people = d.shownPeople
            if (people.isNotEmpty()) {
                item(key = "cast") {
                    Spacer(Modifier.height(16.dp))
                    Shelf("Cast", Modifier.focusRestorer(), art = remember(people) { people.take(16).map { it.image } }, artSize = ArtSize.Face) {
                        items(people.distinctBy { it.name + "|" + it.caption }, key = { it.name + "|" + it.caption }) { p -> CastCircle(p) }
                    }
                }
            }
            if (similar.isNotEmpty()) {
                item(key = "similar") {
                    Spacer(Modifier.height(16.dp))
                    val list = remember(similar) { similar.distinctBy { it.ref } }
                    Shelf("More like this", Modifier.focusRestorer(), art = remember(list) { list.take(16).map { it.image } }) {
                        items(list, key = { it.ref }) { s -> PosterCard(s, onClick = { nav.open(Route.Detail(s.ref)) }, onFocus = {}) }
                    }
                }
            }
        }
        if (reporting && d.reportIssue && mayReport) ReportProblem(d.ref) { reporting = false }
        LaunchedEffect(d.ref) { if (!phone) runCatching { primary.requestFocus() } }
    }
}

/**
 * The page's title: the logo art when the title has one, in a box of one size while it comes so
 * nothing under it moves; its name when it has none or the logo fails to load.
 */
@Composable
private fun TitleArt(d: ItemDetail) {
    val brand = LocalBrand.current
    val logo = d.logo?.takeIf { it.isNotBlank() }
    var failed by remember(logo) { mutableStateOf(false) }
    if (logo == null || failed) {
        Text(d.title, style = MaterialTheme.typography.displayMedium, color = brand.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        return
    }
    val s = LocalServices.current
    val context = LocalContext.current
    AsyncImage(
        model = remember(logo) {
            ImageRequest.Builder(context).data(s.client.url(logo))
                .size(ArtSize.TitleLogo.width, ArtSize.TitleLogo.height).precision(Precision.INEXACT).build()
        },
        imageLoader = s.images,
        contentDescription = d.title,
        contentScale = ContentScale.Fit,
        alignment = Alignment.CenterStart,
        onError = { failed = true },
        modifier = Modifier.testTag("title-logo").widthIn(max = 420.dp).fillMaxWidth().height(120.dp),
    )
}

/**
 * A show's seasons down the left (Select shows one) and that season's episodes on the right,
 * each with its picture, code, air date, runtime, story and progress. Focus moves between them
 * with Left and Right, and each side comes back to where it was.
 */
@Composable
private fun SeasonsAndEpisodes(
    seasons: List<LibraryItem>, season: LibraryItem?, episodes: List<LibraryItem>,
    states: MutableMap<String, ItemDetail>, gate: Semaphore, seasonNumber: Int?,
    onSeason: (LibraryItem) -> Unit, onPlay: (LibraryItem) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(EPISODES_HEIGHT).padding(start = Gutter, end = Gutter, top = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        LazyColumn(Modifier.width(200.dp).fillMaxHeight().focusRestorer(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(seasons, key = { it.ref }) { s -> SeasonRow(TitlePage.seasonName(s), s.ref == season?.ref) { onSeason(s) } }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxHeight().focusRestorer(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 12.dp),
        ) {
            items(episodes, key = { it.ref }) { e ->
                EpisodeDetails(e.ref, states, gate)
                EpisodeRow(e, states, seasonNumber) { onPlay(e) }
            }
        }
    }
}

/** The two panes' height: room for three episodes on a TV, scrolling within. */
private val EPISODES_HEIGHT = 420.dp

/** A season in the left pane: the chosen one in the accent color; focus outlines, never resizes. */
@Composable
private fun SeasonRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val brand = LocalBrand.current
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().tap(onClick).semantics { if (selected) stateDescription = "Shown" },
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) brand.surfaceRaised.copy(alpha = 0.9f) else Color.Transparent,
            contentColor = if (selected) brand.accentText else brand.text,
            focusedContainerColor = brand.focus, focusedContentColor = brand.background,
        ),
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
    }
}

/**
 * Asks for episode [ref]'s details once its row (or up next) is composed, through [gate]. A row
 * scrolled away stops its ask; the page leaving stops them all.
 */
@Composable
private fun EpisodeDetails(ref: String, states: MutableMap<String, ItemDetail>, gate: Semaphore) {
    val client = LocalServices.current.client
    LaunchedEffect(ref) {
        if (states.containsKey(ref)) return@LaunchedEffect
        gate.withPermit {
            try {
                states[ref] = client.item(ref)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Its row shows the list's facts without them.
            }
        }
    }
}

/**
 * An episode in the right pane: picture with its code plate and progress, then its name, facts
 * and story. Select plays it. Reads its own entry of [states], so another episode's details
 * arriving doesn't redraw it.
 */
@Composable
private fun EpisodeRow(e: LibraryItem, states: Map<String, ItemDetail>, seasonNumber: Int?, onClick: () -> Unit) {
    val brand = LocalBrand.current
    val state = states[e.ref]
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().tap(onClick),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(focusedBorder = androidx.tv.material3.Border(BorderStroke(2.dp, brand.focus), shape = shape)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = brand.background.copy(alpha = 0.55f), contentColor = brand.text,
            focusedContainerColor = brand.surface.copy(alpha = 0.9f), focusedContentColor = brand.text,
        ),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.Top) {
            Box(Modifier.width(192.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(brand.surface)) {
                RemoteImage(e.image, Modifier.fillMaxSize(), size = ArtSize.Wide)
                TitlePage.plate(seasonNumber ?: e.season?.toInt(), e.number?.toInt())?.let {
                    LiveBadge(it, Modifier.align(Alignment.TopStart).padding(6.dp), live = false)
                }
                TitlePage.progress(e, state)?.let { ProgressLine(it, Modifier.align(Alignment.BottomCenter)) }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(e.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                TitlePage.episodeFacts(e, state)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = brand.textMuted, maxLines = 1) }
                state?.overview?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * Someone in the title: a round photo (initials on a color of their name without one), their
 * name and role. It takes focus, with a ring and no change of size, so the remote can reach the
 * row and the page scrolls down to it.
 */
@Composable
private fun CastCircle(p: CastPerson) {
    val brand = LocalBrand.current
    var focused by remember { mutableStateOf(false) }
    val described = listOf(p.name, p.caption).filter { it.isNotBlank() }.joinToString(", ")
    Column(Modifier.width(112.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(88.dp).semantics { contentDescription = described }.onFocusChanged { focused = it.isFocused }.focusable()
                .border(BorderStroke(3.dp, if (focused) brand.focus else Color.Transparent), CircleShape)
                .padding(5.dp).clip(CircleShape).background(TitlePage.initialsColor(p.name)),
            contentAlignment = Alignment.Center,
        ) {
            Text(p.initials, style = MaterialTheme.typography.titleLarge, color = brand.text)
            RemoteImage(p.image, Modifier.fillMaxSize(), size = ArtSize.Face)
        }
        Spacer(Modifier.height(8.dp))
        Text(p.name, style = MaterialTheme.typography.labelLarge, color = brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        if (p.caption.isNotBlank()) {
            Text(p.caption, style = MaterialTheme.typography.bodySmall, color = brand.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}

/** What a title page works out: the episode up next, the primary button's label, an episode's facts. */
internal object TitlePage {
    /** The episode the primary button plays, where it was left, and its season; [again] when every episode was watched. */
    data class UpNext(val episode: LibraryItem, val resumeMs: Long, val season: Int?, val again: Boolean = false)

    /** Watched to the end: marked played, or its list position within the last 5 percent. */
    fun played(e: LibraryItem, state: ItemDetail?): Boolean {
        if (state?.played == true) return true
        val p = e.positionMs ?: return false
        val d = e.durationMs ?: return false
        return d > 0 && p >= d * 0.95
    }

    /** Where to resume an episode: its details' resume point, else its list position; 0 once watched. */
    fun resumeMs(e: LibraryItem, state: ItemDetail?): Long {
        if (played(e, state)) return 0
        return state?.resumeSeconds?.takeIf { it > 0 }?.times(1000) ?: e.positionMs?.coerceAtLeast(0) ?: 0
    }

    /** An episode's length: its details' runtime, else the list's duration. */
    fun totalMs(e: LibraryItem, state: ItemDetail?): Long? = state?.runtimeSeconds?.takeIf { it > 0 }?.times(1000) ?: e.durationMs?.takeIf { it > 0 }

    /** The bar under an episode's picture: full once watched, how far through while in progress, none before. */
    fun progress(e: LibraryItem, state: ItemDetail?): Float? {
        if (played(e, state)) return 1f
        val at = resumeMs(e, state)
        val total = totalMs(e, state) ?: return null
        return if (at > 0) (at.toFloat() / total).coerceIn(0f, 1f) else null
    }

    /**
     * Up next: the server's next episode when it named one; else this season's episode in
     * progress; else the one after the last watched; else, every one watched, the first again.
     */
    fun upNext(next: LibraryItem?, episodes: List<LibraryItem>, states: Map<String, ItemDetail>, season: Int?): UpNext? {
        if (next != null) return UpNext(next, next.positionMs?.coerceAtLeast(0) ?: 0, next.season?.toInt() ?: season)
        val first = episodes.firstOrNull() ?: return null
        episodes.firstOrNull { resumeMs(it, states[it.ref]) > 0 }?.let { return UpNext(it, resumeMs(it, states[it.ref]), season) }
        val last = episodes.indexOfLast { played(it, states[it.ref]) }
        return when {
            last < 0 -> UpNext(first, 0, season)
            last + 1 < episodes.size -> UpNext(episodes[last + 1], 0, season)
            else -> UpNext(first, 0, season, again = true)
        }
    }

    /** "S1 · E4", leaving out what isn't known. */
    fun code(season: Int?, number: Int?): String = listOfNotNull(season?.let { "S$it" }, number?.let { "E$it" }).joinToString(" · ")

    /** The plate on an episode's picture: "S1E4" (or "E4"); null without a number. */
    fun plate(season: Int?, number: Int?): String? = number?.let { (season?.let { s -> "S$s" } ?: "") + "E$it" }

    /**
     * The primary button: "Watch again" when every episode was watched; "Resume S1 · E4" (a film,
     * "Resume from 32:06") once started; else "Play S1 · E4", or "Play".
     */
    fun primaryLabel(resumeMs: Long, code: String, again: Boolean = false): String = when {
        again -> "Watch again"
        resumeMs > 0 -> if (code.isNotEmpty()) "Resume $code" else "Resume from ${Format.clock(resumeMs)}"
        else -> if (code.isNotEmpty()) "Play $code" else "Play"
    }

    private val aired = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

    /** The day an episode aired, "Jan 20, 2008", from the server's YYYY-MM-DD; null for anything less than a day. */
    fun airDate(released: String?): String? {
        if (released == null || released.length < 10) return null
        return runCatching { LocalDate.parse(released.take(10)).format(aired) }.getOrNull()
    }

    /** An episode's facts: the day it aired and its runtime, each when known. */
    fun episodeFacts(e: LibraryItem, state: ItemDetail?): String? =
        listOfNotNull(airDate(state?.released ?: e.released), totalMs(e, state)?.let { Format.minutes(it) }).joinToString(" · ").ifEmpty { null }

    /** A season's name: the server's, else "Season 2". */
    const val FAVORITE_FAILED = "Couldn't change Favorite. Try again."
    const val WATCHED_FAILED = "Couldn't change Watched. Try again."

    /**
     * What a title page's Play would start, for its warm-up: a film or an episode from [resumeMs]
     * (0 once watched); a show's up-next episode where it resumes. Null while a show has none yet.
     */
    fun warmTarget(kind: String, ref: String, resumeMs: Long, up: UpNext?): Pair<String, Long>? = when (kind) {
        "series" -> up?.let { it.episode.ref to it.resumeMs }
        "movie", "episode" -> ref to resumeMs
        else -> null
    }

    fun seasonName(s: LibraryItem): String = s.title.ifBlank { s.number?.toInt()?.let { "Season $it" } ?: "Season" }

    private val grounds = listOf(0xFF2E6F8E, 0xFFC0573E, 0xFF6A4C93, 0xFF5B6770, 0xFF35508F, 0xFF8E3B4F, 0xFF3F7D4E, 0xFFB8862B)

    /** A placeholder photo's color, the same for a name every time. */
    fun initialsColor(name: String): Color = Color(grounds[Math.floorMod(name.hashCode(), grounds.size)])
}

@Composable
internal fun ActionButton(
    label: String, icon: ImageVector, primary: Boolean = false, modifier: Modifier = Modifier,
    /** False: dimmed and doing nothing, yet still focusable, so the page's first focus has somewhere to land. */
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val brand = LocalBrand.current
    val act = { if (enabled) onClick() }
    Button(
        onClick = act,
        modifier = modifier.tap(act).semantics { if (!enabled) disabled() },
        colors = ButtonDefaults.colors(
            containerColor = if (!enabled) brand.surface.copy(alpha = 0.5f) else if (primary) brand.action else brand.surface.copy(alpha = 0.85f),
            contentColor = if (!enabled) brand.textMuted.copy(alpha = 0.6f) else if (primary) brand.actionText else brand.text,
            focusedContainerColor = brand.focus,
            focusedContentColor = if (enabled) brand.background else brand.background.copy(alpha = 0.5f),
        ),
        scale = ButtonDefaults.scale(focusedScale = 1f),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * The title page's buttons: one line on a TV, wrapping onto a second on a phone held upright
 * (about 328 dp across), where one row squeezed the last buttons and wrapped their labels.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun TitleActions(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.FlowRowScope.() -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
private fun SeasonChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val brand = LocalBrand.current
    androidx.tv.material3.FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.tap(onClick),
        colors = androidx.tv.material3.FilterChipDefaults.colors(
            containerColor = brand.surface, contentColor = brand.text,
            selectedContainerColor = brand.surfaceRaised, selectedContentColor = brand.accentText,
            focusedContainerColor = brand.focus, focusedContentColor = brand.background,
            focusedSelectedContainerColor = brand.focus, focusedSelectedContentColor = brand.background,
        ),
    ) { Text(label, style = MaterialTheme.typography.labelLarge) }
}

/** What a streamed title's detail says under its facts, as the web and iOS apps say it. */
const val STREAMS_LINE = "Streams, may take a few seconds to start"
