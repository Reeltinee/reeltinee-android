package io.github.reeltinee.app.ui.screens

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.CloseFullscreen
import androidx.compose.material.icons.outlined.Forward30
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.ui.compose.PlayerSurface
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.reeltinee.app.Session
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.NowNext
import io.github.reeltinee.app.api.Programme
import io.github.reeltinee.app.api.Recording
import io.github.reeltinee.app.api.parseTime
import io.github.reeltinee.app.api.scheduledBy
import io.github.reeltinee.app.playback.HdrSubtitles
import io.github.reeltinee.app.playback.PlayerController
import io.github.reeltinee.app.playback.Profiles
import io.github.reeltinee.app.playback.Source
import io.github.reeltinee.app.playback.SubtitleTiming
import io.github.reeltinee.app.playback.WatchingTimer
import io.github.reeltinee.app.ui.ArtSize
import io.github.reeltinee.app.ui.Bricolage
import io.github.reeltinee.app.ui.BricolageDisplay
import io.github.reeltinee.app.ui.CardTitle
import io.github.reeltinee.app.ui.HighlightedTitle
import io.github.reeltinee.app.ui.rememberCardHighlight
import io.github.reeltinee.app.ui.trackCard
import io.github.reeltinee.app.ui.ChoiceButton
import io.github.reeltinee.app.ui.ChoiceDialog
import io.github.reeltinee.app.ui.Format
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalEnterPip
import io.github.reeltinee.app.ui.LocalInPip
import io.github.reeltinee.app.ui.LocalMiniPlayer
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.LocalDvrEnabled
import io.github.reeltinee.app.ui.LocalSportsAvailable
import io.github.reeltinee.app.ui.PlaceTab
import io.github.reeltinee.app.ui.PhoneUnderlineTabs
import io.github.reeltinee.app.ui.Play
import io.github.reeltinee.app.ui.RemoteImage
import io.github.reeltinee.app.ui.TileMotion
import io.github.reeltinee.app.ui.isReduceMotion
import io.github.reeltinee.app.ui.load
import io.github.reeltinee.app.ui.nextEpisodeOf
import io.github.reeltinee.app.ui.tap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant

/** TV Live TV presentation modes: full screen, channel list beside picture, or guide with small picture. */
internal enum class LiveViewMode { Full, ChannelList, Guide }

/** Formatted lines for the live watching label (works cleanly when guide data is missing). */
internal data class LiveLabelData(
    val channelLine: String,
    val programTitle: String,
    val progress: Float?,
    val footerLine: String,
)

