package com.jubersaleem.mobilegamingstreamer.scene

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.SystemClock
import android.view.Surface
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.pedro.library.view.GlStreamInterface
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Real system consent + foreground service + MediaProjection + production
 * SceneSource/compositor + RootEncoder renderer → pixel assertions.
 * Captures only the debug synthetic activity, on the CI emulator.
 */
@RunWith(AndroidJUnit4::class)
class ProjectionCapturePixelTest {
    @Test fun realLandscapeProjectionCoversOutput() = probe(true)
    @Test fun realPortraitProjectionCoversOutput() = probe(false)

    private fun probe(landscape: Boolean) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        ProjectionProbeActivity.clearEvents()
        ProjectionProbeActivity.grant = null
        ProjectionProbeActivity.serviceReady = CountDownLatch(1)
        val width = if (landscape) 640 else 360
        val height = if (landscape) 360 else 640
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBX_8888, 3)
        var projection: MediaProjection? = null
        var source: ReferenceSceneSource? = null
        var library: GlStreamInterface? = null
        val scenario = ActivityScenario.launch<ProjectionProbeActivity>(
            Intent(context, ProjectionProbeActivity::class.java).putExtra("landscape", landscape))
        try {
            com.jubersaleem.mobilegamingstreamer.scene.ProjectionConsentProbe.approve(device)
            assertTrue("Projection foreground service did not start",
                ProjectionProbeActivity.serviceReady.await(10, TimeUnit.SECONDS))
            val grant = requireNotNull(ProjectionProbeActivity.grant)
            projection = context.getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(grant.first, grant.second)
            val renderer = GlStreamInterface(context).apply {
                setEncoderSize(width, height); setCameraOrientation(0); setIsPortrait(!landscape)
                start(); addMediaCodecSurface(reader.surface)
            }
            library = renderer
            com.arcstream.studio.engine.BroadcastSceneHolder.install(context)
            com.arcstream.studio.engine.BroadcastSceneHolder.programme = com.arcstream.studio.ui.model.SceneState(
                "projection-probe", "Projection probe",
                if (landscape) com.arcstream.studio.ui.model.SceneAspect.HORIZONTAL else com.arcstream.studio.ui.model.SceneAspect.VERTICAL,
                sources = listOf(com.arcstream.studio.ui.model.SceneLayer("screen", "Synthetic capture",
                    com.arcstream.studio.ui.model.SceneSourceKind.SCREEN, 0f, 0f, 1f, 1f,
                    fit = com.arcstream.studio.ui.model.LayerFit.FILL)))
            val firstCapture = CountDownLatch(1)
            val captureSignals = java.util.concurrent.atomic.AtomicInteger()
            val capture = ReferenceSceneSource(context, requireNotNull(projection)).apply {
                onFreshCaptureFrame = { captureSignals.incrementAndGet(); firstCapture.countDown() }
            }
            source = capture
            assertTrue(capture.init(width, height, 30, 0))
            capture.start(renderer.surfaceTexture)
            val deadline = SystemClock.elapsedRealtime() + 15_000
            var accepted = false
            var last: IntArray? = null
            var samples = "no native frames"
            while (!accepted && SystemClock.elapsedRealtime() < deadline) {
                val image = reader.acquireLatestImage()
                if (image == null) { SystemClock.sleep(50); continue }
                try {
                    val frame = pixels(image, width, height)
                    last = frame
                    val colors = listOf(.2 to .2, .8 to .2, .2 to .8, .8 to .8).map { (x,y) ->
                        frame[(y*height).toInt()*width+(x*width).toInt()]
                    }
                    samples = colors.joinToString { Integer.toHexString(it) }
                    accepted = colors == listOf(Color.RED, Color.GREEN, Color.BLUE, Color.CYAN)
                } finally { image.close() }
                if (!accepted) SystemClock.sleep(50)
            }
            last?.let {
                val bitmap = Bitmap.createBitmap(it, width, height, Bitmap.Config.ARGB_8888)
                val dir = File(context.filesDir, "render-probe").apply { mkdirs() }
                File(dir, "${width}x${height}-overlay-projection.png").outputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                bitmap.recycle()
            }
            assertTrue("Actual projection/scene/library output did not cover expected quadrants: $samples", accepted)
            assertTrue("A real first producer acquisition must signal capture recovery", firstCapture.await(2, TimeUnit.SECONDS))
            assertEquals("First-frame signal must be one-shot for this source session", 1, captureSignals.get())
        } finally {
            source?.release()
            com.arcstream.studio.engine.BroadcastSceneHolder.endProgramme()
            library?.stop()
            projection?.stop()
            reader.close()
            context.stopService(Intent(context, ProjectionProbeService::class.java))
            scenario.close()
        }
    }

    private fun pixels(image: Image, width: Int, height: Int): IntArray {
        val plane = image.planes[0]; val buffer = plane.buffer
        return IntArray(width*height) { index ->
            val offset = (index/width)*plane.rowStride + (index%width)*plane.pixelStride
            Color.rgb(buffer.get(offset).toInt() and 255,
                buffer.get(offset+1).toInt() and 255, buffer.get(offset+2).toInt() and 255)
        }
    }
}
