package io.github.reeltinee.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.LinearEasing
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Forward30
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.media3.common.C
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.tap
import io.github.reeltinee.app.playback.SubtitleTiming
import io.github.reeltinee.app.playback.HdrSubtitles
import io.github.reeltinee.app.playback.Profiles
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.ui.compose.PlayerSurface
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.reeltinee.app.Phase
import io.github.reeltinee.app.Session
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.Programme
import io.github.reeltinee.app.api.NowNext
import io.github.reeltinee.app.api.Recording
import io.github.reeltinee.app.api.parseTime
import io.github.reeltinee.app.api.scheduledBy
import io.github.reeltinee.app.playback.WatchingTimer
import io.github.reeltinee.app.playback.AutoSkip
import io.github.reeltinee.app.api.Segment
import io.github.reeltinee.app.ui.ChoiceButton
import io.github.reeltinee.app.ui.ChoiceDialog
import io.github.reeltinee.app.playback.PlayerController
import io.github.reeltinee.app.playback.WatchNext
import io.github.reeltinee.app.playback.Watching
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import io.github.reeltinee.app.playback.Source
import io.github.reeltinee.app.ui.Format
import io.github.reeltinee.app.ui.LiveBadge
import io.github.reeltinee.app.ui.LocalBrand
import io.github.reeltinee.app.ui.LocalNav
import io.github.reeltinee.app.ui.LocalServices
import io.github.reeltinee.app.ui.Play
import io.github.reeltinee.app.ui.RemoteImage
import io.github.reeltinee.app.ui.load
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun PlayerScreen(requested: Play, session: Session) {
    // Start over turns the channel into its program on now from the start; Jump to live (or reaching
    // what has aired) turns it back, on this same screen.
    var current by remember { mutableStateOf(requested) }
    val play = current
    val firstLineup = remember { (requested as? Play.Live)?.lineup.orEmpty() }
    val brand = LocalBrand.current
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val context = LocalContext.current
    // From the channels screen, its preview player goes fullscreen as it is: one decoder, no restart.
    // It goes back to the preview, still playing, when this screen closes.
    val preview = LocalLivePreview.current
    // Watching counts as being here: no "Who's watching?" after idle while a player is open.
    androidx.compose.runtime.DisposableEffect(session) {
        session.setPlaying(true)
        onDispose { session.setPlaying(false) }
    }
    val liveTv = LocalLiveTv.current
    val borrowed = remember {
        preview != null && (requested as? Play.Live)?.fromPreview == true && preview.controller != null && preview.channel?.ref == requested.channel.ref
    }
    val controller = remember { if (borrowed) preview!!.controller!! else PlayerController(context, client, session.profile, session.scope, nav.onError, owner = { session.current?.key }) }
    // The profile's languages (server preferences): audio, and subtitles by the profile's rule. Unreadable, the server's choice stands.
    LaunchedEffect(controller, client) {
        val prefs = try { client.preferences() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
        // The player is the main thread's: the request may resume this effect on a worker thread (in tests it does).
        prefs?.let { withContext(Dispatchers.Main) { controller.setLanguages(io.github.reeltinee.app.playback.LanguagePrefs.of(it)) } }
    }
    var titlePlay by remember { mutableStateOf(play as? Play.Title) }
    fun saveWatching(title: Play.Title?) {
        if (title == null || controller.ticket == null) return
        val w = Watching(title.ref, title.title, title.subtitle, title.image, title.episode, controller.positionMs, controller.durationMs)
        // Not once the session is lost: its clear must have the last word.
        session.scope.launch { WatchNext.update(context.applicationContext, client, w) { session.phase == Phase.SignedIn } }
    }
    // Set once tuning is settled: a borrowed player is already on its channel.
    var adopted by remember { mutableStateOf(borrowed) }

    var channel by remember { mutableStateOf((play as? Play.Live)?.channel ?: (play as? Play.Catchup)?.channel) }
    var tune by remember { mutableIntStateOf(0) }
    // The switcher may show another category's channels; up and down then go through those.
    var lineupOverride by remember { mutableStateOf<List<Channel>?>(null) }
    val lineup = lineupOverride ?: (play as? Play.Live)?.lineup.orEmpty()
    var fromStart by remember { mutableStateOf<Recording?>(null) }
    DisposableEffect(controller) {
        if (borrowed) preview?.expanded = true
        onDispose {
            saveWatching(titlePlay)
            if (borrowed && preview != null) {
                controller.onLiveEdge = {}
                // Back to the preview on the channel playing, unless a past program or a title took over.
                // A recording from the start isn't a live preview: release it, and the pane tunes live again.
                if (current is Play.Live && fromStart == null && channel != null) {
                    preview.channel = channel
                    preview.last = channel?.ref
                    preview.expanded = false
                } else {
                    channel?.let { preview.last = it.ref }
                    preview.release()
                }
            } else {
                controller.release()
            }
        }
    }
    var nowNext by remember { mutableStateOf<NowNext?>(null) }
    var startOffer by remember { mutableStateOf<Recording?>(null) }
    var tuning by remember { mutableStateOf(play is Play.Live) }
    /** The program on now, from its start (Start over). */
    fun startOver(c: Channel, p: Programme) {
        current = Play.Catchup(c, p)
    }
    /** A started-over program back to its channel, live, with no offer to start from a recording. */
    fun backToLive() {
        val c = (current as? Play.Catchup)?.channel ?: return
        current = Play.Live(c, firstLineup)
        tune++
    }
    controller.onLiveEdge = { backToLive() }
    fun startChannel(c: Channel, recording: Recording? = null) {
        startOffer = null
        fromStart = recording
        tuning = false
        controller.play(Source.Live(c, recording?.item))
    }
    LaunchedEffect(tune, play) {
        val c = channel ?: return@LaunchedEffect
        if (play !is Play.Live) return@LaunchedEffect
        // The preview's player came already playing this channel.
        if (adopted) {
            adopted = false
            tuning = false
            return@LaunchedEffect
        }
        // A zap (tune past 0) tunes at once: waiting on the whole recordings list per channel made
        // flicking through slow, and the offer to start over is for the channel the viewer chose.
        if (tune > 0) {
            startChannel(c)
            return@LaunchedEffect
        }
        val cutoff = Instant.now().minusSeconds(START_OVER_MIN_AGE_SECONDS)
        val recordings = withTimeoutOrNull(START_OVER_LOOKUP_MS) {
            nav.load { client.dvrRecordings() }.getOrNull()
        }
        // The lookup may resume off the main thread (the timeout, the client's IO): ExoPlayer is main-only.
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
        val title = titlePlay
        when {
            title != null -> controller.play(Source.Title(title.ref, title.startMs))
            play is Play.Catchup -> controller.play(Source.Catchup(play.channel, play.programme))
        }
    }
    LaunchedEffect(channel?.ref, play is Play.Live) {
        val c = channel ?: return@LaunchedEffect
        if (play !is Play.Live) return@LaunchedEffect
        // Again when the program ends, so a channel watched across the hour shows what's on now.
        while (true) {
            nav.load { client.nowNext(c.ref) }.onSuccess { nowNext = it }
            delay(nowNextRefreshMs(nowNext?.now?.stopAt, Instant.now()))
        }
    }
    val liveMode = play is Play.Live && (fromStart == null || controller.live)

    // The screen stays on while something plays (no screensaver mid-film), and the
    // play is parked when the viewer leaves the app with Home.
    val view = LocalView.current
    DisposableEffect(controller.playing) {
        view.keepScreenOn = controller.playing
        onDispose { view.keepScreenOn = false }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        // Home ends the ticket and frees the decoders (the launcher's Continue watching gets where
        // it got to); coming back asks for a new ticket there, a film paused, a channel live.
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    saveWatching(titlePlay)
                    controller.park()
                }
                Lifecycle.Event.ON_START -> controller.unpark()
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // The detail line under the title: film year · genre · length; episode S·E · title.
    var detail by remember { mutableStateOf<String?>(null) }
    var heading by remember { mutableStateOf<String?>(null) }
    // The title's source can search for subtitles (the panel's "Search for subtitles…"), and the search dialog.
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

    val phone = LocalPhone.current
    val gutter = if (phone) 16.dp else 48.dp
    PhoneFullScreen(phone)
    var overlay by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf<PanelSection?>(null) }
    var poke by remember { mutableIntStateOf(0) }
    var clock by remember { mutableLongStateOf(0L) }
    var behind by remember { mutableLongStateOf(0L) }
    val root = remember { FocusRequester() }
    val playButton = remember { FocusRequester() }
    var scrubberFocused by remember { mutableStateOf(false) }
    // The preview's decoded sheets, kept here between scrubs (the preview leaves after each seek).
    val trickplaySheets = rememberTrickplaySheets(controller.ticket?.id)
    // Where a finger holds the seek bar (0 to 1), for the preview thumbnail; null when it doesn't.
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    // The player's own box holds focus only with the controls hidden. Focus can land on it with them
    // showing (App hands a new screen's focus to its first focusable, before the buttons exist), and
    // then OK pressed nothing on the TV box: it goes on to play/pause.
    var rootFocused by remember { mutableStateOf(false) }
    // OK handled here on its way down: its release mustn't press the button focus has moved to.
    var swallowOkUp by remember { mutableStateOf(false) }

    // Auto-skip (ticket auto_skip): the notice's segment while it offers Undo, and what the clock saw.
    var undoSkip by remember { mutableStateOf<Segment?>(null) }
    val autoSkip = remember { AutoSkipWatch() }
    LaunchedEffect(titlePlay) { autoSkip.done.clear(); autoSkip.ticket = null; autoSkip.pending = null; undoSkip = null }
    LaunchedEffect(undoSkip) { if (undoSkip != null) { delay(AutoSkip.UNDO_MS); undoSkip = null } }
    // Playing into an intro skips it, with the notice; seeking into one doesn't (AutoSkip.entered).
    fun autoSkipTick() {
        val t = controller.ticket
        if (t == null || tuning || controller.reconnecting || controller.failed) return
        val at = controller.positionMs
        // A skip made: the notice once its seek (the server's, on a converted play) has landed, or
        // none if it landed elsewhere (a new ticket, a failure).
        // Settled elsewhere (clamped): no notice, and the Skip button offers the intro instead; it
        // still counts as auto-skipped once.
        autoSkip.pending?.let { s ->
            if (controller.seekTarget != null || controller.loading) { autoSkip.hits = 0; autoSkip.misses = 0; return }
            if (AutoSkip.landed(s.endMs, at, seeking = false, loading = false)) { autoSkip.hits++; autoSkip.misses = 0 } else { autoSkip.misses++; autoSkip.hits = 0 }
            if (autoSkip.hits >= AutoSkip.LANDED_CHECKS) undoSkip = s
            if (autoSkip.hits >= AutoSkip.LANDED_CHECKS || autoSkip.misses >= AutoSkip.LANDED_CHECKS) autoSkip.pending = null
            return
        }
        // Nothing until the ticket's first frame shows: a converted play's early position means little.
        if (controller.loading || !controller.showedPicture) return
        val same = autoSkip.ticket == t.id
        // Paused or seeking: only follow the position (a seek lands where it lands, unskipped). A
        // ticket's first position is taken once it plays, so a play starting at the intro skips it.
        if (!controller.playing || controller.seekTarget != null) {
            if (same) autoSkip.prevMs = at
            return
        }
        val s = AutoSkip.entered(t, if (same) autoSkip.prevMs else null, at, autoSkip.done)
        autoSkip.ticket = t.id
        autoSkip.prevMs = at
        if (s == null) return
        autoSkip.done += s.startMs
        autoSkip.prevMs = s.endMs
        // The controller's seek: on a converted play it asks the server (and reloads on a restart),
        // never a local jump clamped to what the player has loaded.
        controller.seekTo(s.endMs)
        autoSkip.pending = s
        autoSkip.hits = 0
        autoSkip.misses = 0
    }
    // Back to the start of what auto-skip skipped: it plays from there, not skipped again.
    fun undo() {
        val s = undoSkip ?: return
        undoSkip = null
        controller.seekTo(s.startMs)
    }

    // The clock the overlay draws from, and the overlay hiding itself while it plays.
    LaunchedEffect(Unit) { while (true) { clock = controller.positionMs; behind = controller.liveBehindMs; autoSkipTick(); delay(250) } }
    LaunchedEffect(overlay, poke, controller.playing, panel, searchingSubtitles) {
        if (overlay && controller.playing && panel == null && !searchingSubtitles) { delay(5000); overlay = false }
    }
    // Focus goes back into the player whenever the window gets it back (an HDMI input switch,
    // a system dialog): without it the remote could act on nothing.
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(overlay, panel, windowFocused) {
        if (windowFocused) runCatching {
            when {
                panel != null -> Unit
                overlay -> playButton.requestFocus()
                else -> root.requestFocus()
            }
        }
    }
    LaunchedEffect(rootFocused, overlay, panel) {
        if (rootFocused && overlay && panel == null) { withFrameNanos { }; runCatching { playButton.requestFocus() } }
    }
    val timer = remember { WatchingTimer(SystemClock.elapsedRealtime()) }
    var promptDeadline by remember { mutableStateOf<Long?>(null) }
    var secondsLeft by remember { mutableIntStateOf((WatchingTimer.RESPONSE_MS / 1000).toInt()) }
    fun recordInput() = timer.input(SystemClock.elapsedRealtime())

    LaunchedEffect(controller.ticket != null, startOffer != null) {
        if (controller.ticket == null || startOffer != null) return@LaunchedEffect
        while (true) {
            val now = SystemClock.elapsedRealtime()
            if (promptDeadline == null && timer.shouldPrompt(now, liveMode)) {
                secondsLeft = (WatchingTimer.RESPONSE_MS / 1000).toInt()
                promptDeadline = now + WatchingTimer.RESPONSE_MS
            }
            promptDeadline?.let { deadline ->
                val remaining = deadline - now
                if (remaining <= 0) {
                    nav.back()
                    return@LaunchedEffect
                }
                secondsLeft = ((remaining + 999) / 1000).toInt()
            }
            delay(250)
        }
    }
    LaunchedEffect(controller.ended, promptDeadline == null) {
        // With the "still watching" prompt open, nothing starts behind it: Keep watching resumes this.
        if (!controller.ended || promptDeadline != null) return@LaunchedEffect
        val t = titlePlay
        if (t == null) {
            if (play is Play.Live && fromStart != null) channel?.let { startChannel(it) }
            return@LaunchedEffect
        }
        val upcoming = if (t.episode) nav.load {
            val episode = client.item(t.ref)
            val season = episode.parent?.let { client.item(it) } ?: return@load null
            val series = season.parent ?: return@load null
            val episodes = client.episodes(series, season.ref)
            val index = episodes.indexOfFirst { it.ref == t.ref }
            if (index < 0) return@load null
            episodes.getOrNull(index + 1) ?: run {
                val seasons = client.seasons(series)
                val seasonIndex = seasons.indexOfFirst { it.ref == season.ref }
                if (seasonIndex < 0) return@load null
                seasons.drop(seasonIndex + 1).firstNotNullOfOrNull { nextSeason ->
                    client.episodes(series, nextSeason.ref).firstOrNull()
                }
            }
        }.getOrNull() else null
        if (upcoming == null) nav.back() else {
            saveWatching(t)
            timer.episodeAutoPlayed()
            titlePlay = Play.Title(upcoming.ref, upcoming.title, t.subtitle, 0, upcoming.image, episode = true)
        }
    }

    fun show() { overlay = true; poke++ }
    /** Tunes [next] at once, live, on this screen. */
    fun switchTo(next: Channel) {
        if (channel?.ref == next.ref && current is Play.Live) return
        if (current !is Play.Live) current = Play.Live(next, firstLineup)
        channel = next
        nowNext = null
        startOffer = null
        fromStart = null
        tuning = true
        tune++
    }
    fun zap(step: Int) {
        val c = channel ?: return
        if (lineup.isEmpty()) return
        val i = lineup.indexOfFirst { it.ref == c.ref }
        val next = lineup[((if (i < 0) 0 else i) + step).mod(lineup.size)]
        if (channel?.ref == next.ref) return
        switchTo(next)
        show()
    }
    // The channel switcher over the picture (Fjord parity, section A): Down opens it while a channel plays.
    var switcher by remember { mutableStateOf(false) }
    val surfing = LocalLiveTvPrefs.current?.surfing ?: false
    fun seek(delta: Long) { controller.seekBy(delta); show() }

    BackHandler(enabled = overlay && panel == null) { recordInput(); overlay = false }
    BackHandler(enabled = panel != null) { recordInput(); panel = null }
    BackHandler(enabled = switcher) { recordInput(); switcher = false }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(root)
            .testTag("player")
            .onFocusChanged { rootFocused = it.isFocused }
            .onPreviewKeyEvent { e ->
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (e.type == KeyEventType.KeyUp && ok && swallowOkUp) { swallowOkUp = false; return@onPreviewKeyEvent true }
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                recordInput()
                // A play that stopped: OK is Try again, whether or not the controls are up.
                if (ok && controller.failed && !tuning && panel == null) {
                    controller.retry(); swallowOkUp = true
                    return@onPreviewKeyEvent true
                }
                when (e.key) {
                    Key.MediaPlayPause -> { controller.togglePause(); show(); true }
                    Key.MediaPlay -> { controller.player.play(); true }
                    Key.MediaPause -> { controller.player.pause(); show(); true }
                    Key.MediaFastForward -> { seek(30_000); true }
                    Key.MediaRewind -> { seek(-10_000); true }
                    // Channel + goes up the lineup's numbers, as on any TV.
                    Key.ChannelUp -> { zap(1); true }
                    Key.ChannelDown -> { zap(-1); true }
                    else -> when {
                        panel != null || switcher -> false
                        // Media3's convention: with the controls hidden, or on the scrubber, Left and Right seek.
                        !overlay || scrubberFocused -> when (e.key) {
                            Key.DirectionLeft -> { seek(-10_000); true }
                            Key.DirectionRight -> { seek(30_000); true }
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                if (overlay) { controller.togglePause(); show() } else if (undoSkip != null) undo() else {
                                    val skip = controller.segments.firstOrNull { clock in it.startMs until it.endMs - 1000 }
                                    if (skip != null) controller.seekTo(skip.endMs) else show()
                                }
                                true
                            }
                            // Live: Down opens the channel switcher over the picture; with channel surfing on
                            // (Settings › Live TV), Up and Down change channel instead, for remotes without CH keys.
                            Key.DirectionUp -> if (!overlay) { if (liveMode && surfing) zap(-1) else show(); true } else { poke++; false }
                            Key.DirectionDown -> if (!overlay) {
                                when {
                                    liveMode && surfing -> zap(1)
                                    liveMode && lineup.size > 1 -> {
                                        // What's on now: the lineup Player opened with is a snapshot.
                                        if (borrowed) liveTv?.lineup()?.takeIf { l -> l.any { it.ref == channel?.ref } }?.let { lineupOverride = it }
                                        switcher = true
                                    }
                                    else -> show()
                                }
                                true
                            } else { poke++; false }
                            else -> false
                        }
                        // The controls are up but nothing on them has focus: OK plays or pauses, as the
                        // big button would, and any move puts focus on that button.
                        rootFocused -> when (e.key) {
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                controller.togglePause(); poke++; swallowOkUp = true
                                runCatching { playButton.requestFocus() }
                                true
                            }
                            Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown -> { poke++; runCatching { playButton.requestFocus() }; true }
                            else -> false
                        }
                        else -> { poke++; false }
                    }
                }
            }
            .focusable()
            .pointerInput(timer) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    recordInput()
                }
            }
            // A finger: a tap shows the controls, or hides them (and closes the panel).
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    when {
                        panel != null -> panel = null
                        overlay -> overlay = false
                        else -> show()
                    }
                })
            },
    ) {
        PlayerSurface(player = controller.player, modifier = Modifier.align(Alignment.Center).then(videoFit(controller.videoAspect)))

        // Text subtitles, drawn here from the cues Media3 reports (after the viewer's timing shift).
        val cueText = controller.cues.mapNotNull { it.text?.toString()?.trim()?.takeIf { t -> t.isNotEmpty() } }.joinToString("\n")
        // They follow the device's Caption preferences (CaptionLook); the app's own look otherwise.
        val (systemLook, captionTypeface) = rememberCaptionLook()
        // Over HDR video on an HDR screen the text is dimmed to the viewer's choice (Settings).
        val screenHdr = remember { Profiles.screenHdr(context) }
        val captionLook = remember(systemLook, session.hdrSubtitleBrightness, controller.videoColorTransfer, screenHdr) {
            HdrSubtitles.apply(systemLook, HdrSubtitles.brightness(session.hdrSubtitleBrightness, controller.videoColorTransfer, screenHdr))
        }
        if (cueText.isNotEmpty()) {
            CaptionText(
                cueText, captionLook, captionTypeface, MaterialTheme.typography.titleMedium,
                Modifier.align(Alignment.BottomCenter).padding(start = gutter, end = gutter, bottom = if (overlay) 132.dp else 40.dp),
            )
        }

        if (controller.failed && !tuning) {
            // The play stopped for good (or the server didn't come back): say so, and offer it again.
            Column(
                Modifier.align(Alignment.Center).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.8f)).padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(controller.message ?: "This didn't play.", style = MaterialTheme.typography.titleMedium, color = Color.White, textAlign = TextAlign.Center)
                Box(Modifier.padding(top = 12.dp).clip(RoundedCornerShape(14.dp)).background(Color.White).tap { controller.retry() }.padding(horizontal = 22.dp, vertical = 10.dp).testTag("retry")) {
                    Text(if (phone) "Try again" else "Try again  ·  OK", style = MaterialTheme.typography.labelLarge, color = Color.Black)
                }
            }
        } else if (controller.seekWaiting && !tuning && controller.ticket != null && !controller.reconnecting) {
            // A converted play's seek: the picture is held still and silent until the jump lands (SeekHold).
            Row(
                Modifier.align(Alignment.Center).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.7f))
                    .padding(horizontal = 24.dp, vertical = 14.dp).testTag("seek-waiting"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SeekSpinner()
                Text("Seeking…", style = MaterialTheme.typography.titleMedium, color = Color.White)
            }
        } else if (tuning || controller.loading || controller.ticket == null || controller.reconnecting) {
            Box(Modifier.align(Alignment.Center).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 24.dp, vertical = 14.dp)) {
                Text(controller.message?.takeUnless { tuning } ?: if (tuning || controller.ticket == null) "Starting…" else "Loading…", style = MaterialTheme.typography.titleMedium, color = Color.White)
            }
        } else controller.message?.let {
            Box(Modifier.align(Alignment.Center).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.8f)).padding(horizontal = 24.dp, vertical = 14.dp)) {
                Text(it, style = MaterialTheme.typography.titleMedium, color = Color.White)
            }
        }

        // Skip intro and friends: a button over the picture while the segment plays; OK presses it.
        // Derived, so the clock's 4 ticks a second recompose this screen only when the segment changes.
        val segment by remember { derivedStateOf { controller.segments.firstOrNull { clock in it.startMs until it.endMs - 1000 } } }
        val skip = segment
        val skipped = undoSkip
        if (skipped != null) {
            // "Skipped intro" with Undo, in the Skip button's place (above the controls when they show).
            Row(
                Modifier.align(Alignment.BottomEnd).padding(start = gutter, end = gutter, top = gutter, bottom = if (overlay) gutter + 120.dp else gutter)
                    .clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.8f)).padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                    .testTag("auto-skip-notice"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(skipped.skippedLabel, style = MaterialTheme.typography.labelLarge, color = Color.White)
                Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Color.White).tap { recordInput(); undo() }.padding(horizontal = 16.dp, vertical = 8.dp).testTag("auto-skip-undo")) {
                    Text(if (phone || overlay) "Undo" else "Undo  ·  OK", style = MaterialTheme.typography.labelLarge, color = Color.Black)
                }
            }
        } else if (skip != null && !overlay) {
            // A community database's times (IntroDB, SkipDB) say so under the button, as their license asks.
            Column(Modifier.align(Alignment.BottomEnd).padding(gutter), horizontalAlignment = Alignment.End) {
                Box(Modifier.clip(RoundedCornerShape(14.dp)).background(Color.White).tap { controller.seekTo(skip.endMs) }.padding(horizontal = 22.dp, vertical = 12.dp)) {
                    Text(if (phone) skip.skipLabel else "${skip.skipLabel}  ·  OK", style = MaterialTheme.typography.labelLarge, color = Color.Black)
                }
                skip.creditCaption?.let {
                    Text(
                        it, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.5f))
                            .padding(horizontal = 8.dp, vertical = 3.dp).testTag("skip-credit"),
                    )
                }
            }
        }

        AnimatedVisibility(overlay, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.25f to Color.Transparent, 0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))))
                // Top: the title and one detail line. No Reeltinee mark over the picture (owner, c38345).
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
                // On a phone the menus sit at the top right, so the transport fits across an upright screen.
                if (phone) {
                    Row(Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = gutter), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RoundButton(Icons.Outlined.ClosedCaption, "Subtitles", small = true) { panel = PanelSection.Subtitles }
                        RoundButton(Icons.Outlined.Audiotrack, "Audio", small = true) { panel = PanelSection.Audio }
                        RoundButton(Icons.Outlined.Settings, "Settings", small = true) { panel = PanelSection.Quality }
                    }
                }
                Column(Modifier.align(Alignment.TopStart).padding(start = gutter, top = 32.dp, end = if (phone) gutter + 160.dp else 48.dp)) {
                    Text(title, style = MaterialTheme.typography.headlineMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.titleSmall, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = gutter, vertical = if (phone) 24.dp else 32.dp)) {
                    // The preview for where the bar is being scrubbed: a finger's drag, or the seeks a remote's Left and Right have pending.
                    controller.ticket?.let { t ->
                        val duration = controller.durationMs
                        val at = if (live) null else scrubFraction?.let { (it * duration).toLong() } ?: controller.seekTarget
                        if (at != null) TrickplayPreview(t, at, duration, trickplaySheets)
                    }
                    // Times over the bar: elapsed and total; live, the program's slot and the delay with its pill.
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (live) {
                            Text(p?.let { Format.span(it.startAt, it.stopAt) } ?: "", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f))
                            Spacer(Modifier.weight(1f))
                            if (behind >= BEHIND_MS) Text("−${Format.clock(behind)}  ", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f))
                            // On a phone the pill jumps to live (the transport has no room for the button).
                            Box(if (phone && behind >= BEHIND_MS) Modifier.tap { controller.jumpToLive(); poke++ } else Modifier) { LivePill(atEdge = behind < BEHIND_MS) }
                        } else {
                            Text(Format.clock(clock), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.9f))
                            Spacer(Modifier.weight(1f))
                            if (controller.durationMs > 0) Text(Format.clock(controller.durationMs), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    val fraction = if (live) {
                        val w = controller.liveWindowMs
                        if (w > 0) 1f - behind.toFloat() / w else 1f
                    } else if (controller.durationMs > 0) clock.toFloat() / controller.durationMs else 0f
                    Scrubber(
                        fraction, controller.seekTarget != null, Modifier.onFocusChanged { scrubberFocused = it.isFocused },
                        onScrub = { scrubFraction = it },
                        // A finger seeks a film or episode by tapping or dragging along the bar.
                        onSeek = if (!live && controller.durationMs > 0) { f -> controller.seekTo((f * controller.durationMs).toLong()); poke++ } else null,
                    )
                    Spacer(Modifier.height(22.dp))
                    // Transport: back 10, play/pause, forward 30; live adds CH−/CH+ and Jump to live; menus to the right.
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = if (phone) Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally) else Arrangement.spacedBy(18.dp),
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
                        if (live && behind >= BEHIND_MS && !phone) {
                            Button(
                                onClick = { controller.jumpToLive(); poke++ },
                                colors = ButtonDefaults.colors(containerColor = Color.White.copy(alpha = 0.18f), contentColor = Color.White, focusedContainerColor = Color.White, focusedContentColor = Color.Black),
                            ) { Text("Jump to live", style = MaterialTheme.typography.labelLarge) }
                        }
                        // The program on now from its start, where the archive holds it; and back from it.
                        val overNow = nowNext?.now?.takeIf { live && it.canStartOver(Instant.now()) }
                        val overChannel = channel
                        if (overNow != null && overChannel != null) {
                            Button(
                                onClick = { startOver(overChannel, overNow) },
                                colors = ButtonDefaults.colors(containerColor = Color.White.copy(alpha = 0.18f), contentColor = Color.White, focusedContainerColor = Color.White, focusedContentColor = Color.Black),
                            ) { Text("Start over", style = MaterialTheme.typography.labelLarge) }
                        }
                        if (controller.startingOver) {
                            Button(
                                onClick = { controller.goLive() },
                                colors = ButtonDefaults.colors(containerColor = Color.White.copy(alpha = 0.18f), contentColor = Color.White, focusedContainerColor = Color.White, focusedContentColor = Color.Black),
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
        if (switcher) {
            ChannelSwitcher(
                lineup = lineup, playing = channel?.ref,
                modifier = Modifier.align(Alignment.CenterStart),
                onPick = { recordInput(); switchTo(it) },
                onLineup = { lineupOverride = it },
                // The banner names the channel once the list closes: shown while it's open, it took the keys.
                onClose = { switcher = false; runCatching { root.requestFocus() }; show() },
            )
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
    val liveFocus = remember { FocusRequester() }
    val keepFocus = remember { FocusRequester() }
    startOffer?.let { recording ->
        val c = channel ?: return@let
        ChoiceDialog("Watch from the start?", onDismiss = { startChannel(c) }) {
            Text(listOfNotNull(recording.title, scheduledBy(recording.owner, recording.mine)).joinToString(" · "), color = brand.text)
            ChoiceButton("Watch from the start") { recordInput(); startChannel(c, recording) }
            ChoiceButton("Watch live", liveFocus) { recordInput(); startChannel(c) }
        }
    }
    if (promptDeadline != null && startOffer == null) {
        val keepWatching = {
            recordInput()
            promptDeadline = null
        }
        ChoiceDialog("Are you still watching?", onDismiss = keepWatching) {
            Text("Playback stops in $secondsLeft seconds.", color = brand.text)
            ChoiceButton("Keep watching", keepFocus, keepWatching)
            ChoiceButton("Stop", onClick = nav.back)
        }
    }
    LaunchedEffect(Unit) { runCatching { playButton.requestFocus() } }
}

/**
 * Fits the picture inside the screen at its own shape: a wide film gets bars above and below, a
 * 4:3 one at the sides. The Box's loose constraints decide; forcing the height first stretched
 * anything wider than the screen to the screen's shape.
 */
internal fun videoFit(aspect: Float): Modifier = Modifier.aspectRatio(aspect)

/** How long until now-and-next is asked again: just after [stop], kept between 30 s and 15 min. */
internal fun nowNextRefreshMs(stop: Instant?, now: Instant): Long {
    val until = stop?.let { java.time.Duration.between(now, it).toMillis() + 1_000 } ?: Long.MAX_VALUE
    return until.coerceIn(30_000L, 15 * 60_000L)
}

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
        color = if (atEdge) brand.liveText else Color.White,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (atEdge) brand.live else Color.White.copy(alpha = 0.3f)).padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** Media3's time bar: a coral line that grows a knob when focused; Left and Right seek (handled above). */
@Composable
private fun Scrubber(fraction: Float, seeking: Boolean, modifier: Modifier = Modifier, onScrub: (Float?) -> Unit = {}, onSeek: ((Float) -> Unit)? = null) {
    val brand = LocalBrand.current
    var focused by remember { mutableStateOf(false) }
    // While a finger drags the knob: where it is, drawn until it lets go and the player seeks.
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
            .semantics { contentDescription = "Seek bar" },
        contentAlignment = Alignment.CenterStart,
    ) {
        val f = (dragAt ?: fraction).coerceIn(0f, 1f)
        Box(Modifier.fillMaxWidth().height(if (focused) 6.dp else 4.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.3f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(if (seeking) brand.highlight else brand.progress))
        }
        if (focused || dragAt != null || onSeek != null && LocalPhone.current) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                Box(Modifier.padding(start = (maxWidth - 18.dp) * f).size(18.dp).clip(RoundedCornerShape(9.dp)).background(brand.progress).border(2.dp, Color.White, RoundedCornerShape(9.dp)))
            }
        }
    }
}

