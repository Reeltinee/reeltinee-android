package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.Channel
import io.github.reeltinee.app.api.GuidePage
import io.github.reeltinee.app.api.GuideRow
import io.github.reeltinee.app.api.HomeRows
import io.github.reeltinee.app.api.ItemPage
import io.github.reeltinee.app.api.LibraryLanding
import io.github.reeltinee.app.api.Me
import io.github.reeltinee.app.api.NowNext
import io.github.reeltinee.app.api.Preferences
import io.github.reeltinee.app.api.Programme
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.ui.screens.HomeStore
import io.github.reeltinee.app.ui.screens.TileKind
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class HomeGuideTest {
    private val client = mockk<ReeltineeClient> {
        coEvery { home() } returns HomeRows(emptyList())
        coEvery { preferences() } returns Preferences()
        coEvery { me() } returns Me("member", "member")
        coEvery { landing(null) } returns LibraryLanding()
        coEvery { titles(any(), "added", limit = 40) } returns ItemPage(emptyList())
        coEvery { dvrRecordings() } returns emptyList()
    }

    @Test fun failedLookupKeepsLiveUntilAnEmptyGuideIsConfirmed() = runTest {
        val store = HomeStore(client, backgroundScope) {}
        coEvery { client.guide(any(), any(), null, null, 50) } throws IllegalStateException("offline")
        store.refresh()
        assertTrue(store.presence().live)
        assertTrue(store.tileFailed(TileKind.Live))
        backgroundScope.launch { store.loadNowNextLoop() }
        testScheduler.runCurrent()
        val channel = Channel("one", title = "One")
        coEvery { client.guide(any(), any(), null, null, 50) } returns
            GuidePage("a", "b", listOf(GuideRow(channel, emptyList())))
        coEvery { client.nowNext("one") } returns NowNext(channel)
        store.refresh()
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        testScheduler.runCurrent()
        assertTrue(store.presence().live)
        assertFalse(store.tileFailed(TileKind.Live))
        assertTrue("one" in store.nn)
        coEvery { client.guide(any(), any(), null, null, 50) } returns GuidePage("a", "b", emptyList())
        store.refresh()
        assertFalse(store.tileFailed(TileKind.Live))
        assertFalse(store.presence().live)
    }

    @Test fun firstGuideChannelGetsFreshProgramsEvenWhenHomeHasNoChannels() = runTest {
        val store = HomeStore(client, backgroundScope) { throw it }
        val ch = Channel("one", title = "One")
        val now = Instant.now()
        val snapshot = Programme(now.minusSeconds(100).toString(), now.plusSeconds(100).toString(), "Old listing")
        coEvery { client.guide(any(), any(), null, null, 50) } returns
            GuidePage("a", "b", listOf(GuideRow(ch, listOf(snapshot))))
        coEvery { client.nowNext("one") } returns NowNext(ch, snapshot.copy(title = "Updated"))
        store.refresh()
        assertEquals("Old listing", store.featuredChannel?.now?.title)
        backgroundScope.launch { store.loadNowNextLoop() }
        testScheduler.runCurrent()
        assertEquals("Updated", store.featuredChannel?.now?.title)
    }
}
