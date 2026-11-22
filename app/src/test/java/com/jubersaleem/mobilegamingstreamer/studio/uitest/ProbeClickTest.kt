package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.jubersaleem.mobilegamingstreamer.MgsTheme
import com.jubersaleem.mobilegamingstreamer.StudioActions
import com.jubersaleem.mobilegamingstreamer.StudioShell
import com.jubersaleem.mobilegamingstreamer.StudioUiState
import com.jubersaleem.mobilegamingstreamer.scene.ALL_SCENES_COLLECTION_ID
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene
import com.jubersaleem.mobilegamingstreamer.studio.navigation.SceneStudioRoute
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * TEMPORARY diagnostic (deleted once home-click no-ops are
 * understood). Always fails to surface the wiring report.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProbeClickTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun show(state: StudioUiState, actions: StudioActions) {
        compose.setContent {
            MgsTheme {
                StudioShell(state = state, actions = actions)
            }
        }
    }

    @Test fun probeHomeButtonClick() {
        var fired = false
        val scenes = listOf(testScene("s1", "One"))
        show(
            StudioUiState(
                page = "SCENES",
                scenes = scenes,
                activeSceneId = "s1",
                sceneRoute = SceneStudioRoute.Home,
                activeCollectionId = ALL_SCENES_COLLECTION_ID,
                orientation = "LANDSCAPE"
            ),
            StudioActions(onCreateScene = { fired = true })
        )
        val node = compose.onNodeWithText("CREATE NEW SCENE").fetchSemanticsNode()
        val click = node.config.getOrNull(SemanticsActions.OnClick)
        val result = click?.action?.invoke()
        compose.waitForIdle()
        assertTrue(
            "HOME hasClick=${click != null} actionNull=${click?.action == null} " +
                "invokeResult=$result fired=$fired",
            false
        )
    }

    @Test fun probeHomeCardClick() {
        var fired: String? = null
        val scenes = listOf(testScene("s1", "One"))
        show(
            StudioUiState(
                page = "SCENES",
                scenes = scenes,
                activeSceneId = "s1",
                sceneRoute = SceneStudioRoute.Home,
                activeCollectionId = ALL_SCENES_COLLECTION_ID,
                orientation = "LANDSCAPE"
            ),
            StudioActions(onEditScene = { fired = it })
        )
        val node = compose.onNodeWithTag("scene_card_s1").fetchSemanticsNode()
        val click = node.config.getOrNull(SemanticsActions.OnClick)
        val result = click?.action?.invoke()
        compose.waitForIdle()
        assertTrue(
            "CARD hasClick=${click != null} actionNull=${click?.action == null} " +
                "invokeResult=$result fired=$fired",
            false
        )
    }

    @Test fun probeEditorButtonClick() {
        var fired = false
        val scenes = listOf(testScene("s1", "One"))
        show(
            StudioUiState(
                page = "SCENES",
                scenes = scenes,
                activeSceneId = "s1",
                sceneRoute = SceneStudioRoute.Editor("s1"),
                orientation = "LANDSCAPE"
            ),
            StudioActions(onCreateScene = { fired = true })
        )
        val node = compose.onNodeWithText("LAYERS").fetchSemanticsNode()
        val click = node.config.getOrNull(SemanticsActions.OnClick)
        val result = click?.action?.invoke()
        compose.waitForIdle()
        // LAYERS toggles a panel (no callback); just report wiring.
        assertTrue(
            "EDITOR hasClick=${click != null} actionNull=${click?.action == null} " +
                "invokeResult=$result",
            false
        )
    }
}
