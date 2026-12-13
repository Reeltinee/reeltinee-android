package io.github.reeltinee.app.playback

import io.github.reeltinee.app.api.ClientError
import io.github.reeltinee.app.ui.screens.LanguageEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LanguagesTest {
    @Test fun codesOfEveryKindMeetAtOneLanguage() {
        assertEquals("en", LanguageCodes.base("eng"))
        assertEquals("en", LanguageCodes.base("en-US"))
        assertEquals("de", LanguageCodes.base("ger"))
        assertEquals("de", LanguageCodes.base("deu"))
        assertEquals("fr", LanguageCodes.base("fre"))
        assertEquals("zh", LanguageCodes.base("chi"))
        assertNull(LanguageCodes.base("und"))
        assertNull(LanguageCodes.base(""))
        assertNull(LanguageCodes.base(null))
        assertTrue(LanguageCodes.same("spa", "es"))
        assertFalse(LanguageCodes.same("spa", "por"))
        assertFalse(LanguageCodes.same(null, null))
    }

    @Test fun languagesAreNamedNotCoded() {
        assertEquals("English", LanguageCodes.displayName("eng", Locale.US))
        assertEquals("German", LanguageCodes.displayName("ger", Locale.US))
        assertEquals("Spanish", LanguageCodes.displayName("es", Locale.US))
        assertNull(LanguageCodes.displayName("und", Locale.US))
    }

    private val profile = LanguagePrefs(audio = listOf("eng", "spa"), subtitles = listOf("fre"), mode = LanguagePrefs.AUTO)

    @Test fun automaticSubtitlesStayOffForTheProfilesOwnAudio() {
        assertNull(profile.textLanguagesFor("en"))
        assertNull(profile.textLanguagesFor("spa"))
        // Audio whose language isn't known keeps them off: nothing to judge by.
        assertNull(profile.textLanguagesFor(null))
        assertNull(profile.textLanguagesFor("und"))
    }

    @Test fun automaticSubtitlesComeOnForOtherAudioInTheProfilesOrder() {
        // The subtitle languages first, then the audio ones: Media3 takes the first the video has.
        assertEquals(listOf("fre", "eng", "spa"), profile.textLanguagesFor("ja"))
    }

    @Test fun withoutAudioLanguagesTheSubtitleOnesCountAsTheProfiles() {
        val p = LanguagePrefs(audio = emptyList(), subtitles = listOf("eng"), mode = LanguagePrefs.AUTO)
        assertNull(p.textLanguagesFor("en"))
        assertEquals(listOf("eng"), p.textLanguagesFor("de"))
    }

    @Test fun onAndOffDoNotLookAtTheAudio() {
        assertEquals(listOf("fre", "eng", "spa"), profile.copy(mode = LanguagePrefs.ON).textLanguagesFor("en"))
        assertNull(profile.copy(mode = LanguagePrefs.OFF).textLanguagesFor("ja"))
        assertNull(profile.copy(mode = null).textLanguagesFor("ja"))
    }

    @Test fun theSameLanguageIsListedOnce() {
        val p = LanguagePrefs(audio = listOf("eng"), subtitles = listOf("en", "spa"), mode = LanguagePrefs.ON)
        assertEquals(listOf("en", "spa"), p.textOrder)
    }

    @Test fun tracksAreNamedByLanguage() {
        assertEquals("English", TrackNames.name(null, "en", Locale.US))
        assertEquals("English", TrackNames.name("eng", "en", Locale.US))
        assertEquals("Spanish", TrackNames.name("ES", null, Locale.US))
        assertEquals("English", TrackNames.name("English", "en", Locale.US))
        assertEquals("Commentary · English", TrackNames.name("Commentary", "en", Locale.US))
        assertEquals("TV", TrackNames.name("TV", null, Locale.US))
        assertNull(TrackNames.name(null, "und", Locale.US))
    }

    @Test fun aBusyChannelAsksAgainForAboutAMinute() {
        assertEquals(5_000L, ChannelBusy.nextDelayMs(null, 0))
        assertEquals(7_000L, ChannelBusy.nextDelayMs(7, 0))
        assertEquals(15_000L, ChannelBusy.nextDelayMs(120, 0))
        assertEquals(5_000L, ChannelBusy.nextDelayMs(5, 55_000))
        assertNull(ChannelBusy.nextDelayMs(5, 56_000))
        assertTrue(ChannelBusy.applies(ClientError.Busy(5, status = 503, code = "busy"), liveChannel = true))
        assertFalse(ChannelBusy.applies(ClientError.Busy(5, status = 503, code = "channel_busy"), liveChannel = false))
        // A 429 is "another of your videos is starting", not the channel.
        assertFalse(ChannelBusy.applies(ClientError.Busy(5, status = 429, code = "busy"), liveChannel = true))
    }

    @Test fun liveDelayIsATargetOffsetOnlyBehindTheEdge() {
        assertNull(PlayerPrefs.targetOffsetMs(0))
        assertEquals(20_000L, PlayerPrefs.targetOffsetMs(20))
        assertEquals("Live edge", PlayerPrefs.liveDelayLabel(0))
        assertEquals("30 seconds behind", PlayerPrefs.liveDelayLabel(30))
    }

    @Test fun languageListsHoldFourInOrder() {
        var l = listOf<String>()
        for (c in listOf("eng", "spa", "fre", "ger", "ita")) l = LanguageEdit.add(l, c)
        assertEquals(listOf("eng", "spa", "fre", "ger"), l)
        assertEquals(listOf("eng"), LanguageEdit.add(listOf("eng"), "en"))
        assertEquals(listOf("spa", "eng", "fre", "ger"), LanguageEdit.move(l, "spa", -1))
        assertEquals(l, LanguageEdit.move(l, "eng", -1))
        assertEquals(listOf("eng", "fre", "ger"), LanguageEdit.remove(l, "spa"))
        assertFalse(LanguageEdit.available(listOf("eng")).any { it.first == "eng" })
        assertEquals("English", LanguageEdit.name("eng"))
    }
}
