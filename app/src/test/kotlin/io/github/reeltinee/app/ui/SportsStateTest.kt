package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.FollowedTeam
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.api.SportsGame
import io.github.reeltinee.app.api.SportsTeam
import io.github.reeltinee.app.api.TokenStore
import io.github.reeltinee.app.ui.screens.SportsState
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Sports' Hide scores and followed teams against a fake server (reeltinee-android issue 112):
 * no score shows before the preferences say it may, and quick changes reach the server in order.
 */
class SportsStateTest {
    private val server = MockWebServer()
    private val patches = CopyOnWriteArrayList<String>()
    @Volatile private var prefs: MockResponse? = null
    @Volatile private var patchStatus = 200

    private fun json(code: Int, body: String) =
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                return when {
                    path == "/api/v1/auth/refresh" -> json(200, """{"access_token":"a","refresh_token":"r","expires_in":900}""")
                    path == "/api/v1/me/preferences" && request.method == "GET" -> prefs ?: json(500, "oops")
                    path == "/api/v1/me/preferences" -> {
                        patches += request.body?.utf8() ?: ""
                        if (patchStatus == 200) json(200, "{}") else json(patchStatus, """{"error":{"code":"x","message":"no"}}""")
                    }
                    else -> json(500, "oops")
                }
            }
        }
        server.start()
    }

    @After fun stop() = server.close()

    private val scored = SportsGame(id = "g1", state = "live", scored = true, teams = listOf(SportsTeam("Gulls", score = "24"), SportsTeam("Foxes", score = "17")))

    private fun state(scope: kotlinx.coroutines.CoroutineScope) =
        SportsState(ReeltineeClient(server.url("/"), TokenStore.Memory("r0")), Nav({}, {}, {}), scope)

    @Test fun noScoreShowsBeforeThePreferencesSayOrWhenTheyCantBeRead() = runBlocking {
        val st = state(this)
        assertFalse("before the preferences come", st.shown(scored))
        st.loadPrefs()
        assertFalse("a failed read keeps scores hidden", st.shown(scored))
        prefs = json(200, """{"sports_hide_scores":false}""")
        st.loadPrefs()
        assertTrue(st.shown(scored))
    }

    @Test fun quickTeamChangesSaveTheNewestListOnly() = runBlocking {
        coroutineScope {
            val st = state(this)
            st.toggle(FollowedTeam("Gulls"))
            st.toggle(FollowedTeam("Elks"))
        }
        // The first save was overtaken before it went: one save, with both teams.
        assertEquals(1, patches.size)
        assertTrue(patches[0], patches[0].contains("Gulls") && patches[0].contains("Elks"))
    }

    @Test fun aFailedNewestSavePutsBackWhatTheServerHas() = runBlocking {
        prefs = json(200, """{"sports_teams":[{"name":"Owls"}],"sports_hide_scores":true}""")
        patchStatus = 500
        lateinit var st: SportsState
        coroutineScope {
            st = state(this)
            st.loadPrefs()
            st.toggle(FollowedTeam("Gulls"))
            st.saveHide(false)
        }
        assertEquals(listOf("Owls"), st.followed.map { it.name })
        assertTrue(st.hide)
        // Both failed: whichever came back last is said.
        assertTrue(st.saveError, st.saveError in setOf("Couldn't save Hide scores. Try again.", "Couldn't save your teams. Try again."))
    }
}
