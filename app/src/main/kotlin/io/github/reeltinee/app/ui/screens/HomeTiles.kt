package io.github.reeltinee.app.ui.screens

import androidx.compose.runtime.Immutable
import kotlin.math.abs

/** A null destination plays the featured channel. A missing channel always leaves a way to browse. */
internal fun liveTilePage(phone: Boolean, start: String?, hasChannel: Boolean, playKey: Boolean = false): String? = when {
    !phone && !playKey && start == LiveTvPrefs.CHANNELS -> LiveTvPrefs.CHANNELS
    hasChannel && (phone || playKey || start == LiveTvPrefs.LAST) -> null
    else -> LiveTvPrefs.GUIDE
}

/** The seven places on Home, in display order. */
enum class TileKind(val label: String) {
    Live("Live TV"),
    Continue("Continue watching"),
    Suggestions("Suggestions"),
    Movies("Movies"),
    Shows("Shows"),
    Saved("Saved"),
    Search("Search"),
}

/**
 * Which places exist for this profile right now. A place the person doesn't have gets no tile
 * and its neighbors take the room; Search always exists.
 */
@Immutable
data class TilePresence(
    val live: Boolean = true,
    val cont: Boolean = true,
    val suggestions: Boolean = true,
    val movies: Boolean = true,
    val shows: Boolean = true,
    val saved: Boolean = true,
) {
    fun has(kind: TileKind): Boolean = when (kind) {
        TileKind.Live -> live
        TileKind.Continue -> cont
        TileKind.Suggestions -> suggestions
        TileKind.Movies -> movies
        TileKind.Shows -> shows
        TileKind.Saved -> saved
        TileKind.Search -> true
    }

    val hasLibrary: Boolean get() = movies || shows || cont || suggestions

    companion object {
        /** Shown while Home is still loading so tiles appear in their colors before art fades in. */
        val Loading = TilePresence()
    }
}

/** A tile's rectangle in the 1920 by 1080 TV plan. */
@Immutable
data class TileRect(val x: Float, val y: Float, val w: Float, val h: Float) {
    val centerX: Float get() = x + w / 2f
    val centerY: Float get() = y + h / 2f
    val right: Float get() = x + w
    val bottom: Float get() = y + h
}

enum class MoveDirection { Left, Right, Up, Down }

/**
 * Computes tile placements on TV (1920x1080 plan) and Phone (portrait rows), plus search subtitle,
 * TalkBack descriptions, and deterministic D-pad spatial lookup across asymmetric tile rows.
 */
object HomeTileLayout {
    const val PLAN_W = 1920f
    const val PLAN_H = 1080f
    const val MARGIN = 72f
    const val GAP = 20f
    const val ROW1_Y = 118f
    const val ROW1_H = 548f
    const val ROW2_Y = 686f
    const val ROW2_H = 334f
    const val CONTENT_W = PLAN_W - MARGIN * 2f // 1776

    private const val LIVE_W = 968f
    private const val CONT_W = 384f
    private const val SUGG_W = 384f
    private const val MOVIES_W = 560f
    private const val SHOWS_W = 430f
    private const val SAVED_W = 400f
    private const val SEARCH_W = 326f

