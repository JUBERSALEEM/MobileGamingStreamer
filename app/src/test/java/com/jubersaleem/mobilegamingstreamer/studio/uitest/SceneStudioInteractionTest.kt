package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.jubersaleem.mobilegamingstreamer.MgsTheme
import com.jubersaleem.mobilegamingstreamer.StudioActions
import com.jubersaleem.mobilegamingstreamer.StudioShell
import com.jubersaleem.mobilegamingstreamer.StudioUiState
import com.jubersaleem.mobilegamingstreamer.scene.ALL_SCENES_COLLECTION_ID
import com.jubersaleem.mobilegamingstreamer.scene.SceneDesignOrientation
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneCollection
import com.jubersaleem.mobilegamingstreamer.scene.switchDesignOrientation
import com.jubersaleem.mobilegamingstreamer.studio.editor.SceneEditorState
import com.jubersaleem.mobilegamingstreamer.studio.navigation.SceneStudioRoute
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * R1–R3 Scene Studio navigation + interaction tests. Real
 * production screens ([StudioShell] with real state/actions),
 * rendered on the JVM via Robolectric — runs under Gradle CI;
 * excluded from the kotlinc harness by the uitest/ convention.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SceneStudioInteractionTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun recordActions(log: MutableList<String>) = StudioActions(
        onEditScene = { log += "edit:$it" },
        onCreateScene = { log += "create" },
        onCreateSceneFromTemplate = { log += "createTemplate:$it" },
        onActiveScene = { log += "active:$it" },
        onDuplicateScene = { log += "dupeScene:$it" },
        onDeleteScene = { log += "delScene:$it" },
        onRenameScene = { id, name -> log += "renScene:$id=$name" },
        onSelectCollection = { log += "selCol:$it" },
        onSceneOrientation = { id, o -> log += "orient:$id=$o" },
        onDuplicateLayer = { sid, lid -> log += "dupeLayer:$sid=$lid" }
    )

    private fun homeState(
        scenes: List<StreamScene>,
        activeSceneId: String? = scenes.firstOrNull()?.id,
        collections: List<StreamSceneCollection> = emptyList(),
        activeCollectionId: String = ALL_SCENES_COLLECTION_ID
    ) = StudioUiState(
        page = "SCENES",
        scenes = scenes,
        activeSceneId = activeSceneId,
        sceneRoute = SceneStudioRoute.Home,
        sceneCollections = collections,
        activeCollectionId = activeCollectionId,
        orientation = "LANDSCAPE"
    )

    private fun editorState(
        scenes: List<StreamScene>,
        sceneId: String = scenes.first().id
    ) = StudioUiState(
        page = "SCENES",
        scenes = scenes,
        activeSceneId = scenes.firstOrNull()?.id,
        sceneRoute = SceneStudioRoute.Editor(sceneId),
        orientation = "LANDSCAPE"
    )

    private fun show(state: StudioUiState, actions: StudioActions) {
        compose.setContent {
            MgsTheme {
                StudioShell(state = state, actions = actions)
            }
        }
    }

    @Test fun homeCardOpensEditor() {
        val log = mutableListOf<String>()
        show(
            homeState(listOf(testScene("s1", "One"), testScene("s2", "Two"))),
            recordActions(log)
        )
        compose.onNodeWithTag("scenes_home").assertExists()
        compose.onNodeWithTag("scene_card_s1").performScrollTo().performClick()
        assertEquals(listOf("edit:s1"), log)
    }

    @Test fun editorBackReturnsHome() {
        val log = mutableListOf<String>()
        show(editorState(listOf(testScene("s1", "One"))), recordActions(log))
        compose.onNodeWithTag("scene_editor").assertExists()
        compose.onNodeWithContentDescription("Back to Scenes").performClick()
        assertEquals(listOf("edit:null"), log)
    }

    @Test fun danglingEditorTargetFallsBackToHome() {
        show(editorState(listOf(testScene("s1", "One")), sceneId = "ghost"), StudioActions())
        compose.onNodeWithTag("scenes_home").assertExists()
        compose.onNodeWithTag("scene_editor").assertDoesNotExist()
    }

    @Test fun createSceneFromHome() {
        // K7 single path: CREATE opens the template picker; the
        // blank row preserves the old direct-create callback.
        val log = mutableListOf<String>()
        show(homeState(listOf(testScene("s1", "One"))), recordActions(log))
        compose.onNodeWithText("CREATE NEW SCENE").performScrollTo().performClick()
        compose.onNodeWithText("Blank scene").assertExists()
        compose.onNodeWithText("CREATE").performClick()
        assertEquals(listOf("create"), log)
    }

    @Test fun emptyHomeOffersSingleCreateAction() {
        val log = mutableListOf<String>()
        show(homeState(emptyList()), recordActions(log))
        compose.onNodeWithText("No scenes yet").assertExists()
        compose.onNodeWithText("CREATE SCENE").performScrollTo().performClick()
        compose.onNodeWithText("Blank scene").assertExists()
        compose.onNodeWithText("CREATE").performClick()
        assertEquals(listOf("create"), log)
    }

    @Test fun templatePickerInstantiatesTemplate() {
        val log = mutableListOf<String>()
        show(homeState(listOf(testScene("s1", "One"))), recordActions(log))
        compose.onNodeWithText("CREATE NEW SCENE").performScrollTo().performClick()
        compose.onNodeWithText("Title card").assertExists()
        compose.onAllNodesWithText("USE")[0].performClick()
        assertEquals(listOf("createTemplate:title_card"), log)
    }

    @Test fun cardSetActiveDuplicateAndDelete() {
        val log = mutableListOf<String>()
        show(homeState(listOf(testScene("s1", "One"))), recordActions(log))
        compose.onNodeWithContentDescription("Set as active scene").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Duplicate scene").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Delete scene").performScrollTo().performClick()
        assertEquals(listOf("active:s1", "dupeScene:s1", "delScene:s1"), log)
    }

    @Test fun renameDialogCommitsTrimmedName() {
        val log = mutableListOf<String>()
        show(homeState(listOf(testScene("s1", "One"))), recordActions(log))
        compose.onNodeWithContentDescription("Rename scene").performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("One")).performTextClearance()
        compose.onNode(hasSetTextAction()).performTextInput("  Renamed  ")
        compose.onNodeWithText("RENAME").performClick()
        assertEquals(listOf("renScene:s1=Renamed"), log)
    }

    @Test fun deleteConfirmationDialogRenders() {
        val base = homeState(listOf(testScene("s1", "One")))
        show(base.copy(sceneDeleteTargetName = "One"), StudioActions())
        compose.onNodeWithText("DELETE SCENE").assertExists()
        compose.onNodeWithText("Delete \"One\" and all its layers? This cannot be undone.")
            .assertExists()
    }

    @Test fun collectionSelectSwitches() {
        val log = mutableListOf<String>()
        show(
            homeState(
                listOf(testScene("s1", "One")),
                collections = listOf(testCollection("c1", "Sets", listOf("s1")))
            ),
            recordActions(log)
        )
        compose.onNodeWithText("Sets (1)").performScrollTo().performClick()
        assertEquals(listOf("selCol:c1"), log)
    }

    @Test fun orientationSelectorSwitchesDesignOrientation() {
        val log = mutableListOf<String>()
        show(editorState(listOf(testScene("s1", "One"))), recordActions(log))
        compose.onNodeWithTag("scene_canvas").assertExists()
        compose.onNodeWithText("SAVED").assertExists()
        // The hub's segmented control sits above the editor, so the
        // orientation row can start below the fold on short test
        // windows — scroll it into view first (sibling convention).
        compose.onNodeWithText("Portrait").performScrollTo().performClick()
        assertEquals(listOf("orient:s1=PORTRAIT"), log)
    }

    @Test fun layersButtonOpensManagerSheet() {
        show(editorState(listOf(testScene("s1", "One"))), StudioActions())
        compose.onNodeWithText("ADD TEXT").assertDoesNotExist()
        compose.onNodeWithText("LAYERS").performScrollTo().performClick()
        compose.onNodeWithText("ADD TEXT").assertExists()
        compose.onNodeWithContentDescription("Close layer manager").performClick()
        compose.onNodeWithText("ADD TEXT").assertDoesNotExist()
    }

    @Test fun addSourceButtonOpensPickerSheet() {
        show(editorState(listOf(testScene("s1", "One"))), StudioActions())
        compose.onNodeWithText("NEW SOURCE:").assertDoesNotExist()
        compose.onNodeWithText("ADD SOURCE").performScrollTo().performClick()
        compose.onNodeWithText("NEW SOURCE:").assertExists()
        compose.onNodeWithContentDescription("Close source picker").performClick()
        compose.onNodeWithText("NEW SOURCE:").assertDoesNotExist()
    }

    @Test fun selectedLayerShowsContextualActions() {
        val log = mutableListOf<String>()
        val editor = SceneEditorState()
        editor.selectLayer("s1", "l1")
        compose.setContent {
            MgsTheme {
                StudioShell(
                    state = editorState(listOf(testScene("s1", "One"))),
                    actions = recordActions(log),
                    editorState = editor
                )
            }
        }
        compose.onNodeWithContentDescription("Duplicate selected layer")
            .performScrollTo().performClick()
        assertTrue(log.contains("dupeLayer:s1=l1"))
    }

    @Test fun editorEmptySceneExplainsNextStep() {
        // R6: the empty-layers hint lives in the Layer Manager
        // sheet (the editor canvas-first view stays uncluttered).
        show(editorState(listOf(testScene("s1", "One", layers = emptyList()))), StudioActions())
        compose.onNodeWithText("No layers yet. Add a text layer to start composing.")
            .assertDoesNotExist()
        compose.onNodeWithText("LAYERS").performScrollTo().performClick()
        compose.onNodeWithText("No layers yet. Add a text layer to start composing.")
            .assertExists()
    }

    @Test fun canvasWarnsWhenOutputReusesUndesignedLayout() {
        // Portrait scene, landscape stream output (editorState fixes
        // output to LANDSCAPE), no landscape layout designed — the
        // canvas must say these placements will be reused.
        val portrait = testScene("s1", "One", orientation = SceneDesignOrientation.PORTRAIT)
        show(editorState(listOf(portrait)), StudioActions())
        compose.onNodeWithTag("scene_canvas").assertExists()
        compose.onNodeWithText("layers without a landscape layout", substring = true)
            .assertExists()
    }

    @Test fun canvasSilentWhenAlternateLayoutDesigned() {
        // Same mismatch, but the landscape side was designed (adopted
        // through the real switch path) — no warning.
        val designed = testScene("s1", "One", orientation = SceneDesignOrientation.LANDSCAPE)
            .switchDesignOrientation(SceneDesignOrientation.PORTRAIT)
        show(editorState(listOf(designed)), StudioActions())
        compose.onNodeWithTag("scene_canvas").assertExists()
        compose.onNodeWithText("layers without a landscape layout", substring = true)
            .assertDoesNotExist()
    }
}
