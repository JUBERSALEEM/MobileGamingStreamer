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

    private fun probe(width: Int, height: Int, overlay: Boolean, libraryHop: Boolean = false) {
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
        val library = if (libraryHop) GlStreamInterface(
            InstrumentationRegistry.getInstrumentation().targetContext).apply {
                setEncoderSize(width, height)
                setCameraOrientation(0)
                setIsPortrait(height > width)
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
            SceneSourceLayout(640, 360, width, height), null, null,
            if (overlay) listOf(spec) else null,
            imageProvider = {
                Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).also {
                    val canvas = android.graphics.Canvas(it)
                    canvas.drawColor(Color.WHITE)
                    canvas.drawRect(0f, 50f, 200f, 100f, Paint().apply { color = Color.MAGENTA })
                }
            }, captureProfile = DestinationProfile(scaling = ScalingMode.FILL))
        var image: Image? = null
        try {
            val input = gl.start()
            val ready = CountDownLatch(1)
            gl.handlerForCallbacks!!.post { gl.resizeCapture(640, 360); ready.countDown() }
            assertTrue("resize did not complete", ready.await(5, TimeUnit.SECONDS))
            val canvas = input.lockCanvas(null)
            try {
                val paint = Paint()
                paint.color = Color.RED; canvas.drawRect(0f, 0f, 320f, 180f, paint)
                paint.color = Color.GREEN; canvas.drawRect(320f, 0f, 640f, 180f, paint)
                paint.color = Color.BLUE; canvas.drawRect(0f, 180f, 320f, 360f, paint)
                paint.color = Color.CYAN; canvas.drawRect(320f, 180f, 640f, 360f, paint)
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
            File(dir, "${width}x${height}-overlay-$overlay-library-$libraryHop.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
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
        } finally {
            image?.close()
            controller.requestStop()
            gl.releaseInput(); gl.releaseEgl(); gl.quitThread()
            if (library != null) { output.release(); library.stop() }
            reader.close()
        }
    }
}