    /**
     * Exact TV tile rectangles in 1920x1080 plan coordinates, redistributing space when a place is
     * absent so there is never an empty hole or dead tile.
     */
    fun tvTiles(presence: TilePresence): Map<TileKind, TileRect> {
        val top = listOf(TileKind.Live, TileKind.Continue, TileKind.Suggestions).filter { presence.has(it) }
        val bottom = listOf(TileKind.Movies, TileKind.Shows, TileKind.Saved, TileKind.Search).filter { presence.has(it) }
        val out = LinkedHashMap<TileKind, TileRect>()

        if (top.isEmpty()) {
            // Neither live TV nor Continue/Suggestions: bottom row fills the full tile area height.
            placeRow(out, bottom, y = ROW1_Y, h = ROW1_H + GAP + ROW2_H, weights = ::bottomWeight)
            return out
        }

        // Top row rules:
        // - Live + Continue + Suggestions: 968, 384, 384
        // - Live + Suggestions (no Continue): Live 968, Suggestions 788 (both columns)
        // - Live + Continue (no Suggestions): Live 968, Continue 788
        // - Live only (no library): Live 1776 (fills the top)
        // - Continue + Suggestions (no Live): equal halves (878, 878)
        // - Single tile in top row: 1776
        when (top) {
            listOf(TileKind.Live, TileKind.Continue, TileKind.Suggestions) -> {
                out[TileKind.Live] = TileRect(MARGIN, ROW1_Y, LIVE_W, ROW1_H)
                out[TileKind.Continue] = TileRect(MARGIN + LIVE_W + GAP, ROW1_Y, CONT_W, ROW1_H)
                out[TileKind.Suggestions] = TileRect(MARGIN + LIVE_W + GAP + CONT_W + GAP, ROW1_Y, SUGG_W, ROW1_H)
            }
            listOf(TileKind.Live, TileKind.Suggestions) -> {
                val rest = CONTENT_W - LIVE_W - GAP
                out[TileKind.Live] = TileRect(MARGIN, ROW1_Y, LIVE_W, ROW1_H)
                out[TileKind.Suggestions] = TileRect(MARGIN + LIVE_W + GAP, ROW1_Y, rest, ROW1_H)
            }
            listOf(TileKind.Live, TileKind.Continue) -> {
                val rest = CONTENT_W - LIVE_W - GAP
                out[TileKind.Live] = TileRect(MARGIN, ROW1_Y, LIVE_W, ROW1_H)
                out[TileKind.Continue] = TileRect(MARGIN + LIVE_W + GAP, ROW1_Y, rest, ROW1_H)
            }
            listOf(TileKind.Continue, TileKind.Suggestions) -> {
                val half = (CONTENT_W - GAP) / 2f
                out[TileKind.Continue] = TileRect(MARGIN, ROW1_Y, half, ROW1_H)
                out[TileKind.Suggestions] = TileRect(MARGIN + half + GAP, ROW1_Y, half, ROW1_H)
            }
            else -> {
                out[top.first()] = TileRect(MARGIN, ROW1_Y, CONTENT_W, ROW1_H)
            }
        }

        // Bottom row: proportional share of base widths (exact spec widths when all 4 are present).
        placeRow(out, bottom, y = ROW2_Y, h = ROW2_H, weights = ::bottomWeight)
        return out
    }

    private fun bottomWeight(kind: TileKind): Float = when (kind) {
        TileKind.Movies -> MOVIES_W
        TileKind.Shows -> SHOWS_W
        TileKind.Saved -> SAVED_W
        TileKind.Search -> SEARCH_W
        else -> 400f
    }

    private fun placeRow(
        out: MutableMap<TileKind, TileRect>,
        kinds: List<TileKind>,
        y: Float,
        h: Float,
        weights: (TileKind) -> Float,
    ) {
        if (kinds.isEmpty()) return
        val avail = CONTENT_W - GAP * (kinds.size - 1)
        val total = kinds.sumOf { weights(it).toDouble() }.toFloat().coerceAtLeast(1f)
        var x = MARGIN
        kinds.forEachIndexed { i, kind ->
            val w = if (i == kinds.lastIndex) (MARGIN + CONTENT_W - x) else avail * (weights(kind) / total)
            out[kind] = TileRect(x, y, w, h)
            x += w + GAP
        }
    }

    /** One row of tiles on a phone: each tile and its horizontal weight, plus the row's height weight. */
    @Immutable
    data class PhoneRow(val tiles: List<Pair<TileKind, Float>>, val heightWeight: Float)

    /**
     * Phone tile rows: Live TV full width on top, then three pairs (Continue+Suggestions 50/50,
     * Movies+Shows 56/44, Saved+Search 56/44). A missing neighbor lets the remaining tile fill the
     * row; a completely empty row is omitted so the remaining rows share the full screen.
     */
    fun phoneRows(presence: TilePresence): List<PhoneRow> {
        val rows = mutableListOf<PhoneRow>()
        if (presence.live) {
            rows += PhoneRow(listOf(TileKind.Live to 1f), 0.29f)
        }
        pairRow(presence, TileKind.Continue to 0.50f, TileKind.Suggestions to 0.50f, 0.24f)?.let { rows += it }
        pairRow(presence, TileKind.Movies to 0.56f, TileKind.Shows to 0.44f, 0.24f)?.let { rows += it }
        pairRow(presence, TileKind.Saved to 0.56f, TileKind.Search to 0.44f, 0.23f)?.let { rows += it }
        return rows
    }

