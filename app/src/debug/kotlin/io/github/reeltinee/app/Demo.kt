package io.github.reeltinee.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * The demo catalog for debug builds: a canned Reeltinee server, started with
 * `adb shell am start -n io.github.reeltinee.app.debug/io.github.reeltinee.app.MainActivity --ez demo true`
 * (plus `--ez signedOut true`, `--ez noServer true` or `--ez sunset true`). Every title,
 * channel and picture is made up here, and the pictures are drawn on the device from the
 * brand's colors, so a screenshot never shows anyone else's artwork, logos or titles.
 * The same catalog as the iPhone and Apple TV app's store screenshots.
 */
object Demo {
    const val SERVER = "https://demo.reeltinee.invalid"

    /** Morgan's PIN in the kids lock's demo. */
    const val DEMO_PIN = "1234"

    /**
     * [longCategories]: the guide's categories with a dozen more after the demo's five, for the screenshots.
     * [longRows]: every Home row and the channel list five times as long, for the frame meter (HitchWalkTest).
     * [kids]: two people, Morgan (a grown-up, PIN 1234 with "pin", none with "nopin") and Sam (a Kids
     * profile) watching, for the kids lock (`--es kids pin`); "grownup": Morgan, PIN 1234, watching.
     * [guidePage]: the guide answers in pages of this many channels (`--ei guidePage 12`), as a big lineup pages.
     */
    data class Mode(val signedIn: Boolean, val noServer: Boolean, val sunset: Boolean, val pairPolls: Int = 20, val longRows: Boolean = false, val kids: String? = null, val profiles: String? = null, val longCategories: Boolean = false, val guidePage: Int = 0, val catalog: String? = null)

    /**
     * Household profiles (server/docs/profiles.md, `--es profiles <mode>`): the contract's
     * household, Sam (a grown-up, PIN 1234), Alex (a grown-up, no PIN) and Mia (kids), plus Leo
     * (kids). "household": Sam watching; "mia": Mia watching; "kids": a kids-grant TV (Mia and
     * Leo only), Mia watching; "off": a household TV whose server has turned profiles off again.
     */
    /** A test turns this on: profile switches can't reach the demo's server, as offline. */
    @Volatile var switchOffline = false

    /** Times the series rules were asked for: a test's sign that a dialog looked one up. */
    val ruleLookups = java.util.concurrent.atomic.AtomicInteger()

    /** Live playback requests, including any unintended retune after Leave. */
    class PlaybackLog {
        val starts = java.util.concurrent.CopyOnWriteArrayList<Pair<String, String>>()
        val stops = java.util.concurrent.CopyOnWriteArrayList<String>()
        @Volatile var preferencesOffline = false
        @Volatile var hidden = emptyList<String>()
        @Volatile var finalGuidePage = false
        @Volatile var guideGate: java.util.concurrent.CountDownLatch? = null
        @Volatile var lookupGate: java.util.concurrent.CountDownLatch? = null
    }
    @Volatile var playback = PlaybackLog()
        private set
    val liveStarts = java.util.concurrent.atomic.AtomicInteger()
    @Volatile var lastTitleStart: Pair<String, Long>? = null
    @Volatile var homeGate: java.util.concurrent.CountDownLatch? = null

    /** Generated demo PNGs by path, shared across launches so screenshot runs never re-encode the same art. */
    private val artCache = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()

    private val demoProfiles = listOf(
        io.github.reeltinee.app.api.HouseholdProfile("pr_sam", "Sam", "grown_up", "owl", "teal", pinSet = true),
        io.github.reeltinee.app.api.HouseholdProfile("pr_alex", "Alex", "grown_up", null, "purple"),
        io.github.reeltinee.app.api.HouseholdProfile("pr_mia", "Mia", "kids", "fox", "orange", kidsLimits = io.github.reeltinee.app.api.KidsLimits(10, false, listOf("Kids"))),
        io.github.reeltinee.app.api.HouseholdProfile("pr_leo", "Leo", "kids", "panda", "green", kidsLimits = io.github.reeltinee.app.api.KidsLimits(7, false, listOf("Kids"))),
    )

    private fun visible(profiles: String?) = if (profiles == "kids") demoProfiles.filter { it.kids } else demoProfiles

    fun household(mode: Mode?): io.github.reeltinee.app.api.ProfileList? {
        val p = mode?.profiles ?: return null
        val active = if (p == "household" || p == "off") "pr_sam" else "pr_mia"
        return io.github.reeltinee.app.api.ProfileList(
            io.github.reeltinee.app.api.Household("hh_demo", "The Rivera household"), visible(p), active, if (p == "kids") "kids" else "household",
        )
    }

    fun mode(intent: Intent?): Mode? {
        if (intent?.getBooleanExtra("demo", false) != true) return null
        return Mode(
            signedIn = !intent.getBooleanExtra("signedOut", false),
            noServer = intent.getBooleanExtra("noServer", false),
            sunset = intent.getBooleanExtra("sunset", false),
            pairPolls = intent.getIntExtra("pairPolls", 20),
            longRows = intent.getBooleanExtra("longRows", false),
            kids = intent.getStringExtra("kids"),
            profiles = intent.getStringExtra("profiles"),
            longCategories = intent.getBooleanExtra("longCategories", false),
            guidePage = intent.getIntExtra("guidePage", 0),
            catalog = intent.getStringExtra("catalog"),
        )
    }

    fun http(context: Context, mode: Mode?): OkHttpClient {
        if (mode == null) return OkHttpClient()
        return OkHttpClient.Builder().addInterceptor(Server(context.applicationContext, mode.pairPolls, mode.longRows, mode.kids, mode.profiles, mode.longCategories, mode.guidePage, mode.catalog)).build()
    }

    private class Title(
        val ref: String, val kind: String, val title: String, val year: Int, val genre: String,
        val overview: String, val minutes: Int, val imdb: Double, val art: Int,
    )

    private class Station(
        val ref: String, val title: String, val mark: String, val number: Int, val category: String,
        val shows: List<String>, val art: Int,
    )

    private val films = listOf(
        Title("m-long-light", "movie", "The Long Light", 2024, "Drama", "A lighthouse keeper's last winter on the point, and the letters that keep arriving.", 107, 7.8, 0),
        Title("m-saltmarsh", "movie", "Saltmarsh", 2023, "Mystery", "A tide-table, a missing skiff and a village that would rather not say.", 98, 7.1, 1),
        Title("m-starfall", "movie", "Starfall Drive-In", 2022, "Comedy", "One last summer at the drive-in before the lot is sold.", 94, 7.4, 2),
        Title("m-northbound", "movie", "Northbound", 2021, "Adventure", "Two sisters, one borrowed truck and two thousand miles of road.", 112, 6.9, 3),
        Title("m-quiet-year", "movie", "The Quiet Year", 2020, "Drama", "A small-town orchestra plays on through a year of empty seats.", 101, 7.3, 4),
        Title("m-blue-river", "movie", "Blue River", 2019, "Romance", "A ferry pilot and a mapmaker keep missing each other by one crossing.", 96, 6.8, 5),
        Title("m-kite-clara", "movie", "A Kite for Clara", 2024, "Family", "A girl builds the biggest kite the seaside town has ever seen.", 88, 7.0, 6),
        Title("m-ninth-signal", "movie", "The Ninth Signal", 2023, "Thriller", "A night-shift radio operator hears a call that hasn't happened yet.", 104, 7.2, 7),
    )

    private val shows = listOf(
        Title("s-harbour", "series", "Harbor Lights", 2023, "Drama", "A harbor town's long summer, one family at a time.", 45, 8.0, 8),
        Title("s-marigold", "series", "Marigold Lane", 2024, "Comedy", "Neighbors, hedges and a street party nobody planned.", 30, 7.6, 9),
        Title("s-night-diner", "series", "The Night Shift Diner", 2022, "Drama", "Midnight to six at the only diner on the highway.", 42, 7.9, 10),
    )

    private val all get() = films + shows

    /** Every season's episodes, made up like the rest. */
    private val EPISODES = listOf("Pilot", "High Tide", "The Regatta", "Lamplight", "Fog Bank", "Homecoming")

    /** Home's rows in the server's default order, the channel and trending rows after Continue Watching. */
    private val DEFAULT_HOME_ROWS = listOf(
        "continue_watching", "recent_channels", "favorite_channels", "trending_movies", "trending_shows", "ready_for_you",
        "unfinished_series", "your_channels", "sports_now", "favorites", "top_rated", "new_films", "new_episodes",
        "because_you_watched", "todays_pick",
    )

