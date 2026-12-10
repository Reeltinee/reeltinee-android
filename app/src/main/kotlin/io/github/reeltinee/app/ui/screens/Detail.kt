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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.ItemDetail
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.scheduledBy
import io.github.reeltinee.app.ui.ChoiceButton
import io.github.reeltinee.app.ui.Backdrop
import io.github.reeltinee.app.ui.Centered
import io.github.reeltinee.app.ui.Format
import io.github.reeltinee.app.ui.Gutter
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.sideRoom
import io.github.reeltinee.app.ui.tap
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.Play
import io.github.reeltinee.app.ui.PosterCard
import io.github.reeltinee.app.ui.Route
import io.github.reeltinee.app.ui.Shelf
import io.github.reeltinee.app.ui.WideCard
import io.github.reeltinee.app.ui.load
import kotlinx.coroutines.launch

/** A film or show, Google TV style: its art fills the screen, the story and actions sit on the left. */
@Composable
fun DetailScreen(ref: String) {
    val brand = LocalBrand.current
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val scope = rememberCoroutineScope()
    var detail by remember(ref) { mutableStateOf<ItemDetail?>(null) }
    var error by remember(ref) { mutableStateOf<String?>(null) }
    var similar by remember(ref) { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var seasons by remember(ref) { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var season by remember(ref) { mutableStateOf<LibraryItem?>(null) }
    var episodes by remember(ref) { mutableStateOf<List<LibraryItem>>(emptyList()) }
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

    Box(Modifier.fillMaxSize().background(brand.background)) {
        val d = detail
        if (d == null) {
            Centered(error ?: "Loading…")
            return@Box
        }
        Backdrop(d.backdrop ?: d.image, heightFraction = 1f)
        LazyColumn(Modifier.fillMaxSize().focusRestorer(), contentPadding = PaddingValues(top = 56.dp, bottom = 48.dp)) {
            item {
                Column(Modifier.padding(start = Gutter, end = sideRoom(380.dp)).fillMaxWidth()) {
                    Text(if (d.kind == "series") "SHOW" else "FILM", style = MaterialTheme.typography.labelMedium, color = brand.highlight)
                    Spacer(Modifier.height(6.dp))
                    Text(d.title, style = MaterialTheme.typography.displayMedium, color = brand.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
                    val people = listOfNotNull(
                        d.directors?.takeIf { it.isNotEmpty() }?.let { "Directed by ${it.joinToString(", ")}" },
                        d.cast?.takeIf { it.isNotEmpty() }?.let { "With ${it.take(3).joinToString(", ")}" },
                    )
                    if (people.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(people.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = brand.textMuted)
                    }
                    Spacer(Modifier.height(24.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.focusRestorer()) {
                        val resume = (d.resumeSeconds ?: 0) * 1000
                        when {
                            d.kind == "series" -> {
                                val target = next ?: episodes.firstOrNull()
                                ActionButton(
                                    // The next episode can be in another season than the one picked below: its own season, or none.
                                    label = target?.let { "Play ${episodeLabel(if (it === next) null else season, it)}" } ?: "Play",
                                    icon = Icons.Filled.PlayArrow, primary = true, modifier = Modifier.focusRequester(primary),
                                ) { target?.let { nav.open(Route.Player(Play.Title(it.ref, it.title, d.title, it.positionMs ?: 0, it.image, episode = true))) } }
                            }
                            resume > 0 -> {
                                ActionButton("Resume · ${Format.clock(resume)}", Icons.Filled.PlayArrow, primary = true, modifier = Modifier.focusRequester(primary)) {
                                    nav.open(Route.Player(Play.Title(d.ref, d.title, null, resume, d.image, episode = d.kind == "episode")))
                                }
                                ActionButton("From the start", Icons.Outlined.Replay) { nav.open(Route.Player(Play.Title(d.ref, d.title, null, 0, d.image, episode = d.kind == "episode"))) }
                            }
                            else -> ActionButton("Play", Icons.Filled.PlayArrow, primary = true, modifier = Modifier.focusRequester(primary)) {
                                nav.open(Route.Player(Play.Title(d.ref, d.title, null, 0, d.image, episode = d.kind == "episode")))
                            }
                        }
                        val fav = d.favorite == true
                        ActionButton(if (fav) "In My list" else "My list", if (fav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder) {
                            scope.launch { nav.load { client.setFavorite(d.ref, !fav) }.onSuccess { detail = detail?.copy(favorite = !fav) } }
                        }
                        if (d.kind == "movie") {
                            val played = d.played == true
                            ActionButton(if (played) "Watched" else "Mark watched", if (played) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle) {
                                scope.launch { nav.load { client.setPlayed(d.ref, !played) }.onSuccess { detail = detail?.copy(played = !played) } }
                            }
                        }
                    }
                    if (d.reportIssue) {
                        Spacer(Modifier.height(12.dp))
                        ChoiceButton("Report a problem") { reporting = true }
                    }
                }
            }
            if (seasons.isNotEmpty()) {
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = Gutter, vertical = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.focusRestorer(),
                    ) {
                        items(seasons.distinctBy { it.ref }, key = { it.ref }) { s ->
                            SeasonChip(s.title, s.ref == season?.ref) { season = s }
                        }
                    }
                }
                item {
                    Shelf(season?.title ?: "Episodes", Modifier.focusRestorer()) {
                        items(episodes.distinctBy { it.ref }, key = { it.ref }) { e ->
                            WideCard(
                                title = "${e.number?.toInt()?.let { "$it. " } ?: ""}${e.title}",
                                subtitle = e.durationMs?.let { Format.minutes(it) },
                                image = e.image,
                                onClick = { nav.open(Route.Player(Play.Title(e.ref, e.title, d.title, e.positionMs ?: 0, e.image, episode = true))) },
                                onFocus = {},
                                progress = e.watched,
                            )
                        }
                    }
                }
            }
            if (similar.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(16.dp))
                    Shelf("More like this", Modifier.focusRestorer()) {
                        items(similar.distinctBy { it.ref }, key = { it.ref }) { s -> PosterCard(s, onClick = { nav.open(Route.Detail(s.ref)) }, onFocus = {}) }
                    }
                }
            }
        }
        if (reporting && d.reportIssue) ReportProblem(d.ref) { reporting = false }
        val phone = LocalPhone.current
        LaunchedEffect(d.ref) { if (!phone) runCatching { primary.requestFocus() } }
    }
}

private fun episodeLabel(season: LibraryItem?, e: LibraryItem): String {
    val s = (e.season ?: season?.number)?.toInt()
    val n = e.number?.toInt()
    return when {
        s != null && n != null -> "S$s E$n"
        n != null -> "episode $n"
        else -> e.title
    }
}

@Composable
private fun ActionButton(label: String, icon: ImageVector, primary: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val brand = LocalBrand.current
    Button(
        onClick = onClick,
        modifier = modifier.tap(onClick),
        colors = ButtonDefaults.colors(
            containerColor = if (primary) brand.action else brand.surface.copy(alpha = 0.85f),
            contentColor = if (primary) brand.actionText else brand.text,
            focusedContainerColor = brand.focus,
            focusedContentColor = brand.background,
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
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
