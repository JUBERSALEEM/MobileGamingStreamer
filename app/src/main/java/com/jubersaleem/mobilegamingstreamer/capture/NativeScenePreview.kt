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
        // Reject a retired publisher before reading Compose state on the render
        // path. The monitor makes the epoch stable through the rest of this method.
        if (epoch != captureEpoch) return
        // Latch-free pre-check: a steady LIVE publication with unchanged dims
        // never takes the latch or writes the volatile state. The double-check
        // below keeps the contract under races (another thread may have
        // published the same values between the two reads).
        val previous = captureSession.value
        if (!PreviewPublicationPolicy.stale(
                previous.state == com.arcstream.studio.capture.ScreenCapture.State.LIVE,
                previous.width, previous.height,
                epoch == captureEpoch, width, height)) return
        if (epoch != captureEpoch) return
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
    fun attach(request: Request) {
        AdaptiveWorkloadStore.retire()
        current.getAndSet(request)?.close()
    }
    fun detach(request: Request) {
        if (current.compareAndSet(request, null)) AdaptiveWorkloadStore.retire()
        request.close()
    }
    fun isAttached(): Boolean = current.get()?.open == true
    fun acquire(): Request? = current.get()?.takeIf { it.retain() }
}

/** Preview composition borrows the OES owner, but window presentation does not.
 * A bounded RGBA handoff isolates a blocked UI BufferQueue/eglSwapBuffers from
 * broadcast. Detached retirements retain request/context ownership until exit.
 */
internal class NativeScenePreview {
    private val captureEpoch = NativeScenePreviewRegistry.beginCapture()
    private val frameClock = PreviewFrameClock()
    private var request: NativeScenePreviewRegistry.Request? = null
    private var presenter: IsolatedEncoderSurface? = null
    private var renderer: DirectSceneGlRenderer? = null
    private val retiring = ArrayList<java.util.concurrent.CompletableFuture<Void>>()
    private val workerFailed = java.util.concurrent.atomic.AtomicBoolean(false)
    private var failedRequest: NativeScenePreviewRegistry.Request? = null
    private var size = 0 to 0

    /** Reusable per-frame draw closure. Streams the same "monitor" compositor
     * call as before, but allocates nothing on the capture-only path: the
     * scene/transition/texture are written into the latch before each submit. */
    private val previewDraw = object : () -> Boolean {
        var width = 0
        var height = 0
        var latchScene: com.arcstream.studio.ui.model.SceneState? = null
        var latchTransition: com.arcstream.studio.ui.model.TransitionFrame? = null
        var texture = 0
        var matrix: FloatArray = FloatArray(16)
        var sourceWidth = 0
        var sourceHeight = 0
        override fun invoke(): Boolean {
            val compositor = renderer ?: return false
            val scene = latchScene ?: return false
            compositor.draw("monitor", width, height, scene, latchTransition, texture, matrix, sourceWidth, sourceHeight)
            return true
        }
    }

