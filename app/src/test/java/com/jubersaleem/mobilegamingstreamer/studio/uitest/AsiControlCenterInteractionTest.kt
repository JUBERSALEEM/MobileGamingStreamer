package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.jubersaleem.mobilegamingstreamer.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp", sdk = [34])
class AsiControlCenterInteractionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun streamOpensTheRealControlRoute() {
        val pages = mutableListOf<String>()
        compose.setContent { MgsTheme { StudioShell(StudioUiState(page = "STREAM"), StudioActions(onPageChange = { pages += it })) } }
        compose.onNodeWithText("OPEN ASI CONTROL CENTER").performScrollTo().performClick()
        assertEquals(SettingsRoutes.ASI_CONTROL, pages.last())
    }

    @Test fun idleCenterOffersRealNavigationAndDoesNotClaimLiveResults() {
        val pages = mutableListOf<String>()
        compose.setContent { MgsTheme { StudioShell(StudioUiState(page = SettingsRoutes.ASI_CONTROL), StudioActions(onPageChange = { pages += it })) } }
        compose.onNodeWithText("WAITING FOR A STREAMING SESSION").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("VIDEO & AUTO SETTINGS").performScrollTo().performClick()
        assertEquals(SettingsRoutes.OUTPUT_ENGINEERING, pages.last())
        compose.onNodeWithText("BACK TO STREAM").performScrollTo().performClick()
        assertEquals("STREAM", pages.last())
    }
}
