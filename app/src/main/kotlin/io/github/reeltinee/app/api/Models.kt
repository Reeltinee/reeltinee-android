package io.github.reeltinee.app.api

import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime

// The JSON Reeltinee's server speaks (the server repository's server/docs/client-api.md).
// Only the fields the app uses; the server adds fields freely. Times stay strings as
// the server wrote them, so they go back exactly (catch-up, recordings) and parse on use.


/** How long a program has to have aired before Start over is offered (the server's archive lag and a minute). */
val START_OVER_MIN_AIRED: Duration = Duration.ofSeconds(150)

@Serializable
data class ApiErrorBody(val error: Detail) {
    @Serializable
    data class Detail(val code: String, val message: String)
}

@Serializable
data class ServerInfo(
    val name: String,
    val version: String,
    val apiVersion: String,
    val signIn: List<String>? = null,
    /** Optional features this server has switched on (server/docs/profiles.md); absent on older servers. */
    val capabilities: List<String>? = null,
) {
    /** Household profiles (the Netflix model): one sign-in per household, switched with `POST /profiles/switch`. */
    val hasProfiles: Boolean get() = capabilities?.contains(CAPABILITY_PROFILES) == true

    /** Search finds spoken lines (GET /api/v1/search/dialogue) while the server has it on. */
    val hasDialogueSearch: Boolean get() = capabilities?.contains(CAPABILITY_DIALOGUE_SEARCH) == true

    companion object {
        const val CAPABILITY_PROFILES = "profiles"
        const val CAPABILITY_DIALOGUE_SEARCH = "dialogue_search"
    }
}

@Serializable
data class PairStart(val code: String, val deviceSecret: String, val expiresIn: Int, val interval: Int)

@Serializable
data class PairDevice(val deviceName: String, val deviceKind: String, val expiresIn: Int)

@Serializable
data class PairPoll(
    val status: String? = null,
    val interval: Int? = null,
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val expiresIn: Int? = null,
    val user: Me? = null,
)

@Serializable
data class Tokens(val accessToken: String, val refreshToken: String, val expiresIn: Int, val user: Me? = null)

@Serializable
data class Me(
    val id: String,
    val username: String,
    val displayName: String? = null,
    /** A kids account: never asked for a PIN, and can't set one. */
    val kids: Boolean = false,
    /** Whether the person has a PIN; absent (false) on servers before PINs. */
    val pinSet: Boolean = false,
    /** The server's admin. */
    val isAdmin: Boolean = false,
    /**
     * The person's media server library: "connected" or "not_connected" (live TV only, until the
     * admin links their account); absent when the server has no per-person library.
     */
    val library: String? = null,
    /** Nothing watched yet: Home offers the first run. Absent (false) on older servers. */
    val newMember: Boolean = false,
    /** With profiles on (server/docs/profiles.md): the session's household, active profile and what it may do. */
    val household: Household? = null,
    val profile: HouseholdProfile? = null,
    val permissions: Permissions? = null,
    /** A paired device's grant: "household" or "kids". */
    val grant: String? = null,
    val kidsPinExempt: Boolean = false,
) {
    val shownName: String get() = displayName?.takeIf { it.isNotBlank() } ?: username
}

@Serializable
data class Household(val id: String, val name: String = "")

/** A profile of the household (server/docs/profiles.md, "The profile object"). */
@Serializable
data class HouseholdProfile(
    val id: String,
    val name: String,
    /** "grown_up" or "kids". */
    val kind: String,
    /** A preset id, or null for initials. */
    val avatar: String? = null,
    val color: String? = null,
    val pinSet: Boolean = false,
    val kidsLimits: KidsLimits? = null,
    val createdAt: String? = null,
) {
    val kids: Boolean get() = kind == KIDS

    companion object {
        const val KIDS = "kids"
        const val GROWN_UP = "grown_up"
    }
}

@Serializable
data class KidsLimits(val maxAge: Int = 0, val allowUnrated: Boolean = false, val liveCategories: List<String> = emptyList())

@Serializable
data class Permissions(
    val manageProfiles: Boolean = false,
    val record: Boolean = false,
    val keep: Boolean = false,
    val reportProblems: Boolean = false,
    val admin: Boolean = false,
)

/** GET /api/v1/profiles: the household's profiles this device may switch to, oldest first. */
@Serializable
data class ProfileList(
    val household: Household? = null,
    val profiles: List<HouseholdProfile> = emptyList(),
    val activeProfileId: String? = null,
    val grant: String? = null,
    val kidsPinExempt: Boolean = false,
)

