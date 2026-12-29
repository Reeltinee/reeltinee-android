package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.FilterChip
import androidx.tv.material3.FilterChipDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import io.github.reeltinee.app.api.Category
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.DvrInfo
import io.github.reeltinee.app.api.Permissions
import io.github.reeltinee.app.api.ProgrammeRecording
import io.github.reeltinee.app.api.Recording
import io.github.reeltinee.app.api.RecordingSeries
import io.github.reeltinee.app.api.name
import io.github.reeltinee.app.api.scheduledBy
import io.github.reeltinee.app.api.GuidePage
import io.github.reeltinee.app.api.GuideRow
import io.github.reeltinee.app.api.Programme
import io.github.reeltinee.app.ui.ArtSize
import io.github.reeltinee.app.ui.Bricolage
import io.github.reeltinee.app.ui.BricolageDisplay
import io.github.reeltinee.app.ui.HighlightedTitle
import io.github.reeltinee.app.ui.LocalCovered
import io.github.reeltinee.app.ui.LocalWrapTitles
import io.github.reeltinee.app.ui.LocalDvrEnabled
import io.github.reeltinee.app.ui.LocalSportsAvailable
import io.github.reeltinee.app.ui.Centered
import io.github.reeltinee.app.ui.ChoiceButton
import io.github.reeltinee.app.ui.ChoiceDialog
import io.github.reeltinee.app.ui.DesignTokens
import io.github.reeltinee.app.ui.Format
import io.github.reeltinee.app.ui.Gutter
import io.github.reeltinee.app.ui.LocalClock24
import io.github.reeltinee.app.ui.IsTallTablet
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.Portrait
import io.github.reeltinee.app.ui.sideRoom
import io.github.reeltinee.app.ui.tap
import io.github.reeltinee.app.ui.tapOrHold
import io.github.reeltinee.app.ui.LiveBadge
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalReturns
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.Play
import io.github.reeltinee.app.ui.CANCEL_REFUSED
import io.github.reeltinee.app.ui.Removal
import io.github.reeltinee.app.ui.RemovalDialog
import io.github.reeltinee.app.ui.RemovalRequest
import io.github.reeltinee.app.ui.cancelRefused
import io.github.reeltinee.app.ui.RemoteImage
import io.github.reeltinee.app.ui.Route
import io.github.reeltinee.app.ui.load
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** The channel column: number, logo and name on a TV; number and logo on a phone. */
private val ChannelColumn: Dp
    @Composable @androidx.compose.runtime.ReadOnlyComposable get() = if (LocalPhone.current) 96.dp else 188.dp
private val RowHeight = 60.dp
private val DetailsHeight = 120.dp
private val PhoneRulerHeight = 36.dp
private const val TV_WINDOW_MINUTES = 120L

/** The hours the grid shows at once: two, or one on a phone held upright. */
private val WINDOW_MINUTES: Long
    @Composable @androidx.compose.runtime.ReadOnlyComposable get() = if (Portrait) 60L else TV_WINDOW_MINUTES
private val HalfHour: Duration = Duration.ofMinutes(30)

/** The half hour [t] falls in. */
fun floorHalfHour(t: Instant): Instant = Instant.ofEpochSecond(t.epochSecond / 1800 * 1800)

/**
 * Where the window goes when focus leaves it: far enough that [target] is in
 * view with half an hour before it, never before [min], and at least half an
 * hour on from [from] when moving forward.
 */
fun shiftWindow(from: Instant, target: Instant, forward: Boolean, min: Instant): Instant {
    val wanted = floorHalfHour(target).minus(if (forward) HalfHour else Duration.ZERO)
    val next = if (forward) maxOf(wanted, from.plus(HalfHour)) else minOf(wanted, from.minus(HalfHour))
    return maxOf(next, min)
}

/** What has focus: its row too, so the details read its mark without a search of every row. */
private data class Focused(val row: GuideRow, val programme: Programme?) {
    val channel: Channel get() = row.channel
}

/** Preserve playback on every profile. Older servers give the recording permission in /dvr alone. */
internal fun dvrFor(dvr: DvrInfo, kids: Boolean, permissions: Permissions? = null): DvrInfo =
    if (!kids && permissions?.record != false && dvr.enabled && dvr.canRecord) dvr
    else dvr.copy(canRecord = false, series = false, stop = false)

/** A program the Record dialog is open for. */
private data class RecordChoice(val row: GuideRow, val programme: Programme)

private data class GuideRemoval(
    val choice: RecordChoice,
    val mark: ProgrammeRecording,
    val request: RemovalRequest,
)

internal fun removalStillAllowed(
    dvr: DvrInfo,
    removal: Removal,
    original: ProgrammeRecording,
    latest: ProgrammeRecording?,
): Boolean = dvr.canRecord && original == latest && recordingCanBeRemoved(latest) && when (removal) {
    Removal.CancelSeries -> dvr.series && seriesRuleToCancel(original) != null
    // The recording lookup may already know a scheduled airing has started. Its action wins
    // as long as the underlying guide mark hasn't changed while the question was open.
    Removal.Stop -> dvr.stop && original.id != null
    else -> original.id != null && original.state != "series"
}

/** Where a program's recording mark is kept while the guide is open: its channel and start. */
internal fun markKey(channel: Channel, p: Programme) = channel.ref + "|" + p.start

/**
 * The mark of the program an open dialog is for: the one changed here ([marks]), else the airing's in
 * the [rows] as loaded again, else [last], what the dialog knew (its channel may not be loaded again yet).
 */
internal fun openMark(marks: Map<String, ProgrammeRecording?>, rows: List<GuideRow>, channel: Channel, p: Programme, last: ProgrammeRecording?): ProgrammeRecording? {
    val key = markKey(channel, p)
    if (marks.containsKey(key)) return marks[key]
    val airing = rows.firstOrNull { it.channel.ref == channel.ref }?.programmes?.firstOrNull { it.start == p.start }
    return if (airing != null) airing.recording else last
}

/** How the guide's dialog names a recording's state. */
internal fun recordingLabel(state: String): String = when (state) {
    "scheduled" -> "Recording scheduled"
    "recording" -> "Recording now"
    "series" -> "A recording rule will record it"
    "failed" -> "Recording failed"
    else -> "Recorded"
}

/** What the member may remove: the server's word, or an older server that sent none. */
internal fun recordingCanBeRemoved(mark: ProgrammeRecording?): Boolean = mark?.canDelete != false

/**
 * Whether the dialog knows whose recording it is: the mark says what the member may do, or the
 * recording or rule it names was read ([read]). Until then Cancel and Stop wait, so another member's
 * recording can't be stopped before its "this is X's recording" question can be asked. An airing
 * only a series rule covers has no recording yet: the rule says it.
 */
internal fun recordingOwnerKnown(mark: ProgrammeRecording?, read: MarkRef?): Boolean =
    mark == null || mark.canDelete != null || read == refOf(mark) || (mark.id == null && mark.series.isNullOrBlank())

/**
 * What a mark names. A lookup's answer counts only for the mark it was made for: the guide can load
 * again under an open dialog, with another recording or rule for the same airing.
 */
internal data class MarkRef(val id: String?, val series: String?)

internal fun refOf(mark: ProgrammeRecording): MarkRef = MarkRef(mark.id, mark.series)

/** The mark with what its own recording ([detail]) or, with none yet, its own rule ([rule]) says. */
internal fun ownedMark(mark: ProgrammeRecording, detail: Recording?, rule: RecordingSeries?): ProgrammeRecording = when {
    // The recording as it is now: the guide may have loaded before it started.
    detail != null && detail.id == mark.id ->
        mark.copy(state = detail.state ?: mark.state, owner = detail.owner, mine = detail.mine, shared = detail.shared, canDelete = detail.canDelete ?: mark.canDelete)
    rule != null && mark.id == null && rule.id == mark.series -> mark.copy(owner = rule.owner, mine = rule.mine, canDelete = rule.canDelete)
    else -> mark
}

