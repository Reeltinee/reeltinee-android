package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.focusable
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.tv.material3.Text
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.dp
import io.github.reeltinee.app.api.RecordingSeries
import io.github.reeltinee.app.api.name
import io.github.reeltinee.app.api.Recording
import io.github.reeltinee.app.api.scheduledBy
import io.github.reeltinee.app.ui.ChoiceButton
import io.github.reeltinee.app.ui.ChoiceDialog
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.Centered
import io.github.reeltinee.app.ui.Format
import io.github.reeltinee.app.ui.Gutter
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.LocalSportsAvailable
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalReturns
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.Play
import io.github.reeltinee.app.ui.CANCEL_REFUSED
import io.github.reeltinee.app.ui.Removal
import io.github.reeltinee.app.ui.RemovalDialog
import io.github.reeltinee.app.ui.RemovalRequest
import io.github.reeltinee.app.ui.cancelRefused
import io.github.reeltinee.app.ui.Route
import io.github.reeltinee.app.ui.WideCard
import io.github.reeltinee.app.ui.load

/** A row of chips that picks what a tab shows: Guide, Recordings or Series Rules, Films or Shows. */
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

/**
 * Live TV's parts on a TV (the channels screen with its live preview, the guide) or a phone (the
 * guide), then Sports with a server that has the sports view (Sports lives in
 * Live TV everywhere), then recordings and series rules.
 */
internal fun liveParts(phone: Boolean, sports: Boolean): List<String> =
    (if (phone) listOf("Guide") else listOf("Channels", "Guide")) + (if (sports) listOf("Sports") else emptyList()) + listOf("Recordings", "Series Rules")

/**
 * Live TV: its parts as chips (liveParts); Settings › Live TV picks whether a TV opens on the
 * channels screen or the guide. [request] opens a part from outside (the old Sports tab's address).
 */
@Composable
fun LiveScreen(request: String? = null, onRequestTaken: () -> Unit = {}) {
    val phone = LocalPhone.current
    val parts = liveParts(phone, LocalSportsAvailable.current)
    val start = LocalLiveTvPrefs.current?.start ?: LiveTvPrefs.CHANNELS
    var chosen by rememberSaveable { mutableStateOf(if (phone) "Guide" else start) }
    LaunchedEffect(request, parts) {
        if (request != null && request in parts) { chosen = request; onRequestTaken() }
    }
    val part = parts.indexOf(chosen).coerceAtLeast(0)
    Column(Modifier.fillMaxSize()) {
        Segments(parts, part) { chosen = parts[it] }
        Box(Modifier.fillMaxSize()) {
            when (parts[part]) {
                "Channels" -> LiveChannelsScreen(openGuide = { chosen = "Guide" })
                "Guide" -> GuideScreen()
                "Sports" -> SportsScreen()
                "Recordings" -> RecordingsScreen()
                else -> SeriesRulesScreen()
            }
        }
    }
}

/** Movies: the library's films (a section of its own since the top bar modeled on Fjord). */
@Composable
fun MoviesTab() = LibraryScreen("movies", key = "movies")

/** Shows: the library's series. */
@Composable
fun ShowsTab() = LibraryScreen("series", key = "series")

/** The badge on a recording's card: REC only while it records, otherwise its state as the guide names it. */
internal fun recordingBadge(state: String?): String? =
    if (state == "recording") "REC" else state?.takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase() }