    /** The person's favorite films and shows (GET /favorites): more than Home's row shows, so it ends in See all. */
    private val favoriteFilms get() = listOf(films[2], films[0], films[4], films[5], films[6], films[1], films[7])
    private val favoriteShows get() = listOf(shows[0], shows[2])

    /** The library's collections, by ref: a name and its titles. */
    private val collections get() = mapOf(
        "col-lights" to ("Lighthouse Stories" to listOf(films[0], films[1], shows[0])),
        "col-night" to ("Night Shift" to listOf(shows[2], films[3])),
    )

    private val stations = listOf(
        Station("ch-harbor", "Harbor 4 News", "H4", 4, "news", listOf("The Evening Report", "Late Headlines", "Overnight News", "Morning Desk"), 11),
        Station("ch-northside", "Northside Sports", "NS", 7, "sports", listOf("Match of the Week", "Highlights", "Replay", "Sports Desk"), 3),
        Station("ch-cinema", "Cinema Classics", "CC", 12, "movies", listOf("Night Train", "The Quiet Year", "Blue River", "Second Feature"), 2),
        Station("ch-coast", "Coastline Weather", "CW", 15, "news", listOf("Coast Forecast", "Tides Tonight", "Weekend Outlook", "Morning Forecast"), 5),
        Station("ch-garden", "Garden & Home", "G&H", 21, "lifestyle", listOf("Window Boxes", "The Potting Shed", "Small Spaces", "Kitchen Garden"), 6),
        Station("ch-kids", "Kite Kids", "KK", 30, "kids", listOf("Paper Boats", "Story Time", "The Puzzle Club", "Drawing Hour"), 9),
        Station("ch-arts", "Stage & Screen", "S&S", 34, "movies", listOf("Opening Night", "The Rehearsal", "Curtain Call", "Matinee Hour"), 1),
        Station("ch-valley", "Valley Country", "VC", 41, "lifestyle", listOf("Barn Dance", "Back Roads", "Porch Songs", "Sunday Social"), 4),
    )

    private val categories = listOf("news" to "News", "sports" to "Sports", "movies" to "Movies", "lifestyle" to "Lifestyle", "kids" to "Kids")

    /** More categories, for a guide whose list runs off the screen (`--ez longCategories true`). */
    private val moreCategories = listOf(
        "documentary" to "Documentaries", "music" to "Music", "local" to "Local", "weather" to "Weather",
        "classics" to "Classics", "comedy" to "Comedy", "travel" to "Travel", "food" to "Food & Cooking",
        "science" to "Science & Nature", "spanish" to "En español", "shopping" to "Shopping", "faith" to "Faith",
    )

    /** A made-up team: name, short name, badge letters and color. */
    private class Team(val name: String, val short: String, val abbr: String, val color: String, val sport: String)

    private val teams = listOf(
        Team("Harbor City Gulls", "Gulls", "HCG", "#2e6f8e", "football"),
        Team("Ridgeback Foxes", "Foxes", "RBF", "#c0573e", "football"),
        Team("Lakeshore Comets", "Comets", "LKC", "#6a4c93", "basketball"),
        Team("Valley Ironworks", "Ironworks", "VIW", "#5b6770", "basketball"),
        Team("Bayview Pilots", "Pilots", "BVP", "#35508f", "hockey"),
        Team("Summit Elks", "Elks", "SME", "#8e3b4f", "hockey"),
        Team("Northgate Owls", "Owls", "NGO", "#3f7d4e", "soccer"),
        Team("Mesa Rattlers", "Rattlers", "MSR", "#b8862b", "soccer"),
    )

    private class Server(private val context: Context, private val approveAfter: Int, private val longRows: Boolean = false, private val kids: String? = null, private val profiles: String? = null, longCategories: Boolean = false, private val guidePage: Int = 0, private val catalog: String? = null) : Interceptor {
        private val requests = PlaybackLog().also { it.preferencesOffline = catalog == "offlinePreferences"; playback = it }
        private val noChannels = catalog in listOf("noLive", "empty", "onlyDvr")
        /** The guide's categories: the demo's, and with longCategories a dozen more. */
        private val categories = if (longCategories) Demo.categories + moreCategories else Demo.categories
        /** With [profiles]: the profile the request's session is on, from its token ("~pr_sam"). */
        private val asProfile = ThreadLocal<String?>()
        private var pairPolls = 0
        private var episodeAttempts = 0
        /** One name longer than its line, in the long lineup and with no logo: the guide's strip shortens it to fit the hint. */
        private val LONG_CHANNEL = "Cinema Classics and Community Access Television for Greater Harbor Valley and the Islands"
        /** Series rules made here: id to channel and title. The guide marks what they cover, as a server does. */
        /** Titles by channel and start, of every airing listed: the lineup moves on every ten minutes, under an open dialog too. */
        private val listed = java.util.concurrent.ConcurrentHashMap<Pair<String, String>, String>()
        private val seriesRules = java.util.concurrent.ConcurrentHashMap<String, Pair<String, String>>()
            .apply { if (catalog == "rules") put("weekly", "ch-harbor" to "The Evening Report") }
        /** Morgan's PIN with [kids] (null: none yet); PUT /me/pin sets it. */
        private var morganPin: String? = if (kids == "pin" || kids == "grownup") DEMO_PIN else null
        /** Whose access token the request on this thread carries: Sam's (the Kids profile), else Morgan's. */
        private val asSam = ThreadLocal.withInitial { false }
        private val sam: Boolean get() = asSam.get() == true
        /** The channels the guide lists: with longRows, five times the demo's (copies numbered a hundred on). */
        private val lineup: List<Station> by lazy {
            if (!longRows) stations else (1..(if (catalog == "deepNews") 15 else 5)).flatMap { n ->
                stations.map { s -> if (n == 1) s else Station("${s.ref}~$n", if (n == 3 && s.ref == "ch-cinema") LONG_CHANNEL else "${s.title} $n", s.mark, s.number + 100 * (n - 1), s.category, s.shows, s.art) }
            }
        }
        /** The person's guide categories (id to hidden), in their order; empty until edited, as a real server keeps them. */
        private var guideCategories: List<Pair<String, Boolean>> = emptyList()
        // The sports choices, kept while the app runs, as the server keeps them.
        private var hideScores = false
        private var clockPreference = ""
        // The profile's languages (a newer server's ordered lists and the automatic subtitle choice).
        private var audioLanguages = listOf("eng")
        private var subtitleLanguages = listOf<String>()
        private var subtitlesMode = "auto"
        private var followed = mutableListOf("Harbor City Gulls", "Summit Elks", "Northgate Owls")
        /** The person's Home rows, as a server that knows the channel and trending rows resolves them (its default order). */
        private var homeRows: List<Pair<String, Boolean>> = DEFAULT_HOME_ROWS.map { it to false }
        /** The person's favorite titles, newest first: a title page's Favorite button changes them while the app runs. */
        private val favoriteRefs = (favoriteFilms + favoriteShows).map { it.ref }.toMutableList()
        private val myFavoriteFilms get() = synchronized(favoriteRefs) { favoriteRefs.mapNotNull { r -> films.firstOrNull { it.ref == r } } }
        private val myFavoriteShows get() = synchronized(favoriteRefs) { favoriteRefs.mapNotNull { r -> shows.firstOrNull { it.ref == r } } }

        override fun intercept(chain: Interceptor.Chain): Response {
            val req = chain.request()
            val url = req.url
            if (!url.toString().startsWith(SERVER)) return chain.proceed(req)
            val sent = req.body?.let { b -> okio.Buffer().also { b.writeTo(it) }.readUtf8() }
            asSam.set(req.header("Authorization")?.endsWith("-sam") == true || (sent?.contains("demo-refresh-sam") == true))
            asProfile.set(
                req.header("Authorization")?.substringAfter("~", "")?.ifEmpty { null }
                    ?: sent?.let { Regex("demo-refresh~(pr_[a-z]+)").find(it)?.groupValues?.get(1) },
            )
            if (profiles != null && url.encodedPath == "/api/v1/profiles/switch" && switchOffline) throw java.io.IOException("demo: offline")
            profileAnswer(req.method, url.encodedPath, sent)?.let { (status, body) ->
                return Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(status).message("OK")
                    .body(body.toString().toResponseBody("application/json".toMediaType())).build()
            }
            val (status, type, body) = answer(req.method, url.encodedPath, { url.queryParameter(it) }, sent)
            return Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(status).message("OK")
                .body(body.toResponseBody(type.toMediaType())).build()
        }

        private fun ok(json: Any) = Triple(200, "application/json", json.toString().toByteArray())

