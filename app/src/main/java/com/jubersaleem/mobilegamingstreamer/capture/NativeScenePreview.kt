package com.jubersaleem.mobilegamingstreamer.capture

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLSurface
import android.view.Surface
import java.util.concurrent.atomic.AtomicReference

/** Single local monitor, never owns projection. Reference counts keep UI teardown off the EGL owner. */
internal object NativeScenePreviewRegistry {
    // Metadata only: the owning GL thread retains the actual texture and projection.
    val captureSession = androidx.compose.runtime.mutableStateOf(com.arcstream.studio.capture.ScreenCapture.Session())
    private var captureEpoch = 0L
    @Synchronized fun beginCapture(): Long {
        captureEpoch++
        captureSession.value = com.arcstream.studio.capture.ScreenCapture.Session(com.arcstream.studio.capture.ScreenCapture.State.REQUESTING)
        return captureEpoch
    }
    @Synchronized fun publishCapture(epoch: Long, width: Int, height: Int) {
        if (epoch != captureEpoch) return
        val previous = captureSession.value
        if (previous.state == com.arcstream.studio.capture.ScreenCapture.State.LIVE &&
            previous.width == width && previous.height == height) return
        captureSession.value = com.arcstream.studio.capture.ScreenCapture.Session(
            com.arcstream.studio.capture.ScreenCapture.State.LIVE, width, height)
    }
    @Synchronized fun endCapture(epoch: Long) {
        if (epoch != captureEpoch) return
        captureEpoch++ // reject late publication and repeated release
        captureSession.value = com.arcstream.studio.capture.ScreenCapture.Session(com.arcstream.studio.capture.ScreenCapture.State.ENDED)
    }
    class Request(val texture: SurfaceTexture, val sceneId: String, width: Int, height: Int) {
        val surface = Surface(texture)
        val draft = AtomicReference<com.arcstream.studio.ui.model.SceneState?>(null)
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
    private val captureEpoch = NativeScenePreviewRegistry.beginCapture()
    private val frameClock = PreviewFrameClock()
    private var request: NativeScenePreviewRegistry.Request? = null
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var renderer: DirectSceneGlRenderer? = null

    fun draw(texture: Int, matrix: FloatArray, width: Int, height: Int) {
        NativeScenePreviewRegistry.publishCapture(captureEpoch, width, height)
        val acquired = NativeScenePreviewRegistry.acquire()
        // Background gameplay commonly has no local monitor. Avoid four EGL
        // driver queries per frame, but still retire a previously attached view.
        if (acquired == null && request == null) return
        val display = EGL14.eglGetCurrentDisplay()
        val context = EGL14.eglGetCurrentContext()
        val previousDraw = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW)
        val previousRead = EGL14.eglGetCurrentSurface(EGL14.EGL_READ)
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
            if (!active.open || !frameClock.take(android.os.SystemClock.elapsedRealtimeNanos(), ThermalWorkloadMonitor.previewFps)) return
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) return
            val compositor = renderer ?: DirectSceneGlRenderer().also { check(it.build()); renderer = it }
            val size = active.size.get()
            if (size.first <= 0 || size.second <= 0) return
            val draft = active.draft.get()
            compositor.draw("monitor", size.first, size.second,
                draft ?: com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.programme(active.sceneId),
                if (draft != null) null else com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.transition(active.sceneId),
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
        frameClock.reset()
    }
    fun release() { NativeScenePreviewRegistry.endCapture(captureEpoch); renderer?.release(); renderer = null; closeSurface() }
}