/** An RFC 3339 time as Go writes it: fractional seconds only when there are any, "Z" or an offset. */
fun parseTime(text: String?): Instant? =
    text?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }

@Serializable
data class Programme(
    val start: String,
    val stop: String,
    val title: String,
    val subtitle: String? = null,
    val description: String? = null,
    val catchup: Boolean? = null,
    /** On now, and the channel's archive holds it from its start: Start over (server 1.16.0). */
    val startOver: Boolean? = null,
    val image: String? = null,
    val backdrop: String? = null,
    /** The recording of this airing the member sees, if any (state "series": a rule will record it). */
    val recording: ProgrammeRecording? = null,
) {
    // Parsed once: guide rows read these many times a frame. Delegated, so not serialized.
    val startAt: Instant by lazy(LazyThreadSafetyMode.PUBLICATION) { parseTime(start) ?: Instant.EPOCH }
    val stopAt: Instant by lazy(LazyThreadSafetyMode.PUBLICATION) { parseTime(stop) ?: Instant.EPOCH }

    /** Over, and in the channel's archive: it plays from its start. */
    fun replayable(now: Instant): Boolean = catchup == true && !stopAt.isAfter(now)
    fun onAt(now: Instant): Boolean = !startAt.isAfter(now) && stopAt.isAfter(now)

    /** On now, in the archive, and aired long enough (START_OVER_MIN_AIRED) to start over. */
    fun canStartOver(now: Instant): Boolean =
        startOver == true && onAt(now) && !now.isBefore(startAt.plus(START_OVER_MIN_AIRED))
}

@Serializable
data class Channel(
    val ref: String,
    val kind: String = "channel",
    val title: String,
    val number: Double? = null,
    val image: String? = null,
    val now: Programme? = null,
) {
    val numberText: String? get() = number?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }
}

@Serializable
data class GuidePage(
    val from: String,
    val to: String,
    val channels: List<GuideRow>,
    val next: String? = null,
    val incomplete: Boolean? = null,
)

@Serializable
data class GuideRow(val channel: Channel, val programmes: List<Programme>, val recordable: Boolean? = null)

/**
 * A category from GET /api/v1/categories. [hidden] comes only with `all=true` (server 1.17.1, the
 * guide categories editor): whether the person hid it from their guide. [source] names where it
 * comes from, to tell two categories of the same name apart.
 */
@Serializable
data class Category(
    val id: String,
    val name: String,
    val hidden: Boolean? = null,
    val source: CategorySource? = null,
    /** How many channels it holds, from a server that counts them. */
    val items: Int? = null,
)

@Serializable
data class CategorySource(val name: String? = null)

@Serializable
data class CategoryList(val categories: List<Category>)

@Serializable
data class NowNext(
    val channel: Channel,
    val now: Programme? = null,
    val next: Programme? = null,
    val incomplete: Boolean? = null,
)

@Serializable
data class LocalTrailer(val ref: String, val title: String? = null)

@Serializable
data class KeepState(val state: String, val release: String? = null)

@Serializable
data class Ratings(val imdb: Double? = null, val tmdb: Double? = null, val rtCritic: Int? = null, val rtAudience: Int? = null)

/**
 * One entry of a home row, a page or a search: a film, series, season, episode,
 * recording or (in the home's channel rows) a channel.
 */
@Serializable
data class LibraryItem(
    val ref: String,
    val kind: String,
    val title: String,
    val year: Int? = null,
    val number: Double? = null,
    val image: String? = null,
    /** The server's one rating, 0 to 10 (Start a series shows it); absent when unknown. */
    val rating: Double? = null,
    val ratings: Ratings? = null,
    val genres: List<String>? = null,
    val parent: String? = null,
    val positionMs: Long? = null,
    val durationMs: Long? = null,
    val owned: Boolean? = null,
    val released: String? = null,
    val series: String? = null,
    val seriesTitle: String? = null,
    val season: Double? = null,
    val now: Programme? = null,
    val owner: DvrOwner? = null,
    val mine: Boolean? = null,
    /** Set only on a Ready for you item: which notice it is and why it's there. */
    val ready: ReadyNote? = null,
    /**
     * A title the server's library streams rather than holds (a STRM file, such as the
     * Discover catalog's films and shows): the poster says STREAM, and it takes a few
     * seconds longer to start.
     */
    val streams: Boolean? = null,
) {
    val watched: Float?
        get() {
            val p = positionMs ?: return null
            val d = durationMs ?: return null
            if (d <= 0 || p <= 0) return null
            return (p.toFloat() / d).coerceAtMost(1f)
        }
    val playable: Boolean get() = kind == "movie" || kind == "episode" || kind == "recording"
    val isChannel: Boolean get() = kind == "channel"
    fun asChannel() = Channel(ref = ref, title = title, number = number, image = image, now = now)
}

