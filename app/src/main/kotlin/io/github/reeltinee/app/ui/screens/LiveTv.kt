package io.github.reeltinee.app.ui.screens

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.reeltinee.app.api.Category
import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.GuidePage
import io.github.reeltinee.app.api.GuideRow
import io.github.reeltinee.app.api.HomeRows
import io.github.reeltinee.app.api.Programme
import io.github.reeltinee.app.playback.PlayerController
import io.github.reeltinee.app.playback.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

/**
 * Live TV's choices kept on this device (Settings › Live TV): where the tab opens, and whether
 * Up and Down change channel in the fullscreen player instead of Down opening the switcher.
 */
@Stable
class LiveTvPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)

    /** "Channels" (the three panes) or "Guide". */
    var start by mutableStateOf(prefs.getString("live_start", null)?.takeIf { it in STARTS } ?: CHANNELS)
        private set

    var surfing by mutableStateOf(prefs.getBoolean("live_surfing", false))
        private set

    fun chooseStart(value: String) {
        if (value !in STARTS) return
        start = value
        prefs.edit().putString("live_start", value).apply()
    }

    fun chooseSurfing(on: Boolean) {
        surfing = on
        prefs.edit().putBoolean("live_surfing", on).apply()
    }

    companion object {
        const val CHANNELS = "Channels"
        const val GUIDE = "Guide"
        val STARTS = listOf(CHANNELS, GUIDE)
    }
}

/**
 * The channels screen's lists (Fjord parity, section A): the person's categories with
 * Favorites and Recently watched before them, and the chosen one's channels with what's on.
 * Kept for the sign-in, so the fullscreen player's switcher shows the same rows and categories.
 * [scope] runs on the main thread.
 */
