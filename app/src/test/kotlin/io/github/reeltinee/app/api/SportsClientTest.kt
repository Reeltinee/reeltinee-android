package io.github.reeltinee.app.api

import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant

/** The sports view's calls and JSON, in the server's shapes (server/internal/api/sports.go). */
class SportsClientTest {
    private val server = MockWebServer()
    private val requests = mutableListOf<RecordedRequest>()
    @Volatile private var older = false

    private fun json(code: Int, body: String) =
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

    private val view = """
        {"scores_source":"espn","sports":["football","soccer"],"games":[
          {"id":"g1","sport":"football","league":"Pro Football","start":"2026-12-09T00:30:00Z","stop":"2026-12-09T03:30:00Z",
           "state":"live","detail":"4:12 - 3rd","clock":"4:12","period":3,"home_known":true,
           "teams":[{"name":"Harbor City Gulls","short":"Gulls","abbr":"HCG","color":"#2e6f8e","score":"24","followed":true},
                    {"name":"Ridgeback Foxes","short":"Foxes","abbr":"RBF","color":"#c0573e","score":"17"}],
           "scored":true,"event":"nfl/401","followed":true,
           "channels":[{"channel":{"ref":"ch12","kind":"channel","title":"Sports One HD","number":12,"image":"/img/12"},
                        "title":"Sunday Football: Gulls at Foxes","start":"2026-12-09T00:00:00Z","stop":"2026-12-09T04:00:00Z","live":true,"catchup":true,"live_mark":true},
                       {"channel":{"ref":"ch48","kind":"channel","title":"Metro East","number":48.1},"title":"Gulls at Foxes (regional)",
                        "start":"2026-12-09T00:00:00Z","stop":"2026-12-09T04:00:00Z","live":true,"recording":{"id":"r1"}}]},
          {"id":"g4","sport":"soccer","league":"Soccer","start":"2026-12-09T01:30:00Z","stop":"2026-12-09T03:30:00Z","state":"live",
           "teams":[{"name":"Northgate Owls","abbr":"NO"},{"name":"Mesa Rattlers","abbr":"MR"}],
           "channels":[{"channel":{"ref":"ch22","kind":"channel","title":"Pitchside 2","number":22},"title":"Owls v Rattlers","start":"2026-12-09T01:30:00Z","stop":"2026-12-09T03:30:00Z"}]}
        ],"incomplete":true,"new_field":1}
    """.trimIndent()