        private fun err(status: Int, code: String, message: String) = status to JSONObject(mapOf("error" to JSONObject(mapOf("code" to code, "message" to message))))

        private fun profileJson(p: io.github.reeltinee.app.api.HouseholdProfile) = JSONObject().apply {
            put("id", p.id); put("name", p.name); put("kind", p.kind); put("avatar", p.avatar ?: JSONObject.NULL); put("color", p.color)
            put("pin_set", p.pinSet); put("created_at", "2026-12-12T09:00:00Z")
            p.kidsLimits?.let { put("kids_limits", JSONObject(mapOf("max_age" to it.maxAge, "allow_unrated" to it.allowUnrated, "live_categories" to JSONArray(it.liveCategories)))) }
        }

        private fun pinOf(sent: String?, field: String): String? =
            sent?.let { runCatching { JSONObject(it).optString(field).ifEmpty { null } }.getOrNull() }

        private fun meJson(p: io.github.reeltinee.app.api.HouseholdProfile) = JSONObject().apply {
            put("id", "u1"); put("username", "sam"); put("display_name", "Sam Rivera"); put("kids", p.kids); put("pin_set", p.pinSet)
            put("household", JSONObject(mapOf("id" to "hh_demo", "name" to "The Rivera household")))
            put("profile", profileJson(p))
            put("permissions", JSONObject(mapOf("manage_profiles" to !p.kids, "record" to !p.kids, "keep" to !p.kids, "report_problems" to !p.kids, "admin" to false)))
            put("grant", if (profiles == "kids") "kids" else "household")
        }

        /**
         * The profiles contract's endpoints for [profiles] (server/docs/profiles.md): the
         * switch's three PIN rules, the grown-up PIN check, `/me` per profile, and the kids
         * lock on sign-out. Null: not one of them (the catalog answers).
         */
        private fun profileAnswer(method: String, path: String, sent: String?): Pair<Int, JSONObject>? {
            val mode = profiles ?: return null
            val active = demoProfiles.firstOrNull { it.id == asProfile.get() } ?: demoProfiles.first { it.id == household(Mode(true, false, false, profiles = mode))!!.activeProfileId }
            val off = mode == "off"
            fun token(id: String) = JSONObject(mapOf("access_token" to "demo-access~$id", "refresh_token" to "demo-refresh~$id", "expires_in" to 900))
            return when ("$method $path") {
                "GET /api/v1/server" -> 200 to JSONObject(mapOf("name" to "Reeltinee", "version" to "v1.19.0", "api_version" to "1", "sign_in" to JSONArray(listOf("pairing")), "capabilities" to JSONArray(if (off) emptyList() else listOf("profiles"))))
                "POST /api/v1/auth/refresh" -> 200 to token(active.id)
                "GET /api/v1/me" -> 200 to meJson(active)
                "POST /api/v1/me/pin/verify" -> if (!active.pinSet || pinOf(sent, "pin") == DEMO_PIN) 204 to JSONObject() else err(403, "wrong_pin", "Wrong PIN.")
                "PUT /api/v1/me/pin" -> 204 to JSONObject()
                "POST /api/v1/auth/logout" -> when {
                    !active.kids -> 204 to JSONObject()
                    pinOf(sent, "grown_up_pin") == null -> err(403, "grown_up_pin_required", "Leaving a kids profile needs a grown-up's PIN.")
                    pinOf(sent, "grown_up_pin") != DEMO_PIN -> err(403, "wrong_pin", "Wrong PIN.")
                    else -> 204 to JSONObject()
                }
                "GET /api/v1/profiles" -> if (off) err(404, "profiles_off", "Profiles are off.") else 200 to JSONObject(mapOf(
                    "household" to JSONObject(mapOf("id" to "hh_demo", "name" to "The Rivera household")),
                    "profiles" to JSONArray(visible(mode).map(::profileJson)),
                    "active_profile_id" to active.id,
                    "grant" to if (mode == "kids") "kids" else "household",
                ))
                "POST /api/v1/profiles/grown-up-pin/verify" -> if (pinOf(sent, "pin") == DEMO_PIN) 204 to JSONObject() else err(403, "wrong_pin", "Wrong PIN.")
                "POST /api/v1/profiles/switch" -> {
                    val target = visible(mode).firstOrNull { it.id == pinOf(sent, "profile_id") }
                        ?: return err(if (demoProfiles.any { it.id == pinOf(sent, "profile_id") }) 403 else 404, "profile_not_found", "No such profile.")
                    val pin = pinOf(sent, "pin")
                    when {
                        !target.kids && target.pinSet && pin == null -> err(403, "pin_required", "Enter the PIN.")
                        !target.kids && target.pinSet && pin != DEMO_PIN -> err(403, "wrong_pin", "Wrong PIN.")
                        target.pinSet -> 200 to token(target.id).put("user", meJson(target))
                        active.kids && target.id != active.id && !(mode == "kids" && target.kids) && pin == null ->
                            err(403, "grown_up_pin_required", "Leaving a kids profile needs a grown-up's PIN.")
                        active.kids && target.id != active.id && !(mode == "kids" && target.kids) && pin != DEMO_PIN -> err(403, "wrong_pin", "Wrong PIN.")
                        else -> 200 to token(target.id).put("user", meJson(target))
                    }
                }
                else -> null
            }
        }

