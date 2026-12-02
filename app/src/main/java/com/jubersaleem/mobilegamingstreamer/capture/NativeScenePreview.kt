package com.jubersaleem.mobilegamingstreamer.capture

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLSurface
import android.view.Surface
import java.util.concurrent.atomic.AtomicReference

/** Single local monitor, never owns projection. Reference counts keep UI teardown off the EGL owner. */
internal object NativeScenePreviewRegistry {
    class Request(val texture: SurfaceTexture, val sceneId: String, width: Int, height: Int) {
        val surface = Surface(texture)
        val size = AtomicReference(width to height)
        @Volatile var open = true; private set
        private var references = 1
        @Synchronized fun retain(): Boolean {
            if (!open) return false
            references++; return true
        }
        @Synchronized fun release() {
            check(references > 0)
            if (--references == 0) { surface.release(); texture.release() }
        }
        @Synchronized fun close() { if (open) { open = false; release() } }
    }
    private val current = AtomicReference<Request?>()
    fun attach(request: Request) { current.getAndSet(request)?.close() }
    fun detach(request: Request) { current.compareAndSet(request, null); request.close() }
    fun acquire(): Request? = current.get()?.takeIf { it.retain() }
}

/** Borrow the capture owner's CURRENT context and texture, not another capture/readback pipeline. */
internal class NativeScenePreview {
    private var request: NativeScenePreviewRegistry.Request? = null
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var renderer: DirectSceneGlRenderer? = null

    fun draw(texture: Int, matrix: FloatArray, width: Int, height: Int) {
        val display = EGL14.eglGetCurrentDisplay()
        val context = EGL14.eglGetCurrentContext()
        val previousDraw = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW)
        val previousRead = EGL14.eglGetCurrentSurface(EGL14.EGL_READ)
        val acquired = NativeScenePreviewRegistry.acquire()
        try {
            if (acquired !== request) {
                closeSurface()
                request = acquired
                if (acquired != null) {
                    val configId = IntArray(1)
                    check(EGL14.eglQueryContext(display, context, EGL14.EGL_CONFIG_ID, configId, 0))
                    val configs = arrayOfNulls<android.opengl.EGLConfig>(1); val count = IntArray(1)
                    check(EGL14.eglChooseConfig(display, intArrayOf(EGL14.EGL_CONFIG_ID, configId[0], EGL14.EGL_NONE),
                        0, configs, 0, 1, count, 0))
                    surface = EGL14.eglCreateWindowSurface(display, configs[0], acquired.surface,
                        intArrayOf(EGL14.EGL_NONE), 0)
                    check(surface != EGL14.EGL_NO_SURFACE)
                }
            } else acquired?.release() // cached owner already retains this request
            val active = request ?: return
            if (!active.open || !EGL14.eglMakeCurrent(display, surface, surface, context)) return
            val compositor = renderer ?: DirectSceneGlRenderer().also { check(it.build()); renderer = it }
            val size = active.size.get()
            if (size.first <= 0 || size.second <= 0) return
            compositor.draw("monitor", size.first, size.second,
                com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.programme(active.sceneId),
                com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.transition(active.sceneId),
                texture, matrix, width, height)
            // Presentation is best-effort and separate from encoder LIVE proof.
            EGL14.eglSwapBuffers(display, surface)
        } catch (_: Exception) {
            // A detached monitor must never fail a broadcast destination.
            closeSurface()
        } finally {
            EGL14.eglMakeCurrent(display, previousDraw, previousRead, context)
        }
    }
    private fun closeSurface() {
        if (surface != EGL14.EGL_NO_SURFACE)
            EGL14.eglDestroySurface(EGL14.eglGetCurrentDisplay(), surface)
        surface = EGL14.EGL_NO_SURFACE
        request?.release(); request = null
    }
    fun release() { renderer?.release(); renderer = null; closeSurface() }
}
