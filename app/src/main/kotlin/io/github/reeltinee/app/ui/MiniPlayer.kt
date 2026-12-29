package io.github.reeltinee.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.ui.compose.PlayerSurface
import io.github.reeltinee.app.ui.screens.videoFit
import androidx.tv.material3.Icon
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.playback.PlayerController
import io.github.reeltinee.app.playback.Source
import kotlinx.coroutines.launch

/** True while the activity is in Android system Picture-in-Picture mode. */
val LocalInPip = compositionLocalOf { false }

/** Enters Android system Picture-in-Picture when supported on this phone; null when unavailable. */
val LocalEnterPip = compositionLocalOf<(() -> Boolean)?> { null }

/** The phone in-app small player (never present on TV). */
val LocalMiniPlayer = staticCompositionLocalOf<MiniPlayerState?> { null }

/**
 * Corner snapping and edge-dismiss geometry for the phone small player.
 * Corners: 0 = top-left, 1 = top-right, 2 = bottom-left, 3 = bottom-right.
 */
internal object MiniCornerMath {
    const val TOP_LEFT = 0
    const val TOP_RIGHT = 1
    const val BOTTOM_LEFT = 2
    const val BOTTOM_RIGHT = 3

    fun shouldDismiss(x: Float, width: Float, viewportW: Float): Boolean =
        x < -width * 0.45f || x > viewportW - width * 0.55f

    fun chooseCorner(x: Float, y: Float, width: Float, height: Float, viewportW: Float, viewportH: Float): Int {
        val right = x + width * 0.5f > viewportW * 0.5f
        val bottom = y + height * 0.5f > viewportH * 0.5f
        return (if (right) 1 else 0) + (if (bottom) 2 else 0)
    }

    fun cornerPosition(
        corner: Int,
        width: Float,
        height: Float,
        viewportW: Float,
        viewportH: Float,
        margin: Float,
        topInset: Float,
        bottomInset: Float,
    ): Pair<Float, Float> {
        val x = if (corner % 2 == 1) (viewportW - width - margin).coerceAtLeast(margin) else margin
        val y = if (corner < 2) topInset + margin else (viewportH - height - bottomInset - margin).coerceAtLeast(topInset + margin)
        return x to y
    }
}

/** Resolves the next episode after [title], or null if [title] is not an episode or is the last one. */
internal suspend fun nextEpisodeOf(client: ReeltineeClient, title: Play.Title): Play.Title? {
    if (!title.episode) return null
    val episode = client.item(title.ref)
    val season = episode.parent?.let { client.item(it) } ?: return null
    val series = season.parent ?: return null
    val episodes = client.episodes(series, season.ref)
    val index = episodes.indexOfFirst { it.ref == title.ref }
    if (index < 0) return null
    val upcoming = episodes.getOrNull(index + 1) ?: run {
        val seasons = client.seasons(series)
        val seasonIndex = seasons.indexOfFirst { it.ref == season.ref }
        if (seasonIndex < 0) return null
        seasons.drop(seasonIndex + 1).firstNotNullOfOrNull { nextSeason ->
            client.episodes(series, nextSeason.ref).firstOrNull()
        }
    } ?: return null
    return Play.Title(upcoming.ref, upcoming.title, title.subtitle, 0, upcoming.image, episode = true)
}

/**
 * Holds the phone's in-app small player across navigation so playback continues in a corner picture
 * without restarting the decoder, advances episodes inside the small player, pauses whenever
 * covered (never two sounds at once), and stops live streams whenever leaving or backgrounding.
 */