@Stable
class LiveTv(
    private val scope: CoroutineScope,
    private val loadCategories: suspend () -> List<Category>,
    private val loadHome: suspend () -> HomeRows,
    private val loadGuide: suspend (from: Instant, to: Instant, category: String?, cursor: String?) -> GuidePage,
    private val onError: (Throwable) -> Unit = {},
) {
    var categories by mutableStateOf<List<Category>>(emptyList())
        private set
    /** Starred channels, in the server's order. */
    var favorites by mutableStateOf<List<String>>(emptyList())
        private set
    /** Channels played lately, newest first (the server's recent_channels row). */
    var recent by mutableStateOf<List<String>>(emptyList())
        private set
    /** The category shown: [FAVORITES], [RECENT], a category's id, or null for All channels. */
    var category by mutableStateOf<String?>(null)
        private set
    /** The shown category's channels; null while they load. */
    var rows by mutableStateOf<List<GuideRow>?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    /** Bumped each time a category's first rows come, for focus to go to the first channel. */
    var loads by mutableStateOf(0)
        private set

    private var next: String? = null
    /** Where the shown rows' guide window ends: past it, they no longer know what's on. */
    private var until: Instant? = null
    private var loadJob: Job? = null
    private var refreshJob: Job? = null
    private var moreJob: Job? = null
    private var started = false

    /** The lists, then the first category's channels: once, as the screen first shows. */
    fun start() {
        if (started) return
        started = true
        refresh(reloadRows = true)
    }

    /** Update channels: the lists and the shown channels again. */
    fun refresh(reloadRows: Boolean = true) {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            try {
                categories = loadCategories()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
            }
            try {
                val home = loadHome()
                favorites = channelRefs(home, "favorites")
                recent = channelRefs(home, "recent_channels")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
            }
            // A hidden or vanished category falls back to Favorites' neighbor, All channels.
            val c = category
            val vanished = c != null && c != FAVORITES && c != RECENT && categories.none { it.id == c }
            if (vanished) category = null
            // Rows of a category that's gone would stay on screen under All channels: reload them.
            if (reloadRows || vanished) reload()
        }
    }

    fun choose(id: String?) {
        if (id == category && rows != null) return
        category = id
        reload()
    }

    /** The shown category's channels from the start: a page, or every favorite (or recent) one. */
    fun reload() {
        loadJob?.cancel()
        moreJob?.cancel()
        moreJob = null
        rows = null
        message = null
        next = null
        until = null
        val c = category
        val targets = when (c) {
            FAVORITES -> favorites
            RECENT -> recent
            else -> null
        }
        loadJob = scope.launch {
            val (from, to) = window(Instant.now())
            try {
                if (targets != null) {
                    rows = if (targets.isEmpty()) emptyList() else collect(targets, from, to)
                } else {
                    val page = loadGuide(from, to, c, null)
                    rows = page.channels
                    next = page.next?.ifEmpty { null }
                }
                until = to
                if (rows.isNullOrEmpty()) message = emptyText(c)
                loads++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
                message = e.message ?: "Couldn't load the channels."
                rows = emptyList()
            }
        }
    }

    /**
     * The shown rows again, quietly, when their guide window is about to run out (or has, after a
     * night in the background): what's on, time left and progress would go blank otherwise. The
     * rows stay on screen until the new ones come, as many as were shown, and focus stays put.
     */
    fun freshen(now: Instant = Instant.now()) {
        val end = until ?: return
        if (now.isBefore(end.minus(FRESHEN_AHEAD))) return
        if (loadJob?.isActive == true || refreshJob?.isActive == true) return
        moreJob?.cancel()
        moreJob = null
        val c = category
        val shown = rows?.size ?: 0
        val targets = when (c) {
            FAVORITES -> favorites
            RECENT -> recent
            else -> null
        }
        loadJob = scope.launch {
            val (from, to) = window(now)
            try {
                if (targets != null) {
                    rows = if (targets.isEmpty()) emptyList() else collect(targets, from, to)
                } else {
                    // The pages that were shown, so a list scrolled far down doesn't shrink under focus.
                    val got = ArrayList<GuideRow>()
                    var cursor: String? = null
                    var pages = 0
                    do {
                        val page = loadGuide(from, to, c, cursor)
                        got += page.channels
                        cursor = page.next?.ifEmpty { null }
                        pages++
                    } while (cursor != null && got.size < shown && pages < MAX_PAGES)
                    if (category != c) return@launch
                    rows = got.distinctBy { it.channel.ref }
                    next = cursor
                }
                until = to
                message = if (rows.isNullOrEmpty()) emptyText(c) else null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The old rows stay; the next tick tries again.
                onError(e)
            }
        }
    }

    /** The next page, as the list nears its end. */
    fun loadMore() {
        val cursor = next ?: return
        if (moreJob?.isActive == true || loadJob?.isActive == true) return
        val c = category
        moreJob = scope.launch {
            val (from, to) = window(Instant.now())
            try {
                val page = loadGuide(from, to, c, cursor)
                if (category != c) return@launch
                rows = (rows.orEmpty() + page.channels).distinctBy { it.channel.ref }
                next = page.next?.ifEmpty { null }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
            }
        }
    }

    /** Pages of All channels until every one of [targets] has come (or the pages end), in [targets]' order. */
    private suspend fun collect(targets: List<String>, from: Instant, to: Instant): List<GuideRow> {
        val want = targets.toSet()
        val found = HashMap<String, GuideRow>()
        var cursor: String? = null
        var pages = 0
        do {
            val page = loadGuide(from, to, null, cursor)
            for (r in page.channels) if (r.channel.ref in want) found[r.channel.ref] = r
            cursor = page.next?.ifEmpty { null }
            pages++
        } while (cursor != null && found.size < want.size && pages < MAX_PAGES)
        return targets.distinct().mapNotNull { found[it] }
    }

    /** The channels in the shown order, each with what's on now: the player's lineup. */
    fun lineup(now: Instant = Instant.now()): List<Channel> = rows.orEmpty().map { it.channel.copy(now = on(it, now)) }

    companion object {
        const val FAVORITES = "reeltinee:favorites"
        const val RECENT = "reeltinee:recent"
        private const val MAX_PAGES = 20
        /** How long before the guide window ends the rows are fetched again. */
        val FRESHEN_AHEAD: Duration = Duration.ofHours(1)

        /** From the half hour now is in to four hours on: what's on, and what's next. */
        fun window(now: Instant): Pair<Instant, Instant> = floorHalfHour(now) to now.plus(Duration.ofHours(4))

        fun channelRefs(home: HomeRows, row: String): List<String> =
            home.rows.firstOrNull { it.id == row }?.items.orEmpty().filter { it.isChannel }.map { it.ref }.distinct()

        /** What's on [row]'s channel at [now], if the guide knows. */
        fun on(row: GuideRow, now: Instant): Programme? = row.programmes.firstOrNull { it.onAt(now) }

        /** What comes after the program on now. */
        fun upNext(row: GuideRow, now: Instant): Programme? = row.programmes.firstOrNull { it.startAt.isAfter(now) }

        fun emptyText(category: String?): String = when (category) {
            FAVORITES -> "No favorite channels yet. Hold Select on a channel to add it."
            RECENT -> "Channels you watch show up here."
            else -> "No channels here."
        }

        /** "37 min left", "1 h 8 min left". */
        fun minutesLeft(p: Programme, now: Instant): String {
            val m = Duration.between(now, p.stopAt).toMinutes().coerceAtLeast(0)
            return if (m >= 60) "${m / 60} h ${m % 60} min left" else "$m min left"
        }

        /** How far through [p] [now] is, 0 to 1. */
        fun progress(p: Programme, now: Instant): Float {
            val total = Duration.between(p.startAt, p.stopAt).toMillis().toFloat()
            if (total <= 0f) return 0f
            return (Duration.between(p.startAt, now).toMillis() / total).coerceIn(0f, 1f)
        }
    }
}

/**
 * The channels screen's live preview: one player, which Select hands to the fullscreen player
 * as it is (no second decoder, no restart) and gets back on Back, still playing.
 */
@Stable
class LivePreview(private val make: () -> PlayerController) {
    var controller by mutableStateOf<PlayerController?>(null)
        private set
    /** The channel playing; the fullscreen player's switcher changes it. */
    var channel by mutableStateOf<Channel?>(null)
    /** True while the fullscreen player has the player. */
    var expanded by mutableStateOf(false)
    /** The channel last played, kept through [release]: Live TV puts focus back on it. */
    var last: String? = null
    /**
     * False while the app is in the background: a tune that was waiting for focus to rest lands
     * then and must not start a stream behind the launcher.
     */
    var foreground = true
        private set

    /** The app went to the background: stop, and refuse tunes until [resume]. */
    fun background() {
        foreground = false
        stop()
    }

    fun resume() {
        foreground = true
    }

    fun tune(c: Channel) {
        if (!foreground) return
        val p = controller ?: make().also { controller = it }
        if (channel?.ref == c.ref) return
        channel = c
        last = c.ref
        p.play(Source.Live(c))
    }

    /** Stops the preview and frees its decoder, unless the fullscreen player has it. */
    fun stop() {
        if (expanded) return
        release()
    }

    fun release() {
        controller?.release()
        controller = null
        channel = null
        expanded = false
    }
}

val LocalLiveTv = staticCompositionLocalOf<LiveTv?> { null }
val LocalLivePreview = staticCompositionLocalOf<LivePreview?> { null }
val LocalLiveTvPrefs = staticCompositionLocalOf<LiveTvPrefs?> { null }
