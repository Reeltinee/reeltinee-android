package io.github.reeltinee.app.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import io.github.reeltinee.app.ui.LocalPhone
import io.github.reeltinee.app.ui.Portrait
import io.github.reeltinee.app.ui.tap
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
import io.github.reeltinee.app.Session
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.NowNext
import io.github.reeltinee.app.playback.PlayerController
import io.github.reeltinee.app.playback.WatchNext
import io.github.reeltinee.app.playback.Watching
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
import java.time.Instant

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun PlayerScreen(play: Play, session: Session) {
    val brand = LocalBrand.current
    val nav = LocalNav.current
    val client = LocalServices.current.client
    val context = LocalContext.current
    val controller = remember { PlayerController(context, client, session.profile, session.scope, nav.onError) }
    // Live by what was asked for, so zapping works while a channel is still starting.
    val liveMode = play is Play.Live
    DisposableEffect(controller) {
        onDispose {
            val title = play as? Play.Title
            val at = controller.positionMs
            val duration = controller.durationMs
            val played = controller.ticket != null
            controller.release()
            if (title != null && played) {
                val w = Watching(title.ref, title.title, title.subtitle, title.image, title.episode, at, duration)
                session.scope.launch { WatchNext.update(context.applicationContext, client, w) }
            }
        }
    }

    // Live: the channel now playing, so up and down can zap through the guide's lineup.
    var channel by remember { mutableStateOf((play as? Play.Live)?.channel ?: (play as? Play.Catchup)?.channel) }
    val lineup = (play as? Play.Live)?.lineup.orEmpty()
    var nowNext by remember { mutableStateOf<NowNext?>(null) }
    LaunchedEffect(Unit) {
        controller.play(
            when (play) {
                is Play.Live -> Source.Live(play.channel)
                is Play.Catchup -> Source.Catchup(play.channel, play.programme)
                is Play.Title -> Source.Title(play.ref, play.startMs)
            },
        )
    }
    LaunchedEffect(channel?.ref) {
        val c = channel ?: return@LaunchedEffect
        if (play is Play.Live) nav.load { client.nowNext(c.ref) }.onSuccess { nowNext = it }
    }

    // The screen stays on while something plays (no screensaver mid-film), and the
    // player pauses when the viewer leaves the app with Home.
    val view = LocalView.current
    DisposableEffect(controller.playing) {
        view.keepScreenOn = controller.playing
        onDispose { view.keepScreenOn = false }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) controller.player.pause() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // The detail line under the title: film year · genre · length; episode S·E · title.
    var detail by remember { mutableStateOf<String?>(null) }
    var heading by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(play) {
        val t = play as? Play.Title ?: return@LaunchedEffect
        val d = nav.load { client.item(t.ref) }.getOrNull() ?: return@LaunchedEffect
        if (d.kind == "episode") {
            val season = d.parent?.let { p -> nav.load { client.item(p) }.getOrNull() }?.takeIf { it.kind == "season" }?.number
            heading = t.subtitle ?: d.title
            detail = listOfNotNull(season?.let { "S${it.toInt()}" }, d.number?.let { "E${it.toInt()}" }, d.title).joinToString(" · ")
        } else {
            detail = listOfNotNull(d.year?.toString(), d.genres?.firstOrNull(), (d.runtimeSeconds ?: (controller.durationMs / 1000)).takeIf { it > 0 }?.let { Format.minutes(it * 1000) })
                .joinToString(" · ").ifEmpty { null }
        }
    }

    val phone = LocalPhone.current
    val portrait = Portrait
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
    // The player's own box holds focus only with the controls hidden. Focus can land on it with them
    // showing (App hands a new screen's focus to its first focusable, before the buttons exist), and
    // then OK pressed nothing on the TV box: it goes on to play/pause.
    var rootFocused by remember { mutableStateOf(false) }
    // OK handled here on its way down: its release mustn't press the button focus has moved to.
    var swallowOkUp by remember { mutableStateOf(false) }

    // The clock the overlay draws from, and the overlay hiding itself while it plays.
    LaunchedEffect(Unit) { while (true) { clock = controller.positionMs; behind = controller.liveBehindMs; delay(250) } }
    LaunchedEffect(overlay, poke, controller.playing, panel) {
        if (overlay && controller.playing && panel == null) { delay(5000); overlay = false }
    }
    // Focus goes back into the player whenever the window gets it back (an HDMI input switch,
    // a system dialog): without it the remote could act on nothing.
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(overlay, panel, windowFocused) {
        if (panel == null && windowFocused) runCatching { if (overlay) playButton.requestFocus() else root.requestFocus() }
    }
    LaunchedEffect(rootFocused, overlay, panel) {
        if (rootFocused && overlay && panel == null) { withFrameNanos { }; runCatching { playButton.requestFocus() } }
    }
    LaunchedEffect(controller.ended) { if (controller.ended && play is Play.Title) nav.back() }

    fun show() { overlay = true; poke++ }
    fun zap(step: Int) {
        val c = channel ?: return
        if (lineup.isEmpty()) return
        val i = lineup.indexOfFirst { it.ref == c.ref }
        val next = lineup[((if (i < 0) 0 else i) + step).mod(lineup.size)]
        channel = next
        nowNext = null
        controller.play(Source.Live(next))
        show()
    }
    fun seek(delta: Long) { controller.seekBy(delta); show() }

    BackHandler(enabled = overlay && panel == null) { overlay = false }
    BackHandler(enabled = panel != null) { panel = null }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(root)
            .testTag("player")
            .onFocusChanged { rootFocused = it.isFocused }
            .onPreviewKeyEvent { e ->
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (e.type == KeyEventType.KeyUp && ok && swallowOkUp) { swallowOkUp = false; return@onPreviewKeyEvent true }
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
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
                        panel != null -> false
                        // Media3's convention: with the controls hidden, or on the scrubber, Left and Right seek.
                        !overlay || scrubberFocused -> when (e.key) {
                            Key.DirectionLeft -> { seek(-10_000); true }
                            Key.DirectionRight -> { seek(30_000); true }
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                if (overlay) { controller.togglePause(); show() } else {
                                    val skip = controller.segments.firstOrNull { clock in it.startMs until it.endMs - 1000 }
                                    if (skip != null) controller.seekTo(skip.endMs) else show()
                                }
                                true
                            }
                            // Live without CH keys on the remote: Up and Down change channel while the controls are hidden.
                            Key.DirectionUp -> if (!overlay) { if (liveMode) zap(-1) else show(); true } else { poke++; false }
                            Key.DirectionDown -> if (!overlay) { if (liveMode) zap(1) else show(); true } else { poke++; false }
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
        // Fit the picture: by height on a TV or a phone held sideways, by width on a phone upright.
        val fit = if (portrait) Modifier.fillMaxWidth().aspectRatio(controller.videoAspect)
        else Modifier.fillMaxHeight().aspectRatio(controller.videoAspect, matchHeightConstraintsFirst = true)
        PlayerSurface(player = controller.player, modifier = Modifier.align(Alignment.Center).then(fit))

        if (controller.loading || controller.ticket == null) {
            Box(Modifier.align(Alignment.Center).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 24.dp, vertical = 14.dp)) {
                Text(controller.message ?: if (controller.ticket == null) "Starting…" else "Loading…", style = MaterialTheme.typography.titleMedium, color = Color.White)
            }
        } else controller.message?.let {
            Box(Modifier.align(Alignment.Center).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.8f)).padding(horizontal = 24.dp, vertical = 14.dp)) {
                Text(it, style = MaterialTheme.typography.titleMedium, color = Color.White)
            }
        }

        // Skip intro and friends: a button over the picture while the segment plays; OK presses it.
        val segment = controller.segments.firstOrNull { clock in it.startMs until it.endMs - 1000 }
        if (segment != null && !overlay) {
            Box(Modifier.align(Alignment.BottomEnd).padding(gutter).clip(RoundedCornerShape(14.dp)).background(Color.White).tap { controller.seekTo(segment.endMs) }.padding(horizontal = 22.dp, vertical = 12.dp)) {
                Text(if (phone) segment.skipLabel else "${segment.skipLabel}  ·  OK", style = MaterialTheme.typography.labelLarge, color = Color.Black)
            }
        }

        AnimatedVisibility(overlay, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.25f to Color.Transparent, 0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))))
                // Top: the title and one detail line. No Reeltinee mark over the picture (owner, c38345).
                val live = liveMode && play is Play.Live
                val p = nowNext?.now
                val (title, line) = when {
                    live -> (p?.title ?: channel?.title.orEmpty()) to listOfNotNull(
                        listOfNotNull(channel?.numberText, channel?.title).joinToString(" ").ifEmpty { null },
                        p?.let { Format.span(it.startAt, it.stopAt) },
                        nowNext?.next?.let { "next ${it.title}" },
                    ).joinToString(" · ")
                    play is Play.Catchup -> play.programme.title to "${listOfNotNull(play.channel.numberText, play.channel.title).joinToString(" ")} · ${Format.span(play.programme.startAt, play.programme.stopAt)}"
                    play is Play.Title -> (heading ?: play.title) to (detail ?: play.subtitle.orEmpty())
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
            SettingsPanel(controller, start, Modifier.align(Alignment.CenterEnd), onDone = { panel = null })
        }
    }
    LaunchedEffect(Unit) { runCatching { playButton.requestFocus() } }
}