        private fun answer(method: String, path: String, q: (String) -> String?, sent: String?): Triple<Int, String, ByteArray> {
            if (path.startsWith("/fixture-art/")) return Triple(200, "image/png", art(path))
            // Team logos (server 1.18.0): drawn for every team but the Rattlers, whose logo the server
            // "can't get" (404, a transparent placeholder), so the card shows their letters.
            if (path.startsWith("/api/v1/sports/logos/")) {
                val abbr = path.substringAfterLast('/').substringBefore(".png").uppercase()
                val team = teams.firstOrNull { it.abbr == abbr }
                val size = q("size")?.toIntOrNull() ?: 128
                if (team == null || team.abbr == "MSR") return Triple(404, "image/png", png(Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)))
                return Triple(200, "image/png", png(teamLogo(team, size)))
            }
            if (method == "DELETE" && path.startsWith("/api/v1/playback/")) requests.stops.add(path.substringAfterLast('/'))
            if (method == "GET" && path == "/api/v1/dvr/recordings") requests.lookupGate?.await(10, java.util.concurrent.TimeUnit.SECONDS)
            val parts = path.split('/').filter { it.isNotEmpty() }
            if (method == "DELETE" && path.startsWith("/api/v1/recording-series/")) seriesRules.remove(parts[3])
            if (method == "DELETE" && (path.startsWith("/api/v1/recordings/") || path.startsWith("/api/v1/recording-series/"))) return Triple(204, "application/json", ByteArray(0))
            if (method == "POST" && path.startsWith("/api/v1/recordings/") && path.endsWith("/stop")) {
                return ok(JSONObject(mapOf("id" to parts[3], "title" to "Recording", "state" to "stopped")))
            }
            when ("$method $path") {
                "GET /api/v1/server" -> return ok(JSONObject(mapOf("name" to "Reeltinee", "version" to "v1.0.0", "api_version" to "1", "sign_in" to JSONArray(listOf("pairing")))))
                "POST /api/v1/auth/pair/start" -> {
                    pairPolls = 0
                    return ok(JSONObject(mapOf("code" to "RLTN-4823", "device_secret" to "demo-secret", "expires_in" to 600, "interval" to 2)))
                }
                "POST /api/v1/auth/pair/lookup" -> return ok(JSONObject(mapOf(
                    "device_name" to "Demo TV", "device_kind" to "androidtv", "expires_in" to 600,
                )))
                "POST /api/v1/auth/pair/approve" -> {
                    pairPolls = approveAfter
                    return ok(JSONObject())
                }
                "POST /api/v1/auth/pair/poll" -> {
                    pairPolls++
                    // By default about 40 s, long enough to see (and screenshot) the code.
                    if (pairPolls < approveAfter) return ok(JSONObject(mapOf("status" to "pending")))
                    return ok(JSONObject(mapOf("status" to "approved", "access_token" to "demo-access", "refresh_token" to "demo-refresh", "expires_in" to 900, "user" to JSONObject(mapOf("id" to "u1", "username" to "demo", "display_name" to "Morgan")))))
                }
                "POST /api/v1/auth/refresh" -> {
                    val who = if (sam) "-sam" else ""
                    return ok(JSONObject(mapOf("access_token" to "demo-access$who", "refresh_token" to "demo-refresh$who", "expires_in" to 900)))
                }
                "POST /api/v1/auth/logout" -> return ok(JSONObject())
                "GET /api/v1/me" -> return ok(
                    if (sam) JSONObject(mapOf("id" to "u2", "username" to "sam", "display_name" to "Sam", "kids" to true, "pin_set" to false)).apply {
                        if (catalog in listOf("onlyDvr", "recordingsOnly")) put("library", "not_connected")
                    }
                    else JSONObject(mapOf("id" to "u1", "username" to "demo", "display_name" to "Morgan", "new_member" to (catalog == "firstRun"), "library" to (if (catalog in listOf("noLibrary", "empty", "recordingsOnly", "onlyDvr")) "not_connected" else "connected"), "pin_set" to (morganPin != null))).apply {
                        if (catalog == "viewer") put("permissions", JSONObject().put("record", false))
                    },
                )
                "POST /api/v1/me/pin/verify" -> {
                    val pin = sent?.let { runCatching { JSONObject(it).optString("pin") }.getOrNull() }
                    if (kids == null || sam || morganPin == null || pin == morganPin) return Triple(204, "application/json", ByteArray(0))
                    return Triple(403, "application/json", JSONObject(mapOf("error" to JSONObject(mapOf("code" to "wrong_pin", "message" to "Wrong PIN.")))).toString().toByteArray())
                }
                "PUT /api/v1/me/pin" -> {
                    if (kids != null && !sam) morganPin = sent?.let { runCatching { JSONObject(it).optString("pin").ifEmpty { null } }.getOrNull() }
                    return Triple(204, "application/json", ByteArray(0))
                }
                "GET /api/v1/home" -> {
                    if (catalog == "loading") homeGate?.await(30, java.util.concurrent.TimeUnit.SECONDS)
                    if (catalog == "failed") return Triple(503, "application/json", ByteArray(0))
                    return ok(home())
                }
                "GET /api/v1/sports" -> return ok(sports(q("live") == "1", q("finals") == "1"))
                "GET /api/v1/sports/teams" -> return ok(JSONObject(mapOf("teams" to JSONArray(teams.map { t ->
                    JSONObject(mapOf("name" to t.name, "abbr" to t.abbr, "color" to t.color, "sport" to t.sport, "league" to league(t.sport), "followed" to (t.name in followed), "logo" to logoPath(t)))
                }))))
                "GET /api/v1/sports/stats" -> return ok(JSONObject(mapOf("event" to (q("event") ?: ""), "stats" to JSONArray(listOf(
                    stat("Total yards", "312", "268", 0.54), stat("Possession", "58%", "42%", 0.58),
                    stat("Turnovers", "1", "2", 0.33), stat("3rd down", "6/10", "4/9", 0.55),
                )))))
                "GET /api/v1/recordings" -> if (catalog == "empty") return ok(JSONObject().put("recordings", JSONArray()))
                    else if (catalog == "failedRecordings") return Triple(503, "application/json", ByteArray(0)) else return ok(JSONObject(mapOf("recordings" to JSONArray(listOf(
                    JSONObject(mapOf("id" to "r1", "can_delete" to true, "item" to films[4].ref, "title" to "Tidewater Live", "subtitle" to "Saturday night", "channel_name" to stations[0].title, "channel_image" to "/fixture-art/logo/${stations[0].ref}", "state" to "finished", "duration_ms" to 3_600_000, "position_ms" to 900_000)),
                    JSONObject(mapOf("id" to "r2", "can_delete" to false, "item" to films[6].ref, "title" to "The Coastline Hour", "channel_name" to stations[1].title, "channel_image" to "/fixture-art/logo/${stations[1].ref}", "state" to "finished", "duration_ms" to 3_600_000)),
                )))))
                // The DVR: everyone records, series allowed, and Stop keeps what was recorded.
                "GET /api/v1/recording-series" -> {
                    ruleLookups.incrementAndGet()
                    return ok(JSONObject(mapOf("series" to JSONArray(seriesRules.map { (id, rule) -> seriesRule(id, rule.second) }))))
                }
                "GET /api/v1/dvr" -> if (catalog == "noDvr") return ok(JSONObject().put("enabled", false))
                else if (catalog == "failedDvr") return Triple(503, "application/json", ByteArray(0)) else return ok(JSONObject(mapOf("enabled" to true, "can_record" to true, "series" to true, "visibility" to "shared", "stop" to true)))
                "POST /api/v1/recordings" -> {
                    val ask = JSONObject(sent ?: "{}")
                    val rec = JSONObject(mapOf("id" to "r${System.nanoTime()}", "title" to "Recording", "channel" to ask.optString("channel"), "state" to "scheduled"))
                    if (ask.has("series")) {
                        val channel = ask.optString("channel")
                        val title = listed[channel to ask.optString("start")]
                            ?: return Triple(404, "application/json", """{"error":{"code":"programme_not_found","message":"The guide has no such program."}}""".toByteArray())
                        val id = "s${System.nanoTime()}"
                        seriesRules[id] = channel to title
                        return ok(JSONObject(mapOf("series" to seriesRule(id, title), "warnings" to JSONArray())))
                    }
                    return ok(JSONObject(mapOf("recording" to rec, "warnings" to JSONArray())))
                }
                "GET /api/v1/categories" -> {
                    // The person's order (one the list leaves out goes last here), hidden ones only with all=true.
                    val all = q("all") == "true"
                    val hidden = guideCategories.toMap()
                    val order = guideCategories.map { it.first }.filter { id -> categories.any { it.first == id } } +
                        categories.map { it.first }.filter { id -> guideCategories.none { it.first == id } }
                    val list = order.mapNotNull { id -> categories.firstOrNull { it.first == id } }.filter { all || hidden[it.first] != true }
                    return ok(JSONObject(mapOf("categories" to JSONArray(list.map {
                        JSONObject(mapOf("id" to it.first, "name" to it.second, "items" to lineup.count { s -> s.category == it.first }, "source" to JSONObject(mapOf("id" to "s", "name" to "Demo")))).apply {
                            if (all) put("hidden", hidden[it.first] == true)
                        }
                    }))))
                }
                "GET /api/v1/me/preferences" -> {
                    if (requests.preferencesOffline) return Triple(503, "application/json", ByteArray(0))
                    return ok(preferences())
                }
                "PATCH /api/v1/me/preferences" -> {
                    val ask = JSONObject(sent ?: "{}")
                    if (ask.has("guide_categories")) {
                        val list = ask.optJSONArray("guide_categories")
                        guideCategories = if (list == null) emptyList() else (0 until list.length()).map { i ->
                            val c = list.getJSONObject(i)
                            c.getString("id") to c.optBoolean("hidden", false)
                        }.distinctBy { it.first }
                    }
                    if (ask.has("home_rows")) {
                        val list = ask.optJSONArray("home_rows")
                        val saved = if (list == null) emptyList() else (0 until list.length()).map { i ->
                            val r = list.getJSONObject(i)
                            r.getString("id") to r.optBoolean("hidden", false)
                        }.filter { it.first in DEFAULT_HOME_ROWS }.distinctBy { it.first }
                        // As the server does: a row the list leaves out comes back, shown.
                        homeRows = saved + DEFAULT_HOME_ROWS.filter { id -> saved.none { it.first == id } }.map { it to false }
                    }
                    if (ask.has("clock")) clockPreference = ask.getString("clock")
                    if (ask.has("sports_hide_scores")) hideScores = ask.getBoolean("sports_hide_scores")
                    ask.optJSONArray("audio_languages")?.let { list -> audioLanguages = (0 until list.length()).map { list.getString(it) }.take(4) }
                    ask.optJSONArray("subtitle_languages")?.let { list -> subtitleLanguages = (0 until list.length()).map { list.getString(it) }.take(4) }
                    ask.optString("subtitles").takeIf { it in listOf("off", "on", "auto") }?.let { subtitlesMode = it }
                    ask.optJSONArray("sports_teams")?.let { list -> followed = (0 until list.length()).map { list.getJSONObject(it).getString("name") }.toMutableList() }
                    return ok(preferences())
                }
                "GET /api/v1/guide" -> {
                    val all = if (noChannels) emptyList() else
                        q("category")?.let { c -> lineup.filter { it.category == c } } ?: lineup
                    // With guidePage, pages of that many: the cursor is where the next one starts.
                    val at = q("cursor")?.toIntOrNull() ?: 0
                    if (at > 0) requests.guideGate?.await(30, java.util.concurrent.TimeUnit.SECONDS)
                    val ordered = if (catalog == "lateChannel") all.sortedBy { it.ref == "ch-harbor" } else all
                    val rows = if (guidePage > 0) ordered.drop(at).take(guidePage) else ordered
                    val next = if (guidePage > 0 && at + guidePage < all.size) "${at + guidePage}" else null
                    if (next == null && at > 0) requests.finalGuidePage = true
                    return ok(JSONObject(mapOf("from" to stamp(halfHour()), "to" to stamp(halfHour() + 8 * 3600), "next" to next, "channels" to JSONArray(rows.map { JSONObject(mapOf("channel" to channel(it), "programmes" to JSONArray(programmes(it)), "recordable" to true)) }))))
                }
                "GET /api/v1/library/landing" -> {
                    if (catalog == "failedLanding") return Triple(503, "application/json", ByteArray(0))
                    val pool = when (q("kind")) { "series" -> shows; "movie" -> films; else -> all }
                    val genres = pool.groupBy { it.genre }.toSortedMap()
                    // Stream now: Top rated to stream (the library's) and one curated list (Home's Featured lists);
                    // two collections (Home's Collections row).
                    val streamNow = listOf(
                        JSONObject(mapOf("id" to "stream_top_rated", "title" to "Top rated to stream", "items" to JSONArray(pool.take(3).map(::item)))),
                        JSONObject(mapOf("id" to "stream_drama", "title" to "Drama to stream", "items" to JSONArray(pool.filter { it.genre == "Drama" }.map(::item)))),
                        JSONObject(mapOf("id" to "stream_source_1", "title" to "Holiday Classics", "items" to JSONArray(listOf(films[2], films[0], films[5]).map(::item)))),
                    )
                    return ok(JSONObject(mapOf(
                        "genres" to JSONArray(genres.map { (g, list) -> JSONObject(mapOf("name" to g, "count" to list.size, "image" to poster(list[0]))) }),
                        "favorites_count" to myFavoriteFilms.size + myFavoriteShows.size,
                        "stream_now" to JSONArray(streamNow),
                        "coming_soon" to JSONObject(mapOf("id" to "coming_soon", "title" to "Coming soon", "items" to JSONArray(pool.takeLast(2).map(::item)))),
                        "collections" to JSONArray(collections.map { (ref, c) -> JSONObject(mapOf("ref" to ref, "name" to c.first, "count" to c.second.size, "owned_count" to c.second.size, "images" to JSONArray(c.second.take(3).map(::poster)))) }),
                    )))
                }
                "GET /api/v1/favorites" -> {
                    if (q("kind") == "channel") {
                        val saved = if (noChannels || catalog == "firstRun") emptyList()
                            else listOf(0, 3, 4).filterNot { it == 0 && catalog == "removedChannel" }.map { channelNow(stations[it]) }
                        return ok(JSONObject(mapOf("items" to JSONArray(saved))))
                    }
                    val list = if (catalog == "emptySaved" || catalog == "onlyDvr") emptyList() else when (q("kind")) { "movie" -> myFavoriteFilms; "series" -> myFavoriteShows; else -> synchronized(favoriteRefs) {
                        val titles = films + shows
                        favoriteRefs.mapNotNull { ref -> titles.find { it.ref == ref } } +
                            if (catalog == "manySaved") titles.filterNot { it.ref in favoriteRefs } else emptyList()
                    } }
                    return ok(JSONObject(mapOf("items" to JSONArray(list.map(::item)))))
                }
                "GET /api/v1/movies" -> {
                    if (catalog == "sparse" && q("limit") == "60" && q("cursor") == null) {
                        return ok(page(listOf(films[3])).put("next", "next"))
                    }
                    return ok(page(filtered(films, q("genre"))))
                }
                "GET /api/v1/collections/col-lights", "GET /api/v1/collections/col-night" -> {
                    if (catalog == "failedCollection") return Triple(503, "application/json", ByteArray(0))
                    val ref = path.substringAfterLast('/')
                    val (name, titles) = collections.getValue(ref)
                    return ok(JSONObject(mapOf(
                        "ref" to ref, "name" to name, "count" to titles.size, "owned_count" to titles.size, "images" to JSONArray(titles.take(3).map(::poster)),
                        "backdrop" to wide(titles[0].art), "overview" to "Every ${name.lowercase()} title on this server, in order.", "items" to JSONArray(titles.map(::item)),
                    )))
                }
                "GET /api/v1/series" -> return ok(page(filtered(shows, q("genre"))))
                "GET /api/v1/search" -> {
                    val text = (q("q") ?: "").lowercase()
                    return ok(page(all.filter { it.title.lowercase().contains(text) }))
                }
                "POST /api/v1/playback" -> {
                    // The demo clip stands in for any title: the ticket starts where the title was asked
                    // from (as an HLS session started part-way does), and lasts as long as the title.
                    val ask = JSONObject(sent ?: "{}")
                    val ref = ask.optString("item")
                    val t = all.firstOrNull { it.ref == ref }
                    val live = lineup.any { it.ref == ref } && !ask.has("catchup")
                    val ticket = "t${System.nanoTime()}"
                    requests.starts.add(ticket to ref)
                    if (live) liveStarts.incrementAndGet()
                    val start = ask.optLong("start_ms", 0)
                    if (!live) lastTitleStart = ref to start
                    return ok(JSONObject(mapOf("id" to ticket, "method" to "direct", "url" to "asset:///demo/clip.mp4", "live" to live)).apply {
                        if (!live) {
                            // The clip runs 30 s: a title asked from part-way starts 10 s into it, so -10 s has room.
                            put("start_offset_ms", (start - 10_000).coerceAtLeast(0))
                            put("start_ms", start)
                            put("duration_ms", (t?.minutes ?: 45) * 60_000L)
                            // An episode whose intro auto-skips (server 1.16.0): 7 s to 12 s of the 30 s clip.
                            if (ref == "demo-intro") {
                                put("segments", JSONArray(listOf(JSONObject(mapOf("type" to "intro", "start_ms" to 7_000, "end_ms" to 12_000)))))
                                put("auto_skip", JSONArray(listOf("intro")))
                            }
                        }
                    })
                }
            }
            if (parts.size >= 4 && parts[2] == "playback") return ok(JSONObject(mapOf("offset_ms" to 0, "restarted" to false)))
            if (parts.size == 4 && parts[2] == "items") episodeDetail(parts[3])?.let { return ok(it) }
            if (parts.size >= 4 && parts[2] == "items") {
                val ref = parts[3]
                // A long row's copy ("ref~2") is its title.
                val t = all.firstOrNull { it.ref == ref.substringBefore('~') }
                when (parts.getOrNull(4)) {
                    null -> if (t != null) return ok(detail(t))
                    "similar" -> if (t != null) return ok(page(all.filter { it.ref != ref && it.kind == t.kind }.take(6)))
                    "favorite" -> {
                        if (t != null) synchronized(favoriteRefs) {
                            favoriteRefs.remove(t.ref)
                            if (method == "PUT") favoriteRefs.add(0, t.ref)
                        }
                        return ok(JSONObject())
                    }
                    "played" -> return ok(JSONObject())
                    "next" -> return ok(JSONObject())
                }
            }
            if (parts.size >= 5 && parts[2] == "series" && parts[4] == "seasons") {
                val show = shows.firstOrNull { it.ref == parts[3] }
                if (show != null && parts.size == 5) {
                    return ok(JSONObject(mapOf("items" to JSONArray((1..2).map { n -> JSONObject(mapOf("ref" to "${show.ref}-s$n", "kind" to "season", "title" to "Season $n", "number" to n, "parent" to show.ref, "image" to poster(show))) }))))
                }
                if (show != null && parts.size == 7) {
                    if (catalog == "retryEpisodes" && episodeAttempts++ == 0) return Triple(503, "application/json", ByteArray(0))
                    val season = parts[5].substringAfterLast("-s").toIntOrNull() ?: 1
                    return ok(JSONObject(mapOf("items" to JSONArray(EPISODES.mapIndexed { i, name ->
                        JSONObject(mapOf("ref" to "${parts[5]}-e${i + 1}", "kind" to "episode", "title" to name, "number" to i + 1, "parent" to parts[5], "image" to wide(show.art + i), "duration_ms" to show.minutes * 60_000, "position_ms" to episodePosition(show, season, i + 1)))
                    }))))
                }
            }
            if (parts.size == 5 && parts[2] == "channels" && parts[4] == "now") {
                val s = lineup.firstOrNull { it.ref == parts[3] }
                if (s != null) {
                    val list = programmes(s)
                    val now = Instant.now()
                    val i = list.indexOfFirst { Instant.parse(it.getString("start")) <= now && now < Instant.parse(it.getString("stop")) }
                    val out = JSONObject(mapOf("channel" to channel(s)))
                    if (i >= 0) {
                        out.put("now", list[i])
                        list.getOrNull(i + 1)?.let { out.put("next", it) }
                    }
                    return ok(out)
                }
            }
            return Triple(404, "application/json", """{"error":{"code":"not_found","message":"Not in the demo catalogue."}}""".toByteArray())
        }

