package com.jubersaleem.mobilegamingstreamer.scene

import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.opengl.*
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Surface
import android.view.WindowManager
import com.jubersaleem.mobilegamingstreamer.capture.DirectSceneGlRenderer
import com.jubersaleem.mobilegamingstreamer.capture.OutputFrameClock
import com.jubersaleem.mobilegamingstreamer.capture.CaptureSizeMailbox
import com.jubersaleem.mobilegamingstreamer.capture.SessionMediaClock
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe as Probe
import com.pedro.encoder.input.sources.OrientationConfig
import com.pedro.encoder.input.sources.OrientationForced
import com.pedro.encoder.input.sources.video.VideoSource
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Shared-encoder Scene source. One native projection/OES owner; library surface is borrowed.
 * The only BufferQueue after composition is the library's existing input, not an HWUI scene queue.
 */
class ReferenceSceneSource(context: Context, private val projection: MediaProjection,
    private val profile: DestinationProfile? = null,
    private val onCaptureError: (CaptureFailure) -> Unit = {}) : VideoSource() {
    enum class CaptureFailure { ANDROID_PROJECTION_STOP, NO_FRESH_FRAME, TIMESTAMP_STALLED, PRODUCER_OR_RENDER_FAILURE }
    private val app = context.applicationContext
    private var session: Session? = null
    private var shutdown = CompletableFuture.completedFuture(Unit)
    /** Signals a real first producer acquisition for this source, not encoder or receiver output. */
    @Volatile var onFreshCaptureFrame: (() -> Unit)? = null
    /** Read the current session's synchronized local codec counter, never receiver state. */
    @Volatile internal var encodedFrameCount: (() -> Long)? = null
    @Volatile internal var encodedOutputSnapshot: (() -> com.jubersaleem.mobilegamingstreamer.capture.EncoderOutputCounter.Snapshot)? = null
    /** The service fences both sampled legs against the current render/input binding. */
    @Volatile internal var audioEvidence: ((Long) -> com.jubersaleem.mobilegamingstreamer.capture.AudioDeliveryHealth.Evidence?)? = null
    /** True only when every active non-terminal shared destination has verified capture-to-socket A/V lineage. */
    @Volatile internal var destinationMediaReady: ((Long) -> Boolean)? = null
    @Volatile private var videoLineage: com.jubersaleem.mobilegamingstreamer.capture.SharedVideoFrameLineage? = null

    internal fun attachVideoLineage(lineage: com.jubersaleem.mobilegamingstreamer.capture.SharedVideoFrameLineage) {
        videoLineage = lineage
    }

    internal fun detachVideoLineage(lineage: com.jubersaleem.mobilegamingstreamer.capture.SharedVideoFrameLineage) {
        lineage.invalidateCaptureOwner(this)
        if (videoLineage === lineage) videoLineage = null
    }

    @Synchronized fun releaseCompletion(): CompletableFuture<Unit> = shutdown

    /** Actual pixels drawn by DirectSceneGlRenderer for this shared output, or null. */
    internal fun diagnosticActualGeometry(): DirectSceneGlRenderer.ActualOutputGeometry? =
        session?.renderer?.diagnosticActualGeometry("shared")

    override fun create(width: Int, height: Int, fps: Int, rotation: Int) =
        width > 0 && height > 0 && width % 2 == 0 && height % 2 == 0 && fps > 0

    @Synchronized override fun start(librarySurfaceTexture: SurfaceTexture) {
        if (session?.active == true) return
        check(shutdown.isDone && !shutdown.isCompletedExceptionally) { "Previous GPU source is still releasing" }
        check(created)
        surfaceTexture = librarySurfaceTexture
        val bounds = if (android.os.Build.VERSION.SDK_INT >= 30)
            app.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        else android.graphics.Rect(0, 0, app.resources.displayMetrics.widthPixels, app.resources.displayMetrics.heightPixels)
        val next = Session(librarySurfaceTexture, width, height, fps, bounds.width(), bounds.height())
        session = next
        val done = CountDownLatch(1)
        next.handler.post {
            try { next.initialize() } catch (error: Throwable) { next.failure = error; next.active = false }
            finally { done.countDown() }
        }
        if (!done.await(5, TimeUnit.SECONDS) || next.failure != null) {
            stop()
            throw IllegalStateException("Native Scene source initialization failed", next.failure)
        }
        next.handler.post(next.tick)
    }

    private inner class Session(val libraryTexture: SurfaceTexture, val outWidth: Int, val outHeight: Int,
        val fps: Int, var captureWidth: Int, var captureHeight: Int) {
        val thread = HandlerThread("MGS-NativeScene").also { it.start() }
        val handler = Handler(thread.looper)
        @Volatile var active = true
        @Volatile var failure: Throwable? = null
        val completion = CompletableFuture<Unit>()
        val sizes = CaptureSizeMailbox()
        val clock = OutputFrameClock(fps)
        var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var context: EGLContext = EGL14.EGL_NO_CONTEXT
        var output: EGLSurface = EGL14.EGL_NO_SURFACE
        var outputSurface: Surface? = null
        var inputSurface: Surface? = null
        var input: SurfaceTexture? = null
        val captureConsumerFence = com.jubersaleem.mobilegamingstreamer.capture.CaptureConsumerFence<SurfaceTexture>()
        var virtualDisplay: VirtualDisplay? = null
        var texture = 0
        var notified = false
        var arrivalCount = 0L
        var waitingForFresh = true
        val readiness = com.jubersaleem.mobilegamingstreamer.capture.CaptureResizeReadiness()
        val resizeRecovery = com.jubersaleem.mobilegamingstreamer.capture.CaptureResizeRecovery()
        val health = com.jubersaleem.mobilegamingstreamer.capture.CaptureFrameHealth(android.os.SystemClock.elapsedRealtime())
        val asi = com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.asi
        var nextBudgetMs = 0L
        var swapPressure = false
        var offeredFrames = 0L
        var submittedFrames = 0L
        var appliedFps = fps
        // Scene-continuous decisions are stable for a scene revision; re-scanning
        // every frame per tick re-walks the source list for zero gain.
        var continuousScene: com.arcstream.studio.ui.model.SceneState? = null
        var continuousRevision = Long.MIN_VALUE
        var continuousSceneKnown = false
        val workloadEvidence = com.jubersaleem.mobilegamingstreamer.capture.RuntimeWorkloadEvidence()
        val captureCadence = com.jubersaleem.mobilegamingstreamer.capture.CaptureCadenceTracker()
        val encodedCadence = com.jubersaleem.mobilegamingstreamer.capture.EncoderCadenceTracker()
        val videoTimestampEvidence = com.jubersaleem.mobilegamingstreamer.capture.VideoTimestampEvidence()
        var hasFrame = false
        var reportedFirstFrame = false
        var callbackRegistered = false
        var counted = false
        var epoch = 0L
        var lastPts = 0L
        var startedMs = 0L
        var captureGeneration = 0L
        var captureSequence = 0L
        var lastProducerTimestampNs = -1L
        var lastCaptureAcquiredAtMs = -1L
        val matrix = FloatArray(16)
        val renderer = DirectSceneGlRenderer()
        val preview = com.jubersaleem.mobilegamingstreamer.capture.NativeScenePreview()
        val sizeSettler = com.jubersaleem.mobilegamingstreamer.capture.CaptureSizeSettler()
        val callback = object : MediaProjection.Callback() {
            override fun onStop() { fail(CaptureFailure.ANDROID_PROJECTION_STOP) }
            override fun onCapturedContentResize(width: Int, height: Int) {
                if (active && width > 0 && height > 0) {
                    val settled = sizeSettler.observe(width, height, android.os.SystemClock.elapsedRealtime())
                    if (settled != null) {
                        sizes.offer(settled.width, settled.height, CaptureSizeMailbox.Requester.PROJECTION_CONTENT)
                        scheduleTick(0)
                    } else if (sizeSettler.pending() != null) {
                        // Wake once the newest size has been stable long enough,
                        // even when Android sends no further callbacks.
                        scheduleTick(sizeSettler.nextDueDelayMs(android.os.SystemClock.elapsedRealtime())
                            .coerceAtLeast(20L))
                    }
                }
            }
        }
        fun initialize() {
            check(active)
            sizeSettler.reset(captureWidth, captureHeight, android.os.SystemClock.elapsedRealtime())
            Probe.resource(Probe.Resource.SHARED_RENDER_WORKER, 1); counted = true
            libraryTexture.setDefaultBufferSize(outWidth, outHeight)
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            check(EGL14.eglInitialize(display, version, 0, version, 1))
            val configs = arrayOfNulls<EGLConfig>(1); val count = IntArray(1)
            check(EGL14.eglChooseConfig(display, intArrayOf(EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, 0x3142, 1, EGL14.EGL_NONE),
                0, configs, 0, 1, count, 0) && count[0] > 0)
            context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            check(context != EGL14.EGL_NO_CONTEXT)
            outputSurface = Surface(libraryTexture)
            output = EGL14.eglCreateWindowSurface(display, configs[0], outputSurface,
                intArrayOf(EGL14.EGL_NONE), 0)
            check(output != EGL14.EGL_NO_SURFACE && EGL14.eglMakeCurrent(display, output, output, context))
            check(renderer.build())
            texture = IntArray(1).also { GLES20.glGenTextures(1, it, 0) }[0]
            check(texture != 0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture)
            for (key in intArrayOf(GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_TEXTURE_MAG_FILTER))
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, key, GLES20.GL_LINEAR)
            for (key in intArrayOf(GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_TEXTURE_WRAP_T))
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, key, GLES20.GL_CLAMP_TO_EDGE)
            replaceInputSurface(captureWidth, captureHeight)
            projection.registerCallback(callback, handler); callbackRegistered = true
            virtualDisplay = checkNotNull(projection.createVirtualDisplay("MGS-NativeScene", captureWidth,
                captureHeight, app.resources.displayMetrics.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                inputSurface, null, handler))
            Probe.resource(Probe.Resource.VIRTUAL_DISPLAY, 1)
            epoch = com.pedro.common.TimeUtils.getCurrentTimeNano()
            startedMs = android.os.SystemClock.elapsedRealtime()
            captureGeneration = videoLineage?.beginCaptureGeneration(this@ReferenceSceneSource) ?: 0L
        }
        /** Handler/GL owner only; caller first detaches the VirtualDisplay.
         * Abandoning the old consumer releases its queued buffers, while an
         * identity check rejects callbacks already queued for that consumer. */
        fun replaceInputSurface(width: Int, height: Int) {
            val previous = input
            input = null
            captureConsumerFence.replace(null)
            notified = false
            readiness.resizing(arrivalCount)
            previous?.setOnFrameAvailableListener(null)
            inputSurface?.release(); inputSurface = null
            previous?.release()
            val source = SurfaceTexture(texture)
            source.setDefaultBufferSize(width, height)
            source.setOnFrameAvailableListener({
                if (active && captureConsumerFence.accepts(source)) {
                    val firstPending = !notified
                    arrivalCount++
                    notified = true
                    Probe.record(Probe.Stage.CAPTURE_ARRIVAL)
                    if (firstPending) scheduleTick(0)
                }
            }, handler)
            input = source
            captureConsumerFence.replace(source)
            inputSurface = Surface(source)
        }
        // Called only on this session's Handler; coalesce producer/resize wakeups.
        fun scheduleTick(delayMs: Long) {
            if (!active) return
            handler.removeCallbacks(tick)
            handler.postDelayed(tick, delayMs)
        }
        val tick = object : Runnable {
            override fun run() {
                if (!active) return
                try {
                    sizeSettler.flush(android.os.SystemClock.elapsedRealtime())?.let { settled ->
                        sizes.offer(settled.width, settled.height, CaptureSizeMailbox.Requester.PROJECTION_CONTENT)
                    }
                    sizes.take()?.let { size ->
                        // An initial/same-size callback is not a resize. In
                        // particular opening a window must not discard the
                        // currently valid frame or start a false deadline.
                        if (size.differsFrom(captureWidth, captureHeight)) {
                            if (!com.jubersaleem.mobilegamingstreamer.capture.CaptureSizePolicy.requiresSurfaceRebind(
                                    captureWidth, captureHeight, size.width, size.height)) {
                                // Same-orientation system-inset jitter: do NOT
                                // detach the VirtualDisplay, invalidate the live
                                // frame, or reset capture freshness. Clearing
                                // hasFrame here would trigger an unnecessary
                                // destructive recovery rebind and could fail the
                                // 4 s fresh-frame deadline against the old start
                                // timestamp. The attached producer stays live.
                                return
                            }
                            hasFrame = false
                            captureSequence = 0L
                            lastProducerTimestampNs = -1L
                            lastCaptureAcquiredAtMs = -1L
                            health.resizing()
                            captureCadence.reset()
                            resizeRecovery.resized()
                            if (!waitingForFresh) startedMs = android.os.SystemClock.elapsedRealtime()
                            waitingForFresh = true
                            val vd = checkNotNull(virtualDisplay)
                            // Free the old queue before attaching a replacement;
                            // old listener callbacks cannot identify this producer.
                            vd.setSurface(null)
                            replaceInputSurface(size.width, size.height)
                            vd.resize(size.width, size.height, app.resources.displayMetrics.densityDpi)
                            captureWidth = size.width; captureHeight = size.height
                            vd.setSurface(checkNotNull(inputSurface))
                            sizeSettler.reset(size.width, size.height, android.os.SystemClock.elapsedRealtime())
                        }
                    }
                    val fresh = notified
                    if (fresh) {
                        notified = false
                        val at = Probe.start()
                        input!!.updateTexImage(); input!!.getTransformMatrix(matrix)
                        if (health.acquired(input!!.timestamp, android.os.SystemClock.elapsedRealtime(),
                            readiness.isPostResizeArrival(arrivalCount))) {
                            captureCadence.acquired()
                            captureSequence++
                            lastProducerTimestampNs = input!!.timestamp
                            lastCaptureAcquiredAtMs = System.nanoTime() / 1_000_000L
                            hasFrame = true; waitingForFresh = false
                            resizeRecovery.acquired()
                            if (!reportedFirstFrame) {
                                reportedFirstFrame = true
                                onFreshCaptureFrame?.invoke()
                            }
                        }
                        Probe.record(Probe.Stage.CAPTURE_ACQUIRE, at, ptsNs = input!!.timestamp)
                    }
                    if (!hasFrame) {
                        val recovery = resizeRecovery.attempt(android.os.SystemClock.elapsedRealtime(), startedMs) {
                            val surface = inputSurface
                            val vd = virtualDisplay
                            if (!active || surface == null || !surface.isValid || vd == null) false
                            else {
                                vd.setSurface(null)
                                replaceInputSurface(captureWidth, captureHeight)
                                vd.setSurface(checkNotNull(inputSurface))
                                true
                            }
                        }
                        if (recovery != com.jubersaleem.mobilegamingstreamer.capture.CaptureResizeRecovery.Outcome.NOT_DUE)
                            android.util.Log.i("MGS-NativeScene", "Resize surface rebind $recovery; fresh frame not yet verified")
                    }
                    if (!hasFrame && android.os.SystemClock.elapsedRealtime() - startedMs >= 4_000L) {
                        fail(CaptureFailure.NO_FRESH_FRAME); return
                    }
                    if (health.tick(android.os.SystemClock.elapsedRealtime()) ==
                        com.jubersaleem.mobilegamingstreamer.capture.CaptureFrameHealth.State.STALLED) {
                        fail(CaptureFailure.TIMESTAMP_STALLED); return
                    }
                    val budgetAt = android.os.SystemClock.elapsedRealtime()
                    if (budgetAt >= nextBudgetMs) {
                        nextBudgetMs = budgetAt + 2_000
                        val captureOk = when (health.state) {
                            com.jubersaleem.mobilegamingstreamer.capture.CaptureFrameHealth.State.RUNNING -> true
                            com.jubersaleem.mobilegamingstreamer.capture.CaptureFrameHealth.State.STALLED,
                            com.jubersaleem.mobilegamingstreamer.capture.CaptureFrameHealth.State.STOPPED,
                            com.jubersaleem.mobilegamingstreamer.capture.CaptureFrameHealth.State.STOPPING -> false
                            else -> null
                        }
                        val encodedSnapshot = encodedOutputSnapshot?.invoke()
                        val encoded = encodedSnapshot?.frames ?: encodedFrameCount?.invoke()
                        val timestamp = encodedSnapshot?.let { videoTimestampEvidence.sample(budgetAt, it) }
                        val measured = workloadEvidence.sample(budgetAt, appliedFps,
                            com.jubersaleem.mobilegamingstreamer.capture.RuntimeWorkloadEvidence.Counts(
                                offeredFrames, submittedFrames, encoded ?: 0L, presented = submittedFrames),
                            captureOk == true && encoded != null, directToCodec = false)
                        val audio = audioEvidence?.invoke(budgetAt)
                        val captureAudio = audio?.capture
                        val combinedAudio = com.jubersaleem.mobilegamingstreamer.capture.combinedLocalAudio(captureAudio,
                            audio?.encoded ?: com.jubersaleem.mobilegamingstreamer.capture.AudioEncodedProgress.State.UNKNOWN)
                        val evaluation = asi.evaluateWorkload(budgetAt, listOf(
                            com.jubersaleem.mobilegamingstreamer.capture.AsiCoordinator.WorkloadSample(
                                "shared", fps, outWidth.toLong() * outHeight * fps, swapPressure || measured.pressured,
                                sharesNetworkEncoder = true, hasMailbox = false,
                                encodedCadence = encoded?.let { encodedCadence.sample(budgetAt, it) },
                                // Local cadence alone cannot prove which captured frame reached the shared socket.
                                recoveryEvidenceClear = measured.recoveryClear && timestamp?.recoveryClear == true &&
                                    com.jubersaleem.mobilegamingstreamer.capture.SharedMediaEvidence.recoveryClear(
                                        destinationMediaReady?.invoke(budgetAt) == true),
                                localEvidence = if (timestamp?.recoveryClear == true) measured.state else com.jubersaleem.mobilegamingstreamer.capture.RuntimeWorkloadEvidence.State.UNKNOWN,
                                appliedFps = appliedFps, sceneRevision = ReferenceScenes.programmeRevision,
                                captureWidth = captureWidth, captureHeight = captureHeight,
                                previewAttached = com.jubersaleem.mobilegamingstreamer.capture.NativeScenePreviewRegistry.isAttached(),
                                indications = measured.indications, videoTimestamp = timestamp,
                                captureCadence = captureCadence.sample(budgetAt))), captureOk, combinedAudio,
                            com.jubersaleem.mobilegamingstreamer.capture.AsiCoordinator.AudioLegs(budgetAt, captureAudio,
                                audio?.encoded ?: com.jubersaleem.mobilegamingstreamer.capture.AudioEncodedProgress.State.UNKNOWN))
                        val priorClockSnapshot = clock.snapshot()
                        val priorAppliedFps = appliedFps
                        asi.executeWorkload(evaluation, { android.os.SystemClock.elapsedRealtime() }, validate = {
                            val checkedAt = android.os.SystemClock.elapsedRealtime()
                            val increasing = (evaluation.plan.groups["shared"]?.commandedFps ?: appliedFps) > appliedFps
                            active && session === this@Session && hasFrame &&
                                health.state == com.jubersaleem.mobilegamingstreamer.capture.CaptureFrameHealth.State.RUNNING &&
                                (!increasing || com.jubersaleem.mobilegamingstreamer.capture.SharedMediaEvidence.recoveryClear(
                                    destinationMediaReady?.invoke(checkedAt) == true))
                        }, rollback = {
                            try {
                                clock.restore(priorClockSnapshot)
                                appliedFps = priorAppliedFps
                                clock.snapshot() == priorClockSnapshot
                            } catch (_: Throwable) {
                                false
                            }
                        }) { accepted ->
                            val acceptedPlan = accepted.plan
                            val commanded = acceptedPlan.groups.getValue("shared")
                            // Coherence with the classic encoded actuator: the Smart Auto
                            // advisory cap is also applied to the source submission clock,
                            // so GL does not render frames that VideoEncoder.fpsLimiter
                            // will drop after T04 publishes the same effective cap.
                            val effectiveCap = com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor
                                .effectiveEncodedCap(commanded.commandedFps)
                            val effectivePlan = commanded.copy(
                                recommendedFps = minOf(commanded.recommendedFps, effectiveCap),
                                commandedFps = effectiveCap)
                            val plan = acceptedPlan.copy(
                                groups = acceptedPlan.groups + ("shared" to effectivePlan))
                            appliedFps = com.jubersaleem.mobilegamingstreamer.capture.OutputPacingActuation.apply(
                                clock, plan.groups.getValue("shared"))
                            com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.publishCaptureHealth(health.state)
                            com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.publishEncodedCaps(plan.sessionId, listOf(appliedFps))
                            com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.publishOutputs(mapOf(
                                "shared" to (accepted.explanations.getValue("shared") + "; capture=" + health.state + "; " + measured.detail + "; audio input=" + (captureAudio ?: "UNKNOWN") + "; AAC=" + (audio?.encoded ?: "UNKNOWN"))))
                            swapPressure = false
                        }
                    }
                    val now = com.pedro.common.TimeUtils.getCurrentTimeNano()
                    val sceneId = profile?.sceneId.orEmpty()
                    val scene = ReferenceScenes.programme(sceneId)
                    // hasTransition() is the volatile-read gate: the frame path must
                    // never pay a synchronized map lookup + timeline frame allocation
                    // when no transition is in flight. transition() itself still runs
                    // on every frame where one is, so the chokes (and their cleanup)
                    // are untouched.
                    val transition = if (ReferenceScenes.hasTransition(sceneId)) ReferenceScenes.transition(sceneId) else null
                    // IMAGE remains conservative until every animated-image decode has
                    // a generation notification; no animation/widget feature is disabled.
                    val revision = ReferenceScenes.programmeRevision
                    if (continuousScene !== scene || continuousRevision != revision) {
                        continuousScene = scene
                        continuousRevision = revision
                        continuousSceneKnown = scene.sources.any { layer ->
                            layer.visible && when (layer.kind) {
                                com.arcstream.studio.ui.model.SceneSourceKind.CAMERA,
                                com.arcstream.studio.ui.model.SceneSourceKind.VIDEO,
                                com.arcstream.studio.ui.model.SceneSourceKind.IMAGE,
                                com.arcstream.studio.ui.model.SceneSourceKind.TIMER,
                                com.arcstream.studio.ui.model.SceneSourceKind.CHAT,
                                com.arcstream.studio.ui.model.SceneSourceKind.ALERT -> true
                                else -> false
                            }
                        }
                    }
                    // A live transition is always continuous; the cache covers only
                    // the static scene-source walk, never the transition state.
                    val continuous = transition != null || continuousSceneKnown
                    if (hasFrame && clock.take(now, fresh || continuous)) {
                        offeredFrames++
                        val at = Probe.start()
                        renderer.draw("shared", outWidth, outHeight, scene,
                            transition, texture, matrix, captureWidth, captureHeight)
                        Probe.record(Probe.Stage.SCENE_DRAW, at)
                        lastPts = SessionMediaClock.videoPresentationNs(clock.lastPresentedDueNs(), epoch, lastPts)
                        val sampled = renderer.sampledScreen
                        val offeredLineage = videoLineage?.offerSceneFrame(
                            captureGeneration,
                            lastPts,
                            sampled,
                            if (sampled) captureSequence else 0L,
                            if (sampled) lastProducerTimestampNs else -1L,
                            if (sampled) lastCaptureAcquiredAtMs else -1L
                        ) == true
                        check(EGLExt.eglPresentationTimeANDROID(display, output, lastPts))
                        val swapAt = Probe.start()
                        val presentAt = System.nanoTime()
                        val swapped = EGL14.eglSwapBuffers(display, output)
                        if (!swapped) {
                            if (offeredLineage) videoLineage?.cancelSceneFrame(captureGeneration, lastPts)
                            check(false)
                        }
                        if (offeredLineage) videoLineage?.onScenePresented(captureGeneration, lastPts)
                        submittedFrames++
                        swapPressure = swapPressure || System.nanoTime() - presentAt > 1_000_000_000L / fps
                        Probe.record(Probe.Stage.EGL_PRESENT, swapAt, ptsNs = lastPts)
                        preview.draw(texture, matrix, captureWidth, captureHeight)
                    }
                    if (active) scheduleTick(if (hasFrame)
                        clock.nextWakeDelayMs(com.pedro.common.TimeUtils.getCurrentTimeNano(), continuous)
                        else 50L)
                } catch (_: Throwable) { fail(CaptureFailure.PRODUCER_OR_RENDER_FAILURE) }
            }
        }
        fun fail(reason: CaptureFailure) {
            if (active) {
                active = false
                videoLineage?.invalidateCaptureOwner(this@ReferenceSceneSource)
                Probe.record(Probe.Stage.STAGE_ERROR)
                onCaptureError(reason)
            }
        }
        fun cleanup() {
            val steps = com.jubersaleem.mobilegamingstreamer.capture.CleanupSteps()
            try {
                videoLineage?.invalidateCaptureOwner(this@ReferenceSceneSource)
                if (callbackRegistered) steps.attempt { projection.unregisterCallback(callback) }
                virtualDisplay?.let { vd -> steps.attempt { vd.release(); Probe.resource(Probe.Resource.VIRTUAL_DISPLAY, -1) } }
                steps.attempt { input?.setOnFrameAvailableListener(null) }
                steps.attempt { inputSurface?.release() }; steps.attempt { input?.release() }
                steps.attempt { preview.release() }
                steps.attempt { renderer.release() }
                if (texture != 0) steps.attempt { GLES20.glDeleteTextures(1, intArrayOf(texture), 0) }
                steps.attempt { EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT) }
                if (output != EGL14.EGL_NO_SURFACE) steps.attempt { EGL14.eglDestroySurface(display, output) }
                if (context != EGL14.EGL_NO_CONTEXT) steps.attempt { EGL14.eglDestroyContext(display, context) }
                steps.attempt { outputSurface?.release() }
                if (display != EGL14.EGL_NO_DISPLAY) steps.attempt { EGL14.eglTerminate(display) }
                steps.attempt { EGL14.eglReleaseThread() }
                steps.finish(); completion.complete(Unit)
            } catch (error: Throwable) { completion.completeExceptionally(error) }
            finally { if (counted) Probe.resource(Probe.Resource.SHARED_RENDER_WORKER, -1); thread.quitSafely() }
        }
    }
    fun onDisplaySizeChanged(width: Int, height: Int) {
        val current = session ?: return
        current.handler.post {
            if (current.active) { current.sizes.offer(width, height); current.scheduleTick(0) }
        }
    }
    @Synchronized override fun stop() {
        videoLineage?.invalidateCaptureOwner(this)
        val previous = session ?: return
        session = null; previous.active = false
        previous.handler.removeCallbacks(previous.tick)
        shutdown = previous.completion
        if (Looper.myLooper() == previous.thread.looper) previous.cleanup()
        else if (!previous.handler.post { previous.cleanup() })
            previous.completion.completeExceptionally(IllegalStateException("GPU source owner unavailable"))
    }
    override fun release() { stop() }
    override fun isRunning() = session?.active == true
    override fun getOrientationConfig() = OrientationConfig(0, height >= width, OrientationForced.NONE)
}
