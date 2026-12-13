package io.github.reeltinee.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.reeltinee.app.ui.screens.ActionButton
import io.github.reeltinee.app.ui.screens.TitleActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * The title page's buttons on a phone held upright, about 328 dp across (reeltinee-android issue
 * 120): one row squeezed the last buttons and wrapped their labels. Each button keeps its own size
 * and fits, on a second line when needed.
 */
@RunWith(AndroidJUnit4::class)
class TitleActionsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun fourButtonsFitAnUprightPhone() {
        val bounds = HashMap<String, Rect>()
        var widthPx = 0f
        compose.setContent {
            widthPx = with(LocalDensity.current) { 328.dp.toPx() }
            Box(Modifier.requiredWidth(328.dp)) {
                TitleActions {
                    for ((label, icon) in listOf(
                        "Resume · 1 h 12 min left" to Icons.Filled.PlayArrow, "From the start" to Icons.Outlined.Replay,
                        "Favorite" to Icons.Outlined.FavoriteBorder, "Mark watched" to Icons.Outlined.CheckCircle,
                    )) {
                        ActionButton(label, icon, primary = label.startsWith("Resume"), modifier = Modifier.onGloballyPositioned { bounds[label] = it.boundsInRoot() }) {}
                    }
                }
            }
        }
        compose.waitForIdle()
        assertEquals(4, bounds.size)
        val left = bounds.values.minOf { it.left }
        val height = bounds.getValue("Favorite").height
        for ((label, b) in bounds) {
            assertTrue("$label runs past the screen: $b", b.right - left <= widthPx + 1)
            assertTrue("$label is squeezed: $b", b.width > 0)
            // A wrapped label makes its button taller than a one-line one.
            assertTrue("$label wrapped: ${b.height} vs $height", abs(b.height - height) <= 1)
        }
        assertTrue("they wrap onto a second line", bounds.values.map { it.top }.distinct().size > 1)
    }
}
