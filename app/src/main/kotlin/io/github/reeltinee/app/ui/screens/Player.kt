package io.github.reeltinee.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Forward30
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.ui.compose.PlayerSurface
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

    var overlay by remember { mutableStateOf(true) }
    var poke by remember { mutableIntStateOf(0) }
    var clock by remember { mutableLongStateOf(0L) }
    val root = remember { FocusRequester() }
    val playButton = remember { FocusRequester() }

    // The clock the overlay draws from, and the overlay hiding itself while it plays.
    LaunchedEffect(Unit) { while (true) { clock = controller.positionMs; delay(250) } }
    LaunchedEffect(overlay, poke, controller.playing) {
        if (overlay && controller.playing) { delay(5000); overlay = false }
    }
    LaunchedEffect(overlay) {
        runCatching { if (overlay) playButton.requestFocus() else root.requestFocus() }
    }
    LaunchedEffect(controller.ended) { if (controller.ended && play is Play.Title) nav.back() }

    fun zap(step: Int) {
        val c = channel ?: return
        if (lineup.isEmpty()) return
        val i = lineup.indexOfFirst { it.ref == c.ref }
        val next = lineup[((if (i < 0) 0 else i) + step).mod(lineup.size)]
        channel = next
        nowNext = null
        controller.play(Source.Live(next))
        overlay = true
        poke++
    }

    BackHandler(enabled = overlay) { overlay = false }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(root)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.MediaPlayPause -> { controller.togglePause(); overlay = true; poke++; true }
                    Key.MediaPlay -> { controller.player.play(); true }
                    Key.MediaPause -> { controller.player.pause(); overlay = true; true }
                    Key.MediaFastForward -> { controller.seekBy(30_000); overlay = true; poke++; true }
                    Key.MediaRewind -> { controller.seekBy(-10_000); overlay = true; poke++; true }
                    Key.ChannelUp -> { zap(-1); true }
                    Key.ChannelDown -> { zap(1); true }
                    else -> {
                        if (overlay) { poke++; false } else when (e.key) {
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                val skip = controller.segments.firstOrNull { clock in it.startMs until it.endMs - 1000 }
                                if (skip != null) controller.seekTo(skip.endMs) else overlay = true
                                true
                            }
                            Key.DirectionLeft -> { if (!liveMode) { controller.seekBy(-10_000); overlay = true }; true }
                            Key.DirectionRight -> { if (!liveMode) { controller.seekBy(10_000); overlay = true }; true }
                            Key.DirectionUp -> { if (liveMode) zap(-1) else overlay = true; true }
                            Key.DirectionDown -> { if (liveMode) zap(1) else overlay = true; true }
                            else -> false
                        }
                    }
                }
            }
            .focusable(),
    ) {
        PlayerSurface(player = controller.player, modifier = Modifier.align(Alignment.Center).fillMaxHeight().aspectRatio(controller.videoAspect, matchHeightConstraintsFirst = true))

        if (controller.loading || controller.ticket == null) {
            Box(Modifier.align(Alignment.Center).clip(RoundedCornerShape(12.dp)).background(brand.background.copy(alpha = 0.8f)).padding(horizontal = 24.dp, vertical = 14.dp)) {
                Text(controller.message ?: if (controller.ticket == null) "Starting…" else "Loading…", style = MaterialTheme.typography.titleMedium, color = brand.text)
            }
        } else controller.message?.let {
            Box(Modifier.align(Alignment.Center).clip(RoundedCornerShape(12.dp)).background(brand.background.copy(alpha = 0.9f)).padding(horizontal = 24.dp, vertical = 14.dp)) {
                Text(it, style = MaterialTheme.typography.titleMedium, color = brand.text)
            }
        }

        // Skip intro and friends: a button over the picture while the segment plays; OK presses it.
        val segment = controller.segments.firstOrNull { clock in it.startMs until it.endMs - 1000 }
        if (segment != null && !overlay) {
            Box(Modifier.align(Alignment.BottomEnd).padding(48.dp).clip(RoundedCornerShape(14.dp)).background(brand.focus).padding(horizontal = 22.dp, vertical = 12.dp)) {
                Text("${segment.skipLabel}  ·  OK", style = MaterialTheme.typography.labelLarge, color = brand.background)
            }
        }

        AnimatedVisibility(overlay, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.25f to Color.Transparent, 0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))))
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 48.dp, vertical = 36.dp)) {
                    if (liveMode && play is Play.Live) {
                        LiveInfo(channel, nowNext, lineup.size > 1)
                    } else {
                        TitleInfo(play)
                        Spacer(Modifier.height(18.dp))
                        Scrubber(clock, controller.durationMs, controller.seekTarget != null)
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!liveMode) RoundButton(Icons.Outlined.Replay10, "Back 10 seconds") { controller.seekBy(-10_000); poke++ }
                        RoundButton(
                            if (controller.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            if (controller.playing) "Pause" else "Play",
                            Modifier.focusRequester(playButton), big = true,
                        ) { controller.togglePause(); poke++ }
                        if (!liveMode) RoundButton(Icons.Outlined.Forward30, "Forward 30 seconds") { controller.seekBy(30_000); poke++ }
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { playButton.requestFocus() } }
}

