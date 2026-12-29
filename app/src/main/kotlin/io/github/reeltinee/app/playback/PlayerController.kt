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
import androidx.media3.common.text.Cue
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.DeviceProfile
import io.github.reeltinee.app.api.PlaybackStart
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
    data class Live(val channel: Channel, val recordingRef: String? = null) : Source
    data class Catchup(val channel: Channel, val programme: Programme) : Source
    /** [subtitleLanguage]: an ISO 639-2 code to ask the server for, as after a subtitle download. */
    data class Title(val ref: String, val startMs: Long, val subtitleLanguage: String? = null, val fromLink: Boolean = false) : Source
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
    /** Tests: a player with Media3's fake renderers and sources. */
    newPlayer: ((Context) -> ExoPlayer)? = null,
    /** Tests: shorter waits. */
    private val timing: RecoveryTiming = RecoveryTiming(),
    /** Who is watching (a person's key): subtitle timing is remembered per person. */
    private val owner: () -> String? = { null },
    private val ownership: PlaybackOwner = PlaybackOwner(),
) {
    internal val watch = PlaybackWatch()
    private var released = false
    /** Live delay and night mode, this device's. */
    private val prefs = PlayerPrefs.get(context)
    private val night = NightMode()
    private val renderers = SubtitleOffsetRenderersFactory(context)
    val player: ExoPlayer = newPlayer?.invoke(context) ?: ExoPlayer.Builder(context)
        .setRenderersFactory(
            renderers.setMediaCodecSelector(Codecs.selector).setEnableDecoderFallback(true),
        )
        .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, OkHttpDataSource.Factory(client.http))))
        // Media3's default target buffer (well over 100 MB for video) is too much on a 2 GB box; the durations stay its own.
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setTargetBufferBytes(targetBufferBytes(context))
                .setPrioritizeTimeOverSizeThresholds(false)
                .build(),
        )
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
    /** A converted play's seek has gone to the server and hasn't landed: the picture is held under a spinner. */
    var seekWaiting by mutableStateOf(false)
        private set
    /** The picture held while that seek waits: paused, shown as playing when it will play on. */
    private val hold = SeekHold()
    var ended by mutableStateOf(false)
        private set
    /** The text cues to show now (Media3 reports them; the screen draws them). */
    var cues by mutableStateOf<List<Cue>>(emptyList())
        private set
    /** How far text subtitles are shifted for the title playing, in ms (positive: later). */
    var subtitleOffsetMs by mutableLongStateOf(0)
        private set
    var videoAspect by mutableStateOf(16f / 9f)
        private set
    /** The playing video's color transfer (Media3's `C.COLOR_TRANSFER_*`), null before it is known: HDR dims subtitles (HdrSubtitles). */
    var videoColorTransfer by mutableStateOf<Int?>(null)
        private set
    /** The server lost the ticket (a restart): the last picture stays while a new one is asked for. */
    var reconnecting by mutableStateOf(false)
        private set
    /** The play stopped and won't come back by itself: the screen offers Try again ([retry]). */
    var failed by mutableStateOf(false)
        private set
    private var offsetMs by mutableLongStateOf(0)
    // Stale ticket checks use identity. A restart can request an equal copy of the same source.
    private var source by mutableStateOf<Source?>(null, androidx.compose.runtime.referentialEqualityPolicy())
    val canMinimize get() = !released && source != null
    private var startJob: Job? = null
    private var progressJob: Job? = null
    private var seekJob: Job? = null
    private var reconnectJob: Job? = null
    private var watchJob: Job? = null
    private val schedule = RetuneSchedule(timing)
    /** This play has shown a picture (a dropped play, rather than one that never started). */
    private var hadPicture = false
    /** The ticket playing now has shown a picture. */
    private var ticketPicture = false
    /** The ticket playing now has shown its first frame (auto-skip waits for it). */
    val showedPicture: Boolean get() = ticketPicture
    /** Where the play was when it stopped, for a new ticket and for Try again. */
    private var resumeAtMs = 0L
    /** New tickets after an older server's bare 404, this play ([recover]). */
    private var legacyRetickets = 0
    /** The current ticket was already ended (a reconnect stopped it); not stopped again. */
    private var ticketStopped = false
    /** The app is in the background ([park]): no ticket, no decoders; [unpark] starts again where it was. */
    var parked = false
        private set
    /** Where [unpark] starts: null for a channel's live edge. */
    private var parkedAtMs: Long? = null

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

    /** A started-over program reached what has aired (or the server says so): the screen plays the channel live. */
    var onLiveEdge: () -> Unit = {}
    /** A started-over ticket's aired_ms and when it came (elapsedRealtime). */
    private var aired: Pair<Long, Long>? = null
    private var wentLive = false

    /** The catch-up playing is the program on now, started over. */
    val startingOver: Boolean get() = source is Source.Catchup && ticket?.startOver == true

    /** For a started-over program, the end of what has aired, in ms into it. */
    val airedEdgeMs: Long?
        get() {
            val (ms, at) = aired ?: return null
            if (!startingOver) return null
            val edge = ms + (now() - at)
            return ticket?.durationMs?.takeIf { it > 0 }?.let { minOf(edge, it) } ?: edge
        }

    /** Ends a started-over program for the channel, live. */
    fun goLive() {
        if (wentLive) return
        wentLive = true
        onLiveEdge()
    }

    /**
     * Each watch tick of a started-over program: at what has aired, live; a run that ended short of it
     * (it read the archive as it was then), the rest from where it got to.
     */
    private fun followEdge() {
        val edge = airedEdgeMs ?: return
        if (seekTarget != null || !ticketPicture || reconnecting || failed) return
        val pos = positionMs
        // Paused at the edge, it stays paused; playing on, it goes live. A program that has finished
        // airing plays to its end instead.
        if (pos >= edge - START_OVER_EDGE_MS && edge < durationMs) {
            if (player.playWhenReady) goLive()
            return
        }
        // A run that ran out read the archive as it was then: the rest from where it got to, or live if
        // that is too close to what has aired.
        if (player.playbackState == Player.STATE_ENDED && player.playWhenReady) {
            // Ending short twice without getting further: the archive is behind the clock, and going on
            // would only loop.
            val stuck = continuedFrom?.let { pos - it < START_OVER_RUN_END_MS } ?: false
            continuedFrom = pos
            if (pos < edge - START_OVER_RUN_END_MS && !stuck) seekTo(pos + 1500) else goLive()
        }
    }

    /** Where a started-over run that ran out short last went on from. */
    private var continuedFrom: Long? = null

    init {
        SubtitleTiming.attach(context)
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = hold.shownPlaying(isPlaying)
                // Warm-ups wait while anything plays (PlayWarmup).
                NowPlaying.set(this@PlayerController, isPlaying)
            }
            override fun onPlaybackStateChanged(state: Int) {
                loading = state == Player.STATE_BUFFERING
                ended = state == Player.STATE_ENDED
                // The new ticket plays: "Reconnecting…" (or an old failure) goes.
                if (state == Player.STATE_READY && reconnectJob?.isActive != true && (reconnecting || failed)) {
                    reconnecting = false
                    failed = false
                    message = null
                }
            }
            override fun onRenderedFirstFrame() { hadPicture = true; ticketPicture = true }
            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) videoAspect = size.width * size.pixelWidthHeightRatio / size.height
                videoColorTransfer = player.videoFormat?.colorInfo?.colorTransfer
            }
            override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) { cues = cueGroup.cues }
            override fun onTracksChanged(t: Tracks) {
                tracks = t
                applyTextLanguages(t)
                videoColorTransfer = selectedVideoTransfer(t) ?: player.videoFormat?.colorInfo?.colorTransfer
            }
            override fun onAudioSessionIdChanged(audioSessionId: Int) { applyNightMode() }
            override fun onPlayerError(error: PlaybackException) {
                // Paused or rewound past what the server keeps of a live channel: back to the live edge.
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    player.seekToDefaultPosition()
                    player.prepare()
                    syncEdge()
                    return
                }
                // The server lost the ticket or is restarting: a new ticket at the same place.
                if (ticket != null && recover(Recovery.of(error))) return
                fail("This didn't play. ${error.errorCodeName.removePrefix("ERROR_CODE_").lowercase().replace('_', ' ')}.")
            }
        })
        player.playWhenReady = true
    }

    private val reportsPosition: Boolean get() = source is Source.Title || (source as? Source.Live)?.recordingRef != null

    val live: Boolean get() = ticket?.live == true

    /** While reconnecting or after a failure the stopped player's clock means nothing: where the play was. */
    val positionMs: Long
        get() = seekTarget ?: if (parked && ticket?.live != true) parkedAtMs ?: resumeAtMs
        else if ((reconnecting || failed) && ticket?.live != true) resumeAtMs
        else offsetMs + player.currentPosition.coerceAtLeast(0)

    val durationMs: Long
        get() = ticket?.durationMs?.takeIf { it > 0 }
            ?: player.duration.takeIf { it > 0 }?.let { offsetMs + it } ?: 0

    val segments: List<Segment> get() = ticket?.segments.orEmpty()

    /** [atMs]: where a film's or recording's new ticket starts (Try again), when the source doesn't say. */
    fun play(next: Source, atMs: Long? = null, paused: Boolean = false) {
        if (released) return
        ownership.claim(this)
        if ((next as? Source.Title)?.ref != (source as? Source.Title)?.ref) watch.newTitle()
        if (parked) {
            // Asked for in the background (a tune's offer timing out): it starts when the app comes back.
            source = next
            parkedAtMs = (next as? Source.Title)?.startMs ?: atMs
            return
        }
        val previous = ticket?.takeUnless { ticketStopped }
        val previousPosition = positionMs
        val previousReportsPosition = reportsPosition && !live
        source = next
        startJob?.cancel()
        progressJob?.cancel()
        seekJob?.cancel()
        reconnectJob?.cancel()
        watchJob?.cancel()
        schedule.recovered()
        hadPicture = false
        legacyRetickets = 0
        reconnecting = false
        failed = false
        resumeAtMs = (next as? Source.Title)?.startMs ?: atMs ?: 0
        seekTarget = null
        endHold()
        cues = emptyList()
        applySubtitleOffset(SubtitleTiming.get((next as? Source.Title)?.ref, owner()))
        applyNightMode()
        ended = false
        ticket = null
        aired = null
        wentLive = false
        message = null
        loading = true
        player.stop()
        if (previous != null) {
            ownership.launch(scope, cleanup = true) { client.stop(previous.id, if (previousReportsPosition) previousPosition else null) }
        }
        startJob = ownership.launch(scope) {
            val startScope = this
            var tries = 0
            // When a busy channel was first refused, this start.
            var busySince: Long? = null
            while (isActive) {
                try {
                    // The ticket arrives even if the viewer has moved on meanwhile, so it can be ended.
                    val t = requestTicket(next, atMs) { startScope.isActive }
                    if (stale(next)) {
                        withContext(NonCancellable) { client.stop(t.id) }
                        return@launch
                    }
                    load(t, if (next is Source.Title) next.startMs else atMs ?: 0, play = !paused)
                    return@launch
                } catch (e: ClientError.Busy) {
                    // A late answer for a source left behind says nothing about the one playing now.
                    if (stale(next)) return@launch
                    if (ChannelBusy.applies(e, next is Source.Live && next.recordingRef == null)) {
                        // Every feed of the channel is in use: say so, and ask again for about a minute.
                        val since = busySince ?: now().also { busySince = it }
                        val wait = ChannelBusy.nextDelayMs(e.retryAfterSeconds, now() - since)
                        if (wait == null) {
                            fail(ChannelBusy.FINAL)
                            return@launch
                        }
                        message = ChannelBusy.MESSAGE
                        delay(wait)
                        continue
                    }
                    if (++tries > 6 || e.retryAfterSeconds > 30) {
                        // Out of tries: say so rather than "Trying again…" for good.
                        fail("The server stayed busy. Try again in a minute.")
                        return@launch
                    }
                    message = e.message
                    delay(e.retryAfterSeconds.coerceIn(1, 30) * 1000)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    if (stale(next)) return@launch
                    if (next is Source.Catchup && e is ClientError.Server && e.status == 409 && e.code == "not_aired") {
                        // Start over: nothing to go back to yet, or past what has aired.
                        goLive()
                        return@launch
                    }
                    fail(e.message ?: "This didn't play.")
                    onError(e)
                    return@launch
                }
            }
        }
    }

    /** Whether a start for [next] has been overtaken: cancelled, released, or another source asked for. */
    private fun CoroutineScope.stale(next: Source): Boolean = !isActive || released || source !== next

    /**
     * A ticket for [next]: from its start, or with [atMs] (a new ticket after the
     * server lost the last one) from there; a live channel from its live edge.
     * [active] says whether the caller still wants it, for the recording fallback.
     */
    private suspend fun requestTicket(next: Source, atMs: Long?, active: () -> Boolean): Ticket =
        // The ticket arrives even if the viewer has moved on meanwhile, so it can be ended.
        withContext(NonCancellable + PlaybackStart(active)) {
            when (next) {
                is Source.Live -> {
                    try {
                        next.recordingRef?.let { client.playItem(it, profile, atMs ?: 0) }
                            ?: client.playChannel(next.channel.ref, profile)
                    } catch (e: ClientError.Server) {
                        // 409: still recording; 404: cancelled while the offer was open. Either way, live.
                        val gone = e.status == 404 || (e.status == 409 && e.code == "recording_in_progress")
                        if (next.recordingRef == null || !gone) throw e
                        if (!active()) throw kotlinx.coroutines.CancellationException()
                        client.playChannel(next.channel.ref, profile)
                    }
                }
                is Source.Catchup -> client.playChannel(next.channel.ref, profile, next.programme, startMs = atMs ?: 0)
                is Source.Title -> client.playItem(next.ref, profile, atMs ?: next.startMs, subtitleLanguage = next.subtitleLanguage, fromLink = next.fromLink)
            }
        }

    private fun load(t: Ticket, atMs: Long, play: Boolean = true) {
        ticket = t
        ticketStopped = false
        ticketPicture = false
        message = null
        offsetMs = t.startOffsetMs ?: 0
        aired = if (t.startOver == true) (t.airedMs ?: 0) to now() else null
        continuedFrom = null
        val start = (t.startMs ?: atMs)
        setMedia(t, (start - offsetMs).coerceAtLeast(0), play)
        if (!t.live) progressJob = scope.launch {
            var doubtful = false
            while (isActive) {
                delay(timing.progressEveryMs)
                try {
                    client.progress(t.id, positionMs, !playing)
                    doubtful = false
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    // The sign-in ended: the app signs out, as after any other call.
                    if (e is ClientError.SignedOut) { onError(e); return@launch }
                    when (val v = Recovery.of(e)) {
                        // A 5xx or a lost connection twice running: the server is gone, not blinking.
                        Recovery.Verdict.Maybe -> if (doubtful) { reconnect(); return@launch } else doubtful = true
                        Recovery.Verdict.Other -> doubtful = false
                        else -> { recover(v); return@launch }
                    }
                }
            }
        }
        watch(t)
    }

    /**
     * Once a second while a ticket plays: a live picture frozen for
     * [RecoveryTiming.liveStallMs] while it should be playing retunes (an upstream that
     * stalled sends no error); a play that has run well for
     * [RecoveryTiming.healthyAfterMs] counts as recovered.
     */
    private fun watch(t: Ticket) {
        watchJob?.cancel()
        watchJob = scope.launch {
            var lastPos = -1L
            var stillSince = now()
            var playingSince: Long? = null
            while (isActive) {
                delay(timing.watchEveryMs)
                // A retuned ticket is watched as soon as it's loaded: one that never starts retunes again.
                if (ticket !== t || reconnectJob?.isActive == true) { stillSince = now(); playingSince = null; continue }
                followEdge()
                val pos = player.currentPosition
                // Not while another app has the sound (transient audio focus loss holds the picture on purpose).
                val wanted = player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playbackState != Player.STATE_IDLE &&
                    player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
                if (pos != lastPos || !wanted) { lastPos = pos; stillSince = now() }
                if (player.isPlaying) {
                    val since = playingSince ?: now().also { playingSince = it }
                    if (schedule.troubled && now() - since >= timing.healthyAfterMs) schedule.recovered()
                } else playingSince = null
                // A channel still starting (a cold ffmpeg after a restart) gets longer before its first picture.
                val limit = if (ticketPicture) timing.liveStallMs else timing.liveStartStallMs
                if (t.live && wanted && now() - stillSince >= limit) {
                    reconnect()
                    return@launch
                }
            }
        }
    }

    private fun now(): Long = android.os.SystemClock.elapsedRealtime()

    /** How far the loaded playlist reaches, in player time; null when the player doesn't know yet. */
    private fun playlistEndMs(): Long? = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }

    /**
     * The server lost the ticket: keep the last picture, say so, and ask for a
     * new ticket where the play was (a channel at its live edge) on
     * [RetuneSchedule]'s timing, until it plays or the schedule gives up.
     */
    private fun reconnect() {
        if (released || reconnectJob?.isActive == true) return
        val next = source ?: return
        val old = ticket
        val wasTitle = reportsPosition && !live
        if (old != null && !old.live) resumeAtMs = positionMs
        // A channel (or a from-the-start recording that fell back to live) retunes at its live edge.
        val request: Source = if (next is Source.Live && (old?.live == true || next.recordingRef == null)) next.copy(recordingRef = null) else next
        val at: Long? = if (request is Source.Live && request.recordingRef == null) null else resumeAtMs
        // A paused (or backgrounded) play stays paused on its new ticket. One lost during a seek's
        // held picture isn't paused: it goes on as the hold would have ended.
        val resume = if (hold.active) hold.resume else player.playWhenReady
        progressJob?.cancel()
        seekJob?.cancel()
        watchJob?.cancel()
        seekTarget = null
        endHold()
        reconnecting = true
        failed = false
        message = "Reconnecting…"
        // Stops loading from the dead ticket; the surface keeps its last frame.
        player.stop()
        if (old != null && !ticketStopped) {
            val at0 = resumeAtMs
            ownership.launch(scope, cleanup = true) { client.stop(old.id, if (wasTitle) at0 else null) }
        }
        ticketStopped = true
        reconnectJob = ownership.launch(scope) {
            while (isActive) {
                when (val plan = schedule.plan(now(), hadPicture)) {
                    RetuneSchedule.Plan.GiveUp -> {
                        fail("This stopped playing and didn't come back. Your server may be restarting.")
                        return@launch
                    }
                    is RetuneSchedule.Plan.After -> delay(plan.ms)
                }
                schedule.record(now())
                val t = try {
                    requestTicket(request, at) { isActive }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    if (stale(next)) return@launch
                    if (next is Source.Catchup && e is ClientError.Server && e.status == 409 && e.code == "not_aired") {
                        // Start over, resumed past what has aired (or the archive behind it): the channel.
                        goLive()
                        return@launch
                    }
                    if (Recovery.retryableRequest(e)) {
                        // A 429 or 503 says when to come back; a busy channel says why it's waiting.
                        if (ChannelBusy.applies(e, request is Source.Live && request.recordingRef == null)) message = ChannelBusy.MESSAGE
                        if (e is ClientError.Busy) delay(e.retryAfterSeconds.coerceIn(1, 30) * 1000)
                        continue
                    }
                    fail(e.message ?: "This didn't play.")
                    onError(e)
                    return@launch
                }
                if (!isActive || released || source !== next) {
                    withContext(NonCancellable) { client.stop(t.id) }
                    return@launch
                }
                load(t, at ?: 0, resume)
                message = "Reconnecting…"
                // "Reconnecting…" stays up until the new ticket plays (onPlaybackStateChanged).
                return@launch
            }
        }
    }

    /**
     * Acts on what a failure says about the ticket: a new ticket for one the
     * server lost (an older server's 404 only [LEGACY_RETICKETS] times a play),
     * the server's message for one it ended on purpose. False: not the ticket's
     * doing, the caller shows its own error.
     */
    private fun recover(v: Recovery.Verdict): Boolean = when (v) {
        Recovery.Verdict.Gone -> { reconnect(); true }
        Recovery.Verdict.Legacy -> {
            if (++legacyRetickets <= LEGACY_RETICKETS) reconnect()
            else stop("This play stopped on the server.")
            true
        }
        is Recovery.Verdict.Ended -> { stop(v.message); true }
        Recovery.Verdict.Maybe, Recovery.Verdict.Other -> false
    }

    /** The play is over for good, though its player may still hold some: say [text] and stop it. */
    private fun stop(text: String) {
        fail(text)
        reconnectJob?.cancel()
        player.stop()
    }

    /**
     * The play stopped and won't come back by itself: say [text], offer Try
     * again, keep where it was, and end its background work (a later progress
     * report mustn't reconnect over this).
     */
    private fun fail(text: String) {
        if (!reconnecting && !failed && ticket?.live == false) resumeAtMs = positionMs
        progressJob?.cancel()
        watchJob?.cancel()
        seekJob?.cancel()
        seekTarget = null
        endHold()
        reconnecting = false
        message = text
        loading = false
        failed = true
    }

    /** Try again after a play stopped: a new ticket where it got to. */
    fun retry() {
        val next = source ?: return
        val at = resumeAtMs
        // A film, a past program or a recording carries on from there; a channel starts at its live edge.
        when (next) {
            is Source.Title -> play(next.copy(startMs = at))
            is Source.Catchup -> play(next, at)
            is Source.Live -> play(next, if (next.recordingRef != null && ticket?.live == false) at else null)
        }
    }

    private fun setMedia(t: Ticket, localMs: Long, play: Boolean = true) {
        val item = MediaItem.Builder().setUri(client.url(t.url))
        // An HLS master lists downloaded subtitle files itself; a direct file has no manifest, so they go beside it.
        if (t.method == "direct") {
            val files = t.tracks?.subtitles.orEmpty().filter { it.external && it.delivery == "webvtt" && !it.url.isNullOrEmpty() }
            if (files.isNotEmpty()) item.setSubtitleConfigurations(files.map {
                MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(client.url(it.url!!)))
                    .setMimeType(MimeTypes.TEXT_VTT)
                    .setLanguage(it.language)
                    .setLabel(it.label.ifEmpty { null })
                    .setId("ext${it.index}")
                    .build()
            })
        }
        if (t.method != "direct") item.setMimeType(MimeTypes.APPLICATION_M3U8)
        // Live delay (Settings): Media3 holds the picture this far behind the live edge; unset, the stream's own.
        if (t.live) PlayerPrefs.targetOffsetMs(prefs.liveDelaySeconds)?.let {
            item.setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(it).build())
        }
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

    /** The profile's languages, once the screen has read them; null leaves the choice to the server and Media3. */
    var languages: LanguagePrefs? = null
        private set

    /**
     * Follows the profile's languages: audio in the first of them the video has, and subtitles as
     * [LanguagePrefs.textLanguagesFor] says once the audio's language is known ([applyTextLanguages]).
     * A track the viewer picked in the panel still wins.
     */
    fun setLanguages(prefs: LanguagePrefs?) {
        languages = prefs
        if (prefs == null) return
        val b = player.trackSelectionParameters.buildUpon()
        if (prefs.audio.isNotEmpty()) b.setPreferredAudioLanguages(*prefs.audio.toTypedArray())
        player.trackSelectionParameters = b.build()
        applyTextLanguages(tracks)
    }

    /**
     * Subtitles for the audio playing: the preferred text languages in order (Media3 takes the first the
     * video has), or none but forced ones. Decided again as tracks change, so a different audio track
     * can bring them on or off; parameters that wouldn't change aren't set again.
     */
    private fun applyTextLanguages(t: Tracks) {
        val p = languages ?: return
        if (p.mode == null) return
        val want = p.textLanguagesFor(selectedAudioLanguage(t))
        val cur = player.trackSelectionParameters
        val next = cur.buildUpon()
            .setPreferredTextLanguages(*want.orEmpty().toTypedArray())
            // Off: a track the stream marks as default doesn't come on by itself; forced ones still do.
            .setIgnoredTextSelectionFlags(if (want == null) C.SELECTION_FLAG_DEFAULT else 0)
            .build()
        if (next != cur) player.trackSelectionParameters = next
    }

    private fun selectedAudioLanguage(t: Tracks): String? = t.groups.asSequence().filter { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
        .flatMap { g -> (0 until g.length).asSequence().filter { g.isTrackSelected(it) }.map { g.getTrackFormat(it).language } }
        .firstOrNull()

    /** Night mode (Settings or the panel) on this player's audio session, as the setting is now. */
    fun applyNightMode() {
        if (released) return
        night.apply(prefs.nightMode, player.audioSessionId)
    }

    /**
     * Restart stream: a fresh ticket. A channel starts again at its live edge; a film, an episode, a
     * past program or a recording reopens where it is.
     */
    fun restartStream() {
        val next = source ?: return
        val at = positionMs
        when (next) {
            is Source.Title -> play(next.copy(startMs = at))
            is Source.Catchup -> play(next, at)
            is Source.Live -> if (next.recordingRef != null && ticket?.live == false) play(next, at) else play(next.copy(recordingRef = null))
        }
    }

    /** null: Reeltinee Preferred, the tracks the server chose from the account's languages. */
    fun selectTrack(type: Int, option: TrackOption?) {
        val p = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(type, false)
        if (option == null) p.clearOverridesOfType(type) else p.setOverrideForType(TrackSelectionOverride(option.group.mediaTrackGroup, option.index))
        player.trackSelectionParameters = p.build()
    }

    /** The item whose subtitle timing the panel changes: a film or episode, not live TV. */
    val timedRef: String? get() = (source as? Source.Title)?.ref

    /** Shifts text subtitles by [steps] tenths of a second (0 resets) for this title; main thread only. */
    fun nudgeSubtitles(steps: Int) {
        val ref = timedRef ?: return
        val next = if (steps == 0) 0 else SubtitleTiming.nudge(subtitleOffsetMs, steps)
        SubtitleTiming.set(ref, next, owner())
        applySubtitleOffset(next)
        // The text renderer has read ahead of the old offset; seeking in place makes it read again.
        if (ticket != null && !live && player.playbackState != Player.STATE_IDLE) player.seekTo(player.currentPosition)
    }

    private fun applySubtitleOffset(ms: Long) {
        renderers.offsetMs = ms
        subtitleOffsetMs = ms
    }

    /** Plays this title again from where it is, asking the server for [language]'s subtitles (after a download). */
    fun restartWithSubtitles(language: String) {
        val ref = timedRef ?: return
        // "Off" disabled text tracks; the downloaded subtitles are what the viewer just asked for.
        if (subtitlesOff) player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build()
        play(Source.Title(ref, positionMs, language, fromLink = (source as? Source.Title)?.fromLink == true))
    }

    fun turnSubtitlesOff() {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
    }

    /** The picture heights the stream offers, largest first. */
    /** The selected video track's color transfer in [t], null when none is selected or it isn't known. */
    private fun selectedVideoTransfer(t: Tracks): Int? = t.groups.asSequence().filter { it.type == C.TRACK_TYPE_VIDEO }
        .flatMap { g -> (0 until g.length).asSequence().filter { g.isTrackSelected(it) }.map { g.getTrackFormat(it) } }
        .firstNotNullOfOrNull { it.colorInfo?.colorTransfer?.takeIf { c -> c != androidx.media3.common.Format.NO_VALUE } }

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
        val channels = if (type == C.TRACK_TYPE_AUDIO && f.channelCount > 0) when (f.channelCount) { 1 -> "Mono"; 2 -> "Stereo"; 6 -> "5.1"; 8 -> "7.1"; else -> "${f.channelCount} ch" } else null
        // By language ("Spanish"), not a raw code; the stream's own label when it says more ("Commentary · English").
        return listOfNotNull(TrackNames.name(f.label, f.language), channels).joinToString(" · ").ifEmpty { "Track ${f.id ?: ""}".trim() }
    }

    fun togglePause() {
        if (hold.active) {
            // The player stays paused until the jump lands; this decides whether it plays on then.
            hold.toggle()
            playing = hold.shownPlaying(false)
            return
        }
        if (player.isPlaying) player.pause() else player.play()
    }

    /** A converted play's seek asks the server: a playing video pauses until it lands. */
    private fun beginHold() {
        seekWaiting = true
        if (hold.begin(player.playWhenReady)) player.pause()
        playing = hold.shownPlaying(false)
    }

    /** The jump landed: play on, unless the viewer had paused. */
    private fun landHold() {
        seekWaiting = false
        if (!hold.active) return
        val on = hold.land()
        if (on) player.play()
        playing = on
    }

    /** The seek ended some other way (a new ticket, a reconnect, a failure): no hold, no spinner. */
    private fun endHold() {
        seekWaiting = false
        if (!hold.active) return
        hold.drop()
        playing = player.isPlaying
    }

    private var noteJob: Job? = null

    /** A passing word over the picture, gone after [NOTE_MS] unless something else is said meanwhile. */
    private fun note(text: String) {
        message = text
        noteJob?.cancel()
        noteJob = scope.launch {
            delay(NOTE_MS)
            if (message == text && !failed && !reconnecting) message = null
        }
    }

    /** Moves by [deltaMs] from where a pending seek is going; presses in quick succession add up. Live moves within its window. */
    fun seekBy(deltaMs: Long) = if (live) liveSeekBy(deltaMs) else seekTo(positionMs + deltaMs)

    fun seekTo(targetMs: Long) {
        val t = ticket ?: return
        if (t.live || reconnecting || failed) return
        val edge = airedEdgeMs
        // Past what a started-over program has aired is the channel itself.
        if (edge != null && targetMs > edge) {
            seekJob?.cancel()
            seekTarget = null
            endHold()
            return goLive()
        }
        val dur = durationMs
        val cap = minOf(if (dur > 0) (dur - 1000).coerceAtLeast(0) else Long.MAX_VALUE,
            edge?.let { (it - START_OVER_EDGE_MS).coerceAtLeast(0) } ?: Long.MAX_VALUE)
        val target = targetMs.coerceIn(0, cap)
        seekTarget = target
        seekJob?.cancel()
        seekJob = scope.launch {
            delay(if (t.method == "direct") 300 else 700)
            if (t.method == "direct") {
                player.seekTo((target - offsetMs).coerceAtLeast(0))
            } else {
                // An HLS session moves on the server, which says where the player's time 0 now is.
                // The old place doesn't play on, with sound, meanwhile (SeekHold).
                beginHold()
                try {
                    val res = client.seek(t.id, target)
                    offsetMs = res.offsetMs
                    val local = (target - res.offsetMs).coerceAtLeast(0)
                    // Loaded paused while held; landHold plays it unless the viewer paused.
                    if (res.restarted) setMedia(t, local, play = !hold.active) else {
                        // The same run: the target may be past what the player's playlist holds yet
                        // (a jump there would clamp to its end). Wait for its end to pass the target,
                        // then jump; the paused player rereads it only every 4 s or so, so past
                        // REREAD_MS load the session again there, a fresh read (SeekReach).
                        val reread = now() + SeekReach.REREAD_MS
                        while (!SeekReach.reached(playlistEndMs(), local) && now() < reread) delay(250)
                        if (SeekReach.reached(playlistEndMs(), local)) player.seekTo(local) else setMedia(t, local, play = !hold.active)
                    }
                    landHold()
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    if (e is ClientError.Server && e.status == 409 && e.code == "not_aired") {
                        seekTarget = null
                        endHold()
                        goLive()
                        return@launch
                    }
                    // The ticket is gone, or the server with it: a new ticket at the target (seekTarget holds it).
                    val v = Recovery.of(e)
                    if (v != Recovery.Verdict.Other && recover(if (v == Recovery.Verdict.Maybe) Recovery.Verdict.Gone else v)) return@launch
                    seekTarget = null
                    val title = source as? Source.Title
                    if (title != null) {
                        play(title.copy(startMs = target))
                        return@launch
                    }
                    // Catch-up or a recording the server won't move: it plays on where it was (or
                    // stays paused, if the viewer paused), and says why, rather than holding for good.
                    if (failed) return@launch
                    landHold()
                    note(refusedSeekText(e))
                    return@launch
                }
            }
            seekTarget = null
        }
    }

    companion object {
        /** How long a passing word ([note]) stays over the picture. */
        const val NOTE_MS = 4_000L

        /** What a refused seek says: the server's reason when it gave one. */
        fun refusedSeekText(e: Throwable): String {
            val why = (e as? ClientError.Server)?.message?.trim()?.trimEnd('.')?.takeIf { it.isNotEmpty() }
            return if (why == null) "Couldn't jump there." else "Couldn't jump there: $why."
        }

        /** Within this of what has aired, a started-over program goes live. */
        const val START_OVER_EDGE_MS = 5_000L
        /** A started-over run that ended further than this before what has aired asks for the rest. */
        const val START_OVER_RUN_END_MS = 10_000L

        /** How many bytes the player buffers ahead: less on a low-memory device. */
        fun targetBufferBytes(lowRam: Boolean, memoryClassMb: Int): Int =
            if (lowRam || memoryClassMb <= 192) 32 * 1024 * 1024 else 64 * 1024 * 1024

        private fun targetBufferBytes(context: Context): Int {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
                ?: return targetBufferBytes(lowRam = true, memoryClassMb = 0)
            return targetBufferBytes(am.isLowRamDevice, am.memoryClass)
        }

        /** The server's live window when the stream doesn't say (REELTINEE_LIVE_WINDOW's default). */
        const val LIVE_WINDOW_MS = 3 * 60_000L
        const val SAVE_DATA_HEIGHT = 720
        const val SAVE_DATA_BITRATE = 3_000_000
        /** New tickets after an older server's bare 404 in one play (iOS allows 3; two devices replacing each other stop soon). */
        const val LEGACY_RETICKETS = 2
    }

    /**
     * The app went to the background (Home): end the ticket where the play got to and free the
     * decoders, rather than holding a paused stream on the server for hours. [unpark] asks for a
     * new ticket there: a film paused where it was, a channel at its live edge.
     */
    fun park() {
        if (released || parked) return
        val next = source ?: run {
            // Nothing asked for yet: still parked, so a play asked for in the background waits for the app.
            parked = true
            parkedAtMs = null
            return
        }
        val t = ticket
        val wasTitle = reportsPosition && !live
        val at = positionMs
        startJob?.cancel()
        progressJob?.cancel()
        seekJob?.cancel()
        reconnectJob?.cancel()
        watchJob?.cancel()
        seekTarget = null
        endHold()
        player.stop()
        if (t != null && !ticketStopped) ownership.launch(scope, cleanup = true) { client.stop(t.id, if (wasTitle) at else null) }
        ticketStopped = true
        // A failed play stays failed: Try again is still the viewer's.
        if (failed) return
        parked = true
        parkedAtMs = when {
            next is Source.Title -> if (t == null || reconnecting) resumeAtMs else at
            next is Source.Catchup -> if (t == null || reconnecting) resumeAtMs.takeIf { it > 0 } else at
            // A recording from its start: where it got to (its start if no ticket came yet); fallen back to live, the edge.
            next is Source.Live && next.recordingRef != null && t == null -> resumeAtMs
            next is Source.Live && next.recordingRef != null && t?.live == false -> if (reconnecting) resumeAtMs else at
            else -> null
        }
        if (t != null && !t.live) resumeAtMs = parkedAtMs ?: resumeAtMs
        reconnecting = false
        loading = true
    }

    /** The app is back in front after [park]: a new ticket where the play was. */
    fun unpark(resume: Boolean? = null) {
        if (released || !parked) return
        parked = false
        val next = source ?: return
        val at = parkedAtMs
        when (next) {
            // A film was paused when the viewer left; it waits for Play where it was.
            is Source.Title -> play(next.copy(startMs = at ?: next.startMs), paused = resume != true)
            is Source.Catchup -> play(next, at, paused = resume != true)
            is Source.Live -> if (next.recordingRef != null && at != null) play(next, at, paused = resume != true) else play(next.copy(recordingRef = null), paused = resume == false)
        }
    }

    fun release() {
        if (released) return
        released = true
        ownership.drop(this)
        onLiveEdge = {}
        NowPlaying.set(this, false)
        startJob?.cancel()
        progressJob?.cancel()
        seekJob?.cancel()
        reconnectJob?.cancel()
        watchJob?.cancel()
        val t = ticket
        val at = positionMs
        val wasTitle = reportsPosition && !live
        night.release()
        player.release()
        if (t != null && !ticketStopped) ownership.launch(scope, cleanup = true) { client.stop(t.id, if (wasTitle) at else null) }
    }
}