        private fun preferences() = JSONObject(mapOf(
            "hidden_channels" to JSONArray(requests.hidden),
            "subtitle_language" to subtitleLanguages.firstOrNull().orEmpty(),
            "subtitle_languages" to JSONArray(subtitleLanguages),
            "audio_language" to audioLanguages.firstOrNull().orEmpty(),
            "audio_languages" to JSONArray(audioLanguages),
            "subtitles" to subtitlesMode,
            "clock" to clockPreference,
            "home_rows" to JSONArray(homeRows.map { JSONObject(mapOf("id" to it.first, "hidden" to it.second)) }),
            "guide_categories" to JSONArray(guideCategories.map { JSONObject(mapOf("id" to it.first, "hidden" to it.second)) }),
            "sports_hide_scores" to hideScores,
            "sports_teams" to JSONArray(teams.filter { it.name in followed }.map { JSONObject(mapOf("name" to it.name, "abbr" to it.abbr, "color" to it.color, "sport" to it.sport)) }),
        ))

        private fun league(sport: String) = when (sport) {
            "football" -> "Pro Football"
            "basketball" -> "Pro Basketball"
            "hockey" -> "Pro Hockey"
            else -> "Soccer"
        }

        private fun stat(label: String, away: String, home: String, share: Double) =
            JSONObject(mapOf("label" to label, "away" to away, "home" to home, "away_share" to share))