@Serializable
data class ItemDetail(
    val ref: String,
    val kind: String,
    val title: String,
    val year: Int? = null,
    val number: Double? = null,
    val image: String? = null,
    val backdrop: String? = null,
    val ratings: Ratings? = null,
    val genres: List<String>? = null,
    val parent: String? = null,
    val overview: String? = null,
    val directors: List<String>? = null,
    val cast: List<String>? = null,
    /**
     * The cast and directors with their roles and photos; [cast] and [directors]
     * name them for an older server. [shownPeople] reads both.
     */
    val people: List<CastPerson>? = null,
    /** The title's logo art (transparent), shown as the title page's title; absent when the source has none. */
    val logo: String? = null,
    /** An episode's season number, where the source says. */
    val season: Double? = null,
    val runtimeSeconds: Long? = null,
    /** As [LibraryItem.streams]: the detail says it may take a few seconds to start. */
    val streams: Boolean? = null,
    val resumeSeconds: Long? = null,
    val played: Boolean? = null,
    val favorite: Boolean? = null,
    val released: String? = null,
    val reportIssue: Boolean = false,
    val keep: Boolean = false,
    val trailer: String? = null,
    val localTrailers: List<LocalTrailer>? = null,
    val owner: DvrOwner? = null,
    val mine: Boolean? = null,
    /** Server 1.11.0: the title's source can search subtitle providers. */
    val subtitleSearch: Boolean = false,
)

/**
 * The people a title page shows: the directors, then the cast, with photos when the server
 * sends [ItemDetail.people], else by name alone (an older server).
 */
val ItemDetail.shownPeople: List<CastPerson>
    get() {
        val list = people?.takeIf { it.isNotEmpty() }
            ?: (directors.orEmpty().map { CastPerson(it, kind = "director") } + cast.orEmpty().map { CastPerson(it, kind = "actor") })
        val named = list.filter { it.name.isNotBlank() }
        return named.filter { it.isDirector } + named.filter { !it.isDirector }
    }

/** Someone in a title: an actor and the role they play, or a director, and their photo (a server path) when the source has one. */
@Serializable
data class CastPerson(val name: String, val role: String? = null, val kind: String? = null, val image: String? = null) {
    val isDirector: Boolean get() = kind == "director"

    /** Under the name: "Director", or the role played (empty when unknown). */
    val caption: String get() = if (isDirector) "Director" else role.orEmpty()

    /** Up to two initials, for a round placeholder without a photo. */
    val initials: String get() = name.split(' ').filter { it.isNotBlank() }.take(2).map { it.first().uppercaseChar() }.joinToString("")
}

@Serializable
data class ItemPage(val items: List<LibraryItem>, val next: String? = null, val incomplete: Boolean? = null)

/** A search's films and shows; [incomplete] while a source is still searching (server 1.3.0). */
data class SearchResult(val items: List<LibraryItem>, val incomplete: Boolean = false)

/**
 * A spoken line found by GET /api/v1/search/dialogue: the film or episode it is in ([item]; an
 * episode has its series' title, season and number), when it is spoken, the line itself and the
 * lines around it. [phrase]: the line has the words as typed, in that order.
 */
@Serializable
data class DialogueHit(
    val item: LibraryItem,
    val startMs: Long,
    val endMs: Long,
    val line: String,
    val before: String? = null,
    val after: String? = null,
    val phrase: Boolean = false,
) {
    /** Where Play from here starts: a little before the line, never before the start. */
    val playFromMs: Long get() = (startMs - LEAD_IN_MS).coerceAtLeast(0)

    companion object {
        /** How long before the line Play from here starts, so the line isn't cut into. */
        const val LEAD_IN_MS = 2_000L
    }
}

@Serializable
data class DialogueHits(val hits: List<DialogueHit> = emptyList())

