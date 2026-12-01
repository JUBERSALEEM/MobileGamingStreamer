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
    private var screen: com.arcstream.studio.capture.ScreenFrame? = null
    private val compositor = SceneCompositor(object : SourceImageProvider {
        override fun imageFor(layer: RenderedLayer) = if (layer.layer.kind == SceneSourceKind.SCREEN) screen?.bitmap else BroadcastSceneHolder.layerBitmap(layer)
        override fun backgroundImage(background: SceneBackground) = if (background.mode == BackgroundMode.BLUR) screen?.bitmap else BroadcastSceneHolder.background(background)
    })
    fun release() { compositor.release() }
    fun draw(canvas: Canvas, width: Int, height: Int, draft: SceneState? = null, transitionOverride: com.arcstream.studio.ui.model.TransitionFrame? = null) {
        screen = ScreenCaptureRegistry.frame.value?.takeIf {
            android.os.SystemClock.elapsedRealtime() - it.capturedAtMillis <= ScreenCaptureRegistry.STALE_AFTER_MS
        }
        val transition = transitionOverride ?: if (draft == null) BroadcastSceneHolder.currentTransition() else null
        fun plan(scene: SceneState) = SceneRenderPlan.of(scene, width, height) { layer ->
            val liveAspect = if (layer.kind == SceneSourceKind.SCREEN) screen?.aspect else BroadcastSceneHolder.sourceAspect(layer)
            liveAspect?.let { layer.contentAspectFor(it) } ?: layer.croppedAspect
        }
        if (transition == null) compositor.render(canvas, plan(draft ?: BroadcastSceneHolder.programmeScene()))
        else {
            compositor.renderOverlay(canvas, plan(transition.outgoing), 1f, transition.clearToBlack)
            if (transition.outgoingAlpha < 0.999f)
                compositor.renderOverlay(canvas, plan(transition.outgoing), transition.outgoingAlpha, false)
            compositor.renderOverlay(canvas, plan(transition.upcoming), transition.incomingAlpha, false)
        }
    }
}

/** Uses the reference reader with a service-owned consent, never obtains or stops a projection itself. */
class ProgrammeCapture(context: Context, private val projection: MediaProjection, private val maxLongEdge: Int = 1920, private val targetFps: Int = 30, private val onFrameAvailable: () -> Unit = {}, private val onError: (String) -> Unit) {
    private val app = context.applicationContext
    private var producer: ScreenFrameProducer? = null
    @Volatile private var generation = 0L
    private var epochToken = 0L
    private companion object {
        val activeEpoch = java.util.concurrent.atomic.AtomicLong(0L)
    }
    private val callback = object : MediaProjection.Callback() {
        override fun onStop() { stop() }
        override fun onCapturedContentResize(width: Int, height: Int) {
            if (width > 0 && height > 0) producer?.resize(width, height)
        }
    }
    @Synchronized fun start() {
        if (producer != null) return
        val metrics = if (android.os.Build.VERSION.SDK_INT >= 30)
            app.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        else android.graphics.Rect(0, 0, app.resources.displayMetrics.widthPixels, app.resources.displayMetrics.heightPixels)
        val token = ++generation
        val epoch = activeEpoch.incrementAndGet()
        epochToken = epoch
        ScreenCaptureRegistry.beginning()
        projection.registerCallback(callback, Handler(Looper.getMainLooper()))
        val reader = ScreenFrameProducer(projection, app.resources.displayMetrics.densityDpi,
            metrics.width(), metrics.height(),
            onSize = { w, h -> if (generation == token && activeEpoch.get() == epoch) ScreenCaptureRegistry.publishSize(w, h) },
            onFrame = { if (generation == token && activeEpoch.get() == epoch) { ScreenCaptureRegistry.publish(it); onFrameAvailable() } },
            onError = { if (generation == token && activeEpoch.get() == epoch) { ScreenCaptureRegistry.ended(it); onError(it) } },
            maxLongEdge = maxLongEdge, targetFps = targetFps)
        producer = reader
        try {
            check(reader.start()) { "Reference capture could not start" }
            ScreenCaptureRegistry.capturing(true, true, reader.isSurfaceValid)
        } catch (error: Exception) { stop(); throw error }
    }
    @Synchronized fun resize(width: Int, height: Int) { producer?.resize(width, height) }
    @Synchronized fun stop() {
        ++generation
        val old = producer; producer = null
        old?.stop()
        runCatching { projection.unregisterCallback(callback) }
        if (epochToken != 0L && activeEpoch.compareAndSet(epochToken, epochToken + 1L))
            ScreenCaptureRegistry.ended("Broadcast capture stopped")
        epochToken = 0L
    }
}
