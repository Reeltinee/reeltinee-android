package io.github.reeltinee.app.ui.screens

import io.github.reeltinee.app.api.FollowedTeam
import io.github.reeltinee.app.api.SportsChannel
import io.github.reeltinee.app.api.SportsGame
import io.github.reeltinee.app.api.SportsTeam
import io.github.reeltinee.app.api.SportsView
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * The sports view's logic, apart from drawing (server 1.17.0, client-api.md "The sports view"):
 * filters, badge colors, the Later today labels, and what Hide scores leaves out.
 */
object SportsModel {
    /** The sports in the server's filter order, with their chip labels. */
    val SPORTS: List<String> = listOf("football", "basketball", "hockey", "baseball", "soccer", "other")

    fun sportLabel(sport: String): String = when (sport) {
        "football" -> "Football"
        "basketball" -> "Basketball"
        "hockey" -> "Hockey"
        "baseball" -> "Baseball"
        "soccer" -> "Soccer"
        else -> "Other"
    }

    /** A filter chip: live now (every sport), the followed teams' games, or one sport. */
    sealed interface Filter {
        data object LiveNow : Filter
        data object MyTeams : Filter
        data class Sport(val sport: String) : Filter
    }

    /** The chips, in order: Live now, My teams, then one per sport the server listed (known ones, in its order). */
    fun filters(view: SportsView?): List<Filter> =
        listOf(Filter.LiveNow, Filter.MyTeams) + view?.sports.orEmpty().distinct().filter { it in SPORTS }.map { Filter.Sport(it) }

    fun filterLabel(f: Filter): String = when (f) {
        Filter.LiveNow -> "Live now"
        Filter.MyTeams -> "★ My teams"
        is Filter.Sport -> sportLabel(f.sport)
    }

    fun matches(g: SportsGame, f: Filter): Boolean = when (f) {
        Filter.LiveNow -> true
        Filter.MyTeams -> g.followed || g.teams.any { it.followed }
        is Filter.Sport -> g.sport == f.sport
    }

    /** The games live now, under [f]. */
    fun live(view: SportsView?, f: Filter): List<SportsGame> = view?.games.orEmpty().filter { it.live && matches(it, f) }

    /** The games still to come (Later today and tomorrow's), under [f], soonest first. */
    fun later(view: SportsView?, f: Filter): List<SportsGame> =
        view?.games.orEmpty().filter { it.state == "pre" && matches(it, f) }.sortedBy { it.startAt }

    /** The games over (Finals) under [f], most recent first as the server sends them; none from a server before 1.18.0. */
    fun finals(view: SportsView?, f: Filter): List<SportsGame> = view?.finals.orEmpty().filter { matches(it, f) }

    /** The channels a game that's over plays on from its start: those whose archive holds it. */
    fun replayable(g: SportsGame): List<SportsChannel> = g.channels.filter { it.catchup == true }

    /** A final's channel line: where it plays from the start, or that none of the person's channels kept it. */
    fun replayLine(g: SportsGame): String =
        replayable(g).firstOrNull()?.let { "From the start on ${it.channel.title}" } ?: "No replay on your channels"

    /**
     * A final's status: the source's result ("Final/OT") when scores show, else when it started, so
     * the day shows and nothing gives the result away: "Ended · 19:30", "Ended · Tue 19:30".
     */
    fun finalStatus(g: SportsGame, shown: Boolean, now: Instant, zone: ZoneId, is24: Boolean, locale: Locale = Locale.getDefault()): String =
        g.detail?.takeIf { shown && g.scored && it.isNotBlank() } ?: "Ended · ${laterLabel(g.startAt, now, zone, is24, locale)}"

    // Team logos (server 1.18.0)

    /** The sizes the server scales a logo to. */
    val LOGO_SIZES = intArrayOf(64, 128, 256)

    /** The server's logo size for a badge [px] pixels across: the smallest that covers it. */
    fun logoPixels(px: Int): Int = LOGO_SIZES.firstOrNull { it >= px } ?: LOGO_SIZES.last()