internal fun liveLabelText(channel: Channel?, nowNext: NowNext?, now: Instant, nextTime: String): LiveLabelData {
    val ch = nowNext?.channel ?: channel
    val on = nowNext?.now ?: channel?.now
    val next = nowNext?.next
    val channelLine = listOfNotNull(ch?.numberText, ch?.title).joinToString(" ")
    val programTitle = on?.title?.takeIf { it.isNotBlank() } ?: ch?.title.orEmpty()
    val progress = on?.let { LiveTv.progress(it, now) }
    val footer = when {
        on != null && next != null -> "${LiveTv.minutesLeft(on, now)}. Next at $nextTime: ${next.title}"
        on != null -> LiveTv.minutesLeft(on, now)
        else -> "Live"
    }
    return LiveLabelData(channelLine, programTitle, progress, footer)
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun PlayerScreen(
    requested: Play,
    session: Session,
    onOpenLiveTab: ((String) -> Unit)? = null,
    onLeaveLive: (() -> Unit)? = null,
) {
    // Start over turns the channel into its program on now from the start; Jump to live (or reaching
    // what has aired) turns it back, on this same screen.
    var current by remember { mutableStateOf(requested) }
    val play = current
    val brand = LocalBrand.current
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val phone = LocalPhone.current
    val inPip = LocalInPip.current
    val enterPip = LocalEnterPip.current
    val miniPlayer = LocalMiniPlayer.current
    val reduceMotion = remember(context) { isReduceMotion(context) }

    // From the channels screen, its preview player goes fullscreen as it is: one decoder, no restart.
    val preview = LocalLivePreview.current
    val liveTv = LocalLiveTv.current
    val homeStore = LocalHomeStore.current

    // Stop any existing small player before starting a different play so two sounds never play at once.
    val claimedMini = remember {
        miniPlayer?.onNewPlayerOpening(requested)
        miniPlayer?.claimExpanded(requested)
    }
    val borrowed = remember {
        claimedMini == null && preview != null && (requested as? Play.Live)?.fromPreview == true &&
            preview.controller != null && preview.channel?.ref == requested.channel.ref
    }
    val controller = remember {
        claimedMini
            ?: if (borrowed) preview!!.controller!!
            else PlayerController(context, client, session.profile, session.scope, nav.onError, owner = { session.current?.key }, ownership = session.playback)
    }
    // The profile's languages (server preferences): audio, and subtitles by the profile's rule.
    LaunchedEffect(controller, client) {
        val prefs = try { client.preferences() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
        prefs?.let { withContext(Dispatchers.Main) { controller.setLanguages(io.github.reeltinee.app.playback.LanguagePrefs.of(it)) } }
    }
    var titlePlay by remember { mutableStateOf(play as? Play.Title) }
    val savePosition = io.github.reeltinee.app.ui.LocalSaveWatching.current
    fun saveWatching(title: Play.Title?) {
        if (title != null) savePosition(title, controller)
    }
    var adopted by remember { mutableStateOf(borrowed || claimedMini != null) }
    var handedToMini by remember { mutableStateOf(false) }
    var tuning by remember { mutableStateOf(play is Play.Live && !adopted) }

    var channel by remember { mutableStateOf((play as? Play.Live)?.channel ?: (play as? Play.Catchup)?.channel) }
    var tune by remember { mutableIntStateOf(0) }
    var origin by remember {
        val live = requested as? Play.Live
        val opening = live?.lineup ?: (requested as? Play.Catchup)?.lineup ?: ChannelLineup(emptyList())
        // Only Channels can borrow the shared page. A search result may have
        // exactly the same prefix but must never acquire its continuation.
        val fromChannels = live?.fromChannels == true && liveTv != null &&
            followsRows(opening.channels(), liveTv.rows?.map { it.channel.ref })
        mutableStateOf(if (fromChannels) liveTv.snapshot() else opening)
    }
    val hidden by client.hiddenChannels.collectAsState()
    LaunchedEffect(hidden, channel?.ref) {
        if (channel?.ref in hidden.orEmpty()) {
            controller.release()
            nav.back()
        }
    }
    val selected = remember(origin, hidden) { origin.visible(hidden.orEmpty()) }
    val opened = remember(liveTv, selected, hidden) {
        if (selected.cursor != null) liveTv?.browser(scope, selected) else null
    }
    // Evaluate fallback against all the rows we have now. In particular, one
    // channel plus a cursor is not a single-channel result.
    val available = remember(selected, opened?.rows) { opened?.lineup() ?: selected.channels() }
    val fallback = remember(available, opened?.hasMore, channel?.ref) {
        opened?.hasMore != true && LiveTv.needsGuide(available, channel?.ref)
    }
    val guide = remember(liveTv, fallback, play is Play.Live, hidden) {
        if (fallback && play is Play.Live) liveTv?.browser(scope) else null
    }
    val pages = guide ?: opened
    val browser = remember(liveTv, pages, hidden) { liveTv?.browser(scope) }
    LaunchedEffect(guide) { guide?.reload() }
    // Resolve the lineup independently of the tune. A late guide answer never starts playback.
    val lineup = remember(available, guide?.rows, hidden) {
        if (guide?.rows.isNullOrEmpty()) available
        else guide.lineup().filterNot { it.ref in hidden.orEmpty() }
    }
    fun snapshot() = pages?.takeIf { !it.rows.isNullOrEmpty() }?.snapshot() ?: selected
    LaunchedEffect(pages, lineup, channel?.ref) {
        if (pages != null && pages.hasMore && lineup.indexOfFirst { it.ref == channel?.ref } !in 0 until lineup.lastIndex) {
            pages.loadMore()
        }
    }
    var fromStart by remember { mutableStateOf((requested as? Play.Live)?.recording) }
    var nowNext by remember { mutableStateOf<NowNext?>(null) }

    // Home is only a sample. Once all pages have arrived, even an empty list wins.
    val sample = remember(homeStore.home) { HomeModel.favoriteChannelRefs(homeStore.home) }
    val pendingSaves = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    val isChannelSaved = channel?.ref?.let { ref ->
        pendingSaves[ref] ?: liveTv?.isSaved(ref, sample) ?: (ref in sample)
    } == true

    fun toggleSaveChannel() {
        val ch = channel ?: return
        if (ch.ref in pendingSaves) return
        val next = !isChannelSaved
        pendingSaves[ch.ref] = next
        scope.launch {
            try {
                nav.load { client.setFavorite(ch.ref, next) }.onSuccess {
                    liveTv?.saved(ch, next)
                    liveTv?.refresh(reloadRows = liveTv.category == LiveTv.FAVORITES)
                    homeStore.retry()
                }
            } finally {
                pendingSaves.remove(ch.ref)
            }
        }
    }

    fun leaveLiveTv() {
        if (play is Play.Live && onLeaveLive != null) onLeaveLive() else nav.back()
    }

    fun minimizeToSmallPlayer() {
        if (!phone || miniPlayer == null || tuning || !controller.canMinimize) return
        handedToMini = true
        val enriched = when (val cur = current) {
            is Play.Live -> {
                val c = channel ?: cur.channel
                Play.Live(c.copy(now = nowNext?.now ?: c.now), snapshot(), recording = fromStart)
            }
            is Play.Title -> titlePlay ?: cur
            else -> cur
        }
        miniPlayer.adopt(enriched, controller)
        nav.back()
    }

    DisposableEffect(controller) {
        if (borrowed) preview?.expanded = true
        onDispose {
            if (handedToMini) return@onDispose
            saveWatching(titlePlay)
            controller.onLiveEdge = {}
            // Back returns focus, never a running tuner. Replacement is also an exit.
            if (borrowed && preview?.controller === controller) {
                preview.last = channel?.ref
                preview.leave()
            } else controller.release()
        }
    }

    var startOffer by remember { mutableStateOf<Recording?>(null) }

    fun startOver(c: Channel, p: Programme) {
        current = Play.Catchup(c, p, snapshot())
    }

    fun backToLive() {
        val c = (current as? Play.Catchup)?.channel ?: return
        current = Play.Live(c, snapshot())
        tune++
    }
    DisposableEffect(controller) {
        controller.onLiveEdge = { backToLive() }
        onDispose { if (!handedToMini) controller.onLiveEdge = {} }
    }

    fun startChannel(c: Channel, recording: Recording? = null) {
        startOffer = null
        fromStart = recording
        tuning = false
        controller.play(Source.Live(c, recording?.item))
    }

    LaunchedEffect(tune, play) {
        val c = channel ?: return@LaunchedEffect
        if (play !is Play.Live) return@LaunchedEffect
        if (adopted) {
            adopted = false
            tuning = false
            return@LaunchedEffect
        }
        if (tune > 0) {
            startChannel(c)
            return@LaunchedEffect
        }
        val cutoff = Instant.now().minusSeconds(START_OVER_MIN_AGE_SECONDS)
        val recordings = withTimeoutOrNull(START_OVER_LOOKUP_MS) {
            nav.load { client.dvrRecordings() }.getOrNull()
        }
        withContext(Dispatchers.Main.immediate) {
            val recording = recordings.orEmpty().filter {
                it.channel == c.ref && it.state == "recording" && it.item != null &&
                    parseTime(it.start ?: it.programmeStart)?.isBefore(cutoff) == true
            }.maxByOrNull { parseTime(it.start ?: it.programmeStart) ?: Instant.EPOCH }
            if (recording == null) startChannel(c) else {
                startOffer = recording
                delay(START_OVER_RESPONSE_MS)
                if (startOffer === recording) startChannel(c)
            }
        }
    }
    LaunchedEffect(titlePlay, play) {
        if (play is Play.Live) return@LaunchedEffect
        if (adopted) {
            adopted = false
            return@LaunchedEffect
        }
        val title = titlePlay
        when {
            title != null -> controller.play(Source.Title(title.ref, title.startMs, fromLink = title.fromLink))
            play is Play.Catchup -> controller.play(Source.Catchup(play.channel, play.programme))
        }
    }
    LaunchedEffect(channel?.ref, play is Play.Live) {
        val c = channel ?: return@LaunchedEffect
        if (play !is Play.Live) return@LaunchedEffect
        while (true) {
            nav.load { client.nowNext(c.ref) }.onSuccess { nowNext = it }
            delay(nowNextRefreshMs(nowNext?.now?.stopAt, Instant.now()))
        }
    }
    val liveMode = play is Play.Live && (fromStart == null || controller.live)

    // Keep screen on while playing; leaving app stops live stream / frees tuner unless in system PiP.
    val view = LocalView.current
    DisposableEffect(controller.playing) {
        view.keepScreenOn = controller.playing
        onDispose { view.keepScreenOn = false }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val covered = session.step != null || session.pendingPair != null
    DisposableEffect(lifecycle, inPip, covered) {
        if (covered) controller.park()
        if (inPip && !covered) session.setPlaying(true)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (!inPip) {
                        session.setPlaying(false)
                        saveWatching(titlePlay)
                        controller.park()
                    }
                }
                Lifecycle.Event.ON_START -> {
                    // MainActivity checks idle on return. A pending picker can remove
                    // this screen a frame later, so don't resume underneath it.
                    if (!covered && !inPip && session.picker == null && !session.checkIdle()) {
                        session.setPlaying(true)
                        if (controller.parked) controller.unpark()
                    }
                }
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            session.setPlaying(false)
        }
    }

    // Detail line under the title for VOD.
    var detail by remember { mutableStateOf<String?>(null) }
    var heading by remember { mutableStateOf<String?>(null) }
    var canSearchSubtitles by remember { mutableStateOf(false) }
    var searchingSubtitles by remember { mutableStateOf(false) }
    LaunchedEffect(titlePlay) {
        detail = null
        heading = null
        canSearchSubtitles = false
        val t = titlePlay ?: return@LaunchedEffect
        val d = nav.load { client.item(t.ref) }.getOrNull() ?: return@LaunchedEffect
        canSearchSubtitles = d.subtitleSearch
        if (d.kind == "episode") {
            val season = d.parent?.let { p -> nav.load { client.item(p) }.getOrNull() }?.takeIf { it.kind == "season" }?.number
            heading = t.subtitle ?: d.title
            detail = listOfNotNull(t.attribution ?: scheduledBy(d.owner, d.mine), season?.let { "S${it.toInt()}" }, d.number?.let { "E${it.toInt()}" }, d.title).joinToString(" · ")
        } else {
            detail = listOfNotNull(t.attribution ?: scheduledBy(d.owner, d.mine), d.year?.toString(), d.genres?.firstOrNull(), (d.runtimeSeconds ?: (controller.durationMs / 1000)).takeIf { it > 0 }?.let { Format.minutes(it * 1000) })
                .joinToString(" · ").ifEmpty { null }
        }
    }

    val gutter = if (phone) 16.dp else 40.dp
    // Live TV on TV starts in Full screen with the 4-second ink label; VOD starts with controls visible.
    val isTvLive = !phone && play is Play.Live
    val isPhoneLive = phone && play is Play.Live
    // The controller sets failed only after its last automatic attempt.
    val trouble = play is Play.Live && controller.failed && !tuning && !controller.reconnecting
    var miniStep by remember(play, inPip, hidden) { mutableStateOf<Int?>(null) }
    var liveView by remember { mutableStateOf(LiveViewMode.Full) }
    var phoneFullScreen by remember { mutableStateOf(false) }
    var liveTagVisible by remember { mutableStateOf(isTvLive) }
    var liveTagPoke by remember { mutableIntStateOf(0) }
    var overlay by remember { mutableStateOf(!isTvLive && !isPhoneLive) }
    var panel by remember { mutableStateOf<PanelSection?>(null) }
    var poke by remember { mutableIntStateOf(0) }
    var clock by remember { mutableLongStateOf(0L) }
    var behind by remember { mutableLongStateOf(0L) }
    var wallNow by remember { mutableStateOf(Instant.now()) }
    val root = remember { FocusRequester() }
    val playButton = remember { FocusRequester() }
    var scrubberFocused by remember { mutableStateOf(false) }
    val trickplaySheets = rememberTrickplaySheets(controller.ticket?.id)
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    var rootFocused by remember { mutableStateOf(false) }
    var swallowOkUp by remember { mutableStateOf(false) }

    // Channel-change step-back & roll animation (0.5 s critically damped spring in graphicsLayer).
    val zapScale = remember { Animatable(1f) }
    val zapRollY = remember { Animatable(0f) }

    // Hide system bars only when truly fullscreen on phone (not in portrait watch screen).
    PhoneFullScreen(phone && (!isPhoneLive || phoneFullScreen) && !inPip)

    val watch = controller.watch
    val timer = watch.timer
    val undoSkip = watch.undoSkip
    fun undo() {
        val s = undoSkip ?: return
        watch.undoSkip = null
        controller.seekTo(s.startMs)
    }

    LaunchedEffect(Unit) {
        while (true) {
            clock = controller.positionMs
            behind = controller.liveBehindMs
            delay(250)
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            wallNow = Instant.now()
        }
    }
    // Live TV ink label auto-hides after 4 seconds while playing.
    LaunchedEffect(liveTagVisible, liveTagPoke, controller.playing, liveView, overlay, panel) {
        if (isTvLive && liveTagVisible && controller.playing && liveView == LiveViewMode.Full && !overlay && panel == null) {
            delay(LIVE_LABEL_HIDE_MS)
            liveTagVisible = false
        }
    }
    // Player controls bar auto-hides after 5 seconds while playing.
    LaunchedEffect(overlay, poke, controller.playing, panel, searchingSubtitles) {
        if (overlay && controller.playing && panel == null && !searchingSubtitles) {
            delay(5_000L)
            overlay = false
        }
    }

    LaunchedEffect(trouble) {
        if (trouble) {
            overlay = false
            panel = null
            liveTagVisible = false
        }
    }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(overlay, panel, liveView, windowFocused, miniStep, trouble, phoneFullScreen) {
        if (windowFocused && liveView == LiveViewMode.Full && miniStep == null && !trouble) runCatching {
            when {
                panel != null -> Unit
                overlay -> playButton.requestFocus()
                else -> root.requestFocus()
            }
        }
    }
    LaunchedEffect(rootFocused, overlay, panel, liveView) {
        if (rootFocused && overlay && panel == null && liveView == LiveViewMode.Full) {
            withFrameNanos { }
            runCatching { playButton.requestFocus() }
        }
    }

    fun recordInput() = timer.input(SystemClock.elapsedRealtime())

    if (!covered && startOffer == null) PlaybackMonitor(controller, liveMode, ::leaveLiveTv)
    LaunchedEffect(controller.ended, watch.deadline == null, covered) {
        if (covered || !controller.ended || watch.deadline != null) return@LaunchedEffect
        val t = titlePlay
        if (t == null) {
            if (play is Play.Live && fromStart != null) channel?.let { startChannel(it) }
            return@LaunchedEffect
        }
        val upcoming = nav.load { nextEpisodeOf(client, t) }.getOrNull()
        if (upcoming == null) nav.back() else {
            saveWatching(t)
            timer.episodeAutoPlayed()
            titlePlay = upcoming
        }
    }

    fun showControls() {
        if (trouble || (isPhoneLive && !phoneFullScreen)) return
        liveTagVisible = false
        overlay = true
        poke++
    }
    fun showLiveLabel() {
        overlay = false
        liveTagVisible = true
        liveTagPoke++
    }
    fun retryChannel() {
        recordInput()
        controller.retry()
        if (isTvLive) showLiveLabel()
    }
    fun closeFailure() {
        recordInput()
        if (phoneFullScreen) phoneFullScreen = false else nav.back()
    }
    fun openChannelList() {
        overlay = false
        liveTagVisible = false
        liveView = LiveViewMode.ChannelList
    }
    fun returnToFullLive() {
        liveView = LiveViewMode.Full
        showLiveLabel()
        runCatching { root.requestFocus() }
    }

    var boundary by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun switchTo(next: Channel, animateRoll: Int = 0) {
        boundary?.cancel()
        boundary = null
        if (channel?.ref == next.ref && current is Play.Live) {
            if (trouble) retryChannel()
            return
        }
        if (current !is Play.Live) current = Play.Live(next, snapshot())
        channel = next
        nowNext = null
        startOffer = null
        fromStart = null
        tuning = true
        tune++
        if (isTvLive && liveView == LiveViewMode.Full) {
            showLiveLabel()
            if (animateRoll != 0 && !reduceMotion) {
                scope.launch {
                    zapScale.animateTo(0.78f, TileMotion.springSpec(0.24f))
                    zapRollY.snapTo(animateRoll * 110f)
                    launch { zapRollY.animateTo(0f, TileMotion.springSpec(TileMotion.CHANNEL_RESPONSE)) }
                    delay(180)
                    zapScale.animateTo(1f, TileMotion.springSpec(TileMotion.CHANNEL_RESPONSE))
                }
            }
        }
    }

    fun zap(step: Int) {
        val c = channel ?: return
        if (pages != null) {
            val index = lineup.indexOfFirst { it.ref == c.ref }
            if (index < 0 || index + step !in lineup.indices) {
                boundary?.cancel()
                boundary = scope.launch {
                    val next = pages.acrossBoundary(c.ref, step) ?: return@launch
                    if (!controller.parked && channel?.ref == c.ref) switchTo(next, animateRoll = step)
                }
                return
            }
        }
        val next = LiveTv.adjacent(lineup, c.ref, step) ?: return
        if (channel?.ref == next.ref) return
        switchTo(next, animateRoll = step)
    }

    fun seek(delta: Long) {
        controller.seekBy(delta)
        showControls()
    }

    // Back handling: panels -> in-live Guide/ChannelList -> phone fullscreen -> controls -> leave live TV / player.
    BackHandler(enabled = panel != null) { recordInput(); panel = null }
    BackHandler(enabled = panel == null && isTvLive && liveView != LiveViewMode.Full) { recordInput(); returnToFullLive() }
    BackHandler(enabled = panel == null && isPhoneLive && phoneFullScreen) { recordInput(); phoneFullScreen = false; overlay = false }
    BackHandler(enabled = panel == null && liveView == LiveViewMode.Full && overlay && !isPhoneLive) { recordInput(); overlay = false }
    BackHandler(enabled = panel == null && liveView == LiveViewMode.Full && !overlay && play is Play.Live && !phoneFullScreen) {
        recordInput()
        nav.back()
    }

    val compactLive = isPhoneLive && !phoneFullScreen && !inPip
    val miniGuide: @Composable () -> Unit = {
        miniStep?.let { step ->
            MiniGuide(
                initial = pages?.snapshot() ?: selected, pages = pages, playing = channel?.ref, step = step,
                onInput = { recordInput() },
                onClose = { miniStep = null },
                onPick = { ch, list ->
                    miniStep = null
                    origin = list
                    switchTo(ch, animateRoll = step)
                },
                onZap = { direction -> miniStep = null; zap(direction) },
                onPlayPause = {
                    miniStep = null
                    if (trouble) retryChannel() else {
                        controller.togglePause()
                        showControls()
                    }
                },
            )
        }
    }
    val playbackInput = Modifier
        .focusRequester(root)
        .pointerInput(timer) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                recordInput()
            }
        }
        .onPreviewKeyEvent { e ->
            if (miniStep != null || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            recordInput()
            if (play is Play.Live && !inPip && panel == null && liveView == LiveViewMode.Full &&
                (!overlay || trouble) && (!compactLive || rootFocused || trouble) &&
                (e.key == Key.DirectionUp || e.key == Key.DirectionDown)
            ) {
                boundary?.cancel()
                liveTagVisible = false
                miniStep = if (e.key == Key.DirectionUp) -1 else 1
                return@onPreviewKeyEvent true
            }
            if (trouble && liveView == LiveViewMode.Full && panel == null) {
                return@onPreviewKeyEvent when (e.key) {
                    Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause, Key.Spacebar -> { retryChannel(); true }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> if (rootFocused) { retryChannel(); true } else false
                    Key.Escape -> { closeFailure(); true }
                    Key.ChannelUp -> { zap(1); true }
                    Key.ChannelDown -> { zap(-1); true }
                    else -> false
                }
            }
            when (e.key) {
                Key.MediaPlayPause, Key.Spacebar -> {
                    if (panel == null && liveView == LiveViewMode.Full) {
                        controller.togglePause(); showControls(); true
                    } else false
                }
                Key.MediaPlay -> { controller.player.play(); true }
                Key.MediaPause -> { controller.player.pause(); showControls(); true }
                Key.MediaFastForward -> { seek(30_000); true }
                Key.MediaRewind -> { seek(-10_000); true }
                Key.ChannelUp -> { zap(1); true }
                Key.ChannelDown -> { zap(-1); true }
                else -> false
            }
        }
    if (compactLive) {
        PhoneLiveWatchScreen(
            modifier = playbackInput.onFocusChanged { rootFocused = it.isFocused }.focusable(),
            brightness = session.hdrSubtitleBrightness,
            channel = channel,
            nowNext = nowNext,
            now = wallNow,
            controller = controller,
            tuning = tuning,
            trouble = trouble,
            interactive = miniStep == null && panel == null,
            miniGuide = if (miniStep != null) miniGuide else null,
            onRetry = ::retryChannel,
            onClose = ::closeFailure,
            saved = isChannelSaved,
            lineup = lineup,
            canPip = enterPip != null,
            onToggleSave = ::toggleSaveChannel,
            onLeave = ::leaveLiveTv,
            onExpandFullScreen = { phoneFullScreen = true; showControls() },
            onMinimize = ::minimizeToSmallPlayer,
            onEnterPip = { enterPip?.invoke() },
            onSwipeChannel = { step -> zap(step) },
            onMore = remember(pages) { pages?.let { it::loadMore } },
            onPickChannel = { ch -> switchTo(ch) },
            onPickGuide = { ch, list ->
                origin = list
                switchTo(ch)
            },
            onOpenPanel = { panel = it },
        )
        panel?.let { start ->
            Box(Modifier.fillMaxSize()) {
                SettingsPanel(controller, start, Modifier.align(Alignment.CenterEnd), canSearchSubtitles, onSearch = { panel = null; searchingSubtitles = true }, onDone = { panel = null })
            }
        }
        startOffer?.let { recording ->
            val c = channel ?: return@let
            ChoiceDialog("Watch from the start?", onDismiss = { startChannel(c) }) {
                Text(listOfNotNull(recording.title, scheduledBy(recording.owner, recording.mine)).joinToString(" · "), color = brand.text)
                ChoiceButton("Start over") { recordInput(); startChannel(c, recording) }
                ChoiceButton("Jump to live") { recordInput(); startChannel(c) }
            }
        }
        return
    }

    // Full-screen player (TV Live TV with animated video surface, TV/Phone VOD, Phone fullscreen Live TV, System PiP).
    val density = LocalDensity.current
    val liveFallbackArt = nowNext?.now?.backdrop ?: nowNext?.now?.image ?: channel?.now?.backdrop ?: channel?.now?.image ?: channel?.image

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(if (isTvLive) brand.background else Color.Black)
            .then(playbackInput)
            .testTag("player")
            .onFocusChanged { rootFocused = it.isFocused }
            .onPreviewKeyEvent { e ->
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (e.type == KeyEventType.KeyUp && ok && swallowOkUp) { swallowOkUp = false; return@onPreviewKeyEvent true }
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (trouble && liveView == LiveViewMode.Full) return@onPreviewKeyEvent false
                if (ok && controller.failed && (!overlay || !isTvLive) && !tuning && panel == null && liveView == LiveViewMode.Full) {
                    controller.retry(); swallowOkUp = true
                    return@onPreviewKeyEvent true
                }
                when {
                    panel != null || liveView != LiveViewMode.Full -> false
                    // Select opens the channel list. The shared keyboard handler owns Up and Down.
                    isTvLive && !overlay -> when (e.key) {
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { openChannelList(); swallowOkUp = true; true }
                        Key.DirectionLeft -> { seek(-10_000); true }
                        Key.DirectionRight -> { seek(30_000); true }
                        else -> false
                    }
                    !overlay || scrubberFocused -> when (e.key) {
                        Key.DirectionLeft -> { seek(-10_000); true }
                        Key.DirectionRight -> { seek(30_000); true }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            if (overlay) { controller.togglePause(); showControls() }
                            else if (undoSkip != null) undo()
                            else {
                                val skip = controller.segments.firstOrNull { clock in it.startMs until it.endMs - 1000 }
                                if (skip != null) controller.seekTo(skip.endMs) else showControls()
                            }
                            true
                        }
                        Key.DirectionUp, Key.DirectionDown -> if (!overlay) { showControls(); true } else { poke++; false }
                        else -> false
                    }
                    rootFocused -> when (e.key) {
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            controller.togglePause(); poke++; swallowOkUp = true
                            runCatching { playButton.requestFocus() }
                            true
                        }
                        Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown -> {
                            poke++; runCatching { playButton.requestFocus() }; true
                        }
                        else -> false
                    }
                    else -> { poke++; false }
                }
            }
            .focusable()
            .pointerInput(isTvLive, liveView, trouble) {
                if (trouble) return@pointerInput
                detectTapGestures(onTap = {
                    when {
                        panel != null -> panel = null
                        isTvLive && liveView == LiveViewMode.Full && !overlay -> openChannelList()
                        overlay -> overlay = false
                        else -> showControls()
                    }
                })
            },
    ) {
        val vw = with(density) { maxWidth.toPx() }
        val vh = with(density) { maxHeight.toPx() }

        // Background layer for TV Live Channel List or in-live Guide behind the animated video surface.
        if (isTvLive && liveView == LiveViewMode.Guide && !inPip) {
            GuideScreen(
                watchingChannelRef = channel?.ref,
                embedded = true,
                onOpenLiveTab = onOpenLiveTab,
                onSelectLiveChannel = { ch, newLineup ->
                    origin = newLineup
                    switchTo(ch)
                    returnToFullLive()
                },
            )
        }
        if (isTvLive && liveView == LiveViewMode.ChannelList && !inPip) {
            ChannelSwitcher(
                initial = lineup,
                playing = channel?.ref,
                saved = isChannelSaved,
                now = wallNow,
                modifier = Modifier.fillMaxSize(),
                tv = browser,
                pages = pages,
                onPick = { ch, list, source ->
                    recordInput()
                    origin = source?.takeIf { !it.rows.isNullOrEmpty() }?.snapshot() ?: ChannelLineup.fixed(list)
                    switchTo(ch)
                    returnToFullLive()
                },
                onGuide = { recordInput(); liveView = LiveViewMode.Guide },
                onToggleSave = { recordInput(); toggleSaveChannel() },
                onControls = if (trouble) null else ({ recordInput(); liveView = LiveViewMode.Full; showControls() }),
                onLeave = { recordInput(); leaveLiveTv() },
                onOpenSports = onOpenLiveTab?.let { open -> { recordInput(); open("Sports") } },
                onOpenRecordings = onOpenLiveTab?.let { open -> { recordInput(); open("Recordings") } },
                onClose = { recordInput(); returnToFullLive() },
            )
        }

        // Video geometry animated smoothly in graphicsLayer (0.5 s critically damped spring).
        val targetScale = when {
            !isTvLive || inPip -> 1f
            liveView == LiveViewMode.ChannelList -> 0.575f
            liveView == LiveViewMode.Guide -> (with(density) { 245.dp.toPx() } / vw.coerceAtLeast(1f)).coerceIn(0.2f, 0.4f)
            else -> 1f
        }
        val targetX = when {
            !isTvLive || inPip -> 0f
            liveView == LiveViewMode.ChannelList -> (vw - with(density) { 36.dp.toPx() } - vw * targetScale).coerceAtLeast(0f)
            liveView == LiveViewMode.Guide -> with(density) { 36.dp.toPx() }
            else -> 0f
        }
        val targetY = when {
            !isTvLive || inPip -> 0f
            liveView == LiveViewMode.ChannelList -> ((vh - vh * targetScale) * 0.5f + with(density) { 14.dp.toPx() }).coerceAtLeast(0f)
            liveView == LiveViewMode.Guide -> with(density) { 14.dp.toPx() }
            else -> 0f
        }

        val animScale = remember { Animatable(targetScale) }
        val animX = remember { Animatable(targetX) }
        val animY = remember { Animatable(targetY) }
        LaunchedEffect(targetScale, targetX, targetY, reduceMotion) {
            if (reduceMotion) {
                animScale.snapTo(targetScale)
                animX.snapTo(targetX)
                animY.snapTo(targetY)
            } else {
                val spec = TileMotion.springSpec(TileMotion.CHANNEL_RESPONSE)
                launch { animScale.animateTo(targetScale, spec) }
                launch { animX.animateTo(targetX, spec) }
                launch { animY.animateTo(targetY, spec) }
            }
        }

        val videoShape = remember { RoundedCornerShape(14.dp) }

        // Single live/VOD video box: never recreated across Full <-> ChannelList <-> Guide transitions.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 0f)
                    val z = if (liveView == LiveViewMode.Full) zapScale.value else 1f
                    val centerShiftX = if (liveView == LiveViewMode.Full) vw * (1f - z) * 0.5f else 0f
                    val centerShiftY = if (liveView == LiveViewMode.Full) vh * (1f - z) * 0.5f + zapRollY.value else 0f
                    translationX = animX.value + centerShiftX
                    translationY = animY.value + centerShiftY
                    scaleX = animScale.value * z
                    scaleY = scaleX
                    clip = isTvLive && (liveView != LiveViewMode.Full || z < 0.99f)
                    shape = videoShape
                }
                .background(Color.Black),
        ) {
            PlayerSurface(player = controller.player, modifier = Modifier.align(Alignment.Center).then(videoFit(controller.videoAspect)))
            if (trouble && !inPip) {
                ChannelTrouble(
                    channel = channel?.title,
                    message = controller.message,
                    interactive = liveView == LiveViewMode.Full && miniStep == null && panel == null,
                    retry = ::retryChannel,
                    close = ::closeFailure,
                    otherChannels = if (isTvLive) ::openChannelList else null,
                )
            } else if (play is Play.Live && !controller.showedPicture && !liveFallbackArt.isNullOrBlank()) {
                LiveLoadingArt(liveFallbackArt)
            }
        }

        // Everything below is hidden while in Android system Picture-in-Picture mode.
        if (inPip || trouble) return@BoxWithConstraints

        if (liveView == LiveViewMode.Full) {
            PlaybackCaptions(controller, session.hdrSubtitleBrightness,
                Modifier.align(Alignment.BottomCenter).padding(start = gutter, end = gutter, bottom = if (overlay) 144.dp else 40.dp))
        }

        // Status pills (error, seeking, loading) when in full view.
        if (liveView == LiveViewMode.Full) {
            if (controller.failed && !tuning && (!overlay || !isTvLive)) {
                Column(
                    Modifier.align(Alignment.Center).clip(RoundedCornerShape(14.dp)).background(brand.background).padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(controller.message ?: "This didn't play.", style = MaterialTheme.typography.titleMedium, color = brand.text, textAlign = TextAlign.Center)
                    Box(Modifier.padding(top = 12.dp).clip(RoundedCornerShape(14.dp)).background(brand.text).tap { controller.retry() }.padding(horizontal = 22.dp, vertical = 10.dp).testTag("retry")) {
                        Text(if (phone) "Try again" else "Try again  ·  OK", style = MaterialTheme.typography.labelLarge, color = brand.background)
                    }
                }
            } else if (controller.seekWaiting && !tuning && controller.ticket != null && !controller.reconnecting) {
                Row(
                    Modifier.align(Alignment.Center).clip(RoundedCornerShape(12.dp)).background(brand.background)
                        .padding(horizontal = 24.dp, vertical = 14.dp).testTag("seek-waiting"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SeekSpinner()
                    Text("Seeking…", style = MaterialTheme.typography.titleMedium, color = brand.text)
                }
            } else if (tuning || controller.loading || controller.ticket == null || controller.reconnecting) {
                if (play !is Play.Live || controller.reconnecting || controller.message != null) {
                    Box(Modifier.align(Alignment.Center).clip(RoundedCornerShape(12.dp)).background(brand.background).padding(horizontal = 24.dp, vertical = 14.dp)) {
                        Text(controller.message?.takeUnless { tuning } ?: if (tuning || controller.ticket == null) "Starting…" else "Loading…", style = MaterialTheme.typography.titleMedium, color = brand.text)
                    }
                }
            } else controller.message?.let {
                Box(Modifier.align(Alignment.Center).clip(RoundedCornerShape(12.dp)).background(brand.background).padding(horizontal = 24.dp, vertical = 14.dp)) {
                    Text(it, style = MaterialTheme.typography.titleMedium, color = brand.text)
                }
            }
        }

        // Skip intro / auto-skip notice.
        val segment by remember { derivedStateOf { controller.segments.firstOrNull { clock in it.startMs until it.endMs - 1000 } } }
        val skip = segment
        val skipped = undoSkip
        if (liveView == LiveViewMode.Full) {
            if (skipped != null) {
                Row(
                    Modifier.align(Alignment.BottomEnd).padding(start = gutter, end = gutter, top = gutter, bottom = if (overlay) gutter + 148.dp else gutter)
                        .clip(RoundedCornerShape(14.dp)).background(brand.background).padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                        .testTag("auto-skip-notice"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(skipped.skippedLabel, style = MaterialTheme.typography.labelLarge, color = brand.text)
                    Box(Modifier.clip(RoundedCornerShape(10.dp)).background(brand.text).tap { recordInput(); undo() }.padding(horizontal = 16.dp, vertical = 8.dp).testTag("auto-skip-undo")) {
                        Text(if (phone || overlay) "Undo" else "Undo  ·  OK", style = MaterialTheme.typography.labelLarge, color = brand.background)
                    }
                }
            } else if (skip != null && !overlay) {
                Column(Modifier.align(Alignment.BottomEnd).padding(gutter), horizontalAlignment = Alignment.End) {
                    Box(Modifier.clip(RoundedCornerShape(14.dp)).background(brand.text).tap { controller.seekTo(skip.endMs) }.padding(horizontal = 22.dp, vertical = 12.dp)) {
                        Text(if (phone) skip.skipLabel else "${skip.skipLabel}  ·  OK", style = MaterialTheme.typography.labelLarge, color = brand.background)
                    }
                    skip.creditCaption?.let {
                        Text(
                            it, style = MaterialTheme.typography.labelSmall, color = brand.text.copy(alpha = 0.85f),
                            modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(6.dp)).background(brand.background)
                                .padding(horizontal = 8.dp, vertical = 3.dp).testTag("skip-credit"),
                        )
                    }
                }
            }
        }

        // TV Live TV bottom-left ink label (ref/tv-watch.jpg): slides in/out cleanly, hides after 4 s.
        if (isTvLive && liveView == LiveViewMode.Full && !overlay && panel == null) {
            val labelShift = remember { Animatable(if (liveTagVisible) 0f else 1f) }
            LaunchedEffect(liveTagVisible, reduceMotion) {
                val t = if (liveTagVisible) 0f else 1f
                if (reduceMotion) labelShift.snapTo(t)
                else labelShift.animateTo(t, TileMotion.springSpec(0.32f))
            }
            if (liveTagVisible || labelShift.value < 0.99f) {
                val data = liveLabelText(channel, nowNext, wallNow, nowNext?.next?.let { Format.time(it.startAt) }.orEmpty())
                val slidePx = with(density) { 140.dp.toPx() }
                TvLiveLabel(
                    channel = nowNext?.channel ?: channel,
                    data = data,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .graphicsLayer {
                            translationY = labelShift.value * slidePx
                            alpha = (1f - labelShift.value).coerceIn(0f, 1f)
                        },
                )
            }
        }

        // Player controls on solid ink at the bottom (VOD, catch-up, fullscreen phone live, or TV live controls).
        AnimatedVisibility(
            visible = overlay && liveView == LiveViewMode.Full,
            enter = fadeIn(tween(if (reduceMotion) 0 else 150)),
            exit = fadeOut(tween(if (reduceMotion) 0 else 150)),
            modifier = Modifier.fillMaxSize(),
        ) {
            val live = liveMode && play is Play.Live
            val p = nowNext?.now
            val t = titlePlay
            val recording = fromStart
            val (title, line) = when {
                live -> (p?.title ?: channel?.title.orEmpty()) to listOfNotNull(
                    listOfNotNull(channel?.numberText, channel?.title).joinToString(" ").ifEmpty { null },
                    p?.let { Format.span(it.startAt, it.stopAt) },
                    nowNext?.next?.let { "next ${it.title}" },
                ).joinToString(" · ")
                play is Play.Catchup -> play.programme.title to "${listOfNotNull(play.channel.numberText, play.channel.title).joinToString(" ")} · ${Format.span(play.programme.startAt, play.programme.stopAt)}"
                recording != null -> recording.title to listOfNotNull(channel?.title, scheduledBy(recording.owner, recording.mine)).joinToString(" · ")
                t != null -> (heading ?: t.title) to (detail ?: t.attribution ?: t.subtitle.orEmpty())
                else -> "" to ""
            }

            Box(Modifier.fillMaxSize()) {
                // Top title strip on solid ink.
                Row(
                    Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .background(brand.background.copy(alpha = 0.92f))
                        .padding(start = gutter, end = gutter, top = if (phone) 20.dp else 22.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (phone && !tuning && controller.canMinimize) {
                        RoundButton(Icons.Outlined.KeyboardArrowDown, "Small player", small = true, modifier = Modifier.testTag("player.minimize")) {
                            minimizeToSmallPlayer()
                        }
                        Spacer(Modifier.width(10.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        HighlightedTitle(
                            title, brand.text, false, if (phone) 20.sp else 26.sp,
                            family = BricolageDisplay, weight = FontWeight.Bold,
                        )
                        if (line.isNotEmpty()) {
                            HighlightedTitle(line, brand.textMuted, false, if (phone) 13.sp else 14.sp, weight = FontWeight.Medium)
                        }
                    }
                    if (phone) {
                        Spacer(Modifier.width(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (enterPip != null) {
                                RoundButton(Icons.Outlined.PictureInPictureAlt, "Picture in picture", small = true) { enterPip() }
                            }
                            if (isPhoneLive && phoneFullScreen) {
                                RoundButton(Icons.Outlined.CloseFullscreen, "Exit full screen", small = true) { phoneFullScreen = false; overlay = false }
                            }
                            RoundButton(Icons.Outlined.ClosedCaption, "Subtitles", small = true) { panel = PanelSection.Subtitles }
                            RoundButton(Icons.Outlined.Audiotrack, "Audio", small = true) { panel = PanelSection.Audio }
                            RoundButton(Icons.Outlined.Settings, "Settings", small = true) { panel = PanelSection.Quality }
                        }
                    }
                }

                // Bottom controls docked on solid ink (brand.background).
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(brand.background)
                        .padding(horizontal = gutter, vertical = if (phone) 16.dp else 20.dp)
                        .testTag("player.controls"),
                ) {
                    controller.ticket?.let { tk ->
                        val duration = controller.durationMs
                        val at = if (live) null else scrubFraction?.let { (it * duration).toLong() } ?: controller.seekTarget
                        if (at != null) TrickplayPreview(tk, at, duration, trickplaySheets)
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (live) {
                            Text(p?.let { Format.span(it.startAt, it.stopAt) } ?: "", style = MaterialTheme.typography.labelLarge, color = brand.textMuted)
                            Spacer(Modifier.weight(1f))
                            if (behind >= BEHIND_MS) Text("−${Format.clock(behind)}  ", style = MaterialTheme.typography.labelLarge, color = brand.textMuted)
                            Box(if (phone && behind >= BEHIND_MS) Modifier.tap { controller.jumpToLive(); poke++ } else Modifier) { LivePill(atEdge = behind < BEHIND_MS) }
                        } else {
                            Text(Format.clock(clock), style = MaterialTheme.typography.labelLarge, color = brand.text)
                            Spacer(Modifier.weight(1f))
                            if (controller.durationMs > 0) Text(Format.clock(controller.durationMs), style = MaterialTheme.typography.labelLarge, color = brand.textMuted)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val fraction = if (live) {
                        val w = controller.liveWindowMs
                        if (w > 0) 1f - behind.toFloat() / w else 1f
                    } else if (controller.durationMs > 0) clock.toFloat() / controller.durationMs else 0f
                    Scrubber(
                        fraction, controller.seekTarget != null, Modifier.onFocusChanged { scrubberFocused = it.isFocused },
                        onScrub = { scrubFraction = it },
                        onSeek = if (!live && controller.durationMs > 0) { f -> controller.seekTo((f * controller.durationMs).toLong()); poke++ } else null,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = if (phone) Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally) else Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (live && lineup.size > 1) TextRound("CH −", "Channel down") { zap(-1) }
                        RoundButton(Icons.Outlined.Replay10, "Back 10 seconds") { seek(-10_000) }
                        RoundButton(
                            if (controller.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            if (controller.playing) "Pause" else "Play",
                            Modifier.focusRequester(playButton), big = true,
                        ) { controller.togglePause(); poke++ }
                        RoundButton(Icons.Outlined.Forward30, "Forward 30 seconds") { seek(30_000) }
                        if (live && lineup.size > 1) TextRound("CH +", "Channel up") { zap(1) }
                        if (live && !phone) {
                            TextRound("Channels", "Channel list") { openChannelList() }
                        }
                        if (live && behind >= BEHIND_MS && !phone) {
                            Button(
                                onClick = { controller.jumpToLive(); poke++ },
                                colors = ButtonDefaults.colors(containerColor = brand.surfaceRaised, contentColor = brand.text, focusedContainerColor = brand.text, focusedContentColor = brand.background),
                            ) { Text("Jump to live", style = MaterialTheme.typography.labelLarge) }
                        }
                        val overNow = nowNext?.now?.takeIf { live && it.canStartOver(Instant.now()) }
                        val overChannel = channel
                        if (overNow != null && overChannel != null) {
                            Button(
                                onClick = { startOver(overChannel, overNow) },
                                modifier = Modifier.tap { startOver(overChannel, overNow) },
                                colors = ButtonDefaults.colors(containerColor = brand.surfaceRaised, contentColor = brand.text, focusedContainerColor = brand.text, focusedContentColor = brand.background),
                            ) { Text("Start over", style = MaterialTheme.typography.labelLarge) }
                        }
                        if (controller.startingOver) {
                            Button(
                                onClick = { controller.goLive() },
                                modifier = Modifier.tap { controller.goLive() },
                                colors = ButtonDefaults.colors(containerColor = brand.surfaceRaised, contentColor = brand.text, focusedContainerColor = brand.text, focusedContentColor = brand.background),
                            ) { Text("Jump to live", style = MaterialTheme.typography.labelLarge) }
                        }
                        if (!phone) {
                            Spacer(Modifier.weight(1f))
                            RoundButton(Icons.Outlined.ClosedCaption, "Subtitles") { panel = PanelSection.Subtitles }
                            RoundButton(Icons.Outlined.Audiotrack, "Audio") { panel = PanelSection.Audio }
                            RoundButton(Icons.Outlined.Settings, "Settings") { panel = PanelSection.Quality }
                        }
                    }
                }
            }
        }

        panel?.let { start ->
            SettingsPanel(controller, start, Modifier.align(Alignment.CenterEnd), canSearchSubtitles, onSearch = { panel = null; searchingSubtitles = true }, onDone = { panel = null })
        }
        val searchRef = titlePlay?.ref
        if (searchingSubtitles && searchRef != null) {
            SubtitleSearchDialog(
                client = client, ref = searchRef,
                onDismiss = { searchingSubtitles = false },
                onRestart = { language -> searchingSubtitles = false; controller.restartWithSubtitles(language) },
                onError = nav.onError,
            )
        }
    }

    miniGuide()
    val liveFocus = remember { FocusRequester() }
    startOffer?.let { recording ->
        val c = channel ?: return@let
        ChoiceDialog("Watch from the start?", onDismiss = { startChannel(c) }) {
            Text(listOfNotNull(recording.title, scheduledBy(recording.owner, recording.mine)).joinToString(" · "), color = brand.text)
            ChoiceButton("Start over") { recordInput(); startChannel(c, recording) }
            ChoiceButton("Jump to live", liveFocus) { recordInput(); startChannel(c) }
        }
    }
}

/**
 * TV Live TV bottom-left label on solid ink (ref/tv-watch.jpg): channel mark left, number & name,
 * 46 px Display program title, progress bar, and time left + what's next.
 */
@Composable
private fun TvLiveLabel(
    channel: Channel?,
    data: LiveLabelData,
    modifier: Modifier = Modifier,
) {
    val brand = LocalBrand.current
    Row(
        modifier
            .widthIn(min = 320.dp, max = 460.dp)
            .clip(RoundedCornerShape(topEnd = 16.dp))
            .background(brand.background)
            .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 18.dp)
            .testTag("live.label"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            if (!channel?.image.isNullOrBlank()) {
                RemoteImage(channel?.image, Modifier.fillMaxSize(), ContentScale.Fit, size = ArtSize.Logo)
            } else {
                Icon(Icons.Outlined.LiveTv, contentDescription = null, tint = brand.text, modifier = Modifier.size(28.dp))
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            if (data.channelLine.isNotEmpty()) {
                HighlightedTitle(data.channelLine, brand.text.copy(alpha = 0.85f), false, 13.sp, weight = FontWeight.Medium)
            }
            HighlightedTitle(data.programTitle, brand.text, false, 23.sp, family = BricolageDisplay, weight = FontWeight.Bold)
            if (data.progress != null) {
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(brand.text.copy(alpha = 0.25f)),
                ) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(data.progress)
                            .background(brand.text),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            HighlightedTitle(data.footerLine, brand.text.copy(alpha = 0.88f), false, 13.sp, weight = FontWeight.Medium)
        }
    }
}

/** Use one backdrop decode while the first frame loads. Sharing the thumbnail cache
 * gave different resolutions depending on whether Home or a channel card loaded first. */
@Composable
private fun LiveLoadingArt(path: String) {
    val services = LocalServices.current
    val context = LocalContext.current
    val model = remember(services, path) {
        coil3.request.ImageRequest.Builder(context)
            .data(services.client.url(path))
            .memoryCacheKeyExtra("liveBackdrop", "player")
            .size(ArtSize.Backdrop.width, ArtSize.Backdrop.height)
            .precision(coil3.size.Precision.INEXACT)
            .build()
    }
    coil3.compose.AsyncImage(
        model = model, imageLoader = services.images, contentDescription = null,
        modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
    )
}

@Composable
private fun PlaybackCaptions(controller: PlayerController, brightness: Int, modifier: Modifier) {
    val context = LocalContext.current
    val cueText = controller.cues.mapNotNull { it.text?.toString()?.trim()?.takeIf { t -> t.isNotEmpty() } }.joinToString("\n")
    val (systemLook, captionTypeface) = rememberCaptionLook()
    val screenHdr = remember { Profiles.screenHdr(context) }
    val captionLook = remember(systemLook, brightness, controller.videoColorTransfer, screenHdr) {
        HdrSubtitles.apply(systemLook, HdrSubtitles.brightness(brightness, controller.videoColorTransfer, screenHdr))
    }
    if (cueText.isNotEmpty()) CaptionText(cueText, captionLook, captionTypeface, MaterialTheme.typography.titleMedium, modifier)
}

/**
 * Phone portrait Live TV screen (ref/phone-watch.jpg and ref/phone-guide.jpg): 16:9 live picture at
 * the top (with sideways swipe to change channel and expand/minimize controls), program details,
 * Save and Leave live TV buttons, and Channels / Guide (/ Sports / Recordings) underlined tabs below.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun PhoneLiveWatchScreen(
    modifier: Modifier,
    brightness: Int,
    channel: Channel?,
    nowNext: NowNext?,
    now: Instant,
    controller: PlayerController,
    tuning: Boolean,
    trouble: Boolean,
    interactive: Boolean,
    miniGuide: (@Composable () -> Unit)?,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    saved: Boolean,
    lineup: List<Channel>,
    canPip: Boolean,
    onToggleSave: () -> Unit,
    onLeave: () -> Unit,
    onExpandFullScreen: () -> Unit,
    onMinimize: () -> Unit,
    onEnterPip: () -> Unit,
    onSwipeChannel: (Int) -> Unit,
    onMore: (() -> Unit)?,
    onPickChannel: (Channel) -> Unit,
    onPickGuide: (Channel, ChannelLineup) -> Unit,
    onOpenPanel: (PanelSection) -> Unit,
) {
    val brand = LocalBrand.current
    val sports = LocalSportsAvailable.current
    val recordings = LocalDvrEnabled.current != false
    val data = liveLabelText(channel, nowNext, now, nowNext?.next?.let { Format.time(it.startAt) }.orEmpty())
    var selectedTab by remember { mutableStateOf("channels") }
    var dragX by remember { mutableFloatStateOf(0f) }
    val swipe by androidx.compose.runtime.rememberUpdatedState(onSwipeChannel)

    val tabs = remember(sports, recordings) {
        buildList {
            add(PlaceTab("channels", "Channels"))
            add(PlaceTab("guide", "Guide"))
            if (sports) add(PlaceTab("sports", "Sports"))
            if (recordings) add(PlaceTab("recordings", "Recordings"))
        }
    }
    LaunchedEffect(tabs) {
        if (tabs.none { it.key == selectedTab }) selectedTab = "channels"
    }

    val fallbackArt = nowNext?.now?.backdrop ?: nowNext?.now?.image ?: channel?.now?.backdrop ?: channel?.now?.image ?: channel?.image

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(brand.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .testTag("phone.live.watch"),
    ) {
        val sideBySide = maxWidth > maxHeight && maxWidth >= 600.dp
        val videoWidth = if (sideBySide) maxWidth * 0.5f else maxWidth
        val videoHeight = minOf(videoWidth * 9f / 16f, if (sideBySide) maxHeight else maxHeight * 0.38f)
        val below = if (sideBySide) maxHeight else maxHeight - videoHeight
        val compact = below < 350.dp
        // Top 16:9 live video with sideways swipe channel change and overlay icon buttons.
        Box(
            Modifier
                .width(videoWidth)
                .align(if (sideBySide) Alignment.CenterStart else Alignment.TopStart)
                .height(videoHeight)
                .background(Color.Black)
                .pointerInput(lineup.size, miniGuide != null) {
                    if (miniGuide != null) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (dragX > 90f && lineup.size > 1) swipe(-1)
                            else if (dragX < -90f && lineup.size > 1) swipe(1)
                            dragX = 0f
                        },
                        onDragCancel = { dragX = 0f },
                    ) { change, amount ->
                        change.consume()
                        dragX = (dragX + amount).coerceIn(-160f, 160f)
                    }
                },
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationX = dragX * 0.45f },
            ) {
                PlayerSurface(player = controller.player, modifier = Modifier.align(Alignment.Center).then(videoFit(controller.videoAspect)))
                if (!controller.showedPicture && !fallbackArt.isNullOrBlank()) {
                    LiveLoadingArt(fallbackArt)
                }
            }
            if (trouble) {
                ChannelTrouble(channel?.title, controller.message, interactive, onRetry, onClose)
            }
            miniGuide?.invoke()
            if (trouble || miniGuide != null) return@Box
            PlaybackCaptions(controller, brightness, Modifier.align(Alignment.BottomCenter).padding(horizontal = 56.dp, vertical = 10.dp))
            if (!controller.failed && !tuning && (controller.loading || controller.reconnecting || controller.ticket == null)) {
                controller.message?.let { message ->
                    Text(message, color = brand.text, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center).background(brand.background).padding(8.dp))
                }
            }
            // Top-left minimize to small player + optional system PiP.
            Row(
                Modifier.align(Alignment.TopStart).padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.52f))
                        .clickable(enabled = !tuning && controller.canMinimize, role = Role.Button, onClickLabel = "Small player", onClick = onMinimize)
                        .semantics { contentDescription = "Small player" }
                        .testTag("player.minimize"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
                if (canPip) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.52f))
                            .clickable(role = Role.Button, onClickLabel = "Picture in picture", onClick = onEnterPip)
                            .semantics { contentDescription = "Picture in picture" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.PictureInPictureAlt, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }
            // Top-right player menus (Subtitles / Audio / Settings).
            Row(
                Modifier.align(Alignment.TopEnd).padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.52f))
                        .clickable(role = Role.Button, onClickLabel = "Subtitles") { onOpenPanel(PanelSection.Subtitles) }
                        .semantics { contentDescription = "Subtitles" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.ClosedCaption, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.52f))
                        .clickable(role = Role.Button, onClickLabel = "Settings") { onOpenPanel(PanelSection.Quality) }
                        .semantics { contentDescription = "Settings" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Settings, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
            // Bottom-right expand to full screen (ref/phone-watch.jpg).
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.52f))
                    .clickable(role = Role.Button, onClickLabel = "Full screen", onClick = onExpandFullScreen)
                    .semantics { contentDescription = "Full screen" }
                    .testTag("player.fullscreen"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.OpenInFull, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }

        // Keep the same touch controls and tab state when the window turns or unfolds.
        Column(
            Modifier.fillMaxSize().padding(
                start = if (sideBySide) videoWidth else 0.dp,
                top = if (sideBySide) 0.dp else videoHeight,
            ),
        ) {
            // Program info + Save & Leave live TV buttons on solid ink.
            Column(Modifier.fillMaxWidth()
                .heightIn(max = (below - 150.dp).coerceAtLeast(48.dp))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = if (compact) 4.dp else 12.dp)) {
                if (!compact && data.channelLine.isNotEmpty()) {
                    HighlightedTitle(data.channelLine, brand.textMuted, false, 13.5.sp, weight = FontWeight.Medium)
                }
                Spacer(Modifier.height(2.dp))
                val titleHighlight = rememberCardHighlight()
                Box(Modifier.fillMaxWidth().trackCard(titleHighlight).semantics { contentDescription = data.programTitle }) {
                    CardTitle(data.programTitle, brand.text, titleHighlight)
                }
                if (!compact) {
                    if (data.progress != null) {
                        Spacer(Modifier.height(8.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(brand.text.copy(alpha = 0.22f)),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(data.progress)
                                    .background(brand.text),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        data.footerLine,
                        fontFamily = Bricolage,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                        color = brand.text.copy(alpha = 0.88f),
                    )
                    Spacer(Modifier.height(12.dp))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PhoneLiveButton(
                        label = if (saved) "Saved" else "Save",
                        icon = if (saved) Icons.Filled.Check else Icons.Outlined.Add,
                        onClick = onToggleSave,
                        modifier = Modifier.weight(1f).testTag("live.action.save"),
                    )
                    PhoneLiveButton(
                        label = "Leave live TV",
                        icon = Icons.Filled.Stop,
                        onClick = onLeave,
                        modifier = Modifier.weight(1f).testTag("live.action.leave"),
                    )
                }
            }

            // Underlined Channels / Guide (/ Sports / Recordings) tabs.
            PhoneUnderlineTabs(
                tabs = tabs,
                spacing = if (videoWidth < 390.dp) 8.dp else 16.dp,
                selectedTab = selectedTab,
                onSelectTab = { selectedTab = it },
            )
            Spacer(Modifier.height(6.dp))

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (selectedTab) {
                    "channels" -> PhoneChannelsScreen(
                        currentChannelRef = channel?.ref,
                        openedLineup = lineup,
                        onMore = onMore,
                        embedded = true,
                        onPickChannel = { ch, _ -> onPickChannel(ch) },
                    )
                    "guide" -> GuideScreen(
                        watchingChannelRef = channel?.ref,
                        embedded = true,
                        onSelectLiveChannel = onPickGuide,
                        onWatchFullScreen = { list ->
                            channel?.let { onPickGuide(it, list) }
                            onExpandFullScreen()
                        },
                    )
                    "sports" -> SportsScreen()
                    else -> RecordingsScreen()
                }
            }
        }
    }
}

@Composable
private fun PhoneLiveButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val brand = LocalBrand.current
    Row(
        modifier
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(brand.surfaceRaised)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = label },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = brand.text, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            fontFamily = Bricolage,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.5.sp,
            color = brand.text,
            maxLines = 1,
        )
    }
}

/**
 * Fits the picture inside the screen at its own shape: a wide film gets bars above and below, a
 * 4:3 one at the sides.
 */
internal fun videoFit(aspect: Float): Modifier = Modifier.aspectRatio(aspect)

/** How long until now-and-next is asked again: just after [stop], kept between 30 s and 15 min. */
internal fun nowNextRefreshMs(stop: Instant?, now: Instant): Long {
    val until = stop?.let { java.time.Duration.between(now, it).toMillis() + 1_000 } ?: Long.MAX_VALUE
    return until.coerceIn(30_000L, 15 * 60_000L)
}

private const val LIVE_LABEL_HIDE_MS = 4_000L
private const val START_OVER_MIN_AGE_SECONDS = 120L
private const val START_OVER_LOOKUP_MS = 2_000L
private const val START_OVER_RESPONSE_MS = 10_000L
/** Behind the live edge by more than this, the pill turns gray and Jump to live appears. */
private const val BEHIND_MS = 5_000L

enum class PanelSection(val title: String) { Audio("Audio"), Subtitles("Subtitles"), Quality("Quality"), SaveData("Save data"), NightMode("Night mode"), Stream("Stream"), PlayOn("Play on") }

@Composable
private fun LivePill(atEdge: Boolean) {
    val brand = LocalBrand.current
    Text(
        "LIVE", style = MaterialTheme.typography.labelMedium,
        color = if (atEdge) brand.liveText else brand.text,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (atEdge) brand.live else brand.surfaceRaised).padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** Time bar on solid ink: grows a knob when focused; Left and Right seek. */
@Composable
private fun Scrubber(fraction: Float, seeking: Boolean, modifier: Modifier = Modifier, onScrub: (Float?) -> Unit = {}, onSeek: ((Float) -> Unit)? = null) {
    val brand = LocalBrand.current
    var focused by remember { mutableStateOf(false) }
    var dragAt by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(dragAt) { onScrub(dragAt) }
    DisposableEffect(Unit) { onDispose { onScrub(null) } }
    val touch = if (onSeek == null) Modifier else Modifier
        .pointerInput(onSeek) { detectTapGestures { o -> onSeek((o.x / size.width).coerceIn(0f, 1f)) } }
        .pointerInput(onSeek) {
            detectHorizontalDragGestures(
                onDragStart = { o -> dragAt = (o.x / size.width).coerceIn(0f, 1f) },
                onDragEnd = { dragAt?.let(onSeek); dragAt = null },
                onDragCancel = { dragAt = null },
            ) { change, _ -> change.consume(); dragAt = (change.position.x / size.width).coerceIn(0f, 1f) }
        }
    Box(
        modifier.fillMaxWidth().height(if (onSeek != null) 32.dp else 22.dp).then(touch).onFocusChanged { focused = it.isFocused }.focusable()
            .semantics {
                contentDescription = "Seek bar"
                if (onSeek != null) {
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction.coerceIn(0f, 1f), 0f..1f)
                    setProgress { target ->
                        onSeek(target.coerceIn(0f, 1f))
                        true
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val f = (dragAt ?: fraction).coerceIn(0f, 1f)
        Box(Modifier.fillMaxWidth().height(if (focused) 6.dp else 4.dp).clip(RoundedCornerShape(3.dp)).background(brand.text.copy(alpha = 0.25f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(if (seeking) brand.highlight else brand.progress))
        }
        if (focused || dragAt != null || onSeek != null && LocalPhone.current) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                Box(Modifier.padding(start = (maxWidth - 18.dp) * f).size(18.dp).clip(RoundedCornerShape(9.dp)).background(brand.progress).border(2.dp, brand.focus, RoundedCornerShape(9.dp)))
            }
        }
    }
}

/**
 * Settings panel on solid ink, sliding in from the side: Audio, Subtitles (with timing + search),
 * Quality, Save data, Night mode, Restart stream, and Play on.
 */
@Composable
private fun SettingsPanel(controller: PlayerController, start: PanelSection, modifier: Modifier, canSearch: Boolean, onSearch: () -> Unit, onDone: () -> Unit) {
    val brand = LocalBrand.current
    val tracks = controller.tracks
    val audio = remember(tracks) { controller.options(C.TRACK_TYPE_AUDIO) }
    val text = remember(tracks) { controller.options(C.TRACK_TYPE_TEXT) }
    val heights = remember(tracks) { controller.heights() }
    val phone = LocalPhone.current
    var version by remember { mutableIntStateOf(0) }
    val playerPrefs = io.github.reeltinee.app.playback.PlayerPrefs.get(LocalContext.current)
    val rows = remember(tracks, version, controller.maxHeight, controller.saveData, controller.subtitleOffsetMs, canSearch, playerPrefs.nightMode, controller.live) {
        buildList {
            fun section(s: PanelSection, items: List<PanelRow>) { add(PanelRow(s, -1, s.title, null, false) {}); addAll(items) }
            val audioPref = !controller.overridden(C.TRACK_TYPE_AUDIO)
            section(PanelSection.Audio, listOf(PanelRow(PanelSection.Audio, 0, "Reeltinee Preferred", "Your languages from Settings", audioPref) { controller.selectTrack(C.TRACK_TYPE_AUDIO, null) }) +
                audio.mapIndexed { i, o -> PanelRow(PanelSection.Audio, i + 1, o.label, null, !audioPref && o.selected) { controller.selectTrack(C.TRACK_TYPE_AUDIO, o) } })
            val off = controller.subtitlesOff
            val textPref = !off && !controller.overridden(C.TRACK_TYPE_TEXT)
            section(PanelSection.Subtitles, listOf(
                PanelRow(PanelSection.Subtitles, 0, "Reeltinee Preferred", "Your languages from Settings", textPref) { controller.selectTrack(C.TRACK_TYPE_TEXT, null) },
                PanelRow(PanelSection.Subtitles, 1, "Off", null, off) { controller.turnSubtitlesOff() },
            ) + text.mapIndexed { i, o -> PanelRow(PanelSection.Subtitles, i + 2, o.label, null, !textPref && !off && o.selected) { controller.selectTrack(C.TRACK_TYPE_TEXT, o) } } +
                subtitleActions(controller, text.size + 2, off || text.isEmpty(), canSearch, onSearch))
            section(PanelSection.Quality, listOf(PanelRow(PanelSection.Quality, 0, "Automatic", "The best the connection allows", controller.maxHeight == null) { controller.changeQuality(null) }) +
                heights.mapIndexed { i, h -> PanelRow(PanelSection.Quality, i + 1, "${h}p", null, controller.maxHeight == h) { controller.changeQuality(h) } })
            section(PanelSection.SaveData, listOf(
                PanelRow(PanelSection.SaveData, 0, "Off", null, !controller.saveData) { controller.changeSaveData(false) },
                PanelRow(PanelSection.SaveData, 1, "On", "Up to 720p and 3 Mbps", controller.saveData) { controller.changeSaveData(true) },
            ))
            section(PanelSection.NightMode, listOf(
                PanelRow(PanelSection.NightMode, 0, "Off", null, !playerPrefs.nightMode) { playerPrefs.chooseNightMode(false); controller.applyNightMode() },
                PanelRow(PanelSection.NightMode, 1, "On", "Quiet voices louder, loud scenes softer", playerPrefs.nightMode) { playerPrefs.chooseNightMode(true); controller.applyNightMode() },
            ))
            section(PanelSection.Stream, listOf(
                PanelRow(PanelSection.Stream, 0, "Restart stream", if (controller.live) "Start this channel again" else "Open this again from here", false, action = true) {
                    onDone()
                    controller.restartStream()
                },
            ))
            section(PanelSection.PlayOn, listOf(if (phone) PanelRow(PanelSection.PlayOn, 0, "This device", "Other screens aren't offered on Android yet", true) {}
                else PanelRow(PanelSection.PlayOn, 0, "This TV", "Other screens aren't offered on Android TV yet", true) {}))
        }
    }
    val list = rememberLazyListState()
    val first = remember { FocusRequester() }
    val startIndex = rows.indexOfFirst { it.section == start && it.index == 0 }.coerceAtLeast(0)
    LaunchedEffect(start) {
        list.scrollToItem((startIndex - 1).coerceAtLeast(0))
        withFrameNanos { }
        runCatching { first.requestFocus() }
    }
    Box(modifier.fillMaxHeight().width(if (LocalPhone.current) minOf(380.dp, LocalConfiguration.current.screenWidthDp.dp * 0.85f) else 380.dp).background(brand.background)) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().testTag("panel-list").focusProperties { onExit = { cancelFocusChange() } },
            contentPadding = PaddingValues(vertical = 32.dp),
        ) {
            itemsIndexed(rows) { i, r ->
                if (r.index < 0) {
                    Text(r.label, style = MaterialTheme.typography.titleMedium, color = brand.text, modifier = Modifier.padding(start = 32.dp, top = if (i == 0) 0.dp else 24.dp, bottom = 8.dp))
                } else {
                    ListItem(
                        selected = r.on,
                        onClick = { r.pick(); version++ },
                        modifier = Modifier.tap { r.pick(); version++ }.testTag("panel-${r.section.name.lowercase()}-${r.index}").then(if (i == startIndex) Modifier.focusRequester(first) else Modifier),
                        headlineContent = { Text(r.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = r.detail?.let { d -> { Text(d, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                        leadingContent = if (r.action) null else { { Text(if (r.on) "◉" else "○", color = if (r.on) brand.progress else brand.textMuted) } },
                        colors = ListItemDefaults.colors(
                            containerColor = Color.Transparent, contentColor = brand.text,
                            selectedContainerColor = brand.surfaceRaised, selectedContentColor = brand.text,
                            focusedContainerColor = brand.focus, focusedContentColor = brand.background,
                            focusedSelectedContainerColor = brand.focus, focusedSelectedContentColor = brand.background,
                        ),
                    )
                }
            }
        }
    }
}

private class PanelRow(val section: PanelSection, val index: Int, val label: String, val detail: String?, val on: Boolean, val action: Boolean = false, val pick: () -> Unit)

private fun subtitleActions(controller: PlayerController, first: Int, noText: Boolean, canSearch: Boolean, onSearch: () -> Unit): List<PanelRow> = buildList {
    var i = first
    if (!noText && controller.timedRef != null) {
        val now = SubtitleTiming.label(controller.subtitleOffsetMs)
        val step = SubtitleTiming.label(SubtitleTiming.STEP_MS)
        add(PanelRow(PanelSection.Subtitles, i++, "Subtitles earlier", "Timing $now · $step a press", false, action = true) { controller.nudgeSubtitles(-1) })
        add(PanelRow(PanelSection.Subtitles, i++, "Subtitles later", "Timing $now · $step a press", false, action = true) { controller.nudgeSubtitles(1) })
        add(PanelRow(PanelSection.Subtitles, i++, "Reset timing", null, false, action = true) { controller.nudgeSubtitles(0) })
    }
    if (canSearch) add(PanelRow(PanelSection.Subtitles, i, "Search for subtitles…", null, false, action = true, pick = onSearch))
}

@Composable
private fun TextRound(text: String, label: String, onClick: () -> Unit) {
    val brand = LocalBrand.current
    Button(
        onClick = onClick,
        modifier = Modifier.semantics { contentDescription = label }.tap(onClick),
        colors = ButtonDefaults.colors(containerColor = brand.surfaceRaised, contentColor = brand.text, focusedContainerColor = brand.text, focusedContentColor = brand.background),
        border = ButtonDefaults.border(focusedBorder = focusRing()),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, big: Boolean = false, small: Boolean = false, onClick: () -> Unit) {
    val brand = LocalBrand.current
    IconButton(
        onClick = onClick,
        modifier = modifier.size(if (big) 64.dp else if (small) 44.dp else 48.dp).tap(onClick),
        colors = IconButtonDefaults.colors(
            containerColor = if (big) brand.text else brand.surfaceRaised,
            contentColor = if (big) brand.background else brand.text,
            focusedContainerColor = brand.text,
            focusedContentColor = brand.background,
        ),
        border = IconButtonDefaults.border(focusedBorder = focusRing()),
    ) { Icon(icon, contentDescription = label, modifier = Modifier.size(if (big) 34.dp else if (small) 20.dp else 24.dp)) }
}

@Composable
private fun focusRing() = Border(BorderStroke(3.dp, LocalBrand.current.focus), inset = 4.dp, shape = CircleShape)

@Composable
private fun PhoneFullScreen(phone: Boolean) {
    if (!phone) return
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? android.app.Activity)?.window
        val bars = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        bars?.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        onDispose { bars?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
    }
}


@Composable
internal fun PlaybackMonitor(controller: PlayerController, live: Boolean, stop: () -> Unit) {
    val watch = controller.watch
    val onTimeout by androidx.compose.runtime.rememberUpdatedState(stop)
    var secondsLeft by remember { mutableIntStateOf((WatchingTimer.RESPONSE_MS / 1000).toInt()) }
    LaunchedEffect(controller, live, controller.ticket != null) {
        if (controller.ticket == null) return@LaunchedEffect
        while (true) {
            val now = SystemClock.elapsedRealtime()
            if (!controller.parked) {
                watch.tick(controller, now)
                if (watch.deadline == null && watch.timer.shouldPrompt(now, live)) {
                    watch.deadline = now + WatchingTimer.RESPONSE_MS
                }
                watch.deadline?.let { deadline ->
                    if (deadline <= now) {
                        onTimeout()
                        return@LaunchedEffect
                    }
                    secondsLeft = ((deadline - now + 999) / 1000).toInt()
                }
            }
            delay(250)
        }
    }
    if (watch.deadline != null) {
        val keepFocus = remember { FocusRequester() }
        val keepWatching = {
            watch.timer.input(SystemClock.elapsedRealtime())
            watch.deadline = null
        }
        ChoiceDialog("Are you still watching?", onDismiss = keepWatching) {
            Text("Playback stops in $secondsLeft seconds.", color = LocalBrand.current.text)
            ChoiceButton("Keep watching", keepFocus, keepWatching)
            ChoiceButton("Stop", onClick = stop)
        }
    }
}

@Composable
private fun SeekSpinner() {
    val brand = LocalBrand.current
    val turn by rememberInfiniteTransition(label = "seek-spinner").animateFloat(
        0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "seek-spinner-turn",
    )
    Canvas(Modifier.size(20.dp)) {
        drawArc(brand.text, startAngle = turn, sweepAngle = 270f, useCenter = false,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }
}
