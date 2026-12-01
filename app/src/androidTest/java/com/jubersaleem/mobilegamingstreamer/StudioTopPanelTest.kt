package com.jubersaleem.mobilegamingstreamer

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class StudioTopPanelTest {
    @get:Rule val compose = createComposeRule()

    @Test fun settingsMovesToOverflowAndExistingActionsStillWork() {
        var settings = 0
        var back = 0
        var mode = 0
        compose.setContent {
            MaterialTheme {
                StudioTopPanel("SCENES", "IDLE", { back++ }, { mode++ }, { settings++ })
            }
        }
        compose.onNodeWithText("Studio").assertIsDisplayed()
        compose.onNodeWithContentDescription("Open settings").assertDoesNotExist()
        compose.onNodeWithText("Settings").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("More actions").performClick()
        compose.onNodeWithText("Settings").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, settings); assertEquals(1, back) }
        compose.onNodeWithContentDescription("More actions").performClick()
        // This action remains available both as a header button and in the popup.
        compose.onNodeWithText("Switch to", substring = true).performClick()
        compose.runOnIdle { assertEquals(1, mode) }
    }
}
