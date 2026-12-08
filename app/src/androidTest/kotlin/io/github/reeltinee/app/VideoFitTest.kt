package io.github.reeltinee.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.reeltinee.app.ui.screens.videoFit
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/** The picture keeps its own shape inside the screen: bars, never a stretch. */
@RunWith(AndroidJUnit4::class)
class VideoFitTest {
    @get:Rule val compose = createComposeRule()

    private fun fitted(parent: IntSize, aspect: Float): IntSize {
        var measured = IntSize.Zero
        compose.setContent {
            val d = LocalDensity.current
            // Required: the test window may be smaller than the screen being stood in for.
            Box(Modifier.requiredSize(with(d) { parent.width.toDp() }, with(d) { parent.height.toDp() })) {
                Box(Modifier.align(Alignment.Center).then(videoFit(aspect)).onSizeChanged { measured = it })
            }
        }
        compose.waitForIdle()
        return measured
    }

    // Within a pixel: dp round trips and the aspect's own rounding.
    private fun assertNear(expected: IntSize, actual: IntSize) =
        assertTrue("expected $expected, got $actual", abs(expected.width - actual.width) <= 1 && abs(expected.height - actual.height) <= 1)

    @Test fun scopeFilmHasBarsAboveAndBelow() = assertNear(IntSize(1920, 803), fitted(IntSize(1920, 1080), 2.39f))

    @Test fun widescreenFillsTheScreen() = assertNear(IntSize(1920, 1080), fitted(IntSize(1920, 1080), 16f / 9f))

    @Test fun fourByThreeHasBarsAtTheSides() = assertNear(IntSize(1440, 1080), fitted(IntSize(1920, 1080), 4f / 3f))

    @Test fun uprightPhoneFitsByWidth() = assertNear(IntSize(1080, 607), fitted(IntSize(1080, 2400), 16f / 9f))
}
