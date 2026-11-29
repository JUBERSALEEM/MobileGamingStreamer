package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode
import org.junit.Assert.*
import org.junit.Test

class CaptureResizeRegressionTest {
    @Test fun resizeIsWiredToBufferDisplayAndPlacementAndRemovedOnRelease() {
        val root = java.io.File("src/main/java/com/jubersaleem/mobilegamingstreamer")
            .takeIf { it.exists() } ?: java.io.File("app/src/main/java/com/jubersaleem/mobilegamingstreamer")
        val engine = java.io.File(root, "capture/DualOutputEngine.kt").readText()
        val scene = java.io.File(root, "scene/SceneSource.kt").readText()
        assertTrue(engine.contains("override fun onCapturedContentResize"))
        assertTrue(engine.contains("texture.setDefaultBufferSize(size.width, size.height)"))
        assertTrue(engine.contains("capture.resize(size.width, size.height, densityDpi)"))
        assertTrue(engine.contains("pipeline.placement = (OutputTransform.resolveFor("))
        assertTrue(engine.contains("unregisterCallback(captureResizeCallback)"))
        assertTrue(engine.contains("captureSizes.clear()"))
        val resize = engine.substringAfter("private fun applyPendingCaptureSize(")
            .substringBefore("private fun drawPipeline(")
        assertTrue(resize.indexOf("frameAvailable = false") < resize.indexOf("capture.resize("))
        assertTrue(engine.contains("if (applyPendingCaptureSize(texture)) {\n                captureWaitStartedMs = android.os.SystemClock.elapsedRealtime()"))
        assertTrue(engine.indexOf("worker.join()") < engine.indexOf("captureSurface?.release()"))
        assertTrue(scene.contains("librarySurfaceTexture.setDefaultBufferSize(activeLayout.outputWidth, activeLayout.outputHeight)"))
        assertTrue(scene.contains("override fun onCapturedContentResize"))
        assertTrue(scene.contains("gl.resizeCapture(width, height)"))
        assertTrue(scene.contains("current.resize(width, height, densityDpi)"))
    }

    @Test fun rotationBurstKeepsNewestSizeAndStopDropsIt() {
        repeat(120) {
            val sizes = CaptureSizeMailbox()
            sizes.offer(1080, 2400)
            sizes.offer(2400, 1080)
            sizes.offer(0, 0)
            assertEquals(CaptureSizeMailbox.Size(2400, 1080), sizes.take())
            assertNull(sizes.take())
            sizes.offer(1080, 2400)
            sizes.clear()
            assertNull(sizes.take())
        }
    }

    @Test fun bothCanvasesCoverAfterEveryCaptureRotationAtBothResolutions() {
        repeat(120) { cycle ->
            val (sw, sh) = if (cycle % 2 == 0) 2400 to 1080 else 1080 to 2400
            for ((w, h) in listOf(1280 to 720, 1920 to 1080, 720 to 1280, 1080 to 1920)) {
                val p = (OutputTransform.resolve(sw, sh, w, h, ScalingMode.FILL)
                    as OutputTransform.Result.Success).placement
                assertEquals(OutputTransform.Rect(0, 0, w, h), p.destination)
                assertFalse(p.letterboxed)
                assertTrue(p.sourceCrop.width <= sw && p.sourceCrop.height <= sh)
                // Uniform crop, not a stretched landscape picture in portrait.
                assertEquals(w.toDouble() / h, p.sourceCrop.width.toDouble() / p.sourceCrop.height, 0.003)
            }
        }
    }

    @Test fun explicitFitRemainsWholePictureRatherThanForcingCrop() {
        val p = (OutputTransform.resolve(1920, 1080, 1080, 1920, ScalingMode.FIT)
            as OutputTransform.Result.Success).placement
        assertEquals(1080, p.destination.width)
        assertEquals(608, p.destination.height)
        assertEquals(OutputTransform.Rect(0, 0, 1920, 1080), p.sourceCrop)
    }
}
