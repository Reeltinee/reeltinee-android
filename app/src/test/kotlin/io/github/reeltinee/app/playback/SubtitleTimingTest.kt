package io.github.reeltinee.app.playback

import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.api.SubtitleResult
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class SubtitleTimingTest {
    @Test fun stepsAreTenthsOfASecondAndStopAtTenSeconds() {
        assertEquals(100L, SubtitleTiming.nudge(0, 1))
        assertEquals(-100L, SubtitleTiming.nudge(0, -1))
        assertEquals(300L, SubtitleTiming.nudge(200, 1))
        assertEquals(10_000L, SubtitleTiming.nudge(9_950, 1))
        assertEquals(10_000L, SubtitleTiming.nudge(10_000, 1))
        assertEquals(-10_000L, SubtitleTiming.nudge(-10_000, -1))
        assertEquals(0L, SubtitleTiming.nudge(100, -1))
    }

    @Test fun anOffStepValueSnapsToAStep() {
        assertEquals(200L, SubtitleTiming.nudge(149, 1))
        assertEquals(0L, SubtitleTiming.nudge(40, 0))
    }

    @Test fun labelsShowSignAndOneDecimal() {
        assertEquals("0.0 s", SubtitleTiming.label(0))
        assertEquals("+0.3 s", SubtitleTiming.label(300))
        assertEquals("-1.0 s", SubtitleTiming.label(-1_000))
        assertEquals("+10.0 s", SubtitleTiming.label(99_000))
    }

    @Test fun laterSubtitlesAskTheRendererForAnEarlierTime() {
        // Shown 2 s later: at player time 10 s the cues of 8 s are due.
        assertEquals(8_000_000L, SubtitleTiming.renderPositionUs(10_000_000, 2_000))
        assertEquals(12_000_000L, SubtitleTiming.renderPositionUs(10_000_000, -2_000))
        assertEquals(10_000_000L, SubtitleTiming.renderPositionUs(10_000_000, 0))
    }

    @Test fun offsetsAreKeptPerItemAndResetRemovesThem() {
        SubtitleTiming.set("film-a", 400)
        SubtitleTiming.set("film-b", -200)
        assertEquals(400L, SubtitleTiming.get("film-a"))
        assertEquals(-200L, SubtitleTiming.get("film-b"))
        assertEquals(0L, SubtitleTiming.get("film-c"))
        SubtitleTiming.set("film-a", 0)
        assertEquals(0L, SubtitleTiming.get("film-a"))
        SubtitleTiming.set("film-b", 99_999)
        assertEquals(10_000L, SubtitleTiming.get("film-b"))
        SubtitleTiming.set("film-b", 0)
        assertEquals(0L, SubtitleTiming.get(null))
    }

    @Test fun offsetsAreKeptPerPersonInTheStore() {
        val store = SubtitleTiming.MemoryStore()
        SubtitleTiming.useStore(store)
        SubtitleTiming.set("ep-1", 700, owner = "ada")
        assertEquals(700L, SubtitleTiming.get("ep-1", owner = "ada"))
        assertEquals(0L, SubtitleTiming.get("ep-1", owner = "sam"))
        assertEquals(700L, store.get(SubtitleTiming.key("ep-1", "ada")))
        SubtitleTiming.set("ep-1", 0, owner = "ada")
        assertEquals(null, store.get(SubtitleTiming.key("ep-1", "ada")))
    }

    @Test fun theSearchLanguageComesFromTheAccountThenTheDevice() {
        assertEquals("fra", SubtitleSearchText.defaultLanguage("fra", Locale.US))
        assertEquals("eng", SubtitleSearchText.defaultLanguage("", Locale.US))
        assertEquals("deu", SubtitleSearchText.defaultLanguage(null, Locale.GERMANY))
        val list = SubtitleSearchText.languages("spa")
        assertEquals("spa", list.first())
        assertEquals(1, list.count { it == "spa" })
        assertEquals("fin", SubtitleSearchText.languages("fin").first())
        assertEquals("tha", SubtitleSearchText.languages("THA").first())
        assertEquals("eng", SubtitleSearchText.languages("not a code").first())
    }

    @Test fun resultDetailNamesProviderFormatAndDownloads() {
        val r = SubtitleResult("id", "Film.2020", provider = "OpenSubtitles", format = "srt", downloads = 1204, hashMatch = true)
        assertEquals("OpenSubtitles · srt · 1,204 downloads", SubtitleSearchText.detail(r))
        assertEquals("", SubtitleSearchText.detail(SubtitleResult("id", "x")))
        assertEquals("1 download", SubtitleSearchText.detail(SubtitleResult("id", "x", downloads = 1)))
    }

    @Test fun failuresSayWhatWentWrong() {
        assertEquals("Too many requests. Wait a moment and try again.", SubtitleSearchText.failure(ClientError.Busy(6), false))
        assertEquals(
            "This title's source can't search for subtitles.",
            SubtitleSearchText.failure(ClientError.Server(404, "subtitle_search_unavailable", "x"), false),
        )
        assertEquals("Couldn't search for subtitles. Try again later.", SubtitleSearchText.failure(ClientError.BadResponse(), false))
        assertEquals("Couldn't download that subtitle. Try again later.", SubtitleSearchText.failure(ClientError.BadResponse(), true))
    }
}
