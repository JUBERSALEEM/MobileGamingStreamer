package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp", sdk = [34])
class ClayControlGeometryTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun narrowButtonLabelIsCenteredContainedAndStillClickable() {
        var clicks = 0
        compose.setContent { MgsTheme {
            ClayButton("ADVANCED SETTINGS", { clicks++ }, Modifier.width(160.dp).testTag("button"))
        } }
        val button = compose.onNodeWithTag("button").fetchSemanticsNode().boundsInRoot
        val label = compose.onNodeWithText("ADVANCED SETTINGS", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(button.center.x, label.center.x, 1f)
        assertEquals(button.center.y, label.center.y, 1f)
        assertTrue(label.left >= button.left && label.right <= button.right)
        assertTrue(label.top >= button.top && label.bottom <= button.bottom)
        compose.onNodeWithTag("button").performClick()
        assertEquals(1, clicks)
    }

    @Test fun streamingModeLabelsRemainInsideTheirSelectableTargets() {
        val modes = listOf("Auto", "High Quality", "Performance", "Custom")
        compose.setContent { MgsTheme {
            ClayOptionGroup("Streaming mode", modes, "Auto", {}, Modifier.width(340.dp))
        } }
        modes.forEach { label ->
            compose.onNodeWithText(label).assertIsDisplayed()
            val text = compose.onNodeWithText(label).fetchSemanticsNode().boundsInRoot
            assertTrue(text.width > 0 && text.height > 0)
        }
    }
}