/** POST /api/v1/playback/prepare's answer: whether the play was warmed, and how it would play. */
@Serializable
data class PrepareResult(val prepared: Boolean = false, val method: String? = null)

@Serializable
data class HomeRow(
    val id: String,
    val title: String = "",
    val items: List<LibraryItem> = emptyList(),
    val because: LibraryItem? = null,
)

@Serializable
data class HomeRows(val rows: List<HomeRow>)

/**
 * What makes a home item a Ready for you item: the notice's [id] (to dismiss it), its [kind]
 * (requested, recording or episode) and [body], the line saying why ("Your recording finished").
 */
@Serializable
data class ReadyNote(val id: String = "", val kind: String = "", val body: String = "")

/** One notice of GET /api/v1/me/notifications: something the person waited for is ready. */
@Serializable
data class Notice(
    val id: String = "",
    val kind: String = "",
    val title: String = "",
    val body: String = "",
    val ref: String? = null,
    val createdAt: String? = null,
    val seen: Boolean = false,
)

/** GET /api/v1/me/notifications: how many notices are new, the notices, and whether push is on (iPhone only). */
@Serializable
data class Notices(val unseen: Int = 0, val items: List<Notice> = emptyList(), val push: Boolean = false)

/** One of the person's own Home rows: its stable id and whether they hid it (server 1.11.0). */
@Serializable
data class HomeRowPref(val id: String, val hidden: Boolean = false)

/** One of the person's guide categories: its category id and whether they hid it (server 1.17.1). */
@Serializable
data class GuideCategoryPref(val id: String, val hidden: Boolean = false)

/**
 * GET /api/v1/me/preferences, only what the app uses. [homeRows] is null from a server before 1.11.0.
 * [autoSkipIntros] is "default", "on" or "off", null from a server before 1.16.0 (no auto-skip there);
 * [autoSkipIntrosDefault] is the server's own setting, which "default" follows. [guideCategories] is
 * null from a server before 1.17.1 (a newer one sends a list, empty until the person edits it), which
 * is how the app knows whether to offer the guide categories editor.
 * The sports choices are the same on every device (server 1.17.0).
 */
@Serializable
data class Preferences(
    val homeRows: List<HomeRowPref>? = null,
    val subtitleLanguage: String = "",
    /** "on", "off" or (a newer server) "auto": whether subtitles start on, in [subtitleLanguage]. */
    val subtitles: String? = null,
    /** The first preferred audio language; a mirror of [audioLanguages]' first on a newer server. */
    val audioLanguage: String = "",
    /** Up to four audio languages in order; null from an older server, which keeps only [audioLanguage]. */
    val audioLanguages: List<String>? = null,
    /** Up to four subtitle languages in order; null from an older server, which keeps only [subtitleLanguage]. */
    val subtitleLanguages: List<String>? = null,
    /** The first run was finished or skipped, on any device. */
    val firstRunDone: Boolean = false,
    val autoSkipIntros: String? = null,
    val autoSkipIntrosDefault: Boolean? = null,
    val guideCategories: List<GuideCategoryPref>? = null,
    val sportsTeams: List<FollowedTeam>? = null,
    val sportsHideScores: Boolean = false,
    /** "12", "24", or "" for the device setting. Absent on older servers. */
    val clock: String? = null,
    val hiddenChannels: List<String> = emptyList(),
)

@Serializable
data class LandingGenre(val name: String, val count: Int? = null, val image: String? = null)

@Serializable
data class LandingDecade(val decade: Int)

@Serializable
data class LibraryLanding(
    val genres: List<LandingGenre>? = null,
    val favoritesCount: Int? = null,
    /**
     * The Library's Stream now shelves (server 1.9.0): Top rated to stream, one per
     * Discover source, then by genre; absent when the viewer sees nothing streamed.
     */
    val streamNow: List<HomeRow>? = null,
    /** Upcoming titles yet to be released (coming_soon), absent when none. */
    val comingSoon: HomeRow? = null,
    /** The library's collections (box sets, franchises; Jellyfin and Emby), absent from a server without them. */
    val collections: List<LibraryCollection>? = null,
    val decades: List<LandingDecade>? = null,
)

/** A collection as the landing lists it: its own poster, else its first titles' posters. */
@Serializable
data class LibraryCollection(
    val ref: String,
    val name: String,
    val count: Int? = null,
    val image: String? = null,
    val images: List<String>? = null,
) {
    /** The picture its card draws: its own poster, else its first title's. */
    val poster: String? get() = image?.takeIf { it.isNotBlank() } ?: images?.firstOrNull { it.isNotBlank() }
}

