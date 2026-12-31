package com.jubersaleem.mobilegamingstreamer.capture

import android.graphics.Color
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.arcstream.studio.engine.BroadcastSceneHolder
import com.arcstream.studio.ui.model.*
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 03B GPU/OES pixel qualification: a sharp high-frequency foreground
 * over an intentionally blurred background, across portrait/landscape/aspect
 * changes, changing OES frames, scene replacement and output retirement.
 *
 * Uses the real DirectSceneGlRenderer OES path; no ImageReader, no CPU
 * screen-frame copy. Instrumentation-only (requires EGL + OES on device),
 * not a physical-device FPS or receiver-playback proof.
 */
@RunWith(AndroidJUnit4::class)
class Phase03BSharpForegroundGpuTest {
    @Test fun sharpForegroundStaysSharpOverBlurredBackgroundAndSurvivesGeometryChanges() {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        assertTrue(EGL14.eglInitialize(display, version, 0, version, 1))
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        assertTrue(EGL14.eglChooseConfig(display, intArrayOf(
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE), 0, configs, 0, 1, count, 0))
        val context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        val surface = EGL14.eglCreatePbufferSurface(display, configs[0],
            intArrayOf(EGL14.EGL_WIDTH, 1280, EGL14.EGL_HEIGHT, 1280, EGL14.EGL_NONE), 0)
        assertTrue(EGL14.eglMakeCurrent(display, surface, surface, context))
        val renderer = DirectSceneGlRenderer()
        val events = android.os.HandlerThread("phase03b-oes").also { it.start() }
        val oes = IntArray(1)
        GLES20.glGenTextures(1, oes, 0)
        val source = android.graphics.SurfaceTexture(oes[0]).apply { setDefaultBufferSize(128, 128) }
        val producer = android.view.Surface(source)
        val frameSignal = AtomicReference(CountDownLatch(1))
        source.setOnFrameAvailableListener({ frameSignal.get().countDown() }, android.os.Handler(events.looper))
        try {
            BroadcastSceneHolder.install(InstrumentationRegistry.getInstrumentation().targetContext)
            assertTrue(renderer.build())

            fun pixel(x: Int, y: Int): IntArray {
                val b = ByteBuffer.allocateDirect(4)
                GLES20.glReadPixels(x, y, 1, 1, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, b)
                return IntArray(3) { b.get(it).toInt() and 255 }
            }
            fun publishFrame(redStripes: Boolean) {
                frameSignal.set(CountDownLatch(1))
                val canvas = producer.lockHardwareCanvas()
                try {
                    canvas.drawColor(if (redStripes) Color.BLUE else Color.RED)
                    // 16 alternating high-contrast vertical bars: sharp foreground detail.
                    for (i in 0 until 16 step 2) {
                        val left = i * 8f
                        canvas.drawRect(left, 0f, left + 8f, 128f,
                            android.graphics.Paint().apply {
                                color = if (redStripes) Color.RED else Color.BLUE
                                isAntiAlias = false
                            })
                    }
                } finally {
                    producer.unlockCanvasAndPost(canvas)
                }
                assertTrue("OES frame was not delivered", frameSignal.get().await(3, TimeUnit.SECONDS))
            }
            val transform = FloatArray(16)
            fun drawAndCheck(id: String, width: Int, height: Int, scene: SceneState, redStripes: Boolean) {
                publishFrame(redStripes)
                source.updateTexImage()
                source.getTransformMatrix(transform)
                val deadline = SystemClock.elapsedRealtime() + 5_000
                var sharp = false
                while (!sharp && SystemClock.elapsedRealtime() < deadline) {
                    assertTrue(renderer.draw(id, width, height, scene, null, oes[0], transform, 128, 128))
                    // Sample the foreground band (20%..80% of canvas) on its horizontal centre.
                    val y = height / 2
                    val left = (width * 0.2).toInt()
                    val span = (width * 0.6).toInt()
                    var transitions = 0
                    var prevHigh = pixel(left + 2, y)[0] > 200
                    for (step in 4 until span - 2 step 4) {
                        val p = pixel(left + step, y)
                        val high = if (redStripes) p[0] > 200 else p[2] > 200
                        if (high != prevHigh) transitions++
                        prevHigh = high
                    }
                    sharp = transitions >= 6
                    if (!sharp) SystemClock.sleep(5)
                }
                assertTrue("$id ${width}x${height}: foreground bars were blurred or stale", sharp)
                assertEquals(GLES20.GL_NO_ERROR, GLES20.glGetError())
                val geometry = renderer.diagnosticActualGeometry(id)
                assertNotNull("Actual rendered geometry must be recorded", geometry)
                assertEquals(width, geometry!!.outputWidth)
                assertEquals(height, geometry.outputHeight)
                assertTrue(geometry.basis == "SCENE_PLAN_ACTUAL" || geometry.basis == "DIRECT_SCREEN_ACTUAL")
            }

            val blurredScene = SceneState("blur-fg", "blur-fg",
                background = SceneBackground(mode = BackgroundMode.BLUR, blur = 0.08f,
                    dim = 0.7f, color = 0xff101010),
                sources = listOf(SceneLayer("screen", "screen", SceneSourceKind.SCREEN,
                    0.2f, 0.2f, 0.6f, 0.6f, fit = LayerFit.FIT)))
            for ((w, h) in listOf(360 to 640, 640 to 360, 720 to 1280, 1280 to 720)) {
                drawAndCheck("sharp", w, h, blurredScene, redStripes = true)
                // Changing OES frame content must replace the old frame immediately.
                drawAndCheck("sharp", w, h, blurredScene, redStripes = false)
            }
            // Scene replacement: solid background with no screen layer clears the foreground.
            val solid = SceneState("solid", "solid", background = SceneBackground(color = 0xff00ff00))
            publishFrame(true)
            source.updateTexImage(); source.getTransformMatrix(transform)
            assertTrue(renderer.draw("sharp", 360, 640, solid, null, oes[0], transform, 128, 128))
            val solidPixel = pixel(180, 320)
            assertTrue(solidPixel[1] > 240 && solidPixel[0] < 15 && solidPixel[2] < 15)
            // Back to blurred/sharp scene after cache retirement, then release output.
            drawAndCheck("sharp", 360, 640, blurredScene, redStripes = true)
            renderer.releaseOutput("sharp")
            assertNull(renderer.diagnosticActualGeometry("sharp"))
        } finally {
            renderer.releaseOutput("sharp")
            source.setOnFrameAvailableListener(null)
            producer.release(); source.release()
            GLES20.glDeleteTextures(1, oes, 0)
            events.quitSafely(); events.join(2_000)
            renderer.release()
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface)
            EGL14.eglDestroyContext(display, context)
            EGL14.eglReleaseThread(); EGL14.eglTerminate(display)
        }
    }
}
