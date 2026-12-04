package com.jubersaleem.mobilegamingstreamer.sceneengine

import android.content.Context
import android.graphics.Canvas
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import com.arcstream.studio.capture.ScreenCaptureRegistry
import com.arcstream.studio.capture.ScreenFrameProducer
import com.arcstream.studio.engine.BroadcastSceneHolder
import com.arcstream.studio.engine.SceneCompositor
import com.arcstream.studio.engine.SourceImageProvider
import com.arcstream.studio.ui.model.RenderedLayer
import com.arcstream.studio.ui.model.SceneBackground
import com.arcstream.studio.ui.model.SceneRenderPlan
import com.arcstream.studio.ui.model.SceneState
import com.arcstream.studio.ui.model.SceneSourceKind
import com.arcstream.studio.ui.model.BackgroundMode
import com.arcstream.studio.ui.model.contentAspectFor
import com.arcstream.studio.ui.model.croppedAspect

/** One compositor implementation for local monitor and encoder surfaces. Render-thread confined. */
class ProgrammeRenderer {
    /** Strong references keep each prepared source alive through Canvas consumption.
     * generationId also invalidates in-place timer-card updates; bitmap identity
     * alone is insufficient. A missing -> decoded/removed source is a key change.
     */
    data class ImageRevision(val bitmap: android.graphics.Bitmap?, val generation: Int)
    data class FrameKey(val plans: List<SceneRenderPlan>, val images: List<ImageRevision>,
        val transition: com.arcstream.studio.ui.model.TransitionFrame?)
    class Frame internal constructor(val key: FrameKey, val screenCapturedAtMs: Long?,
        internal val images: Map<RenderedLayer, android.graphics.Bitmap?>,
        internal val backgrounds: Map<SceneBackground, android.graphics.Bitmap?>)
    private var current: Frame? = null
    private val compositor = SceneCompositor(object : SourceImageProvider {
        override fun imageFor(layer: RenderedLayer) = current?.images?.get(layer)
        override fun backgroundImage(background: SceneBackground) = current?.backgrounds?.get(background)
    })
    fun release() { current = null; compositor.release() }

    /** Resolve pixels once, then use the SAME snapshot for cache comparison and drawing. */
    fun prepare(width: Int, height: Int, draft: SceneState? = null,
        transitionOverride: com.arcstream.studio.ui.model.TransitionFrame? = null, diagnosticLane: Int = 0): Frame {
        val prepareAt = VideoPipelineProbe.start()
        // Preserve the last valid capture while the display is static. Frame age is
        // diagnostic evidence, not proof that MediaProjection was revoked.
        val screen = ScreenCaptureRegistry.frame.value
        val transition = transitionOverride ?: if (draft == null) BroadcastSceneHolder.currentTransition() else null
        fun plan(scene: SceneState) = SceneRenderPlan.of(scene, width, height) { layer ->
            val liveAspect = if (layer.kind == SceneSourceKind.SCREEN) screen?.aspect else BroadcastSceneHolder.sourceAspect(layer)
            liveAspect?.let { layer.contentAspectFor(it) } ?: layer.croppedAspect
        }
        val plans = if (transition == null) listOf(plan(draft ?: BroadcastSceneHolder.programmeScene()))
            else listOf(plan(transition.outgoing), plan(transition.upcoming))
        val images = plans.flatMap { it.layers }.associateWith { layer ->
            if (layer.layer.kind == SceneSourceKind.SCREEN) screen?.bitmap else BroadcastSceneHolder.layerBitmap(layer)
        }
        val backgrounds = plans.map { it.background }.associateWith { background ->
            if (background.mode == BackgroundMode.BLUR) screen?.bitmap else BroadcastSceneHolder.background(background)
        }
        val revisions = (images.values + backgrounds.values).map { bitmap ->
            ImageRevision(bitmap, bitmap?.takeUnless { it.isRecycled }?.generationId ?: -1)
        }
        return Frame(FrameKey(plans, revisions, transition), screen?.capturedAtMillis, images, backgrounds).also {
            VideoPipelineProbe.record(VideoPipelineProbe.Stage.SCENE_PREPARE, prepareAt, lane = diagnosticLane)
        }
    }

    fun draw(canvas: Canvas, width: Int, height: Int, draft: SceneState? = null,
        transitionOverride: com.arcstream.studio.ui.model.TransitionFrame? = null) {
        drawPrepared(canvas, prepare(width, height, draft, transitionOverride))
    }

