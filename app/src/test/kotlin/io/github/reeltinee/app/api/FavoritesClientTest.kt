package io.github.reeltinee.app.api

import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * The calls the Favorites page, Movies' and Shows' Favorites shelves and Home's Collections row
 * make, in the server's shapes.
 */
class FavoritesClientTest {
    private val server = MockWebServer()
    private val paths = mutableListOf<String>()

    private fun json(body: String) = MockResponse.Builder().addHeader("Content-Type", "application/json").body(body).build()

    private fun item(n: Int) = """{"ref":"m$n","kind":"movie","title":"Film $n"}"""

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val target = request.url.encodedPath + (request.url.encodedQuery?.let { "?$it" } ?: "")
                if (target == "/api/v1/auth/refresh") return json("""{"access_token":"a","refresh_token":"r","expires_in":900}""")
                synchronized(paths) { paths += target }
                return when {
                    target.startsWith("/api/v1/favorites") -> {
                        val cursor = Regex("cursor=([^&]+)").find(target)?.groupValues?.get(1)
                        val limit = Regex("limit=(\\d+)").find(target)!!.groupValues[1].toInt()
                        val from = cursor?.toInt() ?: 0
                        // 551 favorites; the second page repeats one from the first.
                        val to = minOf(from + limit, 551)
                        val items = (from until to).map { item(it) } + if (from > 0) listOf(item(0)) else emptyList()
                        val next = if (to < 551) "\"$to\"" else "null"
                        json("""{"items":[${items.joinToString(",")}],"next":$next}""")
                    }
                    target.startsWith("/api/v1/library/landing") -> json(
                        """{"favorites_count":3,"stream_now":[{"id":"stream_source_1","title":"Holiday Classics","items":[${item(1)}]}],
                           "collections":[{"ref":"c1","name":"Lighthouse Stories","count":3,"images":["","/img/a"]},{"ref":"c2","name":"Empty","count":0}],"later":true}""",
                    )
                    target.startsWith("/api/v1/collections/") -> json(
                        """{"ref":"c 1","name":"Lighthouse Stories","count":2,"backdrop":"/img/b","overview":"Keepers.","items":[${item(1)},${item(2)}]}""",
                    )
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
    }

    @After fun stop() = server.close()

    private fun client() = ReeltineeClient(server.url("/"), TokenStore.Memory("r0"))

    @Test fun allFavoritesPagesBeyondFiveHundredWithoutRepeats() = runBlocking {
        val all = client().allFavorites("movie")
        assertEquals(551, all.size)
        assertEquals(551, all.map { it.ref }.toSet().size)
        assertEquals(listOf("/api/v1/favorites?kind=movie&limit=200", "/api/v1/favorites?kind=movie&limit=200&cursor=200", "/api/v1/favorites?kind=movie&limit=200&cursor=400"), paths)
        paths.clear()
        val sizes = mutableListOf<Int>()
        val mixed = client().allFavorites(null) { sizes += it.size }
        assertEquals(listOf(200, 400), sizes)
        assertEquals(all, mixed)
        assertEquals("/api/v1/favorites?limit=200", paths.first())
        // The cap: never more than asked, the last page asking only for what's left.
        val capped = client().allFavorites("series", max = 250)
        assertEquals(250, capped.size)
        assertEquals("/api/v1/favorites?kind=series&limit=50&cursor=200", paths.last())
    }

    @Test fun theLandingCarriesCollectionsAndFeaturedLists() = runBlocking {
        val landing = client().landing(null)
        assertEquals("/api/v1/library/landing", paths.single())
        assertEquals(listOf("c1", "c2"), landing.collections!!.map { it.ref })
        assertEquals("/img/a", landing.collections.first().poster)
        assertNull(landing.collections[1].poster)
        assertEquals("Holiday Classics", landing.streamNow!!.single().title)
        client().landing("movie")
        assertEquals("/api/v1/library/landing?kind=movie", paths.last())
    }

    @Test fun aCollectionsPageHasItsHeroBandAndTitles() = runBlocking {
        val c = client().collection("c 1")
        assertEquals("/api/v1/collections/c%201", paths.single())
        assertEquals("/img/b", c.backdrop)
        assertEquals("Keepers.", c.overview)
        assertEquals(listOf("m1", "m2"), c.items.map { it.ref })
    }
}
