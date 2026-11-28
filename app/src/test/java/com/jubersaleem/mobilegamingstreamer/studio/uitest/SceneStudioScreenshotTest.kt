package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.jubersaleem.mobilegamingstreamer.MgsTheme
import com.jubersaleem.mobilegamingstreamer.StudioActions
import com.jubersaleem.mobilegamingstreamer.StudioShell
import com.jubersaleem.mobilegamingstreamer.StudioUiState
import com.jubersaleem.mobilegamingstreamer.scene.ALL_SCENES_COLLECTION_ID
import com.jubersaleem.mobilegamingstreamer.scene.SceneDesignOrientation
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene
import com.jubersaleem.mobilegamingstreamer.scene.switchDesignOrientation
import com.jubersaleem.mobilegamingstreamer.studio.navigation.SceneStudioRoute
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R1–R3 genuine UI screenshots: real production screens with real
 * engine model data, rendered on the JVM (Robolectric native
 * graphics) and captured by Roborazzi. CI uploads the PNGs as PR
 * artifacts for human review; the assertions in each test gate the
 * render. Runs under Gradle CI; excluded from the kotlinc harness
 * by the uitest/ convention.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// Tall window: the default 320x470 viewport only shows the home
// header/collections/CREATE (identical across states), so the
// cards and canvas — the actual R1-R3 deliverables — need room.
@Config(qualifiers = "w411dp-h1200dp")
class SceneStudioScreenshotTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun homeState(scenes: List<StreamScene>) = StudioUiState(
        page = "SCENES",
        scenes = scenes,
        activeSceneId = scenes.firstOrNull()?.id,
        sceneRoute = SceneStudioRoute.Home,
        activeCollectionId = ALL_SCENES_COLLECTION_ID,
        orientation = "LANDSCAPE"
    )

    private fun editorState(scenes: List<StreamScene>, sceneId: String) = StudioUiState(
        page = "SCENES",
        scenes = scenes,
        activeSceneId = scenes.firstOrNull()?.id,
        sceneRoute = SceneStudioRoute.Editor(sceneId),
        orientation = "LANDSCAPE"
    )

    private fun show(state: StudioUiState) {
        compose.setContent {
            MgsTheme {
                StudioShell(state = state, actions = StudioActions())
            }
        }
    }

    @Test fun scenesHomeMulti() {
        val scenes = listOf(
            portraitShowcaseScene(),
            testScene("s2", "Landscape game", orientation = SceneDesignOrientation.LANDSCAPE),
            testScene("s3", "Empty draft", layers = emptyList())
        )
        show(homeState(scenes))
        compose.onNodeWithTag("scenes_home").assertExists()
        compose.onNodeWithText("Showcase").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/scenes_home_multi.png")
    }

    @Test fun scenesHomeEmpty() {
        show(homeState(emptyList()))
        compose.onNodeWithText("No scenes yet").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/scenes_home_empty.png")
    }

    @Test fun sceneEditorEmpty() {
        val scenes = listOf(testScene("s1", "Blank", layers = emptyList()))
        show(editorState(scenes, "s1"))
        compose.onNodeWithTag("scene_editor").assertExists()
        compose.onNodeWithText("SAVED").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/scene_editor_empty.png")
    }

    @Test fun sceneEditorPortraitLayers() {
        val scenes = listOf(portraitShowcaseScene())
        show(editorState(scenes, "show"))
        compose.onNodeWithTag("scene_canvas").assertExists()
        compose.onNodeWithText("LAYERS").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/scene_editor_portrait_layers.png")
    }

    @Test fun sceneEditorLandscapeLayers() {
        val scenes = listOf(
            portraitShowcaseScene().copy(
                id = "wide",
                name = "Wide",
                orientation = SceneDesignOrientation.LANDSCAPE
            )
        )
        show(editorState(scenes, "wide"))
        compose.onNodeWithTag("scene_canvas").assertExists()
        compose.onNodeWithText("ADD SOURCE").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/scene_editor_landscape_layers.png")
    }

    @Test fun sceneEditorDualLayoutPortrait() {
        val scene = dualLayoutScene()
        show(editorState(listOf(scene), "dual"))
        compose.onNodeWithTag("scene_canvas").assertExists()
        compose.onNodeWithText("LAYERS").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/scene_editor_dual_portrait.png")
    }

    @Test fun sceneEditorDualLayoutLandscape() {
        val portrait = dualLayoutScene()
        val scene = portrait.switchDesignOrientation(SceneDesignOrientation.LANDSCAPE)
        // The two sides genuinely differ (the PNG pair carries the
        // visual proof for human review).
        assertFalse(scene.layers == portrait.layers)
        show(editorState(listOf(scene), "dual"))
        compose.onNodeWithTag("scene_canvas").assertExists()
        compose.onNodeWithText("LAYERS").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/scene_editor_dual_landscape.png")
    }
}
