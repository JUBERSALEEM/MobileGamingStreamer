package com.jubersaleem.mobilegamingstreamer.scene

import com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe as Probe

import android.content.Context
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import com.arcstream.studio.capture.ScreenCaptureRegistry
import com.arcstream.studio.engine.BroadcastSceneHolder
import com.arcstream.studio.ui.model.SceneSourceKind
import com.jubersaleem.mobilegamingstreamer.capture.OutputTransform
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.sceneengine.ProgrammeCapture
import com.jubersaleem.mobilegamingstreamer.sceneengine.ProgrammeRenderer
import com.pedro.encoder.input.sources.OrientationConfig
import com.pedro.encoder.input.sources.OrientationForced
import com.pedro.encoder.input.sources.video.VideoSource
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Reference compositor -> RootEncoder/dual consumer texture. Projection and publication remain service-owned. */
class ReferenceSceneSource(context: Context, private val projection: MediaProjection,
    private val profile: DestinationProfile? = null,
    private val onCaptureError: () -> Unit = {}) : VideoSource() {
    private val app = context.applicationContext
    private var capture: ProgrammeCapture? = null
    private var shutdown = java.util.concurrent.CompletableFuture.completedFuture(Unit)
    @Synchronized fun releaseCompletion(): java.util.concurrent.CompletableFuture<Unit> = shutdown
    @Volatile private var running = false
    @Volatile private var generation = 0L
    private data class Resources(val thread: HandlerThread, val handler: Handler,
        val surface: Surface, val renderer: ProgrammeRenderer, val tick: Runnable)
    private var resources: Resources? = null
    private var useHardwareCanvas = true

    override fun create(width: Int, height: Int, fps: Int, rotation: Int): Boolean =
        width > 0 && height > 0 && width % 2 == 0 && height % 2 == 0 && fps > 0

    @Synchronized override fun start(librarySurfaceTexture: SurfaceTexture) {
        if (running) return
        check(shutdown.isDone && !shutdown.isCompletedExceptionally) { "Previous Scene resources are still releasing or cleanup failed" }
        check(created) { "Scene source must be initialized first" }
        this.surfaceTexture = librarySurfaceTexture
        librarySurfaceTexture.setDefaultBufferSize(width, height)
        val surface = Surface(librarySurfaceTexture)
        val renderer = ProgrammeRenderer()
        val thread = HandlerThread("MGS-ReferenceScene").also {
            it.start(); Probe.resource(Probe.Resource.SHARED_RENDER_WORKER, 1)
        }
        val handler = Handler(thread.looper)
        val token = ++generation
        val outWidth = width
        val outHeight = height
        val interval = 1000L / fps.coerceAtLeast(1)
        val startedAt = SystemClock.elapsedRealtime()
        var reportedInputFailure = false
        val task = object : Runnable {
            override fun run() {
                if (!running || generation != token) return
                val tickAt = SystemClock.elapsedRealtime()
                try {
                    val scene = ReferenceScenes.programme(profile?.sceneId.orEmpty())
                    val needsScreen = scene.background.needsCapture || scene.sources.any {
                        it.visible && it.kind == SceneSourceKind.SCREEN
                    }
                    val input = ScreenCaptureRegistry.frame.value
                    if (needsScreen && (input == null || tickAt - input.capturedAtMillis > ScreenCaptureRegistry.STALE_AFTER_MS)) {
                        if (!reportedInputFailure && tickAt - startedAt > 5_000L) {
                            reportedInputFailure = true
                            onCaptureError()
                        }
                        if (generation == token && running) handler.postDelayed(this, 100L)
                        return
                    }
                    val sceneAt = Probe.start()
                    draw(surface, renderer, outWidth, outHeight)
                    Probe.record(Probe.Stage.SHARED_SOURCE_TICK, sceneAt,
                        ageNs = input?.let { (tickAt - it.capturedAtMillis).coerceAtLeast(0) * 1_000_000 } ?: -1)
                } catch (_: Exception) {
                    if (generation == token) {
                        running = false
                        android.util.Log.e("ReferenceScene", "Scene output stopped")
                        onCaptureError()
                    }
                    return
                }
                if (running && generation == token)
                    handler.postDelayed(this, (interval - (SystemClock.elapsedRealtime() - tickAt)).coerceAtLeast(1L))
            }
        }
        resources = Resources(thread, handler, surface, renderer, task)
        try {
            val nextCapture = ProgrammeCapture(app, projection, maxLongEdge = maxOf(outWidth, outHeight), targetFps = fps) {
                val scene = ReferenceScenes.programme(profile?.sceneId.orEmpty())
                if (scene.background.needsCapture || scene.sources.any { it.visible && it.kind == SceneSourceKind.SCREEN }) onCaptureError()
            }
            capture = nextCapture
            nextCapture.start()
            running = true
            handler.post(task)
        } catch (error: Exception) { stop(); throw error }
    }

    private fun draw(surface: Surface, renderer: ProgrammeRenderer, outWidth: Int, outHeight: Int) {
        // Software lockCanvas rasterizes and copies the entire 1440p frame
        // on CPU before RootEncoder uploads it. Prefer HWUI's surface canvas.
        // Fallback only when acquiring it fails, never retry a partially drawn frame.
        val acquireAt = Probe.start()
        val canvas = if (useHardwareCanvas) {
            try { surface.lockHardwareCanvas() }
            catch (_: Exception) { useHardwareCanvas = false; surface.lockCanvas(null) }
        } else surface.lockCanvas(null)
        Probe.record(Probe.Stage.SURFACE_ACQUIRE, acquireAt)
        try {
            val aspect = ReferenceScenes.programme(profile?.sceneId.orEmpty()).aspect
            val baseWidth = if (profile == null) outWidth else aspect.width
            val baseHeight = if (profile == null) outHeight else aspect.height
            canvas.drawColor(Color.BLACK)
            canvas.save()
            try {
                if (profile != null) {
                    val resolved = OutputTransform.resolve(baseWidth, baseHeight, outWidth, outHeight, profile.scaling,
                        cropPanPercent = profile.cropPanPercent, cropTiltPercent = profile.cropTiltPercent)
                    val placement = (resolved as? OutputTransform.Result.Success)?.placement
                        ?: error("Invalid destination scene placement")
                    val dst = placement.destination
                    val crop = placement.sourceCrop
                    canvas.clipRect(dst.left, dst.top, dst.right, dst.bottom)
                    canvas.translate(dst.left.toFloat(), dst.top.toFloat())
                    canvas.scale(dst.width.toFloat() / crop.width, dst.height.toFloat() / crop.height)
                    canvas.translate(-crop.left.toFloat(), -crop.top.toFloat())
                }
                val composeAt = Probe.start()
                renderer.draw(canvas, baseWidth, baseHeight, ReferenceScenes.programme(profile?.sceneId.orEmpty()),
                    ReferenceScenes.transition(profile?.sceneId.orEmpty()))
                Probe.record(Probe.Stage.SCENE_DRAW, composeAt)
            } finally { canvas.restore() }
        } finally {
            val postAt = Probe.start()
            surface.unlockCanvasAndPost(canvas)
            Probe.record(Probe.Stage.SURFACE_POST, postAt)
        }
    }

    fun onDisplaySizeChanged(width: Int, height: Int) { capture?.resize(width, height) }
    @Synchronized override fun stop() {
        running = false
        ++generation
        val captureStopped = capture?.stop() ?: java.util.concurrent.CompletableFuture.completedFuture(Unit)
        capture = null
        val old = resources ?: run {
            shutdown = java.util.concurrent.CompletableFuture.allOf(shutdown, captureStopped).thenApply { Unit }
            return
        }
        val rendererStopped = java.util.concurrent.CompletableFuture<Unit>()
        shutdown = java.util.concurrent.CompletableFuture.allOf(captureStopped, rendererStopped).thenApply { Unit }
        resources = null
        old.handler.removeCallbacks(old.tick)
        val done = CountDownLatch(1)
        // Cleanup captures ONLY this session's resources. Repeated stop or a rollback restart
        // cannot release a newer renderer, and a late old tick cannot post into a new handler.
        val cleanup = Runnable {
            try {
                val steps = com.jubersaleem.mobilegamingstreamer.capture.CleanupSteps()
                steps.attempt { old.renderer.release() }
                steps.attempt { old.surface.release() }
                steps.finish()
                rendererStopped.complete(Unit)
            } catch (error: Throwable) {
                rendererStopped.completeExceptionally(error)
                Probe.record(Probe.Stage.STAGE_ERROR)
            } finally { done.countDown(); old.thread.quitSafely()
                Probe.resource(Probe.Resource.SHARED_RENDER_WORKER, -1) }
        }
        if (!old.handler.post(cleanup)) {
            rendererStopped.completeExceptionally(IllegalStateException("Scene cleanup looper unavailable"))
            done.countDown()
        }
        if (Looper.myLooper() != old.thread.looper) {
            try { done.await(2, TimeUnit.SECONDS) }
            catch (_: InterruptedException) { Thread.currentThread().interrupt() }
        }
    }
    override fun release() { stop() }
    override fun isRunning() = running
    override fun getOrientationConfig() = OrientationConfig(0, height >= width, OrientationForced.NONE)
}