/** A finished recording there may be something to play of. */
internal fun recordingSaved(mark: ProgrammeRecording?): Boolean =
    mark?.id != null && mark.state !in setOf("scheduled", "recording", "series", "failed")

/** A failed recording can be tried again while the airing can still be recorded. */
internal fun recordingOffersAnotherTry(mark: ProgrammeRecording?, mayRecord: Boolean): Boolean =
    mayRecord && mark?.state == "failed"

/** The rule to cancel for an airing a series rule covers, when the member may cancel it. */
internal fun seriesRuleToCancel(mark: ProgrammeRecording?): String? =
    mark?.takeIf { it.state == "series" && recordingCanBeRemoved(it) }?.series?.takeIf { it.isNotBlank() }

/** A series rule made or cancelled changes other airings too: reload the rows. */
internal fun seriesRuleChanged(before: ProgrammeRecording?, after: ProgrammeRecording?): Boolean =
    before?.state == "series" || after?.state == "series"

/**
 * What pressing a program does besides playing it, for the line that says so (a TV has no other sign
 * of the hold): null when there's nothing to record or manage. [later]: still to come, or over with
 * no archive, so OK opens the dialog. [manages]: it has a recording this person may act on.
 */
internal fun recordHint(onNow: Boolean, later: Boolean, mayRecord: Boolean, marked: Boolean, manages: Boolean): String? = when {
    onNow && manages -> "OK to watch · Hold OK for the recording"
    onNow && mayRecord && !marked -> "OK to watch · Hold OK to record"
    later && manages -> "OK for the recording"
    later && mayRecord && !marked -> "OK to record"
    else -> null
}

/**
 * Whether a tap on a program opens its sheet on a phone. One on now with nothing to choose but
 * Watch plays at once; so does one in the archive with no recording. [saved]: it's over and was
 * recorded, which Kids play from the sheet too.
 */
internal fun tapOpensSheet(mayRecord: Boolean, manages: Boolean, saved: Boolean): Boolean = mayRecord || manages || saved

/**
 * Cell title for a channel without guide data: shows and plays the channel by its own name.
 */
internal fun guideFallbackTitle(channel: Channel): String = channel.title.ifBlank { "Live channel" }

/**
 * The full-screen guide on ink: on TV, a small picture at the top left with the focused program's
 * details beside it, category and time bar, and rows with on-now cells in [Brand.guideNow] and a
 * current-time line. On a phone held upright, start on Now and next with the grid one tap away.
 */