@Composable
private fun TitleInfo(play: Play) {
    val brand = LocalBrand.current
    val (title, subtitle) = when (play) {
        is Play.Title -> play.title to play.subtitle
        is Play.Catchup -> play.programme.title to "${play.channel.title}  ·  ${Format.span(play.programme.startAt, play.programme.stopAt)}"
        is Play.Live -> play.channel.title to null
    }
    subtitle?.let { Text(it.uppercase(), style = MaterialTheme.typography.labelMedium, color = brand.highlight) }
    Text(title, style = MaterialTheme.typography.headlineMedium, color = brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun LiveInfo(channel: Channel?, nowNext: NowNext?, canZap: Boolean) {
    val brand = LocalBrand.current
    val now = Instant.now()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(88.dp, 56.dp).clip(RoundedCornerShape(8.dp)).background(brand.background.copy(alpha = 0.8f))) {
            RemoteImage(channel?.image, Modifier.fillMaxSize().padding(6.dp), ContentScale.Fit)
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LiveBadge()
                Spacer(Modifier.width(10.dp))
                Text(listOfNotNull(channel?.numberText, channel?.title).joinToString("  "), style = MaterialTheme.typography.labelMedium, color = brand.highlight)
            }
            val p = nowNext?.now
            Text(p?.title ?: channel?.title ?: "", style = MaterialTheme.typography.headlineMedium, color = brand.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (p != null) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Format.time(p.startAt), style = MaterialTheme.typography.bodySmall, color = brand.textMuted)
                    Box(Modifier.weight(1f).padding(horizontal = 12.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.25f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction(p.startAt, p.stopAt, now)).background(brand.progress))
                    }
                    Text(Format.time(p.stopAt), style = MaterialTheme.typography.bodySmall, color = brand.textMuted)
                }
            }
            nowNext?.next?.let { Text("Next: ${it.title} at ${Format.time(it.startAt)}", style = MaterialTheme.typography.bodySmall, color = brand.textMuted, modifier = Modifier.padding(top = 6.dp)) }
        }
        if (canZap) {
            Spacer(Modifier.width(24.dp))
            Text("▲ ▼  Change channel", style = MaterialTheme.typography.labelMedium, color = brand.textMuted)
        }
    }
}

@Composable
private fun Scrubber(position: Long, duration: Long, seeking: Boolean) {
    val brand = LocalBrand.current
    val f = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.25f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(if (seeking) brand.highlight else brand.progress))
    }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth()) {
        Text(Format.clock(position), style = MaterialTheme.typography.labelMedium, color = brand.text)
        Spacer(Modifier.weight(1f))
        if (duration > 0) Text("-${Format.clock(duration - position)}", style = MaterialTheme.typography.labelMedium, color = brand.textMuted)
    }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, big: Boolean = false, onClick: () -> Unit) {
    val brand = LocalBrand.current
    IconButton(
        onClick = onClick,
        modifier = modifier.size(if (big) 64.dp else 52.dp),
        colors = IconButtonDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.16f), contentColor = brand.text,
            focusedContainerColor = brand.focus, focusedContentColor = brand.background,
        ),
    ) { Icon(icon, contentDescription = label, modifier = Modifier.size(if (big) 34.dp else 26.dp)) }
}

