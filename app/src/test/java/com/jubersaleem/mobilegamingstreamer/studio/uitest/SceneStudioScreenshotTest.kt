package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.jubersaleem.mobilegamingstreamer.*
import com.jubersaleem.mobilegamingstreamer.studio.editor.SceneEditorState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h1200dp")
class SceneStudioScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private fun show(page: String) {
        compose.setContent { StudioShell(StudioUiState(page = page), StudioActions(), SceneEditorState()) }
    }
    @Test fun settingsNormal() {
        show("SETTINGS")
        compose.onNodeWithText("Your studio, your rules").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/arcstream_settings.png")
    }
    @Test fun scenesEmpty() {
        show("SCENES")
        compose.onNodeWithText("Create scene").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/arcstream_scenes.png")
    }
    @Test fun audioNormal() {
        show("AUDIO")
        compose.onNodeWithText("Stream audio").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/arcstream_audio.png")
    }
    @Test fun streamIdle() {
        show("STREAM")
        compose.onNodeWithText("GO LIVE").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/arcstream_stream.png")
    }
}
