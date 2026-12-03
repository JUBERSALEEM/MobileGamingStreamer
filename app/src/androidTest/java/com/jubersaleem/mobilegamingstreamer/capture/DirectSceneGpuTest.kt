package com.jubersaleem.mobilegamingstreamer.capture

import android.opengl.EGL14
import android.opengl.GLES20
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.arcstream.studio.engine.BroadcastSceneHolder
import com.arcstream.studio.ui.model.*
import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Native shader/Scene pixels and source revision tests. Not physical-device FPS proof. */
@RunWith(AndroidJUnit4::class)
class DirectSceneGpuTest {
    @Test fun independentLandscapePortraitGpuScenesResizeAndRetireWithoutBlackFrames() {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val versions = IntArray(2)
        assertTrue(EGL14.eglInitialize(display, versions, 0, versions, 1))
        val configs = arrayOfNulls<android.opengl.EGLConfig>(1); val count = IntArray(1)
        assertTrue(EGL14.eglChooseConfig(display, intArrayOf(EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE), 0, configs, 0, 1, count, 0))
        val context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        val surface = EGL14.eglCreatePbufferSurface(display, configs[0],
            intArrayOf(EGL14.EGL_WIDTH, 2560, EGL14.EGL_HEIGHT, 2560, EGL14.EGL_NONE), 0)
        assertTrue(EGL14.eglMakeCurrent(display, surface, surface, context))
        val renderer = DirectSceneGlRenderer()
        try {
            BroadcastSceneHolder.install(InstrumentationRegistry.getInstrumentation().targetContext)
            assertTrue(renderer.build())
            val gradient = SceneState("a", "gradient", background = SceneBackground(
                mode = BackgroundMode.GRADIENT, color = 0xffff0000, color2 = 0xff0000ff,
                direction = GradientDirection.TOP_DOWN))
            val green = SceneState("b", "green", background = SceneBackground(color = 0xff00ff00))
            fun pixel(x: Int, y: Int): IntArray {
                val bytes = ByteBuffer.allocateDirect(4)
                GLES20.glReadPixels(x, y, 1, 1, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, bytes)
                return IntArray(3) { bytes.get(it).toInt() and 255 }
            }
            fun awaitFrame(id: String, width: Int, height: Int, scene: SceneState, check: () -> Boolean) {
                val deadline = SystemClock.elapsedRealtime() + 10_000
                var passed = false
                while (!passed && SystemClock.elapsedRealtime() < deadline) {
                    if (renderer.draw(id, width, height, scene, null, 0, FloatArray(16).also { android.opengl.Matrix.setIdentityM(it, 0) }, width, height)) passed = check()
                    if (!passed) SystemClock.sleep(5)
                }
                assertTrue("$id ${width}x$height never produced expected completed GPU pixels", passed)
                assertEquals(GLES20.GL_NO_ERROR, GLES20.glGetError())
            }
            for ((w, h) in listOf(640 to 360, 360 to 640, 1440 to 2560, 2560 to 1440)) {
                awaitFrame("a", w, h, gradient) {
                    val top = pixel(5, h - 5); val bottom = pixel(5, 5)
                    top[0] > 230 && top[2] < 25 && bottom[2] > 230 && bottom[0] < 25
                }
                awaitFrame("b", h, w, green) { val p = pixel(5, 5); p[1] > 245 && p[0] < 10 && p[2] < 10 }
                renderer.releaseOutput("a")
                // Retiring/resizing one output cannot invalidate its sibling's texture/cache.
                assertTrue(renderer.draw("b", h, w, green, null, 0, FloatArray(16).also { android.opengl.Matrix.setIdentityM(it, 0) }, h, w))
                assertTrue(pixel(5, 5)[1] > 245)
                val planCache = renderer.javaClass.getDeclaredField("plans").apply { isAccessible = true }.get(renderer) as Map<*, *>
                val unchanged = planCache["b"]
                assertNotNull(unchanged)
                assertTrue(renderer.draw("b", h, w, green, null, 0, FloatArray(16).also { android.opengl.Matrix.setIdentityM(it, 0) }, h, w))
                assertSame("Unchanged geometry rebuilt a scene plan", unchanged, planCache["b"])
            }
            renderer.releaseOutput("b")
            renderer.releaseOutput("b")

            val sourceNames = IntArray(1)
            GLES20.glGenTextures(1, sourceNames, 0)
            GLES20.glBindTexture(android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES, sourceNames[0])
            GLES20.glTexParameteri(android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            val events = android.os.HandlerThread("native-test-events").also { it.start() }
            val source = android.graphics.SurfaceTexture(sourceNames[0]).apply { setDefaultBufferSize(96, 64) }
            val producer = android.view.Surface(source)
            val completed = java.util.concurrent.atomic.AtomicReference(java.util.concurrent.CountDownLatch(1))
            source.setOnFrameAvailableListener({ completed.get().countDown() }, android.os.Handler(events.looper))
            val screenScene = SceneState("screen", "screen", sources = listOf(
                SceneLayer("source", "screen", SceneSourceKind.SCREEN, 0f, 0f, 1f, 1f, fit = LayerFit.STRETCH)))
            val transform = FloatArray(16)
            try {
                for (revision in 0 until 120) {
                    completed.set(java.util.concurrent.CountDownLatch(1))
                    val red = revision % 2 == 0
                    val canvas = producer.lockHardwareCanvas()
                    try { canvas.drawColor(if (red) android.graphics.Color.RED else android.graphics.Color.BLUE) }
                    finally { producer.unlockCanvasAndPost(canvas) }
                    assertTrue(completed.get().await(3, java.util.concurrent.TimeUnit.SECONDS))
                    source.updateTexImage(); source.getTransformMatrix(transform)
                    assertTrue(renderer.draw("screen-a", 96, 64, screenScene, null, sourceNames[0], transform, 96, 64))
                    val a = pixel(48, 32)
                    assertTrue("stale screen picture at revision $revision", if (red) a[0] > 245 && a[2] < 10 else a[2] > 245 && a[0] < 10)
                    assertTrue(renderer.draw("screen-b", 64, 96, screenScene, null, sourceNames[0], transform, 96, 64))
                    val b = pixel(32, 48)
                    assertTrue(if (red) b[0] > 245 else b[2] > 245)
                    if (revision == 60) renderer.releaseOutput("screen-a")
                }
                // The real direct OES path must not allocate/cache scene backgrounds or FBO targets.
                for (name in listOf("images", "backgrounds", "buffers", "plans")) {
                    val cache = renderer.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(renderer) as Map<*, *>
                    assertTrue("Screen-only retained expensive $name cache", cache.isEmpty())
                }
                val fade = TransitionFrame(green, screenScene, SceneTransition.FADE, 0.5f, 1f, 0.5f, false)
                assertTrue(renderer.draw("mix", 96, 64, green, fade, sourceNames[0], transform, 96, 64))
                val mixed = pixel(48, 32)
                assertTrue(mixed[1] in 115..140 && mixed[2] in 115..140)
                assertTrue(renderer.draw("mix", 96, 64, screenScene, null, sourceNames[0], transform, 96, 64))
                val targets = renderer.javaClass.getDeclaredField("buffers").apply { isAccessible = true }.get(renderer) as Map<*, *>
                assertTrue("Completed transition retained full-size intermediates", targets.isEmpty())
                assertTrue(pixel(48, 32)[2] > 245)

            } finally {
                renderer.releaseOutput("screen-a"); renderer.releaseOutput("screen-b"); renderer.releaseOutput("mix")
                source.setOnFrameAvailableListener(null); producer.release(); source.release()
                GLES20.glDeleteTextures(1, sourceNames, 0); events.quitSafely(); events.join(2_000)
            }

        } finally {
            renderer.release()
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface); EGL14.eglDestroyContext(display, context)
            EGL14.eglReleaseThread(); EGL14.eglTerminate(display)
        }
    }
}
