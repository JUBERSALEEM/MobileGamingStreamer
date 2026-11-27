package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.jubersaleem.mobilegamingstreamer.*
import com.jubersaleem.mobilegamingstreamer.studio.editor.SceneEditorState
import com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h1200dp")
class SceneStudioInteractionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @Test fun addDestinationDispatchesCallback() {
        var calls = 0
        val actions = ArcstreamSettingsActions({}, { calls++ }, {}, {}, { _, _ -> }, {})
        compose.setContent { ArcstreamTheme { ArcstreamSettingsPage(emptyList(), actions) } }
        compose.onNodeWithContentDescription("Add RTMP destination").performClick()
        assertEquals(1, calls)
    }
    @Test fun youtubeSignInIsDirect() {
        var signs = 0; var toggles = 0
        val yt = ArcstreamDestinationUi(CustomDestinationPolicy.YOUTUBE_ID, "YT", Color.Red, "YouTube", "Sign in required", "SIGN IN", false, false, true)
        val actions = ArcstreamSettingsActions({}, {}, { signs++ }, {}, { _, _ -> toggles++ }, {})
        compose.setContent { ArcstreamTheme { ArcstreamSettingsPage(listOf(yt), actions) } }
        compose.onNodeWithText("Sign in required").performClick()
        assertEquals(1, signs); assertEquals(0, toggles)
    }
    @Test fun scenesCreateDispatchesActivityAction() {
        var calls = 0
        compose.setContent { StudioShell(StudioUiState(page = "SCENES"), StudioActions(onCreateScene = { calls++ }), SceneEditorState()) }
        compose.onNodeWithText("Create scene").performClick()
        compose.onNodeWithText("Blank scene").performClick()
        assertEquals(1, calls)
    }
    @Test fun unreadyGoLiveCannotStart() {
        var starts = 0
        compose.setContent { ArcstreamTheme { ArcstreamStreamControlCentre(ArcstreamBroadcastUi("No targets", false, false, false), { starts++ }, {}) } }
        compose.onNodeWithText("GO LIVE").assertIsNotEnabled()
        assertEquals(0, starts)
    }
}
