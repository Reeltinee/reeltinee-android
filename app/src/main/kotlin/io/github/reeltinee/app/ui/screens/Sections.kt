package io.github.reeltinee.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.platform.testTag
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.layout.onGloballyPositioned
import io.github.reeltinee.app.ui.FocusFrameState
import io.github.reeltinee.app.ui.SlidingFocusOverlay
import io.github.reeltinee.app.ui.focusFrameTarget
import io.github.reeltinee.app.ui.PlaceWordTab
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
import io.github.reeltinee.app.ui.LocalDvr
import io.github.reeltinee.app.ui.LocalDvrEnabled
import io.github.reeltinee.app.ui.LocalDvrRetry
import io.github.reeltinee.app.ui.mayChange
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
import io.github.reeltinee.app.ui.cardParts
import io.github.reeltinee.app.ui.load

/** Live TV uses the same words and sliding focus outline as the library. */
@Composable
private fun Segments(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    // Coming down from the tabs lands on the chip that's selected, wherever it sits under the bar.
    val current = remember { FocusRequester() }
    val phone = LocalPhone.current
    if (!phone) LaunchedEffect(labels[selected]) {
        withFrameNanos { }
        runCatching { current.requestFocus() }
    }
    val frame = remember { FocusFrameState() }
    Box(Modifier.onGloballyPositioned { frame.setHost(it) }) {
        Row(
            Modifier
                .padding(horizontal = if (phone) Gutter else 36.dp)
                .horizontalScroll(rememberScrollState())
                .padding(if (phone) PaddingValues(vertical = 4.dp) else PaddingValues(top = 26.dp, bottom = 10.dp))
                .focusRestorer(current)
                .focusProperties {
                    onExit = { if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange() }
                },
            horizontalArrangement = Arrangement.spacedBy(if (phone) 8.dp else 18.dp),
        ) {
            labels.forEachIndexed { i, label ->
                Box(Modifier.testTag("live.tab.$label").then(if (i == selected) Modifier.focusRequester(current) else Modifier)) {
                    PlaceWordTab(
                        label = label, selected = i == selected, phone = phone, onClick = { onSelect(i) },
                        modifier = if (phone) Modifier else Modifier.focusFrameTarget("tab.$label", 6.dp, frame),
                    )
                }
            }
        }
        if (!phone) SlidingFocusOverlay(state = frame, modifier = Modifier.matchParentSize())
    }
}

/**
 * Live TV's parts: Channels (now-and-next list on phone, three-pane channels view on TV), Guide,
 * optional Sports and everyone's Recordings. Recording rules live inside Recordings.
 */
internal fun liveParts(sports: Boolean, recordings: Boolean?): List<String> = buildList {
    add("Channels")
    add("Guide")
    if (sports) add("Sports")
    if (recordings != false) add("Recordings")
}

/**
 * Live TV opens on the requested tab. A phone's dock defaults to Channels.
 */