    fun draw(texture: Int, matrix: FloatArray, width: Int, height: Int) {
        // Phase 2: preview cadence is decoupled from outbound submission and gated
        // here first, so declined ticks pay no registry lock or GL surface work.
        // ThermalWorkloadMonitor.previewFps is display-refresh-aware and safety-capped.
        if (!frameClock.take(android.os.SystemClock.elapsedRealtimeNanos(),
                ThermalWorkloadMonitor.previewFps)) return
        NativeScenePreviewRegistry.publishCapture(captureEpoch, width, height)
        val acquired = NativeScenePreviewRegistry.acquire()
        if (acquired == null && request == null) return
        val display = EGL14.eglGetCurrentDisplay()
        val context = EGL14.eglGetCurrentContext()
        try {
            if (workerFailed.getAndSet(false)) {
                request?.let { failedRequest = it }
                closeSurface()
            }
            // Backwards pass: no removal-predicate allocation per frame.
            for (i in retiring.size - 1 downTo 0) {
                if (retiring[i].isDone && !retiring[i].isCompletedExceptionally) retiring.removeAt(i)
            }
            val changed = if (acquired !== request) true else acquired?.size?.get() != size
            if (changed) {
                closeSurface()
                // Never accumulate replacement native workers behind one stuck driver.
                if (retiring.any { it.isCompletedExceptionally }) { acquired?.release(); return }
                if (acquired == null || acquired === failedRequest || retiring.any { !it.isDone }) {
                    acquired?.release(); return
                }
                request = acquired
                size = acquired.size.get()
                if (size.first <= 0 || size.second <= 0) { closeSurface(); return }
                val configId = IntArray(1)
                check(EGL14.eglQueryContext(display, context, EGL14.EGL_CONFIG_ID, configId, 0))
                val configs = arrayOfNulls<android.opengl.EGLConfig>(1); val count = IntArray(1)
                check(EGL14.eglChooseConfig(display, intArrayOf(EGL14.EGL_CONFIG_ID, configId[0], EGL14.EGL_NONE),
                    0, configs, 0, 1, count, 0))
                val window = EGL14.eglCreateWindowSurface(display, configs[0], acquired.surface,
                    intArrayOf(EGL14.EGL_NONE), 0)
                check(window != EGL14.EGL_NO_SURFACE)
                // Worker owns window cleanup, including constructor failure.
                presenter = IsolatedEncoderSurface(display, checkNotNull(configs[0]), context, window,
                    size.first, size.second, {}, { workerFailed.set(true) }, diagnosticLane = 3,
                    slotCount = 1)
            } else acquired?.release()
            val active = request ?: return
            if (!active.open) return
            renderer ?: DirectSceneGlRenderer().also { renderer = it; check(it.build()) }
            val draft = active.draft.get()
            previewDraw.width = size.first
            previewDraw.height = size.second
            previewDraw.latchScene = draft ?: com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.programme(active.sceneId)
            // Smart Auto advisory: no scene effects/animations while optional work is off.
            previewDraw.latchTransition = if (draft != null || !com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.sceneEffectsAllowed) null else { if (com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.hasTransition(active.sceneId)) com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.transition(active.sceneId) else null }
            previewDraw.texture = texture
            previewDraw.matrix = matrix
            previewDraw.sourceWidth = width
            previewDraw.sourceHeight = height
            presenter?.submit(System.nanoTime(), previewDraw)
        } catch (_: Exception) {
            failedRequest = request
            closeSurface()
        }
    }
    /** Render owner calls this even when capture is suspended or no frame is due. */
    fun retireDetached() {
        if (request?.open == false) closeSurface()
        else if (request != null && workerFailed.getAndSet(false)) {
            failedRequest = request
            closeSurface()
        }
        // Backwards pass: no removal-predicate allocation per frame.
        for (i in retiring.size - 1 downTo 0) {
            if (retiring[i].isDone && !retiring[i].isCompletedExceptionally) retiring.removeAt(i)
        }
    }
    private fun closeSurface() {
        // These compositor resources are parent-context local, not referenced by
        // the consumer, which samples only its leased handoff texture.
        renderer?.release(); renderer = null
        val old = presenter; presenter = null
        val owner = request; request = null
        if (old != null) {
            old.retireProducer()
            val done = java.util.concurrent.CompletableFuture<Void>()
            retiring.add(done)
            Thread({
                try { old.awaitCompletion(); owner?.release(); done.complete(null) }
                catch (error: Throwable) { done.completeExceptionally(error) }
            }, "MGS-preview-retire").apply { isDaemon = true; start() }
        } else owner?.release()
        frameClock.reset()
    }
    fun release() {
        NativeScenePreviewRegistry.endCapture(captureEpoch)
        closeSurface()
        // Release runs on the native-cleanup path, not the streaming frame loop.
        retiring.forEach { it.join() }; retiring.clear()
        failedRequest = null
    }
}
