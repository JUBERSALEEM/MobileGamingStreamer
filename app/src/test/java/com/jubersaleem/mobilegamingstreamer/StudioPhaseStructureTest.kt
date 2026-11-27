package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertTrue
import java.io.File
import org.junit.Test

/**
 * Master prompt phases 2–3 wiring pins. TEST TYPE: SOURCE INSPECTION (the
 * editor composables and MainActivity are AGP-only, outside the JVM
 * harness compile set). The ENGINES wired here are unit-tested for real
 * in [scene.SceneUndoRedoTest] and [scene.SceneTemplatesTest].
 */
class StudioPhaseStructureTest {

    private fun src(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $path")
        return file.readText()
    }

    @Test
    fun undoRedoIsCapturedAtTheSingleMutationFunnel() {
        val activity = src("MainActivity.kt")
        // Every committed scene mutation flows through updateScene — the
        // pre-edit state is captured there exactly once.
        assertTrue(
            "history capture sits in the funnel",
            activity.contains("private fun updateScene(id: String, transform: (StreamScene) -> StreamScene)") &&
                activity.contains("historyFor(id).commit(preEdit)")
        )
        // Undo/redo apply the restored state through the same persistence
        // path (persistScenes) without re-pushing history.
        assertTrue(
            "undo/redo persist and never re-push",
            activity.contains("private fun undoScene(id: String)") &&
                activity.contains("private fun redoScene(id: String)") &&
                Regex("persistScenes()").findAll(activity).count() >= 3
        )
        val shell = src("AppShell.kt")
        assertTrue(
            "StudioActions exposes undo/redo + honest flags",
            shell.contains("val onUndoScene: (String) -> Unit = { _ -> }") &&
                shell.contains("val onRedoScene: (String) -> Unit = { _ -> }") &&
                shell.contains("val sceneCanUndo: Boolean = false") &&
                shell.contains("val sceneCanRedo: Boolean = false")
        )
        val topBar = src("studio/editor/SceneEditorTopBar.kt")
        assertTrue(
            "the top bar renders undo/redo with honest disabled states",
            topBar.contains("contentDescription = \"Undo last scene edit\"") &&
                topBar.contains("contentDescription = \"Redo last scene edit\"") &&
                topBar.contains("enabled = canUndo") &&
                topBar.contains("enabled = canRedo")
        )
        val editor = src("studio/editor/SceneEditorScreen.kt")
        assertTrue(
            "the editor passes the open scene's history through",
            editor.contains("onUndo = { actions.onUndoScene(scene.id) }") &&
                editor.contains("canUndo = actions.sceneCanUndo")
        )
    }

    @Test
    fun disabledIconButtonsAreVisiblyHonest() {
        val components = src("ClayComponents.kt")
        assertTrue(
            "ClayIconButton honours enabled (no click, dimmed)",
            components.contains("enabled: Boolean = true") &&
                components.contains("alpha = if (enabled) 1f else 0.38f")
        )
    }

    @Test
    fun aOneTapCentreQuickActionExistsBesideFitFillFull() {
        val sheet = src("studio/inspector/LayerInspectorSheet.kt")
        assertTrue(
            "CENTER joins FIT/FILL/FULL (OBS quick-action parity)",
            sheet.contains("label = \"CENTER\"") &&
                sheet.contains("SceneInspector.transformForCenter(") &&
                sheet.contains("label = \"FIT\"") &&
                sheet.contains("label = \"FILL\"") &&
                sheet.contains("label = \"FULL\"") &&
                sheet.contains("label = \"RESET\"")
        )
    }

    @Test
    fun gamingPresetsAreReachableThroughTheExistingPicker() {
        val templates = src("scene/SceneTemplates.kt")
        assertTrue(
            "the three gaming presets are in the catalog",
            templates.contains("GAMEPLAY_FIRST = \"gameplay_first\"") &&
                templates.contains("FACECAM_READY = \"facecam_ready\"") &&
                templates.contains("FULL_STACK = \"full_stack\"")
        )
        // No fabricated content: no empty-image "slot" helper exists.
        assertTrue(
            "no empty image-slot fabrication",
            !templates.contains("frameSlot(")
        )
        val picker = src("studio/home/TemplatePickerSheet.kt")
        assertTrue(
            "the picker renders the shared catalog",
            picker.contains("items(SceneTemplates.ALL")
        )
    }
}
