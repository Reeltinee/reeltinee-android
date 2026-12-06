package io.github.reeltinee.app.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.DeviceProfile
import io.github.reeltinee.app.api.Programme
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.api.Segment
import io.github.reeltinee.app.api.Ticket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What the player is asked to play. */
/** A track the panel offers: which group, which track in it, and its name. */
data class TrackOption(val group: Tracks.Group, val index: Int, val label: String, val selected: Boolean)

sealed interface Source {
    data class Live(val channel: Channel) : Source
    data class Catchup(val channel: Channel, val programme: Programme) : Source
    data class Title(val ref: String, val startMs: Long) : Source
}

/**
 * One playback: asks the server for a ticket, plays it in Media3, reports
 * progress, seeks through the server when the session needs it, and ends the
 * ticket where it got to. Positions are the item's: the ticket's offset plus
 * the player's own clock.
 */
@OptIn(UnstableApi::class)
class PlayerController(
    context: Context,
    private val client: ReeltineeClient,
    private val profile: DeviceProfile,
    /** Outlives the screen, so the last stop reaches the server. */
    private val scope: CoroutineScope,
    /** A failure the app handles: a lost sign-in goes back to pairing. */
    private val onError: (Throwable) -> Unit = {},
) {
    private var released = false
    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setRenderersFactory(
            DefaultRenderersFactory(context).setMediaCodecSelector(Codecs.selector).setEnableDecoderFallback(true),
        )
        .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, OkHttpDataSource.Factory(client.http))))
        // Takes audio focus like any TV app: another app's sound pauses this one.
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .build()

    var ticket by mutableStateOf<Ticket?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(true)
        private set
    var playing by mutableStateOf(false)
        private set
    var ended by mutableStateOf(false)
        private set
    var videoAspect by mutableStateOf(16f / 9f)
        private set
    private var offsetMs by mutableLongStateOf(0)
    private var source: Source? = null
    private var startJob: Job? = null
    private var progressJob: Job? = null
    private var seekJob: Job? = null

    /** The tracks Media3 reports, for the Audio and Subtitles panel. */
    var tracks by mutableStateOf(Tracks.EMPTY)
        private set
    /** Quality: a top height, or null for automatic. Save data caps it further. */
    var maxHeight by mutableStateOf<Int?>(null)
        private set
    var saveData by mutableStateOf(false)
        private set

    // Live: the edge estimated from the wall clock, for a stream Media3 doesn't see as live (the demo clip).
    private var edgeWall = 0L
    private var edgePos = 0L
    private val window = Timeline.Window()

    /** Where a pending seek is going, for the scrubber; null when none. */
    var seekTarget by mutableStateOf<Long?>(null)
        private set

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlaybackStateChanged(state: Int) {
                loading = state == Player.STATE_BUFFERING
                ended = state == Player.STATE_ENDED
            }
            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) videoAspect = size.width * size.pixelWidthHeightRatio / size.height
            }
            override fun onTracksChanged(t: Tracks) { tracks = t }
            override fun onPlayerError(error: PlaybackException) {
                // Paused or rewound past what the server keeps of a live channel: back to the live edge.
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    player.seekToDefaultPosition()
                    player.prepare()
                    syncEdge()
                    return
                }
                message = "This didn't play. ${error.errorCodeName.removePrefix("ERROR_CODE_").lowercase().replace('_', ' ')}."
            }
        })
        player.playWhenReady = true
    }

    val live: Boolean get() = ticket?.live == true

    val positionMs: Long get() = seekTarget ?: (offsetMs + player.currentPosition.coerceAtLeast(0))

    val durationMs: Long
        get() = ticket?.durationMs?.takeIf { it > 0 }
            ?: player.duration.takeIf { it > 0 }?.let { offsetMs + it } ?: 0

    val segments: List<Segment> get() = ticket?.segments.orEmpty()

    fun play(next: Source) {
        val previous = ticket
        val previousPosition = positionMs
        val previousSource = source
        source = next
        startJob?.cancel()
        progressJob?.cancel()
        ticket = null
        message = null
        loading = true
        player.stop()
        if (previous != null) {
            scope.launch { client.stop(previous.id, if (previousSource is Source.Title) previousPosition else null) }
        }
        startJob = scope.launch {
            var tries = 0
            while (isActive) {
                try {
                    // The ticket arrives even if the viewer has moved on meanwhile, so it can be ended.
                    val t = withContext(NonCancellable) {
                        when (next) {
                            is Source.Live -> client.playChannel(next.channel.ref, profile)
                            is Source.Catchup -> client.playChannel(next.channel.ref, profile, next.programme)
                            is Source.Title -> client.playItem(next.ref, profile, next.startMs)
                        }
                    }
                    if (!isActive || released || source !== next) {
                        scope.launch { client.stop(t.id) }
                        return@launch
                    }
                    load(t, if (next is Source.Title) next.startMs else 0)
                    return@launch
                } catch (e: ClientError.Busy) {
                    if (++tries > 6 || e.retryAfterSeconds > 30) {
                        // Out of tries: say so rather than "Trying again…" for good.
                        message = "The server stayed busy. Try again in a minute."
                        loading = false
                        return@launch
                    }
                    message = e.message
                    delay(e.retryAfterSeconds.coerceIn(1, 30) * 1000)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    message = e.message ?: "This didn't play."
                    loading = false
                    onError(e)
                    return@launch
                }
            }
        }
    }

    private fun load(t: Ticket, atMs: Long) {
        ticket = t
        message = null
        offsetMs = t.startOffsetMs ?: 0
        val start = (t.startMs ?: atMs)
        setMedia(t, (start - offsetMs).coerceAtLeast(0))
        if (!t.live) progressJob = scope.launch {
            while (isActive) {
                delay(10_000)
                runCatching { client.progress(t.id, positionMs, !playing) }
            }
        }
    }

    private fun setMedia(t: Ticket, localMs: Long, play: Boolean = true) {
        val item = MediaItem.Builder().setUri(client.url(t.url))
        if (t.method != "direct") item.setMimeType(MimeTypes.APPLICATION_M3U8)
        // A live stream that ends (the server restarted it) starts again rather than leaving a black screen.
        player.repeatMode = if (t.live) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        if (t.live) player.setMediaItem(item.build()) else player.setMediaItem(item.build(), localMs)
        player.prepare()
        player.playWhenReady = play
        if (t.live) syncEdge()
    }

    // Live TV within the window the server keeps (REELTINEE_LIVE_WINDOW, 3 min by default).

    private fun syncEdge() {
        edgeWall = android.os.SystemClock.elapsedRealtime()
        edgePos = player.currentPosition.coerceAtLeast(0)
    }

    private fun liveWindowOrNull(): Timeline.Window? {
        if (!player.isCurrentMediaItemLive || player.currentTimeline.isEmpty) return null
        return player.currentTimeline.getWindow(player.currentMediaItemIndex, window)
    }

    /** The live edge in the player's own time: Media3's default position, else the wall clock's estimate. */
    private fun liveEdge(): Long {
        liveWindowOrNull()?.let { return it.defaultPositionMs }
        val edge = edgePos + (android.os.SystemClock.elapsedRealtime() - edgeWall)
        val d = player.duration
        return if (d > 0) minOf(edge, d) else edge
    }

    /** How much of live TV can be scrubbed: the window the stream carries, else the server's default 3 min. */
    val liveWindowMs: Long
        get() = liveWindowOrNull()?.durationMs?.takeIf { it > 0 } ?: LIVE_WINDOW_MS

    /** How far behind the live edge the picture is; 0 at the edge. */
    val liveBehindMs: Long
        get() = if (!live) 0 else (liveEdge() - player.currentPosition.coerceAtLeast(0)).coerceIn(0, liveWindowMs)

    fun jumpToLive() {
        if (liveWindowOrNull() != null) player.seekToDefaultPosition() else player.seekTo(liveEdge())
        player.play()
    }

    private fun liveSeekBy(deltaMs: Long) {
        val edge = liveEdge()
        val start = (edge - liveWindowMs).coerceAtLeast(0)
        player.seekTo((player.currentPosition + deltaMs).coerceIn(start, edge))
    }

    // Audio, subtitles and quality: Media3's track selection only; the ticket and profile stay as they are.

    fun options(type: Int): List<TrackOption> = tracks.groups.filter { it.type == type && it.isSupported }.flatMap { g ->
        (0 until g.length).filter { g.isTrackSupported(it) }.map { i -> TrackOption(g, i, trackLabel(g.getTrackFormat(i), type), g.isTrackSelected(i)) }
    }

    /** Whether the viewer picked a track of [type] (false: Reeltinee Preferred, the server's choice). */
    fun overridden(type: Int): Boolean = player.trackSelectionParameters.overrides.values.any { it.type == type }
    val subtitlesOff: Boolean get() = C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes

    /** null: Reeltinee Preferred, the tracks the server chose from the account's languages. */
    fun selectTrack(type: Int, option: TrackOption?) {
        val p = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(type, false)
        if (option == null) p.clearOverridesOfType(type) else p.setOverrideForType(TrackSelectionOverride(option.group.mediaTrackGroup, option.index))
        player.trackSelectionParameters = p.build()
    }

    fun turnSubtitlesOff() {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
    }

    /** The picture heights the stream offers, largest first. */
    fun heights(): List<Int> = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
        .flatMap { g -> (0 until g.length).map { g.getTrackFormat(it).height } }.filter { it > 0 }.distinct().sortedDescending()

    fun changeQuality(height: Int?) { maxHeight = height; applyVideoLimits() }
    fun changeSaveData(on: Boolean) { saveData = on; applyVideoLimits() }

    private fun applyVideoLimits() {
        val h = listOfNotNull(maxHeight, if (saveData) SAVE_DATA_HEIGHT else null).minOrNull()
        val p = player.trackSelectionParameters.buildUpon()
        if (h == null) p.clearVideoSizeConstraints() else p.setMaxVideoSize(Int.MAX_VALUE, h)
        p.setMaxVideoBitrate(if (saveData) SAVE_DATA_BITRATE else Int.MAX_VALUE)
        player.trackSelectionParameters = p.build()
    }

    private fun trackLabel(f: androidx.media3.common.Format, type: Int): String {
        val lang = f.language?.takeIf { it.isNotEmpty() && it != C.LANGUAGE_UNDETERMINED }?.let { java.util.Locale.forLanguageTag(it).displayLanguage }
        val channels = if (type == C.TRACK_TYPE_AUDIO && f.channelCount > 0) when (f.channelCount) { 1 -> "Mono"; 2 -> "Stereo"; 6 -> "5.1"; 8 -> "7.1"; else -> "${f.channelCount} ch" } else null
        return listOfNotNull(f.label ?: lang, if (f.label != null) lang?.takeIf { it != f.label } else null, channels).joinToString(" · ").ifEmpty { "Track ${f.id ?: ""}".trim() }
    }

    fun togglePause() {
        if (player.isPlaying) player.pause() else player.play()
    }

    /** Moves by [deltaMs] from where a pending seek is going; presses in quick succession add up. Live moves within its window. */
    fun seekBy(deltaMs: Long) = if (live) liveSeekBy(deltaMs) else seekTo(positionMs + deltaMs)

    fun seekTo(targetMs: Long) {
        val t = ticket ?: return
        if (t.live) return
        val dur = durationMs
        val target = targetMs.coerceIn(0, if (dur > 0) (dur - 1000).coerceAtLeast(0) else Long.MAX_VALUE)
        seekTarget = target
        seekJob?.cancel()
        seekJob = scope.launch {
            delay(if (t.method == "direct") 300 else 700)
            if (t.method == "direct") {
                player.seekTo((target - offsetMs).coerceAtLeast(0))
            } else {
                // An HLS session moves on the server, which says where the player's time 0 now is.
                try {
                    val res = client.seek(t.id, target)
                    offsetMs = res.offsetMs
                    val local = (target - res.offsetMs).coerceAtLeast(0)
                    // A paused player stays paused after the seek.
                    if (res.restarted) setMedia(t, local, play = player.playWhenReady) else player.seekTo(local)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    seekTarget = null
                    (source as? Source.Title)?.let { play(it.copy(startMs = target)) }
                    return@launch
                }
            }
            seekTarget = null
        }
    }

    companion object {
        /** The server's live window when the stream doesn't say (REELTINEE_LIVE_WINDOW's default). */
        const val LIVE_WINDOW_MS = 3 * 60_000L
        const val SAVE_DATA_HEIGHT = 720
        const val SAVE_DATA_BITRATE = 3_000_000
    }

    fun release() {
        released = true
        startJob?.cancel()
        progressJob?.cancel()
        seekJob?.cancel()
        val t = ticket
        val at = positionMs
        val wasTitle = source is Source.Title
        player.release()
        if (t != null) scope.launch { client.stop(t.id, if (wasTitle) at else null) }
    }
}
