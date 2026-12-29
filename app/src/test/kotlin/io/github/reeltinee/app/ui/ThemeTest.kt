package io.github.reeltinee.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.reeltinee.app.ThemeChoice
import io.github.reeltinee.app.contrast
import io.github.reeltinee.app.resolveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {
    private fun ratio(fg: Color, bg: Color): Double =
        contrast(fg.toArgb().toLong() and 0xFFFFFFFFL, bg.toArgb().toLong() and 0xFFFFFFFFL)

    @Test fun defaultThemeIsColorTilesWhenNeverChosen() {
        assertEquals(ThemeChoice.ColorTiles, resolveTheme(null))
        assertEquals(ThemeChoice.ColorTiles, resolveTheme(""))
        assertEquals(ThemeChoice.ColorTiles, resolveTheme("Unknown"))
    }

    @Test fun savedPaletteChoiceIsPreserved() {
        assertEquals(ThemeChoice.ColorTiles, resolveTheme("ColorTiles"))
        assertEquals(ThemeChoice.MidCentury, resolveTheme("MidCentury"))
        assertEquals(ThemeChoice.Sunset, resolveTheme("Sunset"))
        assertEquals(ThemeChoice.Sunset, resolveTheme("MidCentury", demoSunset = true))
    }

    @Test fun settingsListsColorTilesFirstThenLegacyPalettes() {
        assertEquals(
            listOf(ThemeChoice.ColorTiles, ThemeChoice.MidCentury, ThemeChoice.Sunset),
            ThemeChoice.entries,
        )
        assertEquals("Color Tiles", ThemeChoice.ColorTiles.label)
        assertEquals("Mid-Century Modern", ThemeChoice.MidCentury.label)
        assertEquals("Sunset Matinee", ThemeChoice.Sunset.label)
    }

    @Test fun fieldsKeepTypedTextAndHintsReadableOnTheirActualSurfaces() {
        for (choice in ThemeChoice.entries) for (high in listOf(false, true)) {
            val b = brandFor(choice, high)
            val search = b.searchChip.compositeOver(b.tileSearch)
            // Focus changes the border, leaving the field colors alone.
            val selection = b.fieldSelection.backgroundColor
            val pairs = listOf(
                b.text to selection.compositeOver(b.surface),
                b.text to selection.compositeOver(b.background),
                b.tileSearchText to selection.compositeOver(search),
                b.text to b.surface, b.textMuted to b.surface, // Server address and category filter.
                b.text to b.background, // Report a problem.
                b.placeSecondary.compositeOver(b.tileSaved) to b.tileSaved,
                b.tileSearchText to search, b.searchSecondaryText.compositeOver(search) to search,
            )
            for ((fg, bg) in pairs) {
                val r = ratio(fg, bg)
                assertTrue("$choice ($high) $fg on $bg = $r", r >= if (high) 7.0 else 4.5)
            }
        }
    }

    @Test fun everyThemeTokenPairPassesWcagAa() {
        for (choice in ThemeChoice.entries) {
            val b = brandFor(choice)
            assertFalse(b.highContrast)
            val textPairs = listOf(
                "text/background" to (b.text to b.background),
                "text/surface" to (b.text to b.surface),
                "text/surfaceRaised" to (b.text to b.surfaceRaised),
                "textMuted/background" to (b.textMuted to b.background),
                "textMuted/surface" to (b.textMuted to b.surface),
                "accentText/background" to (b.accentText to b.background),
                "accentText/surface" to (b.accentText to b.surface),
                "actionText/action" to (b.actionText to b.action),
                "liveText/live" to (b.liveText to b.live),
                "tileSearchText/tileSearch" to (b.tileSearchText to b.tileSearch),
                "text/guideNow" to (b.text to b.guideNow),
                "text/tileLive" to (b.text to b.tileLive),
                "text/tileContinue" to (b.text to b.tileContinue),
                "text/tileSuggestions" to (b.text to b.tileSuggestions),
                "text/tileMovies" to (b.text to b.tileMovies),
                "text/tileShows" to (b.text to b.tileShows),
                "text/tileSaved" to (b.text to b.tileSaved),
            )
            for ((name, pair) in textPairs) {
                val r = ratio(pair.first, pair.second)
                assertTrue("${choice.name} $name = %.2f:1".format(r), r >= 4.5)
            }
            val graphicPairs = listOf(
                "focus/background" to (b.focus to b.background),
                "progress/surfaceRaised" to (b.progress to b.surfaceRaised),
                "action/background" to (b.action to b.background),
            )
            for ((name, pair) in graphicPairs) {
                val r = ratio(pair.first, pair.second)
                assertTrue("${choice.name} $name = %.2f:1".format(r), r >= 3.0)
            }
        }
    }

    @Test fun highContrastRaisesEveryTextPairToAaaInAllThreeThemes() {
        for (choice in ThemeChoice.entries) {
            val b = brandFor(choice, highContrast = true)
            assertTrue(b.highContrast)
            assertEquals(b.text, b.textMuted)
            val textPairs = listOf(
                "text/background" to (b.text to b.background),
                "text/surface" to (b.text to b.surface),
                "text/surfaceRaised" to (b.text to b.surfaceRaised),
                "textMuted/background" to (b.textMuted to b.background),
                "textMuted/surface" to (b.textMuted to b.surface),
                "accentText/background" to (b.accentText to b.background),
                "accentText/surface" to (b.accentText to b.surface),
                "actionText/action" to (b.actionText to b.action),
                "liveText/live" to (b.liveText to b.live),
                "tileSearchText/tileSearch" to (b.tileSearchText to b.tileSearch),
                "text/guideNow" to (b.text to b.guideNow),
                "text/tileLive" to (b.text to b.tileLive),
                "text/tileContinue" to (b.text to b.tileContinue),
                "text/tileSuggestions" to (b.text to b.tileSuggestions),
                "text/tileMovies" to (b.text to b.tileMovies),
                "text/tileShows" to (b.text to b.tileShows),
                "text/tileSaved" to (b.text to b.tileSaved),
            )
            for ((name, pair) in textPairs) {
                val r = ratio(pair.first, pair.second)
                assertTrue("${choice.name} high-contrast $name = %.2f:1".format(r), r >= 7.0)
            }
        }
    }

    @Test fun typographyUsesZeroTrackingForUiAndTightTrackingForDisplay() {
        val t = typography()
        for (style in listOf(t.displayLarge, t.displayMedium, t.displaySmall, t.headlineLarge, t.headlineMedium, t.headlineSmall)) {
            assertEquals((-0.015).em, style.letterSpacing)
        }
        for (style in listOf(t.titleLarge, t.titleMedium, t.titleSmall, t.bodyLarge, t.bodyMedium, t.bodySmall, t.labelLarge, t.labelMedium, t.labelSmall)) {
            assertEquals(0.sp, style.letterSpacing)
        }
    }
}
