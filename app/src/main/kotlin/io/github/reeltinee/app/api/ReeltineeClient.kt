package io.github.reeltinee.app.api

import io.github.reeltinee.app.playback.AutoSkip
import io.github.reeltinee.app.playback.ChannelBusy

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonNamingStrategy
import kotlinx.serialization.serializer
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

internal class PlaybackStart(val wanted: () -> Boolean) :
    kotlin.coroutines.AbstractCoroutineContextElement(Key) {
    companion object Key : kotlin.coroutines.CoroutineContext.Key<PlaybackStart>
}

sealed class ClientError(message: String) : IOException(message) {
    class Server(val status: Int, val code: String, message: String) : ClientError(message)
    /** [status]: 429 (busy), or 503 (restarting, or the proxy in front has no server). */
    /** [code]: the server's error code when it sent one (a 503's `channel_busy` or `busy`). */
    class Busy(val retryAfterSeconds: Long, message: String = "Your server is busy starting another channel for you. Trying again…", val status: Int = 429, val code: String? = null) :
        ClientError(message)
    class SignedOut : ClientError("You're signed out.")
    class BadResponse : ClientError("Your server sent an answer the app doesn't understand.")
}

/** Where a client keeps its refresh token: the Keystore-sealed store, or (tests, the demo) memory. */
interface TokenStore {
    fun read(): String?
    fun write(token: String?)

    class Memory(private var value: String? = null) : TokenStore {
        @Synchronized override fun read() = value
        @Synchronized override fun write(token: String?) { value = token }
    }
}

/**
 * Talks to one Reeltinee server: bearer tokens, refreshed before they lapse
 * (access tokens last 15 minutes, refresh tokens 30 days and rotate on use).
 *
 * [http] is the one OkHttp client for the API, artwork and the player, so the
 * token goes along wherever the server is asked, and nowhere else.
 */