/** GET /api/v1/collections/{ref}: the collection's titles, with the hero band's art and story (server 1.18.0). */
@Serializable
data class CollectionDetail(
    val ref: String,
    val name: String,
    val count: Int? = null,
    val image: String? = null,
    val backdrop: String? = null,
    val overview: String? = null,
    val items: List<LibraryItem> = emptyList(),
)

@Serializable
data class NextEpisode(val item: LibraryItem? = null)

/** What a device says it can play (server/internal/playback/profile.go). */
@Serializable
data class DeviceProfile(
    val name: String,
    val containers: List<String>,
    val video: List<VideoSupport>,
    val audio: List<AudioSupport>,
    val hls: Boolean = true,
    val fmp4: Boolean = true,
    val maxHeight: Int? = null,
) {
    @Serializable
    data class VideoSupport(val codec: String, val maxBitDepth: Int? = null, val hdr: List<String>? = null)

    @Serializable
    data class AudioSupport(val codec: String, val maxChannels: Int? = null)
}

/** [startOver]: the program is still on, played from its start as it airs; left out once it has ended. */
@Serializable
data class CatchupRequest(val start: String, val stop: String, val startOver: Boolean? = null) {
    companion object {
        fun of(p: Programme, now: Instant = Instant.now()) =
            CatchupRequest(p.start, p.stop, startOver = if (p.startOver == true && p.stopAt.isAfter(now)) true else null)
    }
}

/**
 * Which app asks for a ticket and its version: the server logs both and counts plays by app,
 * never with the person. MainActivity sets [name] from the form factor at start.
 */
object PlayClient {
    @Volatile var name: String = "android-tv"
    val version: String = io.github.reeltinee.app.BuildConfig.VERSION_NAME
}

@Serializable
data class PlayRequest(
    val item: String,
    val profile: DeviceProfile,
    val client: String = PlayClient.name,
    val appVersion: String = PlayClient.version,
    val raw: Boolean? = null,
    val startMs: Long? = null,
    val startDurationMs: Long? = null,
    val catchup: CatchupRequest? = null,
    val trailer: Boolean? = null,
    /** An ISO 639-2 code the server prefers a version and subtitle track in (server 1.1x). */
    val subtitleLanguage: String? = null,
)

@Serializable
data class Segment(
    val type: String,
    val startMs: Long,
    val endMs: Long,
    /**
     * The community skip-time database the marker came from ("IntroDB", "SkipDB"), when the
     * source had none; absent for the source's own markers. Such a marker is never auto-skipped.
     */
    val credit: String? = null,
    /** The attribution that database's license (ODbL) asks for. */
    val creditText: String? = null,
) {
    /** The line beside the Skip button for a community marker: "Skip times from IntroDB". */
    val creditCaption: String?
        get() = credit?.trim()?.takeIf { it.isNotEmpty() }?.let { "Skip times from $it" }

    val skipLabel: String
        get() = when (type) {
            "intro" -> "Skip intro"
            "recap" -> "Skip recap"
            "preview" -> "Skip preview"
            else -> "Skip"
        }

    /** What the notice says after the player skipped this by itself. */
    val skippedLabel: String
        get() = when (type) {
            "intro" -> "Skipped intro"
            "recap" -> "Skipped recap"
            "preview" -> "Skipped preview"
            else -> "Skipped"
        }
}

@Serializable
data class Ticket(
    val id: String,
    val method: String,
    val url: String,
    val live: Boolean,
    val startOffsetMs: Long? = null,
    val durationMs: Long? = null,
    val startMs: Long? = null,
    val segments: List<Segment>? = null,
    /**
     * The kinds of [segments] the player skips by itself for this viewer ("intro" with their
     * auto-skip setting on; never on a series' first episode), when playback enters one, not when
     * the viewer seeks into it (server 1.16.0; see AutoSkip).
     */
    val autoSkip: List<String>? = null,
    val tracks: TicketTracks? = null,
    /** The seek bar's preview thumbnails, when the server has them for this item. */
    val trickplay: Trickplay? = null,
    /**
     * A catch-up ticket for the program on now (Start over): [durationMs] is the whole program,
     * [airedMs] how much of it had aired at the answer, counted on with the device's clock.
     */
    val startOver: Boolean? = null,
    val airedMs: Long? = null,
)

