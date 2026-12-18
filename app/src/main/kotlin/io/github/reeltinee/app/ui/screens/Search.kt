package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.DialogueHit
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.SearchResult
import io.github.reeltinee.app.ui.Gutter
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.Format
import io.github.reeltinee.app.ui.Play
import io.github.reeltinee.app.ui.PosterCard
import io.github.reeltinee.app.ui.tap
import io.github.reeltinee.app.ui.Route
import io.github.reeltinee.app.ui.load
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Search films and shows; the TV's own keyboard (and its voice button) types. */
@Composable
fun SearchScreen() {
    val brand = LocalBrand.current
    val nav = LocalNav.current
    val client = LocalServices.current.client
    var text by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var note by remember { mutableStateOf<String?>("Find a film or show by its title.") }
    var focused by remember { mutableStateOf(false) }

    // Spoken lines too, when the server has dialogue search on (its capability; 404 dialogue_search_off hides them).
    var dialogueOn by remember(client) { mutableStateOf(false) }
    var lines by remember { mutableStateOf<List<DialogueHit>>(emptyList()) }
    LaunchedEffect(client) {
        dialogueOn = try { client.serverInfo().hasDialogueSearch } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
    }
    LaunchedEffect(text, dialogueOn) {
        val q = text.trim()
        if (!dialogueOn || !DialogueSearch.valid(q)) { lines = emptyList(); return@LaunchedEffect }
        delay(DialogueSearch.DEBOUNCE_MS)
        lines = try {
            client.searchDialogue(q)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (DialogueSearch.off(e)) dialogueOn = false else nav.onError(e)
            emptyList()
        }
    }

    LaunchedEffect(text) {
        if (text.isBlank()) { results = emptyList(); note = "Find a film or show by its title."; return@LaunchedEffect }
        delay(400)
        val q = text.trim()
        nav.load {
            searchUntilComplete({ client.search(q) }) { results = it.items; note = if (it.items.isEmpty()) STILL_SEARCHING else null }
        }
            .onSuccess { results = it.items; note = searchNote(q, it) }
            // The last query's results don't stay under this one's error.
            .onFailure { results = emptyList(); note = it.message ?: "Couldn't search your server." }
    }

    Column(Modifier.fillMaxSize().padding(top = 16.dp)) {
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleLarge.copy(color = brand.text),
            cursorBrush = SolidColor(brand.accentText),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.padding(horizontal = Gutter).fillMaxWidth(if (LocalPhone.current) 1f else 0.6f).onFocusChanged { focused = it.isFocused },
            decorationBox = { inner ->
                Row(
                    Modifier.clip(RoundedCornerShape(28.dp)).background(brand.surface)
                        .border(BorderStroke(if (focused) 3.dp else 1.dp, if (focused) brand.focus else brand.surfaceRaised), RoundedCornerShape(28.dp))
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Search, contentDescription = null, tint = brand.textMuted, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Box {
                        if (text.isEmpty()) Text("Films and shows", style = MaterialTheme.typography.titleLarge, color = brand.textMuted)
                        inner()
                    }
                }
            },
        )
        note?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = brand.textMuted, modifier = Modifier.padding(horizontal = Gutter, vertical = 20.dp)) }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(132.dp),
            contentPadding = PaddingValues(horizontal = Gutter, vertical = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier.fillMaxSize().focusRestorer(),
        ) {
            items(results.distinctBy { it.ref }, key = { it.ref }) { item -> PosterCard(item, onClick = { nav.open(Route.Detail(item.ref)) }, onFocus = {}) }
            if (lines.isNotEmpty()) {
                item(key = "lines-heading", span = { GridItemSpan(maxLineSpan) }) {
                    Text("Lines", style = MaterialTheme.typography.titleMedium, color = brand.textMuted, modifier = Modifier.padding(top = 8.dp))
                }
                val keys = uniqueKeys(lines.map { "line-${it.item.ref}-${it.startMs}" })
                itemsIndexed(lines, key = { i, _ -> keys[i] }, span = { _, _ -> GridItemSpan(maxLineSpan) }) { _, hit ->
                    DialogueRow(hit) { nav.open(Route.Player(DialogueSearch.play(hit))) }
                }
            }
        }
    }
}

