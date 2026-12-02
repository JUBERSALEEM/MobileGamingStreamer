package com.jubersaleem.mobilegamingstreamer.scene

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.media.Image
import android.media.ImageReader
import android.os.SystemClock
import android.view.Surface
import com.pedro.library.view.GlStreamInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Actual Android Surface → OES → production compositor → native RGBA buffer.
 * No MediaProjection permission, network, reference screenshot or mocked GLES.
 * Does not certify the MediaProjection/RootEncoder/codec/receiver boundaries.
 */
@RunWith(AndroidJUnit4::class)
class SceneCompositorPixelTest {
    @Test fun landscapeGameCoversCanvas() = probe(640, 360, false)
    @Test fun portraitFillCoversCanvas() = probe(360, 640, false)
    @Test fun bitmapOverlayHasUprightRows() = probe(640, 360, true)

    @Test fun landscapeThroughLibraryRenderer() = probe(640, 360, false, true)
    @Test fun portraitThroughLibraryRenderer() = probe(360, 640, false, true)

    @Test fun landscape2kThroughLibraryRenderer() = probe(2560, 1440, false, true)
    @Test fun portrait2kThroughLibraryRenderer() = probe(1440, 2560, false, true)
    @Test fun landscapeGradedThroughLibraryRenderer() = probe(640, 360, false, true, true)
    @Test fun portraitGradedThroughLibraryRenderer() = probe(360, 640, false, true, true)

    @Test fun portraitTopThirdFit() = probe(360, 640, false,
        screenLayout = SceneScreenLayout(SceneScreenSlot.TOP, SceneScreenSizing.FIT))
    @Test fun portraitMiddleThirdWidth() = probe(360, 640, false,
        screenLayout = SceneScreenLayout(SceneScreenSlot.MIDDLE, SceneScreenSizing.WIDTH))
    @Test fun portraitBottomThirdCover() = probe(360, 640, false,
        screenLayout = SceneScreenLayout(SceneScreenSlot.BOTTOM, SceneScreenSizing.COVER))
    @Test fun livePreviewReadbackKeepsBroadcastViewportAndUprightPixels() = probe(360, 640, false,
        screenLayout = SceneScreenLayout(SceneScreenSlot.MIDDLE, SceneScreenSizing.FIT), preview = true)

    @Test fun oneHundredCompositorStartStopCycles() {
        repeat(100) { cycle ->
            if (cycle % 2 == 0) probe(128, 72, false) else probe(72, 128, false)
        }
    }

