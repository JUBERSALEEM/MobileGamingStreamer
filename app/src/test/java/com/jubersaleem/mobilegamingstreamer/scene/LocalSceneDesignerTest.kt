package com.jubersaleem.mobilegamingstreamer.scene

import com.jubersaleem.mobilegamingstreamer.capture.CaptureOwner
import com.jubersaleem.mobilegamingstreamer.capture.CaptureOwnerGate
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Source integration guards, not Android/GL runtime evidence. */
class LocalSceneDesignerTest {
    private fun read(path: String): String = listOf(File(path), File("../$path"))
        .first { it.isFile }.readText()
    private fun app(name: String) = read("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$name.kt")

    @Test fun previewExcludesBroadcastAndStaleReleaseCannotUnlockNewOwner() {
        val gate = CaptureOwnerGate()
        val preview = requireNotNull(gate.acquire(CaptureOwner.DESIGNER))
        assertNull(gate.acquire(CaptureOwner.BROADCAST))
        assertTrue(gate.release(preview))
        val broadcast = requireNotNull(gate.acquire(CaptureOwner.BROADCAST))
        assertFalse(gate.release(preview))
        assertEquals(CaptureOwner.BROADCAST, gate.holder())
        assertTrue(gate.release(broadcast))
    }
    @Test fun sceneRouteUsesReferenceHostNotLegacyEditor() {
        val shell = app("AppShell")
        assertTrue(shell.contains("studio.ReferenceSceneStudio("))
        assertFalse(shell.contains("SceneEditorScreen(\n"))
        val studio = app("studio/ReferenceSceneStudio")
        assertTrue(studio.contains("SceneEngineEditor("))
        assertTrue(studio.contains("rememberScreenShare()"))
    }
    @Test fun sharedAndIndependentOutputsUseNativeCaptureAndReferenceScenePlans() {
        assertTrue(app("capture/RtmpBroadcastService").contains("ReferenceSceneSource(this, projection, sharedCaptureProfile)"))
        val engine = app("capture/DualOutputEngine")
        assertTrue(engine.contains("ReferenceScenes.programme(input.profile.sceneId)"))
        assertTrue(engine.contains("DirectSceneGlRenderer()"))
        assertTrue(engine.contains("projection.createVirtualDisplay("))
        assertTrue(engine.contains("texture.updateTexImage()"))
        assertFalse(engine.contains("ProgrammeCapture(context, projection,"))
        assertTrue(engine.contains("virtualDisplay?.release()"))
        val shared = app("scene/ReferenceSceneSource")
        assertTrue(shared.contains("DirectSceneGlRenderer()"))
        assertTrue(shared.contains("projection.createVirtualDisplay("))
        assertFalse(shared.contains("ProgrammeCapture("))
        assertTrue(shared.contains("projection.unregisterCallback(callback)"))
        assertTrue(shared.contains("previous.completion"))
        val renderer = app("capture/DirectSceneGlRenderer")
        assertTrue(renderer.contains("sceneengine.nativeScenePlan(scene, width, height, aspect)"))
        assertTrue(renderer.contains("if (isScreen) screen else texture"))
    }
    @Test fun captureServiceIsArbitratedAndUnregisteredOldServiceCannotStart() {
        val capture = read("scene-engine/src/main/java/com/arcstream/studio/capture/ScreenCaptureService.kt")
        assertTrue(capture.contains("CaptureLeasePolicy.acquire()"))
        assertTrue(capture.contains("releaseLease()"))
        val manifest = read("app/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("com.arcstream.studio.capture.ScreenCaptureService"))
        assertFalse(manifest.contains(".capture.SceneDesignerService"))
    }
    @Test fun goLiveStopsLocalCaptureAndWaitsForExclusiveOwnerRelease() {
        val activity = app("MainActivity")
        assertTrue(activity.contains("ScreenCaptureService.stop(this)"))
        assertTrue(activity.contains("withTimeoutOrNull(5_000L)"))
        assertFalse(activity.contains("private val designerPermission"))
        assertTrue(activity.contains("CaptureOwner.DESIGNER"))
    }
    @Test fun oldDataIsRetainedAndLegacyLiveSwitchCannotReplaceProgramme() {
        val store = app("scene/ReferenceScenes")
        assertTrue(store.contains("SceneStore.load(context)"))
        assertTrue(store.contains("Its original file has been retained"))
        assertFalse(store.contains("ScenePrefsStore.save"))
        val service = app("capture/RtmpBroadcastService")
        val start = service.indexOf("private fun updateScene(newConfig:")
        val end = service.indexOf("\n    /**", start)
        val update = service.substring(start, end)
        assertTrue(update.contains("DELIVERY_FAILED"))
        assertFalse(update.contains("swapVideoSource("))
    }
}
