package io.github.reeltinee.app.api

import io.github.reeltinee.app.ui.screens.HomeRowOrder
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.jsonObject
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test

/**
 * A Home row hidden on the web stays hidden when the rows are reordered or shown and
 * hidden in this app's Settings, whether the app knows the row (Today's pick) or not (a newer
 * server's row). The fake server keeps home_rows as the real one does (server/internal/api/
 * home_rows.go): unknown ids dropped, and a row the list leaves out put back, shown.
 */
class HomeRowsRoundTripTest {
    private val server = MockWebServer()
    private val rows = ListSerializer(HomeRowPref.serializer())
    private val serverKnows = HomeRowOrder.DEFAULT + "future_row"
    @Volatile private var stored: List<HomeRowPref> = emptyList()

    private fun json(code: Int, body: String) =
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

    private fun prefs() = """{"home_rows":${ReeltineeClient.json.encodeToString(rows, stored)}}"""

    /** The server's resolve, simplified: the rows it knows in the order sent, then any left out, shown. */
    private fun keep(sent: List<HomeRowPref>) {
        val out = sent.filter { it.id in serverKnows }.distinctBy { it.id }.toMutableList()
        serverKnows.filter { id -> out.none { it.id == id } }.forEach { out += HomeRowPref(it) }
        stored = out
    }

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                return when {
                    path == "/api/v1/auth/refresh" -> json(200, """{"access_token":"a","refresh_token":"r","expires_in":900}""")
                    path == "/api/v1/me/preferences" && request.method == "PATCH" -> {
                        val body = ReeltineeClient.json.parseToJsonElement(request.body!!.utf8()).jsonObject
                        keep(ReeltineeClient.json.decodeFromJsonElement(rows, body.getValue("home_rows")))
                        json(200, prefs())
                    }
                    path == "/api/v1/me/preferences" -> json(200, prefs())
                    else -> json(500, "oops")
                }
            }
        }
        server.start()
        // Hidden on the web: Today's pick, and a row this app doesn't know.
        keep(
            HomeRowOrder.DEFAULT.map { HomeRowPref(it, hidden = it == HomeRowOrder.TODAYS_PICK) }
                .let { it.take(2) + HomeRowPref("future_row", hidden = true) + it.drop(2) },
        )
    }

    @After fun stop() = server.close()

    private fun client() = ReeltineeClient(server.url("/"), TokenStore.Memory("r0"))
    private fun hidden(list: List<HomeRowPref>?) = list.orEmpty().filter { it.hidden }.map { it.id }.toSet()

    @Test fun reorderingHereKeepsRowsHiddenElsewhere() = runBlocking {
        val c = client()
        val fromServer = c.preferences().homeRows!!
        val shown = HomeRowOrder.resolve(fromServer)
        assertEquals(HomeRowPref(HomeRowOrder.TODAYS_PICK, hidden = true), shown.last())
        assertFalse("Settings lists only rows it knows", shown.any { it.id == "future_row" })

        val moved = HomeRowOrder.move(shown, HomeRowOrder.FAVORITES, -1)
        val answer = c.setHomeRows(HomeRowOrder.merge(moved, fromServer))
        assertEquals(setOf(HomeRowOrder.TODAYS_PICK, "future_row"), hidden(answer.homeRows))
        assertEquals("the change took", moved, HomeRowOrder.resolve(answer.homeRows))
        assertFalse(HomeRowOrder.TODAYS_PICK in HomeRowOrder.visible(c.preferences().homeRows))
        assertEquals("the unknown row kept its place", 2, c.preferences().homeRows!!.indexOfFirst { it.id == "future_row" })
    }

    @Test fun showingARowHereLeavesTheOthersAlone() = runBlocking {
        val c = client()
        val fromServer = c.preferences().homeRows!!
        val next = HomeRowOrder.setHidden(HomeRowOrder.resolve(fromServer), HomeRowOrder.TOP_RATED, true)
        val answer = c.setHomeRows(HomeRowOrder.merge(next, fromServer))
        assertEquals(setOf(HomeRowOrder.TODAYS_PICK, "future_row", HomeRowOrder.TOP_RATED), hidden(answer.homeRows))
    }

    /** Why the merge: the Settings list alone loses the row it doesn't list. */
    @Test fun withoutTheMergeTheServerBringsTheRowBack() = runBlocking {
        val c = client()
        val answer = c.setHomeRows(HomeRowOrder.resolve(c.preferences().homeRows))
        assertFalse("future_row" in hidden(answer.homeRows))
    }
}