    private fun probe(width: Int, height: Int, overlay: Boolean, libraryHop: Boolean = false,
        grade: Boolean = false, screenLayout: SceneScreenLayout = SceneScreenLayout(), preview: Boolean = false) {
        val sourceWidth = if (width > 1000) 3120 else 640
        val sourceHeight = if (width > 1000) 1440 else 360
        // RootEncoder chooses an RGBX EGL window config; our compositor chooses
        // RGBA. The native consumer must match its actual producer format.
        val reader = ImageReader.newInstance(width, height,
            if (libraryHop) PixelFormat.RGBX_8888 else PixelFormat.RGBA_8888, 3)
        val library = if (libraryHop) GlStreamInterface(
            InstrumentationRegistry.getInstrumentation().targetContext).apply {
                setEncoderSize(width, height)
                setCameraOrientation(0)
                setIsPortrait(height > width)
                if (grade) addFilter(com.jubersaleem.mobilegamingstreamer.capture.EnhancedSdrFilterRender())
                start()
                addMediaCodecSurface(reader.surface)
            } else null
        val output = if (library != null) Surface(library.surfaceTexture.apply {
            setDefaultBufferSize(width, height)
        }) else reader.surface
        val controller = SceneCompositorController()
        assertTrue(controller.requestStart())
        val spec = SceneOverlaySpec.of("probe", "", SceneOverlayAnchor.TOP_LEFT,
            1, 20, 200, 1f, kind = SceneLayerKind.IMAGE,
            imageUri = "content://render-probe/pattern")!!
        val gl = SceneCompositorGL(controller, output,
            SceneSourceLayout(sourceWidth, sourceHeight, width, height), null, null,
            if (overlay) listOf(spec) else null,
            imageProvider = {
                Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).also {
                    val canvas = android.graphics.Canvas(it)
                    canvas.drawColor(Color.WHITE)
                    canvas.drawRect(0f, 50f, 200f, 100f, Paint().apply { color = Color.MAGENTA })
                }
            }, captureProfile = DestinationProfile(scaling = ScalingMode.FILL), screenLayout = screenLayout)
        var image: Image? = null
        if (preview) SceneCapturePreview.subscribe()
        try {
            val input = gl.start()
            val ready = CountDownLatch(1)
            gl.handlerForCallbacks!!.post { gl.resizeCapture(sourceWidth, sourceHeight); ready.countDown() }
            assertTrue("resize did not complete", ready.await(5, TimeUnit.SECONDS))
            val canvas = input.lockCanvas(null)
            try {
                assertEquals("capture producer width", sourceWidth, canvas.width)
                assertEquals("capture producer height", sourceHeight, canvas.height)
                val halfW = sourceWidth / 2f
                val halfH = sourceHeight / 2f
                val right = sourceWidth.toFloat()
                val bottom = sourceHeight.toFloat()
                val paint = Paint()
                paint.color = Color.RED; canvas.drawRect(0f, 0f, halfW, halfH, paint)
                paint.color = Color.GREEN; canvas.drawRect(halfW, 0f, right, halfH, paint)
                paint.color = Color.BLUE; canvas.drawRect(0f, halfH, halfW, bottom, paint)
                paint.color = Color.CYAN; canvas.drawRect(halfW, halfH, right, bottom, paint)
            } finally { input.unlockCanvasAndPost(canvas) }
            val deadline = SystemClock.elapsedRealtime() + 5_000
            while (image == null && SystemClock.elapsedRealtime() < deadline) {
                image = reader.acquireLatestImage()
                if (image == null) SystemClock.sleep(20)
            }
            val frame = requireNotNull(image) { "Compositor produced no native output buffer" }
            val plane = frame.planes[0]
            val buffer = plane.buffer
            fun pixel(x: Int, y: Int): Int {
                val i = y * plane.rowStride + x * plane.pixelStride
                return Color.rgb(buffer.get(i).toInt() and 255,
                    buffer.get(i+1).toInt() and 255, buffer.get(i+2).toInt() and 255)
            }
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            for (y in 0 until height) for (x in 0 until width) bitmap.setPixel(x, y, pixel(x,y))
            val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "render-probe").apply { mkdirs() }
            File(dir, "${width}x${height}-overlay-$overlay-library-$libraryHop-grade-$grade.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
            if (!screenLayout.isLegacy) {
                val plan = requireNotNull(SceneScreenLayoutResolver.resolve(screenLayout, sourceWidth, sourceHeight, width, height))
                val d = plan.viewport
                assertEquals("region top-right", Color.GREEN, pixel(d.right - 5, d.top + 5))
                assertEquals("region bottom-left", Color.BLUE, pixel(d.left + 5, d.bottom - 5))
                if (d.top > 0) assertEquals("space above screen is black", Color.BLACK, pixel(width / 2, 0))
                if (d.bottom < height) assertEquals("space below screen is black", Color.BLACK, pixel(width / 2, height - 1))
            } else {
                // Right-side samples avoid the image overlay. All quadrants must
                // reach the outer canvas: a tiny centered patch fails these tests.
                assertEquals("top-right game", Color.GREEN, pixel(width-5, 5))
                assertEquals("bottom-right game", Color.CYAN, pixel(width-5, height-5))
                assertEquals("bottom-left game", Color.BLUE, pixel(5, height-5))
                if (!overlay) assertEquals("top-left game", Color.RED, pixel(5,5))
                if (overlay) {
                    assertEquals("bitmap TOP row must remain at TOP", Color.WHITE, pixel(60,35))
                    assertEquals("bitmap BOTTOM row must remain at BOTTOM", Color.MAGENTA, pixel(60,105))
                }
            }
            if (preview) {
                val captured = requireNotNull(SceneCapturePreview.frames.value) { "No capture preview published" }
                assertTrue(maxOf(captured.bitmap.width, captured.bitmap.height) <= 320)
                assertEquals(Color.RED, captured.bitmap.getPixel(5, 5))
                assertEquals(Color.CYAN, captured.bitmap.getPixel(captured.bitmap.width - 5, captured.bitmap.height - 5))
            }
        } finally {
            if (preview) SceneCapturePreview.unsubscribe()
            image?.close()
            controller.requestStop()
            gl.releaseInput(); gl.releaseEgl(); gl.quitThread()
            if (library != null) { output.release(); library.stop() }
            reader.close()
        }
    }
}