@Stable
class MiniPlayerState(
    private val releaseController: (PlayerController) -> Unit = { it.release() },
    private val saveWatching: (Play.Title, PlayerController) -> Unit = { _, _ -> },
    private val wantsPlayback: (PlayerController) -> Boolean = { it.player.playWhenReady },
    private val resumeController: (PlayerController) -> Unit = { it.player.play() },
    private val pauseController: (PlayerController) -> Unit = { it.player.pause() },
    private val parkController: (PlayerController) -> Unit = { it.park() },
    private val unparkController: (PlayerController) -> Unit = { it.unpark() },
    private val playTitleOn: (PlayerController, Play.Title) -> Unit = { c, t -> c.play(Source.Title(t.ref, t.startMs)) },
) {
    var play by mutableStateOf<Play?>(null)
        private set
    var controller by mutableStateOf<PlayerController?>(null)
        private set
    /** True while minimized as the floating corner picture. */
    var active by mutableStateOf(false)
        private set
    var corner by mutableIntStateOf(MiniCornerMath.BOTTOM_RIGHT)
    var pausedByCover by mutableStateOf(false)
        private set
    /** The play waiting to be adopted back by a freshly expanded [PlayerScreen]. */
    private var expandingPlay: Play? = null

    /** Minimizes an already-running [PlayerController] into the corner small player. */
    fun adopt(nextPlay: Play, nextController: PlayerController) {
        val old = controller
        if (old != null && old !== nextController) stop()
        play = nextPlay
        controller = nextController
        expandingPlay = null
        covered = false
        active = true
        pausedByCover = false
        nextController.onLiveEdge = { jumpToLive() }
        if (nextPlay is Play.Title) saveWatching(nextPlay, nextController)
    }

    fun jumpToLive() {
        if (!active) return
        val c = controller ?: return
        val live = when (val p = play) {
            is Play.Catchup -> Play.Live(p.channel, p.lineup)
            is Play.Live -> p.copy(recording = null)
            else -> return
        }
        play = live
        c.play(Source.Live(live.channel))
    }

    /** Transitions from minimized back to full screen without restarting [controller]. */
    fun beginExpand(): Play? {
        val p = play ?: return null
        if (controller == null) return null
        active = false
        pausedByCover = false
        expandingPlay = p
        return p
    }

    /** Called by [PlayerScreen] on composition to take ownership of the expanded [controller]. */
    fun claimExpanded(requested: Play): PlayerController? {
        val c = controller ?: return null
        if (active || expandingPlay != requested) return null
        controller = null
        play = null
        expandingPlay = null
        return c
    }

    /** Called whenever a new player opens so two players never produce audio simultaneously. */
    fun onNewPlayerOpening(requested: Play) {
        if (!active && expandingPlay == requested) return
        stop()
    }

    private var covered = false
    private var background = false

    /** Pauses the small player when covered by a profile picker, PIN gate, trailer, or video sheet. */
    fun pauseForCover() {
        val c = controller ?: return
        if (!active || covered) return
        covered = true
        pausedByCover = wantsPlayback(c)
        if (pausedByCover) pauseController(c)
        // A paused stream still has a tuner. Also cancel a start that could finish behind the picker.
        parkController(c)
    }

    fun resumeAfterCover() {
        val c = controller ?: return
        if (!active || !covered || background) return
        covered = false
        val resume = pausedByCover
        pausedByCover = false
        if (c.parked) c.unpark(resume) else if (resume) resumeController(c)
    }

    private fun saveTitle() {
        val title = play as? Play.Title ?: return
        controller?.let { saveWatching(title, it) }
    }

    /** Continues the next episode inside the small player without taking over the screen. */
    fun advanceToEpisode(next: Play.Title) {
        val c = controller ?: return
        if (!active) return
        saveTitle()
        play = next
        playTitleOn(c, next)
    }

    /** Handles app backgrounding: system PiP keeps running; live TV stops and frees its tuner; titles park. */
    fun onBackground(inPip: Boolean) {
        if (inPip) return
        background = true
        if (!active) return
        val c = controller ?: return
        if (play is Play.Live) {
            stop()
        } else {
            saveTitle()
            parkController(c)
        }
    }

    /** Handles app returning to foreground after parking a minimized title. */
    fun onForeground(coveredNow: Boolean) {
        background = false
        if (!active) return
        val c = controller ?: return
        when {
            coveredNow -> pauseForCover()
            covered -> resumeAfterCover()
            c.parked -> unparkController(c)
        }
    }

    /** Stops playback immediately and releases the decoder / server ticket / live tuner. */
    fun stop() {
        saveTitle()
        val c = controller
        controller = null
        play = null
        expandingPlay = null
        active = false
        pausedByCover = false
        if (c != null) releaseController(c)
    }
}

private val MiniWidth = 172.dp
private val MiniHeight = 97.dp