@Composable
fun LiveScreen(request: String? = null, onRequestTaken: () -> Unit = {}) {
    val phone = LocalPhone.current
    val parts = liveParts(LocalSportsAvailable.current, LocalDvrEnabled.current)
    var chosen by rememberSaveable {
        mutableStateOf(request?.takeIf { it in parts } ?: if (phone) "Channels" else "Guide")
    }
    LaunchedEffect(request, parts) {
        if (request != null && request in parts) {
            chosen = request
            onRequestTaken()
        } else if (request == "Recordings") {
            onRequestTaken()
        }
    }
    LaunchedEffect(parts) {
        if (chosen !in parts) chosen = parts.first()
    }
    val part = parts.indexOf(chosen).coerceAtLeast(0)
    Column(Modifier.fillMaxSize().background(LocalBrand.current.background)) {
        Segments(parts, part) { chosen = parts[it] }
        Box(Modifier.fillMaxSize()) {
            when (parts[part]) {
                "Channels" -> if (phone) PhoneChannelsScreen(openGuide = { chosen = "Guide" })
                    else LiveChannelsScreen(openGuide = { chosen = "Guide" })
                "Guide" -> GuideScreen(onOpenLiveTab = { chosen = it })
                "Sports" -> SportsScreen()
                "Recordings" -> RecordingsScreen()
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
    if (state == "recording") "Recording" else state?.takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase() }

/** The DVR entries this member can see. */
@Composable
fun RecordingsScreen() {
    val dvr = LocalDvr.current
    var rules by rememberSaveable { mutableStateOf(false) }
    val canManageRules = dvr.series && dvr.canRecord
    val viewingRules = rules && canManageRules
    BackHandler(enabled = viewingRules) { rules = false }
    Column(Modifier.fillMaxSize()) {
        if (canManageRules) {
            Box(Modifier.padding(horizontal = Gutter, vertical = 6.dp)) {
                ChoiceButton(if (viewingRules) "Back to recordings" else "Recording rules") { rules = !rules }
            }
        }
        if (viewingRules) RecordingRulesScreen() else RecordingList()
    }
}

@Composable
private fun RecordingList() {
    val dvr = LocalDvr.current
    val scope = rememberCoroutineScope()
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val returns = LocalReturns.current
    var retry by remember { mutableIntStateOf(0) }
    val retryDvr = LocalDvrRetry.current
    var list by remember { mutableStateOf<List<Recording>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(client, returns, retry) {
        nav.load { client.dvrRecordings() }
            .onSuccess { list = it; message = null }
            .onFailure { message = it.message ?: "Couldn't load your recordings." }
    }
    val items = list
    val notices = recordingNotices()
    if (items.isNullOrEmpty()) {
        if (message != null || retryDvr != null) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(message ?: "Couldn't check recording permissions.", color = LocalBrand.current.text)
                ChoiceButton("Try again") { retryDvr?.invoke(); retry++ }
            }
        } else Centered(if (items == null) "Loading…" else "No recordings yet.")
        return
    }
    var confirm by remember { mutableStateOf<RemovalRequest?>(null) }
    var removing by remember { mutableStateOf(false) }
    fun remove(recording: Recording) {
        if (removing || !dvr.mayChange(recording.canDelete)) return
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
        if (removing || !dvr.stop || !dvr.mayChange(recording.canDelete)) return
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
        if (retryDvr != null) {
            item { ChoiceButton("Retry recording permissions", onClick = retryDvr) }
        }
        items(items.distinctBy { it.id }, key = { it.id }) { r ->
            val stops = dvr.stop && r.state == "recording"
            val attribution = scheduledBy(r.owner, r.mine)
            val left = Format.timeLeft(r.durationMs, r.positionMs)
            // An entry with nothing to press (no playback, no delete) still takes focus, so the remote can move past it.
            val pressable = r.item != null || dvr.mayChange(r.canDelete)
            Column(
                if (pressable) Modifier else Modifier.focusable(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val item = r.item
                if (item != null) {
                    WideCard(
                        title = r.title,
                        subtitle = cardParts(r.channelName, r.subtitle?.takeIf { it.isNotBlank() } ?: left).joinToString("  ·  ").ifEmpty { null },
                        image = null,
                        attribution = attribution,
                        logo = r.channelImage,
                        badge = notices[item] ?: recordingBadge(r.state),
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
                if (dvr.mayChange(r.canDelete) && stops) ChoiceButton(Removal.Stop.action) { stopKeep(r) }
                if (dvr.mayChange(r.canDelete)) ChoiceButton(Removal.deleting(r.state).action) { remove(r) }
            }
        }
    }
    DvrDialogs(confirm.takeIf { dvr.canRecord }, { confirm = null }, message, { message = null })
}

@Composable
private fun RecordingRulesScreen() {
    val dvr = LocalDvr.current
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
            .onFailure { message = "Couldn't load recording rules." }
    }
    val items = rules
    if (items.isNullOrEmpty()) {
        Centered(message ?: if (items == null) "Loading…" else "No recording rules yet.")
        return
    }
    DvrGrid {
        items(items.distinctBy { it.id }, key = { it.id }) { rule ->
            val canCancel = dvr.series && dvr.mayChange(rule.canDelete)
            Column(
                if (canCancel) Modifier else Modifier.focusable(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(rule.title, color = brand.text)
                rule.channelName?.let { Text(it, color = brand.textMuted) }
                scheduledBy(rule.owner, rule.mine)?.let { Text(it, color = brand.textMuted) }
                if (canCancel) {
                    ChoiceButton(Removal.CancelSeries.action) {
                        if (removing) return@ChoiceButton
                        confirm = RemovalRequest(Removal.CancelSeries, rule.title, Removal.scheduler(rule.mine, rule.owner?.name)) {
                            if (!removing) {
                                removing = true
                                scope.launch {
                                    try {
                                        nav.load { client.deleteRecordingSeries(rule.id) }
                                            .onSuccess { rules = rules.orEmpty().filterNot { it.id == rule.id } }
                                            .onFailure { message = "Couldn't cancel this recording rule. Try again later." }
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
    DvrDialogs(confirm.takeIf { dvr.canRecord }, { confirm = null }, message, { message = null })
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