/** Behind the live edge by more than this, the pill turns gray and Jump to live appears. */
private const val BEHIND_MS = 5_000L

enum class PanelSection(val title: String) { Audio("Audio"), Subtitles("Subtitles"), Quality("Quality"), SaveData("Save data"), PlayOn("Play on") }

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
private fun Scrubber(fraction: Float, seeking: Boolean, modifier: Modifier = Modifier, onSeek: ((Float) -> Unit)? = null) {
    val brand = LocalBrand.current
    var focused by remember { mutableStateOf(false) }
    // While a finger drags the knob: where it is, drawn until it lets go and the player seeks.
    var dragAt by remember { mutableStateOf<Float?>(null) }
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
 * Reeltinee Preferred (the account's languages, which the server applies), then the tracks
 * Media3 reports; then Quality, Save data and Play on.
 */
@Composable
private fun SettingsPanel(controller: PlayerController, start: PanelSection, modifier: Modifier, onDone: () -> Unit) {
    val brand = LocalBrand.current
    val tracks = controller.tracks
    val audio = remember(tracks) { controller.options(C.TRACK_TYPE_AUDIO) }
    val text = remember(tracks) { controller.options(C.TRACK_TYPE_TEXT) }
    val heights = remember(tracks) { controller.heights() }
    val phone = LocalPhone.current
    var version by remember { mutableIntStateOf(0) }
    val rows = remember(tracks, version, controller.maxHeight, controller.saveData) {
        buildList {
            fun section(s: PanelSection, items: List<PanelRow>) { add(PanelRow(s, -1, s.title, null, false) {}); addAll(items) }
            val audioPref = !controller.overridden(C.TRACK_TYPE_AUDIO)
            section(PanelSection.Audio, listOf(PanelRow(PanelSection.Audio, 0, "Reeltinee Preferred", "Your languages from Settings → Playback", audioPref) { controller.selectTrack(C.TRACK_TYPE_AUDIO, null) }) +
                audio.mapIndexed { i, o -> PanelRow(PanelSection.Audio, i + 1, o.label, null, !audioPref && o.selected) { controller.selectTrack(C.TRACK_TYPE_AUDIO, o) } })
            val off = controller.subtitlesOff
            val textPref = !off && !controller.overridden(C.TRACK_TYPE_TEXT)
            section(PanelSection.Subtitles, listOf(
                PanelRow(PanelSection.Subtitles, 0, "Reeltinee Preferred", "Your languages from Settings → Playback", textPref) { controller.selectTrack(C.TRACK_TYPE_TEXT, null) },
                PanelRow(PanelSection.Subtitles, 1, "Off", null, off) { controller.turnSubtitlesOff() },
            ) + text.mapIndexed { i, o -> PanelRow(PanelSection.Subtitles, i + 2, o.label, null, !textPref && !off && o.selected) { controller.selectTrack(C.TRACK_TYPE_TEXT, o) } })
            section(PanelSection.Quality, listOf(PanelRow(PanelSection.Quality, 0, "Automatic", "The best the connection allows", controller.maxHeight == null) { controller.changeQuality(null) }) +
                heights.mapIndexed { i, h -> PanelRow(PanelSection.Quality, i + 1, "${h}p", null, controller.maxHeight == h) { controller.changeQuality(h) } })
            section(PanelSection.SaveData, listOf(
                PanelRow(PanelSection.SaveData, 0, "Off", null, !controller.saveData) { controller.changeSaveData(false) },
                PanelRow(PanelSection.SaveData, 1, "On", "Up to 720p and 3 Mbps", controller.saveData) { controller.changeSaveData(true) },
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
            modifier = Modifier.fillMaxSize().focusProperties { onExit = { cancelFocusChange() } },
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
                        leadingContent = { Text(if (r.on) "◉" else "○", color = if (r.on) brand.progress else Color.White.copy(alpha = 0.7f)) },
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

private class PanelRow(val section: PanelSection, val index: Int, val label: String, val detail: String?, val on: Boolean, val pick: () -> Unit)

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
