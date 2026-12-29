package io.github.reeltinee.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.reeltinee.app.ui.screens.PhoneTitleActions
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class TitleActionsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun longResumeAndAllActionsFitAnUprightPhone() {
        compose.setContent {
            Box(Modifier.requiredWidth(328.dp)) {
                PhoneTitleActions("Resume from 1:12:00", true, true, true, {}, {}, {})
            }
        }
        fun bounds(name: String) = compose.onNodeWithTag("title.$name").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val resume = bounds("play")
        val saved = bounds("save")
        val more = bounds("more")
        assertTrue("Resume takes its own line", saved.top >= resume.bottom && saved.left == resume.left)
        assertTrue("More fits beside Saved", more.left >= saved.right && more.right <= resume.right + 1)
        for (button in listOf(resume, saved, more)) {
            assertTrue("Action is squeezed", button.width >= button.height && abs(button.height - saved.height) <= 1)
        }
    }
}