class ReeltineeClient(
    val base: HttpUrl,
    private val tokens: TokenStore,
    baseHttp: OkHttpClient = OkHttpClient(),
    private val clock: () -> Instant = Instant::now,
    /** The demo catalog's clip is an app asset; a real server's URLs are only ever http(s). */
    private val allowAssets: Boolean = false,
) {
    private var accessToken: String? = null
    private var accessExpiry: Instant = Instant.EPOCH
    private val refreshLock = Mutex()
    /** Bumped by signOut: a refresh begun before it stores nothing. */
    @Volatile private var authEpoch = 0
    /** Set by retire: the token store now belongs to another server's client. */
    @Volatile var retired = false
        private set

    /** Adds the bearer token to a request for the chosen server, never another host. */
    private val authInterceptor = Interceptor { chain ->
        val req = chain.request()
        if (req.header(NO_AUTH) != null) {
            return@Interceptor chain.proceed(req.newBuilder().removeHeader(NO_AUTH).build())
        }
        if (!sameOrigin(req.url, base)) return@Interceptor chain.proceed(req)
        val token = runBlocking { validAccessToken() }
        // Sign-in can outlive a start. Once sent, however, let its reply reach the
        // controller so a canceled start can still delete the returned ticket.
        if (req.tag(PlaybackStart::class.java)?.wanted?.invoke() == false) throw IOException("Playback canceled.")
        chain.proceed(req.newBuilder().header("Authorization", "Bearer $token").build())
    }

    /**
     * A 401 from the chosen server (an access token revoked or lapsed early): a fresh token and
     * one more try, for every call on [http] (the API, the player's segments, artwork). A
     * second 401, or no refresh, is the answer the caller sees (the API reads it as signed out).
     */
    private val authenticator = Authenticator { _, response ->
        val req = response.request
        if (response.priorResponse != null || !sameOrigin(req.url, base)) return@Authenticator null
        val sent = req.header("Authorization")?.removePrefix("Bearer ") ?: return@Authenticator null
        dropAccessToken(sent)
        val token = try { runBlocking { validAccessToken() } } catch (_: IOException) { return@Authenticator null }
        if (req.tag(PlaybackStart::class.java)?.wanted?.invoke() == false) return@Authenticator null
        req.newBuilder().header("Authorization", "Bearer $token").build()
    }

    val http: OkHttpClient = baseHttp.newBuilder()
        .readTimeout(20, TimeUnit.SECONDS)
        // First, ahead of any the base client has (the debug demo's canned server), so they see the token.
        .apply { interceptors().add(0, authInterceptor) }
        .authenticator(authenticator)
        .build()

    /** For calls that wait on FFmpeg: starting a program from the archive can take 20 s and more. */
    private val slowHttp: OkHttpClient = http.newBuilder().readTimeout(90, TimeUnit.SECONDS).build()

    // A call with a body (tokens, codes, positions) never follows a redirect: a 307 or 308
    // would carry the body to wherever the redirect points.
    private val bodyHttp: OkHttpClient = http.newBuilder().followRedirects(false).build()
    private val slowBodyHttp: OkHttpClient = slowHttp.newBuilder().followRedirects(false).build()

    val hasRefreshToken: Boolean get() = !retired && tokens.read() != null

    /**
     * Stops this client using the token store, which the next server's client shares: a late
     * call (a playback's last stop) answers signed out rather than sending that server's
     * refresh token here. For good; the store is left as it is.
     */
    fun retire() {
        retired = true
        authEpoch++
        synchronized(this) {
            accessToken = null
            accessExpiry = Instant.EPOCH
        }
    }

    /**
     * A path or URL the server sent, resolved against the server address. Only http(s):
     * a server can't point the player or the artwork at the device's own files.
     */
    fun url(path: String): String {
        if (allowAssets && path.startsWith("asset:///")) return path
        val resolved = base.resolve(path) ?: return base.toString()
        return if (resolved.scheme == "http" || resolved.scheme == "https") resolved.toString() else base.toString()
    }

    // Server

    suspend fun serverInfo(): ServerInfo = send("GET", "/api/v1/server", auth = false)

    /** Throws when the server can't be reached (or answers 5xx), so a caller can tell "too old" from "offline". */
    suspend fun compatibility(): ServerCompat.Verdict = try {
        ServerCompat.check(serverInfo())
    } catch (_: ClientError.BadResponse) {
        ServerCompat.Verdict.NotReeltinee
    } catch (e: ClientError.Server) {
        if (e.status in 400..499) ServerCompat.Verdict.NotReeltinee else throw e
    }

    // Pairing

    suspend fun pairStart(deviceName: String, deviceKind: String): PairStart =
        send("POST", "/api/v1/auth/pair/start", fields("device_name" to deviceName, "device_kind" to deviceKind), auth = false)

    suspend fun pairLookup(code: String): PairDevice =
        send("POST", "/api/v1/auth/pair/lookup", fields("code" to code))

    suspend fun pairApprove(code: String) =
        sendUnit("POST", "/api/v1/auth/pair/approve", fields("code" to code))

    /**
     * Ends a pending code (server 1.4.0): a code lasts only while the TV shows it.
     * Best effort: an older server keeps its ten-minute limit.
     */
    suspend fun pairCancel(secret: String) {
        runCatching { sendUnit("POST", "/api/v1/auth/pair/cancel", fields("device_secret" to secret), auth = false) }
    }

    /** null while pending; the signed-in user once approved. */
    suspend fun pairPoll(secret: String): Me? {
        val poll: PairPoll = send("POST", "/api/v1/auth/pair/poll", fields("device_secret" to secret), auth = false)
        val access = poll.accessToken
        val refresh = poll.refreshToken
        if (poll.status != "approved" || access == null || refresh == null) return null
        store(access, refresh, poll.expiresIn ?: 900)
        return poll.user ?: Me(id = "", username = "")
    }

    /**
     * Signs out. [grownUpPin] is a grown-up's PIN, which the server asks for when the session is on
     * a kids profile (server/docs/profiles.md, "The kids lock"); check it first
     * ([verifyGrownUpPin]): the tokens here go whatever the server answers.
     */
    suspend fun signOut(grownUpPin: String? = null) {
        // A refresh in flight finishes first (it holds the lock), so the token signed
        // out is the newest; the epoch stops any refresh begun later from storing.
        // Once begun it completes: leaving the screen that asked mustn't leave the tokens.
        // Off the main thread: opening the sealed token is a Keystore call (slow on some boxes).
        val refresh = withContext(NonCancellable + Dispatchers.IO) { refreshLock.withLock {
            authEpoch++
            synchronized(this) {
                accessToken = null
                accessExpiry = Instant.EPOCH
            }
            // Retired, the stored token is another server's: neither sent here nor cleared.
            if (retired) return@withLock null
            val token = tokens.read()
            tokens.write(null)
            token
        } }
        refresh?.let {
            val body = if (grownUpPin == null) fields("refresh_token" to it) else fields("refresh_token" to it, "grown_up_pin" to grownUpPin)
            runCatching { sendUnit("POST", "/api/v1/auth/logout", body, auth = false) }
        }
    }

    // The signed-in person

    suspend fun me(): Me = send("GET", "/api/v1/me")

    /**
     * Checks the person's PIN: returns when it's right (or they have none). Throws
     * [ClientError.Server] 403 `wrong_pin`, or [ClientError.Busy] 429 after too many tries.
     * A server before PINs (404) has none to check.
     */
    suspend fun verifyPin(pin: String) {
        try {
            sendUnit("POST", "/api/v1/me/pin/verify", fields("pin" to pin))
        } catch (e: ClientError.Server) {
            if (e.status != 404) throw e
        }
    }

    /** Sets the person's PIN, or with null turns it off; [currentPin] when one is set. */
    suspend fun setPin(pin: String?, currentPin: String?) {
        val body = buildMap {
            put("pin", pin?.let(::JsonPrimitive) ?: JsonNull)
            if (currentPin != null) put("current_pin", JsonPrimitive(currentPin))
        }
        sendUnit("PUT", "/api/v1/me/pin", json.encodeToString(JsonObject.serializer(), JsonObject(body)))
    }

    // Household profiles (server/docs/profiles.md; only when the server lists the `profiles` capability)

    /** The household's profiles this device may switch to. 404 `profiles_off` when the server has them off. */
    suspend fun profiles(): ProfileList = send("GET", "/api/v1/profiles")

    /**
     * Switches the session to profile [id], with at most one PIN: the target grown-up's own, or
     * a grown-up's when leaving a kids profile. The server ends this session and answers new
     * tokens: the new refresh token goes into the token store and this client is retired, so
     * nothing of the old session is sent again. The answer's access token primes the next
     * client ([prime]). Throws [ClientError.Server] 403 `pin_required`, `grown_up_pin_required`,
     * `wrong_pin` or `profile_not_allowed`, 404 `profile_not_found`, or [ClientError.Busy] 429.
     */
    suspend fun switchProfile(id: String, pin: String?): Tokens = withContext(NonCancellable) {
        val body = buildMap {
            put("profile_id", JsonPrimitive(id))
            if (pin != null) put("pin", JsonPrimitive(pin))
        }
        val fresh: Tokens = send("POST", "/api/v1/profiles/switch", json.encodeToString(JsonObject.serializer(), JsonObject(body)))
        withContext(Dispatchers.IO) {
            refreshLock.withLock {
                // No refresh is in flight (it holds the lock); one begun later finds the client retired.
                authEpoch++
                synchronized(this@ReeltineeClient) {
                    accessToken = null
                    accessExpiry = Instant.EPOCH
                }
                if (!retired) tokens.write(fresh.refreshToken)
                retired = true
            }
        }
        fresh
    }

    /** A fresh session's access token (from [switchProfile]), so the first call needn't refresh. */
    fun prime(access: String, expiresIn: Int) {
        if (retired) return
        synchronized(this) {
            accessToken = access
            accessExpiry = clock().plusSeconds(maxOf(expiresIn - 60, 30).toLong())
        }
    }

    /** 204 when [pin] is any grown-up's in the household (the kids lock's gates); 403 `wrong_pin` otherwise. Grants nothing. */
    suspend fun verifyGrownUpPin(pin: String) {
        sendUnit("POST", "/api/v1/profiles/grown-up-pin/verify", fields("pin" to pin))
    }

    // Live TV

    suspend fun guide(from: Instant, to: Instant, category: String?, cursor: String?, limit: Int = 100): GuidePage {
        var path = "/api/v1/guide?from=${qv(iso(from))}&to=${qv(iso(to))}&limit=$limit"
        if (!category.isNullOrEmpty()) path += "&category=${qv(category)}"
        val seen = mutableSetOf<String?>()
        var after = cursor
        while (seen.add(after)) {
            val page = send<GuidePage>("GET", path + if (after.isNullOrEmpty()) "" else "&cursor=${qv(after)}")
            val exclude = hiddenRefs()
            val visible = page.channels.filterNot { it.channel.ref in exclude }
            // A full page of hidden channels is not the end of the guide.
            if (visible.isNotEmpty() || page.next.isNullOrEmpty()) return page.copy(channels = visible)
            after = page.next
        }
        error("The guide repeated a page.")
    }

    suspend fun channelCategories(): List<Category> =
        send<CategoryList>("GET", "/api/v1/categories?kind=channel").categories

    /**
     * Every channel category, hidden ones too, in the person's order, each saying whether it is
     * hidden (server 1.17.1): the guide categories editor's list.
     */
    suspend fun allChannelCategories(): List<Category> =
        send<CategoryList>("GET", "/api/v1/categories?kind=channel&all=true").categories

    suspend fun nowNext(ref: String): NowNext {
        requireVisible(ref)
        return send("GET", "/api/v1/channels/${q(ref)}/now")
    }

    suspend fun recordings(): List<Recording> =
        send<RecordingList>("GET", "/api/v1/recordings").recordings

    suspend fun dvrRecordings(): List<Recording> = try {
        send<RecordingList>("GET", "/api/v1/dvr/recordings").recordings
    } catch (e: ClientError.Server) {
        if (e.status != 404) throw e
        recordings()
    }

    suspend fun recordingSeries(): List<RecordingSeries> =
        send<RecordingSeriesList>("GET", "/api/v1/recording-series").series

    /** One recording, with who scheduled it and what this member may do with it. */
    suspend fun recording(id: String): Recording = send("GET", "/api/v1/recordings/${q(id)}")

    /**
     * Cancels, or stops and deletes, a recording. [onlyScheduled]: a cancellation, which the server
     * refuses (409 `recording_started`) once the airing has started, so it never deletes what was
     * recorded while the question was open.
     */
    suspend fun deleteRecording(id: String, onlyScheduled: Boolean = false) =
        sendUnit("DELETE", "/api/v1/recordings/${q(id)}" + if (onlyScheduled) "?only=scheduled" else "")

    /** What this member may do with the DVR; off on a server without one. */
    suspend fun dvr(): DvrInfo = try {
        send("GET", "/api/v1/dvr")
    } catch (e: ClientError.Server) {
        if (e.status != 404) throw e
        DvrInfo()
    }

    /** Records a guide program ([start] as the guide gave it), or its series with [series] "all" or "new". */
    suspend fun scheduleRecording(channel: String, start: String, series: String? = null, shared: Boolean? = null): ScheduleResult =
        send("POST", "/api/v1/recordings", enc(ScheduleRequest(channel, start, series, shared)))

    /** Ends a recording under way and keeps what was recorded (when [DvrInfo.stop]). */
    suspend fun stopRecording(id: String): Recording =
        send("POST", "/api/v1/recordings/${q(id)}/stop")

    suspend fun deleteRecordingSeries(id: String) =
        sendUnit("DELETE", "/api/v1/recording-series/${q(id)}")

    // Films and series

    suspend fun home(): HomeRows {
        val home = send<HomeRows>("GET", "/api/v1/home")
        val exclude = hiddenRefs()
        if (exclude.isEmpty()) return home
        return HomeRows(home.rows.map { row ->
            row.copy(items = row.items.filterNot { it.isChannel && it.ref in exclude })
        })
    }

    // Each profile has its own client. Reuse the existing preference reads, including on return
    // from another screen, without letting a slow read undo a newer clock choice.
    private val memberClock = MutableStateFlow<String?>(null)
    val clockPreference = memberClock.asStateFlow()

    private suspend fun readPreferences(): Preferences {
        val before = memberClock.value
        val prefs = send<Preferences>("GET", "/api/v1/me/preferences")
        hidden.value = prefs.hiddenChannels.toSet()
        memberClock.compareAndSet(before, prefs.clock)
        return prefs
    }

    suspend fun setClock(value: String): Preferences {
        require(value == "" || value == "12" || value == "24")
        val patch = JsonObject(mapOf("clock" to JsonPrimitive(value)))
        val saved = send<Preferences>("PATCH", "/api/v1/me/preferences", json.encodeToString(JsonObject.serializer(), patch))
        memberClock.value = saved.clock ?: value
        return saved
    }

    // A profile client starts with unknown visibility. Never show the unfiltered first
    // response while Home, Sports and the guide race the initial preferences request.
    private val preferencesLock = Mutex()
    private val hidden = MutableStateFlow<Set<String>?>(null)
    val hiddenChannels = hidden.asStateFlow()

    suspend fun preferences(): Preferences = preferencesLock.withLock { readPreferences() }

    private suspend fun hiddenRefs(): Set<String> = hidden.value ?: preferencesLock.withLock {
        hidden.value ?: readPreferences().hiddenChannels.toSet()
    }

    private suspend fun requireVisible(ref: String) {
        require(ref !in hiddenRefs()) { "This channel is hidden." }
    }

    /** Saves the person's Home rows, in order; null puts them back to the default. Other preferences stay as they are. */
    suspend fun setHomeRows(rows: List<HomeRowPref>?): Preferences {
        val value = if (rows == null) JsonNull else json.encodeToJsonElement(ListSerializer(HomeRowPref.serializer()), rows)
        return send("PATCH", "/api/v1/me/preferences", json.encodeToString(JsonObject.serializer(), JsonObject(mapOf("home_rows" to value))))
    }

    /** Skip setup: marks the first run done and changes nothing else. */
    suspend fun skipFirstRun(): Preferences =
        send("PATCH", "/api/v1/me/preferences", json.encodeToString(JsonObject.serializer(), JsonObject(mapOf("first_run_done" to JsonPrimitive(true)))))

    /** Finishes the first run: subtitles on in [subtitleLanguage] (an ISO 639-2 code), or off when it is empty. */
    suspend fun finishFirstRun(subtitleLanguage: String): Preferences =
        send("PATCH", "/api/v1/me/preferences", json.encodeToString(JsonObject.serializer(), JsonObject(mapOf(
            "subtitles" to JsonPrimitive(if (subtitleLanguage.isEmpty()) "off" else "on"),
            "subtitle_language" to JsonPrimitive(subtitleLanguage),
            "first_run_done" to JsonPrimitive(true),
        ))))

    /** Saves whether intros skip by themselves: "default" (the server's setting), "on" or "off" (server 1.16.0). */
    suspend fun setAutoSkipIntros(value: String): Preferences {
        require(value in AutoSkip.CHOICES) { "not an auto-skip choice: $value" }
        return send("PATCH", "/api/v1/me/preferences", json.encodeToString(JsonObject.serializer(), JsonObject(mapOf("auto_skip_intros" to JsonPrimitive(value)))))
    }

    /**
     * Saves the person's guide categories, the whole list in their order (server 1.17.1); null puts
     * them back to the default. Other preferences stay as they are.
     */
    suspend fun setGuideCategories(categories: List<GuideCategoryPref>?): Preferences {
        val value = if (categories == null) JsonNull else json.encodeToJsonElement(ListSerializer(GuideCategoryPref.serializer()), categories)
        return send("PATCH", "/api/v1/me/preferences", json.encodeToString(JsonObject.serializer(), JsonObject(mapOf("guide_categories" to value))))
    }

    /**
     * Saves the profile's languages (a newer server): audio and subtitle languages in order, and
     * when subtitles show ("off", "on" or "auto"). Other preferences stay as they are.
     */
    suspend fun setLanguages(audio: List<String>, subtitles: List<String>, mode: String): Preferences {
        require(mode in io.github.reeltinee.app.playback.LanguagePrefs.MODES) { "not a subtitle choice: $mode" }
        fun list(v: List<String>) = kotlinx.serialization.json.JsonArray(v.take(io.github.reeltinee.app.playback.LanguagePrefs.MAX).map { JsonPrimitive(it) })
        return send("PATCH", "/api/v1/me/preferences", json.encodeToString(JsonObject.serializer(), JsonObject(mapOf(
            "audio_languages" to list(audio),
            "subtitle_languages" to list(subtitles),
            "subtitles" to JsonPrimitive(mode),
        ))))
    }

    // Sports (server 1.17.0)

    // Only the sports endpoint's own 404 means this server doesn't support Sports.
    // Discovering the tab must not require a successful preferences read.
    private suspend fun sportsView(live: Boolean, finals: Boolean): SportsView? = try {
        send<SportsView>("GET", sportsPath(live, finals))
    } catch (e: ClientError.Server) {
        if (e.status == 404) null else throw e
    }

    suspend fun supportsSports(): Boolean = sportsView(live = true, finals = false) != null

    /**
     * The games on the viewer's channels (only those live with [live]; with [finals], also the games
     * over in the last 24 hours, server 1.18.0); null from a server without the sports view (404).
     */
    suspend fun sports(live: Boolean = false, finals: Boolean = false): SportsView? {
        val view = sportsView(live, finals) ?: return null
        val exclude = hiddenRefs()
        fun visible(game: SportsGame): SportsGame? {
            val channels = game.channels.filterNot { it.channel.ref in exclude }
            return if (channels.isEmpty() && game.channels.isNotEmpty()) null else game.copy(channels = channels)
        }
        return view.copy(games = view.games.mapNotNull(::visible), finals = view.finals?.mapNotNull(::visible))
    }

    internal fun sportsPath(live: Boolean, finals: Boolean): String {
        val q = listOfNotNull("live=1".takeIf { live }, "finals=1".takeIf { finals })
        return if (q.isEmpty()) "/api/v1/sports" else "/api/v1/sports?" + q.joinToString("&")
    }

    suspend fun sportsTeams(): List<SportsTeamEntry> = send<SportsTeamsList>("GET", "/api/v1/sports/teams").teams

    suspend fun sportsStats(event: String): SportsStats = send("GET", "/api/v1/sports/stats?event=${qv(event)}")

    /** Saves the followed teams; other preferences stay as they are. */
    suspend fun setSportsTeams(teams: List<FollowedTeam>): Preferences =
        send("PATCH", "/api/v1/me/preferences", json.encodeToString(JsonObject.serializer(), JsonObject(mapOf(
            "sports_teams" to json.encodeToJsonElement(ListSerializer(FollowedTeam.serializer()), teams),
        ))))

    /** Saves the no-spoiler switch; other preferences stay as they are. */
    suspend fun setSportsHideScores(on: Boolean): Preferences =
        send("PATCH", "/api/v1/me/preferences", json.encodeToString(JsonObject.serializer(), JsonObject(mapOf("sports_hide_scores" to JsonPrimitive(on)))))

    /**
     * The person's notices (Ready for you), or null from a server that has none (404): the app
     * then counts zero and stops asking.
     */
    suspend fun notices(): Notices? = try {
        send("GET", "/api/v1/me/notifications")
    } catch (e: ClientError.Server) {
        if (e.status == 404) null else throw e
    }

    /** Marks every notice seen (204); false from a server that has none (404). */
    suspend fun markNoticesSeen(): Boolean = try {
        sendUnit("POST", "/api/v1/me/notifications/seen")
        true
    } catch (e: ClientError.Server) {
        if (e.status == 404) false else throw e
    }

    /** Dismisses one notice for good (204). */
    suspend fun dismissNotice(id: String) =
        sendUnit("DELETE", "/api/v1/me/notifications/${q(id)}")

    /** The library's landing: genres, Stream now shelves and collections, of [kind] or (null) both. */
    suspend fun landing(kind: String?): LibraryLanding = send("GET", if (kind == null) "/api/v1/library/landing" else "/api/v1/library/landing?kind=$kind")

    /** A collection's titles and hero band (server 1.18.0). */
    suspend fun collection(ref: String): CollectionDetail = send("GET", "/api/v1/collections/${q(ref)}")

    /** One page of the person's favorites of [kind] ("movie", "series", "channel"), all of them rather than Home's twenty. */
    suspend fun favorites(kind: String?, cursor: String? = null, limit: Int = FAVORITES_PAGE): ItemPage {
        var p = "/api/v1/favorites?" + (kind?.let { "kind=$it&" } ?: "") + "limit=$limit"
        if (!cursor.isNullOrEmpty()) p += "&cursor=${qv(cursor)}"
        val page = send<ItemPage>("GET", p)
        if (kind != "channel" && page.items.none { it.isChannel }) return page
        val exclude = hiddenRefs()
        return page.copy(items = page.items.filterNot { it.isChannel && it.ref in exclude })
    }

    /** Every favorite of [kind], page after page, up to [max]. */
    suspend fun allFavorites(
        kind: String?,
        max: Int = Int.MAX_VALUE,
        publish: ((List<LibraryItem>) -> Unit)? = null,
    ): List<LibraryItem> {
        val seen = mutableSetOf<String>()
        val out = LinkedHashMap<String, LibraryItem>()
        var cursor: String? = null
        do {
            val page = favorites(kind, cursor, minOf(FAVORITES_PAGE, max - out.size))
            for (item in page.items) if (out.size < max) out.putIfAbsent(item.ref, item)
            cursor = page.next?.takeIf { it.isNotEmpty() }
            if (cursor != null) {
                publish?.invoke(out.values.toList())
                check(seen.add(cursor)) { "Saved repeated a page." }
            }
        } while (cursor != null && out.size < max)
        return out.values.toList()
    }

    /** One page of movies (`movies`) or shows (`series`); sort is title, added, year or rating. */
    suspend fun titles(path: String, sort: String, genre: String? = null, cursor: String? = null, limit: Int = 40, unwatched: Boolean = false, decade: Int? = null): ItemPage {
        var p = "/api/v1/$path?sort=$sort&limit=$limit"
        if (!genre.isNullOrEmpty()) p += "&genre=${qv(genre)}"
        if (unwatched) p += "&unwatched=true"
        if (decade != null) p += "&decade=$decade"
        if (!cursor.isNullOrEmpty()) p += "&cursor=${qv(cursor)}"
        return send("GET", p)
    }

    suspend fun search(text: String, limit: Int = 60): SearchResult =
        send<ItemPage>("GET", "/api/v1/search?q=${qv(text)}&kinds=movie,series&limit=$limit").let { page ->
            SearchResult(page.items.filter { it.kind == "movie" || it.kind == "series" }, page.incomplete == true)
        }

    suspend fun item(ref: String): ItemDetail = send("GET", "/api/v1/items/${q(ref)}")

    suspend fun keepStatus(ref: String): KeepState = send("GET", "/api/v1/items/${q(ref)}/keep")

    suspend fun requestKeep(ref: String): KeepState = send("POST", "/api/v1/items/${q(ref)}/keep")

    // A local trailer has its own server ref. Retain its type across ticket renewals and seeks.
    private val trailers = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun selectTrailer(trailer: LocalTrailer) {
        trailers.add(trailer.ref)
    }

    fun isTrailer(ref: String): Boolean = ref in trailers

    /** Subtitles the server's providers offer for an item in [language] (ISO 639-2, such as "eng"). */
    suspend fun searchSubtitles(ref: String, language: String): List<SubtitleResult> =
        send<SubtitleResults>("GET", "/api/v1/items/${q(ref)}/subtitles/search?language=${qv(language)}").subtitles

    /** Has the media server keep a search result with the item (204). */
    suspend fun downloadSubtitle(ref: String, id: String) =
        send<Unit>("POST", "/api/v1/items/${q(ref)}/subtitles/${q(id)}", decode = false, expectedStatus = 204)

    suspend fun reportIssue(ref: String, report: IssueReport) =
        send<Unit>("POST", "/api/v1/items/${q(ref)}/issue", enc(report), decode = false, expectedStatus = 201)

    suspend fun similar(ref: String): List<LibraryItem> =
        send<ItemPage>("GET", "/api/v1/items/${q(ref)}/similar?limit=20").items
            .filter { it.kind == "movie" || it.kind == "series" }

    suspend fun seasons(series: String): List<LibraryItem> =
        send<ItemPage>("GET", "/api/v1/series/${q(series)}/seasons").items

    suspend fun episodes(series: String, season: String): List<LibraryItem> =
        send<ItemPage>("GET", "/api/v1/series/${q(series)}/seasons/${q(season)}/episodes").items

    suspend fun nextEpisode(ref: String): NextEpisode = send("GET", "/api/v1/items/${q(ref)}/next")

    suspend fun setFavorite(ref: String, on: Boolean) =
        sendUnit(if (on) "PUT" else "DELETE", "/api/v1/items/${q(ref)}/favorite")

    suspend fun setPlayed(ref: String, on: Boolean) =
        sendUnit(if (on) "PUT" else "DELETE", "/api/v1/items/${q(ref)}/played")

    // Playback

    /** A channel live (HLS, not the raw ingest), or with [catchup] a past program of it. */
    suspend fun playChannel(ref: String, profile: DeviceProfile, catchup: Programme? = null, startMs: Long = 0): Ticket {
        requireVisible(ref)
        return send(
            "POST", "/api/v1/playback",
            enc(
                PlayRequest(
                    item = ref, profile = profile, raw = false,
                    startMs = if (catchup != null && startMs > 0) startMs else null,
                    catchup = catchup?.let { CatchupRequest.of(it) },
                ),
            ),
            slow = true,
        )
    }

    /** A film or an episode from [startMs] in. */
    suspend fun playItem(
        ref: String, profile: DeviceProfile, startMs: Long, startDurationMs: Long? = null,
        subtitleLanguage: String? = null, fromLink: Boolean = false,
    ): Ticket {
        // Refs are opaque. For an external link on a cold start only, ask the server
        // whether this is a library title. Never trust the kind supplied by a link.
        if (fromLink && hidden.value == null) {
            val kind = try { item(ref).kind } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) { null }
            if (kind != "movie" && kind != "episode" && kind != "recording") requireVisible(ref)
        }
        require(ref !in hidden.value.orEmpty()) { "This channel is hidden." }
        return send("POST", "/api/v1/playback", enc(titleRequest(ref, profile, startMs, startDurationMs, subtitleLanguage)
            .copy(trailer = true.takeIf { isTrailer(ref) })), slow = true)
    }

    /**
     * Warms a play up (a newer server): the server looks the item up and probes the version it would
     * play, so the real play starts sooner; no ticket is made. [request] is the body the play would
     * send ([titleRequest]). A server without it answers 404 or 405 (PlayWarmup stops asking).
     */
    suspend fun preparePlay(request: PlayRequest): PrepareResult =
        send("POST", "/api/v1/playback/prepare", enc(request))

    /**
     * Spoken lines holding every word of [text] (server capability `dialogue_search`): phrase
     * matches first. 404 `dialogue_search_off` while the server has it off.
     */
    suspend fun searchDialogue(text: String, limit: Int = DIALOGUE_LIMIT): List<DialogueHit> =
        send<DialogueHits>("GET", "/api/v1/search/dialogue?q=${qv(text)}&limit=$limit").hits

    suspend fun progress(ticket: String, positionMs: Long, paused: Boolean) =
        sendUnit("POST", "/api/v1/playback/${q(ticket)}/progress", enc(PositionRequest(positionMs, paused)))

    suspend fun seek(ticket: String, positionMs: Long): SeekResult =
        send("POST", "/api/v1/playback/${q(ticket)}/seek", enc(SeekRequest(positionMs)), slow = true)

    /** Ends a ticket; a film's or episode's where it got to, which Reeltinee keeps for resume and watched. */
    suspend fun stop(ticket: String, positionMs: Long? = null) {
        runCatching {
            sendUnit("DELETE", "/api/v1/playback/${q(ticket)}", positionMs?.let { enc(StopRequest(it.coerceAtLeast(0))) })
        }
    }

    // Plumbing

    private fun store(access: String, refresh: String, expiresIn: Int) {
        if (retired) throw ClientError.SignedOut()
        synchronized(this) {
            accessToken = access
            // A minute's margin so a request never leaves with a token about to lapse.
            accessExpiry = clock().plusSeconds(maxOf(expiresIn - 60, 30).toLong())
        }
        tokens.write(refresh)
    }

    private fun currentToken(): String? = synchronized(this) {
        accessToken?.takeIf { accessExpiry.isAfter(clock()) }
    }

    /** Drops [sent] (the token a 401'd request carried), not one refreshed meanwhile. */
    private fun dropAccessToken(sent: String?) = synchronized(this) {
        if (sent == null || accessToken == sent) accessToken = null
    }

    internal suspend fun validAccessToken(): String {
        currentToken()?.let { return it }
        // One refresh at a time: a rotated refresh token reused past the server's 30 s grace ends the session.
        refreshLock.withLock {
            currentToken()?.let { return it }
            if (retired) throw ClientError.SignedOut()
            val epoch = authEpoch
            val token = tokens.read() ?: throw ClientError.SignedOut()
            val fresh: Tokens = try {
                send("POST", "/api/v1/auth/refresh", fields("refresh_token" to token), auth = false)
            } catch (e: ClientError.Server) {
                if (e.status == 401) {
                    if (authEpoch == epoch) tokens.write(null)
                    throw ClientError.SignedOut()
                }
                throw e
            }
            if (authEpoch != epoch) throw ClientError.SignedOut()
            store(fresh.accessToken, fresh.refreshToken, fresh.expiresIn)
            return fresh.accessToken
        }
    }

    private suspend fun sendUnit(method: String, path: String, body: String? = null, auth: Boolean = true) {
        send<Unit>(method, path, body, auth, decode = false)
    }

    private suspend inline fun <reified T> send(
        method: String, path: String, body: String? = null, auth: Boolean = true,
        slow: Boolean = false, decode: Boolean = true, expectedStatus: Int? = null,
    ): T = sendWith(serializer(), method, path, body, auth, slow, decode, expectedStatus)

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> sendWith(
        out: KSerializer<T>, method: String, path: String, body: String?, auth: Boolean, slow: Boolean, decode: Boolean, expectedStatus: Int?,
    ): T = withContext(Dispatchers.IO) {
        // A 401 was refreshed and tried once more already ([authenticator]).
        raw(method, path, body, auth, slow).executeCancellable { res ->
            val text = res.body.string()
            if (res.code == 429) {
                throw ClientError.Busy(res.header("Retry-After")?.toLongOrNull() ?: 5)
            }
            // 503: the server is restarting (`draining`) or the proxy in front of it has no server yet.
            // A channel whose feeds are all in use says so (`channel_busy`), as does a full server (`busy`).
            if (res.code == 503) {
                val code = runCatching { json.decodeFromString<ApiErrorBody>(text).error.code }.getOrNull()
                val message = if (code == ChannelBusy.CODE) ChannelBusy.MESSAGE else "Your server is restarting. Trying again…"
                throw ClientError.Busy(res.header("Retry-After")?.toLongOrNull() ?: 5, message, 503, code)
            }
            if (res.code !in 200..299) {
                if (res.code == 401 && auth) throw ClientError.SignedOut()
                val e = runCatching { json.decodeFromString<ApiErrorBody>(text) }.getOrNull()
                if (e != null) throw ClientError.Server(res.code, e.error.code, e.error.message)
                throw ClientError.Server(res.code, "http", "Your server answered ${res.code}.")
            }
            if (expectedStatus != null && res.code != expectedStatus) throw ClientError.BadResponse()
            if (!decode) return@executeCancellable Unit as T
            try {
                json.decodeFromString(out, text)
            } catch (_: Exception) {
                throw ClientError.BadResponse()
            }
        }
    }

    private suspend fun raw(method: String, path: String, body: String?, auth: Boolean, slow: Boolean): Call {
        val builder = Request.Builder().url(url(path)).header("Accept", "application/json")
        if (path == "/api/v1/playback") builder.tag(PlaybackStart::class.java, kotlin.coroutines.coroutineContext[PlaybackStart])
        if (!auth) builder.header(NO_AUTH, "1")
        val requestBody = body?.toRequestBody(JSON_TYPE)
        builder.method(method, requestBody ?: if (method == "POST" || method == "PUT") ByteArray(0).toRequestBody() else null)
        val client = when {
            // Any call that changes something, with a body or not (a DELETE, a stop), stays where it was sent.
            requestBody != null || method != "GET" -> if (slow) slowBodyHttp else bodyHttp
            else -> if (slow) slowHttp else http
        }
        return client.newCall(builder.build())
    }

    /**
     * Runs the call and [block] on its response, both blocking, and cancels the call when the
     * coroutine is cancelled: a blocking `execute()` doesn't see cancellation, so a
     * `withTimeout` around a request would otherwise wait out the whole read timeout.
     */
    private suspend fun <T> Call.executeCancellable(block: (Response) -> T): T = coroutineScope {
        val call = this@executeCancellable
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { call.cancel() }
        }
        try {
            call.execute().use(block)
        } catch (e: IOException) {
            // The call was cancelled because the coroutine was: that's the cancellation, not a network error.
            ensureActive()
            throw e
        } finally {
            watcher.cancel()
        }
    }

    /** A request body, encoded with its compile-time serializer (no reflection, so R8 can't break it). */
    private inline fun <reified B> enc(body: B): String = json.encodeToString(body)

    private fun fields(vararg pairs: Pair<String, String>): String =
        json.encodeToString(JsonObject.serializer(), JsonObject(pairs.associate { (k, v) -> k to JsonPrimitive(v) }))

    companion object {
        private const val NO_AUTH = "X-Reeltinee-No-Auth"
        /** The most lines a dialogue search asks for (the server's own most). */
        const val DIALOGUE_LIMIT = 20

        /**
         * The body of a film's or episode's play from [startMs] in: what [playItem] sends, and what
         * a warm-up ([preparePlay]) for that play sends, so the server's probe matches the play.
         */
        fun titleRequest(ref: String, profile: DeviceProfile, startMs: Long, startDurationMs: Long? = null, subtitleLanguage: String? = null): PlayRequest =
            PlayRequest(
                item = ref, profile = profile, startMs = startMs.coerceAtLeast(0),
                startDurationMs = if (startMs > 0 && (startDurationMs ?: 0) > 0) startDurationMs else null,
                subtitleLanguage = subtitleLanguage,
            )

        /** Favorites asked for a page at a time (the server allows up to 500). */
        const val FAVORITES_PAGE = 200
        private val JSON_TYPE = "application/json".toMediaType()

        @OptIn(ExperimentalSerializationApi::class)
        val json = Json {
            ignoreUnknownKeys = true
            // Defaults go on the wire (a profile's hls and fmp4); nulls don't.
            encodeDefaults = true
            explicitNulls = false
            namingStrategy = JsonNamingStrategy.SnakeCase
            coerceInputValues = true
        }

        /** Whether two URLs share scheme, host and port. */
        fun sameOrigin(a: HttpUrl, b: HttpUrl): Boolean =
            a.scheme == b.scheme && a.host.equals(b.host, ignoreCase = true) && a.port == b.port

        /** Escapes a value for a query or one path segment (refs and cursors are opaque). */
        fun q(value: String): String {
            // Never a dot segment, which resolving the path would climb out with; OkHttp
            // reads %2E as a dot too, so such a value is refused.
            require(value != "." && value != "..") { "not a path segment: $value" }
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20")
        }

        /** Escapes a query value: a dot is only a dot there (a search for "." or ".."). */
        fun qv(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

        fun iso(t: Instant): String = DateTimeFormatter.ISO_INSTANT.format(t.truncatedTo(java.time.temporal.ChronoUnit.SECONDS))

        fun forAddress(address: String, tokens: TokenStore, http: OkHttpClient = OkHttpClient(), allowAssets: Boolean = false) =
            ReeltineeClient(address.toHttpUrl(), tokens, http, allowAssets = allowAssets)
    }
}