    /** A team's logo path at the size for a badge [px] pixels across; null when the team has none. */
    fun logoPath(logo: String?, px: Int): String? {
        if (logo.isNullOrBlank()) return null
        return logo + (if ('?' in logo) "&" else "?") + "size=" + logoPixels(px)
    }

    /** Every logo path [games] draw at the badge sizes [px], once each: what the screen prefetches. */
    fun logoPaths(games: List<SportsGame>, px: List<Int>): List<String> =
        games.asSequence().flatMap { it.teams.asSequence() }.mapNotNull { it.logo }.distinct()
            .flatMap { l -> px.asSequence().mapNotNull { logoPath(l, it) } }.distinct().toList()

    /** The size a logo path asks for ("…?size=128"), which is the size it's decoded at. */
    fun logoSize(path: String): Int = path.substringAfterLast("size=").toIntOrNull() ?: LOGO_SIZES[1]

    /** Badge sizes in dp, as the screens draw them: the panel, a card, a phone card, a later card, the teams list. */
    val BADGE_DP = listOf(56, 30, 26, 20, 32)

    /** "Live now · 4 games on your channels". */
    fun liveHeading(count: Int): String = "Live now · $count ${if (count == 1) "game" else "games"} on your channels"

    // Badges

    /** A team's badge color as 0xAARRGGBB: its own "#rrggbb" when the server knows it, else one picked stably from its name. */
    fun badgeColor(team: SportsTeam): Long = badgeColor(team.name, team.color)

    fun badgeColor(name: String, color: String?): Long = parseHex(color) ?: nameColor(name)

    /** "#rrggbb" (or "rrggbb") as an opaque 0xAARRGGBB; null for anything else. */
    fun parseHex(color: String?): Long? {
        val s = color?.trim()?.removePrefix("#") ?: return null
        if (s.length != 6) return null
        val v = s.toLongOrNull(16) ?: return null
        return 0xFF000000L or v
    }

    /** Muted, readable badge grounds (cream text sits on each), picked by the name's hash. */
    private val NAME_COLORS = longArrayOf(
        0xFF2E6F8EL, 0xFFC0573EL, 0xFF6A4C93L, 0xFF5B6770L, 0xFF3F7D4EL, 0xFFB8862BL,
        0xFF8E3B4FL, 0xFF35508FL, 0xFF2F7F7AL, 0xFF9A5B2EL,
    )

    /** The same name always gets the same color, on every device (a simple hash, not String.hashCode's platform quirks). */
    fun nameColor(name: String): Long {
        var h = 0L
        for (c in name.trim().lowercase()) h = (h * 31 + c.code) and 0x7FFFFFFF
        return NAME_COLORS[(h % NAME_COLORS.size).toInt()]
    }

    /** A badge's letters: the server's abbr, else the name's initials (at most three). */
    fun abbr(name: String, abbr: String?): String {
        abbr?.trim()?.takeIf { it.isNotEmpty() }?.let { return it.take(4).uppercase() }
        val words = name.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        return when {
            words.size >= 2 -> words.take(3).joinToString("") { it.take(1) }.uppercase()
            words.size == 1 -> words[0].take(3).uppercase()
            else -> "?"
        }
    }

    // Times