/**
 * Media3's settings panel, sliding in from the side: Audio and Subtitles each begin with
 * Reeltinee Preferred (the profile's languages), then the tracks Media3 reports; then Quality,
 * Save data, Night mode, Restart stream and Play on.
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
            // The same switch as Settings › Playback, kept on this device.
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
            // Android TV has no cast target yet: this TV only.
            section(PanelSection.PlayOn, listOf(if (phone) PanelRow(PanelSection.PlayOn, 0, "This phone", "Other screens aren't offered on Android yet", true) {}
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
    Box(modifier.fillMaxHeight().width(if (LocalPhone.current) minOf(380.dp, LocalConfiguration.current.screenWidthDp.dp * 0.85f) else 380.dp).background(Color(0xF2141618))) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().testTag("panel-list").focusProperties { onExit = { cancelFocusChange() } },
            contentPadding = PaddingValues(vertical = 32.dp),
        ) {
            itemsIndexed(rows) { i, r ->
                if (r.index < 0) {
                    Text(r.label, style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.padding(start = 32.dp, top = if (i == 0) 0.dp else 24.dp, bottom = 8.dp))
                } else {
                    ListItem(
                        selected = r.on,
                        onClick = { r.pick(); version++ },
                        modifier = Modifier.tap { r.pick(); version++ }.testTag("panel-${r.section.name.lowercase()}-${r.index}").then(if (i == startIndex) Modifier.focusRequester(first) else Modifier),
                        headlineContent = { Text(r.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = r.detail?.let { d -> { Text(d, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                        leadingContent = if (r.action) null else { { Text(if (r.on) "◉" else "○", color = if (r.on) brand.progress else Color.White.copy(alpha = 0.7f)) } },
                        colors = ListItemDefaults.colors(
                            containerColor = Color.Transparent, contentColor = Color.White,
                            selectedContainerColor = Color.White.copy(alpha = 0.10f), selectedContentColor = Color.White,
                            focusedContainerColor = Color.White, focusedContentColor = Color.Black,
                            focusedSelectedContainerColor = Color.White, focusedSelectedContentColor = Color.Black,
                        ),
                    )
                }
            }
        }
    }
}

private class PanelRow(val section: PanelSection, val index: Int, val label: String, val detail: String?, val on: Boolean, val action: Boolean = false, val pick: () -> Unit)

/**
 * The Subtitles section's buttons after its tracks: timing (a title's text subtitles, which this
 * player draws; a live channel or burned-in picture has none) and the provider search.
 */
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
    Button(
        onClick = onClick,
        modifier = Modifier.semantics { contentDescription = label }.tap(onClick),
        colors = ButtonDefaults.colors(containerColor = Color.White.copy(alpha = 0.16f), contentColor = Color.White, focusedContainerColor = Color.White, focusedContentColor = Color.Black),
        border = ButtonDefaults.border(focusedBorder = focusRing()),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, big: Boolean = false, small: Boolean = false, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(if (big) 72.dp else if (small) 44.dp else 52.dp).tap(onClick),
        colors = IconButtonDefaults.colors(
            containerColor = if (big) Color.White else Color.White.copy(alpha = 0.16f), contentColor = if (big) Color.Black else Color.White,
            focusedContainerColor = Color.White, focusedContentColor = Color.Black,
        ),
        // Play/pause is white either way: the ring shows where focus is.
        border = IconButtonDefaults.border(focusedBorder = focusRing()),
    ) { Icon(icon, contentDescription = label, modifier = Modifier.size(if (big) 38.dp else if (small) 22.dp else 26.dp)) }
}

/** A ring outside a focused control, in the brand's focus color, so focus shows on any fill. */
@Composable
private fun focusRing() = Border(BorderStroke(3.dp, LocalBrand.current.focus), inset = 4.dp, shape = CircleShape)

/**
 * On a phone the player has the whole screen: the status and navigation bars hide, and a swipe
 * from the edge brings them back for a moment. A TV has neither.
 */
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

/** What auto-skip saw: the ticket and position of the clock's last tick, and the segments (by start) skipped this play. */
private class AutoSkipWatch {
    var ticket: String? = null
    var prevMs: Long = 0
    /** The segment just skipped, whose notice waits for the seek to land. */
    var pending: Segment? = null
    /** Checks in a row that found the skip landed, or settled elsewhere. */
    var hits = 0
    var misses = 0
    val done = mutableSetOf<Long>()
}

/** The "Seeking…" pill's spinner: Compose for TV has no progress indicator. */
@Composable
private fun SeekSpinner() {
    val turn by rememberInfiniteTransition(label = "seek-spinner").animateFloat(
        0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "seek-spinner-turn",
    )
    Canvas(Modifier.size(20.dp)) {
        drawArc(Color.White, startAngle = turn, sweepAngle = 270f, useCenter = false,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }
}