        /**
         * The sports view: four games live (three with scores, one the guide alone found) and three
         * later, on the demo's channels. The teams are made up, as in the design's pictures.
         */
        private fun sports(liveOnly: Boolean, finals: Boolean = false): JSONObject {
            val now = Instant.now().epochSecond / 60 * 60
            fun side(i: Int, score: String?, winner: Boolean = false) = JSONObject(mapOf("name" to teams[i].name, "short" to teams[i].short, "abbr" to teams[i].abbr, "color" to teams[i].color, "followed" to (teams[i].name in followed), "logo" to logoPath(teams[i]))).apply {
                if (score != null) put("score", score)
                if (winner) put("winner", true)
            }
            fun on(station: Int, title: String, start: Long, catchup: Boolean = false) = JSONObject(mapOf(
                "channel" to channel(stations[station]), "title" to title, "start" to stamp(start), "stop" to stamp(start + 3 * 3600), "live" to (start <= now),
            )).apply { if (catchup) put("catchup", true) }
            fun game(id: String, a: Int, b: Int, start: Long, state: String, scores: Pair<String, String>?, detail: String?, clock: String?, period: Int, channels: List<JSONObject>) =
                JSONObject(mapOf(
                    "id" to id, "sport" to teams[a].sport, "league" to league(teams[a].sport), "start" to stamp(start), "stop" to stamp(start + 3 * 3600),
                    "state" to state, "home_known" to true, "teams" to JSONArray(listOf(side(a, scores?.first), side(b, scores?.second))),
                    "followed" to (teams[a].name in followed || teams[b].name in followed), "channels" to JSONArray(channels),
                )).apply {
                    if (scores != null) { put("scored", true); put("event", "demo/$id") }
                    detail?.let { put("detail", it) }
                    clock?.let { put("clock", it) }
                    if (period > 0) put("period", period)
                }
            val tomorrow = java.time.LocalDate.now().plusDays(1).atTime(13, 0).atZone(java.time.ZoneId.systemDefault()).toEpochSecond()
            val live = listOf(
                game("g1", 0, 1, now - 5400, "live", if (catalog == "bigScores") "128" to "117" else "24" to "17", "Q3 · 4:12", "4:12", 3, listOf(on(1, "Sunday Football: Gulls at Foxes", now - 5400), on(0, "Gulls at Foxes (regional)", now - 5400))),
                game("g2", 2, 3, now - 3600, "live", "51" to "58", "2nd · 6:40", "6:40", 2, listOf(on(6, "Comets at Ironworks", now - 3600))),
                game("g3", 4, 5, now - 2700, "live", "1" to "1", "P2 · 11:05", "11:05", 2, listOf(on(3, "Pilots at Elks", now - 2700), on(7, "Hockey Night", now - 2700))),
                game("g4", 6, 7, now - 2400, "live", null, null, null, 0, listOf(on(4, "Owls at Rattlers", now - 2400))),
            )
            val later = listOf(
                game("g5", 2, 5, now + 7200, "pre", null, null, null, 0, listOf(on(6, "Comets at Elks", now + 7200))),
                game("g6", 6, 4, now + 10800, "pre", null, null, null, 0, listOf(on(4, "Owls at Pilots", now + 10800))),
                game("g7", 0, 7, maxOf(tomorrow, now + 14400), "pre", null, null, null, 0, listOf(on(1, "Gulls at Rattlers", maxOf(tomorrow, now + 14400)))),
            )
            val games = if (liveOnly) live else live + later
            return JSONObject(mapOf(
                "scores_source" to "demo", "sports" to JSONArray(listOf("football", "basketball", "hockey", "soccer")), "games" to JSONArray(games),
            )).apply {
                if (!finals) return@apply
                // Finals: the games over, most recent first; the first replays from the start, the second wasn't kept.
                fun final(id: String, a: Int, b: Int, start: Long, scores: Pair<String, String>, detail: String, channels: List<JSONObject>) =
                    JSONObject(mapOf(
                        "id" to id, "sport" to teams[a].sport, "league" to league(teams[a].sport), "start" to stamp(start), "stop" to stamp(start + 3 * 3600),
                        "state" to "post", "detail" to detail, "home_known" to true, "scored" to true, "event" to "demo/$id",
                        "teams" to JSONArray(listOf(side(a, scores.first, scores.first.toInt() > scores.second.toInt()), side(b, scores.second, scores.second.toInt() > scores.first.toInt()))),
                        "followed" to (teams[a].name in followed || teams[b].name in followed), "channels" to JSONArray(channels),
                    ))
                put("finals", JSONArray(listOf(
                    final("f1", 5, 4, now - 6 * 3600, "3" to "2", "Final/OT", listOf(on(7, "Elks at Pilots", now - 6 * 3600, catchup = true), on(3, "Hockey Tonight", now - 6 * 3600))),
                    final("f2", 7, 6, now - 20 * 3600, "0" to "2", "FT", listOf(on(4, "Rattlers at Owls", now - 20 * 3600))),
                )))
            }
        }

        private fun filtered(list: List<Title>, genre: String?) = if (genre.isNullOrEmpty()) list else list.filter { it.genre == genre }
        private fun page(list: List<Title>) = JSONObject(mapOf("items" to JSONArray(list.map(::item)).let { if (longRows) longer(it) else it }))
        private fun poster(t: Title) = if (catalog == "plainPosters" || catalog == "rtlTitles") "/fixture-art/poster/${t.art}" else "/fixture-art/poster/${t.art}/${t.ref}"
        private fun wide(art: Int) = "/fixture-art/wide/$art"

        private fun item(t: Title) = JSONObject(mapOf("ref" to t.ref, "kind" to t.kind,
            "title" to if (catalog == "rtlTitles" && t.ref == "s-harbour") "האורות של הנמל בלילה ארוך" else t.title, "year" to t.year, "genres" to JSONArray(listOf(t.genre)), "owned" to true, "image" to poster(t), "ratings" to JSONObject(mapOf("imdb" to t.imdb))))

        private fun detail(t: Title): JSONObject = item(t).apply {
            if (catalog == "future") put("released", "2099-12-24")
            put("overview", t.overview)
            put("backdrop", wide(t.art))
            put("favorite", synchronized(favoriteRefs) { t.ref in favoriteRefs })
            // The kids lock's demo offers problem reports (a real server leaves them out for kids too): the app hides them for Sam.
            if (kids != null) put("report_issue", true)
            put("directors", JSONArray(listOf("Ana Ruiz")))
            put("cast", JSONArray(listOf("Sam Okafor", "Lena Marsh", "Theo Brandt")))
            // The people with their roles and photos, drawn here; one without a photo shows initials.
            put("people", JSONArray(listOf(
                person("Sam Okafor", "Mara's brother", "actor", 0), person("Lena Marsh", "Mara", "actor", 1),
                person("Ana Ruiz", null, "director", 2), person("Theo Brandt", "The keeper", "actor", null),
            )))
            // Logo art on every other title, as the iPhone app's store fixture has it.
            if (t.art % 2 == 0) put("logo", "/fixture-art/title/${t.ref}")
            if (t.kind == "movie") {
                put("runtime_seconds", t.minutes * 60)
                put("played", false)
                if (t.ref == "m-long-light") put("resume_seconds", t.minutes * 18)
            }
        }

