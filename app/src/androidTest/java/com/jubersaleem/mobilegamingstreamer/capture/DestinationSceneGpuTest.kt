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

/** Actual HWUI BufferQueue -> OES -> EGL pixels, not a software Canvas surrogate.
 * Does not measure a physical encoder, capture FPS or receiver playback.
 */
@RunWith(AndroidJUnit4::class)
class DestinationSceneGpuTest {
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
        val renderer = DestinationSceneGlRenderer()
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
                    if (renderer.draw(id, width, height, scene)) passed = check()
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
                assertTrue(renderer.draw("b", h, w, green))
                assertTrue(pixel(5, 5)[1] > 245)
            }
            renderer.releaseOutput("b")
            renderer.releaseOutput("b")
        } finally {
            renderer.release()
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface); EGL14.eglDestroyContext(display, context)
            EGL14.eglReleaseThread(); EGL14.eglTerminate(display)
        }
    }
}
