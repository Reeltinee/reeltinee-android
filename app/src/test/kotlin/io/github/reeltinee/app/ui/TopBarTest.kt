package io.github.reeltinee.app.ui

import androidx.compose.animation.core.Spring
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The single sliding focus line's state and critically damped spring. */
class TopBarTest {
    @Test fun focusFrameTracksActiveOwnerAndIgnoresStaleBlur() {
        val state = FocusFrameState()
        val first = Rect(10f, 20f, 110f, 120f)
        val second = Rect(200f, 20f, 340f, 120f)
        state.focus("live", first, 12f)
        assertEquals(first, state.target?.rect)

        state.focus("movies", second, 12f)
        assertEquals(second, state.target?.rect)

        // Blurring the previously focused tile must not clear the newly focused tile's frame.
        state.blur("live")
        assertEquals(second, state.target?.rect)

        state.blur("movies")
        assertNull(state.target)
    }

    @Test fun motionSpringsAreCriticallyDampedWithNoBounce() {
        val focus = TileMotion.springSpec(TileMotion.FOCUS_RESPONSE)
        val open = TileMotion.springSpec(TileMotion.OPEN_RESPONSE)
        assertEquals(Spring.DampingRatioNoBouncy, focus.dampingRatio, 0.0001f)
        assertEquals(Spring.DampingRatioNoBouncy, open.dampingRatio, 0.0001f)
        assert(focus.stiffness > open.stiffness)
    }
}