    private fun pairRow(
        presence: TilePresence,
        left: Pair<TileKind, Float>,
        right: Pair<TileKind, Float>,
        heightWeight: Float,
    ): PhoneRow? {
        val items = listOf(left, right).filter { presence.has(it.first) }
        if (items.isEmpty()) return null
        if (items.size == 1) return PhoneRow(listOf(items[0].first to 1f), heightWeight)
        return PhoneRow(items, heightWeight)
    }

    /** Subtitle shown on the Search tile, matching what the profile actually has. */
    fun searchSubtitle(hasLive: Boolean, hasLibrary: Boolean): String = when {
        hasLive && hasLibrary -> "Movies, shows and channels"
        hasLibrary -> "Movies and shows"
        hasLive -> "Channels"
        else -> "Titles and channels"
    }

    /** Count line for Movies or Shows tiles ("1 movie", "8 movies", "4 shows"). */
    fun countLine(count: Int?, singular: String, plural: String, more: Boolean = false): String? {
        if (count == null || count <= 0 || more) return null
        return "$count ${if (count == 1) singular else plural}"
    }

    /** TalkBack / VoiceOver label naming the tile together with what is inside it. */
    fun tileDescription(
        kind: TileKind,
        channelName: String? = null,
        programTitle: String? = null,
        continueTitle: String? = null,
        readyUnseen: Int = 0,
        countLabel: String? = null,
        searchLine: String? = null,
        failed: Boolean = false,
    ): String {
        if (failed && kind != TileKind.Search) return "${kind.label}, couldn't load, press to try again"
        return when (kind) {
            TileKind.Live -> listOfNotNull(kind.label, channelName?.takeIf { it.isNotBlank() }, programTitle?.takeIf { it.isNotBlank() })
                .joinToString(", ")
            TileKind.Continue -> listOfNotNull(kind.label, continueTitle?.takeIf { it.isNotBlank() })
                .joinToString(", ")
            TileKind.Suggestions -> if (readyUnseen > 0) "${kind.label}, $readyUnseen new for you" else kind.label
            TileKind.Movies, TileKind.Shows -> listOfNotNull(kind.label, countLabel).joinToString(", ")
            TileKind.Saved -> kind.label
            TileKind.Search -> listOfNotNull(kind.label, searchLine).joinToString(", ")
        }
    }

    /**
     * Resolves which focus target should receive TV focus on Home: keeps [requested] if it is a
     * currently rendered tile or "settings", otherwise falls back to [firstTile] so focus is never
     * sent to an unattached requester when a tile disappears.
     */
    fun resolveFocusTarget(requested: Any?, available: Set<TileKind>, firstTile: TileKind): Any = when (requested) {
        is TileKind -> if (requested in available) requested else firstTile
        "settings" -> "settings"
        else -> firstTile
    }

    /**
     * Deterministic 2D D-pad navigation between TV tiles. Returns null when moving up from the top
     * row (letting focus move into the header bar) or when at an outer edge.
     */
    fun nearestTile(rects: Map<TileKind, TileRect>, from: TileKind, direction: MoveDirection): TileKind? {
        val a = rects[from] ?: return null
        val sameRow = { r: TileRect -> abs(r.y - a.y) < 5f }
        val horizontal = direction == MoveDirection.Left || direction == MoveDirection.Right
        var best: TileKind? = null
        var bestScore = Float.MAX_VALUE
        for ((kind, r) in rects) {
            if (kind == from) continue
            if (horizontal != sameRow(r)) continue
            val delta = when (direction) {
                MoveDirection.Left -> a.centerX - r.centerX
                MoveDirection.Right -> r.centerX - a.centerX
                MoveDirection.Up -> a.centerY - r.centerY
                MoveDirection.Down -> r.centerY - a.centerY
            }
            if (delta <= 1f) continue
            val score = if (horizontal) {
                delta
            } else {
                // Prefer the tile horizontally closest to the current tile's center.
                val clampedX = a.centerX.coerceIn(r.x, r.right)
                abs(a.centerX - clampedX) + abs(a.centerX - r.centerX) * 0.01f
            }
            if (score < bestScore) {
                bestScore = score
                best = kind
            }
        }
        return best
    }
}
