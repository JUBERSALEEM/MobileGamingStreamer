package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.arcstream.studio.ui.model.SceneAspect
import com.arcstream.studio.ui.model.SceneState
import com.arcstream.studio.ui.model.SceneStore
import com.arcstream.studio.ui.model.SceneStudioState
import com.jubersaleem.mobilegamingstreamer.MgsTheme
import com.jubersaleem.mobilegamingstreamer.studio.ReferenceSceneStudio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Real replacement route with an injected library/store boundary; no capture or publication is simulated. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h1000dp", sdk = [34])
class SceneStudioInteractionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private var closes = 0
    private var saves = 0
    private val orientations = mutableListOf<String>()
    private fun library(aspect: SceneAspect = SceneAspect.VERTICAL, count: Int = 2) = SceneStudioState().apply {
        restore(SceneStore.Snapshot((1..count).map { SceneState("s$it", "Fixture $it", aspect) }, "s1", count, 0))
    }
    private fun show(state: SceneStudioState = library(), editor: String? = null) {
        compose.setContent { MgsTheme {
            ReferenceSceneStudio(false, { closes++ }, { orientations += it }, libraryOverride = state,
                saveOverride = { saves++; true }, initialEditorId = editor)
        } }
    }
    private fun action(id: String, label: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("scene_menu_$id").performScrollTo().performClick()
        return compose.onNodeWithText(label)
    }

    @Test fun homeCardOpensEditor() {
        show(); action("s1", "Edit").performScrollTo().performClick()
        compose.onNodeWithTag("reference_scene_editor").assertExists()
    }
    @Test fun editorBackReturnsHome() {
        show(editor = "s1"); compose.onNodeWithContentDescription("Close editor").performClick()
        compose.onNodeWithTag("reference_scenes_home").assertExists()
    }
    @Test fun danglingEditorTargetFallsBackToHome() {
        show(editor = "missing"); compose.onNodeWithTag("reference_scenes_home").assertExists()
    }
    @Test fun createSceneFromHome() {
        val state = library(); show(state); compose.onNodeWithTag("scene_create").performScrollTo().performClick()
        assertEquals(3, state.scenes.size); compose.onNodeWithTag("reference_scene_editor").assertExists()
    }
    @Test fun lastSceneCannotBeDeleted() {
        show(library(count = 1)); action("s1", "Delete").performScrollTo().assertIsNotEnabled()
    }
    @Test fun templatePickerOpens() {
        show(); compose.onNodeWithTag("scene_templates").performScrollTo().performClick()
        compose.onNodeWithText("Scene templates").assertExists()
    }
    @Test fun selectChangesTheActualLibrarySelection() {
        val state = library(); show(state); action("s2", "Select").performScrollTo().performClick()
        assertEquals("s2", state.activeSceneId)
    }
    @Test fun duplicateCopiesWithoutDeletingOriginal() {
        val state = library(); show(state); action("s1", "Copy").performScrollTo().performClick()
        assertEquals(3, state.scenes.size); assertTrue(state.scenes.any { it.id == "s1" })
    }
    @Test fun renameDialogCommitsTrimmedName() {
        val state = library(); show(state); action("s1", "Rename").performScrollTo().performClick()
        // Exercise the real text field's accessibility edit action. This validates
        // its binding without trying to emulate Android's IME/caret scheduler.
        compose.onNode(hasSetTextAction()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetText) {
            it(androidx.compose.ui.text.AnnotatedString("  Gameplay  "))
        }
        compose.onNodeWithText("RENAME").performClick()
        assertEquals("Gameplay", state.scenes.first { it.id == "s1" }.name)
    }
    @Test fun deleteRequiresExplicitConfirmation() {
        val state = library(); show(state); action("s2", "Delete").performScrollTo().performClick()
        compose.onNodeWithText("Delete this scene?").assertExists(); assertEquals(2, state.scenes.size)
        compose.onNodeWithText("Cancel").performClick(); assertEquals(2, state.scenes.size)
    }
    @Test fun confirmedDeleteRemovesOnlyTarget() {
        val state = library(); show(state); action("s2", "Delete").performScrollTo().performClick()
        compose.onNode(hasText("Delete") and hasAnyAncestor(isDialog())).performClick()
        assertEquals(listOf("s1"), state.scenes.map { it.id })
    }
    @Test fun portraitEditorShowsItsRealAspect() {
        show(library(SceneAspect.VERTICAL), "s1")
        compose.onNodeWithText("Scene editor · Portrait 9:16", substring = true).assertExists()
    }
    @Test fun landscapeEditorShowsItsRealAspect() {
        show(library(SceneAspect.HORIZONTAL), "s1")
        compose.onNodeWithText("Scene editor · Wide 16:9", substring = true).assertExists()
    }
    @Test fun saveUsesPersistenceBoundaryWithoutClosing() {
        show(editor = "s1"); compose.onNodeWithContentDescription("Save scenes").performClick()
        assertTrue(saves > 0); assertEquals(0, closes)
    }
    @Test fun addSourceButtonOpensRealPicker() {
        show(editor = "s1"); compose.onNodeWithText("Add a source").performScrollTo().performClick()
        compose.onNodeWithText("Text").assertExists()
    }
    @Test fun closeSavesAndCallsHostExit() {
        show(); compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, closes); assertTrue(saves > 0)
    }
    @Test fun selectedLibraryOrientationReachesHost() {
        show(library(SceneAspect.HORIZONTAL)); compose.waitForIdle()
        assertTrue(orientations.contains("LANDSCAPE"))
    }
    @Test fun emptyRenameCannotReplaceTheSavedName() {
        val state = library(); show(state); action("s1", "Rename").performScrollTo().performClick()
        compose.onNode(hasSetTextAction()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetText) {
            it(androidx.compose.ui.text.AnnotatedString(""))
        }
        compose.onNodeWithText("RENAME").assertIsNotEnabled()
        assertEquals("Fixture 1", state.scenes.first { it.id == "s1" }.name)
    }

    @Test @Config(qualifiers = "w800dp-h360dp", sdk = [34])
    fun editorActionsStayVisibleInShortLandscapeWindow() {
        show(editor = "s1")
        compose.onNode(hasText("ADD SOURCE") and hasAnyAncestor(hasTestTag("scene_editor_actions"))).assertIsDisplayed().performClick()
        compose.onNodeWithText("Text").assertExists()
    }

    @Test @Config(qualifiers = "w360dp-h640dp", sdk = [34])
    fun libraryCanScrollPastMonitorOnSmallPhone() {
        show(library(count = 6))
        compose.onNodeWithTag("scene_menu_s6").performScrollTo()
        action("s6", "Edit").performClick()
        compose.onNodeWithTag("reference_scene_editor").assertExists()
        compose.onNode(hasText("ADD SOURCE") and hasAnyAncestor(hasTestTag("scene_editor_actions"))).assertIsDisplayed()
    }

    @Test fun hostNavigationIsPresentAtHomeButNotOverEditorGestures() {
        val state = library()
        compose.setContent { MgsTheme {
            ReferenceSceneStudio(false, {}, {}, libraryOverride = state, saveOverride = { true },
                bottomNavigation = { androidx.compose.material3.Text("Host navigation") })
        } }
        compose.onNodeWithText("Host navigation").assertIsDisplayed()
        action("s1", "Edit").performScrollTo().performClick()
        compose.onNodeWithText("Host navigation").assertDoesNotExist()
        compose.onNode(hasText("ADD SOURCE") and hasAnyAncestor(hasTestTag("scene_editor_actions"))).assertIsDisplayed()
    }

    @Test fun homeAddSourceOpensTheRealSourcePicker() {
        show()
        compose.onNodeWithTag("reference_scene_list").performScrollToNode(hasTestTag("scene_live_canvas"))
        compose.onNodeWithText("ADD SOURCE").performScrollTo().performClick()
        compose.onNodeWithTag("reference_scene_editor").assertExists()
        compose.onNodeWithText("Text").assertExists()
    }

    @Test fun referenceHierarchyReplacesTheDetachedGallery() {
        show(library(count = 1))
        compose.onNodeWithTag("scene_collection").assertExists()
        compose.onNodeWithTag("reference_scene_list").performScrollToNode(hasTestTag("scene_live_canvas"))
        compose.onNodeWithText("Live canvas").assertExists()
        compose.onNodeWithText("LOCAL DESIGN", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Previous scene data", substring = true).assertDoesNotExist()
        val preview = compose.onNodeWithTag("scene_home_preview", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val panel = compose.onNodeWithTag("scene_live_canvas").fetchSemanticsNode().boundsInRoot
        assertTrue(preview.width < panel.width * .35f)
        assertTrue(preview.top >= panel.top && preview.bottom <= panel.bottom)
    }

}