        private fun person(name: String, role: String?, kind: String, face: Int?) = JSONObject(mapOf("name" to name, "kind" to kind)).apply {
            role?.let { put("role", it) }
            face?.let { put("image", "/fixture-art/face/$it") }
        }

        /**
         * Where an episode was left: Harbor Lights' first was watched and its second is part-way
         * (it's Home's Up next), so its page offers "Resume S1 · E2".
         */
        private fun episodePosition(show: Title, season: Int, number: Int): Long {
            if (show.ref != shows[0].ref || season != 1) return 0
            return when (number) {
                1 -> show.minutes * 60_000L
                2 -> show.minutes * 60_000L * 2 / 5
                else -> 0
            }
        }

        /** An episode's details ("<show>-s1-e2"): its story, air date, runtime and where it was left. */
        private fun episodeDetail(ref: String): JSONObject? {
            val m = Regex("^(.+)-s(\\d+)-e(\\d+)$").find(ref) ?: return null
            val show = shows.firstOrNull { it.ref == m.groupValues[1] } ?: return null
            val season = m.groupValues[2].toInt()
            val n = m.groupValues[3].toInt()
            val name = EPISODES.getOrNull(n - 1) ?: return null
            val at = episodePosition(show, season, n)
            val aired = java.time.LocalDate.of(show.year, 3, 4).plusYears(season - 1L).plusWeeks(n - 1L)
            return JSONObject(mapOf(
                "ref" to ref, "kind" to "episode", "title" to name, "number" to n, "season" to season, "parent" to "${show.ref}-s$season",
                "image" to wide(show.art + n - 1), "backdrop" to wide(show.art), "runtime_seconds" to show.minutes * 60,
                "released" to aired.toString(), "overview" to "Episode $n, \"$name\": ${show.overview}",
                "played" to (at >= show.minutes * 60_000L), "resume_seconds" to if (at < show.minutes * 60_000L) at / 1000 else 0,
            ))
        }

        private fun channel(s: Station) = JSONObject(mapOf("ref" to s.ref, "kind" to "channel", "title" to s.title, "number" to s.number)).apply {
            if (s.title != LONG_CHANNEL) put("image", "/fixture-art/logo/${s.ref}")
        }

        private fun halfHour(): Long = Instant.now().epochSecond / 1800 * 1800

        private fun seriesRule(id: String, title: String) = JSONObject(mapOf("id" to id, "title" to title, "mine" to true, "can_delete" to true))

        /** An hour earlier (in the archive), then the station's shows: the first started 20 minutes ago. */
        private fun programmes(s: Station): List<JSONObject> {
            val start = Instant.now().epochSecond / 600 * 600 - 20 * 60 - 3600
            val shows = if (catalog == "longLive" && s.ref == "ch-harbor") listOf(
                "The Evening Report from Harbor City and the Islands",
                "Late Headlines from the Harbor City Newsroom and the Weather Center",
            ) else s.shows
            val titles = listOf("Earlier Today") + shows + shows.map { "$it (Encore)" }
            return titles.mapIndexed { i, title ->
                // Varied lengths so the guide looks like a guide: 30, 60 and 90 minutes.
                val a = start + i * 3600L
                listed[s.ref to stamp(a)] = title
                JSONObject(mapOf("start" to stamp(a), "stop" to stamp(a + 3600), "title" to title, "description" to "${s.title}: $title.", "backdrop" to wide(s.art + i), "image" to wide(s.art + i))).apply {
                    if (i == 0) put("catchup", true)
                    // Like the server's: the state and the rule, not whose it is.
                    seriesRules.entries.firstOrNull { it.value == s.ref to title }?.let { put("recording", JSONObject(mapOf("state" to "series", "series" to it.key))) }
                }
            }
        }

        private fun home(): JSONObject {
            val chans = stations.take(6).map(::channelNow)
            fun watching(t: Title, f: Double) = item(t).apply {
                put("duration_ms", t.minutes * 60_000)
                put("position_ms", (t.minutes * 60_000 * f).toLong())
            }
            val rows = listOf(
                JSONObject(mapOf("id" to "continue_watching", "title" to "Continue watching", "items" to JSONArray(listOf(watching(films[0], 0.3), watching(films[3], 0.6), watching(films[5], 0.15))))),
                JSONObject(mapOf("id" to "up_next", "title" to "Up next", "items" to JSONArray(listOf(JSONObject(mapOf("ref" to "${shows[0].ref}-s1-e2", "kind" to "episode", "title" to "High Tide", "season" to 1, "number" to 2, "series" to shows[0].ref, "series_title" to shows[0].title, "image" to wide(shows[0].art + 1), "duration_ms" to shows[0].minutes * 60_000)))))),
                JSONObject(mapOf("id" to "on_now", "title" to "On now", "items" to JSONArray(chans))),
                // Recordings are Live TV's: the app leaves this row out of Home.
                JSONObject(mapOf("id" to "recordings", "title" to "Recordings", "items" to JSONArray(listOf(item(films[4]))))),
                // A source's trending catalogs, as AIOStreams's shelves come: Home's Trending movies and shows.
                JSONObject(mapOf("id" to "shelf_demo_trending_movie", "title" to "Trending movies", "items" to JSONArray(listOf(films[2], films[1], films[5], films[7], films[4], films[0]).map(::item)))),
                JSONObject(mapOf("id" to "shelf_demo_trending_series", "title" to "Trending series", "items" to JSONArray(shows.map(::item)))),
                JSONObject(mapOf("id" to "recently_added", "title" to "Recently added", "items" to JSONArray(listOf(films[7], shows[1], films[2], shows[0], films[6], shows[2]).map(::item)))),
                JSONObject(mapOf("id" to "because_you_watched", "title" to "Because you watched The Long Light", "because" to item(films[0]), "items" to JSONArray(listOf(films[1], films[4], films[6], films[2]).map(::item)))),
                JSONObject(mapOf("id" to "favorites", "title" to "Favorites", "items" to JSONArray((if (catalog == "firstRun") emptyList() else listOf(chans[0], chans[3], chans[4])) + (myFavoriteFilms + myFavoriteShows).map(::item)))),
                JSONObject(mapOf("id" to "top_rated", "title" to "Top rated you haven't seen", "items" to JSONArray(listOf(films[6], films[1], films[4]).map { item(it).put("rating", 8.7) }))),
                JSONObject(mapOf("id" to "recent_channels", "title" to "Recently watched", "items" to JSONArray(chans.take(2)))),
                // Home's newer rows: series to start, and recently added split by kind.
                JSONObject(mapOf("id" to "start_series", "title" to "Start a series", "items" to JSONArray(listOf(item(shows[1]).put("rating", 8.5), item(shows[2]).put("rating", 8.1))))),
                JSONObject(mapOf("id" to "new_films", "title" to "New films", "items" to JSONArray(listOf(films[7], films[2], films[6]).map(::item)))),
                JSONObject(mapOf("id" to "new_series", "title" to "New episodes", "items" to JSONArray(listOf(shows[1], shows[0], shows[2]).map(::item)))),
            )
            // Avoid exhausting the small catalog before later suggestion reasons get a turn.
            if (catalog == "reasons") {
                val subsets = mapOf(
                    "new_films" to films[7], "new_series" to shows[2],
                    "because_you_watched" to films[1], "shelf_demo_trending_movie" to films[4],
                    "shelf_demo_trending_series" to shows[0],
                )
                for (row in rows) subsets[row.getString("id")]?.let {
                    row.put("items", JSONArray().put(item(it)))
                }
            }
            if (catalog == "recordingsOnly") {
                val item = JSONObject(mapOf("ref" to films[4].ref, "kind" to "recording", "title" to "Tidewater Live",
                    "duration_ms" to 3_600_000, "position_ms" to 900_000,
                    "ready" to JSONObject(mapOf("id" to "ready1", "kind" to "recording", "body" to "Recording finished"))))
                val watchRows = listOf("continue_watching", "ready_for_you").map {
                    JSONObject().put("id", it).put("items", JSONArray().put(item))
                }
                return JSONObject().put("rows", JSONArray(watchRows + rows.filter { it.getString("id") == "on_now" }))
            }
            if (catalog == "empty" || catalog == "onlyDvr") return JSONObject().put("rows", JSONArray())
            if (catalog == "noLive") {
                for (row in rows) {
                    val items = row.getJSONArray("items")
                    for (i in items.length() - 1 downTo 0) if (items.getJSONObject(i).optString("kind") == "channel") items.remove(i)
                }
            }
            if (longRows) rows.forEach { r -> r.put("items", longer(r.getJSONArray("items"))) }
            return JSONObject(mapOf("rows" to JSONArray(rows)))
        }

