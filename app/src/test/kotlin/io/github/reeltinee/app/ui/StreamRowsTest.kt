package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.LibraryLanding
import io.github.reeltinee.app.ui.screens.RowStyle
import io.github.reeltinee.app.ui.screens.streamRows
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalSerializationApi::class)
class StreamRowsTest {
    private val json = Json { ignoreUnknownKeys = true; namingStrategy = JsonNamingStrategy.SnakeCase }

    /** The landing's stream_now shelves become Library rows, films and shows alike, each marked streams. */
    @Test fun streamNowShelvesBecomeLibraryRows() {
        val landing = json.decodeFromString(
            LibraryLanding.serializer(),
            """{"genres":[{"name":"Drama","count":3}],"stream_now":[
              {"id":"stream_top_rated","title":"Top rated to stream","items":[
                {"ref":"s1","kind":"series","title":"A show","streams":true},
                {"ref":"m1","kind":"movie","title":"A film","streams":true}]},
              {"id":"stream_source_1","title":"Popular on Netflix","items":[]},
              {"id":"stream_genre_1","title":"Drama to stream","items":[{"ref":"s1","kind":"series","title":"A show","streams":true}]}]}""",
        )
        val rows = streamRows(landing)
        assertEquals(listOf("Top rated to stream", "Drama to stream"), rows.map { it.title })
        assertEquals(listOf("stream-stream_top_rated", "stream-stream_genre_1"), rows.map { it.key })
        assertTrue(rows.all { it.style == RowStyle.Posters })
        assertTrue(rows.flatMap { it.items }.all { it.streams == true })
    }

    /** An older server, or a viewer who sees nothing streamed, sends no stream_now. */
    @Test fun noStreamNowIsNoRows() {
        assertEquals(emptyList<Any>(), streamRows(json.decodeFromString(LibraryLanding.serializer(), """{"genres":[]}""")))
        assertEquals(emptyList<Any>(), streamRows(null))
    }
}
