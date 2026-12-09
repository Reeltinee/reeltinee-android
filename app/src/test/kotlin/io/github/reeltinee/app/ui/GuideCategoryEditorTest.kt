package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.Category
import io.github.reeltinee.app.api.GuideCategoryPref
import io.github.reeltinee.app.api.Preferences
import io.github.reeltinee.app.ui.screens.GuideCategoryEditor
import io.github.reeltinee.app.ui.screens.GuideCategoryOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class GuideCategoryEditorTest {
    private val server = listOf(Category("news", "News", false), Category("sports", "Sports", false), Category("kids", "Kids", false))
    private val defaultOrder = listOf(Category("kids", "Kids", false), Category("news", "News", false), Category("sports", "Sports", false))

    private class Fake {
        val saves = mutableListOf<List<GuideCategoryPref>?>()
        var fail = false
        var gate: CompletableDeferred<Unit>? = null
        var prefs: Preferences = Preferences(guideCategories = emptyList())
        var all: List<Category> = emptyList()
    }

    private fun editor(scope: CoroutineScope, fake: Fake) = GuideCategoryEditor(
        scope,
        loadPrefs = { fake.prefs },
        loadAll = { fake.all },
        save = { list ->
            fake.gate?.await()
            fake.saves += list
            if (fake.fail) throw IOException("offline")
        },
    )

    private fun TestScope.loaded(fake: Fake): GuideCategoryEditor {
        fake.all = server
        return editor(this, fake).also { it.load(); advanceUntilIdle() }
    }

    @Test fun supportComesFromThePreferencesKey() = runTest {
        val fake = Fake()
        val e = editor(this, fake)
        e.checkSupport(); advanceUntilIdle()
        assertEquals(true, e.supported)
        val old = Fake().apply { prefs = Preferences() }
        val e2 = editor(this, old)
        e2.checkSupport(); advanceUntilIdle()
        assertEquals(false, e2.supported)
    }

    @Test fun aChangeShowsAtOnceAndSavesTheWholeListInOrder() = runTest {
        val fake = Fake()
        val e = loaded(fake)
        val hidden = GuideCategoryOrder.setHidden(e.list!!, "sports", true)
        e.change(hidden)
        assertEquals(hidden, e.list)
        advanceUntilIdle()
        assertEquals(listOf(listOf(GuideCategoryPref("news"), GuideCategoryPref("sports", true), GuideCategoryPref("kids"))), fake.saves)
        assertEquals(1, e.saved)
        assertNull(e.error)
    }

    @Test fun aFailedSavePutsBackTheLastListTheServerTook() = runTest {
        val fake = Fake()
        val e = loaded(fake)
        val first = GuideCategoryOrder.toTop(e.list!!, "kids")
        e.change(first); advanceUntilIdle()
        fake.fail = true
        e.change(GuideCategoryOrder.setHidden(first, "news", true)); advanceUntilIdle()
        assertEquals(first, e.list)
        assertEquals(GuideCategoryEditor.SAVE_FAILED, e.error)
        assertEquals(1, e.saved)
    }

    @Test fun quickChangesSaveTheNewestLastAndSkipTheOnesBetween() = runTest {
        val fake = Fake()
        val e = loaded(fake)
        fake.gate = CompletableDeferred()
        val a = GuideCategoryOrder.move(e.list!!, "news", 1)
        e.change(a); advanceUntilIdle()
        val b = GuideCategoryOrder.move(a, "news", 1)
        val c = GuideCategoryOrder.move(b, "kids", -1)
        e.change(b)
        e.change(c)
        assertEquals(c, e.list)
        fake.gate!!.complete(Unit); advanceUntilIdle()
        assertEquals(listOf(GuideCategoryOrder.prefs(a), GuideCategoryOrder.prefs(c)), fake.saves)
        assertEquals(c, e.list)
        assertEquals(2, e.saved)
    }

    @Test fun aFailureWithANewerChangeWaitingLeavesTheScreenAlone() = runTest {
        val fake = Fake()
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val e2 = GuideCategoryEditor(this, { fake.prefs }, { server }, { list ->
            calls++
            if (calls == 1) { gate.await(); throw IOException("offline") }
            fake.saves += list
        })
        e2.load(); advanceUntilIdle()
        val a = GuideCategoryOrder.toTop(e2.list!!, "kids")
        e2.change(a); advanceUntilIdle()
        val b = GuideCategoryOrder.setHidden(a, "news", true)
        e2.change(b)
        gate.complete(Unit); advanceUntilIdle()
        assertEquals(b, e2.list)
        assertNull(e2.error)
        assertEquals(listOf(GuideCategoryOrder.prefs(b)), fake.saves)
    }

    @Test fun resetSendsNullThenShowsTheServersDefaultOrder() = runTest {
        val fake = Fake()
        val e = loaded(fake)
        e.change(GuideCategoryOrder.setHidden(e.list!!, "news", true)); advanceUntilIdle()
        fake.all = defaultOrder
        e.reset()
        // At once: every category shown, in place.
        assertTrue(e.list!!.none { it.hidden == true })
        advanceUntilIdle()
        assertNull(fake.saves.last())
        assertEquals(defaultOrder, e.list)
        assertEquals(2, e.saved)
    }

    @Test fun aLoadWhileASaveIsOnItsWayKeepsTheChange() = runTest {
        val fake = Fake()
        val e = loaded(fake)
        fake.gate = CompletableDeferred()
        val moved = GuideCategoryOrder.toTop(e.list!!, "kids")
        e.change(moved)
        e.load(); advanceUntilIdle()
        assertEquals(moved, e.list)
        fake.gate!!.complete(Unit); advanceUntilIdle()
        assertEquals(moved, e.list)
    }

    @Test fun aFailedLoadSaysSo() = runTest {
        val e = GuideCategoryEditor(this, { Preferences() }, { throw IOException("offline") }, { })
        e.load(); advanceUntilIdle()
        assertNull(e.list)
        assertEquals(GuideCategoryEditor.LOAD_FAILED, e.error)
    }
}
