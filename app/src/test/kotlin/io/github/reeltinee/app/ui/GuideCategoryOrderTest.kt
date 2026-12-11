package io.github.reeltinee.app.ui

import io.github.reeltinee.app.api.Category
import io.github.reeltinee.app.api.CategorySource
import io.github.reeltinee.app.api.CategoryList
import io.github.reeltinee.app.api.GuideCategoryPref
import io.github.reeltinee.app.api.Preferences
import io.github.reeltinee.app.api.ReeltineeClient
import io.github.reeltinee.app.ui.screens.GuideCategoryOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideCategoryOrderTest {
    private val list = listOf("news" to "News", "sports" to "Sports", "movies" to "Movies", "kids" to "Kids", "spanish" to "Spanish News")
        .map { Category(it.first, it.second, hidden = false) }

    private fun ids(l: List<Category>) = l.map { it.id }

    @Test fun anOlderServerHasNoGuideCategoriesSoTheEditorStaysHidden() {
        val old = ReeltineeClient.json.decodeFromString(Preferences.serializer(), """{"home_rows":[{"id":"favorites"}]}""")
        assertNull(old.guideCategories)
        assertFalse(GuideCategoryOrder.supported(old))
        assertFalse(GuideCategoryOrder.supported(null))
        // A newer server sends the key: an empty list until the person edits it.
        val fresh = ReeltineeClient.json.decodeFromString(Preferences.serializer(), """{"guide_categories":[]}""")
        assertTrue(GuideCategoryOrder.supported(fresh))
        val edited = ReeltineeClient.json.decodeFromString(Preferences.serializer(), """{"guide_categories":[{"id":"s:news","hidden":true},{"id":"s:kids"}]}""")
        assertEquals(listOf(GuideCategoryPref("s:news", true), GuideCategoryPref("s:kids", false)), edited.guideCategories)
    }

    @Test fun theEditorsListDecodesHiddenAndSource() {
        val all = ReeltineeClient.json.decodeFromString(
            CategoryList.serializer(),
            """{"categories":[{"id":"a","name":"News","kind":"channel","items":4,"hidden":true,"source":{"id":"s","name":"Cable"}},{"id":"b","name":"Kids"}]}""",
        ).categories
        assertEquals(Category("a", "News", true, CategorySource("Cable"), items = 4), all[0])
        assertNull(all[1].hidden)
        assertEquals(listOf(GuideCategoryPref("a", true), GuideCategoryPref("b", false)), GuideCategoryOrder.prefs(all))
    }

    @Test fun theGuideFallsBackToAllChannelsWhenItsCategoryIsHiddenOrGone() {
        val visible = list.filter { it.id != "sports" }
        assertEquals("news", GuideCategoryOrder.fallback("news", visible))
        assertNull(GuideCategoryOrder.fallback("sports", visible))
        assertNull(GuideCategoryOrder.fallback(null, visible))
        assertNull(GuideCategoryOrder.fallback("news", emptyList()))
    }

    @Test fun moveUpAndDownStopAtTheEnds() {
        assertSame(list, GuideCategoryOrder.move(list, "news", -1))
        assertSame(list, GuideCategoryOrder.move(list, "spanish", 1))
        assertSame(list, GuideCategoryOrder.move(list, "nope", 1))
        val down = GuideCategoryOrder.move(list, "news", 1)
        assertEquals(listOf("sports", "news", "movies", "kids", "spanish"), ids(down))
        assertEquals(list, GuideCategoryOrder.move(down, "news", -1))
    }

    @Test fun withAFilterOnAMoveTradesPlacesWithTheNextCategoryShown() {
        val shown = GuideCategoryOrder.filter(list, "news")
        assertEquals(listOf("news", "spanish"), ids(shown))
        val moved = GuideCategoryOrder.move(list, "spanish", -1, shown)
        assertEquals(listOf("spanish", "news", "sports", "movies", "kids"), ids(moved))
        val back = GuideCategoryOrder.move(moved, "spanish", 1, GuideCategoryOrder.filter(moved, "news"))
        assertEquals(listOf("news", "spanish", "sports", "movies", "kids"), ids(back))
        // The last one shown goes no further down.
        assertSame(list, GuideCategoryOrder.move(list, "spanish", 1, shown))
    }

    @Test fun moveToTopPutsItFirstAndKeepsTheRest() {
        assertEquals(listOf("kids", "news", "sports", "movies", "spanish"), ids(GuideCategoryOrder.toTop(list, "kids")))
        assertSame(list, GuideCategoryOrder.toTop(list, "news"))
        assertSame(list, GuideCategoryOrder.toTop(list, "nope"))
    }

    @Test fun showAndHideChangeOnlyThatCategoryAndResetShowsEveryOne() {
        val hidden = GuideCategoryOrder.setHidden(list, "movies", true)
        assertEquals(ids(list), ids(hidden))
        assertEquals(listOf("movies"), hidden.filter { it.hidden == true }.map { it.id })
        assertEquals(list, GuideCategoryOrder.setHidden(hidden, "movies", false))
        assertEquals(list, GuideCategoryOrder.allShown(GuideCategoryOrder.setHidden(hidden, "kids", true)))
    }

    @Test fun theFilterMatchesAnyCaseAndABlankOneShowsAll() {
        assertSame(list, GuideCategoryOrder.filter(list, "  "))
        assertEquals(listOf("kids"), ids(GuideCategoryOrder.filter(list, "KID")))
        assertEquals(emptyList<String>(), ids(GuideCategoryOrder.filter(list, "opera")))
    }

    @Test fun sourceNamesShowOnlyWithMoreThanOneSource() {
        assertFalse(GuideCategoryOrder.manySources(list))
        assertFalse(GuideCategoryOrder.manySources(list.map { it.copy(source = CategorySource("Cable")) }))
        assertTrue(GuideCategoryOrder.manySources(listOf(Category("a", "News", source = CategorySource("Cable")), Category("b", "News", source = CategorySource("IPTV")))))
    }

    @Test fun hundredsOfCategoriesMoveQuickly() {
        val many = (1..2000).map { Category("c$it", "Category $it", hidden = false) }
        val top = GuideCategoryOrder.toTop(many, "c2000")
        assertEquals("c2000", top.first().id)
        assertEquals(2000, top.size)
        assertEquals(2000, GuideCategoryOrder.prefs(top).map { it.id }.toSet().size)
    }
}
