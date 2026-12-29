package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.HomeRow
import io.github.reeltinee.app.api.HomeRows
import io.github.reeltinee.app.api.LibraryItem
import io.github.reeltinee.app.api.Me
import io.github.reeltinee.app.api.Preferences
import io.github.reeltinee.app.ui.screens.FirstRunApi
import io.github.reeltinee.app.ui.screens.FirstRunModel
import io.github.reeltinee.app.ui.screens.FirstRunState
import io.github.reeltinee.app.ui.screens.FirstRunState.Step
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** A server that records what the first run sent, and fails what it's told to. */
private class FakeFirstRun(
    val list: List<Channel> = listOf(Channel("c1", title = "One"), Channel("c2", title = "Two"), Channel("c3", title = "Three")),
) : FirstRunApi {
    var channelsFail = false
    val failFavorite = mutableSetOf<String>()
    var failSave = false
    val favorited = mutableListOf<String>()
    var skips = 0
    val finished = mutableListOf<String>()

    override suspend fun channels(): List<Channel> = if (channelsFail) throw IOException("offline") else list
    override suspend fun favorite(ref: String) {
        if (ref in failFavorite) throw IOException("offline")
        synchronized(favorited) { favorited += ref }
    }
    override suspend fun skip() { if (failSave) throw IOException("offline"); skips++ }
    override suspend fun finish(subtitleLanguage: String) { if (failSave) throw IOException("offline"); finished += subtitleLanguage }
}

class FirstRunGateTest {
    private val fresh = Me("u", "ada", newMember = true)
    private val notDone = Preferences(firstRunDone = false)

    @Test fun offeredOnceLoadedToANewMemberWithNoFavoriteChannelsWhoHasNotDoneItNeverToKids() {
        assertTrue(FirstRunModel.wants(notDone, fresh, 0))
        // Preferences not loaded (or failed to load).
        assertFalse(FirstRunModel.wants(null, fresh, 0))
        assertFalse(FirstRunModel.wants(Preferences(firstRunDone = true), fresh, 0))
        assertFalse(FirstRunModel.wants(notDone, fresh.copy(kids = true), 0))
        assertFalse(FirstRunModel.wants(notDone, fresh, 2))
        // Someone who watched before the release (or an older server) isn't welcomed as new.
        assertFalse(FirstRunModel.wants(notDone, Me("u", "ada"), 0))
        assertFalse(FirstRunModel.wants(notDone, null, 0))
    }

    @Test fun favoriteChannelsCountsOnlyTheFavoritesRowsChannels() {
        val home = HomeRows(listOf(
            HomeRow("favorites", "Favorites", listOf(LibraryItem(ref = "c1", kind = "channel", title = "One"), LibraryItem(ref = "m1", kind = "movie", title = "Film"))),
            HomeRow("on_now", "On now", listOf(LibraryItem(ref = "c2", kind = "channel", title = "Two"))),
        ))
        assertEquals(1, FirstRunModel.favoriteChannels(home))
        assertEquals(0, FirstRunModel.favoriteChannels(HomeRows(emptyList())))
        assertEquals(0, FirstRunModel.favoriteChannels(null))
    }

    @Test fun theLibraryNoticeTellsAMemberToWaitAndAnAdminWhereToLinkIt() {
        assertNull(FirstRunModel.notice(null))
        assertNull(FirstRunModel.notice(Me("u", "ada")))
        assertNull(FirstRunModel.notice(Me("u", "ada", library = "connected")))
        val member = FirstRunModel.notice(Me("u", "ada", library = "not_connected"))!!
        assertEquals("Your library isn't connected yet", member.title)
        assertEquals("Live TV works now. Movies and shows appear once your server's admin links your account to it.", member.body)
        val admin = FirstRunModel.notice(Me("u", "ada", library = "not_connected", isAdmin = true))!!
        assertEquals("Your library isn't connected yet", admin.title)
        assertTrue(admin.body.contains("Settings → Sources on the web"))
        assertEquals(FirstRunModel.NO_SOURCES_ADMIN, FirstRunModel.noSourcesNotice(Me("u", "ada", isAdmin = true)).body)
        assertEquals(FirstRunModel.NO_SOURCES_MEMBER, FirstRunModel.noSourcesNotice(null).body)
    }

    @Test fun aLanguageSetElsewhereStillShows() {
        assertEquals(FirstRunModel.LANGUAGES, FirstRunModel.languagesWith(""))
        assertEquals(FirstRunModel.LANGUAGES, FirstRunModel.languagesWith("fre"))
        assertEquals("xho" to "XHO", FirstRunModel.languagesWith("xho").last())
    }

    @Test fun theDoneAndCountLinesCountTheChannels() {
        assertEquals("Live TV has the full guide, and Movies and Shows hold your library.", FirstRunModel.doneText(0))
        assertTrue(FirstRunModel.doneText(1).startsWith("Your channel is in Saved. "))
        assertTrue(FirstRunModel.doneText(3).startsWith("Your 3 channels are in Saved. "))
        assertEquals("None picked yet", FirstRunModel.pickedText(0))
        assertEquals("1 channel picked", FirstRunModel.pickedText(1))
        assertEquals("2 channels picked", FirstRunModel.pickedText(2))
    }
}