    // Server 1.18.0: logos on the teams, and finals=1's finished games with each channel's catch-up.
    private val finalsView = """
        {"scores_source":"espn","sports":["hockey"],"games":[],"finals":[
          {"id":"f1","sport":"hockey","league":"NHL","start":"2026-12-08T00:00:00Z","stop":"2026-12-08T02:45:00Z","state":"post","detail":"Final/OT",
           "home_known":true,"scored":true,
           "teams":[{"name":"Summit Elks","abbr":"SME","logo":"/api/v1/sports/logos/nhl/sme.png","score":"3","winner":true},
                    {"name":"Bayside Herons","abbr":"BAY","score":"2"}],
           "channels":[{"channel":{"ref":"ch30","kind":"channel","title":"Ice Net"},"title":"Elks at Herons","start":"2026-12-08T00:00:00Z","stop":"2026-12-08T03:00:00Z","catchup":true},
                       {"channel":{"ref":"ch31","kind":"channel","title":"Rink Two"},"title":"Elks at Herons","start":"2026-12-08T00:00:00Z","stop":"2026-12-08T03:00:00Z"}]}
        ]}
    """.trimIndent()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(requests) { requests += request }
                val path = request.url.encodedPath
                return when {
                    path == "/api/v1/auth/refresh" -> json(200, """{"access_token":"a","refresh_token":"r","expires_in":900}""")
                    path.startsWith("/api/v1/sports") && older -> json(404, """{"error":{"code":"not_found","message":"Not found."}}""")
                    path == "/api/v1/sports" && request.url.queryParameter("finals") == "1" -> json(200, finalsView)
                    path == "/api/v1/sports" -> json(200, view)
                    path == "/api/v1/sports/teams" -> json(200, """{"teams":[{"name":"Harbor City Gulls","abbr":"HCG","color":"#2e6f8e","sport":"football","league":"Pro Football","followed":true},{"name":"Summit Elks","abbr":"SME","sport":"hockey"}]}""")
                    path == "/api/v1/sports/stats" -> json(200, """{"event":"nfl/401","stats":[{"label":"Total yards","away":"312","home":"268","away_share":0.538},{"label":"Turnovers","away":"1","home":"2","away_share":0.333}]}""")
                    path == "/api/v1/me/preferences" && request.method == "GET" ->
                        json(200, """{"home_rows":[{"id":"sports_now"}],"sports_teams":[{"name":"Harbor City Gulls","abbr":"HCG","color":"#2e6f8e","sport":"football"}],"sports_hide_scores":true}""")
                    path == "/api/v1/me/preferences" -> json(200, """{"sports_hide_scores":false}""")
                    else -> json(500, "oops")
                }
            }
        }
        server.start()
    }

    @After fun stop() = server.close()

    private fun client() = ReeltineeClient(server.url("/"), TokenStore.Memory("r0"))

    @Test fun readsTheSportsViewInTheServersShape() = runBlocking {
        val v = client().sports()!!
        assertEquals("espn", v.scoresSource)
        assertEquals(listOf("football", "soccer"), v.sports)
        assertTrue(v.incomplete)
        val g = v.games[0]
        assertTrue(g.live && g.scored && g.homeKnown && g.followed)
        assertEquals("4:12 - 3rd", g.detail)
        assertEquals(3, g.period)
        assertEquals("nfl/401", g.event)
        assertEquals("Gulls", g.away.shortName)
        assertEquals("24", g.away.score)
        assertEquals("#c0573e", g.home.color)
        assertTrue(g.away.followed)
        assertFalse(g.home.followed)
        assertEquals(Instant.parse("2026-12-09T00:30:00Z"), g.startAt)
        assertEquals(listOf("12", "48.1"), g.channels.map { it.channel.asChannel().numberText })
        assertEquals("Sunday Football: Gulls at Foxes", g.channels[0].title)
        assertTrue(g.channels[0].channel.isChannel)
        // A guide-only game: no score, no event, the full name when there's no short one.
        val guide = v.games[1]
        assertFalse(guide.scored)
        assertNull(guide.event)
        assertNull(guide.away.score)
        assertEquals("Northgate Owls", guide.away.shortName)
        assertFalse(guide.channels[0].live)
    }

    @Test fun readsFinalsLogosAndCatchup() = runBlocking {
        val c = client()
        // A server before 1.18.0 sends neither: no finals, no logos.
        val before = c.sports()!!
        assertNull(before.finals)
        assertNull(before.games[0].away.logo)
        val v = c.sports(finals = true)!!
        val f = v.finals!!.single()
        assertEquals("post", f.state)
        assertEquals("/api/v1/sports/logos/nhl/sme.png", f.away.logo)
        assertNull(f.home.logo)
        assertTrue(f.away.winner)
        assertEquals(listOf(true, null), f.channels.map { it.catchup })
        val p = f.channels[0].programme()
        assertEquals("Elks at Herons", p.title)
        assertEquals(Instant.parse("2026-12-08T00:00:00Z"), p.startAt)
        assertEquals(listOf("/api/v1/sports", "/api/v1/sports?live=1", "/api/v1/sports?finals=1", "/api/v1/sports?live=1&finals=1"),
            listOf(c.sportsPath(false, false), c.sportsPath(true, false), c.sportsPath(false, true), c.sportsPath(true, true)))
    }

    @Test fun anOlderServerHasNoSportsView() = runBlocking {
        older = true
        assertNull(client().sports(live = true))
    }

    @Test fun asksForLiveGamesTeamsAndStats() = runBlocking {
        val c = client()
        c.sports(live = true)
        val teams = c.sportsTeams()
        assertEquals(listOf("Harbor City Gulls", "Summit Elks"), teams.map { it.name })
        assertEquals(FollowedTeam("Harbor City Gulls", "HCG", "#2e6f8e", "football"), teams[0].toFollowed())
        assertEquals(FollowedTeam("Summit Elks", "SME", null, "hockey"), teams[1].toFollowed())
        val stats = c.sportsStats("nfl/401")
        assertEquals(0.538, stats.stats[0].awayShare, 1e-9)
        val urls = synchronized(requests) { requests.map { it.url.encodedPath + (it.url.encodedQuery?.let { q -> "?$q" } ?: "") } }
        assertTrue("/api/v1/sports?live=1" in urls)
        assertTrue("/api/v1/sports/stats?event=nfl%2F401" in urls)
    }

    @Test fun readsAndSavesTheSportsPreferences() = runBlocking {
        val c = client()
        val p = c.preferences()
        assertTrue(p.sportsHideScores)
        assertEquals(listOf(FollowedTeam("Harbor City Gulls", "HCG", "#2e6f8e", "football")), p.sportsTeams)
        c.setSportsHideScores(true)
        c.setSportsTeams(listOf(FollowedTeam("Summit Elks", "SME", null, "hockey")))
        val bodies = synchronized(requests) { requests.filter { it.method == "PATCH" }.map { it.body?.utf8() } }
        assertEquals(listOf("""{"sports_hide_scores":true}""", """{"sports_teams":[{"name":"Summit Elks","abbr":"SME","sport":"hockey"}]}"""), bodies)
    }

    @Test fun anOlderServersPreferencesHaveNoSportsChoices() {
        val p = ReeltineeClient.json.decodeFromString(Preferences.serializer(), """{"home_rows":null}""")
        assertNull(p.sportsTeams)
        assertFalse(p.sportsHideScores)
    }
}
