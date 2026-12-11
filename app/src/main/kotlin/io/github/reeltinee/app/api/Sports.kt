package io.github.reeltinee.app.api

import kotlinx.serialization.Serializable

// The sports view (server 1.17.0, client-api.md "The sports view"): the games the guide shows
// on the viewer's own channels, with scores when the server's admin turned a source on.

/** GET /api/v1/sports. [scoresSource] is "" when scores are off; [sports] are the games' sports, in filter order. */
@Serializable
data class SportsView(
    val scoresSource: String = "",
    val scoresError: Boolean = false,
    val sports: List<String> = emptyList(),
    val games: List<SportsGame> = emptyList(),
    val incomplete: Boolean = false,
    /** Asked for with finals=1 (server 1.18.0): the games over in the last 24 hours, most recent first; null from an older server. */
    val finals: List<SportsGame>? = null,
)

/**
 * One game: [teams] away then home when [homeKnown]. [state] is "pre", "live" or "post". With a
 * scores source covering it, [scored] is true, [detail] is the source's status ("4:12 - 3rd",
 * "Final") and [event] names it for the quick stats. [channels] are best first.
 */
@Serializable
data class SportsGame(
    val id: String,
    val sport: String = "other",
    val league: String = "",
    val start: String = "",
    val stop: String = "",
    val state: String = "pre",
    val detail: String? = null,
    val clock: String? = null,
    val period: Int = 0,
    val homeKnown: Boolean = false,
    val teams: List<SportsTeam> = emptyList(),
    val scored: Boolean = false,
    val event: String? = null,
    val followed: Boolean = false,
    val channels: List<SportsChannel> = emptyList(),
) {
    val startAt by lazy(LazyThreadSafetyMode.PUBLICATION) { parseTime(start) ?: java.time.Instant.EPOCH }
    val live: Boolean get() = state == "live"
    val away: SportsTeam get() = teams.getOrElse(0) { SportsTeam("") }
    val home: SportsTeam get() = teams.getOrElse(1) { SportsTeam("") }
}

/** One side of a game; [score] is null when no source covers the game or it hasn't started. */
@Serializable
data class SportsTeam(
    val name: String,
    val short: String? = null,
    val abbr: String = "",
    val color: String? = null,
    val score: String? = null,
    val winner: Boolean = false,
    val followed: Boolean = false,
    /** The team's logo, an API path (GET /api/v1/sports/logos/…, server 1.18.0), when the scores source names one. */
    val logo: String? = null,
) {
    val shortName: String get() = short?.takeIf { it.isNotBlank() } ?: name
}

/** A channel of the viewer's showing a game, with the guide's program for it; [live]: on now. */
@Serializable
data class SportsChannel(
    val channel: LibraryItem,
    val title: String = "",
    val subtitle: String? = null,
    val start: String = "",
    val stop: String = "",
    val live: Boolean = false,
    /** The channel's archive holds the program from its start: a game that's over plays from there. */
    val catchup: Boolean? = null,
) {
    /** The game's airing, as the guide has it, for catch-up from its start. */
    fun programme(): Programme = Programme(start = start, stop = stop, title = title, subtitle = subtitle, catchup = catchup)
}

/** GET /api/v1/sports/stats: up to four quick stats, away then home. */
@Serializable
data class SportsStats(val event: String = "", val stats: List<SportsStat> = emptyList())

/** One quick stat; [awayShare] 0 to 1 is the away team's part of the bar. */
@Serializable
data class SportsStat(val label: String, val away: String = "", val home: String = "", val awayShare: Double = 0.5)

/** GET /api/v1/sports/teams: teams that can be followed, by sport and name. */
@Serializable
data class SportsTeamsList(val teams: List<SportsTeamEntry> = emptyList())

@Serializable
data class SportsTeamEntry(
    val name: String,
    val abbr: String = "",
    val color: String? = null,
    val sport: String = "other",
    val league: String? = null,
    val followed: Boolean = false,
    val logo: String? = null,
) {
    fun toFollowed() = FollowedTeam(name, abbr.ifBlank { null }, color?.ifBlank { null }, sport)
}

/** A followed team, as the `sports_teams` preference keeps it. */
@Serializable
data class FollowedTeam(val name: String, val abbr: String? = null, val color: String? = null, val sport: String? = null)