class FirstRunStateTest {
    private fun state(api: FakeFirstRun, prefs: Preferences = Preferences()) = FirstRunState(api, prefs)

    @Test fun subtitlesStartFromThePreferences() {
        val api = FakeFirstRun()
        assertEquals("", state(api).subtitleLanguage)
        assertEquals("fre", state(api, Preferences(subtitles = "on", subtitleLanguage = "fre")).subtitleLanguage)
        assertEquals("eng", state(api, Preferences(subtitles = "on")).subtitleLanguage)
        assertEquals("", state(api, Preferences(subtitles = "off", subtitleLanguage = "fre")).subtitleLanguage)
    }

    @Test fun backOnALaterStepGoesBackAStepNotOut() = runBlocking {
        val api = FakeFirstRun()
        val st = state(api)
        st.load()
        assertEquals(Step.Channels, st.step)
        st.next()
        assertEquals(Step.Subtitles, st.step)
        st.next()
        assertEquals(Step.Done, st.step)
        st.back()
        assertEquals(Step.Subtitles, st.step)
        st.back()
        assertEquals(Step.Channels, st.step)
        assertFalse(st.closed)
        assertEquals(0, api.skips)
        // Back on the first step skips.
        st.back()
        assertTrue(st.closed)
        assertEquals(1, api.skips)
        assertTrue(api.finished.isEmpty())
    }

    @Test fun picksFavoriteChannelsAndASubtitleLanguageThenMarksItDone() = runBlocking {
        val api = FakeFirstRun()
        val st = state(api)
        st.load()
        st.toggle("c1")
        st.toggle("c3")
        st.toggle("c2")
        st.toggle("c2")
        assertEquals(setOf("c1", "c3"), st.picked)
        st.next()
        st.subtitleLanguage = "spa"
        st.next()
        st.finish()
        assertTrue(st.closed)
        assertNull(st.error)
        assertEquals(setOf("c1", "c3"), api.favorited.toSet())
        assertEquals(listOf("spa"), api.finished)
        assertEquals(0, api.skips)
    }

    @Test fun subtitlesLeftOffSaveOff() = runBlocking {
        val api = FakeFirstRun()
        val st = state(api)
        st.load()
        st.next(); st.next()
        st.finish()
        assertEquals(listOf(""), api.finished)
        assertTrue(api.favorited.isEmpty())
    }

    @Test fun skippingMarksItDoneAndChangesNothingElse() = runBlocking {
        val api = FakeFirstRun()
        val st = state(api)
        st.load()
        st.toggle("c1")
        st.skip()
        assertTrue(st.closed)
        assertEquals(1, api.skips)
        assertTrue(api.favorited.isEmpty())
        assertTrue(api.finished.isEmpty())
    }

    @Test fun aFailedFavoriteStaysPickedAndOpenForAnotherTry() = runBlocking {
        val api = FakeFirstRun()
        api.failFavorite += "c2"
        val st = state(api)
        st.load()
        st.toggle("c1"); st.toggle("c2")
        st.next(); st.next()
        st.finish()
        assertFalse(st.closed)
        assertEquals(FirstRunModel.SAVE_FAILED, st.error)
        assertEquals(setOf("c2"), st.picked)
        assertTrue(api.finished.isEmpty())
        // The connection is back: only the rest goes again.
        api.failFavorite.clear()
        st.finish()
        assertTrue(st.closed)
        assertNull(st.error)
        assertEquals(listOf("c1", "c2"), api.favorited.sorted())
        assertEquals(1, api.finished.size)
    }

    @Test fun aFailedSaveKeepsItOpenSayingSo() = runBlocking {
        val api = FakeFirstRun()
        api.failSave = true
        val st = state(api)
        st.load()
        st.skip()
        assertFalse(st.closed)
        assertEquals("That didn't save. Check your connection and try again.", st.error)
        st.next(); st.next()
        st.finish()
        assertFalse(st.closed)
        assertEquals(Step.Done, st.step)
        api.failSave = false
        st.finish()
        assertTrue(st.closed)
    }

    @Test fun noChannelsGoesStraightToSubtitlesAndBackThereSkips() = runBlocking {
        val api = FakeFirstRun(list = emptyList())
        val st = state(api)
        st.load()
        assertEquals(Step.Subtitles, st.step)
        st.back()
        assertTrue(st.closed)
        assertEquals(1, api.skips)
    }

    @Test fun channelsThatFailToLoadStillLetThemGoOn() = runBlocking {
        val api = FakeFirstRun()
        api.channelsFail = true
        val st = state(api)
        st.load()
        assertTrue(st.loadFailed)
        assertNull(st.channels)
        assertEquals(Step.Channels, st.step)
        st.next()
        assertEquals(Step.Subtitles, st.step)
        // With no channels to go back to, Back skips.
        st.back()
        assertTrue(st.closed)
    }
}