    fun drawPrepared(canvas: Canvas, frame: Frame) {
        current = frame
        try {
            val transition = frame.key.transition
            if (transition == null) compositor.render(canvas, frame.key.plans.single())
            else {
                compositor.renderOverlay(canvas, frame.key.plans[0], transition.outgoingAlpha, transition.clearToBlack)
                compositor.renderOverlay(canvas, frame.key.plans[1], transition.incomingAlpha, false)
            }
        } finally { current = null }
    }
}

/** Uses the reference reader with a service-owned consent, never obtains or stops a projection itself. */
class ProgrammeCapture(context: Context, private val projection: MediaProjection, private val maxLongEdge: Int = 1920, private val targetFps: Int = 30, private val onFrameAvailable: () -> Unit = {}, private val onError: (String) -> Unit) {
    private val app = context.applicationContext
    private var producer: ScreenFrameProducer? = null
    @Volatile private var generation = 0L
    private var epochToken = 0L
    private var stopCompletion = java.util.concurrent.CompletableFuture.completedFuture(Unit)
    private companion object {
        val epochs = CaptureEpoch()
    }
    private var callback: MediaProjection.Callback? = null
    @Synchronized fun start() {
        if (producer != null) return
        check(stopCompletion.isDone && !stopCompletion.isCompletedExceptionally) {
            "Previous capture resources are still releasing or cleanup failed"
        }
        val metrics = if (android.os.Build.VERSION.SDK_INT >= 30)
            app.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        else android.graphics.Rect(0, 0, app.resources.displayMetrics.widthPixels, app.resources.displayMetrics.heightPixels)
        val token = ++generation
        val epoch = epochs.begin { ScreenCaptureRegistry.beginning() }
        epochToken = epoch
        VideoPipelineProbe.captureStarted(epoch)
        val sessionCallback = object : MediaProjection.Callback() {
            override fun onStop() {
                synchronized(this@ProgrammeCapture) {
                    if (generation != token || epochToken != epoch) return
                    VideoPipelineProbe.record(VideoPipelineProbe.Stage.PROJECTION_STOPPED)
                    // stop() is nonblocking; a stale callback cannot end a newer producer.
                    stop()
                }
                onError("Screen sharing ended. Start screen share again to authorize capture.")
            }
            override fun onCapturedContentResize(width: Int, height: Int) {
                synchronized(this@ProgrammeCapture) {
                    if (generation == token && epochToken == epoch && width > 0 && height > 0)
                        producer?.resize(width, height)
                }
            }
        }
        callback = sessionCallback
        projection.registerCallback(sessionCallback, Handler(Looper.getMainLooper()))
        VideoPipelineProbe.record(VideoPipelineProbe.Stage.PROJECTION_ACTIVE)
        val reader = ScreenFrameProducer(projection, app.resources.displayMetrics.densityDpi,
            metrics.width(), metrics.height(),
            onSize = { w, h -> synchronized(this) {
                if (generation == token) epochs.publish(epoch) { ScreenCaptureRegistry.publishSize(w, h) }
            } },
            onFrame = { frame ->
                val accepted = synchronized(this) {
                    if (generation == token) epochs.publish(epoch) { ScreenCaptureRegistry.publish(frame) } else false
                }
                if (accepted) {
                    VideoPipelineProbe.record(VideoPipelineProbe.Stage.SCENE_SOURCE)
                    onFrameAvailable()
                }
            },
            onError = { reason ->
                val accepted = synchronized(this) {
                    if (generation == token) epochs.publish(epoch) { ScreenCaptureRegistry.ended(reason) } else false
                }
                if (accepted) onError(reason)
            },
            maxLongEdge = maxLongEdge, targetFps = targetFps)
        producer = reader
        try {
            check(reader.start()) { "Reference capture could not start" }
            ScreenCaptureRegistry.capturing(true, true, reader.isSurfaceValid)
        } catch (error: Exception) { stop(); throw error }
    }
    @Synchronized fun resize(width: Int, height: Int) { producer?.resize(width, height) }
    @Synchronized fun stop(): java.util.concurrent.CompletableFuture<Unit> {
        ++generation
        val old = producer; producer = null
        val epoch = epochToken
        epochToken = 0L
        callback?.let { oldCallback -> runCatching { projection.unregisterCallback(oldCallback) } }
        callback = null
        if (old != null) {
            stopCompletion = old.stop()
            stopCompletion.whenComplete { _, error ->
                epochs.end(epoch) {
                    ScreenCaptureRegistry.ended(if (error == null) "Broadcast capture stopped" else "Broadcast capture cleanup failed")
                }
            }
        }
        return stopCompletion
    }
}