/**
 * Floating 16:9 corner small player on Android phones: follows the finger during drag, throws into
 * any of the four corners with a critically damped spring, or off either side to stop.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun MiniPlayerOverlay(
    state: MiniPlayerState,
    topInset: Dp,
    bottomInset: Dp,
    onExpand: (Play) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activePlay = state.play
    val controller = state.controller
    if (!state.active || activePlay == null || controller == null) return

    val context = LocalContext.current
    val reduceMotion = remember(context) { isReduceMotion(context) }
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    BoxWithConstraints(modifier.fillMaxSize()) {
        val vw = with(density) { maxWidth.toPx() }
        val vh = with(density) { maxHeight.toPx() }
        val pw = with(density) { MiniWidth.toPx() }
        val ph = with(density) { MiniHeight.toPx() }
        val margin = with(density) { 12.dp.toPx() }
        val topPx = with(density) { topInset.toPx() }
        val bottomPx = with(density) { bottomInset.toPx() }

        val (targetX, targetY) = MiniCornerMath.cornerPosition(
            corner = state.corner,
            width = pw,
            height = ph,
            viewportW = vw,
            viewportH = vh,
            margin = margin,
            topInset = topPx,
            bottomInset = bottomPx,
        )

        val animX = remember { Animatable(targetX) }
        val animY = remember { Animatable(targetY) }
        var dragging by remember { mutableStateOf(false) }

        LaunchedEffect(targetX, targetY, dragging, reduceMotion) {
            if (dragging) return@LaunchedEffect
            if (reduceMotion) {
                animX.snapTo(targetX)
                animY.snapTo(targetY)
            } else {
                launch { animX.animateTo(targetX, TileMotion.springSpec(0.38f)) }
                launch { animY.animateTo(targetY, TileMotion.springSpec(0.38f)) }
            }
        }

        val fallbackImage = when (activePlay) {
            is Play.Title -> activePlay.image
            is Play.Live -> activePlay.channel.now?.backdrop ?: activePlay.channel.now?.image ?: activePlay.channel.image
            is Play.Catchup -> activePlay.programme.backdrop ?: activePlay.programme.image ?: activePlay.channel.image
        }
        val titleLabel = when (activePlay) {
            is Play.Title -> activePlay.title
            is Play.Live -> activePlay.channel.now?.title ?: activePlay.channel.title
            is Play.Catchup -> activePlay.programme.title
        }

        Box(
            Modifier
                .size(MiniWidth, MiniHeight)
                .graphicsLayer {
                    translationX = animX.value
                    translationY = animY.value
                }
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black)
                .pointerInput(vw, vh, topPx, bottomPx) {
                    detectDragGestures(
                        onDragStart = { dragging = true },
                        onDragCancel = {
                            dragging = false
                            scope.launch {
                                launch { animX.animateTo(targetX, TileMotion.springSpec(0.38f)) }
                                launch { animY.animateTo(targetY, TileMotion.springSpec(0.38f)) }
                            }
                        },
                        onDragEnd = {
                            dragging = false
                            val cx = animX.value
                            val cy = animY.value
                            if (MiniCornerMath.shouldDismiss(cx, pw, vw)) {
                                state.stop()
                            } else {
                                state.corner = MiniCornerMath.chooseCorner(cx, cy, pw, ph, vw, vh)
                                val (nx, ny) = MiniCornerMath.cornerPosition(
                                    state.corner, pw, ph, vw, vh, margin, topPx, bottomPx,
                                )
                                scope.launch {
                                    launch { animX.animateTo(nx, TileMotion.springSpec(0.38f)) }
                                    launch { animY.animateTo(ny, TileMotion.springSpec(0.38f)) }
                                }
                            }
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        scope.launch {
                            animX.snapTo(animX.value + dragAmount.x)
                            animY.snapTo((animY.value + dragAmount.y).coerceIn(topPx, (vh - ph - bottomPx).coerceAtLeast(topPx)))
                        }
                    }
                }
                .clickable(
                    role = Role.Button,
                    onClickLabel = "Expand $titleLabel",
                ) {
                    state.beginExpand()?.let(onExpand)
                }
                .semantics { contentDescription = "Now playing: $titleLabel. Tap to expand." }
                .testTag("mini.player"),
        ) {
            PlayerSurface(player = controller.player, modifier = Modifier.align(Alignment.Center).then(videoFit(controller.videoAspect)))
            if (!controller.playing || !controller.showedPicture) {
                RemoteImage(
                    fallbackImage,
                    Modifier.fillMaxSize(),
                    ContentScale.Crop,
                    size = ArtSize.Wide,
                )
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.72f))
                    .clickable(role = Role.Button, onClickLabel = "Stop") { state.stop() }
                    .semantics {
                        role = Role.Button
                        contentDescription = "Stop"
                    }
                    .testTag("mini.close"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Close, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
    }
}