/** One spoken line: where it's from, the line with the ones around it dimmer, when, and Play from here. */
@Composable
private fun DialogueRow(hit: DialogueHit, onPlay: () -> Unit) {
    val brand = LocalBrand.current
    val colors = ListItemDefaults.colors(
        containerColor = brand.surface.copy(alpha = 0.5f), contentColor = brand.text,
        focusedContainerColor = brand.focus, focusedContentColor = brand.background,
    )
    ListItem(
        selected = false, onClick = onPlay, colors = colors,
        modifier = Modifier.fillMaxWidth().tap(onPlay).testTag("search.line"),
        overlineContent = { Text(DialogueSearch.heading(hit.item), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        headlineContent = {
            Column {
                hit.before?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.alpha(0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Text(hit.line, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                hit.after?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.alpha(0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Text(Format.clock(hit.startMs), style = MaterialTheme.typography.labelLarge)
                Text("Play from here", style = MaterialTheme.typography.labelMedium)
            }
        },
    )
}

/** Search's Lines (GET /api/v1/search/dialogue): which queries go, and what a line plays. */
internal object DialogueSearch {
    /** How long typing must pause before the lines are asked for. */
    const val DEBOUNCE_MS = 500L

    /** The server takes 3 to 200 characters with at least 2 letters. */
    fun valid(q: String): Boolean = q.length in 3..200 && q.count { it.isLetter() } >= 2

    /** The server has dialogue search off (or is too old to have it): the section goes. */
    fun off(e: Throwable): Boolean = e is ClientError.Server && e.status == 404

    /** "Show · S1 · E3 · Episode" for an episode, "Film (1999)" for a film. */
    fun heading(item: LibraryItem): String {
        if (item.kind != "episode") return item.year?.let { "${item.title} ($it)" } ?: item.title
        val code = TitlePage.code(item.season?.toInt(), item.number?.toInt())
        return listOf(item.seriesTitle.orEmpty(), code, item.title).filter { it.isNotBlank() }.joinToString(" · ")
    }

    /** The play Play from here starts: the title, a little before the line ([DialogueHit.playFromMs]). */
    fun play(hit: DialogueHit): Play.Title {
        val i = hit.item
        val episode = i.kind == "episode"
        return Play.Title(i.ref, i.title, if (episode) i.seriesTitle else null, hit.playFromMs, i.image, episode)
    }
}

internal const val STILL_SEARCHING = "Still searching…"

/**
 * What the screen says under a search's last answer: a source still searching after the
 * retries (the server's incomplete) isn't "nothing called", and with results it's said too.
 */
internal fun searchNote(q: String, result: SearchResult): String? = when {
    result.items.isEmpty() && result.incomplete -> "A source is still searching for \"$q\". Try again in a moment."
    result.items.isEmpty() -> "Nothing called \"$q\"."
    result.incomplete -> "A source is still searching; more may show if you search again."
    else -> null
}
internal const val SEARCH_RETRIES = 3
internal const val SEARCH_RETRY_MS = 3_000L

/**
 * Asks again, a few times, while a source is still searching: the server answers a slow
 * source's search with what it has and `incomplete`, then keeps the late answer for the
 * next ask. [pending] shows each incomplete answer meanwhile.
 */
internal suspend fun searchUntilComplete(
    ask: suspend () -> SearchResult,
    pending: (SearchResult) -> Unit = {},
): SearchResult {
    var result = ask()
    var tries = 0
    while (result.incomplete && tries < SEARCH_RETRIES) {
        pending(result)
        delay(SEARCH_RETRY_MS)
        result = ask()
        tries++
    }
    return result
}