    /** A start time in the device's 12 or 24 hour clock: "19:30" or "7:30 PM". */
    fun time(t: Instant, zone: ZoneId, is24: Boolean, locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a", locale).format(t.atZone(zone))

    /** A later game's time: "21:00" today, "Tomorrow 13:00", else "Sat 13:00". */
    fun laterLabel(start: Instant, now: Instant, zone: ZoneId, is24: Boolean, locale: Locale = Locale.getDefault()): String {
        val day = start.atZone(zone).toLocalDate()
        val today = now.atZone(zone).toLocalDate()
        val t = time(start, zone, is24, locale)
        return when (day) {
            today -> t
            today.plusDays(1) -> "Tomorrow $t"
            else -> "${day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)} $t"
        }
    }

    // Hide scores

    /** Whether [g]'s score, stats and result-giving detail show: scores aren't hidden, or this game was revealed. */
    fun scoresShown(g: SportsGame, hide: Boolean, revealed: Set<String>): Boolean = !hide || g.id in revealed

    /** Whether [g] has a score at all (a scores source covers it). */
    fun hasScore(g: SportsGame): Boolean = g.scored && g.teams.any { !it.score.isNullOrBlank() }

    /** A side's score to draw, or null (none, or hidden). */
    fun score(g: SportsGame, team: SportsTeam, shown: Boolean): String? = if (shown && g.scored) team.score?.takeIf { it.isNotBlank() } else null

    /** The live clock alone ("3rd · 4:12"), nothing that gives the result away. */
    fun clockOnly(g: SportsGame): String? {
        val parts = listOfNotNull(g.period.takeIf { it > 0 }?.let(::ordinal), g.clock?.takeIf { it.isNotBlank() })
        return parts.joinToString(" · ").ifEmpty { null }
    }

    /** What a live scored game's header says beside LIVE: the source's detail, or with scores hidden the clock alone. */
    fun status(g: SportsGame, shown: Boolean): String? = if (shown) g.detail?.takeIf { it.isNotBlank() } ?: clockOnly(g) else clockOnly(g)

    fun ordinal(n: Int): String {
        val suffix = if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
        return "$n$suffix"
    }

    /** The reveals while the screen is up: [id] added (a long press), never saved. */
    fun reveal(revealed: Set<String>, id: String): Set<String> = revealed + id

    /** A guide-only game's header: "Started 19:30 · from the guide". */
    fun guideHeader(g: SportsGame, zone: ZoneId, is24: Boolean): String = "Started ${time(g.startAt, zone, is24)} · from the guide"

    /** The note for a game without a score, only when the server has a scores source that doesn't cover it. */
    fun noScoreNote(view: SportsView?, g: SportsGame): String? =
        if (!g.scored && !view?.scoresSource.isNullOrEmpty()) "No score: no data source covers this league" else null

    /** The panel's footnote; the stats half only when the server has a scores source. */
    fun footnote(view: SportsView?): String =
        if (view?.scoresSource.isNullOrEmpty()) "Channels matched from your guide"
        else "Channels matched from your guide · stats from the server's sports data source"

    /** Whether to ask for quick stats: an event, a scores source, and scores showing. */
    fun wantsStats(g: SportsGame?, shown: Boolean): Boolean = g != null && shown && g.scored && !g.event.isNullOrEmpty() && g.state != "pre"

    // Refresh

    /** Every 30 s while games are live, else every 2 minutes; sooner while the guide is still loading. */
    fun refreshMs(view: SportsView?): Long = when {
        view == null -> 120_000L
        view.incomplete -> 15_000L
        view.games.any { it.live } -> 30_000L
        else -> 120_000L
    }

    // Following

    private fun key(name: String) = name.trim().lowercase()

    fun isFollowed(followed: List<FollowedTeam>, name: String): Boolean = followed.any { key(it.name) == key(name) }

    /** [followed] with [team] added, or taken out when it's there. */
    fun toggle(followed: List<FollowedTeam>, team: FollowedTeam): List<FollowedTeam> =
        if (isFollowed(followed, team.name)) followed.filterNot { key(it.name) == key(team.name) } else followed + team

    /** [view] with each team's and game's followed mark as [followed] says, so a change shows before the next load. */
    fun withFollowed(view: SportsView, followed: List<FollowedTeam>): SportsView {
        fun mark(g: SportsGame): SportsGame {
            val teams = g.teams.map { it.copy(followed = isFollowed(followed, it.name)) }
            return g.copy(teams = teams, followed = teams.any { it.followed })
        }
        return view.copy(games = view.games.map(::mark), finals = view.finals?.map(::mark))
    }
}