/**
 * Preview thumbnails for scrubbing: one picture every [intervalMs], [width] by [height] pixels,
 * laid row by row on [sheets] sheets of [tileWidth] by [tileHeight] pictures.
 */
@Serializable
data class Trickplay(
    val width: Int,
    val height: Int,
    val tileWidth: Int,
    val tileHeight: Int,
    val count: Int,
    val intervalMs: Long,
    val sheets: Int,
)

@Serializable
data class TicketTracks(val subtitles: List<SubtitleTrack>? = null)

/** A subtitle track of a ticket; [external] ones are files kept beside the video, always WebVTT. */
@Serializable
data class SubtitleTrack(
    val index: Int,
    val language: String? = null,
    val label: String = "",
    val delivery: String = "",
    val url: String? = null,
    val external: Boolean = false,
)

/** One subtitle a server's provider offers (GET /items/{ref}/subtitles/search). */
@Serializable
data class SubtitleResult(
    val id: String,
    val name: String,
    val provider: String? = null,
    val format: String? = null,
    val downloads: Int = 0,
    val hashMatch: Boolean = false,
)

@Serializable
data class SubtitleResults(val subtitles: List<SubtitleResult> = emptyList())

@Serializable
data class SeekRequest(val positionMs: Long)

@Serializable
data class SeekResult(val offsetMs: Long, val restarted: Boolean)

@Serializable
data class PositionRequest(val positionMs: Long, val paused: Boolean)

@Serializable
data class StopRequest(val positionMs: Long)

@Serializable
data class IssueReport(val type: String, val message: String)

@Serializable
data class DvrOwner(val displayName: String? = null, val username: String? = null)

internal val DvrOwner.name: String?
    get() = displayName?.takeIf { it.isNotBlank() } ?: username?.takeIf { it.isNotBlank() }

internal fun scheduledBy(owner: DvrOwner?, mine: Boolean?): String? =
    if (mine == false) owner?.name?.let { "Scheduled by $it" } else null

/** DVR entries with an item reference use the same playback call as a film. */
@Serializable
data class Recording(
    val id: String,
    val item: String? = null,
    val channelName: String? = null,
    val channelImage: String? = null,
    val title: String,
    val subtitle: String? = null,
    val description: String? = null,
    val programmeStart: String? = null,
    val start: String? = null,
    val channel: String? = null,
    val owner: DvrOwner? = null,
    val mine: Boolean? = null,
    val shared: Boolean? = null,
    val canDelete: Boolean? = null,
    val state: String? = null,
    val positionMs: Long? = null,
    val durationMs: Long? = null,
)

/** A guide program's recording: its id (none for state "series"), state, series rule and what may be done with it. */
@Serializable
data class ProgrammeRecording(
    val id: String? = null,
    val state: String,
    val series: String? = null,
    val owner: DvrOwner? = null,
    val mine: Boolean? = null,
    val shared: Boolean? = null,
    val canDelete: Boolean? = null,
)

/** GET /api/v1/dvr: what this member may do with the DVR. */
@Serializable
data class DvrInfo(
    val enabled: Boolean = false,
    val canRecord: Boolean = false,
    val series: Boolean = false,
    /** POST /recordings/{id}/stop is there: stop a recording under way and keep it. */
    val stop: Boolean = false,
    /** Each recording is shared with the household or kept private: the member chooses. */
    val chooseVisibility: Boolean = false,
)

/**
 * POST /api/v1/recordings: one airing, or with [series] ("all" or "new") every airing of it on the
 * channel. [shared] only where the member chooses ([DvrInfo.chooseVisibility]).
 */
@Serializable
data class ScheduleRequest(val channel: String, val start: String, val series: String? = null, val shared: Boolean? = null)

@Serializable
data class DvrWarning(val code: String, val message: String)

@Serializable
data class ScheduleResult(val recording: Recording? = null, val series: RecordingSeries? = null, val warnings: List<DvrWarning> = emptyList())

@Serializable
data class RecordingList(val recordings: List<Recording> = emptyList())


@Serializable
data class RecordingSeries(
    val id: String,
    val title: String,
    val channelName: String? = null,
    val owner: DvrOwner? = null,
    val mine: Boolean? = null,
    val canDelete: Boolean? = null,
)

@Serializable
data class RecordingSeriesList(val series: List<RecordingSeries> = emptyList())