@Composable
fun GuideScreen(
    watchingChannelRef: String? = null,
    embedded: Boolean = false,
    onSelectLiveChannel: ((Channel, ChannelLineup) -> Unit)? = null,
    onWatchFullScreen: ((ChannelLineup) -> Unit)? = null,
    onOpenLiveTab: ((String) -> Unit)? = null,
) {
    val brand = LocalBrand.current
    val nav = LocalNav.current
    val client = LocalServices.current.client
    var categories by remember { mutableStateOf<List<Category>>(emptyList()) }
    var category by remember { mutableStateOf<String?>(null) }
    var rows by remember { mutableStateOf<List<GuideRow>>(emptyList()) }
    var next by remember(category) { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>("Loading the guide") }
    // The time the guide draws from, a minute at a time (the now-line, what's live, the bar's
    // clock): on the minute, so the clock never runs most of a minute behind.
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000 - System.currentTimeMillis() % 60_000); now = Instant.now() } }
    // The earliest the guide reaches (the archive): moves on with each refresh.
    var minStart by remember { mutableStateOf(floorHalfHour(now).minus(GuidePaging.BACK)) }
    var windowStart by remember { mutableStateOf(floorHalfHour(now)) }
    var paged by remember { mutableStateOf(false) }
    // The end of the times last loaded: the bar pages no further.
    var loadedEnd by remember { mutableStateOf(now.plus(GuidePaging.FORWARD)) }
    // Read only by the details (the strip, or the panel on a phone): a focus move redraws them,
    // not the screen and every row.
    val focusedState = remember { mutableStateOf<Focused?>(null) }
    var focused by focusedState
    var pending by remember { mutableStateOf<Pair<String, String>?>(null) }
    var serverDvr by remember { mutableStateOf(DvrInfo()) }
    // Recording marks changed here since the guide was loaded (null: removed), by markKey.
    var marks by remember { mutableStateOf<Map<String, ProgrammeRecording?>>(emptyMap()) }
    var choice by remember { mutableStateOf<RecordChoice?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<GuideRemoval?>(null) }
    // A series rule changes airings beyond the one it was made from: load the rows again.
    var reloads by remember { mutableStateOf(0) }
    var loadFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    // The person's categories, in their order with the hidden ones left out (the server does both),
    // again after each save in the editor; a category that's gone or now hidden falls back to All channels.
    val editor = LocalGuideCategories.current
    LaunchedEffect(editor) { editor.checkSupport() }
    LaunchedEffect(client, editor.saved) {
        nav.load { client.channelCategories() }.onSuccess {
            categories = it
            if (!personalGuideGroup(category)) category = GuideCategoryOrder.fallback(category, it)
        }
    }
    // What the DVR offers; asked again at each guide refresh until it answers. Kids record nothing.
    val kids = io.github.reeltinee.app.ui.LocalKids.current
    val dvr = dvrFor(serverDvr, kids, io.github.reeltinee.app.ui.LocalRecordingPermissions.current)
    val latestDvr by rememberUpdatedState(dvr)
    var dvrLoaded by remember { mutableStateOf(false) }
    suspend fun loadDvr() {
        nav.load { client.dvr() }.onSuccess { serverDvr = it; dvrLoaded = true }
    }
    // Requests under way, by markKey: one at a time for each program.
    var busy by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(client) { loadDvr() }
    fun markOf(row: GuideRow, p: Programme): ProgrammeRecording? {
        val k = markKey(row.channel, p)
        return if (marks.containsKey(k)) marks[k] else p.recording
    }
    fun mayRecord(row: GuideRow, p: Programme): Boolean =
        dvr.canRecord && row.recordable != false && p.stopAt.isAfter(Instant.now())
    val canEdit = editor.supported == true
    val phone = LocalPhone.current
    // Kids see that a program records, and change nothing about it.
    fun manages(row: GuideRow, p: Programme): Boolean = dvr.canRecord && markOf(row, p) != null
    val hintOfFocused: (Focused) -> String? = { f ->
        f.programme?.let { p ->
            recordHint(p.onAt(now), !p.onAt(now) && !p.replayable(now), mayRecord(f.row, p), markOf(f.row, p) != null, manages(f.row, p))
        }
    }
    // Back from the editor opened here: focus on Edit categories again.
    val editFocus = remember { FocusRequester() }
    var editing by remember { mutableStateOf(false) }
    val returns = LocalReturns.current
    LaunchedEffect(returns) {
        if (!editing) return@LaunchedEffect
        editing = false
        withFrameNanos { }
        withFrameNanos { }
        runCatching { editFocus.requestFocus() }
    }
    val openEditor = { editing = true; nav.open(Route.GuideCategories) }
    val home = LocalHomeStore.current
    // Snapshot once. A Home refresh must never pull focus away while browsing.
    val openingRef = remember { if (phone) null else watchingChannelRef ?: home.featuredChannel?.ref }
    var opening by remember { mutableStateOf(!phone) }
    var enterGrid by remember { mutableStateOf(false) }
    val groupFocus = remember { FocusRequester() }
    val covered = LocalCovered.current
    LaunchedEffect(client, category, reloads) {
        val group = category
        rows = emptyList()
        focused = null
        pending = null
        next = null
        loadFailed = false
        message = "Loading the guide"
        // The times asked for: from the archive to half a day ahead of when they were asked.
        var loadedAt = Instant.now()
        fun fetcher(at: Instant): suspend (String?) -> GuidePage {
            val from = floorHalfHour(at).minus(GuidePaging.BACK)
            val serverGroup = group.takeUnless { personalGuideGroup(it) }
            return { cursor -> client.guide(from, at.plus(GuidePaging.FORWARD), serverGroup, cursor, GuidePaging.PAGE) }
        }
        suspend fun loadRows(at: Instant, count: Int, target: String? = null): GuidePaging.Loaded {
            val fetch = fetcher(at)
            val refs = when (group) {
                LiveTv.RECENT -> LiveTv.channelRefs(client.home(), "recent_channels")
                LiveTv.FAVORITES -> client.allFavorites("channel").filter { it.isChannel }.map { it.ref }
                else -> return GuidePaging.loadThrough(emptyList(), null, count, target, fetch)
            }
            return GuidePaging.Loaded(GuidePaging.personal(refs, fetch), null)
        }
        val target = openingRef.takeIf { opening && group == null }
        val first = nav.load { loadRows(loadedAt, 1, target) }.getOrElse {
            loadFailed = true
            message = it.message ?: "Couldn't load the guide."
            return@LaunchedEffect
        }
        rows = first.rows
        minStart = floorHalfHour(loadedAt).minus(GuidePaging.BACK)
        loadedEnd = loadedAt.plus(GuidePaging.FORWARD)
        // The rows are the server's again, after a series rule made or cancelled here too.
        marks = emptyMap()
        next = first.next
        message = if (first.rows.isEmpty()) LiveTv.emptyText(group) else null
        val lock = Mutex()
        coroutineScope {
            // The next page as the list nears its end, not every channel up front.
            launch {
                snapshotFlow { (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to rows.size }.collect { (last, size) ->
                    lock.withLock {
                        val cursor = next
                        if (!GuidePaging.wantsMore(last, size, cursor != null)) return@withLock
                        nav.load { GuidePaging.load(rows, cursor, size + 1, fetcher(loadedAt)) }.onSuccess {
                            rows = it.rows
                            next = it.next
                        }
                    }
                }
            }
            // While the guide is on screen: the loaded channels again once their times are old.
            launch {
                lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    while (true) {
                        delay(GuidePaging.refreshIn(loadedAt, Instant.now()).toMillis())
                        val at = Instant.now()
                        val fresh = lock.withLock {
                            nav.load { loadRows(at, rows.size) }.onSuccess {
                                rows = it.rows
                                message = if (it.rows.isEmpty()) LiveTv.emptyText(group) else null
                                next = it.next
                                // The guide's marks are the server's again.
                                marks = emptyMap()
                                loadedAt = at
                                loadedEnd = at.plus(GuidePaging.FORWARD)
                                minStart = floorHalfHour(at).minus(GuidePaging.BACK)
                                if (windowStart.isBefore(minStart)) windowStart = minStart
                            }
                        }
                        if (!dvrLoaded) loadDvr()
                        // A failed refresh tries again in a minute.
                        if (fresh.isFailure) delay(60_000)
                    }
                }
            }
        }
    }
    val lineup = remember(rows, category, next, minStart, loadedEnd) {
        ChannelLineup(rows, category, next, minStart, loadedEnd)
    }
    // The focused program's mark, including one made from this guide before its next refresh.
    val markOfFocused: (Focused) -> ProgrammeRecording? = { f -> f.programme?.let { p -> markOf(f.row, p) } }
    val readFocused = { focusedState.value }
    // Up from the first row: the bar's ‹ (it stays focusable at the archive's end, only dimmed).
    val barFocus = remember { FocusRequester() }
    val gridFocus = remember { FocusRequester() }
    val openingIndex = remember(rows, openingRef, category, opening, enterGrid) {
        when {
            opening && category == null -> rows.indexOfFirst { it.channel.ref == openingRef }.coerceAtLeast(0)
            enterGrid -> rows.indexOfFirst { it.channel.ref == focused?.channel?.ref }.coerceAtLeast(0)
            else -> 0
        }
    }
    LaunchedEffect(opening, enterGrid, category, rows.isNotEmpty(), covered) {
        if ((!opening && !enterGrid) || covered) return@LaunchedEffect
        if (rows.isEmpty()) return@LaunchedEffect
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == openingIndex }) {
            listState.scrollToItem(openingIndex)
        }
        // The place and the tab request focus on the first frame.
        if (opening) withFrameNanos { }
        repeat(3) {
            withFrameNanos { }
            if (runCatching { gridFocus.requestFocus() }.getOrDefault(false)) {
                opening = false
                enterGrid = false
                return@LaunchedEffect
            }
        }
    }

    fun playLiveChannel(ch: Channel) {
        if (watchingChannelRef != null && ch.ref == watchingChannelRef && onWatchFullScreen != null) {
            onWatchFullScreen(lineup)
        } else if (onSelectLiveChannel != null) {
            onSelectLiveChannel(ch, lineup)
        } else {
            nav.open(Route.Player(Play.Live(ch, lineup)))
        }
    }

    fun selectProgram(row: GuideRow, p: Programme?) {
        val clock = Instant.now()
        when {
            // A phone has no hold to find: the program's sheet has Watch and Record.
            phone && p != null && tapOpensSheet(mayRecord(row, p), manages(row, p), saved = !p.onAt(clock) && recordingSaved(markOf(row, p))) -> choice = RecordChoice(row, p)
            // What the grid shows as live plays live, even a minute after it ended.
            p == null || p.onAt(now) || p.onAt(clock) -> playLiveChannel(row.channel)
            p.replayable(clock) -> nav.open(Route.Player(Play.Catchup(row.channel, p, lineup)))
            // A program still to come: record it. Or see its recording, one that's over too.
            markOf(row, p) != null || (p.startAt.isAfter(clock) && mayRecord(row, p)) -> choice = RecordChoice(row, p)
        }
    }

    val upright = Portrait && !IsTallTablet
    var showGrid by rememberSaveable { mutableStateOf(false) }
    var gridActive by remember { mutableStateOf(false) }
    val nowNext = upright && !showGrid
    LaunchedEffect(nowNext) {
        if (!nowNext && phone) {
            now = Instant.now()
            if (!paged) windowStart = floorHalfHour(now)
        }
    }
    Column(Modifier.fillMaxSize().background(if (embedded && !phone) Color.Transparent else brand.background).testTag("guide.screen")) {
        // TV: small picture top-left with focused program details beside it.
        if (!phone) {
            TvGuideHeader(
                focused = readFocused,
                highlighted = { gridActive && !listState.isScrollInProgress },
                now = now,
                markOf = markOfFocused,
                hint = hintOfFocused,
                watchingChannelRef = watchingChannelRef,
                embedded = embedded,
            )
        }
        if (phone && (upright || categories.isNotEmpty() || canEdit)) {
            // Keep Edit outside the scrolling chips on a phone.
            Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                LazyRow(
                    contentPadding = PaddingValues(start = Gutter, end = Gutter),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f).focusRestorer(),
                ) {
                    item(key = "\u0000all") { CategoryChip("All channels", category == null) { category = null } }
                    items(categories.distinctBy { it.id }, key = { it.id }) { c -> CategoryChip(c.name, category == c.id) { category = c.id } }
                }
                if (canEdit || upright) Spacer(Modifier.width(8.dp))
                if (canEdit) Box(Modifier.padding(end = if (upright) 6.dp else Gutter)) { EditCategoriesChip(editFocus, openEditor) }
                if (upright) {
                    Box(
                        Modifier.padding(end = Gutter).size(44.dp).clip(RoundedCornerShape(12.dp))
                            .background(brand.surfaceRaised).testTag("guide.toggleGrid")
                            .clickable(role = androidx.compose.ui.semantics.Role.Button) { showGrid = !showGrid },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (nowNext) Icons.Outlined.GridView else Icons.AutoMirrored.Outlined.ViewList,
                            contentDescription = if (nowNext) "Guide grid" else "Now and next",
                            tint = brand.text,
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().weight(1f)) {
            if (!phone) {
                TvGuideGroups(
                    categories, category, groupFocus, editFocus,
                    sports = LocalSportsAvailable.current && onOpenLiveTab != null,
                    recordings = LocalDvrEnabled.current != false && onOpenLiveTab != null,
                    editable = canEdit,
                    onOpen = { if (it == "Edit categories") openEditor() else onOpenLiveTab?.invoke(it) },
                    onFilter = { id, enter ->
                        opening = false
                        if (category != id) {
                            rows = emptyList()
                            category = id
                            listState.requestScrollToItem(0)
                        }
                        enterGrid = enter
                    },
                )
            }
            Column(Modifier.weight(1f).fillMaxHeight()) content@{
                val status = message
                if (rows.isEmpty() && status != null) {
                    if (loadFailed) LiveLoadError(status) { reloads++ }
                    else Centered(status)
                    return@content
                }
                if (nowNext) {
                    LazyColumn(
                        Modifier.fillMaxSize().testTag("guide.nowNext"), state = listState,
                        contentPadding = PaddingValues(start = Gutter, end = Gutter, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(rows, key = { it.channel.ref }) { row ->
                            NowNextRow(
                                row, now, markOf = { markOf(row, it) }, mayRecord = { mayRecord(row, it) },
                                onChannel = { playLiveChannel(row.channel) }, onProgram = { selectProgram(row, it) },
                            )
                        }
                    }
                    return@content
                }
                val latestStart = GuideWindow.latestStart(loadedEnd, Duration.ofMinutes(WINDOW_MINUTES))
                if (!phone) {
                    val step = Duration.ofMinutes(TV_WINDOW_MINUTES)
                    val end = windowStart.plus(step)
                    // The legend only while a ↺ is on screen: a server without an archive never shows the mark.
                    // Only each row's programs in the window are looked at.
                    val showsReplay = remember(rows, windowStart, now) {
                        rows.any { r -> GuideWindow.overlapping(r.programmes, windowStart, end).any { it.replayable(now) } }
                    }
                    GuideBar(
                        label = GuideWindow.label(windowStart, end, now, ZoneId.systemDefault(), is24 = LocalClock24.current),
                        canEarlier = GuideWindow.canPage(windowStart, false, step, minStart, latestStart),
                        canLater = GuideWindow.canPage(windowStart, true, step, minStart, latestStart),
                        showsReplay = showsReplay, now = now, earlier = barFocus, groups = groupFocus,
                        onPage = { later -> windowStart = GuideWindow.page(windowStart, later, step, minStart, latestStart) },
                    )
                }
                BoxWithConstraints(
                    Modifier.fillMaxWidth().weight(1f).padding(start = if (phone) Gutter else 10.dp, end = if (phone) Gutter else 24.dp),
                ) {
                    val gridWidth = maxWidth - ChannelColumn
                    val perMinute = gridWidth / WINDOW_MINUTES.toFloat()
                    val windowEnd = windowStart.plus(Duration.ofMinutes(WINDOW_MINUTES))
                    val roomForDetails = maxHeight >= DetailsHeight + PhoneRulerHeight + RowHeight * 2
                    Column {
                        // Phone touch opens the sheet. A keyboard gets details only if two rows still fit.
                        if (phone && !embedded && roomForDetails && LocalInputModeManager.current.inputMode == InputMode.Keyboard) {
                            FocusedDetails(readFocused, now, markOfFocused)
                        }
                        val page = Duration.ofMinutes(WINDOW_MINUTES / 2)
                        TimeRuler(windowStart, perMinute, now, onPage = if (!phone) null else { forward ->
                            val target = GuideWindow.page(windowStart, forward, page, minStart, latestStart)
                            if (target != windowStart) paged = true
                            windowStart = target
                        })
                        LazyColumn(
                            Modifier.fillMaxSize().onFocusChanged { gridActive = it.hasFocus }.focusRestorer(), state = listState,
                            contentPadding = PaddingValues(bottom = if (phone) 32.dp else 12.dp),
                        ) {
                            itemsIndexed(rows, key = { _, r -> r.channel.ref }) { index, row ->
                                GuideRowView(
                                    row = row, windowStart = windowStart, windowEnd = windowEnd, perMinute = perMinute,
                                    now = now, minStart = minStart, pending = pending,
                                    groups = if (phone) null else groupFocus,
                                    channelHighlighted = {
                                        gridActive && !listState.isScrollInProgress && focusedState.value?.channel?.ref == row.channel.ref
                                    },
                                    upTo = if (index == 0 && !phone) barFocus else null,
                                    rowFocus = if (!phone && (opening || enterGrid) && index == openingIndex) gridFocus else null,
                                    onPendingDone = { pending = null },
                                    onFocus = { p -> focused = Focused(row, p) },
                                    markOf = { p -> markOf(row, p) },
                                    onLongPress = { p -> if (mayRecord(row, p) || markOf(row, p) != null) choice = RecordChoice(row, p) },
                                    onShift = { start, focus -> paged = true; windowStart = start; pending = row.channel.ref to focus },
                                    onChannel = if (!phone) null else { { playLiveChannel(row.channel) } },
                                    onPlay = { p -> selectProgram(row, p) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    choice?.let { c ->
        val key = markKey(c.row.channel, c.programme)
        // What the server said of a record made from the sheet, which stays open on a phone.
        var said by remember(c) { mutableStateOf<String?>(null) }
        // What it last did, for when the guide is loaded again under it.
        var last by remember(c) { mutableStateOf(markOf(c.row, c.programme)) }
        val mark = openMark(marks, rows, c.row.channel, c.programme, last)
        RecordDialog(
            c = c, now = now, dvr = dvr, mark = mark, mayRecord = mayRecord(c.row, c.programme),
            busy = key in busy, note = said,
            dismiss = { choice = null },
            open = { play ->
                choice = null
                if (play is Play.Live && onSelectLiveChannel != null) {
                    playLiveChannel(play.channel)
                } else {
                    nav.open(Route.Player(play))
                }
            },
            lineup = lineup,
            remove = { request ->
                choice = null
                if (mark != null) confirm = GuideRemoval(c, mark, request)
            },
            act = { work ->
                if (!phone) choice = null
                val before = mark
                if (key !in busy) {
                    busy = busy + key
                    said = null
                    fun say(text: String?) { if (choice == c) said = text else notice = text }
                    scope.launch {
                        try {
                            if (!latestDvr.canRecord) return@launch
                            if (before != null && openMark(marks, rows, c.row.channel, c.programme, last = null) != before) return@launch
                            nav.load { work() }
                                .onSuccess { (made, warning) ->
                                    marks = marks + (key to made)
                                    last = made
                                    say(warning)
                                    if (seriesRuleChanged(before, made)) reloads++
                                }
                                .onFailure { e ->
                                    if (cancelRefused(e)) {
                                        // What it is now comes from the recording. No canDelete: the dialog
                                        // reads it again when opened, also when this read fails.
                                        before?.let { b ->
                                            val state = b.id?.let { id -> nav.load { client.recording(id) }.getOrNull()?.state } ?: b.state
                                            val fresh = b.copy(state = state, canDelete = null)
                                            marks = marks + (key to fresh)
                                            last = fresh
                                        }
                                        say(CANCEL_REFUSED)
                                    } else if (e !is ClientError.SignedOut) say(e.message ?: "That didn't work. Try again later.")
                                }
                        } finally {
                            busy = busy - key
                        }
                    }
                }
            },
            client = client,
        )
    }
    confirm?.let { pendingRemoval ->
        val (target, original, request) = pendingRemoval
        fun stillAllowed(): Boolean {
            val latest = openMark(marks, rows, target.row.channel, target.programme, last = null)
            return removalStillAllowed(latestDvr, request.removal, original, latest)
        }
        if (stillAllowed()) {
            RemovalDialog(request.copy(perform = {
                if (stillAllowed()) request.perform()
            })) { confirm = null }
        } else {
            LaunchedEffect(pendingRemoval) { if (confirm === pendingRemoval) confirm = null }
        }
    }
    if (confirm == null) notice?.let { text ->
        val ok = remember { FocusRequester() }
        ChoiceDialog(text, { notice = null }) { ChoiceButton("OK", ok) { notice = null } }
    }
}

/**
 * The dialog for a guide program, and a phone's program sheet: Watch now for
 * one on now, Play from the start for one in the archive, Play once there is a
 * recording; Record, Record series and Record new episodes when it isn't
 * recorded yet; and for one that is, Cancel, Stop (keeping what was recorded,
 * where the server can), Stop and delete, Delete or Cancel series. [act] runs
 * the chosen call and gets back the program's new mark and a warning to show,
 * if any; [remove] asks before anything is stopped, canceled or deleted.
 */
@Composable
private fun RecordDialog(
    c: RecordChoice,
    now: Instant,
    dvr: DvrInfo,
    mark: ProgrammeRecording?,
    mayRecord: Boolean,
    /** A call for this program is under way: its answer comes before another choice. */
    busy: Boolean,
    /** What the last call came back with. */
    note: String?,
    dismiss: () -> Unit,
    open: (Play) -> Unit,
    lineup: ChannelLineup,
    remove: (RemovalRequest) -> Unit,
    act: (suspend () -> Pair<ProgrammeRecording?, String?>) -> Unit,
    client: io.github.reeltinee.app.api.ReeltineeClient,
) {
    val p = c.programme
    val brand = LocalBrand.current
    val first = remember { FocusRequester() }
    var focusGiven = false
    fun focusOnce(): FocusRequester? = if (focusGiven) null else { focusGiven = true; first }
    // Kept out here: the choices leave the dialog while a call runs, and a private one that failed stays private.
    var shared by remember(c) { mutableStateOf(true) }
    // The recording itself, read below.
    var detail by remember(mark?.id) { mutableStateOf<Recording?>(null) }
    ChoiceDialog(p.title, dismiss) {
        val line = listOfNotNull(Format.span(p.startAt, p.stopAt), c.row.channel.title, mark?.let { recordingLabel(detail?.state ?: it.state) })
        Text(line.joinToString("  ·  "), style = MaterialTheme.typography.bodyMedium, color = brand.textMuted)
        (p.description ?: p.subtitle)?.takeIf { LocalPhone.current && it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = brand.text, maxLines = 6, overflow = TextOverflow.Ellipsis)
        }
        note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = brand.accentText) }
        if (busy) {
            Text("One moment…", style = MaterialTheme.typography.bodyMedium, color = brand.textMuted)
            ChoiceButton("Close", focusOnce(), dismiss)
            return@ChoiceDialog
        }
        if (p.onAt(now) || p.onAt(Instant.now())) {
            ChoiceButton("Watch now", focusOnce()) { open(Play.Live(c.row.channel, lineup)) }
        } else if (p.replayable(Instant.now())) {
            ChoiceButton("Start over", focusOnce()) { open(Play.Catchup(c.row.channel, p, lineup)) }
        }
        fun record(series: String?) = act {
            val res = client.scheduleRecording(c.row.channel.ref, p.start, series, shared.takeIf { dvr.chooseVisibility })
            val r = res.recording
            val rule = res.series
            // A series rule records every airing, so the guide's marks change beyond this one.
            val state = when {
                series != null -> "series"
                r != null -> r.state ?: "scheduled"
                else -> "series"
            }
            val m = ProgrammeRecording(
                id = r?.id,
                state = state,
                series = rule?.id,
                owner = r?.owner ?: rule?.owner,
                mine = r?.mine ?: rule?.mine,
                shared = r?.shared,
                canDelete = r?.canDelete ?: rule?.canDelete ?: true,
            )
            m to res.warnings.joinToString("\n") { it.message }.ifEmpty { null }
        }
        if (mark == null && mayRecord) {
            ChoiceButton("Record", focusOnce()) { record(null) }
            if (dvr.series) {
                ChoiceButton("Record all episodes") { record("all") }
                ChoiceButton("Record new episodes") { record("new") }
            }
        } else if (recordingOffersAnotherTry(mark, mayRecord)) {
            ChoiceButton("Record again", focusOnce()) { record(null) }
        }
        if (dvr.chooseVisibility && mayRecord && (mark == null || recordingOffersAnotherTry(mark, mayRecord))) {
            ChoiceButton(if (shared) "Shared: On" else "Shared: Off") { shared = !shared }
        }
        // The guide's mark says only the state: who scheduled it and what this
        // member may do come from the recording itself, or from the series rule
        // when there's no recording yet.
        var rule by remember(mark?.series) { mutableStateOf<RecordingSeries?>(null) }
        // The mark last read (or an older server with no such call, which says nothing more than
        // the mark), and the one that couldn't be.
        var read by remember { mutableStateOf<MarkRef?>(null) }
        var failed by remember { mutableStateOf<MarkRef?>(null) }
        var detailTries by remember { mutableStateOf(0) }
        LaunchedEffect(mark?.id, mark?.series, mark?.canDelete, mark?.state, dvr.series, detailTries) {
            val markId = mark?.id
            val ruleId = mark?.series?.takeIf { markId == null && dvr.series && it.isNotBlank() }
            if (mark != null && (markId != null || ruleId != null) && (mark.canDelete == null || recordingSaved(mark))) {
                val ref = refOf(mark)
                failed = null
                try {
                    if (markId != null) {
                        detail = client.recording(markId)
                    } else {
                        // A rule the list leaves out is gone, or not this member's to see.
                        rule = client.recordingSeries().firstOrNull { it.id == ruleId }
                            ?: RecordingSeries(id = ruleId.orEmpty(), title = p.title, canDelete = false)
                    }
                    read = ref
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: io.github.reeltinee.app.api.ClientError.Server) {
                    // No such call on an older server. A rule that can't be looked up stays unknown.
                    if (e.status == 404 && markId != null) read = ref else failed = ref
                } catch (_: Exception) {
                    failed = ref
                }
            }
        }
        val current = mark?.let { ownedMark(it, detail, rule) }
        val id = current?.id
        val ownerKnown = recordingOwnerKnown(mark, read)
        if (!ownerKnown && dvr.canRecord) {
            if (failed != null && failed == mark?.let(::refOf)) {
                Text("Couldn't check whose recording this is.", style = MaterialTheme.typography.bodyMedium, color = LocalBrand.current.textMuted)
                ChoiceButton("Try again", focusOnce()) { detailTries++ }
            } else {
                Text("Checking whose recording this is…", style = MaterialTheme.typography.bodyMedium, color = LocalBrand.current.textMuted)
            }
        }
        // Finished: it plays from where it was left, for Kids too.
        detail?.let { d ->
            val item = d.item
            if (item != null && d.state != "scheduled" && d.state != "recording") {
                ChoiceButton("Play", focusOnce()) {
                    open(Play.Title(item, d.title, d.channelName, d.positionMs ?: 0, attribution = scheduledBy(d.owner, d.mine)))
                }
            }
        }
        val canRemove = ownerKnown && recordingCanBeRemoved(current) && dvr.canRecord
        val scheduler = Removal.scheduler(current?.mine, current?.owner?.name)
        if (id != null && current != null && current.state != "series" && canRemove) {
            if (current.state == "recording" && dvr.stop) {
                ChoiceButton(Removal.Stop.action, focusOnce()) {
                    remove(RemovalRequest(Removal.Stop, p.title, scheduler) {
                        act {
                            // No canDelete: opened again, it's read afresh, with what there is to play.
                            val r = client.stopRecording(id)
                            ProgrammeRecording(r.id, r.state ?: "stopped", current.series, current.owner, current.mine, current.shared) to null
                        }
                    })
                }
            }
            val removal = Removal.deleting(current.state)
            ChoiceButton(removal.action, focusOnce()) {
                remove(RemovalRequest(removal, p.title, scheduler) { act { client.deleteRecording(id, onlyScheduled = removal == Removal.Cancel); null to null } })
            }
        }
        val series = seriesRuleToCancel(current)
        if (series != null && dvr.series && ownerKnown) {
            ChoiceButton(Removal.CancelSeries.action, focusOnce()) {
                remove(RemovalRequest(Removal.CancelSeries, p.title, scheduler) { act { client.deleteRecordingSeries(series); null to null } })
            }
        }
        ChoiceButton("Close", focusOnce(), dismiss)
    }
}

@Composable
internal fun CategoryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val brand = LocalBrand.current
    val shape = RoundedCornerShape(10.dp)
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.tap(onClick),
        shape = FilterChipDefaults.shape(shape = shape, focusedShape = shape, selectedShape = shape, focusedSelectedShape = shape),
        border = FilterChipDefaults.border(
            border = Border.None,
            selectedBorder = Border.None,
            focusedBorder = Border(BorderStroke(2.5.dp, brand.focus), shape = shape),
            focusedSelectedBorder = Border(BorderStroke(2.5.dp, brand.focus), shape = shape),
        ),
        colors = FilterChipDefaults.colors(
            containerColor = brand.surface, contentColor = brand.text,
            selectedContainerColor = brand.surfaceRaised, selectedContentColor = brand.text,
            focusedContainerColor = brand.surfaceRaised, focusedContentColor = brand.text,
            focusedSelectedContainerColor = brand.surfaceRaised, focusedSelectedContentColor = brand.text,
        ),
    ) { Text(label, style = MaterialTheme.typography.labelMedium) }
}

/** The guide's way into the guide categories editor. */
@Composable
private fun EditCategoriesChip(requester: FocusRequester, onClick: () -> Unit) {
    Box(Modifier.focusRequester(requester)) { CategoryChip("Edit categories", selected = false, onClick = onClick) }
}

/**
 * TV guide top header: small 16:9 picture at the top left (leaving room for the live PlayerSurface
 * when embedded inside Live TV) with the focused program's meta, Display title, description, and
 * status beside it. Fixed height so focus moves never shift the grid.
 */
@Composable
private fun TvGuideHeader(
    focused: () -> Focused?,
    highlighted: () -> Boolean,
    now: Instant,
    markOf: (Focused) -> ProgrammeRecording?,
    hint: (Focused) -> String?,
    watchingChannelRef: String?,
    embedded: Boolean,
) {
    val brand = LocalBrand.current
    val f = focused()
    val p = f?.programme
    val art = p?.backdrop ?: p?.image
    var still by remember { mutableStateOf(art) }
    LaunchedEffect(art) {
        delay(120)
        still = art
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(152.dp)
            .padding(start = Gutter, end = 24.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Top-left 16:9 picture slot (transparent when embedded so the shrunk live video shows here).
        Box(
            Modifier
                .height(138.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(DesignTokens.pictureRadiusTv))
                .then(if (embedded) Modifier else Modifier.background(brand.surface)),
            contentAlignment = Alignment.Center,
        ) {
            if (!embedded) {
                if (still != null) {
                    RemoteImage(still, Modifier.fillMaxSize(), ContentScale.Crop, size = ArtSize.Wide)
                } else if (f?.channel?.image != null) {
                    RemoteImage(f.channel.image, Modifier.size(96.dp, 58.dp), ContentScale.Fit, size = ArtSize.Logo)
                }
            }
        }
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            if (f == null) {
                Text(
                    "Live TV Guide",
                    fontFamily = BricolageDisplay,
                    fontWeight = FontWeight.Bold,
                    fontSize = 26.sp,
                    letterSpacing = (-0.015).em,
                    color = brand.text,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Pick a program on now to watch it, or one in the archive to watch from its start.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = brand.textMuted,
                    maxLines = 2,
                )
                return@Column
            }
            val channelLine = listOfNotNull(f.channel.numberText, f.channel.title).joinToString("  ")
            val spanLine = p?.let { Format.span(it.startAt, it.stopAt) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (p != null && p.replayable(now)) {
                    LiveBadge("START OVER")
                    Spacer(Modifier.width(8.dp))
                }
                HighlightedTitle(
                    channelLine, brand.text.copy(alpha = 0.82f), false, 13.5.sp,
                    modifier = Modifier.weight(1f, fill = false).testTag("guide.hero.channel"), fill = false,
                )
                // Unweighted children measure first. Only the channel name gives way.
                if (spanLine != null) {
                    Text(
                        "  ·  $spanLine", fontFamily = Bricolage, fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp, color = brand.text, maxLines = 1, modifier = Modifier.testTag("guide.times"),
                    )
                }
                hint(f)?.let {
                    Text(
                        "    $it",
                        fontFamily = Bricolage,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = brand.text,
                        maxLines = 1,
                        modifier = Modifier.testTag("guide-hint"),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            HighlightedTitle(
                p?.title ?: guideFallbackTitle(f.channel), brand.text, highlighted(), 28.sp,
                family = BricolageDisplay, weight = FontWeight.Bold,
            )
            (p?.description ?: p?.subtitle)?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(4.dp))
                Text(
                    it,
                    fontFamily = Bricolage,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp,
                    color = brand.text.copy(alpha = 0.88f),
                    maxLines = 2,
                )
            }
            Spacer(Modifier.height(6.dp))
            val status = when {
                watchingChannelRef == f.channel.ref && (p == null || p.onAt(now)) ->
                    "You are watching this. Select for full screen."
                p == null -> "Live. Select to watch."
                p.onAt(now) -> "${LiveTv.minutesLeft(p, now)}. Select to watch."
                p.startAt.isAfter(now) -> "starts in ${Format.remaining(Duration.between(now, p.startAt).toMillis())}"
                p.replayable(now) -> "Start over."
                else -> "This has ended."
            }
            val recState = markOf(f)?.let { "  ·  ${recordingLabel(it.state)}" }.orEmpty()
            HighlightedTitle(status + recState, brand.text, false, 13.sp)
        }
    }
}

/** A hardware keyboard can focus a grid cell on a touch device. A tap opens its sheet directly. */
@Composable
private fun FocusedDetails(focused: () -> Focused?, now: Instant, markOf: (Focused) -> ProgrammeRecording?) {
    val f = focused() ?: return
    val brand = LocalBrand.current
    val p = f.programme
    val artWidth = sideRoom(380.dp) - 20.dp
    Box(Modifier.fillMaxWidth().height(DetailsHeight)) {
        if (!Portrait) Box(Modifier.align(Alignment.TopEnd).fillMaxHeight().width(artWidth)) {
            RemoteImage(p?.backdrop ?: p?.image, Modifier.fillMaxSize(), size = ArtSize.Wide)
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to brand.background, 1f to Color.Transparent)))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to brand.background)))
        }
        Column(Modifier.padding(start = Gutter, top = 10.dp, end = sideRoom(380.dp))) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when {
                    p == null || p.onAt(now) -> { LiveBadge(); Spacer(Modifier.width(10.dp)) }
                    p.replayable(now) -> { LiveBadge("START OVER"); Spacer(Modifier.width(10.dp)) }
                }
                HighlightedTitle(listOfNotNull(f.channel.numberText, f.channel.title).joinToString("  "),
                    brand.highlight, false, MaterialTheme.typography.labelMedium.fontSize)
            }
            Spacer(Modifier.height(4.dp))
            HighlightedTitle(p?.title ?: f.channel.title, brand.text, true, MaterialTheme.typography.headlineSmall.fontSize)
            if (p != null) {
                val start = p.startAt
                val label = when {
                    p.onAt(now) -> "${Format.span(start, p.stopAt)}  ·  ${LiveTv.minutesLeft(p, now)}"
                    start.isAfter(now) -> "${Format.span(start, p.stopAt)}  ·  starts in ${Format.remaining(Duration.between(now, start).toMillis())}"
                    else -> Format.span(start, p.stopAt)
                }
                val state = markOf(f)?.let { "  ·  ${recordingLabel(it.state)}" }.orEmpty()
                Text(label + state, style = MaterialTheme.typography.bodySmall, color = brand.textMuted)
                (p.description ?: p.subtitle)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = brand.text, maxLines = 2)
                }
            }
        }
    }
}

