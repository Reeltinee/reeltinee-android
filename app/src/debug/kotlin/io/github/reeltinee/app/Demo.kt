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

    data class Mode(val signedIn: Boolean, val noServer: Boolean, val sunset: Boolean, val pairPolls: Int = 20)

    fun mode(intent: Intent?): Mode? {
        if (intent?.getBooleanExtra("demo", false) != true) return null
        return Mode(
            signedIn = !intent.getBooleanExtra("signedOut", false),
            noServer = intent.getBooleanExtra("noServer", false),
            sunset = intent.getBooleanExtra("sunset", false),
            pairPolls = intent.getIntExtra("pairPolls", 20),
        )
    }

    fun http(context: Context, mode: Mode?): OkHttpClient {
        if (mode == null) return OkHttpClient()
        return OkHttpClient.Builder().addInterceptor(Server(context.applicationContext, mode.pairPolls)).build()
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

    private class Server(private val context: Context, private val approveAfter: Int) : Interceptor {
        private var pairPolls = 0
        /** The person's guide categories (id to hidden), in their order; empty until edited, as a real server keeps them. */
        private var guideCategories: List<Pair<String, Boolean>> = emptyList()

        override fun intercept(chain: Interceptor.Chain): Response {
            val req = chain.request()
            val url = req.url
            if (!url.toString().startsWith(SERVER)) return chain.proceed(req)
            val sent = req.body?.let { b -> okio.Buffer().also { b.writeTo(it) }.readUtf8() }
            val (status, type, body) = answer(req.method, url.encodedPath, { url.queryParameter(it) }, sent)
            return Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(status).message("OK")
                .body(body.toResponseBody(type.toMediaType())).build()
        }

        private fun ok(json: Any) = Triple(200, "application/json", json.toString().toByteArray())

        private fun answer(method: String, path: String, q: (String) -> String?, sent: String?): Triple<Int, String, ByteArray> {
            if (path.startsWith("/fixture-art/")) return Triple(200, "image/png", art(path))
            val parts = path.split('/').filter { it.isNotEmpty() }
            if (method == "DELETE" && path.startsWith("/api/v1/recordings/")) return Triple(204, "application/json", ByteArray(0))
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
                "POST /api/v1/auth/refresh" -> return ok(JSONObject(mapOf("access_token" to "demo-access", "refresh_token" to "demo-refresh", "expires_in" to 900)))
                "POST /api/v1/auth/logout" -> return ok(JSONObject())
                "GET /api/v1/home" -> return ok(home())
                "GET /api/v1/recordings" -> return ok(JSONObject(mapOf("recordings" to JSONArray(listOf(
                    JSONObject(mapOf("id" to "r1", "item" to films[4].ref, "title" to "Tidewater Live", "subtitle" to "Saturday night", "channel_name" to stations[0].title, "channel_image" to "/fixture-art/logo/${stations[0].ref}", "state" to "finished", "duration_ms" to 3_600_000, "position_ms" to 900_000)),
                    JSONObject(mapOf("id" to "r2", "item" to films[6].ref, "title" to "The Coastline Hour", "channel_name" to stations[1].title, "channel_image" to "/fixture-art/logo/${stations[1].ref}", "state" to "finished", "duration_ms" to 3_600_000)),
                )))))
                // The DVR: everyone records, series allowed, and Stop keeps what was recorded.
                "GET /api/v1/dvr" -> return ok(JSONObject(mapOf("enabled" to true, "can_record" to true, "series" to true, "visibility" to "shared", "stop" to true)))
                "POST /api/v1/recordings" -> {
                    val ask = JSONObject(sent ?: "{}")
                    val rec = JSONObject(mapOf("id" to "r${System.nanoTime()}", "title" to "Recording", "channel" to ask.optString("channel"), "state" to "scheduled"))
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
                        JSONObject(mapOf("id" to it.first, "name" to it.second, "source" to JSONObject(mapOf("id" to "s", "name" to "Demo")))).apply {
                            if (all) put("hidden", hidden[it.first] == true)
                        }
                    }))))
                }
                "GET /api/v1/me/preferences" -> return ok(preferences())
                "PATCH /api/v1/me/preferences" -> {
                    val ask = JSONObject(sent ?: "{}")
                    if (ask.has("guide_categories")) {
                        val list = ask.optJSONArray("guide_categories")
                        guideCategories = if (list == null) emptyList() else (0 until list.length()).map { i ->
                            val c = list.getJSONObject(i)
                            c.getString("id") to c.optBoolean("hidden", false)
                        }.distinctBy { it.first }
                    }
                    return ok(preferences())
                }
                "GET /api/v1/guide" -> {
                    val rows = q("category")?.let { c -> stations.filter { it.category == c } } ?: stations
                    return ok(JSONObject(mapOf("from" to stamp(halfHour()), "to" to stamp(halfHour() + 8 * 3600), "channels" to JSONArray(rows.map { JSONObject(mapOf("channel" to channel(it), "programmes" to JSONArray(programmes(it)), "recordable" to true)) }))))
                }
                "GET /api/v1/library/landing" -> {
                    val pool = if (q("kind") == "series") shows else films
                    val genres = pool.groupBy { it.genre }.toSortedMap()
                    return ok(JSONObject(mapOf("genres" to JSONArray(genres.map { (g, list) -> JSONObject(mapOf("name" to g, "count" to list.size, "image" to poster(list[0]))) }), "favorites_count" to 3)))
                }
                "GET /api/v1/movies" -> return ok(page(filtered(films, q("genre"))))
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
                    val live = stations.any { it.ref == ref } && !ask.has("catchup")
                    val start = ask.optLong("start_ms", 0)
                    return ok(JSONObject(mapOf("id" to "t${System.nanoTime()}", "method" to "direct", "url" to "asset:///demo/clip.mp4", "live" to live)).apply {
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
            if (parts.size >= 4 && parts[2] == "items") {
                val ref = parts[3]
                val t = all.firstOrNull { it.ref == ref }
                when (parts.getOrNull(4)) {
                    null -> if (t != null) return ok(detail(t))
                    "similar" -> if (t != null) return ok(page(all.filter { it.ref != ref && it.kind == t.kind }.take(6)))
                    "favorite", "played" -> return ok(JSONObject())
                    "next" -> return ok(JSONObject())
                }
            }
            if (parts.size >= 5 && parts[2] == "series" && parts[4] == "seasons") {
                val show = shows.firstOrNull { it.ref == parts[3] }
                if (show != null && parts.size == 5) {
                    return ok(JSONObject(mapOf("items" to JSONArray((1..2).map { n -> JSONObject(mapOf("ref" to "${show.ref}-s$n", "kind" to "season", "title" to "Season $n", "number" to n, "parent" to show.ref, "image" to poster(show))) }))))
                }
                if (show != null && parts.size == 7) {
                    val names = listOf("Pilot", "High Tide", "The Regatta", "Lamplight", "Fog Bank", "Homecoming")
                    return ok(JSONObject(mapOf("items" to JSONArray(names.mapIndexed { i, name -> JSONObject(mapOf("ref" to "${parts[5]}-e${i + 1}", "kind" to "episode", "title" to name, "number" to i + 1, "parent" to parts[5], "image" to wide(show.art + i), "duration_ms" to show.minutes * 60_000, "position_ms" to if (i == 0) show.minutes * 60_000 else 0)) }))))
                }
            }
            if (parts.size == 5 && parts[2] == "channels" && parts[4] == "now") {
                val s = stations.firstOrNull { it.ref == parts[3] }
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

        private fun preferences() = JSONObject(mapOf("guide_categories" to JSONArray(guideCategories.map { JSONObject(mapOf("id" to it.first, "hidden" to it.second)) })))

        private fun filtered(list: List<Title>, genre: String?) = if (genre.isNullOrEmpty()) list else list.filter { it.genre == genre }
        private fun page(list: List<Title>) = JSONObject(mapOf("items" to JSONArray(list.map(::item))))
        private fun poster(t: Title) = "/fixture-art/poster/${t.art}/${t.ref}"
        private fun wide(art: Int) = "/fixture-art/wide/$art"

        private fun item(t: Title) = JSONObject(mapOf("ref" to t.ref, "kind" to t.kind, "title" to t.title, "year" to t.year, "genres" to JSONArray(listOf(t.genre)), "owned" to true, "image" to poster(t), "ratings" to JSONObject(mapOf("imdb" to t.imdb))))

        private fun detail(t: Title): JSONObject = item(t).apply {
            put("overview", t.overview)
            put("backdrop", wide(t.art))
            put("favorite", false)
            put("directors", JSONArray(listOf("Ana Ruiz")))
            put("cast", JSONArray(listOf("Sam Okafor", "Lena Marsh", "Theo Brandt")))
            if (t.kind == "movie") {
                put("runtime_seconds", t.minutes * 60)
                put("played", false)
                if (t.ref == "m-long-light") put("resume_seconds", t.minutes * 18)
            }
        }

        private fun channel(s: Station) = JSONObject(mapOf("ref" to s.ref, "kind" to "channel", "title" to s.title, "number" to s.number, "image" to "/fixture-art/logo/${s.ref}"))

        private fun halfHour(): Long = Instant.now().epochSecond / 1800 * 1800

        /** An hour earlier (in the archive), then the station's shows: the first started 20 minutes ago. */
        private fun programmes(s: Station): List<JSONObject> {
            val start = Instant.now().epochSecond / 600 * 600 - 20 * 60 - 3600
            val titles = listOf("Earlier Today") + s.shows + s.shows.map { "$it (Encore)" }
            return titles.mapIndexed { i, title ->
                // Varied lengths so the guide looks like a guide: 30, 60 and 90 minutes.
                val a = start + i * 3600L
                JSONObject(mapOf("start" to stamp(a), "stop" to stamp(a + 3600), "title" to title, "description" to "${s.title}: $title.", "backdrop" to wide(s.art + i), "image" to wide(s.art + i))).apply {
                    if (i == 0) put("catchup", true)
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
                JSONObject(mapOf("id" to "up_next", "title" to "Up next", "items" to JSONArray(listOf(JSONObject(mapOf("ref" to "${shows[0].ref}-s1-e2", "kind" to "episode", "title" to "High Tide", "series" to shows[0].ref, "series_title" to shows[0].title, "image" to wide(shows[0].art + 1), "duration_ms" to shows[0].minutes * 60_000)))))),
                JSONObject(mapOf("id" to "on_now", "title" to "On now", "items" to JSONArray(chans))),
                // Recordings are Live TV's: the app leaves this row out of Home.
                JSONObject(mapOf("id" to "recordings", "title" to "Recordings", "items" to JSONArray(listOf(item(films[4]))))),
                JSONObject(mapOf("id" to "recently_added", "title" to "Recently added", "items" to JSONArray(listOf(films[7], shows[1], films[2], shows[0], films[6], shows[2]).map(::item)))),
                JSONObject(mapOf("id" to "because_you_watched", "title" to "Because you watched The Long Light", "because" to item(films[0]), "items" to JSONArray(listOf(films[1], films[4], films[6], films[2]).map(::item)))),
                JSONObject(mapOf("id" to "favorites", "title" to "Favorites", "items" to JSONArray(listOf(chans[0], chans[3], chans[4], item(films[2]), item(shows[0]))))),
                JSONObject(mapOf("id" to "top_rated", "title" to "Top rated you haven't seen", "items" to JSONArray(listOf(films[6], films[1], films[4]).map { item(it).put("rating", 8.7) }))),
                JSONObject(mapOf("id" to "recent_channels", "title" to "Recently watched", "items" to JSONArray(chans.take(2)))),
                // Home's rows since 2026-12-01: series to start, and recently added split by kind.
                JSONObject(mapOf("id" to "start_series", "title" to "Start a series", "items" to JSONArray(listOf(item(shows[1]).put("rating", 8.5), item(shows[2]).put("rating", 8.1))))),
                JSONObject(mapOf("id" to "new_films", "title" to "New films", "items" to JSONArray(listOf(films[7], films[2], films[6]).map(::item)))),
                JSONObject(mapOf("id" to "new_series", "title" to "New episodes", "items" to JSONArray(listOf(shows[1], shows[0], shows[2]).map(::item)))),
            )
            return JSONObject(mapOf("rows" to JSONArray(rows)))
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
            ResourcesCompat.getFont(context, R.font.barlow_condensed_bold) ?: Typeface.DEFAULT_BOLD
        }

        private fun art(path: String): ByteArray {
            val parts = path.split('/').filter { it.isNotEmpty() }
            val bmp = when (parts.getOrNull(1)) {
                "poster" -> scene(parts[2].toInt(), 600, 900, all.firstOrNull { it.ref == parts.getOrNull(3) }?.title)
                "logo" -> logo(stations.firstOrNull { it.ref == parts[2] }?.mark ?: "?")
                else -> scene(parts.getOrNull(2)?.toIntOrNull() ?: 0, 1280, 720, null)
            }
            return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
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
