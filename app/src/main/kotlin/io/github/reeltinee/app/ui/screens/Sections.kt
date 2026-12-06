package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.unit.dp
import io.github.reeltinee.app.api.Recording
import io.github.reeltinee.app.ui.Centered
import io.github.reeltinee.app.ui.Format
import io.github.reeltinee.app.ui.Gutter
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalReturns
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.Play
import io.github.reeltinee.app.ui.Route
import io.github.reeltinee.app.ui.WideCard
import io.github.reeltinee.app.ui.load

/** A row of chips that picks what a tab shows: Guide or Recordings, Films or Shows. */
@Composable
private fun Segments(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    // Coming down from the tabs lands on the chip that's selected, wherever it sits under the bar.
    val current = remember { FocusRequester() }
    Row(
        Modifier.padding(start = Gutter, top = 4.dp, bottom = 4.dp).focusRestorer(current)
            // Left and Right stay in the row: at its ends they don't jump up to the tabs.
            .focusProperties {
                onExit = { if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange() }
            },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        labels.forEachIndexed { i, l ->
            Box(if (i == selected) Modifier.focusRequester(current) else Modifier) {
                CategoryChip(l, i == selected) { onSelect(i) }
            }
        }
    }
}

/** Live TV: the guide, and the finished recordings beside it. */
@Composable
fun LiveScreen() {
    var part by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Segments(listOf("Guide", "Recordings"), part) { part = it }
        Box(Modifier.fillMaxSize()) {
            if (part == 0) GuideScreen() else RecordingsScreen()
        }
    }
}

/** Library: one tab, with films and shows as chips (web and Apple call it Library too). */
@Composable
fun LibraryTab() {
    var part by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Segments(listOf("Films", "Shows"), part) { part = it }
        Box(Modifier.fillMaxSize()) {
            if (part == 0) LibraryScreen("movies", key = "movies") else LibraryScreen("series", key = "series")
        }
    }
}

/** Finished recordings, newest first, each played like a film from where the viewer stopped. */
@Composable
fun RecordingsScreen() {
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val returns = LocalReturns.current
    var list by remember { mutableStateOf<List<Recording>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(client, returns) {
        nav.load { client.recordings() }
            .onSuccess { r -> list = r.filter { it.item != null }; message = if (list!!.isEmpty()) "No recordings yet. Record a program from the guide on the web or iPhone app." else null }
            .onFailure { message = it.message ?: "Couldn't load your recordings." }
    }
    val items = list
    if (items.isNullOrEmpty()) {
        Centered(message ?: "Loading…")
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(if (LocalPhone.current) 160.dp else 220.dp),
        modifier = Modifier.fillMaxSize().focusRestorer(),
        contentPadding = PaddingValues(start = Gutter, end = Gutter, top = 16.dp, bottom = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        items(items, key = { it.id }) { r ->
            val left = r.durationMs?.let { d -> "${Format.minutes((d - (r.positionMs ?: 0)).coerceAtLeast(0))} left" }
            WideCard(
                title = r.title,
                subtitle = listOfNotNull(r.channelName, r.subtitle ?: left).joinToString("  ·  ").ifEmpty { null },
                image = null,
                logo = r.channelImage,
                badge = "REC",
                progress = r.durationMs?.let { d -> if (d > 0 && (r.positionMs ?: 0) > 0) (r.positionMs!!.toFloat() / d).coerceAtMost(1f) else null },
                onClick = { nav.open(Route.Player(Play.Title(r.item!!, r.title, r.channelName, r.positionMs ?: 0))) },
                onFocus = {},
                width = if (LocalPhone.current) 160.dp else 220.dp,
            )
        }
    }
}
