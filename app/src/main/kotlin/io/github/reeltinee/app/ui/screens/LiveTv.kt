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
import io.github.reeltinee.app.api.ItemPage
import io.github.reeltinee.app.api.Programme
import io.github.reeltinee.app.playback.PlayerController
import io.github.reeltinee.app.playback.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import io.github.reeltinee.app.ui.Format
import java.time.Duration
import java.time.Instant

/** What Select on the Live TV tile opens on this TV. */
@Stable
class LiveTvPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)

    // The old preference only chose focus in the hold menu.
    var start by mutableStateOf(prefs.getString("live_open", null)?.takeIf { it in STARTS } ?: GUIDE)
        private set

    fun chooseStart(value: String) {
        if (value !in STARTS) return
        start = value
        prefs.edit().putString("live_open", value).apply()
    }

    companion object {
        const val CHANNELS = "Channels"
        const val GUIDE = "Guide"
        const val LAST = "Last channel"
        val STARTS = listOf(GUIDE, CHANNELS, LAST)
    }
}

/** An immutable handoff, including the exact guide query the cursor belongs to.
 * No screen scopes or running jobs travel with the small player. */
data class ChannelLineup(
    val rows: List<GuideRow>,
    val category: String? = null,
    val cursor: String? = null,
    val from: Instant? = null,
    val to: Instant? = null,
) {
    fun channels(now: Instant = Instant.now()) = rows.map { row ->
        row.channel.copy(now = LiveTv.on(row, now) ?: row.channel.now)
    }

    fun visible(hidden: Set<String>) =
        if (hidden.isEmpty()) this else copy(rows = rows.filterNot { it.channel.ref in hidden })

    companion object {
        fun fixed(channels: List<Channel>) = ChannelLineup(channels.map { GuideRow(it, emptyList()) })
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
    private val loadFavorites: (suspend (String?) -> ItemPage)? = null,
    private val rowOrder: () -> List<String> = { HomeRowOrder.DEFAULT },
) {
    var categories by mutableStateOf<List<Category>>(emptyList())
        private set
    /** Starred channels, in the server's order. */
    var favorites by mutableStateOf<List<String>>(emptyList())
        private set
    var savedChannels by mutableStateOf<List<Channel>?>(null)
        private set
    var savedFailed by mutableStateOf(false)
        private set
    private var savedJob: Job? = null
    private var completeFavorites by mutableStateOf<Set<String>?>(null)

    fun isSaved(ref: String, sample: List<String>): Boolean =
        completeFavorites?.contains(ref) ?: (ref in favorites || ref in sample)

    /** Publish a successful edit immediately, even if the following refresh fails. */
    fun saved(channel: Channel, on: Boolean) {
        savedJob?.cancel()
        fun updated(list: List<Channel>) = if (on) listOf(channel) + list.filterNot { it.ref == channel.ref }
            else list.filterNot { it.ref == channel.ref }
        savedChannels = savedChannels?.let(::updated)
        favorites = if (on) (listOf(channel.ref) + favorites).distinct() else favorites - channel.ref
        completeFavorites = completeFavorites?.let { if (on) it + channel.ref else it - channel.ref }
    }

    /** Saved and the player share the full channel list, independent of the Home sample. */
    fun refreshFavorites() {
        val load = loadFavorites ?: return
        savedJob?.cancel()
        savedJob = scope.launch {
            savedFailed = false
            try {
                var latest = emptyList<Channel>()
                channelPages({ cursor ->
                    val page = load(cursor)
                    page.items.filter { it.isChannel }.map { it.asChannel() } to page.next
                }) { channels ->
                    latest = channels
                    if (channels.size < (savedChannels?.size ?: 0)) return@channelPages
                    savedChannels = channels
                    favorites = channels.map { it.ref }
                }
                savedChannels = latest
                favorites = latest.map { it.ref }
                completeFavorites = favorites.toSet()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                savedFailed = true
                onError(e)
            }
            if (category == FAVORITES) reload()
        }
    }

    /** Channels played lately, newest first (the server's recent_channels row). */
    var recent by mutableStateOf<List<String>>(emptyList())
        private set
    var yours by mutableStateOf<List<String>>(emptyList())
        private set
    var order by mutableStateOf(HomeRowOrder.DEFAULT)
        private set
    private var home: HomeRows? = null

    fun updateOrder(shown: List<String>) {
        order = shown
        yours = HomeModel.yourChannelRefs(home, HomeModel.channelsTaken(home, shown))
        if (category != null && category in PERSONAL && entries.none { it.id == category }) choose(null)
    }

    internal val entries by androidx.compose.runtime.derivedStateOf {
        categoryEntries(categories, favorites.size, recent.size, yours.size, order)
    }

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

    private var next by mutableStateOf<String?>(null)
    private var loadedFrom: Instant? = null
    val hasMore get() = next != null
    /** Where the shown rows' guide window ends: past it, they no longer know what's on. */
    private var until: Instant? = null
    private var loadJob: Job? = null
    private var refreshJob: Job? = null
    private var moreJob: Job? = null
    private var started = false
    var loadFailed by mutableStateOf(false)
        private set

    /** Browsing from a player must not change the list or focus behind it. */
    fun browser(scope: CoroutineScope, source: ChannelLineup? = null) =
        LiveTv(scope, loadCategories, loadHome, loadGuide, onError, loadFavorites, rowOrder).also { copy ->
            if (source != null) {
                copy.category = source.category
                copy.rows = source.rows
                copy.next = source.cursor
                copy.loadedFrom = source.from
                copy.until = source.to
            }
        }

    fun snapshot() = ChannelLineup(rows.orEmpty(), category, next, loadedFrom, until)

    /** The client's first read already filters every request. Subsequent changes
     * also invalidate cached lists and in-flight pages from the old visibility. */
    private var visibility: Set<String>? = null

    fun updateVisibility(hidden: Set<String>) {
        val before = visibility
        visibility = hidden
        if (before == hidden || (before == null && hidden.isEmpty())) return
        savedChannels = savedChannels?.filterNot { it.ref in hidden }
        favorites = favorites.filterNot { it in hidden }
        completeFavorites = completeFavorites?.minus(hidden)
        recent = recent.filterNot { it in hidden }
        home = home?.let { old -> HomeRows(old.rows.map { row ->
            row.copy(items = row.items.filterNot { it.isChannel && it.ref in hidden })
        }) }
        updateOrder(order)
        if (started) {
            loadJob?.cancel()
            moreJob?.cancel()
            next = null
            rows = rows?.filterNot { it.channel.ref in hidden }
            refresh()
        } else if (before != null) refreshFavorites()
    }

    /** The lists, then the first category's channels: once, as the screen first shows. */
    fun start() {
        if (started && !loadFailed) return
        started = true
        refresh(reloadRows = true)
    }

    /** Update channels: the lists and the shown channels again. */
    fun refresh(reloadRows: Boolean = true) {
        refreshFavorites()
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
                if (savedChannels == null) favorites = channelRefs(home, "favorites")
                recent = channelRefs(home, "recent_channels")
                this@LiveTv.home = home
                updateOrder(rowOrder())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
            }
            // A hidden or vanished category falls back to Favorites' neighbor, All channels.
            val c = category
            val vanished = c != null && c !in PERSONAL && categories.none { it.id == c }
            if (vanished) category = null
            // Rows of a category that's gone would stay on screen under All channels: reload them.
            if (reloadRows || vanished) reload()
        }
    }

    fun choose(id: String?) {
        if (id == category && rows != null && !loadFailed) return
        category = id
        reload()
    }

    /** The shown category's channels from the start: a page, or every favorite (or recent) one. */
    fun reload() {
        loadJob?.cancel()
        moreJob?.cancel()
        moreJob = null
        loadFailed = false
        rows = null
        message = null
        next = null
        loadedFrom = null
        until = null
        val c = category
        val targets = when (c) {
            FAVORITES -> favorites
            RECENT -> recent
            YOURS -> yours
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
                loadedFrom = from
                until = to
                if (rows.isNullOrEmpty()) message = emptyText(c)
                loads++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
                loadFailed = true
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
        if (loadFailed) {
            reload()
            return
        }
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
            YOURS -> yours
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
                    val seen = mutableSetOf<String>()
                    do {
                        val page = loadGuide(from, to, c, cursor)
                        got += page.channels
                        cursor = page.next?.ifEmpty { null }
                        check(cursor == null || seen.add(cursor))
                    } while (cursor != null && got.size < shown)
                    if (category != c) return@launch
                    rows = got.distinctBy { it.channel.ref }
                    next = cursor
                }
                loadedFrom = from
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
        val from = loadedFrom ?: return
        val to = until ?: return
        moreJob = scope.launch {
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

    /** A previous-channel key on the first row needs the actual last page, not
     * the bottom of the loaded window. Fetch only when crossing a page boundary. */
    suspend fun acrossBoundary(ref: String, step: Int): Channel? {
        loadJob?.join()
        val seen = mutableSetOf<String>()
        while (true) {
            val cursor = next ?: break
            val shown = rows.orEmpty()
            val index = shown.indexOfFirst { it.channel.ref == ref }
            if (index >= 0 && index + step in shown.indices) break
            if (!seen.add(cursor)) return null
            loadMore()
            moreJob?.join()
        }
        return adjacent(lineup(), ref, step)
    }

    private suspend fun collect(targets: List<String>, from: Instant, to: Instant): List<GuideRow> =
        GuidePaging.personal(targets) { cursor -> loadGuide(from, to, null, cursor) }

    /** The channels in the shown order, each with what's on now: the player's lineup. */
    fun lineup(now: Instant = Instant.now()): List<Channel> = rows.orEmpty().map { it.channel.copy(now = on(it, now)) }

    companion object {
        fun needsGuide(channels: List<Channel>, ref: String?) =
            channels.size < 2 || channels.none { it.ref == ref }

        fun adjacent(channels: List<Channel>, ref: String, step: Int): Channel? {
            if (channels.isEmpty()) return null
            val index = channels.indexOfFirst { it.ref == ref }
            return when {
                index >= 0 -> channels[(index + step).mod(channels.size)]
                step > 0 -> channels.first()
                else -> channels.last()
            }
        }

        const val FAVORITES = "reeltinee:favorites"
        const val RECENT = "reeltinee:recent"
        const val YOURS = "reeltinee:yours"
        private val PERSONAL = setOf(FAVORITES, RECENT, YOURS)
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
            FAVORITES -> "No saved channels yet. Play a channel and choose Save."
            RECENT -> "Channels you watch show up here."
            else -> "No channels here."
        }

        /** "37 min left", "1 h 8 min left". */
        fun minutesLeft(p: Programme, now: Instant): String {
            val left = Duration.between(now, p.stopAt)
            if (left.isNegative || left.isZero) return "Ended"
            return "${Format.remaining(left.toMillis().coerceAtLeast(1))} left"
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
 * as it is (no second decoder, no restart). Back restores focus with playback stopped.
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

    // After playback stops, a pending dwell, restored focus or lifecycle wake must
    // not acquire another tuner until the viewer moves to a different channel or selects one.
    private var left = false
    private var moving = false

    /** The player is shared across visits, but Leave only silences the current Channels screen. */
    fun enterChannels() {
        left = false
        moving = false
    }

    fun leave() {
        moving = false
        left = true
        release()
    }

    fun navigating() {
        if (left && !expanded) moving = true
    }

    fun focused(ref: String) {
        if (moving && ref != last && !expanded) left = false
        moving = false
    }

    fun tune(c: Channel, selected: Boolean = false) {
        if (!foreground || expanded || (left && !selected)) return
        left = false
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
