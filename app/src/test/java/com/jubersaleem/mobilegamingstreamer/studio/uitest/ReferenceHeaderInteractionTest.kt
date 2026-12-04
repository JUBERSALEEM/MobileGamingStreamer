package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.jubersaleem.mobilegamingstreamer.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h880dp", sdk = [34])
class ReferenceHeaderInteractionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @Test fun selectorUsesHostCallbackAndActionsRemainReachable() {
        val changes = mutableListOf<MgsMaterial>()
        var back = 0; var settings = 0; var mode = 0
        compose.setContent {
            var material by remember { mutableStateOf(MgsMaterial.CLAY) }
            MgsTheme(material = material) {
                StudioTopPanel("STREAM", "STANDBY", { back++ }, { mode++ }, { settings++ },
                    onMaterial = { material = it; changes += it })
            }
        }
        compose.onNodeWithText("Glass").performClick().assertIsSelected()
        compose.onNodeWithText("Neu").performClick().assertIsSelected()
        compose.onNodeWithText("Clay").performClick().assertIsSelected()
        assertEquals(listOf(MgsMaterial.GLASS, MgsMaterial.NEUMORPHISM, MgsMaterial.CLAY), changes)
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, back)
        compose.onNodeWithContentDescription("App actions").performClick()
        compose.onNodeWithText("Settings").performClick()
        assertEquals(1, settings)
        compose.onNodeWithContentDescription("App actions").performClick()
        compose.onNodeWithText("Switch to dark mode").performClick()
        assertEquals(1, mode)
    }
}