/**
 * The bar over a TV's grid: ‹ the day and the two hours on screen ›, the ↺ legend
 * while the mark shows, and the clock. The arrows stay focusable at the end of what
 * the server keeps (dimmed, doing nothing), so focus never drops off a disabled one.
 */
@Composable
private fun GuideBar(
    label: String,
    canEarlier: Boolean,
    canLater: Boolean,
    showsReplay: Boolean,
    now: Instant,
    earlier: FocusRequester,
    groups: FocusRequester,
    onPage: (later: Boolean) -> Unit,
) {
    val brand = LocalBrand.current
    Row(Modifier.fillMaxWidth().height(44.dp).padding(start = 10.dp, end = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        BarArrow("‹", "Earlier", canEarlier, Modifier.focusRequester(earlier).onPreviewKeyEvent {
            it.type == KeyEventType.KeyDown && it.key == Key.DirectionLeft && groups.enterCategories()
        }) { onPage(false) }
        // A width of its own, so › doesn't slide about as the label's length changes.
        Text(
            label, style = MaterialTheme.typography.titleMedium, color = brand.text, textAlign = TextAlign.Center, maxLines = 1,
            modifier = Modifier.widthIn(min = 320.dp).padding(horizontal = 12.dp).testTag("guide-day"),
        )
        BarArrow("›", "Later", canLater) { onPage(true) }
        Spacer(Modifier.weight(1f))
        if (showsReplay) {
            Text("↺ Start over", style = MaterialTheme.typography.labelMedium, color = brand.textMuted)
            Spacer(Modifier.width(24.dp))
        }
        Text(Format.time(now), style = MaterialTheme.typography.titleMedium, color = brand.text, modifier = Modifier.testTag("guide-clock"))
    }
}

// When the selected filter has scrolled out of composition, let spatial focus find a visible one.
private fun FocusRequester.enterCategories(): Boolean = runCatching { requestFocus() }.getOrDefault(false)

@Composable
private fun BarArrow(text: String, label: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val brand = LocalBrand.current
    Surface(
        onClick = { if (enabled) onClick() },
        modifier = modifier.size(48.dp, 36.dp).semantics { contentDescription = label },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = brand.surface, contentColor = if (enabled) brand.text else brand.textMuted.copy(alpha = 0.4f),
            focusedContainerColor = brand.focus, focusedContentColor = if (enabled) brand.background else brand.background.copy(alpha = 0.5f),
        ),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(text, style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun TimeRuler(windowStart: Instant, perMinute: Dp, now: Instant, onPage: ((forward: Boolean) -> Unit)? = null) {
    val brand = LocalBrand.current
    Box(Modifier.fillMaxWidth().height(if (onPage != null) PhoneRulerHeight else 26.dp)) {
        // A phone has no Left and Right to page the time: earlier and later buttons over the channels.
        if (onPage != null) {
            Row(Modifier.width(ChannelColumn - 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                PageButton("‹", "Earlier") { onPage(false) }
                PageButton("›", "Later") { onPage(true) }
            }
        }
        for (i in 0 until (WINDOW_MINUTES / 30).toInt()) {
            val t = windowStart.plus(HalfHour.multipliedBy(i.toLong()))
            Text(
                Format.time(t), style = MaterialTheme.typography.labelMedium, color = brand.textMuted,
                modifier = Modifier.offset(x = ChannelColumn + perMinute * (30f * i) + 6.dp),
            )
        }
        val nowMinutes = Duration.between(windowStart, now).toMinutes()
        if (nowMinutes in 0 until WINDOW_MINUTES) {
            val x = ChannelColumn + perMinute * nowMinutes.toFloat()
            Box(
                Modifier
                    .offset(x = x - 4.dp, y = if (onPage != null) 22.dp else 18.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(brand.live),
            )
        }
    }
}

/** Keep channel playback separate from the program actions, just as in the grid. */
@Composable
private fun NowNextRow(
    row: GuideRow,
    now: Instant,
    markOf: (Programme) -> ProgrammeRecording?,
    mayRecord: (Programme) -> Boolean,
    onChannel: () -> Unit,
    onProgram: (Programme) -> Unit,
) {
    val brand = LocalBrand.current
    val channel = row.channel
    val current = LiveTv.on(row, now)
    val next = LiveTv.upNext(row, now)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp)
                .clickable(onClickLabel = "Watch live", role = androidx.compose.ui.semantics.Role.Button, onClick = onChannel)
                .semantics { contentDescription = channel.title },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            channel.numberText?.let { Text(it, fontSize = 15.sp, color = brand.textMuted) }
            Text(
                channel.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = brand.text,
                modifier = Modifier.weight(1f).clearAndSetSemantics { },
            )
            if (!channel.image.isNullOrEmpty()) {
                RemoteImage(channel.image, Modifier.size(44.dp, 30.dp), ContentScale.Fit, size = ArtSize.Logo)
            }
        }
        if (current == null) Text("No program information", fontSize = 14.sp, color = brand.textMuted)
        for (program in listOfNotNull(current, next)) {
            val on = program == current
            val mark = markOf(program)
            val actionable = on || mayRecord(program) || mark != null
            val whenOn = if (on) "Now · ${LiveTv.minutesLeft(program, now)}" else {
                val day = GuideWindow.dayName(program.startAt, now, ZoneId.systemDefault())
                val time = Format.time(program.startAt)
                if (day == "Today") "Next · $time" else "Next · $day · $time"
            }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(if (on) brand.guideNow else brand.surface)
                    .then(if (actionable) Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { onProgram(program) } else Modifier)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(program.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = brand.text)
                Text(listOfNotNull(whenOn, mark?.let { recordingLabel(it.state) }).joinToString(" · "), fontSize = 14.sp, color = brand.text)
            }
        }
    }
}

/** Keep ordinary channel names on two lines. Only a longer name needs a moving line. */
@Composable
private fun TvChannelName(channel: Channel, modifier: Modifier, highlighted: () -> Boolean) {
    val style = MaterialTheme.typography.labelMedium
    val color = LocalBrand.current.text
    val measure = rememberTextMeasurer()
    BoxWithConstraints(modifier.testTag("guide.channel.${channel.ref}")) {
        val fits = !measure.measure(channel.title, style = style, maxLines = 2, constraints = constraints).hasVisualOverflow
        if (fits || LocalWrapTitles.current) {
            Text(channel.title, style = style, color = color, maxLines = 2)
        } else {
            HighlightedTitle(channel.title, color, highlighted(), style.fontSize)
        }
    }
}

@Composable
private fun GuideRowView(
    row: GuideRow,
    windowStart: Instant,
    windowEnd: Instant,
    perMinute: Dp,
    now: Instant,
    minStart: Instant,
    pending: Pair<String, String>?,
    /** Where Up goes from this row's programs: the bar, for the first row on a TV. */
    upTo: FocusRequester?,
    groups: FocusRequester?,
    channelHighlighted: () -> Boolean,
    /** Optional requester placed on the row's first or on-now cell when the guide opens. */
    rowFocus: FocusRequester? = null,
    onPendingDone: () -> Unit,
    onFocus: (Programme?) -> Unit,
    markOf: (Programme) -> ProgrammeRecording?,
    onLongPress: (Programme) -> Unit,
    onShift: (Instant, String) -> Unit,
    /** A phone's tap on the channel: it plays, whatever its programs offer. */
    onChannel: (() -> Unit)?,
    onPlay: (Programme?) -> Unit,
) {
    val brand = LocalBrand.current
    val programmes = row.programmes
    val visible = programmes.withIndex().filter { (_, p) -> p.stopAt.isAfter(windowStart) && p.startAt.isBefore(windowEnd) }
    Row(Modifier.fillMaxWidth().height(RowHeight).padding(vertical = 3.dp).clipToBounds()) {
        // The channel: its number, logo and name, clipped inside its row so long names never bleed.
        Row(
            Modifier
                .width(ChannelColumn)
                .fillMaxHeight()
                .padding(end = 8.dp)
                .clip(RoundedCornerShape(8.dp))
                .clipToBounds()
                .background(brand.surface.copy(alpha = 0.55f))
                .then(onChannel?.let { Modifier.clickable(onClickLabel = "Watch live", role = androidx.compose.ui.semantics.Role.Button, onClick = it)
                    // A phone shows only the logo when there is one.
                    .semantics { contentDescription = row.channel.title } } ?: Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(row.channel.numberText ?: "", style = MaterialTheme.typography.titleSmall, color = brand.textMuted, maxLines = 1, modifier = Modifier.width(if (LocalPhone.current) 34.dp else 44.dp).padding(start = if (LocalPhone.current) 6.dp else 10.dp))
            Box(Modifier.size(if (LocalPhone.current) 52.dp else 48.dp, 34.dp)) {
                RemoteImage(row.channel.image, Modifier.fillMaxSize(), ContentScale.Fit, size = ArtSize.Logo)
            }
            val name = Modifier.weight(1f).padding(horizontal = 6.dp)
            if (!LocalPhone.current) {
                TvChannelName(row.channel, name, channelHighlighted)
            } else if (row.channel.image.isNullOrEmpty()) {
                // The phone's button already speaks the channel name.
                HighlightedTitle(row.channel.title, brand.text, false, MaterialTheme.typography.labelMedium.fontSize,
                    modifier = name.clearAndSetSemantics { })
            }
        }
        val nowMinutes = Duration.between(windowStart, now).toMinutes()
        val nowX = if (nowMinutes in 0 until WINDOW_MINUTES) perMinute * nowMinutes.toFloat() else null
        Box(Modifier.fillMaxSize().clipToBounds()) {
            // Draw the vertical current-time line behind cells for any gaps between cells.
            if (nowX != null) {
                Box(Modifier.offset(x = nowX - 1.dp).width(2.dp).fillMaxHeight().background(brand.live.copy(alpha = 0.8f)))
            }
            if (visible.isEmpty()) {
                Cell(
                    title = guideFallbackTitle(row.channel), subtitle = "Live", x = 0.dp, width = perMinute * WINDOW_MINUTES.toFloat(),
                    state = CellState.Live, progress = null, nowLineOffsetX = nowX, requester = rowFocus ?: remember { FocusRequester() }, up = upTo,
                    onFocus = { onFocus(null) }, onClick = { onPlay(null) }, onKey = { it == Key.DirectionLeft && groups?.enterCategories() == true },
                )
            }
            val liveVisibleIdx = visible.indexOfFirst { (_, p) -> p.onAt(now) }.takeIf { it >= 0 } ?: 0
            for ((visiblePos, pair) in visible.withIndex()) {
                val (index, p) = pair
                val from = maxOf(p.startAt, windowStart)
                val to = minOf(p.stopAt, windowEnd)
                val x = perMinute * Duration.between(windowStart, from).toMinutes().toFloat()
                val w = perMinute * Duration.between(from, to).toMinutes().toFloat()
                val requester = if (rowFocus != null && visiblePos == liveVisibleIdx) rowFocus else remember(p.start) { FocusRequester() }
                val state = when {
                    p.onAt(now) -> CellState.Live
                    p.replayable(now) -> CellState.Replay
                    p.stopAt.isAfter(now) -> CellState.Later
                    else -> CellState.Past
                }
                val cellNowOffset = nowX?.let { nx -> if (nx >= x && nx <= x + w) nx - x else null }
                Cell(
                    title = p.title,
                    subtitle = if (p.startAt.isBefore(windowStart)) "← ${Format.time(p.startAt)}" else Format.time(p.startAt),
                    x = x, width = w, state = state,
                    progress = if (state == CellState.Live) fraction(from, to, now) else null,
                    nowLineOffsetX = cellNowOffset,
                    requester = requester,
                    up = upTo,
                    mark = markOf(p)?.state,
                    onFocus = { onFocus(p) },
                    onClick = { onPlay(p) },
                    onLongClick = { onLongPress(p) },
                    onKey = { key ->
                        when (key) {
                            Key.DirectionRight -> {
                                if (!p.stopAt.isBefore(windowEnd)) {
                                    programmes.getOrNull(index + 1)?.let { next ->
                                        onShift(shiftWindow(windowStart, next.startAt, true, minStart), next.start)
                                    }
                                    true
                                } else false
                            }
                            Key.DirectionLeft -> {
                                if (visiblePos == 0 && groups != null && (index == 0 || !windowStart.isAfter(minStart))) {
                                    groups.enterCategories()
                                } else if (!p.startAt.isAfter(windowStart) && windowStart.isAfter(minStart)) {
                                    val prev = programmes.getOrNull(index - 1)
                                    val target = prev?.startAt ?: windowStart.minus(HalfHour)
                                    onShift(shiftWindow(windowStart, target, false, minStart), prev?.start ?: p.start)
                                    true
                                } else false
                            }
                            else -> false
                        }
                    },
                )
                if (pending == (row.channel.ref to p.start)) {
                    LaunchedEffect(pending, windowStart) {
                        withFrameNanos { }
                        runCatching { requester.requestFocus() }
                        onPendingDone()
                    }
                }
            }
        }
    }
}

@Composable
internal fun guideCellColor(live: Boolean): Color {
    val brand = LocalBrand.current
    return if (live) brand.guideNow else brand.surface
}

/** Draw after the background and before any program text, including in the mini guide. */
@Composable
internal fun GuideNowLine(x: Dp) {
    Box(Modifier.offset(x = x - 1.dp).width(2.dp).fillMaxHeight().background(LocalBrand.current.live.copy(alpha = 0.78f)))
}

private enum class CellState { Live, Replay, Later, Past }

@Composable
private fun Cell(
    title: String,
    subtitle: String?,
    x: Dp,
    width: Dp,
    state: CellState,
    progress: Float?,
    requester: FocusRequester,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onKey: (Key) -> Boolean,
    /** Horizontal position of the current-time line inside this cell, drawn underneath its text. */
    nowLineOffsetX: Dp? = null,
    /** The program's recording state, for its red dot (a ring for a series rule's). */
    mark: String? = null,
    onLongClick: (() -> Unit)? = null,
    /** Where Up goes instead of the nearest thing above (the first row's way to the bar). */
    up: FocusRequester? = null,
) {
    val brand = LocalBrand.current
    val shape = RoundedCornerShape(8.dp)
    val base = if (state == CellState.Past) brand.surface.copy(alpha = 0.5f) else guideCellColor(state == CellState.Live)
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = Modifier.offset(x = x).width((width - 4.dp).coerceAtLeast(8.dp)).fillMaxHeight()
            .focusRequester(requester)
            .then(up?.let { target -> Modifier.focusProperties { this.up = target } } ?: Modifier)
            .tapOrHold(onLongClick, onClick)
            .onFocusChanged { if (it.isFocused) onFocus() }
            .onPreviewKeyEvent { e -> e.type == KeyEventType.KeyDown && onKey(e.key) },
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, brand.focus), shape = shape)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = base,
            contentColor = if (state == CellState.Past) brand.textMuted else brand.text,
            focusedContainerColor = base,
            focusedContentColor = brand.text,
        ),
    ) {
        Box(Modifier.fillMaxSize()) {
            if (nowLineOffsetX != null) GuideNowLine(nowLineOffsetX)
            Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (mark != null && mark != "failed") {
                        val dot = Modifier.padding(end = 6.dp).size(9.dp).semantics { contentDescription = recordingLabel(mark) }
                        Box(if (mark == "series") dot.border(2.dp, brand.live, CircleShape) else dot.clip(CircleShape).background(brand.live))
                    }
                    // Plays from the start (the archive): the mark the bar's legend explains.
                    if (state == CellState.Replay) {
                        Text("↺", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(end = 6.dp).semantics { contentDescription = "Start over" })
                    }
                    HighlightedTitle(title, if (state == CellState.Past) brand.textMuted else brand.text, false, MaterialTheme.typography.titleSmall.fontSize)
                }
                if (subtitle != null && width > 90.dp) {
                    Text(
                        if (state == CellState.Replay) "$subtitle  ·  Start over" else subtitle,
                        style = MaterialTheme.typography.bodySmall, maxLines = 1,
                    )
                }
            }
        }
    }
}


@Composable
private fun PageButton(text: String, label: String, onClick: () -> Unit) {
    val brand = LocalBrand.current
    Box(
        Modifier.size(40.dp, 32.dp).clip(RoundedCornerShape(8.dp)).background(brand.surface)
            .tap(onClick).semantics { contentDescription = label; role = androidx.compose.ui.semantics.Role.Button },
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.titleMedium, color = brand.text) }
}
