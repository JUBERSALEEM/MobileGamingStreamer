package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.isDialog
import com.jubersaleem.mobilegamingstreamer.studio.navigation.SceneStudioRoute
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
        compose.onNodeWithText("Audio source").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/arcstream_audio.png")
    }
    @Test fun streamIdle() {
        show("STREAM")
        compose.onNodeWithText("GO LIVE").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/arcstream_stream.png")
    }
    // Match the API 34 install-verification emulator for native modal capture.
    @Config(sdk = [34], qualifiers = "w411dp-h900dp")
    @Test fun populatedEditorAndInspector() {
        // A native screenshot must have stable pixels. Live widget behavior is
        // covered separately; keep this fixture static rather than freezing
        // Compose's clock while performScrollTo waits for layout frames.
        val showcase = portraitShowcaseScene()
        val scene = showcase.copy(layers = showcase.layers.map { layer ->
            if (layer.kind == com.jubersaleem.mobilegamingstreamer.scene.SceneLayerKind.CLOCK ||
                layer.kind == com.jubersaleem.mobilegamingstreamer.scene.SceneLayerKind.TIMER)
                layer.copy(kind = com.jubersaleem.mobilegamingstreamer.scene.SceneLayerKind.TEXT, text = "Static capture label")
            else layer
        })
        val editor = SceneEditorState().apply { selectLayer(scene.id, "l1") }
        compose.setContent { StudioShell(StudioUiState(page = "SCENES", scenes = listOf(scene), activeSceneId = scene.id,
            sceneRoute = SceneStudioRoute.Editor(scene.id)), StudioActions(), editor) }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/arcstream_populated_editor.png")
        compose.onNodeWithText("Inspect selected layer").performScrollTo()
        compose.onNodeWithText("Inspect selected layer").performClick()
        compose.onNodeWithText("Layer inspector · TEXT").assertIsDisplayed()
        compose.onNode(isDialog()).captureRoboImage("build/outputs/roborazzi/arcstream_layer_inspector.png")
    }

}
