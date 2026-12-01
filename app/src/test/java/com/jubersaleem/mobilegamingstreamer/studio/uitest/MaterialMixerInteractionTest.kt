package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.jubersaleem.mobilegamingstreamer.*
import com.jubersaleem.mobilegamingstreamer.capture.AudioStudioStore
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
@Config(qualifiers = "w411dp-h880dp", sdk = [34])
class MaterialMixerInteractionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private fun sliders() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
    @Test fun microphoneGainChangesTheRealStoreWithoutChangingGameOrMaster() {
        compose.setContent { MgsTheme { StudioShell(StudioUiState(page = "AUDIO"), StudioActions()) } }
        sliders()[0].performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(1.25f) }
        assertEquals(1.25f, AudioStudioStore.settings.micGain, .001f)
        assertEquals(1f, AudioStudioStore.settings.gameGain, .001f)
        assertEquals(1f, AudioStudioStore.settings.masterGain, .001f)
    }
    @Test fun draggingMixerNeverSwipesToAnotherMainTab() {
        val pages = mutableListOf<String>()
        compose.setContent { MgsTheme { StudioShell(StudioUiState(page = "AUDIO"), StudioActions(onPageChange = { pages += it })) } }
        sliders()[0].performScrollTo().performTouchInput { swipe(center, centerRight, 400) }
        assertTrue("Slider drag navigated to $pages", pages.isEmpty())
        assertTrue("Thumb drag did not change the mic gain: ${AudioStudioStore.settings.micGain}", AudioStudioStore.settings.micGain > 1f)
    }
    @Test fun declinedCaptureStatusRemainsReadableWhileIdle() {
        val status = "Android screen sharing was declined"
        compose.setContent { MgsTheme { StudioShell(StudioUiState(page = "STREAM", status = status), StudioActions()) } }
        compose.onNodeWithText(status).performScrollTo().assertIsDisplayed()
    }
    @Test fun lightThemeUsesDarkReadableSystemBarIcons() {
        compose.setContent { MgsTheme(darkTheme = false) { StudioShell(StudioUiState(page = "AUDIO"), StudioActions()) } }
        compose.waitForIdle()
        val bars = androidx.core.view.WindowCompat.getInsetsController(compose.activity.window, compose.activity.window.decorView)
        assertTrue(bars.isAppearanceLightStatusBars)
        assertTrue(bars.isAppearanceLightNavigationBars)
    }
    @Test fun darkThemeUsesLightSystemBarIcons() {
        compose.setContent { MgsTheme(darkTheme = true) { StudioShell(StudioUiState(page = "AUDIO"), StudioActions()) } }
        compose.waitForIdle()
        val bars = androidx.core.view.WindowCompat.getInsetsController(compose.activity.window, compose.activity.window.decorView)
        assertTrue(!bars.isAppearanceLightStatusBars)
        assertTrue(!bars.isAppearanceLightNavigationBars)
    }

}
