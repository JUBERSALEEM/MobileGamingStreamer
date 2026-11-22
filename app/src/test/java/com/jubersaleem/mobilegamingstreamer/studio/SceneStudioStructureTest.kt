package com.jubersaleem.mobilegamingstreamer.studio

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R1 no-duplicate-architecture pins: the UI package depends on the
 * engine, never the reverse, and the new screens reuse the shared
 * cores instead of forking them. Pure JVM — both harnesses + CI.
 */
class SceneStudioStructureTest {
    private fun mainDir(relative: String): File {
        val candidates = listOf(
            File("src/main/$relative"),
            File("app/src/main/$relative")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: throw AssertionError("studio structure test cannot find $relative")
    }

    private fun kotlinFiles(root: File): List<File> =
        root.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }
            .sortedBy { it.path }.toList()

    private fun studioUi(): String =
        kotlinFiles(mainDir("java/com/jubersaleem/mobilegamingstreamer/studio"))
            .joinToString("\n") { it.readText() }

    @Test fun engineNeverImportsStudio() {
        val offenders = kotlinFiles(mainDir("java/com/jubersaleem/mobilegamingstreamer/scene"))
            .filter { it.readText().contains("mobilegamingstreamer.studio") }
        assertTrue("engine files importing studio/: $offenders", offenders.isEmpty())
    }

    @Test fun captureNeverImportsStudio() {
        val offenders = kotlinFiles(mainDir("java/com/jubersaleem/mobilegamingstreamer/capture"))
            .filter { it.readText().contains("mobilegamingstreamer.studio") }
        assertTrue("capture files importing studio/: $offenders", offenders.isEmpty())
    }

    @Test fun homeThumbnailsDeriveFromSharedCore() {
        // No second layout: thumbnails measure with the shared
        // helper and lay out with ScenePreviewBoxes.
        val ui = studioUi()
        assertTrue(ui.contains("rememberMeasuredSceneInputs"))
        assertTrue(ui.contains("ScenePreviewBoxes.layout"))
    }

    @Test fun canvasStillDelegatesPickingToSharedCore() {
        val ui = studioUi()
        assertTrue(ui.contains("pickTopmost"))
        assertTrue(ui.contains("SceneTransformResolve"))
    }

    @Test fun routeOwnsBackOrder() {
        // Back order lives in the pure nav holder (tested in
        // SceneStudioNavStateTest), not scattered in composables.
        val nav = File(
            mainDir("java/com/jubersaleem/mobilegamingstreamer/studio/navigation"),
            "SceneStudioNavState.kt"
        ).readText()
        assertTrue(nav.contains("fun handleBack()"))
        assertFalse(nav.contains("import androidx"))
        assertFalse(nav.contains("import android"))
    }

    @Test fun noGodFileRemains() {
        // The 3,119-line page is gone; every studio file has one
        // responsibility (largest reported per milestone — interim
        // carries shrink as R6-R8 land their sheets).
        val oldPage = listOf(
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/SceneEditorPage.kt"),
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/SceneEditorPage.kt")
        )
        assertTrue(oldPage.none { it.isFile })
    }
}