/** The DVR entries this member can see. */
@Composable
fun RecordingsScreen() {
    val kids = io.github.reeltinee.app.ui.LocalKids.current
    val scope = rememberCoroutineScope()
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val returns = LocalReturns.current
    var list by remember { mutableStateOf<List<Recording>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var canStop by remember { mutableStateOf(false) }
    LaunchedEffect(client, returns) {
        if (!canStop) nav.load { client.dvr() }.onSuccess { canStop = it.stop && !kids }
    }
    LaunchedEffect(client, returns) {
        nav.load { client.dvrRecordings() }
            .onSuccess { list = it; message = null }
            .onFailure { message = it.message ?: "Couldn't load your recordings." }
    }
    val items = list
    if (items.isNullOrEmpty()) {
        Centered(message ?: if (items == null) "Loading…" else "No recordings yet.")
        return
    }
    var confirm by remember { mutableStateOf<RemovalRequest?>(null) }
    var removing by remember { mutableStateOf(false) }
    fun remove(recording: Recording) {
        if (removing) return
        val removal = Removal.deleting(recording.state)
        confirm = RemovalRequest(removal, recording.title, Removal.scheduler(recording.mine, recording.owner?.name)) {
            if (!removing) {
                removing = true
                scope.launch {
                    try {
                        nav.load { client.deleteRecording(recording.id, onlyScheduled = removal == Removal.Cancel) }
                            .onSuccess { list = list.orEmpty().filterNot { it.id == recording.id } }
                            .onFailure { e ->
                                if (cancelRefused(e)) {
                                    message = CANCEL_REFUSED
                                    nav.load { client.dvrRecordings() }.onSuccess { list = it }
                                } else {
                                    message = "Couldn't ${if (removal == Removal.Cancel) "cancel" else "delete"} this recording. Try again later."
                                }
                            }
                    } finally {
                        removing = false
                    }
                }
            }
        }
    }
    // Stop keeps what was recorded, but not the rest of the program: it asks too.
    fun stopKeep(recording: Recording) {
        if (removing) return
        confirm = RemovalRequest(Removal.Stop, recording.title, Removal.scheduler(recording.mine, recording.owner?.name)) {
            if (!removing) {
                removing = true
                scope.launch {
                    try {
                        nav.load { client.stopRecording(recording.id) }
                            .onSuccess { got ->
                                list = list.orEmpty().map { if (it.id == got.id) got else it }
                                // The list again, as the server has it: who scheduled it and what may be done with it.
                                nav.load { client.dvrRecordings() }.onSuccess { list = it }
                            }
                            .onFailure { message = "Couldn't stop this recording. Try again later." }
                    } finally {
                        removing = false
                    }
                }
            }
        }
    }
    DvrGrid {
        items(items.distinctBy { it.id }, key = { it.id }) { r ->
            val stops = canStop && r.state == "recording"
            val attribution = scheduledBy(r.owner, r.mine)
            val left = r.durationMs?.let { d -> "${Format.minutes((d - (r.positionMs ?: 0)).coerceAtLeast(0))} left" }
            // An entry with nothing to press (no playback, no delete) still takes focus, so the remote can move past it.
            val pressable = r.item != null || (r.canDelete == true && !kids)
            Column(
                if (pressable) Modifier else Modifier.focusable(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val item = r.item
                if (item != null) {
                    WideCard(
                        title = r.title,
                        subtitle = listOfNotNull(r.channelName, r.subtitle ?: left).joinToString("  ·  ").ifEmpty { null },
                        image = null,
                        attribution = attribution,
                        logo = r.channelImage,
                        badge = recordingBadge(r.state),
                        badgeLive = r.state == "recording",
                        progress = r.durationMs?.let { d -> if (d > 0 && (r.positionMs ?: 0) > 0) (r.positionMs!!.toFloat() / d).coerceAtMost(1f) else null },
                        onClick = { nav.open(Route.Player(Play.Title(item, r.title, r.channelName, r.positionMs ?: 0, attribution = attribution))) },
                        onFocus = {},
                        width = if (LocalPhone.current) 160.dp else 220.dp,
                    )
                } else {
                    Text(r.title, color = LocalBrand.current.text)
                    r.channelName?.let { Text(it, color = LocalBrand.current.textMuted) }
                    attribution?.let { Text(it, color = LocalBrand.current.textMuted) }
                }
                // Kids watch recordings but don't stop, cancel or delete them.
                if (r.canDelete == true && !kids && stops) ChoiceButton(Removal.Stop.action) { stopKeep(r) }
                if (r.canDelete == true && !kids) ChoiceButton(Removal.deleting(r.state).action) { remove(r) }
            }
        }
    }
    DvrDialogs(confirm, { confirm = null }, message, { message = null })
}

@Composable
private fun SeriesRulesScreen() {
    val kids = io.github.reeltinee.app.ui.LocalKids.current
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val scope = rememberCoroutineScope()
    val brand = LocalBrand.current
    var rules by remember { mutableStateOf<List<RecordingSeries>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<RemovalRequest?>(null) }
    var removing by remember { mutableStateOf(false) }
    LaunchedEffect(client) {
        nav.load { client.recordingSeries() }
            .onSuccess { rules = it }
            .onFailure { message = "Couldn't load series rules." }
    }
    val items = rules
    if (items.isNullOrEmpty()) {
        Centered(message ?: if (items == null) "Loading…" else "No series rules yet.")
        return
    }
    DvrGrid {
        items(items.distinctBy { it.id }, key = { it.id }) { rule ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(rule.title, color = brand.text)
                rule.channelName?.let { Text(it, color = brand.textMuted) }
                scheduledBy(rule.owner, rule.mine)?.let { Text(it, color = brand.textMuted) }
                if (rule.canDelete == true && !kids) {
                    ChoiceButton(Removal.CancelSeries.action) {
                        if (removing) return@ChoiceButton
                        confirm = RemovalRequest(Removal.CancelSeries, rule.title, Removal.scheduler(rule.mine, rule.owner?.name)) {
                            if (!removing) {
                                removing = true
                                scope.launch {
                                    try {
                                        nav.load { client.deleteRecordingSeries(rule.id) }
                                            .onSuccess { rules = rules.orEmpty().filterNot { it.id == rule.id } }
                                            .onFailure { message = "Couldn't cancel this series. Try again later." }
                                    } finally {
                                        removing = false
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    DvrDialogs(confirm, { confirm = null }, message, { message = null })
}

@Composable
private fun DvrGrid(content: androidx.compose.foundation.lazy.grid.LazyGridScope.() -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(if (LocalPhone.current) 160.dp else 220.dp),
        modifier = Modifier.fillMaxSize().focusRestorer(),
        contentPadding = PaddingValues(start = Gutter, end = Gutter, top = 16.dp, bottom = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        content = content,
    )
}

@Composable
private fun DvrDialogs(confirm: RemovalRequest?, dismiss: () -> Unit, message: String?, clearMessage: () -> Unit) {
    if (confirm != null) {
        RemovalDialog(confirm, dismiss)
    } else if (message != null) {
        val ok = remember { FocusRequester() }
        ChoiceDialog(message, clearMessage) {
            ChoiceButton("OK", ok, clearMessage)
        }
    }
}