        /**
         * A row five times as long, for the frame meter: the copies get their own refs ("ref~2"), so
         * each card is its own and draws its own picture, as on a server with a big library.
         */
        private fun longer(items: JSONArray): JSONArray {
            val out = JSONArray()
            for (n in 1..5) for (i in 0 until items.length()) {
                val o = JSONObject(items.getJSONObject(i).toString())
                if (n > 1 && o.optString("kind") != "channel") {
                    o.put("ref", o.getString("ref") + "~" + n)
                    o.optString("image").takeIf { it.startsWith("/fixture-art/poster/") }?.let { o.put("image", it + "~" + n) }
                }
                out.put(o)
            }
            return out
        }

        private fun channelNow(s: Station): JSONObject {
            val now = Instant.now()
            val on = programmes(s).firstOrNull { Instant.parse(it.getString("start")) <= now && now < Instant.parse(it.getString("stop")) }
            return channel(s).apply { if (on != null) put("now", on) }
        }

        private fun stamp(epoch: Long): String = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochSecond(epoch))

        // Pictures

        private val palettes = listOf(
            0x1F4E5A to 0xE9705C, 0x2B1E3F to 0xF2A65A, 0x0F2F38 to 0xF3E3C3, 0x40284A to 0xE9705C,
            0x16404A to 0x8FC1B5, 0x3A2340 to 0xF6C177, 0x245B63 to 0xF3E3C3, 0x1B1A2E to 0xE9705C,
            0x2F5D62 to 0xF2A65A, 0x4A2C40 to 0x8FC1B5, 0x13262F to 0xF6C177, 0x1F4E5A to 0xF3E3C3,
        )

        private val cream = Color.rgb(242, 227, 194)
        private val display: Typeface by lazy {
            ResourcesCompat.getFont(context, R.font.bricolage_grotesque_display) ?: Typeface.DEFAULT_BOLD
        }

        private fun art(path: String): ByteArray = artCache.getOrPut(path) {
            val parts = path.split('/').filter { it.isNotEmpty() }
            val bmp = when (parts.getOrNull(1)) {
                "poster" -> scene(parts[2].toInt(), 600, 900, all.firstOrNull { it.ref == parts.getOrNull(3)?.substringBefore('~') }?.title)
                "logo" -> logo(stations.firstOrNull { it.ref == parts[2].substringBefore('~') }?.mark ?: "?")
                "face" -> face(parts.getOrNull(2)?.toIntOrNull() ?: 0)
                "title" -> titleLogo(all.firstOrNull { it.ref == parts.getOrNull(2)?.substringBefore('~') }?.title ?: "?")
                else -> scene(parts.getOrNull(2)?.toIntOrNull() ?: 0, 1280, 720, null)
            }
            ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        }

        private fun logoPath(t: Team) = "/api/v1/sports/logos/demo/${t.abbr.lowercase()}.png"

        private fun png(bmp: Bitmap): ByteArray = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

        /** A made-up team logo: a shield in the team's color with its letters, on transparency. */
        private fun teamLogo(t: Team, size: Int): Bitmap {
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val col = Color.parseColor(t.color)
            val path = Path().apply {
                moveTo(size * 0.5f, size * 0.04f); lineTo(size * 0.92f, size * 0.18f); lineTo(size * 0.86f, size * 0.62f)
                lineTo(size * 0.5f, size * 0.96f); lineTo(size * 0.14f, size * 0.62f); lineTo(size * 0.08f, size * 0.18f); close()
            }
            p.color = col
            c.drawPath(path, p)
            p.color = Color.WHITE
            p.textAlign = Paint.Align.CENTER
            p.textSize = size * 0.3f
            p.isFakeBoldText = true
            c.drawText(t.abbr, size * 0.5f, size * 0.56f, p)
            return bmp
        }

        private fun rgb(hex: Int, alpha: Int = 255) = Color.argb(alpha, (hex shr 16) and 0xFF, (hex shr 8) and 0xFF, hex and 0xFF)

        /** A dusk sky, a low sun with rays and a horizon; a poster also carries its title. */
        private fun scene(index: Int, w: Int, h: Int, title: String?): Bitmap {
            val (skyHex, glowHex) = palettes[abs(index) % palettes.size]
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            c.drawColor(rgb(skyHex))
            p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), rgb(skyHex), rgb(glowHex, 217), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            p.shader = null
            val horizon = h * if (title == null) 0.68f else 0.58f
            val sx = w * (0.3f + 0.4f * (abs(index) % 3) / 2f)
            val r = minOf(w, h) * 0.22f
            p.color = rgb(glowHex, 46)
            for (k in 0 until 12) {
                val a = k * Math.PI / 12 + Math.PI
                val path = Path()
                path.moveTo(sx, horizon)
                path.lineTo(sx + (cos(a - 0.06) * w * 1.5).toFloat(), horizon + (sin(a - 0.06) * w * 1.5).toFloat())
                path.lineTo(sx + (cos(a + 0.06) * w * 1.5).toFloat(), horizon + (sin(a + 0.06) * w * 1.5).toFloat())
                path.close()
                c.drawPath(path, p)
            }
            p.color = rgb(glowHex)
            c.drawCircle(sx, horizon, r, p)
            p.color = rgb(skyHex, 235)
            c.drawRect(0f, horizon, w.toFloat(), h.toFloat(), p)
            p.color = rgb(glowHex, 90)
            listOf(0.06f, 0.13f).forEachIndexed { i, y ->
                val band = RectF(w * (0.1f + 0.15f * i), horizon + h * y, w * (0.9f - 0.15f * i), horizon + h * y + h * 0.012f)
                c.drawRoundRect(band, band.height() / 2, band.height() / 2, p)
            }
            if (title != null) {
                p.color = cream
                p.typeface = display
                p.textAlign = Paint.Align.CENTER
                var size = w * 0.13f
                val text = title.uppercase()
                p.textSize = size
                while (p.measureText(text) > w * 0.86f && size > w * 0.07f) {
                    size -= 2f
                    p.textSize = size
                }
                val words = if (p.measureText(text) > w * 0.86f) splitInTwo(text) else listOf(text)
                words.forEachIndexed { i, line -> c.drawText(line, w / 2f, h * 0.8f + i * size * 1.05f, p) }
            }
            return bmp
        }

        private fun splitInTwo(text: String): List<String> {
            val words = text.split(' ')
            val mid = words.size / 2
            return listOf(words.take(mid).joinToString(" "), words.drop(mid).joinToString(" "))
        }

        /** A cast photo: a head and shoulders in cream on one of the palette's skies, nobody's face. */
        private fun face(index: Int): Bitmap {
            val (skyHex, glowHex) = palettes[abs(index * 3 + 1) % palettes.size]
            val bmp = Bitmap.createBitmap(360, 360, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = LinearGradient(0f, 0f, 0f, 360f, rgb(skyHex), rgb(glowHex, 200), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, 360f, 360f, p)
            p.shader = null
            p.color = cream
            c.drawCircle(180f, 150f, 70f, p)
            c.drawOval(RectF(60f, 240f, 300f, 460f), p)
            return bmp
        }

        /** A title's logo art: its name in the display face, cream on a clear ground. */
        private fun titleLogo(title: String): Bitmap {
            val bmp = Bitmap.createBitmap(840, 240, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = cream
                typeface = display
                textAlign = Paint.Align.LEFT
                textSize = 150f
            }
            val text = title.uppercase()
            while (p.measureText(text) > 820f && p.textSize > 40f) p.textSize -= 4f
            c.drawText(text, 10f, 120f - (p.descent() + p.ascent()) / 2, p)
            return bmp
        }

        /** A channel logo: its short form in cream on a clear ground. */
        private fun logo(mark: String): Bitmap {
            val bmp = Bitmap.createBitmap(240, 160, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = cream
                typeface = display
                textAlign = Paint.Align.CENTER
                textSize = 96f
            }
            val y = 80f - (p.descent() + p.ascent()) / 2
            c.drawText(mark, 120f, y, p)
            return bmp
        }
    }
}
