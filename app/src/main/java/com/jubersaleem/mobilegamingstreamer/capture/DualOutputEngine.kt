package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe as Probe

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.util.Log
import android.view.Surface
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.pedro.encoder.Frame
import com.pedro.encoder.audio.AudioEncoder
import com.pedro.encoder.audio.GetAudioData
import com.pedro.encoder.input.audio.GetMicrophoneData
import com.pedro.encoder.input.sources.audio.AudioSource
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Phase 2 (Android layer): the shared-capture, independent-output engine.
 *
 * ## The architecture, in one paragraph
 *
 * There is still exactly ONE `MediaProjection` and ONE `VirtualDisplay`
 * (Android 14+ forbids a second on the same projection). That display
 * renders into a single `SurfaceTexture` backed by one shared EGL
 * context. Every frame, this engine draws that one texture into each
 * pipeline's encoder surface with that pipeline's OWN transform — a UV
 * crop plus a viewport — then presents it with one shared timestamp and
 * swaps. Each pipeline therefore receives a genuinely different image
 * (2560×1440 landscape vs 1080×1920 portrait) from the same capture,
 * encoded by its own `MediaCodec` and sent over its own `RtmpClient`.
 *
 * Both routes capture directly to OES. With referenceContext set, the destination
 * renderer applies the reference Scene plans directly with GPU texture quads.
 * No screen ImageReader/Bitmap or HWUI composition queue exists in either route.
 *
 * ## What is verified where
 * - the DECISION to use this engine, and what it may do, is
 *   [DualOutputPlan] (pure, unit tested);
 * - the independence/failure rules are [PipelineLifecycle] (pure, unit
 *   tested);
 * - the geometry is [OutputTransform] (pure, unit tested);
 * - this file is the thin Android glue. It is NOT verifiable without a
 *   device, and it is deliberately not claimed to be.
 */
internal class DualOutputEngine(
    private val inputs: List<PipelineInput>,
    @Volatile private var audioSource: AudioSource?,
    private val audioBitrate: Int,
    private val audioSampleRate: Int,
    private val audioStereo: Boolean = true,
    /**
     * The ONE capture session for this broadcast.
     *
     * This engine creates the single VirtualDisplay that feeds it, and
     * only after that display exists may the service start RootEncoder.
     * On API 34+ calling createVirtualDisplay twice on one projection
     * throws SecurityException, so a session runs exactly one of the two
     * paths -- never both.
     */
    @Volatile private var mediaProjection: android.media.projection.MediaProjection? = null,
    private val densityDpi: Int = 320,
    private val referenceContext: android.content.Context? = null,
    private val callbacks: Callbacks
) {
    /**
     * INTEGRATION STATUS.
     *
     * This engine is the independent-output path. GO LIVE reaches it whenever
     * the selected destinations want different outputs (see
     * DestinationRouting). It is the ONLY capture owner for such a session:
     * it creates the single VirtualDisplay, and RootEncoder's ScreenSource is
     * not started. Startup is all-or-nothing: every selected output must get
     * its encoder, or the session does not start. After startup, one output
     * failing stays isolated to that output.
     *
     * Still unverified on hardware. Do not describe independent output as
     * working until a device shows each resolution and frame rate arriving at
     * its own server.
     */
    /**
     * One pipeline's inputs: its own output profile (→ its own encoder
     * geometry) and where to publish it.
     */
    data class PipelineInput(
        val id: String,
        val label: String,
        val profile: DestinationProfile,
        val url: String,
        /** This output's own requested I-frame interval (workspace setting). */
        val iframeSeconds: Int = EncoderConfig.DEFAULT_IFRAME_SECONDS
    )

    interface Callbacks {
        /**
         * A pipeline reached LIVE: its transport connected AND media has been
         * sent. Never fired for a bare connection.
         */
        fun onCaptureEvent(detail: String) {}
        fun onCaptureInterrupted(projection: Any?, reason: String) {}
        fun onCaptureFrame(projection: Any) {}

        fun onVideoFormat(id: String, encoderGeneration: Long, width: Int, height: Int, error: String?) {}

        fun onPipelineLive(id: String)

        /** A pipeline failed on its own. The sibling must keep going. */
        fun onPipelineFailed(id: String, reason: FailureReason)

        /**
         * A pipeline lost its transport and is retrying on its own. [attempt] is
         * the 1-based attempt about to begin, inside the bounded budget. The
         * session continues, and the sibling is untouched.
         */
        fun onPipelineReconnecting(id: String, attempt: Int, reason: FailureReason)

        /** Frames per second the renderer is actually achieving. */
        fun onRenderFps(fps: Double)

        /** Measured transport bitrate, never inferred from the requested target. */
        fun onPipelineBitrate(id: String, bps: Long) {}

        /** All pipelines have ended; the session may tear down. */
        fun onAllPipelinesEnded()
    }

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    /** Chosen once in [initEgl]; used only while a context exists. */
    private lateinit var eglConfig: EGLConfig
    private var sharedTextureId = 0
    private var surfaceTexture: SurfaceTexture? = null
    private val captureConsumerFence = CaptureConsumerFence<SurfaceTexture>()
    private var captureSurface: Surface? = null

    private val renderer = OutputGlProgram()
    private val sceneRenderer = DirectSceneGlRenderer()
    private val nativePreview = NativeScenePreview()
    private var captureEvents: android.os.HandlerThread? = null
    /** Render-thread only: refreshed for each latched producer buffer. */
    private val producerTextureTransform = FloatArray(16)
    private val running = AtomicBoolean(false)

    /** One-shot: teardown runs exactly once even if start and the service both release. */
    private val released = AtomicBoolean(false)

    /**
     * Part 4 concurrency reservation: exactly one session start holds this through
     * the whole start attempt (admission, EGL, render thread, bring-up). A second
     * concurrent start() cannot allocate encoders/EGL for this session and returns
     * honestly false instead of pretending to be ready.
     */
    private val startGate = SessionStartGate()
    @Volatile private var lastStartAdmissionReason: String = ""
    /**
     * Per-pipeline last measured window (atMs, windowMs) from the ASI sweep — the
     * only measurement timestamps the engine honestly knows for workload publication.
     * Bounded by the (fixed) input list; no per-frame allocation.
     */
    private val lastMeasuredWindow = java.util.concurrent.ConcurrentHashMap<String, LongArray>()
    private val releaseCompletion = ResourceCompletion()
    private val retiredReleases = ConcurrentHashMap<String, java.util.concurrent.CompletableFuture<Unit>>()
    /** Bounded, shared lifecycle for detached generations — admission is reserved
     *  before any active generation is detached; nothing waits on the render owner. */
    private val retirementCoordinator = RetirementCoordinator()

    /**
     * Why the last start() refused, naming each destination and its cause.
     * Empty when start() succeeded or refused for a reason not tied to one output.
     */
    @Volatile
    private var refusal: String = ""
    private val encodeGroups = EncoderGroupPlan.groups(inputs.map { EncoderGroupPlan.Member(it.id, it.profile, it.iframeSeconds) })
    private fun groupFor(id: String) = encodeGroups.first { group -> group.any { it.id == id } }
    private fun groupAlive(id: String) = groupFor(id).any { state.byId(it.id)?.state?.isTerminal == false }
    /** Per-group orientation: a shared-encoder leader's own profile decides its
     * capability evidence and recovery candidate, not the first input's. */
    private fun portraitFor(groupId: String): Boolean =
        inputs.firstOrNull { it.id == groupId }?.profile?.orientation ==
            com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation.PORTRAIT
    private val retiredDestinations = HashSet<String>()
    private val asi = ThermalWorkloadMonitor.asi
    private var nextThermalSampleMs = 0L
    private val previousBackpressure = HashMap<String, Long>()
    private val encoderOutputEvidence = HashMap<String, EncoderOutputEvidence>()
    private val videoTimestampEvidence = HashMap<String, VideoTimestampEvidence>()
    private val audioProgress = AudioEncodedProgress()
    private val audioSocketLineage = SharedCodecSocketLineage(asi.sessionId, media = SharedCodecSocketLineage.Media.AUDIO)
    // Preserve the original requirement even if a replacement input fails.
    val audioRequired = audioSource != null
    private val audioEvidenceFence = SharedAudioEvidence<AudioSource>()
    fun audioEvidence(): AudioDeliveryHealth.Evidence? =
        if (running.get() && !released.get()) audioEvidenceFence.snapshot() else null

    private fun bindAudioEvidence(source: AudioSource) {
        // Invalidate before resetting the codec window: an old in-flight
        // capture sample cannot consume the replacement's codec baseline.
        audioEvidenceFence.invalidate()
        audioProgress.resetObservation()
        audioEvidenceFence.bind(this, source)
    }
    // Render-thread counters: demand, accepted mailbox handoffs, and applied pacing.
    private val workloadOffers = HashMap<String, Long>()
    private val workloadSubmissions = HashMap<String, Long>()
    private val workloadTargets = HashMap<String, Int>()
    private val workloadEvidence = HashMap<String, RuntimeWorkloadEvidence>()
    private val activeOutputClocks = ConcurrentHashMap<String, OutputFrameClock>()
    @Volatile private var lastRenderFps: Double = 0.0
    @Volatile private var previewSkippedForBroadcast = 0L

    /** Explicit ADB-dumps-only snapshot. Source-level counters, never receiver proof. */
    @Synchronized fun continuityDiagnostics(): String {
        val snapshot = synchronized(frameLock) {
            pipelines.map { pipeline ->
                val clock = activeOutputClocks[pipeline.id]?.snapshot()
                val c = clock?.periodNs?.let { "periodNs=$it,slackNs=${clock.slackNs},pending=${clock.pendingFrame}" } ?: "clock=NONE"
                "${pipeline.id}:currentFps=${pipeline.output.currentFps()},$c," +
                    "mailbox=${pipeline.presentation.mailbox.pacingLimit()}," +
                    "backpressured=${pipeline.presentation.mailbox.backpressured}," +
                    "backlogDropped=${pipeline.output.droppedVideoFrames}," +
                    "keyframeGapUs=${pipeline.output.keyframeGapUs}," +
                    "awaitingKeyframe=${pipeline.output.awaitingKeyframeNow}," +
                    "keyframeWithheldMs=${pipeline.output.keyframeWithheldMs(android.os.SystemClock.elapsedRealtime())}," +
                    "keyframeRequestError=${pipeline.output.keyframeRequestError}"
            }
        }
        return "renderFps=${"%.1f".format(java.util.Locale.US, lastRenderFps)}," +
            "displayMaxPreviewFps=${ThermalWorkloadMonitor.displayMaxPreviewFps}," +
            "previewFps=${ThermalWorkloadMonitor.previewFps}," +
            "previewSkippedForBroadcast=$previewSkippedForBroadcast," +
            "outputs=[${snapshot.joinToString("; ")}]"
    }
    private fun activeGroupProfile(groupId: String): DestinationProfile =
        synchronized(frameLock) { pipelines.firstOrNull { it.id == groupId }?.profile }
            ?: inputs.first { it.id == groupId }.profile
    /** Retained per-group health windows (fresh, generation-checked) from the last sweep —
     * bounded (one per group leader) and read-only on the heartbeat thread. */
    private val currentHealthWindows = java.util.concurrent.ConcurrentHashMap<String, GroupHealthWindow>()
    /** Per-group backpressure flag captured at sweep time (leader pipeline mailbox pressure). */
    private val currentGroupBackpressured = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    @Volatile private var lastAudioState: AudioEncodedProgress.State? = null
    @Volatile private var lastAudioStateAtMs: Long = -1L
    /** Real shared AAC encoder lifecycle; independent of MediaProjection consent. */
    @Volatile private var audioEncoderActive = false
    private fun currentAudioState(): Pair<AudioEncodedProgress.State?, Long?> =
        lastAudioState to (if (lastAudioStateAtMs >= 0L) lastAudioStateAtMs else null)
    fun diagnosticAudioLifecycle(): Triple<Boolean, AudioEncodedProgress.State?, Long?> =
        Triple(audioEncoderActive && running.get() && !released.get(), lastAudioState, lastAudioStateAtMs)

    private fun adaptSpeculativeWork(outputClocks: MutableMap<String, OutputFrameClock>, captureCadence: CaptureCadenceTracker) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now < nextThermalSampleMs) return
        nextThermalSampleMs = now + 2_000
        // Keep a group's hysteresis through socket reconnects. Only actual codec
        // retirement removes the group, not a temporary lack of connected members.
        val active = synchronized(frameLock) { pipelines.toList() }
        val captureWindow = captureCadence.sample(now)
        val captureOk = when (captureHealthName) { "RUNNING" -> true; "STALLED", "STOPPED", "STOPPING" -> false; else -> null }
        val activeIds = active.map { it.id }.toSet()
        encoderOutputEvidence.keys.retainAll(activeIds)
        videoTimestampEvidence.keys.retainAll(activeIds)
        workloadEvidence.keys.retainAll(activeIds)
        workloadOffers.keys.retainAll(activeIds)
        workloadSubmissions.keys.retainAll(activeIds)
        workloadTargets.keys.retainAll(activeIds)
        val previewAttached = NativeScenePreviewRegistry.isAttached()
        val workloadDetails = mutableMapOf<String, String>()
        val observedBackpressure = mutableMapOf<String, Long>()
        val healthWindows = HashMap<String, GroupHealthWindow>()
        val samples = active.map { pipeline ->
            val count = pipeline.presentation.mailbox.backpressured
            observedBackpressure[pipeline.id] = count
            val previous = previousBackpressure[pipeline.id] ?: count
            val producing = groupFor(pipeline.id).any { member ->
                val lifecycle = state.byId(member.id)
                lifecycle != null && lifecycle.state.isActive && lifecycle.state != PipelineState.RECONNECTING
            }
            val currentW = pipeline.output.currentWidth()
            val currentH = pipeline.output.currentHeight()
            val currentFps = pipeline.output.currentFps()
            val workload = if (producing) currentW.toLong() * currentH * currentFps else 0L
            val initialProfile = inputs.firstOrNull { it.id == pipeline.id }?.profile ?: pipeline.profile
            val (reqW, reqH) = initialProfile.dimensions()
            val reqFps = com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules.snapFps(initialProfile.fps)
            val requestedPixelsPerSecond = if (producing) reqW.toLong() * reqH * reqFps else 0L
            val sampleGeneration = pipeline.output.currentEncoderGeneration()
            val snapshot = pipeline.output.encodedOutputSnapshot()
            val generationStable = sampleGeneration == pipeline.output.currentEncoderGeneration()
            val timestamp = videoTimestampEvidence.getOrPut(pipeline.id) { VideoTimestampEvidence() }.sample(now, snapshot)
            val window = if (generationStable) encoderOutputEvidence.getOrPut(pipeline.id) { EncoderOutputEvidence() }
                .sample(now, snapshot, sampleGeneration) else null
            if (window != null) {
                lastMeasuredWindow[pipeline.id] = longArrayOf(now, window.endMs - window.startMs)
                asi.observeEncodedOutput(pipeline.id, window)
            }
            // Phase 07: feed every codec GROUP (leader pipeline only) one bounded,
            // generation-stable health window. This is the one place per sweep that
            // samples real production evidence; no per-frame codec queries anywhere.
            val groupLeader = groupFor(pipeline.id).first().id
            if (groupLeader == pipeline.id && window != null) {
                currentHealthWindows[groupLeader] = GroupHealthWindow(
                    groupId = groupLeader,
                    configKey = DeviceCapabilityQualification.configKey(currentW, currentH, currentFps),
                    targetFps = currentFps,
                    codecGeneration = sampleGeneration,
                    windowMs = window.endMs - window.startMs,
                    frames = window.frames,
                    measuredAtMs = window.endMs
                )
                currentGroupBackpressured[groupLeader] = count > 0
                healthWindows[groupLeader] = currentHealthWindows[groupLeader]!!
            } else if (groupLeader == pipeline.id) {
                currentHealthWindows.remove(groupLeader)
                currentGroupBackpressured.remove(groupLeader)
            }
            val measured = workloadEvidence.getOrPut(pipeline.id) { RuntimeWorkloadEvidence() }.sample(
                now, workloadTargets[pipeline.id] ?: currentFps,
                RuntimeWorkloadEvidence.Counts(workloadOffers[pipeline.id] ?: 0L,
                    workloadSubmissions[pipeline.id] ?: 0L, snapshot.frames, pipeline.presentation.presentedFrames()),
                producing && captureOk == true)
            // The render owner observes a codec group, not a single socket.
            // Its recovery/learning evidence must include every current
            // dependent destination's paired capture, AAC and socket evidence.
            val mediaReady = groupMediaReady(pipeline.id)
            workloadDetails[pipeline.id] = measured.detail + if (mediaReady) "; all current destinations have local media evidence"
                else "; current destination media evidence unavailable"
            AsiCoordinator.WorkloadSample(pipeline.id, currentFps, workload,
                producing && (count > previous || measured.pressured), recoveryEvidenceClear = measured.recoveryClear && timestamp.recoveryClear && mediaReady,
                localEvidence = if (timestamp.recoveryClear && mediaReady) measured.state else RuntimeWorkloadEvidence.State.UNKNOWN, appliedFps = workloadTargets[pipeline.id] ?: currentFps,
                sceneRevision = com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.programmeRevision,
                captureWidth = sourceWidth, captureHeight = sourceHeight, previewAttached = previewAttached,
                indications = measured.indications,
                encodedCadence = window?.let { EncoderCadenceTracker.Observation(it.endMs,
                    it.endMs - it.startMs, it.frames, it.fps, it.encoderGeneration) }, videoTimestamp = timestamp, captureCadence = captureWindow,
                requestedPixelsPerSecond = requestedPixelsPerSecond)
        }
        val audio = audioEvidenceFence.sample(this, now,
            capture = { source -> audioInputProgress(source, now) },
            encoded = { audioProgress.sample(now, audioSampleRate).state })
        val captureAudio = audio?.capture
        val encodedAudio = audio?.encoded ?: AudioEncodedProgress.State.UNKNOWN
        val combinedAudio = combinedLocalAudio(captureAudio, encodedAudio)
        lastAudioState = combinedAudio
        lastAudioStateAtMs = now
        val evaluation = asi.evaluateWorkload(now, samples, captureOk, combinedAudio,
            AsiCoordinator.AudioLegs(now, captureAudio, encodedAudio))
        // Part 4: the ASI explains against the REAL aggregate workload, never the configured
        // profile alone. Bounded: this is the same per-sweep data the ASI already uses, summed
        // over encodeGroups — no extra locks, no workloadSummary() re-derivation on the render thread.
        val aggregateConfiguredPixels = encodeGroups.sumOf { group ->
            val rep = group.first().profile
            val (w, h) = rep.dimensions()
            (w.toLong() * h) * com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules.snapFps(rep.fps)
        }
        val aggregateUpload = inputs.sumOf { input ->
            ActiveWorkloadSummary.UploadDemand.forDestination(input.profile).totalKbps
        }
        val aggregateLine = "${encodeGroups.size} group(s), configured=${aggregateConfiguredPixels} px/s, uplink=${aggregateUpload} kbps"
        val explanations = evaluation.explanations.flatMap { (id, explanation) ->
            groupFor(id).map { member -> member.id to (explanation + "; " + workloadDetails.getValue(id) +
                "; aggregate (" + aggregateLine + "); audio input=" + (captureAudio ?: "UNKNOWN") + "; AAC=" + encodedAudio) }
        }.toMap()
        var pacingSnapshot: OutputPacingActuation.Snapshot? = null
        asi.executeWorkload(evaluation, { android.os.SystemClock.elapsedRealtime() }, validate = { accepted ->
            active.all { pipeline ->
                val budget = accepted.plan.groups[pipeline.id]
                val oldLimit = pipeline.presentation.mailbox.pacingLimit()
                val oldPeriod = outputClocks[pipeline.id]?.snapshot()?.periodNs
                    ?: OutputFramePacing.periodNsFor(pipeline.output.currentFps())
                budget != null && oldLimit != null && outputs[pipeline.id] === pipeline.output &&
                    ((OutputFramePacing.periodNsFor(budget.commandedFps) >= oldPeriod && budget.commandedSlots <= oldLimit) ||
                        groupMediaReady(pipeline.id))
            }
        }, rollback = {
            val snap = pacingSnapshot ?: return@executeWorkload false
            snap.rollback().also { restored -> if (restored) workloadTargets.putAll(snap.priorFps) }
        }) { accepted ->
            val budgets = accepted.plan.groups.mapValues { (_, budget) ->
                // Smart Auto's session-wide thermal advisory (RuntimeAdaptationCoordinator /
                // ThermalAdaptivePolicy) must bite dual-output render cadence too, just as
                // ThermalWorkloadMonitor.effectiveEncodedCap already does on the classic
                // shared-encoder path. This is a clamp only; it never raises an ASI cap.
                val effective = ThermalWorkloadMonitor.effectiveEncodedCap(budget.commandedFps)
                budget.copy(recommendedFps = minOf(budget.recommendedFps, effective),
                    commandedFps = effective)
            }
            val changes = active.map { pipeline -> OutputPacingActuation.Change(pipeline.id,
                outputClocks.get(pipeline.id) ?: OutputFrameClock(pipeline.output.currentFps()).also { outputClocks[pipeline.id] = it },
                budgets.getValue(pipeline.id), pipeline.presentation.mailbox) }
            pacingSnapshot = OutputPacingActuation.snapshot(changes)
            val submitted = OutputPacingActuation.applyBatch(changes)
            workloadTargets.putAll(submitted)
            // Truthful evidence boundary: [commandedFps] is the applied presentation
            // pacing cap, NOT a measured encoded FPS or a codec readback. The live
            // MediaFormat KEY_FRAME_RATE stays at requested profile FPS; actual
            // encoded output rate is observed separately via OutputPipeline.measuredFps()
            // (MediaCodec output-buffer count per generation) and exposed as UNKNOWN
            // until that measurement exists. Never report a requested or paced rate
            // as measured encoded FPS, and never claim receiver-side playback FPS.
            ThermalWorkloadMonitor.publishEncodedCaps(accepted.plan.sessionId, active.map { budgets.getValue(it.id).commandedFps })
            ThermalWorkloadMonitor.publishOutputs(explanations)
            previousBackpressure.keys.retainAll(observedBackpressure.keys)
            previousBackpressure.putAll(observedBackpressure)
        }
        sweepEncoderHealth(now, healthWindows)
        observeMediaGraphTransactions(now)
        val gate = qualityStepGate
        for (pipeline in active) {
            // FPS step-down is a GROUP action: only the encoder leader runs it. An
            // isolated slow destination must never lower a shared encoder — the
            // leader's own ASI eligibility (sustained degradation of the shared
            // codec owner) drives it, never a non-leader member's evidence.
            val leaderId = groupFor(pipeline.id).first().id
            if (pipeline.id != leaderId) continue
            // A pending Phase 07 recovery owns this group: do not start a second
            // step-down transaction over it; the recovery plan owns the group.
            if (recoveryControllers[leaderId]?.isPending() == true) continue
            // An uncertain rollback blocks a competing step.
            if (mediaGraphTransactions.hasUncertainRollback(leaderId)) continue
            // One gate, one in flight — already owned by a live submission.
            if (gate?.isInFlight() == true) continue
            if (asi.isProfileStepDownEligible(pipeline.id, now)) {
                val currentProfile = synchronized(frameLock) { pipeline.profile }
                val activeFps = pipeline.output.currentFps()
                // Ladder-derived candidate from the active profile. No blind 30, no
                // thermal-cap substitution: the honest lower rungs (same resolution
                // FPS step-down, else next-lower quality at 30 fps) or null.
                val candidate = FpsStepDownCandidateDerivation.derive(
                    activeQuality = currentProfile.quality,
                    activeFps = activeFps,
                    explicitBitrateKbps = currentProfile.effectiveVideoBitrateKbps(),
                    // No device-verification at decision time; honestly unverified.
                    supported = { _, _ -> null }
                )
                if (candidate != null && gate != null) {
                    val liveOutput = outputs[leaderId]
                    // Fence the transaction to session/group/encoder generation/config key/tx ID.
                    val fence = QualityStepGate.Fence(
                        sessionId = asi.sessionId,
                        groupId = leaderId,
                        encoderGeneration = liveOutput?.currentEncoderGeneration() ?: -1L,
                        configKey = liveOutput?.currentEncoderConfigKey()
                    )
                    when (val outcome = gate.begin(null, candidate, RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, now, fence)) {
                        is QualityStepGate.BeginOutcome.Started -> {
                            val candidateProfile = currentProfile.copy(
                                quality = candidate.quality,
                                fps = candidate.fps,
                                videoBitrateKbps = candidate.videoBitrateKbps
                            )
                            val record = executeVideoProfileTransaction(pipeline.id, candidateProfile, now)
                            // Gate advances exactly once per terminal record. A sync terminal
                            // record advances immediately; a non-terminal record keeps the gate
                            // in-flight — submission is never claimed as applied.
                            gate.onSubmission(record, now, fence)
                        }
                        is QualityStepGate.BeginOutcome.Refused -> {
                            Log.i(TAG, sanitizeDiagnosticText("[$leaderId] quality step-down refused: ${outcome.reason}"))
                        }
                    }
                }
            }
        }
    }
    /**
     * One bounded recovery decision per sweep (every 2 s in the render owner).
     *
     * Feeds one real encoded-output window into the per-group bounded monitor and the
     * evidence ledger, drains per-group bounded event counters, and — ONLY if the bounded
     * monitor demands a replacement and the honest selection tier is verified — runs the
     * SAME transactional switch-over path the workload/step-down logic uses. Everything
     * is synchronous with respect to the render owner; nothing blocks it. The group is
     * owned by the submitted replacement until it returns a terminal record, and the
     * bounded attempt is recorded on exactly one terminal record per submitted plan.
     */
    private fun sweepEncoderHealth(nowMs: Long, windows: Map<String, GroupHealthWindow>) {
        if (windows.isEmpty() || released.get() || !running.get()) return
        val cache = producerEvidenceCache()
        for ((leaderId, ctx) in windows) {
            val controller = recoveryControllers[leaderId] ?: continue
            // Mixed landscape+portrait sessions must read capability evidence
            // for THIS group's orientation, never the first input's.
            val evidence = cache.evidence(portraitFor(leaderId))
            if (controller.isPending()) continue
            val counters = recoveryCountersFor(leaderId)
            val taken = counters.take()
            controller.noteWindow(
                nowMs, ctx.configKey, ctx.targetFps, ctx.windowMs, ctx.frames,
                if (captureHealthName == "STALLED") 1 else 0,
                taken.initFailures, taken.drainErrors, taken.formatChanges, ctx.codecGeneration
            )
            val currentProfile = synchronized(frameLock) {
                pipelines.firstOrNull { it.id == leaderId }?.profile
            } ?: inputs.firstOrNull { it.id == leaderId }?.profile ?: continue
            val liveOutput = outputs[leaderId]
            val selectedEncoder = liveOutput?.currentEncoderName()?.takeIf { it.isNotBlank() }
                ?: currentProfile.encoderName
            val decision = controller.evaluate(
                nowMs, currentProfile.quality, currentProfile.fps, evidence,
                encoderName = selectedEncoder,
                iframeSeconds = liveOutput?.iframeSeconds ?: EncoderConfig.DEFAULT_IFRAME_SECONDS
            )
            if (decision == null || decision.plan == null) {
                val reason = controller.lastRefusal
                if (reason != null && recoveryLoggedRefusals.add(reason)) {
                    Log.i(TAG, sanitizeDiagnosticText("[$leaderId] recovery not attempted: $reason"))
                }
                continue
            }
            val plan = decision.plan
            val requestedProfile = currentProfile.copy(
                quality = plan.targetQuality,
                fps = plan.targetFps,
                videoBitrateKbps = 0
            )
            // A rollback already in flight owns the group; the recovery plan must
            // not be submitted over it. It is refused here at the decision point,
            // never consumed from the bounded-attempt budget.
            if (mediaGraphTransactions.hasUncertainRollback(leaderId)) continue
            val gen = outputs[leaderId]?.currentEncoderGeneration() ?: continue
            // Fence the plan to the codec generation observed at decision time: the plan
            // cannot run against a generation that moved on. The pending fence keeps the
            // group owned by this in-flight replacement; reconcilePendingTransactions
            // above clears it exactly once the terminal record resolves.
            controller.markPending(requestedProfile, gen, plan.attempt)
            val record = executeVideoProfileTransaction(leaderId, requestedProfile, nowMs)
            if (record.isTerminal) {
                // Synchronously terminal: the plan never reached downstream verification.
                // Clear the fence right away; never consume a bounded attempt for a
                // plan that never prepared (validation rejection / superseded / expired).
                val liveGen = outputs[leaderId]?.currentEncoderGeneration() ?: -1L
                val stale = controller.isPendingGenerationStale(liveGen)
                controller.clearPending()
                val engaged = when (record.state) {
                    // A plan that engaged the switch (rollback path, verified commit/rollback)
                    // consumes the bounded attempt. A never-prepared candidate
                    // (ABORTED_PREPARE_FAILED) never consumed budget.
                    MediaGraphTransaction.State.ROLLBACK_UNVERIFIED,
                    MediaGraphTransaction.State.COMMITTED_DOWNSTREAM_VERIFIED,
                    MediaGraphTransaction.State.ROLLED_BACK_VERIFIED -> true
                    else -> false
                }
                if (engaged && !stale) controller.recordAttempt(nowMs)
            } else {
                // The plan owns the group until the transaction concludes downstream.
                controller.setPendingTransactionId(record.transactionId)
            }
        }
        reconcilePendingTransactions(nowMs)
    }

    /**
     * A pending replacement is owned by its terminal record: once the transaction reaches
     * COMMITTED_DOWNSTREAM_VERIFIED (or a local rejection/rollback), the bounded attempt is
     * recorded and the pending fence is cleared exactly once. A still-in-flight record
     * keeps the group owned by the commit — nothing is submitted over it.
     */
    private fun reconcilePendingTransactions(nowMs: Long) {
        if (recoveryControllers.isEmpty()) return
        val snapshot = mediaGraphTransactions.snapshot()
        for ((leaderId, controller) in recoveryControllers) {
            if (!controller.isPending()) continue
            val record = snapshot[controller.groupId] ?: continue
            if (!record.isTerminal) continue
            // The record must be the one belonging to the pending plan — never an
            // older record for this group. Stale generations cannot commit, rollback
            // or mutate: clear and leave the plan unresolved.
            if (controller.pendingTransactionId() != record.transactionId) continue
            // A pending plan fenced at a stale codec generation cannot be
            // reconciled against the current owner: the generation moved on
            // under the plan, so the plan is dead — clear it WITHOUT consuming
            // the bounded attempt or mutating known-good.
            val liveGen = outputs[leaderId]?.currentEncoderGeneration() ?: continue
            if (controller.isPendingGenerationStale(liveGen)) {
                controller.clearPending()
                Log.i(TAG, "[$leaderId] stale pending recovery plan cleared")
                continue
            }
            // Clear the pending fence for every terminal record: the group must be
            // unowned by the submitted plan so the next sweep can submit again.
            controller.clearPending()
            // Only a plan that actually ENGAGED the switch consumes the bounded
            // attempt. Records that never prepared, or that were rejected by
            // validation or superseded before any switch, never spent budget.
            val engaged = when (record.state) {
                // A plan that engaged the switch never consumes a bounded attempt
                // when it never prepared: validation/preparation rejection is honest
                // evidence, not churn that must be held against the budget.
                MediaGraphTransaction.State.ROLLBACK_UNVERIFIED,
                MediaGraphTransaction.State.COMMITTED_DOWNSTREAM_VERIFIED,
                MediaGraphTransaction.State.ROLLED_BACK_VERIFIED -> true
                else -> false
            }
            if (engaged) controller.recordAttempt(nowMs)
        }
    }

    private val mediaGraphTransactions = MediaGraphTransaction(asi.sessionId)
    internal fun mediaGraphTransactionsSnapshot(): Map<String, MediaGraphTransaction.Record> =
        mediaGraphTransactions.snapshot()
    private fun runOnRenderOwner(action: () -> Boolean): Boolean {
        if (released.get() || !running.get()) return false
        if (Thread.currentThread() === renderThread) return action()
        val future = captureCommands.submit {
            if (released.get() || !running.get()) false else action()
        }
        synchronized(frameAvailableLock) { frameAvailableLock.notifyAll() }
        return awaitOwnerCommand(future, 5_000L)
    }
    private class VideoProfileSwitchState(
        val codecCandidate: OutputPipeline.PreparedCodecCandidate,
        val requestedProfile: DestinationProfile,
        val requestedPlacement: OutputTransform.Placement,
        val priorProfile: DestinationProfile,
        val priorPlacement: OutputTransform.Placement,
        val priorBitrateTarget: Int,
        val priorRequestedBitrateTarget: Int,
        val priorWorkloadFps: Int,
        @Volatile var switched: Boolean = false,
        @Volatile var activePresentation: IsolatedEncoderSurface? = null
    )
    internal fun executeVideoProfileTransaction(
        groupId: String,
        requestedProfile: DestinationProfile,
        nowMs: Long = android.os.SystemClock.elapsedRealtime()
    ): MediaGraphTransaction.Record {
        val output = outputs[groupId]
        val pipeline = synchronized(frameLock) { pipelines.firstOrNull { it.id == groupId } }
        val activeMembers = groupFor(groupId).filter { state.byId(it.id)?.state?.isTerminal == false }
        val activeMemberIds = activeMembers.map { it.id }.toSet()
        val audioGen = pcmIngress.currentGeneration()
        val currentSpec = output?.activeSpec(activeMemberIds, audioBitrate, audioGen)
            ?: MediaGraphTransaction.Spec(
                groupId = groupId, width = 0, height = 0, fps = 0, bitrateBps = 0,
                audioSampleRate = audioSampleRate, audioStereo = audioStereo,
                audioBitrateBps = audioBitrate, audioInputGeneration = audioGen,
                destinationIds = activeMemberIds
            )
        val (reqW, reqH) = requestedProfile.dimensions()
        val reqFps = com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules.snapFps(requestedProfile.fps)
        val reqBitrate = requestedProfile.effectiveVideoBitrateKbps() * 1000
        val reqEncoder = requestedProfile.encoderName.ifBlank { currentSpec.encoderName }
        val requestedSpec = currentSpec.copy(
            width = reqW,
            height = reqH,
            fps = reqFps,
            bitrateBps = reqBitrate,
            encoderName = reqEncoder
        )
        val initialProfile = inputs.firstOrNull { it.id == groupId }?.profile ?: requestedProfile
        val ceilingFps = com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules.snapFps(initialProfile.fps)
        val ceilingBps = requestedBitrateTargets[groupId] ?: (initialProfile.effectiveVideoBitrateKbps() * 1000)
        val minBps = BitratePolicy.rangeFor(requestedProfile.quality, reqFps).minBps
        val constraints = MediaGraphTransaction.Constraints(
            architecture = MediaGraphTransaction.Architecture.DIRECT_DUAL_ENGINE,
            manualCeilingBps = ceilingBps,
            minBitrateBps = minBps,
            manualCeilingFps = ceilingFps,
            preserveOrientation = true
        )
        return mediaGraphTransactions.execute(
            nowMs = nowMs,
            kind = MediaGraphTransaction.Kind.VIDEO_PROFILE,
            current = currentSpec,
            requested = requestedSpec,
            constraints = constraints,
            clock = { android.os.SystemClock.elapsedRealtime() },
            hooks = object : MediaGraphTransaction.Hooks<VideoProfileSwitchState> {
                override fun currentFence(): MediaGraphTransaction.Fence? {
                    if (released.get() || !running.get() || captureSuspended || output == null || pipeline == null || outputs[groupId] !== output) return null
                    val members = groupFor(groupId).filter { state.byId(it.id)?.state?.isTerminal == false }
                    val memberGens = members.associate { m ->
                        val gen = outputs[m.id]?.currentGeneration() ?: return null
                        m.id to gen
                    }
                    return MediaGraphTransaction.Fence(
                        sessionId = asi.sessionId,
                        groupGeneration = output.currentEncoderGeneration(),
                        captureGeneration = captureGeneration.get(),
                        memberGenerations = memberGens
                    )
                }

                override fun prepareCandidate(requested: MediaGraphTransaction.Spec): VideoProfileSwitchState? {
                    if (output == null || pipeline == null || released.get() || !running.get()) return null
                    val transform = OutputTransform.resolveFor(sourceWidth, sourceHeight, requestedProfile)
                    if (transform !is OutputTransform.Result.Success) return null
                    val candidateCodec = output.prepareCandidateCodec(requested)
                    // The prepare call may have completed an exact-config init attempt;
                    // refresh the platform bundle before any later recovery decision.
                    capabilityCache?.invalidate()
                    if (candidateCodec == null) {
                        recoveryCountersFor(groupId).initFailures += 1
                        Log.i(TAG, "[$groupId] replacement codec init failed: ${EncoderRecoveryPolicy.refusalReason(EncoderFailureCategory.INIT_FAILURE)}")
                        return null
                    }
                    if (!output.prepareVideoPublicationTransition()) {
                        // Never detached; retire through the same coordinator path.
                        retireUnstartedCodec(output, candidateCodec)
                        return null
                    }
                    return VideoProfileSwitchState(
                        codecCandidate = candidateCodec,
                        requestedProfile = requestedProfile,
                        requestedPlacement = transform.placement,
                        priorProfile = pipeline.profile,
                        priorPlacement = pipeline.placement,
                        priorBitrateTarget = manualBitrateTargets[groupId] ?: currentSpec.bitrateBps,
                        priorRequestedBitrateTarget = requestedBitrateTargets[groupId] ?: currentSpec.bitrateBps,
                        priorWorkloadFps = workloadTargets[groupId] ?: currentSpec.fps
                    )
                }

                override fun switchToCandidate(candidate: VideoProfileSwitchState, requested: MediaGraphTransaction.Spec): Boolean {
                    if (output == null || pipeline == null) return false
                    return runOnRenderOwner { output.withOwnershipTransfer {
                        // Reserve retirement capacity BEFORE detaching the active generation.
                        // Unavailable capacity keeps the stream running and defers the
                        // replacement without blocking the render owner.
                        val reservation = retirementCoordinator.reserve() ?: run {
                            Log.i(TAG, "[$groupId] retirement admission exhausted; keeping current stream and deferring replacement")
                            return@withOwnershipTransfer false
                        }
                        try {
                        if (!EGL14.eglMakeCurrent(eglDisplay, scratchSurface, scratchSurface, eglContext)) {
                            reservation.cancel()
                            return@withOwnershipTransfer false
                        }
                        val windowSurface = EGL14.eglCreateWindowSurface(
                            eglDisplay, eglConfig, candidate.codecCandidate.surface, intArrayOf(EGL14.EGL_NONE), 0
                        )
                        if (windowSurface == null || windowSurface == EGL14.EGL_NO_SURFACE) {
                            reservation.cancel()
                            return@withOwnershipTransfer false
                        }
                        val newPresenterToken = Any()
                        val newEncoderGeneration = output.currentEncoderGeneration() + 1L
                        val newPresentation = try {
                            IsolatedEncoderSurface(
                                eglDisplay, checkNotNull(eglConfig), eglContext, windowSurface,
                                requested.width, requested.height,
                                onPresented = { pts ->
                                    if (output.presentedLineage(pts, newEncoderGeneration))
                                        Probe.record(Probe.Stage.ENCODER_INPUT, lane = output.diagnosticLane, ptsNs = pts)
                                },
                                onFailure = {
                                    postPresenterFailure(groupId, newPresenterToken)
                                },
                                diagnosticLane = output.diagnosticLane
                            )
                        } catch (_: Throwable) {
                            reservation.cancel()
                            return@withOwnershipTransfer false
                        }
                        val retired = try { output.switchToCandidateCodec(candidate.codecCandidate) } catch (error: Throwable) {
                            Log.w(TAG, sanitizeDiagnosticText("[$groupId] codec handoff failed: ${error.message ?: error.javaClass.simpleName}")); null
                        }
                        if (retired != null && retired.drainFailure != null) {
                            try { if (retired.drainFailure.get() != null) recoveryCountersFor(groupId).drainErrors += 1 } catch (_: Exception) { }
                        }
                        if (retired == null) {
                            // No active generation was detached; the candidate stays
                            // unadopted. The fresh presenter is retired on a background
                            // worker and the candidate codec is released through the
                            // same retirement path — never synchronously on this thread.
                            output.requestKeyframe()
                            newPresentation.retireProducer()
                            retirementCoordinator.retire(reservation, RetirementCoordinator.RetiredEncoder(
                                label = output.id, generation = 0L, drainThread = null,
                                presenter = newPresentation,
                                cleanup = { steps ->
                                    steps.attempt { candidate.codecCandidate.codec.stop() }
                                    steps.attempt { candidate.codecCandidate.codec.release() }
                                    steps.attempt { candidate.codecCandidate.surface.release() }
                                }))
                            return@withOwnershipTransfer false
                        }
                        val oldPresentation = synchronized(frameLock) {
                            val old = pipeline.presentation
                            pipeline.presentation = newPresentation
                            pipeline.presenterToken = newPresenterToken
                            pipeline.profile = candidate.requestedProfile
                            pipeline.placement = candidate.requestedPlacement
                            pipeline.sourceWidth = sourceWidth
                            pipeline.sourceHeight = sourceHeight
                            old
                        }
                        candidate.activePresentation = newPresentation
                        candidate.switched = true
                        manualBitrateTargets[groupId] = requested.bitrateBps
                        requestedBitrateTargets[groupId] = minOf(candidate.priorRequestedBitrateTarget, requested.bitrateBps)
                        workloadTargets[groupId] = requested.fps
                        activeOutputClocks[groupId]?.setFps(requested.fps)
                        asi.onProfileSwitched(android.os.SystemClock.elapsedRealtime(), groupId, requested.fps, requested.bitrateBps,
                            output.currentEncoderGeneration())
                        encoderOutputEvidence.remove(groupId)
                        videoTimestampEvidence.remove(groupId)
                        workloadEvidence.remove(groupId)
                        // Cheap, non-blocking ownership handoff: the old presenter is
                        // retired on this thread; the old codec/drain/presenter are awaited
                        // and released on the coordinator's background worker.
                        oldPresentation.retireProducer()
                        retirementCoordinator.retire(reservation, RetirementCoordinator.RetiredEncoder(
                            label = retired.label, generation = retired.generation,
                            drainThread = retired.drainThread, drainFailure = retired.drainFailure, presenter = oldPresentation,
                            cleanup = { steps ->
                                steps.attempt { retired.codec.stop() }
                                steps.attempt { retired.codec.release() }
                                steps.attempt { retired.surface.release() }
                            }))
                        true
                        } finally {
                            // Coverage for any throw before the reservation was retired
                            // (e.g. switchToCandidateCodec): release the slot.
                            if (!reservation.isRetired()) reservation.cancel()
                        }
                    } }
                }

                override fun readbackApplied(): MediaGraphTransaction.Spec? {
                    if (output == null || pipeline == null || outputs[groupId] !== output) return null
                    val currentMembers = groupFor(groupId).filter { state.byId(it.id)?.state?.isTerminal == false }.map { it.id }.toSet()
                    val (pW, pH) = synchronized(frameLock) { pipeline.profile.dimensions() }
                    val spec = output.activeSpec(currentMembers, audioBitrate, pcmIngress.currentGeneration())
                    return if (pW == spec.width && pH == spec.height) spec else null
                }

                override fun rollbackToPrior(prior: MediaGraphTransaction.Spec, candidate: VideoProfileSwitchState?): Boolean {
                    if (output == null || pipeline == null) return false
                    if (candidate == null || !candidate.switched) return true
                    val restoreCodec = output.prepareCandidateCodec(prior)
                    // Successful rollback codec preparation is new init evidence too.
                    capabilityCache?.invalidate()
                    if (restoreCodec == null) {
                        recoveryCountersFor(groupId).initFailures += 1
                        Log.i(TAG, "[$groupId] rollback codec init failed: ${EncoderRecoveryPolicy.refusalReason(EncoderFailureCategory.INIT_FAILURE)}")
                        return false
                    }
                    if (!output.prepareVideoPublicationTransition()) {
                        // Never detached; retire through the same coordinator path.
                        retirementCoordinator.retireEmergency(RetirementCoordinator.RetiredEncoder(
                            label = output.id, generation = 0L, drainThread = null,
                            cleanup = { steps ->
                                steps.attempt { restoreCodec.codec.stop() }
                                steps.attempt { restoreCodec.codec.release() }
                                steps.attempt { restoreCodec.surface.release() }
                            }))
                        return false
                    }
                    var restoreAdopted = false
                    var restoreCodecRetired = false
                    return try { runOnRenderOwner { output.withOwnershipTransfer {
                        // Admission first: if no retirement capacity is available the
                        // rollback cannot proceed; the candidate stays active and the
                        // stream keeps running.
                        val reservation = retirementCoordinator.reserve() ?: run {
                            Log.i(TAG, "[$groupId] retirement admission exhausted; keeping rollback candidate running")
                            return@withOwnershipTransfer false
                        }
                        try {
                        if (!EGL14.eglMakeCurrent(eglDisplay, scratchSurface, scratchSurface, eglContext)) {
                            reservation.cancel()
                            return@withOwnershipTransfer false
                        }
                        val restoreWindow = EGL14.eglCreateWindowSurface(
                            eglDisplay, eglConfig, restoreCodec.surface, intArrayOf(EGL14.EGL_NONE), 0
                        )
                        if (restoreWindow == null || restoreWindow == EGL14.EGL_NO_SURFACE) {
                            reservation.cancel()
                            return@withOwnershipTransfer false
                        }
                        val restorePresenterToken = Any()
                        val restoreEncoderGeneration = output.currentEncoderGeneration() + 1L
                        val restorePresentation = try {
                            IsolatedEncoderSurface(
                                eglDisplay, checkNotNull(eglConfig), eglContext, restoreWindow,
                                prior.width, prior.height,
                                onPresented = { pts ->
                                    if (output.presentedLineage(pts, restoreEncoderGeneration))
                                        Probe.record(Probe.Stage.ENCODER_INPUT, lane = output.diagnosticLane, ptsNs = pts)
                                },
                                onFailure = {
                                    postPresenterFailure(groupId, restorePresenterToken)
                                },
                                diagnosticLane = output.diagnosticLane
                            )
                        } catch (_: Throwable) {
                            reservation.cancel()
                            return@withOwnershipTransfer false
                        }
                        val retired = output.switchToCandidateCodec(restoreCodec)
                        if (retired == null) {
                            // Rollback cannot detach: the failed candidate generation
                            // keeps running. The fresh presenter and restore codec are
                            // retired through the same path as the rollback itself.
                            output.requestKeyframe()
                            restorePresentation.retireProducer()
                            retirementCoordinator.retire(reservation, RetirementCoordinator.RetiredEncoder(
                                label = output.id, generation = 0L, drainThread = null,
                                presenter = restorePresentation,
                                cleanup = { steps ->
                                    steps.attempt { restoreCodec.codec.stop() }
                                    steps.attempt { restoreCodec.codec.release() }
                                    steps.attempt { restoreCodec.surface.release() }
                                }))
                            restoreCodecRetired = true
                            return@withOwnershipTransfer false
                        }
                        restoreAdopted = true
                        val failedPresentation = synchronized(frameLock) {
                            val failed = pipeline.presentation
                            pipeline.presentation = restorePresentation
                            pipeline.presenterToken = restorePresenterToken
                            pipeline.profile = candidate.priorProfile
                            pipeline.placement = candidate.priorPlacement
                            pipeline.sourceWidth = sourceWidth
                            pipeline.sourceHeight = sourceHeight
                            failed
                        }
                        manualBitrateTargets[groupId] = candidate.priorBitrateTarget
                        requestedBitrateTargets[groupId] = candidate.priorRequestedBitrateTarget
                        workloadTargets[groupId] = candidate.priorWorkloadFps
                        activeOutputClocks[groupId]?.setFps(candidate.priorWorkloadFps)
                        asi.onProfileSwitched(
                            android.os.SystemClock.elapsedRealtime(),
                            groupId,
                            candidate.priorWorkloadFps,
                            candidate.priorBitrateTarget,
                            output.currentEncoderGeneration()
                        )
                        encoderOutputEvidence.remove(groupId)
                        videoTimestampEvidence.remove(groupId)
                        workloadEvidence.remove(groupId)
                        failedPresentation.retireProducer()
                        retirementCoordinator.retire(reservation, RetirementCoordinator.RetiredEncoder(
                            label = retired.label, generation = retired.generation,
                            drainThread = retired.drainThread, drainFailure = retired.drainFailure, presenter = failedPresentation,
                            cleanup = { steps ->
                                steps.attempt { retired.codec.stop() }
                                steps.attempt { retired.codec.release() }
                                steps.attempt { retired.surface.release() }
                            }))
                        true
                        } finally {
                            // Coverage for any throw before the reservation was retired
                            // (e.g. switchToCandidateCodec): release the slot.
                            if (!reservation.isRetired()) reservation.cancel()
                        }
                    } } } finally {
                        output.cancelVideoPublicationTransition()
                        // A queued render command can be cancelled before it ever
                        // runs. The restore codec stays unattached; retire it through
                        // the same coordinator path.
                        if (!restoreAdopted && !restoreCodecRetired) retireUnstartedCodec(output, restoreCodec)
                    }
                }

                override fun readbackRestored(): MediaGraphTransaction.Spec? {
                    if (output == null || pipeline == null || outputs[groupId] !== output) return null
                    val currentMembers = groupFor(groupId).filter { state.byId(it.id)?.state?.isTerminal == false }.map { it.id }.toSet()
                    val (pW, pH) = synchronized(frameLock) { pipeline.profile.dimensions() }
                    val spec = output.activeSpec(currentMembers, audioBitrate, pcmIngress.currentGeneration())
                    return if (pW == spec.width && pH == spec.height) spec else null
                }

                override fun cleanupCandidate(candidate: VideoProfileSwitchState?) {
                    output?.cancelVideoPublicationTransition()
                    if (candidate != null && !candidate.switched) {
                        retireUnstartedCodec(output!!, candidate.codecCandidate)
                    }
                }
            }
        ).also { record ->
            asi.observeMediaTransaction(nowMs, record.transactionId, record.groupId, record.state.name, record.reason)
        }
    }
    /**
     * An un-started or never-attached candidate is cleaned through the same
     * coordinator path as a detached generation: never synchronously on the
     * caller (never the render owner), always in the background, never before
     * the caller is free.
     */
    private fun retireUnstartedCodec(output: OutputPipeline, candidate: OutputPipeline.PreparedCodecCandidate) {
        retirementCoordinator.retireEmergency(RetirementCoordinator.RetiredEncoder(
            label = output.id, generation = 0L, drainThread = null,
            cleanup = { steps ->
                steps.attempt { candidate.codec.stop() }
                steps.attempt { candidate.codec.release() }
                steps.attempt { candidate.surface.release() }
            }))
    }
    private val transactionSocketEpochs = ConcurrentHashMap<Long, Long>()
    private val rollbackQualificationEpochs = ConcurrentHashMap<Long, Long>()
    private fun observeMediaGraphTransactions(nowMs: Long) {
        val activeTx = mediaGraphTransactions.snapshot().filterValues {
            !it.isTerminal || it.state == MediaGraphTransaction.State.ROLLBACK_UNVERIFIED
        }
        val activeIds = activeTx.values.map { it.transactionId }.toSet()
        transactionSocketEpochs.keys.retainAll(activeIds)
        rollbackQualificationEpochs.keys.retainAll(activeIds)
        if (activeTx.isEmpty()) return
        val nowSocket = android.os.SystemClock.elapsedRealtime()
        for ((groupId, record) in activeTx) {
            val rollback = record.state == MediaGraphTransaction.State.ROLLBACK_UNVERIFIED
            if (rollback && !record.rollbackLocallyRestored) continue
            val expectedEncoderGen = outputs[groupId]?.currentEncoderGeneration() ?: continue
            if (rollback && expectedEncoderGen != record.fence.groupGeneration) continue
            val members = groupFor(groupId)
            val nonTerminal = members.filter { state.byId(it.id)?.state?.isTerminal != true }.map { it.id }.toSet()
            val generations = nonTerminal.mapNotNull { memberId ->
                outputs[memberId]?.let { memberId to it.currentGeneration() }
            }.toMap()
            val liveFence = MediaGraphTransaction.Fence(asi.sessionId, expectedEncoderGen,
                captureGeneration.get(), generations)
            val liveSpec = if (rollback) outputs[groupId]?.activeSpec(nonTerminal, audioBitrate, pcmIngress.currentGeneration()) else null
            if (rollback && liveFence != record.fence) {
                val rebased = mediaGraphTransactions.rebaseRollbackFence(groupId, nowMs, liveFence, liveSpec)
                if (rebased != null && rebased.fence != record.fence) {
                    rollbackQualificationEpochs.remove(record.transactionId)
                    transactionSocketEpochs.remove(record.transactionId)
                }
                continue
            }
            val targetSpec = if (rollback) record.currentSpec else record.requestedSpec
            val switchedAt = if (rollback) rollbackQualificationEpochs.getOrPut(record.transactionId) {
                // A rollback uses the same transaction id as its candidate;
                // never reuse the candidate's earlier socket evidence epoch.
                transactionSocketEpochs.remove(record.transactionId)
                // Start new local cadence/bitrate windows; a setter or local
                // configuration value alone is never restoration evidence.
                asi.onProfileSwitched(nowMs, groupId, targetSpec.fps, targetSpec.bitrateBps, record.fence.groupGeneration)
                nowMs
            } else record.switchedAtMs ?: continue
            val snap = asi.snapshot()
            // Both lineage timestamps use elapsedRealtime's socket clock, which must
            // not be compared to elapsedRealtime across device suspend.
            val socketEpoch = transactionSocketEpochs.getOrPut(record.transactionId) { nowSocket }
            val verified = nonTerminal.filter { memberId ->
                val obs = outputs[memberId]?.deliveryWithLineage(captureGeneration.get(), nowSocket, includeRates = false)
                val match = obs?.second
                val slot = inputs.indexOfFirst { it.id == memberId }
                val audio = if (audioRequired && slot >= 0) audioLineage(slot, obs, nowSocket) else null
                ProfileTransactionLineage.fresh(asi.sessionId, groupId, memberId,
                    captureGeneration.get(), expectedEncoderGen, socketEpoch, slot, audioRequired, match, audio)
            }.toSet()
            val effect = snap.bitrateOutputEffects[groupId]
            val postSwitchWindow = snap.observedCodecOutput[groupId]?.let {
                it.encoderGeneration == expectedEncoderGen && it.startMs >= switchedAt && it.frames > 0
            } == true
            val formatVerified = outputs[groupId]?.hasVerifiedVideoFormat(expectedEncoderGen,
                targetSpec.width, targetSpec.height) == true
            val fpsEffect = snap.fpsOutputEffects[groupId]
            val codecConsistent = ProfileOutputQualification.isConsistent(
                nowMs, if (rollback) switchedAt else record.startedAtMs, targetSpec.bitrateBps, expectedEncoderGen,
                postSwitchWindow, formatVerified, effect) && ProfileOutputQualification.fpsConsistent(
                nowMs, if (rollback) switchedAt else record.startedAtMs, targetSpec.fps, expectedEncoderGen, fpsEffect)
            val codecContradicted = ProfileOutputQualification.isContradicted(
                nowMs, if (rollback) switchedAt else record.startedAtMs, targetSpec.bitrateBps, expectedEncoderGen, effect) ||
                ProfileOutputQualification.fpsContradicted(
                    nowMs, if (rollback) switchedAt else record.startedAtMs, targetSpec.fps, expectedEncoderGen, fpsEffect)
            val updated = if (rollback) {
                // Recheck owner and every transport after collecting lineage;
                // observations from a concurrent reconnect must not be merged.
                val confirmedMembers = groupFor(groupId).filter {
                    state.byId(it.id)?.state?.isTerminal != true
                }.map { it.id }.toSet()
                val confirmedGenerations = confirmedMembers.mapNotNull { memberId ->
                    outputs[memberId]?.let { memberId to it.currentGeneration() }
                }.toMap()
                val confirmedFence = MediaGraphTransaction.Fence(asi.sessionId,
                    outputs[groupId]?.currentEncoderGeneration() ?: continue,
                    captureGeneration.get(), confirmedGenerations)
                val confirmedSpec = outputs[groupId]?.activeSpec(confirmedMembers, audioBitrate, pcmIngress.currentGeneration())
                if (confirmedFence != liveFence || confirmedSpec != liveSpec) continue
                mediaGraphTransactions.requalifyRollback(groupId, nowMs, switchedAt, confirmedFence, confirmedSpec,
                    verified, codecConsistent && !codecContradicted)
            } else mediaGraphTransactions.observeDownstream(
                groupId = groupId,
                nowMs = nowMs,
                nonTerminalDestinations = nonTerminal,
                verifiedDestinations = verified,
                codecConsistent = codecConsistent,
                codecContradicted = codecContradicted
            )
            if (updated != null && updated.state != record.state) {
                val eventAt = maxOf(nowMs, asi.snapshot().mediaTransactions[updated.groupId]?.updatedAtMs ?: nowMs)
                asi.observeMediaTransaction(eventAt, updated.transactionId, updated.groupId, updated.state.name, updated.reason,
                    rollbackRequalified = rollback && updated.state == MediaGraphTransaction.State.ROLLED_BACK_VERIFIED)
                // Session-fenced quality-step gate: a real terminal record advances the
                // armed machine exactly once; foreign transactions are ignored inside the gate.
                if (updated.isTerminal) {
                    val gate = qualityStepGate
                    if (gate != null && updated.transactionId == gate.pendingTxId()) {
                        val liveOutput = outputs[updated.groupId]
                        val liveFence = QualityStepGate.Fence(
                            sessionId = asi.sessionId,
                            groupId = updated.groupId,
                            encoderGeneration = liveOutput?.currentEncoderGeneration() ?: -1L,
                            configKey = liveOutput?.currentEncoderConfigKey()
                        )
                        val stepOutcome = gate.onTerminal(updated.transactionId, updated.state.name, nowMs, liveFence)
                        if (stepOutcome != null) {
                            Log.i(TAG, sanitizeDiagnosticText(
                                "[$groupId] quality step=${stepOutcome.outcome} tx=${stepOutcome.txId} reason=${stepOutcome.reason.take(180)}"))
                        }
                    }
                }
                // Phase 07: a verified terminal transaction advances the known-good
                // configuration for this group (commit and verified rollback alike).
                if (updated.isTerminal && (updated.state == MediaGraphTransaction.State.COMMITTED_DOWNSTREAM_VERIFIED
                    || updated.state == MediaGraphTransaction.State.ROLLED_BACK_VERIFIED)) {
                    val controller = recoveryControllers[updated.groupId]
                    if (controller != null) {
                        val profile = synchronized(frameLock) {
                            pipelines.firstOrNull { it.id == updated.groupId }?.profile
                        }
                        if (profile != null) controller.markKnownGood(profile)
                    }
                }
            }
        }
    }
    private var admittedEncoders: Map<String, String> = emptyMap()

    // --- Phase 07: bounded, session-scoped production recovery -----------------
    // One controller per encoder GROUP (shared codec); per-pipeline pipelines act as
    // consumers of the group's single leader OutputPipeline. The controller owns a
    // bounded monitor, a runtime evidence ledger, a pending-plan fence and the
    // known-good configuration; the engine owns admission, transactions and all side effects.
    private val recoveryControllers = java.util.HashMap<String, EncoderRecoveryController>()
    private val recoveryCounters = java.util.HashMap<String, RecoveryCounters>()
    private var capabilityCache: ProductionCapabilityCache? = null
    // One session-fenced gate per engine session (shared encoder step-downs). No second
    // loop or controller: the gate carries the MediaGraphTransaction lifecycle only.
    private var qualityStepGate: QualityStepGate? = null
    private val recoveryLoggedRefusals = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private fun producerEvidenceCache(): ProductionCapabilityCache {
        return capabilityCache ?: ProductionCapabilityCache(readEvidence = { EncoderEvidenceReader.read() }).also { capabilityCache = it }
    }
    private fun recoveryCountersFor(groupId: String): RecoveryCounters =
        recoveryCounters.getOrPut(groupId) { RecoveryCounters() }

    /** Bounded event counters drained once per sweep; never per frame. */
    private class RecoveryCounters {
        var initFailures: Int = 0
        var drainErrors: Int = 0
        var formatChanges: Int = 0
        fun take(): RecoveryCounters {
            val snapshot = RecoveryCounters()
            snapshot.initFailures = initFailures; snapshot.drainErrors = drainErrors
            snapshot.formatChanges = formatChanges
            initFailures = 0; drainErrors = 0; formatChanges = 0
            return snapshot
        }
    }

    private fun initializeRecoveryState() {
        recoveryControllers.clear()
        recoveryCounters.clear()
        recoveryLoggedRefusals.clear()
        capabilityCache = null
        qualityStepGate?.cancelInFlight("session restarted", android.os.SystemClock.elapsedRealtime())
        qualityStepGate = QualityStepGate(TransactionalQualityRecovery(asi.sessionId))
        for (group in encodeGroups) {
            val leader = group.first().id
            val controller = EncoderRecoveryController(leader, portraitFor(leader), 3, 10_000L)
            val input = inputs.firstOrNull { it.id == leader }
            if (input != null) controller.markKnownGood(input.profile)
            recoveryControllers[leader] = controller
        }
    }

    private fun releaseRecoveryState() {
        recoveryControllers.values.forEach { it.reset() }
        recoveryControllers.clear()
        recoveryCounters.clear()
        recoveryLoggedRefusals.clear()
        capabilityCache = null
        qualityStepGate?.cancelInFlight("engine released", android.os.SystemClock.elapsedRealtime())
        qualityStepGate = null
    }

    /** Human-readable refusal from the last failed start(), for the status line. */
    fun refusalSummary(): String = refusal
    /** One elapsedRealtime epoch shared by AAC and every video encoder; retained on reconnect. */
    private var sessionEpochNs = 0L
    // Only the render thread applies sizes. Callbacks publish a coalesced request.
    private val captureSizes = CaptureSizeMailbox()
    // Render-thread state; teardown resets only after joining that thread.
    private val captureReadiness = CaptureResizeReadiness()
    @Volatile private var hasLatchedFrame = false
    @Volatile private var captureResumedAtMs = 0L
    @Volatile var captureHealthName: String = "STARTING"; private set
    private val captureGeneration = java.util.concurrent.atomic.AtomicLong(0)
    private val captureAcquisitions = java.util.concurrent.atomic.AtomicLong(0)
    @Volatile private var lastProducerTimestampNs = 0L
    private val captureArrivals = java.util.concurrent.atomic.AtomicLong(0)
    @Volatile private var lastCaptureArrivalMs = 0L
    @Volatile private var capturedContentVisible: Boolean? = null

    /** Fixed fields only: no URLs, app names, pixels or exception messages. */
    private fun captureEvent(stage: String, extra: String = "") {
        guardDiagnosticAction {
            callbacks.onCaptureEvent("component=shared_capture stage=$stage atElapsedMs=${android.os.SystemClock.elapsedRealtime()} " +
                "sizeGeneration=${captureGeneration.get()} $extra endpoint=1 acquisitions=${captureAcquisitions.get()} " +
                "lastProducerTimestampNs=$lastProducerTimestampNs running=${running.get()} " +
                "projection=${mediaProjection != null} virtualDisplay=${virtualDisplay != null} " +
                "surfaceValid=${captureSurface?.isValid} visible=$capturedContentVisible " +
                "source=${sourceWidth}x$sourceHeight arrivals=${captureArrivals.get()} " +
                "lastArrivalMs=$lastCaptureArrivalMs")
        }
    }
    // One callback per projection; queued events from an old consent must not
    // resize the replacement projection or change its visibility.
    private var captureResizeCallback: android.media.projection.MediaProjection.Callback? = null
    // Debounce Android's content-size bursts so a transient portrait/landscape
    // flip cannot repeatedly detach and reattach the VirtualDisplay surface.
    private val captureSizeSettler = CaptureSizeSettler()
    private fun registerResizeCallback(projection: android.media.projection.MediaProjection) {
        if (android.os.Build.VERSION.SDK_INT < 34) return
        val callback = object : android.media.projection.MediaProjection.Callback() {
            override fun onCapturedContentVisibilityChanged(isVisible: Boolean) {
                if (released.get() || mediaProjection !== projection || captureSuspended) return
                capturedContentVisible = isVisible
                captureEvent("visibility_changed")
            }
            override fun onCapturedContentResize(width: Int, height: Int) {
                if (released.get() || !running.get() || mediaProjection !== projection || captureSuspended) return
                val settled = captureSizeSettler.observe(width, height, android.os.SystemClock.elapsedRealtime())
                if (settled != null) {
                    captureSizes.offer(settled.width, settled.height, CaptureSizeMailbox.Requester.PROJECTION_CONTENT)
                    synchronized(frameAvailableLock) { frameAvailableLock.notifyAll() }
                }
            }
        }
        projection.registerCallback(callback, android.os.Handler(android.os.Looper.getMainLooper()))
        captureResizeCallback = callback
    }
    private fun unregisterResizeCallback() {
        val callback = captureResizeCallback
        captureResizeCallback = null
        if (callback != null) try { mediaProjection?.unregisterCallback(callback) } catch (_: Exception) { }
    }
    private val captureCommands = CaptureOwnerQueue()
    private val projectionUse = CaptureProjectionUse<android.media.projection.MediaProjection>()
    @Volatile private var captureSuspended = false
    private fun markCaptureSuspended(value: Boolean) = synchronized(stateLock) { captureSuspended = value }
    // GL owner sets this after the new projection is attached; the render loop
    // resets all freshness state before observing the replacement producer.
    private var captureResetRequested = false
    private var sourceWidth = 1920
    private var sourceHeight = 1080
    private var scratchSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    /** The session's single VirtualDisplay when this engine owns capture. */
    private var virtualDisplay: android.hardware.display.VirtualDisplay? = null

    /**
     * True once THIS engine has started the shared audio source.
     *
     * The audio source is owned by the service, which also hands it to the
     * shared RootEncoder path. The engine may only release it if the
     * engine actually took it over. Without this flag a failed dual start
     * released the source and the fallback then tried to stream from a
     * released source -- silence, with no error surfaced.
     */
    private var audioOwned = false

    /** The audio leg that failed in the last startAudio(), for an honest refusal. */
    @Volatile private var audioFailureLeg: AudioLeg? = null
    /** Guards the frame-available handshake between producer and renderer. */
    private val frameAvailableLock = Object()
    @Volatile private var frameAvailable = false
    private var renderThread: Thread? = null
    private val frameLock = Object()

    private data class Pipeline(
        val id: String,
        val label: String,
        var profile: DestinationProfile,
        val url: String,
        val output: OutputPipeline,
        var presentation: IsolatedEncoderSurface,
        var presenterToken: Any,
        var placement: OutputTransform.Placement,
        var sourceWidth: Int,
        var sourceHeight: Int
    )

    private val pipelines = mutableListOf<Pipeline>()
    /**
     * Per-pipeline state. Written from the caller's thread, the connect
     * callbacks and the drain threads, so every write goes through [mutate]
     * and is serialised by [stateLock]. Reads see an immutable snapshot.
     */
    @Volatile private var state = PipelineSet(inputs.map { PipelineLifecycle(it.id) })
    private val stateLock = Any()

    private fun mutate(change: (PipelineSet) -> PipelineSet): PipelineSet = synchronized(stateLock) {
        val next = change(state)
        state = next
        next
    }

    /**
     * Media reached the transport for this pipeline. Promotes CONNECTED to
     * LIVE and reports it once. Returns false for every other state, so a
     * late media callback after a stop or failure changes nothing.
     */
    private fun promoteToLive(id: String, generation: Long): Boolean {
        if (released.get()) return false
        val promoted = synchronized(stateLock) {
            // Media from a superseded connection proves nothing about the live one.
            val output = outputs[id]
            if (output == null || output.currentGeneration() != generation) {
                false
            } else {
                val before = state.byId(id)?.state
                state = state.onMediaSent(id)
                val becameLive = before == PipelineState.CONNECTED && state.byId(id)?.state == PipelineState.LIVE
                if (becameLive) cancelTimerLocked(id)
                becameLive
            }
        }
        if (promoted) callbacks.onPipelineLive(id)
        return promoted
    }

    /** Each output's live transport owner, keyed by id. Written before connect, removed at stop. */
    private val outputs = ConcurrentHashMap<String, OutputPipeline>()

    internal fun isCurrentEncoderGeneration(id: String, generation: Long): Boolean =
        outputs[id]?.currentEncoderGeneration() == generation

    // ---- audio: encoded ONCE, fanned out ----------------------------
    // Encoding audio per pipeline would capture the microphone twice and
    // run two independent clocks, which drifts the two outputs apart.
    // One AAC stream is shared by every transport; this alone does not
    // establish A/V alignment or audible receiver playback.
    private var audioEncoder: AudioEncoder? = null
    private val audioLifecycleLock = Any()
    // RootEncoder AudioEncoder.inputPCMData performs a bounded queue.offer;
    // native source stop/join is never performed while this short fence is held.
    private val pcmIngress = AudioPcmIngressFence<AudioSource, AudioEncoder, Frame> { encoder, frame ->
        if (running.get() && !released.get()) encoder.inputPCMData(frame)
    }
    @Volatile private var audioInfo: android.media.MediaFormat? = null

    private fun microphoneCallback(source: AudioSource, token: Long) = object : GetMicrophoneData {
        override fun inputPCMData(frame: Frame) { pcmIngress.submit(source, token, frame) }
    }

    private val audioDataCallback = object : GetAudioData {
        override fun getAudioData(audioBuffer: java.nio.ByteBuffer, info: android.media.MediaCodec.BufferInfo) {
            // Once release has begun, transports are being torn down. A late
            // buffer must not reach them or fault an output during a stop.
            if (released.get()) return
            if (info.size > 0 && info.flags and android.media.MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                audioSocketLineage.encoded(info.presentationTimeUs, android.os.SystemClock.elapsedRealtime())
                audioProgress.record(info.size, info.presentationTimeUs)
            }
            // `pipelines` contains encoder-group leaders, not destinations.
            // Iterate the selected destination identities so every connected
            // shared-encoder member receives AAC, even if its leader has failed.
            // Each transport clones the buffer into its own bounded queue.
            AudioDestinationFanout.deliver(inputs,
                eligible = { input -> state.byId(input.id)?.state?.isTransportUp == true },
                send = { input -> outputs[input.id]?.sendAudio(audioBuffer, info) },
                failed = { input, error -> audioDeliveryFailed(input.id, error) })
        }

        override fun onAudioFormat(mediaFormat: android.media.MediaFormat) {
            audioInfo = mediaFormat
            // NOTE (verified against RootEncoder 2.8.1): `RtmpClient` has
            // no ByteBuffer audio-info overload. `setAudioInfo(sampleRate,
            // isStereo)` makes `RtmpSender` build the AAC sequence header
            // itself. The encoder's csd-0 is therefore deliberately NOT
            // forwarded here — doing so would not compile and would not
            // be honoured. Transports are declared when they connect.
            Log.i(TAG, "audio format: " + mediaFormat.getString("mime"))
        }
    }

    /** Honest live state of every output. */
    fun lifecycle(): PipelineSet = state

    /**
     * Part 4 — honest live workload publication for this engine.
     *
     * Built from the engine's actual runtime objects (pipeline lifecycle, encoder
     * generations, measured FPS, exact measured window timestamps), never from saved
     * profiles alone. Entries are UNKNOWN when no real measurement exists — never a
     * fabricated number. This runs on the calling (main/observer) thread; it does no
     * render-thread work.
     */
    fun workloadSummary(nowMs: Long = android.os.SystemClock.elapsedRealtime()): ActiveWorkloadSummary.Summary {
        val generations = synchronized(stateLock) {
            outputs.entries.associate { (id, output) -> id to output.currentEncoderGeneration() }
        }
        val rows = inputs.map { input ->
            val output = synchronized(stateLock) { outputs[input.id] }
            val lifecycle = synchronized(stateLock) { state.byId(input.id) }
            val terminal = lifecycle?.state?.isTerminal == true
            val transportUp = lifecycle?.state?.isTransportUp == true
            val lastWindow = lastMeasuredWindow[input.id]
            val measuredFps = if (output != null && !released.get() && running.get())
                output.measuredFps().toInt() else 0
            WorkloadSummaryBuilder.Input(
                id = input.id,
                profile = input.profile,
                running = running.get(),
                active = output != null,
                terminal = terminal,
                transportUp = transportUp,
                measuredFps = measuredFps,
                encoderGeneration = output?.currentEncoderGeneration() ?: 0L,
                lastMeasuredAtMs = lastWindow?.get(0) ?: -1L,
                windowMs = lastWindow?.get(1) ?: 0L,
                failure = lifecycle?.failure?.describe()
            )
        }
        val entries = WorkloadSummaryBuilder.entries(rows)
        return ActiveWorkloadSummary.summarize(
            entries,
            nowMs,
            currentGenerations = generations.filterValues { it > 0L })
    }

    /** Honest reason the last startup attempt refused or proceeded, for diagnostics. */
    fun lastStartAdmissionReason(): String = lastStartAdmissionReason

    /** Immutable requested settings only; never exposes transport endpoints/keys. */
    fun diagnosticProfile(slot: Int): DestinationProfile? = inputs.getOrNull(slot)?.profile

    /** Captured frame dims used by this engine's placements, or null before start. */
    fun diagnosticSourceDimensions(): Pair<Int, Int>? =
        sourceWidth.takeIf { it > 0 && sourceHeight > 0 }?.let { it to sourceHeight }

    /** Actual placement handed to OutputGlProgram.draw for one destination.
     * Null means the active path is not an OutputTransform path (e.g. reference
     * scene) and geometry must be reported as NOT AVAILABLE. */
    fun diagnosticActualPlacement(slot: Int): OutputTransform.Placement? {
        val id = inputs.getOrNull(slot)?.id ?: return null
        return synchronized(frameLock) {
            if (referenceContext != null) null
            else pipelines.firstOrNull { it.id == id }?.placement
        }
    }

    /** Genuinely verified codec canvas for one destination (never a requested profile). */
    fun diagnosticVerifiedCanvas(slot: Int): Pair<Int, Int>? {
        val id = inputs.getOrNull(slot)?.id ?: return null
        val output = synchronized(stateLock) { outputs[id] } ?: return null
        return output.verifiedCanvas()
    }

    /** Active encoder generation for one destination, for freshness checks. */
    fun diagnosticEncoderGeneration(slot: Int): Long? {
        val id = inputs.getOrNull(slot)?.id ?: return null
        val output = synchronized(stateLock) { outputs[id] } ?: return null
        return output.activeEncoderGeneration()
    }

    fun deliverySnapshot(slot: Int): com.pedro.rtmp.rtmp.DeliveryStats.Snapshot? {
        val id = inputs.getOrNull(slot)?.id ?: return null
        return synchronized(stateLock) { outputs[id] }?.deliverySnapshot()
    }

    /** Authoritative transport generation owned by this destination's OutputPipeline. */
    fun diagnosticTransportGeneration(slot: Int): Long? {
        val id = inputs.getOrNull(slot)?.id ?: return null
        return synchronized(stateLock) { outputs[id] }?.diagnosticTransportGeneration()
    }

    /** Local same-PTS capture→codec→socket correlation, not receiver playback. */
    fun videoLineage(slot: Int, nowMs: Long): VideoFrameLineage.Match? {
        val id = inputs.getOrNull(slot)?.id ?: return null
        val output = outputs[id] ?: return null
        val epoch = captureGeneration.get()
        val match = output.lineageMatch(epoch, nowMs) ?: return null
        return if (!released.get() && running.get() && !captureSuspended &&
            captureGeneration.get() == epoch && outputs[id] === output) match else null
    }

    /** One generation-fenced transport observation paired with its own lineage. */
    fun deliveryWithLineage(slot: Int, nowMs: Long): OutputPipeline.MediaObservation? {
        val id = inputs.getOrNull(slot)?.id ?: return null
        val output = synchronized(stateLock) { outputs[id] } ?: return null
        val epoch = captureGeneration.get()
        val observation = output.deliveryWithLineage(epoch, nowMs) ?: return null
        return if (!released.get() && running.get() && !captureSuspended &&
            captureGeneration.get() == epoch && synchronized(stateLock) { outputs[id] === output }) observation else null
    }

    /** Encoded AAC to this destination's socket only; no PCM identity or playback proof. */
    fun audioLineage(slot: Int, observation: OutputPipeline.MediaObservation?, nowMs: Long): SharedCodecSocketLineage.Match? {
        val id = inputs.getOrNull(slot)?.id ?: return null
        val output = outputs[id] ?: return null
        observation ?: return null
        val match = output.audioLineageMatch(audioSocketLineage, slot, observation, nowMs) ?: return null
        return if (!released.get() && running.get() && outputs[id] === output) match else null
    }

    fun diagnosticSentFrames(slot: Int): Long? {
        val id = inputs.getOrNull(slot)?.id ?: return null
        val output = synchronized(stateLock) { outputs[id] } ?: return null
        return output.diagnosticSentFrames()
    }

    /** True while the renderer is running. */
    val isRunning: Boolean get() = running.get()

    /**
     * Start the engine.
     *
     * @param sourceWidth/sourceHeight the captured frame size
     * @param captureTexture the shared camera texture already created by
     *   the caller's EGL setup, or null when this engine must create its
     *   own capture endpoint.
     */
    fun start(sourceWidth: Int, sourceHeight: Int): Boolean {
        // Part 4 concurrency reservation: never two session starts allocating
        // encoders/EGL for the same engine; a concurrent start() cannot overcommit.
        val reservation = startGate.tryAcquire() ?: return false
        try {
            if (released.get()) return false
            if (running.get()) return true
            return startLocked(sourceWidth, sourceHeight)
        } finally {
            startGate.release(reservation)
        }
    }

    /** Clear only this engine's owner evidence; never another owner's live evidence. */
    private fun clearDualCodecEvidence() {
        synchronized(stateLock) { outputs.values.toList() }.forEach { it.clearDiagnosticOwnerEvidence() }
    }

    /** Owner-scoped codec evidence for one destination, resolved to its group owner. */
    fun diagnosticCodecEvidence(slot: Int): com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe.CodecIdentityEvidence? {
        val id = inputs.getOrNull(slot)?.id ?: return null
        val leaderId = try { groupFor(id).first().id } catch (_: Exception) { id }
        return synchronized(stateLock) { outputs[leaderId] }?.diagnosticCodecEvidence()
    }

    private fun startLocked(sourceWidth: Int, sourceHeight: Int): Boolean {
        // New dual engine session: clear only this engine's previous-session evidence.
        clearDualCodecEvidence()
        // An empty input list is the capture-only instrumentation fixture;
        // it creates no codec and must not depend on encoder availability.
        if (inputs.isNotEmpty()) {
            // Part 4: resource-aware, group-join-aware pre-admission. The batch is
            // projected exactly as the live admission would project it, and never
            // described as verified before any runtime evidence exists.
            val thermal = referenceContext?.let { DeviceVitals.readThermal(it) }
            val thermalEvidence = referenceContext?.let { DeviceVitals.readThermalConstraints(it) }
            val sessionAdmission = SessionAdmission.evaluate(
                inputs.map { it.id to it.profile },
                thermalStatus = thermal,
                thermalEvidence = thermalEvidence,
                capacity = SessionAdmission.CapacityContext(
                    maxDestinations = com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy.MAX_DESTINATIONS),
                iframeSecondsByDestination = inputs.associate { it.id to it.iframeSeconds })
            lastStartAdmissionReason = "${sessionAdmission.verdict}: ${sessionAdmission.reason}"
            captureEvent("session_admission", "verdict=${sessionAdmission.verdict}; reason=${sessionAdmission.reason}; groups=${sessionAdmission.groupCount}; pixels=${sessionAdmission.workloadPixelsPerSecond}; upload=${sessionAdmission.uploadKbps}")
            if (sessionAdmission.verdict == AdmissionDecision.Verdict.UNSUPPORTED ||
                sessionAdmission.verdict == AdmissionDecision.Verdict.TEMPORARILY_REFUSED) {
                captureEvent("session_admission_refused", "verdict=${sessionAdmission.verdict}")
                refusal = "pre-admission refused (${sessionAdmission.verdict}): ${sessionAdmission.reason}"
                return false
            }
            val admission = EncoderWorkloadReader.evaluate(encodeGroups.map { group ->
                val input = inputs.first { it.id == group.first().id }
                val (w, h) = input.profile.dimensions()
                EncoderWorkloadAdmission.Request(input.id, w, h,
                    com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules.snapFps(input.profile.fps),
                    input.profile.effectiveVideoBitrateKbps() * 1000, input.profile.encoderName)
            }, thermal)
            captureEvent("encoder_admission", "verdict=${admission.verdict}; performancePointCoverage=${admission.performancePointsCovered}")
            if (!admission.admitted) {
                refusal = admission.reason
                return false
            }
            admittedEncoders = admission.assignments
        }
        lastMeasuredWindow.clear()
        sessionEpochNs = com.pedro.common.TimeUtils.getCurrentTimeNano()
        this.sourceWidth = sourceWidth
        this.sourceHeight = sourceHeight
        captureSizeSettler.reset(sourceWidth, sourceHeight, android.os.SystemClock.elapsedRealtime())
        initializeRecoveryState()

        // Registered before display creation: Android delivers the initial content
        // size as well as later app/window rotations. Never recreate the projection.
        mediaProjection?.let { registerResizeCallback(it) }

        // eglInitialize / eglCreateContext do NOT require a current
        // context, so they are safe on the caller's thread.
        captureEvent("permission_attached")
        if (!initEgl()) {
            captureEvent("egl_init_failed")
            Log.e(TAG, "EGL init failed")
            releaseAsync()
            return false
        }

        // Everything else touches GL and therefore MUST run on the thread
        // that owns the current context. Doing it here would run with no
        // context current and silently produce texture id 0.
        val ready = java.util.concurrent.CountDownLatch(1)
        // Primitive holder: a local `var` cannot be @Volatile, and the
        // result is written on the render thread and read here.
        val glOk = java.util.concurrent.atomic.AtomicBoolean(false)

        running.set(true)
        renderThread = Thread({
            Probe.resource(Probe.Resource.DUAL_RENDER_WORKER, 1)
            try {
                glOk.set(eglMakeCurrentOnRenderThread() && setupGlOnRenderThread())
                ready.countDown()
                if (glOk.get()) renderLoop()
            } catch (error: RuntimeException) {
                Log.e(TAG, "render worker failed: ${error.javaClass.simpleName}")
                captureEvent("render_worker_failed", "exception=${error.javaClass.simpleName} eglError=${EGL14.eglGetError()}")
                for (input in inputs) outputFaulted(input.id, "render worker failed (${error.javaClass.simpleName})", EncoderFailureCategory.INTERNAL)
            } finally {
                Probe.resource(Probe.Resource.DUAL_RENDER_WORKER, -1)
                ready.countDown() // setup exceptions must not strand the startup waiter
                running.set(false)
                captureCommands.close()
                // A context remains current after thread exit unless explicitly detached.
                // Teardown may take ownership only after this worker has relinquished it.
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            }
        }, "MGS-dual-render").apply {
            isDaemon = true
            start()
        }

        try {
            ready.await(5, java.util.concurrent.TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        if (!glOk.get()) {
            Log.e(TAG, "GL setup failed on render thread")
            // Timeout is NOT proof the setup worker exited. Join it on the
            // background release path before touching its EGL context.
            releaseAsync()
            return false
        }
        Log.i(TAG, "engine started: ${pipelines.size} pipeline(s), source ${sourceWidth}x$sourceHeight")
        return true
    }

    /**
     * Bind the EGL context to the render thread and make a 1x1 pbuffer
     * current, so GL calls are legal before any encoder surface exists.
     */
    private fun eglMakeCurrentOnRenderThread(): Boolean {
        if (eglDisplay == EGL14.EGL_NO_DISPLAY || eglContext == EGL14.EGL_NO_CONTEXT ||
            scratchSurface == EGL14.EGL_NO_SURFACE) return false
        // Capture acquisition runs BEFORE an encoder window is made current. A real,
        // validated drawable is also needed to rebind this context during cleanup.
        val current = EGL14.eglMakeCurrent(eglDisplay, scratchSurface, scratchSurface, eglContext)
        if (!current) Log.e(TAG, "Capture EGL bind failed: " + EGL14.eglGetError())
        return current
    }

    /** GL objects, created on the render thread with its context current. */
    private fun setupGlOnRenderThread(): Boolean {
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        if (textures[0] == 0) return false
        sharedTextureId = textures[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, sharedTextureId)
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE
        )
        val events = android.os.HandlerThread("MGS-native-capture-events").also { it.start() }
        captureEvents = events
        replaceCaptureSurface(sourceWidth, sourceHeight)
        captureEvent("oes_surface_created", "eglCurrent=${EGL14.eglGetCurrentContext() == eglContext}")

        if (!renderer.build() || (referenceContext != null && !sceneRenderer.build())) {
            Log.e(TAG, "GL program build failed")
            return false
        }

        // Create the ONE VirtualDisplay for this session, rendering into
        // the shared capture surface. This is the only place in the app
        // that calls createVirtualDisplay for a dual session.
        if (!createVirtualDisplay()) {
            Log.e(TAG, "virtual display creation failed")
            return false
        }

        // Bring up each pipeline on its own, on this thread.
        for (input in inputs) {
            if (released.get() || !running.get()) return false
            val lifecycle = state.byId(input.id) ?: continue
            if (lifecycle.state.isTerminal) continue
            mutate { it.start(input.id) }
            bringUp(input, sourceWidth, sourceHeight)
        }
        // All-or-nothing at startup. The caller asked for every destination
        // in this session; if any one could not get its encoder, the session
        // does not start. Reporting success here would show LIVE for a
        // session that is silently missing a destination the user selected.
        // (A failure AFTER startup is different: it stays isolated to that
        // output, see onPipelineFailed.)
        val notStarted = inputs.filter { input ->
            state.byId(input.id)?.state?.isTerminal != false
        }
        if (notStarted.isNotEmpty()) {
            refusal = notStarted.joinToString("; ") { input ->
                val cause = state.byId(input.id)?.failure?.describe() ?: "not started"
                "${input.label} ($cause)"
            }
            Log.e(TAG, sanitizeDiagnosticText("refusing dual session: $refusal"))
            return false
        }

        // Audio is part of the session: if the shared source could not be
        // started, the caller must be told so it can fall back to the
        // proven path rather than silently delivering a video-only stream.
        if (released.get() || !running.get()) return false
        if (audioSource != null && !startAudio()) {
            Log.e(TAG, "shared audio could not start; refusing the dual session")
            refusal = AudioStartFailure.refusalText(audioFailureLeg)
            // The render thread is already running here, so teardown must use
            // the async path that stops it and joins it first. An inline
            // release would destroy EGL while the renderer still draws.
            releaseAsync()
            return false
        }
        armProgressWatchdog()
        return true
    }

    // Last target submitted, not a measurement of delivered or encoded bitrate.
    private val manualBitrateTargets = encodeGroups.associate { group ->
        group.first().id to group.first().profile.effectiveVideoBitrateKbps() * 1000
    }.toMutableMap()
    // User choices are ceilings; the current submitted target may be lower after auto adaptation.
    private val requestedBitrateTargets = manualBitrateTargets.toMutableMap()
    private val independentAuto = IndependentSmartAuto(asi)
    private val sharedEncoderAuto = SharedEncoderSmartAuto(asi)
    private var nextAutoBitrateTickMs = 0L

    private fun autoObservation(id: String, output: OutputPipeline?): IndependentSmartAuto.Observation? {
        output ?: return null
        val epoch = captureGeneration.get()
        val nowSocket = android.os.SystemClock.elapsedRealtime()
        // Audio and video must describe the same destination observation; a
        // reconnect between lineage and queue sampling cannot reuse old proof.
        val media = output.deliveryWithLineage(epoch, nowSocket, includeRates = false)
        val match = media?.second
        val slot = inputs.indexOfFirst { it.id == id }
        val audioMatch = if (slot >= 0) audioLineage(slot, media, nowSocket) else null
        val pipelineLive = state.byId(id)?.state == PipelineState.LIVE
        val assessment = SessionMediaAssessment.direct(OutputAggregate.OutputStatus(id,
            if (pipelineLive) OutputAggregate.OutputState.LIVE else OutputAggregate.OutputState.CONNECTING),
            CapturePhase.ACTIVE, captureHealthName == "RUNNING", media?.first, match,
            audioRequired, audioEvidence(), audioMatch, slot, android.os.SystemClock.elapsedRealtime(), nowSocket)
        val observation = output.smartAutoObservation(assessment.directMediaReady,
            captureHealthName == "RUNNING") ?: return null
        val latest = output.deliveryReadinessSnapshot()
        return if (match != null && observation.generation == match.transportGeneration &&
            output.currentGeneration() == match.transportGeneration && latest != null && latest.generation == match.senderGeneration &&
            latest.event == com.pedro.rtmp.rtmp.DeliveryStats.Event.PUBLISH_ACCEPTED && latest.failure == null &&
            captureGeneration.get() == epoch && outputs[id] === output && !captureSuspended &&
            !released.get() && running.get()) observation else observation.copy(live = false)
    }

    /** Current local A/V and delivery evidence for every nonterminal member
     * of the encoder group. Reconnecting or not-yet-live members cannot be
     * omitted to qualify a shared codec's workload recovery. */
    private fun groupMediaReady(id: String): Boolean {
        val group = groupFor(id)
        fun members(): List<EncoderGroupMembershipFence.Member<OutputPipeline>>? {
            val currentState = state
            val active = group.filter { member ->
                val item = currentState.byId(member.id) ?: return null
                !item.state.isTerminal
            }
            return active.map { member ->
                val owner = outputs[member.id] ?: return null
                EncoderGroupMembershipFence.Member(member.id, owner, owner.currentGeneration())
            }
        }
        return EncoderGroupMediaAssessment.ready(::members) { member ->
            val observed = autoObservation(member.id, member.owner)
            observed?.live == true && observed.captureHealthy && observed.generation == member.generation
        }
    }

    private fun sharedAutoMembers(group: List<EncoderGroupPlan.Member>): List<SharedEncoderSmartAuto.Member> =
        group.filter { state.byId(it.id)?.state?.isTerminal == false }.map { member ->
            SharedEncoderSmartAuto.Member(member.id, autoObservation(member.id, outputs[member.id]))
        }

    /** Service heartbeat: group-aware decisions, one codec setter per group. */
    fun tickSmartAuto(now: Long, enabled: Boolean): Map<String, IndependentSmartAuto.Outcome> {
        if (now < nextAutoBitrateTickMs || released.get() || !running.get()) return emptyMap()
        nextAutoBitrateTickMs = now + 5_000L
        val results = mutableMapOf<String, IndependentSmartAuto.Outcome>()
        for (group in encodeGroups) {
            val member = group.first()
            val output = outputs[member.id] ?: continue
            val activeProfile = activeGroupProfile(member.id)
            if (group.size > 1) {
                val members = sharedAutoMembers(group)
                val outcome = sharedEncoderAuto.tick(member.id, now, members, output.encodedOutputSnapshot(),
                    requestedBitrateTargets.getValue(member.id), manualBitrateTargets.getValue(member.id),
                    activeProfile.quality, activeProfile.fps, enabled,
                    clock = { android.os.SystemClock.elapsedRealtime() }, validate = { target ->
                        val current = sharedAutoMembers(group)
                        val matching = current.size == members.size && current.zip(members).all { (fresh, old) ->
                            fresh.id == old.id && fresh.observation?.live == true && fresh.observation.captureHealthy &&
                                old.observation != null && fresh.observation.generation == old.observation.generation
                        }
                        val increasing = target > manualBitrateTargets.getValue(member.id)
                        val at = android.os.SystemClock.elapsedRealtime()
                        !released.get() && running.get() && outputs[member.id] === output && groupAlive(member.id) && matching &&
                            if (increasing) sharedEncoderAuto.clearForIncrease(member.id, at, current)
                            else sharedEncoderAuto.clearForDecrease(member.id, at, current)
                    }) { target -> output.setVideoBitrate(target) }
                if (outcome.submitted && outcome.target != null) manualBitrateTargets[member.id] = outcome.target
                if (outcome.notify) results[member.id] = outcome
                continue
            }
            val observation = autoObservation(member.id, output)
            val outcome = independentAuto.tick(member.id, now, observation,
                requestedBitrateTargets.getValue(member.id), manualBitrateTargets.getValue(member.id),
                activeProfile.quality, activeProfile.fps, enabled,
                clock = { android.os.SystemClock.elapsedRealtime() }, validate = { target ->
                    val current = autoObservation(member.id, output)
                    val increasing = target > manualBitrateTargets.getValue(member.id)
                    val at = android.os.SystemClock.elapsedRealtime()
                    !released.get() && running.get() && outputs[member.id] === output && current?.live == true && current.captureHealthy &&
                        observation != null && current.generation == observation.generation &&
                        if (increasing) independentAuto.clearForIncrease(member.id, at, current)
                        else independentAuto.clearForDecrease(member.id, at, current)
                }) { target -> output.setVideoBitrate(target) }
            if (outcome.submitted && outcome.target != null) manualBitrateTargets[member.id] = outcome.target
            if (outcome.notify) results[member.id] = outcome
        }
        observeMediaGraphTransactions(now)
        return results
    }

    /**
     * Fill honest session-scoped Smart Auto evidence from the live engine state.
     * Bounded (one bounded pass, once per cadence) — callers must NOT call per frame.
     * Audio evidence is retained only from the last workload sweep; streaming window
     * evidence is deliberately left UNKNOWN here (the render thread owns that evidence).
     */
    @Synchronized
    fun smartAutoInputs(nowMs: Long, ins: RuntimeAdaptationBridge.Inputs) {
        if (!running.get() || released.get()) return
        val groups = encodeGroups
        var configuredPx = 0L
        var totalMeasuredPx = 0L
        var freshHealthy = 0
        var unmeasured = 0
        var degraded = 0
        var stale = 0
        var failed = 0
        var groupCount = 0
        var destinationCount = 0
        var allFresh = true
        var latestWindowEndMs = -1L
        for (group in groups) {
            val leader = group.first().id
            val members = synchronized(frameLock) { group.map { it.id } }
            val open = members.filter { state.byId(it)?.state?.isTerminal == false }
            val anyFailed = members.any { state.byId(it)?.state == PipelineState.FAILED }
            val allStopped = open.isEmpty() && members.all { state.byId(it)?.state == PipelineState.STOPPED }
            if (allStopped) continue
            groupCount++
            destinationCount += open.size
            // A group whose members have all failed is honestly FAILED — counted as such,
            // never hidden behind the remaining window or the healthy siblings.
            if (open.isEmpty() && anyFailed) {
                failed++
                allFresh = false
                continue
            }
            val (w, h) = group.first().profile.dimensions()
            val snapped = com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules.snapFps(group.first().profile.fps)
            configuredPx += w.toLong() * h * snapped
            val liveLeaderOutput = outputs[leader]
            val liveConfigKey = liveLeaderOutput?.currentEncoderConfigKey()
            val liveGeneration = liveLeaderOutput?.currentEncoderGeneration()
            val backpressured = currentGroupBackpressured[leader] == true
            var classification = MultistreamHealth.classify(
                currentHealthWindows[leader],
                nowMs,
                liveConfigKey,
                liveGeneration,
                backpressured,
                memberFailed = false
            )
            // A failed sibling means this group is never FULLY healthy — cap the
            // honest classification at OBSERVING (never HEALTHY) so healthy siblings
            // are not inflated by degraded ones.
            if (anyFailed && classification == GroupHealth.HEALTHY) classification = GroupHealth.OBSERVING
            val window = currentHealthWindows[leader]
            when (classification) {
                GroupHealth.HEALTHY -> {
                    freshHealthy++
                    totalMeasuredPx += w.toLong() * h * (window!!.frames * 1000L / window.windowMs).coerceIn(1L, 120L)
                    if (window.measuredAtMs > latestWindowEndMs) latestWindowEndMs = window.measuredAtMs
                }
                GroupHealth.OBSERVING, GroupHealth.CONSTRAINED, GroupHealth.CRITICAL -> {
                    degraded++
                    if (window != null && window.measuredAtMs > latestWindowEndMs) latestWindowEndMs = window.measuredAtMs
                    allFresh = false
                }
                GroupHealth.STALE -> {
                    stale++
                    if (window != null && window.measuredAtMs > latestWindowEndMs) latestWindowEndMs = window.measuredAtMs
                    allFresh = false
                }
                GroupHealth.FAILED -> {
                    failed++
                    allFresh = false
                }
                GroupHealth.UNKNOWN -> {
                    unmeasured++
                    allFresh = false
                }
            }
        }
        ins.groupCount = groupCount
        ins.destinationCount = destinationCount
        ins.freshHealthyCount = freshHealthy
        ins.unmeasuredCount = unmeasured
        ins.degradedCount = degraded
        ins.staleCount = stale
        ins.failedCount = failed
        ins.configuredPixelsPerSecond = configuredPx
        ins.freshMeasuredPixelsPerSecond = if (allFresh && freshHealthy == groupCount && groupCount > 0) totalMeasuredPx else null
        ins.multistreamHasEvidence = groupCount > 0
        ins.multistreamMeasuredAtMs = if (latestWindowEndMs >= 0L) latestWindowEndMs else null
        // Resource-retirement capacity — informational only; NOT active destination
        // reservations. Phase 08 destination reservations are owned by the service's
        // JoinReservationRegistry (see RuntimeAdaptationBridge.Inputs.reservationHeld).
        ins.retirementReservedSlots = retirementCoordinator.reservedSlots()

        val active = mediaGraphTransactions.snapshot().values.filter {
            it.state != MediaGraphTransaction.State.COMMITTED_DOWNSTREAM_VERIFIED &&
                it.state != MediaGraphTransaction.State.ROLLED_BACK_VERIFIED &&
                it.state != MediaGraphTransaction.State.ABORTED_PREPARE_FAILED &&
                it.state != MediaGraphTransaction.State.REJECTED_CONSTRAINTS &&
                it.state != MediaGraphTransaction.State.REJECTED_UNSUPPORTED &&
                it.state != MediaGraphTransaction.State.SUPERSEDED_OR_EXPIRED
        }
        val chosen = active.firstOrNull { it.state == MediaGraphTransaction.State.ROLLBACK_UNVERIFIED } ?: active.firstOrNull()
        if (chosen != null) {
            ins.transactionInFlight = true
            ins.transactionGroupId = chosen.groupId
            ins.transactionState = chosen.state.name
            ins.transactionUpdatedAtMs = maxOf(chosen.startedAtMs, chosen.switchedAtMs ?: chosen.startedAtMs)
        }
        val (audioState, audioAtMs) = currentAudioState()
        ins.audioState = audioState
        ins.audioAtMs = audioAtMs
    }

    data class ManualBitrateResult(val submittedMembers: Map<String, Int>, val belowFloorMembers: Map<String, Int>)

    /** A manual request produces at most one command per actual encoder group.
     * Incompatible ceilings are reported per destination, not raised. */
    fun setVideoBitrate(requestedBps: Int): ManualBitrateResult {
        val now = android.os.SystemClock.elapsedRealtime()
        val groups = encodeGroups.filter { group -> groupAlive(group.first().id) && outputs[group.first().id] != null }
        // Bind each command to its codec owner and every active dependent
        // destination. A replacement with the same local sender generation is
        // still a different owner and must never receive the old command.
        fun members(group: List<EncoderGroupPlan.Member>): List<EncoderGroupMembershipFence.Member<OutputPipeline>>? {
            val currentState = state
            val active = group.filter { currentState.byId(it.id)?.state?.isTerminal == false }
            if (active.isEmpty()) return null
            return active.map { member ->
                val output = outputs[member.id] ?: return null
                EncoderGroupMembershipFence.Member(member.id, output, output.currentGeneration())
            }
        }
        val owners = groups.associate { it.first().id to outputs[it.first().id] }
        val membership = groups.associate { it.first().id to members(it) }
        val belowFloor = linkedMapOf<String, Int>()
        val requests = groups.mapNotNull { group ->
            val member = group.first()
            val activeProfile = activeGroupProfile(member.id)
            val target = BitratePolicy.manualTargetOrNull(activeProfile.quality, activeProfile.fps, requestedBps)
            if (target == null) {
                val floor = BitratePolicy.rangeFor(activeProfile.quality, activeProfile.fps).minBps
                group.filter { state.byId(it.id)?.state?.isTerminal == false }.forEach { belowFloor[it.id] = floor }
                return@mapNotNull null
            }
            val activeMembers = membership[member.id] ?: return@mapNotNull null
            if (owners[member.id] == null) return@mapNotNull null
            AsiManualBitrateActuation.Group(AsiCoordinator.ManualBitrateRequest(member.id,
                target,
                manualBitrateTargets[member.id], sharesNetworkEncoder = false),
                activeMembers.map { it.id })
        }
        requests.forEach { requestedBitrateTargets[it.request.groupId] = it.request.requestedBps }
        val result = AsiManualBitrateActuation.apply(now, asi, requests, clock = { android.os.SystemClock.elapsedRealtime() },
            validate = { id, target ->
                val group = groupFor(id)
                val previous = manualBitrateTargets[id]
                val increasing = previous != null && (target > previous || asi.isBitrateTargetUncertain(id))
                val networkClear = if (!increasing) true else if (group.size > 1) sharedEncoderAuto.clearForIncrease(
                    id, android.os.SystemClock.elapsedRealtime(), sharedAutoMembers(group)) else {
                    val current = autoObservation(id, outputs[id])
                    independentAuto.clearForIncrease(id, android.os.SystemClock.elapsedRealtime(), current)
                }
                previous != null && !released.get() && running.get() && groupAlive(id) && networkClear &&
                    owners[id] != null && outputs[id] === owners[id] &&
                    EncoderGroupMembershipFence.current(membership[id], members(group))
            }) { id, target -> owners[id]?.setVideoBitrate(target) == true }
        manualBitrateTargets.putAll(result.submittedGroups)
        result.submittedGroups.forEach { (id, target) ->
            asi.noteIndependentManualSubmission(id, android.os.SystemClock.elapsedRealtime(), target)
        }
        return ManualBitrateResult(result.submittedMembers, belowFloor)
    }

    /** Deliver worker failures on the render owner, serialized with presenter
     * adoption/removal. A retired worker cannot fail a replacement. */
    private fun postPresenterFailure(groupId: String, token: Any) {
        captureCommands.submitIfCurrent(
            isCurrent = { running.get() && !released.get() && synchronized(frameLock) {
                pipelines.any { it.id == groupId && it.presenterToken === token }
            } },
            action = { for (member in groupFor(groupId)) outputFaulted(member.id, "presenter failed", EncoderFailureCategory.INTERNAL) }
        )
        synchronized(frameAvailableLock) { frameAvailableLock.notifyAll() }
    }

    /** Codec identity is checked when this event runs, not only when the
     * drain detected the error; a replacement may have won in between. */
    private fun postEncoderFailure(owner: OutputPipeline, generation: Long, message: String,
        category: EncoderFailureCategory = EncoderFailureCategory.DRAIN_ERROR) {
        captureCommands.submitIfCurrent(
            isCurrent = { running.get() && !released.get() && outputs[owner.id] === owner &&
                owner.currentEncoderGeneration() == generation },
            action = { outputFaulted(owner.id, message, category) }
        )
        synchronized(frameAvailableLock) { frameAvailableLock.notifyAll() }
    }

    private fun bringUp(input: PipelineInput, sourceWidth: Int, sourceHeight: Int) {
        val (outW, outH) = input.profile.dimensions()
        val resolution = OutputTransform.resolveFor(sourceWidth, sourceHeight, input.profile)
        if (resolution !is OutputTransform.Result.Success) {
            // Plan-time geometry/config refusal: not an encoder fault. Routed through the
            // failure-classification path so the honest category (INTERNAL — a refusal, not
            // a drain or init failure) is preserved and no recovery evidence is fabricated.
            val reason = (resolution as OutputTransform.Result.Failure).rejection
            Log.e(TAG, sanitizeDiagnosticText("[${input.id}] transform refused: ${reason.message()}"))
            outputFaulted(input.id, "transform refused: ${reason.message()}", EncoderFailureCategory.INTERNAL)
            return
        }
        val placement = resolution.placement

        val output = OutputPipeline(
            id = input.id,
            label = input.label,
            width = outW,
            height = outH,
            fps = com.jubersaleem.mobilegamingstreamer.destinations
                .DestinationProfileRules.snapFps(input.profile.fps),
            bitrateBps = input.profile.effectiveVideoBitrateKbps() * 1000,
            encoderName = admittedEncoders.getValue(groupFor(input.id).first().id),
            transport = pipelineTransport(input.id),
            onFatal = { message, category -> outputFaulted(input.id, message, category) },
            onEncoderFatal = { owner, generation, message, category -> postEncoderFailure(owner, generation, message, category) },
            onMediaSent = { generation -> promoteToLive(input.id, generation) },
            onMeasuredBitrate = { bps -> callbacks.onPipelineBitrate(input.id, bps) },
            requestedIframeSeconds = input.iframeSeconds,
            audioSampleRate = audioSampleRate,
            audioStereo = audioStereo,
            diagnosticLane = inputs.indexOf(input) + 1,
            onVideoFormat = { generation, width, height, error -> callbacks.onVideoFormat(input.id, generation, width, height, error) },
            lineageSessionId = asi.sessionId
        )

        val leader = groupFor(input.id).first().id
        if (leader != input.id) {
            val parent = outputs[leader]
            if (parent == null) {
                output.releaseWith(retirementCoordinator).join()
                outputFaulted(input.id, "shared encoder leader unavailable", EncoderFailureCategory.INIT_FAILURE)
                return
            }
            parent.attachConsumer(output)
            outputs[input.id] = output
            connectPipeline(input, output)
            return
        }

        val encoderSurface = output.startEncoder()
        if (encoderSurface == null) {
            // Honest, explicit failure for THIS pipeline only. No silent
            // downgrade to a smaller size, and the sibling is untouched.
            Log.e(TAG, "[${input.id}] encoder unavailable at ${outW}x$outH")
            output.releaseWith(retirementCoordinator).join()
            outputFaulted(input.id, "encoder unavailable at ${outW}x$outH", EncoderFailureCategory.INIT_FAILURE)
            return
        }

        val windowSurface = EGL14.eglCreateWindowSurface(
            eglDisplay, eglConfig, encoderSurface, intArrayOf(EGL14.EGL_NONE), 0
        )
        if (windowSurface == null || windowSurface == EGL14.EGL_NO_SURFACE) {
            Log.e(TAG, "[${input.id}] eglCreateWindowSurface failed")
            output.releaseWith(retirementCoordinator).join()
            outputFaulted(input.id, "eglCreateWindowSurface failed", EncoderFailureCategory.INIT_FAILURE)
            return
        }

        val presenterToken = Any()
        val presenterEncoderGeneration = output.currentEncoderGeneration()
        val presentation = try {
            IsolatedEncoderSurface(eglDisplay, checkNotNull(eglConfig), eglContext, windowSurface, outW, outH,
                onPresented = { pts ->
                    if (output.presentedLineage(pts, presenterEncoderGeneration))
                        Probe.record(Probe.Stage.ENCODER_INPUT, lane = output.diagnosticLane, ptsNs = pts)
                }, onFailure = {
                    postPresenterFailure(input.id, presenterToken)
                }, diagnosticLane = output.diagnosticLane)
        } catch (error: Exception) {
            output.releaseWith(retirementCoordinator).join()
            outputFaulted(input.id, "presenter surface failed (${error.javaClass.simpleName})", EncoderFailureCategory.INIT_FAILURE)
            return
        }
        val pipeline = Pipeline(
            id = input.id, label = input.label, profile = input.profile,
            url = input.url, output = output, presentation = presentation, presenterToken = presenterToken,
            placement = placement, sourceWidth = sourceWidth, sourceHeight = sourceHeight
        )
        val registered = synchronized(stateLock) {
            if (released.get() || !running.get()) {
                false
            } else {
                outputs[input.id] = output
                synchronized(frameLock) { pipelines.add(pipeline); pipelineTopologyVersion++ }
                true
            }
        }
        if (!registered) {
            presentation.retireProducer()
            output.releaseWith(retirementCoordinator, presentation).join()
            return
        }
        connectPipeline(input, output)
    }

    private fun connectPipeline(input: PipelineInput, output: OutputPipeline) {
        output.connect(input.url)
        synchronized(stateLock) {
            // Connection callbacks may already have installed the media deadline.
            if (!released.get() && state.byId(input.id)?.state == PipelineState.STARTING) {
                val generation = output.currentGeneration()
                scheduleLocked(input.id, OutputReconnectPolicy.ATTEMPT_TIMEOUT_MS) {
                    attemptTimedOut(input.id, generation)
                }
            }
        }
    }

    // ---- transport generations and independent recovery -----------------
    // Each output reconnects on its own. A sibling is never touched. Every
    // event arrives tagged with the generation that produced it, and a
    // superseded generation is discarded under [stateLock], so a late callback
    // from an old connection cannot act on the replacement.

    /** One pending timer per output: a retry delay, or an attempt's watchdog. Guarded by [stateLock]. */
    private val timers = HashMap<String, ScheduledFuture<*>>()
    /** Bounded local wait for a profile switch; guarded by stateLock. */
    private val transitionWaitSince = HashMap<String, Long>()

    /** Created on first recovery; shut down with the engine. Guarded by [stateLock]. */
    private var scheduler: ScheduledExecutorService? = null

    private sealed interface LossOutcome {
        data class Retrying(val attempt: Int, val reason: FailureReason) : LossOutcome
        data class Failed(val reason: FailureReason) : LossOutcome
    }

    private fun pipelineTransport(id: String): OutputPipeline.TransportListener =
        object : OutputPipeline.TransportListener {
            override fun onTransportConnected(generation: Long) {
                transportConnected(id, generation)
            }

            override fun onTransportLost(generation: Long, reason: FailureReason, detail: String) {
                transportLost(id, generation, reason, detail)
            }
        }

    private fun transportConnected(id: String, generation: Long) {
        if (released.get()) return
        val accepted = synchronized(stateLock) {
            val output = outputs[id]
            val before = state.byId(id)?.state
            val current = output != null && output.currentGeneration() == generation
            val connectable = before == PipelineState.STARTING || before == PipelineState.RECONNECTING
            if (current && connectable) {
                cancelTimerLocked(id)
                state = state.onConnected(id)
                // A successful publish handshake is not proof of media delivery.
                // Bound CONNECTED too, including after a reconnect.
                scheduleLocked(id, OutputReconnectPolicy.ATTEMPT_TIMEOUT_MS) {
                    attemptTimedOut(id, generation)
                }
                true
            } else {
                false
            }
        }
        if (!accepted) return
        Log.i(TAG, "[$id] transport connected")
        // Audio is declared on this transport before any media follows it.
        val output = synchronized(stateLock) { outputs[id] }
        if (output != null) sendAudioConfigTo(id, output)
    }

    /**
     * The transport of [generation] was lost or refused. At startup and afterwards, a
     * recoverable loss is retried within a bounded budget, and a permanent one
     * fails the output.
     */
    private fun transportLost(
        id: String, generation: Long, reason: FailureReason, detail: String,
        onlyIfNoMedia: Boolean = false
    ) {
        if (released.get()) return
        val (outcome, target, superseded) = synchronized(stateLock) {
            val target = outputs[id] ?: return
            // Only the current generation may act. A superseded one is already accounted for.
            if (target.currentGeneration() != generation) return
            val before = state.byId(id)?.state ?: return
            // Deadline and media callbacks can race. Resolve that under the SAME lock.
            if (onlyIfNoMedia && before == PipelineState.LIVE) return
            if (onlyIfNoMedia) {
                val defer = CaptureMediaDeadline.deferMs(before, captureSuspended, hasLatchedFrame,
                    captureResumedAtMs, android.os.SystemClock.elapsedRealtime(), OutputReconnectPolicy.ATTEMPT_TIMEOUT_MS)
                if (defer > 0) {
                    scheduleLocked(id, defer) { attemptTimedOut(id, generation) }
                    return
                }
            }
            when (before) {
                PipelineState.STARTING, PipelineState.CONNECTED, PipelineState.LIVE, PipelineState.RECONNECTING -> {
                    val old = target.supersedeTransport()
                    cancelTimerLocked(id)
                    val used = state.byId(id)?.reconnectAttempts ?: 0
                    when (val decision = OutputReconnectPolicy.decide(reason, used)) {
                        is OutputReconnectPolicy.Decision.Retry -> {
                            state = state.beginReconnect(id, reason)
                            scheduleLocked(id, decision.delayMs) { attemptReconnect(id) }
                            Triple(LossOutcome.Retrying(decision.attempt, reason), target, old)
                        }
                        is OutputReconnectPolicy.Decision.GiveUp -> {
                            state = state.fail(id, reason)
                            Triple(LossOutcome.Failed(reason), target, old)
                        }
                    }
                }
                else -> return
            }
        }
        // The socket is closed outside the lock: a close may join a thread that
        // is itself waiting on these locks.
        target.closeTransport(superseded)
        Log.w(TAG, sanitizeDiagnosticText("[$id] transport lost ($reason): $detail"))
        when (outcome) {
            is LossOutcome.Retrying -> callbacks.onPipelineReconnecting(id, outcome.attempt, outcome.reason)
            is LossOutcome.Failed -> callbacks.onPipelineFailed(id, outcome.reason)
        }
    }

    // Reuse the existing recovery scheduler; no second executor or codec poller.
    private val progressWatchdogs = HashMap<String, OutputProgressWatchdog>()

    private fun armProgressWatchdog() {
        synchronized(stateLock) {
            if (released.get() || !running.get()) return
            scheduleLocked("__socket_progress__", 5_000L) {
                try {
                    if (captureSuspended) {
                        progressWatchdogs.clear()
                        return@scheduleLocked
                    }
                    val liveOutputs = synchronized(stateLock) {
                        outputs.filterKeys { state.byId(it)?.state == PipelineState.LIVE }.toList()
                    }
                    // Prune watchdogs for outputs that are no longer LIVE.
                    progressWatchdogs.keys.retainAll(liveOutputs.map { it.first }.toSet())
                    val nowVideoClockMs = android.os.SystemClock.elapsedRealtime()
                    for ((id, output) in liveOutputs) {
                        val progress = output.videoDeliveryProgress() ?: continue
                        val verdict = progressWatchdogs.getOrPut(id) { OutputProgressWatchdog() }
                            .stalled(progress.first, progress.second, progress.third, nowVideoClockMs)
                        // Only a video stall triggers video recovery; audio-only
                        // stalls are reported separately and never mask video.
                        if (verdict.videoStalled) transportLost(id, progress.first, FailureReason.TRANSPORT_FAILED,
                            "no socket video write for ${VideoStallDetector.DEFAULT_STALL_MS / 1000} seconds")
                    }
                } finally {
                    armProgressWatchdog()
                }
            }
        }
    }

    /** Timer task: begin one reconnect attempt, on the SAME endpoint, after its backoff. */
    private fun attemptReconnect(id: String) {
        if (released.get()) return
        // Decide and mark the attempt under the lock; connect outside it. A
        // connect can block on the network, and holding stateLock across it
        // would stall the sender threads and every other output's transitions.
        val (target, url, attempt) = synchronized(stateLock) {
            timers.remove(id)
            val target = outputs[id] ?: return
            val url = inputs.firstOrNull { it.id == id }?.url ?: return
            // Stop, session end, or a recovery already in progress all cancel this attempt.
            if (state.byId(id)?.state != PipelineState.RECONNECTING) return
            state = state.reconnectAttemptStarted(id)
            Triple(target, url, state.byId(id)?.reconnectAttempts ?: return)
        }
        val priorGeneration = target.currentGeneration()
        val generation = target.openTransport(url)
        if (generation == OutputPipeline.TRANSPORT_TRANSITION_BUSY) {
            val expired = synchronized(stateLock) {
                val current = state.byId(id)
                if (released.get() || outputs[id] !== target || current?.state != PipelineState.RECONNECTING ||
                    current.reconnectAttempts != attempt || target.currentGeneration() != priorGeneration) false
                else {
                    state = state.reconnectAttemptDeferred(id)
                    val now = android.os.SystemClock.elapsedRealtime()
                    val since = transitionWaitSince.getOrPut(id) { now }
                    if (now - since >= OutputReconnectPolicy.ATTEMPT_TIMEOUT_MS) {
                        transitionWaitSince.remove(id)
                        true
                    } else {
                        scheduleLocked(id, 500L) { attemptReconnect(id) }
                        false
                    }
                }
            }
            // Reconnect expiry: a transport failure, not an encoder fault. The honest
            // reason is TRANSPORT_FAILED and the expectedReconnect fence must be kept
            // verbatim — only an output still RECONNECTING on this target/generation can
            // fail here. The failure never feeds encoder-recovery bookkeeping (a
            // transport reconnect is owned by the reconnect path, not the codec path).
            if (expired) failOutput(id, FailureReason.TRANSPORT_FAILED, target to priorGeneration)
            return
        }
        synchronized(stateLock) { transitionWaitSince.remove(id) }
        if (generation == OutputPipeline.NO_TRANSPORT) return
        synchronized(stateLock) {
            // The watchdog arms only if this generation is still current and the
            // output is still reconnecting. A synchronous connect failure has
            // already superseded it, and a stop or session end cancels it.
            if (target.currentGeneration() == generation &&
                state.byId(id)?.state == PipelineState.RECONNECTING
            ) {
                scheduleLocked(id, OutputReconnectPolicy.ATTEMPT_TIMEOUT_MS) {
                    attemptTimedOut(id, generation)
                }
            }
        }
    }

    /** Watchdog: an attempt that has not connected in time counts as a failed attempt. */
    private fun attemptTimedOut(id: String, generation: Long) {
        synchronized(stateLock) {
            val target = outputs[id] ?: return
            if (target.currentGeneration() != generation) return
            val current = state.byId(id)?.state
            if (current == PipelineState.LIVE || current == null || current.isTerminal) return
            val defer = CaptureMediaDeadline.deferMs(current, captureSuspended, hasLatchedFrame,
                captureResumedAtMs, android.os.SystemClock.elapsedRealtime(), OutputReconnectPolicy.ATTEMPT_TIMEOUT_MS)
            if (defer > 0) {
                scheduleLocked(id, defer) { attemptTimedOut(id, generation) }
                return
            }
        }
        transportLost(id, generation, FailureReason.TRANSPORT_FAILED,
            "connection/media deadline exceeded", onlyIfNoMedia = true)
    }

    /** Caller holds [stateLock]. Replaces any pending timer for [id]. */
    private fun scheduleLocked(id: String, delayMs: Long, task: () -> Unit) {
        timers.remove(id)?.cancel(false)
        val pool = scheduler ?: Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "MGS-dual-recovery").apply { isDaemon = true }
        }.also { scheduler = it }
        try {
            timers[id] = pool.schedule(
                Runnable {
                    try {
                        task()
                    } catch (error: Throwable) {
                        Log.e(TAG, sanitizeDiagnosticText("[$id] recovery task failed") + " (" + error.javaClass.simpleName + ")")
                    }
                },
                delayMs,
                TimeUnit.MILLISECONDS
            )
        } catch (_: RejectedExecutionException) {
            // Engine already shut down: nothing may be scheduled.
        }
    }

    /** Caller holds [stateLock]. */
    private fun cancelTimerLocked(id: String) {
        timers.remove(id)?.cancel(false)
    }

    /**
     * One output failed for good. It is marked FAILED, its recovery timer is
     * cancelled, and its transport stops sending. Its siblings are untouched.
     * Callbacks fire after the lock is released.
     */
    private fun failOutput(id: String, reason: FailureReason,
        expectedReconnect: Pair<OutputPipeline, Long>? = null) {
        if (released.get()) return
        val (target, superseded) = synchronized(stateLock) {
            val before = state.byId(id)?.state
            if (before == null || !before.isActive) return
            val target = outputs[id]
            if (expectedReconnect != null && (before != PipelineState.RECONNECTING ||
                    target == null || target !== expectedReconnect.first ||
                    target.currentGeneration() != expectedReconnect.second)) return
            val old = target?.supersedeTransport()
            cancelTimerLocked(id)
            state = state.fail(id, reason)
            Pair(target, old)
        }
        if (target != null && superseded != null) {
            if (Thread.currentThread() === renderThread) {
                Thread({ target.closeTransport(superseded) }, "MGS-close-$id")
                    .apply { isDaemon = true; start() }
            } else {
                target.closeTransport(superseded)
            }
        }
        callbacks.onPipelineFailed(id, reason)
    }

    /** GL owner only, after detaching the old display. Releasing the old
     * SurfaceTexture abandons its BufferQueue, so an old delayed notification
     * cannot be mistaken for a frame from a newly authorized producer. */
    /** Publish the new consumer fence and arrival boundary AFTER the producer
     * has accepted the replacement Surface, so no pre-swap callback can be
     * mistaken for a fresh post-resize frame. */
    private fun publishCaptureFence(texture: SurfaceTexture) {
        synchronized(frameAvailableLock) {
            captureConsumerFence.replace(texture)
            captureReadiness.resizing(captureArrivals.get())
            frameAvailable = false
        }
    }
    private fun replaceCaptureSurface(width: Int, height: Int, publishFence: Boolean = true): SurfaceTexture {
        // Every new SurfaceTexture/queue is a new capture producer epoch, even
        // when dimensions are unchanged (reattach or recovery rebind).
        captureGeneration.incrementAndGet()
        val oldTexture = surfaceTexture
        synchronized(frameAvailableLock) {
            surfaceTexture = null
            captureConsumerFence.replace(null)
            frameAvailable = false
            captureReadiness.resizing(captureArrivals.get())
        }
        oldTexture?.setOnFrameAvailableListener(null)
        captureSurface?.release()
        captureSurface = null
        oldTexture?.release()
        val texture = SurfaceTexture(sharedTextureId)
        texture.setDefaultBufferSize(width, height)
        val events = checkNotNull(captureEvents)
        texture.setOnFrameAvailableListener({
            synchronized(frameAvailableLock) {
                if (!captureConsumerFence.accepts(texture) || !running.get() || captureSuspended) return@setOnFrameAvailableListener
                Probe.record(Probe.Stage.CAPTURE_ARRIVAL)
                captureArrivals.incrementAndGet()
                lastCaptureArrivalMs = android.os.SystemClock.elapsedRealtime()
                frameAvailable = true
                frameAvailableLock.notifyAll()
            }
        }, android.os.Handler(events.looper))
        captureSurface = Surface(texture)
        synchronized(frameAvailableLock) { surfaceTexture = texture }
        if (publishFence) publishCaptureFence(texture)
        return texture
    }

    /** Retains output codecs, destinations and audio encoder; native work is
     * serialized on the EGL owner. Queued attaches are rejected on release. */
    fun suspendCapture(): java.util.concurrent.CompletableFuture<Boolean> {
        markCaptureSuspended(true)
        val result = captureCommands.submit {
            if (!running.get() || released.get()) false else {
                hasLatchedFrame = false
                captureGeneration.incrementAndGet()
                synchronized(frameLock) { pipelines.forEach { it.presentation.invalidate() } }
                captureHealthName = "INTERRUPTED"
                capturedContentVisible = null
                unregisterResizeCallback()
                captureSizes.clear()
                virtualDisplay?.release()
                virtualDisplay = null
                mediaProjection = null
                true
            }
        }
        synchronized(frameAvailableLock) { frameAvailableLock.notifyAll() }
        return result
    }

    fun attachCapture(projection: android.media.projection.MediaProjection): java.util.concurrent.CompletableFuture<Boolean> {
        val result = captureCommands.submit {
            if (!running.get() || released.get() || !captureSuspended || virtualDisplay != null) false
            else {
                mediaProjection = projection
                try {
                    replaceCaptureSurface(sourceWidth, sourceHeight)
                    // Android 14+ requires callback registration before creating
                    // the ONE VirtualDisplay belonging to this new consent.
                    registerResizeCallback(projection)
                    captureResetRequested = true
                    markCaptureSuspended(false) // listener must accept the producer's first frame
                    if (!createVirtualDisplay()) {
                        markCaptureSuspended(true)
                        unregisterResizeCallback(); mediaProjection = null; false
                    } else true
                } catch (error: Throwable) {
                    markCaptureSuspended(true)
                    unregisterResizeCallback(); mediaProjection = null
                    virtualDisplay?.release(); virtualDisplay = null
                    throw error
                }
            }
        }
        synchronized(frameAvailableLock) { frameAvailableLock.notifyAll() }
        return result
    }

    private fun renderLoop() {
        var frames = 0L
        var everCaptured = false
        var videoRevision = com.arcstream.studio.engine.VideoFrameProvider.frameRevision
        // Render-thread only. See the presentation block below.
        hasLatchedFrame = false
        var freshness = CaptureFreshnessDeadline(android.os.SystemClock.elapsedRealtime())
        var resizeRecovery = CaptureResizeRecovery()
        var frameHealth = CaptureFrameHealth(android.os.SystemClock.elapsedRealtime())
        val captureCadence = CaptureCadenceTracker()
        var reportedProjection: Any? = null
        var lastRejectedCaptureEventMs = Long.MIN_VALUE
        var acceptedCaptureSequence = 0L
        var acceptedProducerTimestampNs = 0L
        // Same monotonic clock as DeliveryStats, taken only after actual acquisition.
        var acceptedCaptureAtSocketMs = -1L
        var acceptedCaptureAtSocketNs = 0L
        var captureProvenanceKnown = false
        // Last presentation per output id. Each output is paced to its own frame rate.
        val outputClocks = activeOutputClocks
        outputClocks.clear()
        val continuousOutputs = HashSet<String>()
        // Scene-continuous decisions are immutable while the scene revision and
        // topology are unchanged; rebuilding them every frame re-scans the scene
        // sources and the inputs list per pipeline per frame for zero gain.
        val continuousSceneIds = HashSet<String>()
        var continuousSceneRevision = Long.MIN_VALUE
        var continuousSceneTopologyVersion = Long.MIN_VALUE
        val duePipelines = ArrayList<Pipeline>() // render-owner confined; never escapes a frame
        val retirementChanges = RenderChangeGate<PipelineSet>()
        var windowStart = android.os.SystemClock.elapsedRealtime()
        while (running.get()) {
            captureCommands.runPending()
            nativePreview.retireDetached()
            // Retirement depends on immutable lifecycle and topology, not on
            // each video frame. Recheck immediately after either changes.
            if (retirementChanges.take(state, pipelineTopologyVersion)) retireTerminalPipelinesOnRenderThread()
            if (!running.get()) break
            if (captureResetRequested) {
                captureResetRequested = false
                freshness = CaptureFreshnessDeadline(android.os.SystemClock.elapsedRealtime())
                resizeRecovery = CaptureResizeRecovery()
                frameHealth = CaptureFrameHealth(android.os.SystemClock.elapsedRealtime())
                captureCadence.reset()
                captureSizeSettler.reset(sourceWidth, sourceHeight, android.os.SystemClock.elapsedRealtime())
                hasLatchedFrame = false
                captureProvenanceKnown = false
            }
            if (captureSuspended) {
                synchronized(frameAvailableLock) { if (running.get() && captureSuspended) frameAvailableLock.wait(100) }
                continue
            }
            if (applyPendingCaptureSize()) {
                captureProvenanceKnown = false
                freshness.resized(android.os.SystemClock.elapsedRealtime())
                resizeRecovery.resized()
                frameHealth.resizing()
                captureCadence.reset()
                // Fall through to acquisition/deadline evaluation even under a
                // continuous resize stream. An early continue here can starve
                // the watchdog indefinitely without ever acquiring a frame.
            }

            if (captureSuspended) continue
            val texture = surfaceTexture ?: break
            // 1. Wait for the producer (VirtualDisplay) to signal a frame.
            //    Bounded so teardown can always stop this thread.
            val waitAt = Probe.start()
            // A static scene is not an animation. Preserve the repeat floor,
            // but do not wake every8ms merely because a scene context exists.
            val activePipelines = snapshot()
            try {
                adaptSpeculativeWork(outputClocks, captureCadence)
            } catch (failure: OutputPacingActuation.Failed) {
                // executeWorkload has already fenced increases and marked the
                // affected groups uncertain. Do not silently kill rendering.
                Log.e(TAG, sanitizeDiagnosticText(
                    "Pacing application failed; controls restored=${failure.rollbackVerified}, media effect unknown"))
            }
            val activeVideo = com.arcstream.studio.engine.VideoFrameProvider.hasActiveVideo
            val sceneRevision = com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.programmeRevision
            val topologyVersion = pipelineTopologyVersion
            if (sceneRevision != continuousSceneRevision || topologyVersion != continuousSceneTopologyVersion) {
                continuousSceneRevision = sceneRevision
                continuousSceneTopologyVersion = topologyVersion
                continuousSceneIds.clear()
                for (pipeline in activePipelines) {
                    if (sceneNeedsContinuousFrames(pipeline.id)) continuousSceneIds.add(pipeline.id)
                }
            }
            continuousOutputs.clear()
            if (activeVideo) {
                for (pipeline in activePipelines) continuousOutputs.add(pipeline.id)
            } else {
                for (pipeline in activePipelines) {
                    // A completed transition never bumps programmeRevision; a per-frame volatile
                    // presence check keeps a static scene from staying continuous indefinitely.
                    if (pipeline.id in continuousSceneIds ||
                        com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.hasTransition(pipeline.profile.sceneId)) {
                        continuousOutputs.add(pipeline.id)
                    }
                }
            }
            val wakeNowNs = com.pedro.common.TimeUtils.getCurrentTimeNano()
            val waitMs = activePipelines.minOfOrNull { pipeline ->
                outputClocks[pipeline.id]?.nextWakeDelayMs(wakeNowNs, pipeline.id in continuousOutputs)
                    ?: FRAME_WAIT_MS
            } ?: FRAME_WAIT_MS
            val observedCaptureArrival = synchronized(frameAvailableLock) {
                if (!frameAvailable && running.get()) {
                    try {
                        frameAvailableLock.wait(waitMs)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                    }
                }
                val arrival = if (frameAvailable) captureArrivals.get() else null
                frameAvailable = false
                arrival
            }
            val gotCaptureFrame = observedCaptureArrival != null
            Probe.record(Probe.Stage.RENDER_WAIT, waitAt)
            if (!running.get()) break
            if (captureSuspended) continue
            val nextVideoRevision = com.arcstream.studio.engine.VideoFrameProvider.frameRevision
            val gotFrame = gotCaptureFrame || nextVideoRevision != videoRevision
            videoRevision = nextVideoRevision

            // 2. A new capture frame is latched and presented. Without one, the
            //    last latched frame is presented again once the repeat interval
            //    has elapsed, so the encoders keep receiving input on a static
            //    screen. Never manufacture black video before the first capture frame.
            val nowNs = com.pedro.common.TimeUtils.getCurrentTimeNano()
            if (gotCaptureFrame) {
                try {
                    val latchAt = Probe.start()
                    texture.updateTexImage()
                    texture.getTransformMatrix(producerTextureTransform)
                    acceptedCaptureAtSocketNs = System.nanoTime()
                    captureAcquisitions.incrementAndGet()
                    lastProducerTimestampNs = texture.timestamp
                    Probe.record(Probe.Stage.CAPTURE_ACQUIRE, latchAt, ptsNs = texture.timestamp)
                } catch (error: Exception) {
                    captureEvent("latch_failed", "exception=${error.javaClass.simpleName} eglError=${EGL14.eglGetError()}")
                    if (!released.get()) {
                        markCaptureSuspended(true)
                        callbacks.onCaptureInterrupted(mediaProjection, "latch_failed")
                    }
                    continue
                }
                if (frameHealth.acquired(texture.timestamp, android.os.SystemClock.elapsedRealtime(),
                        captureReadiness.isPostResizeArrival(checkNotNull(observedCaptureArrival)))) {
                    captureCadence.acquired()
                    acceptedCaptureSequence++
                    acceptedProducerTimestampNs = texture.timestamp
                    acceptedCaptureAtSocketMs = android.os.SystemClock.elapsedRealtime()
                    captureProvenanceKnown = true
                    if (!hasLatchedFrame) {
                        captureResumedAtMs = android.os.SystemClock.elapsedRealtime()
                        captureEvent(if (everCaptured) "first_frame_after_resize" else "first_frame",
                            "producerTimestampNs=${texture.timestamp}")
                    }
                    hasLatchedFrame = true
                    everCaptured = true
                    freshness.acquired()
                    resizeRecovery.acquired()
                    mediaProjection?.let { projection ->
                        if (reportedProjection !== projection) {
                            reportedProjection = projection
                            callbacks.onCaptureFrame(projection)
                        }
                    }
                } else {
                    captureProvenanceKnown = false
                    // Release a queued old buffer so the producer can resume. It
                    // cannot satisfy the fresh-frame deadline or feed an encoder.
                    val rejectedAt = android.os.SystemClock.elapsedRealtime()
                    if (lastRejectedCaptureEventMs == Long.MIN_VALUE || rejectedAt - lastRejectedCaptureEventMs >= 1_000) {
                        lastRejectedCaptureEventMs = rejectedAt
                        captureEvent("pre_resize_buffer_drained", "observedArrival=$observedCaptureArrival")
                    }
                }
            }
            val health = frameHealth.tick(android.os.SystemClock.elapsedRealtime())
            if (captureHealthName != health.name) {
                captureHealthName = health.name
                asi.whileActive { ThermalWorkloadMonitor.publishCaptureHealth(health) }
                captureEvent("freshness_state", "state=$health repeatedTimestampNotFresh=true")
            }
            if (health == CaptureFrameHealth.State.STALLED) {
                captureEvent("producer_timestamp_stalled", "captureRecovery=fresh_consent_required")
                markCaptureSuspended(true)
                callbacks.onCaptureInterrupted(mediaProjection, "producer_timestamp_stalled")
                continue
            }
            // Synthetic black frames used to reach the encoder before capture produced
            // anything, and could satisfy transport LIVE proof. Wait for actual capture.
            if (!hasLatchedFrame) {
                val recovery = resizeRecovery.attempt(android.os.SystemClock.elapsedRealtime(), freshness.waitingSinceMs) {
                    val surface = captureSurface
                    val display = virtualDisplay
                    if (!running.get() || released.get() || surface == null || !surface.isValid || display == null) false
                    else {
                        // Detach before abandoning the old, potentially blocked
                        // BufferQueue. A new consumer on the same GL texture has
                        // no old queued buffers or accepted old notifications.
                        display.setSurface(null)
                        val texture = replaceCaptureSurface(sourceWidth, sourceHeight, publishFence = false)
                        display.setSurface(checkNotNull(captureSurface))
                        publishCaptureFence(texture)
                        true
                    }
                }
                if (recovery != CaptureResizeRecovery.Outcome.NOT_DUE)
                    captureEvent("resize_surface_rebind", "result=$recovery frameStillUnverified=true")
                if (freshness.timedOut(android.os.SystemClock.elapsedRealtime())) {
                    val reason = CaptureFrameGate.failureAfterWait(everCaptured)
                    captureEvent("frame_deadline", "failure=${reason.name} waitingSinceMs=${freshness.waitingSinceMs} " +
                        "captureRebindAttempted=${resizeRecovery.attempted} freshConsentRequired=true transportRetriesNotApplicable=true eglCurrent=${EGL14.eglGetCurrentContext() == eglContext}")
                    Log.e(TAG, sanitizeDiagnosticText(reason.describe()))
                    markCaptureSuspended(true)
                    callbacks.onCaptureInterrupted(mediaProjection, "frame_deadline_" + reason.name.lowercase())
                    continue
                }
                continue
            }
            // 2b. Each output is presented at its own configured frame rate. A
            //     new capture frame that arrives sooner than an output's period
            //     is skipped for that output only; the latch above keeps the
            //     newest content for its next due presentation.
            duePipelines.clear()
            var activeIndex = 0
            while (activeIndex < activePipelines.size) {
                val pipeline = activePipelines[activeIndex++]
                if ((outputClocks[pipeline.id] ?: OutputFrameClock(pipeline.output.currentFps()).also { outputClocks[pipeline.id] = it })
                    .take(nowNs, gotFrame || pipeline.id in continuousOutputs)) duePipelines.add(pipeline)
            }
            if (duePipelines.isEmpty()) continue

            // Constant-rate presentation time from EACH output's own ideal clock
            // deadline, never the jittered wake time and never a cross-output max.
            // Heterogeneous/adapted dual outputs (60 + 30, 45 + 30, ...) must not
            // mix grids into one shared PTS sequence: that created irregular PTS
            // steps, variable-rate H.264 timing and receiver stutter/macroblocks.
            var previewLagNs = Long.MIN_VALUE

            // 3. Present into every due pipeline with its own transform.
            var drewAny = false
            var allBroadcastSubmitted = true
            var dueIndex = 0
            while (dueIndex < duePipelines.size) {
                val pipeline = duePipelines[dueIndex++]
                val clock = outputClocks[pipeline.id]
                val ptsBefore = clock?.lastPts() ?: -1L
                val ptsNs = clock?.presentationNs(sessionEpochNs) ?: 0L
                // Rolling presentation lag compares this output's session-
                // relative media PTS to elapsed wall time on the render owner.
                previewLagNs = maxOf(previewLagNs, (nowNs - sessionEpochNs) - ptsNs)
                workloadOffers[pipeline.id] = (workloadOffers[pipeline.id] ?: 0L) + 1
                // Composition stays on its single owner. The codec window is NEVER
                // current here; bounded immutable RGBA slots cross to its EGL worker.
                var offered = false
                var submitted = false
                try {
                    EGL14.eglMakeCurrent(eglDisplay, scratchSurface, scratchSurface, eglContext)
                    offered = pipeline.output.offerLineage(ptsNs, captureGeneration.get(),
                        if (captureProvenanceKnown) acceptedCaptureSequence else 0,
                        if (captureProvenanceKnown) acceptedProducerTimestampNs else -1,
                        if (captureProvenanceKnown) acceptedCaptureAtSocketMs else -1)
                    val capturedAtNs = acceptedCaptureAtSocketNs.takeIf { it > 0L && captureProvenanceKnown }
                    submitted = pipeline.presentation.submit(ptsNs, capturedAtNs) {
                        val drawn = drawPipeline(pipeline)
                        if (drawn && offered) pipeline.output.renderedLineage(ptsNs,
                            referenceContext == null || sceneRenderer.sampledScreen)
                        drawn
                    }
                    if (submitted) {
                        workloadSubmissions[pipeline.id] = (workloadSubmissions[pipeline.id] ?: 0L) + 1
                        drewAny = true
                    } else {
                        allBroadcastSubmitted = false
                        // Refused lease / stale frame: roll back the uncommitted PTS so
                        // the retry stays on the exact constant-rate grid, and keep the
                        // producer frame pending for the next due tick.
                        clock?.rollbackPresentation(ptsBefore)
                        outputClocks[pipeline.id]?.restorePending()
                    }
                } catch (error: Exception) {
                    allBroadcastSubmitted = false
                    clock?.rollbackPresentation(ptsBefore)
                    outputFaulted(pipeline.id, "render failed (${error.javaClass.simpleName})", EncoderFailureCategory.INTERNAL)
                    Probe.record(Probe.Stage.STAGE_ERROR, lane = pipeline.output.diagnosticLane)
                } finally {
                    if (offered && !submitted) pipeline.output.cancelLineage(ptsNs)
                }
            }
            if (drewAny) frames++
            // Optional monitor yields to live broadcast: it never spends GL/fence
            // work on the render owner when an output was refused or the owner is
            // behind its ideal presentation deadline. Display-refresh cap unchanged.
            if (BroadcastPreviewYield.shouldDrawPreview(previewLagNs, allBroadcastSubmitted)) {
                nativePreview.draw(sharedTextureId, producerTextureTransform, sourceWidth, sourceHeight)
            } else {
                previewSkippedForBroadcast++
            }

            val now = android.os.SystemClock.elapsedRealtime()
            val elapsed = now - windowStart
            if (elapsed >= 1_000L) {
                val measuredFps = frames * 1000.0 / elapsed
                lastRenderFps = measuredFps
                callbacks.onRenderFps(measuredFps)
                frames = 0
                windowStart = now
            }
        }
    }

    /** Camera/GIF/transition frames must not depend on screen-share notifications.
     * Previously a static game screen reduced these sources to the 10fps repeat floor.
     * IMAGE is conservative: the provider can resolve the same kind to animated media.
     */
    private fun sceneNeedsContinuousFrames(id: String): Boolean {
        if (referenceContext == null) return false
        val input = inputs.firstOrNull { it.id == id } ?: return false
        if (com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.transition(input.profile.sceneId) != null) return true
        val scene = com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.programme(input.profile.sceneId)
        return scene.sources.any { layer ->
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

    /** Pre-34 full-display configuration changes have no content-size callback. */
    fun onDisplaySizeChanged(width: Int, height: Int) {
        if (released.get() || !running.get()) return
        captureSizes.offer(width, height)
        synchronized(frameAvailableLock) { frameAvailableLock.notifyAll() }
    }

    /** Runs exclusively on the EGL owner, before latching/drawing another frame. */
    private fun applyPendingCaptureSize(): Boolean {
        // A lone stable callback settles on a later tick; bursts that return to
        // the live size are discarded by the settler before any surface detach.
        captureSizeSettler.flush(android.os.SystemClock.elapsedRealtime())?.let { settled ->
            captureSizes.offer(settled.width, settled.height, CaptureSizeMailbox.Requester.PROJECTION_CONTENT)
        }
        val size = captureSizes.take() ?: return false
        if (!size.differsFrom(sourceWidth, sourceHeight)) return false
        if (!CaptureSizePolicy.requiresSurfaceRebind(sourceWidth, sourceHeight, size.width, size.height)) {
            // Same-orientation system-inset jitter: keep the attached producer
            // intact so gameplay and the phone never flash. UV sampling uses
            // normalized fractions, so framing stays identical.
            captureEvent("resize_ignored_inset_jitter",
                "requested=${size.width}x${size.height} applied=${sourceWidth}x${sourceHeight}")
            return false
        }
        val capture = virtualDisplay ?: return false
        // Android 34+ documented content-resize pattern: resize the
        // VirtualDisplay and atomically swap in a NEW SurfaceTexture/Surface
        // sized to the exact new bounds WITHOUT an intervening setSurface(null).
        // Nulling first guarantees a producer blackout (phone capture indicator
        // blink + blank gap in every live output), while resizing the OLD
        // SurfaceTexture in place risks presenting stale wrong-size buffers
        // from its existing BufferQueue (broken pixels / stuck capture). A fresh
        // queue has zero stale buffers; publish its consumer fence and arrival
        // boundary only AFTER setSurface so pre-swap callbacks are drained but
        // never presented. If the producer still fails to deliver a fresh frame,
        // the existing freshness-deadline resizeRecovery path remains bounded.
        hasLatchedFrame = false
        synchronized(frameLock) { pipelines.forEach { it.presentation.invalidate() } }
        captureEvent("resize_begin", "requested=${size.width}x${size.height} requester=${size.requester}")
        try {
            capture.resize(size.width, size.height, densityDpi)
            val texture = replaceCaptureSurface(size.width, size.height, publishFence = false)
            capture.setSurface(checkNotNull(captureSurface))
            publishCaptureFence(texture)
            sourceWidth = size.width
            sourceHeight = size.height
        } catch (error: Exception) {
            captureEvent("resize_surface_transition_failed", "exception=${error.javaClass.simpleName}")
            markCaptureSuspended(true)
            callbacks.onCaptureInterrupted(mediaProjection, "resize_surface_transition_failed")
            return false
        }
        captureSizeSettler.reset(size.width, size.height, android.os.SystemClock.elapsedRealtime())
        captureEvent("resize_applied_atomic_swap")
        synchronized(frameLock) {
            for (pipeline in pipelines) {
                pipeline.placement = (OutputTransform.resolveFor(
                    sourceWidth, sourceHeight, pipeline.profile
                ) as OutputTransform.Result.Success).placement
                pipeline.sourceWidth = sourceWidth
                pipeline.sourceHeight = sourceHeight
                Log.i(TAG, "[${pipeline.id}] capture=${sourceWidth}x$sourceHeight " +
                    "canvas=${pipeline.placement.outputWidth}x${pipeline.placement.outputHeight} " +
                    "scaling=${pipeline.profile.scaling} crop=${pipeline.placement.sourceCrop} " +
                    "viewport=${pipeline.placement.destination}")
            }
        }
        return true
    }

    private fun drawPipeline(pipeline: Pipeline): Boolean {
        if (referenceContext != null) {
            val currentProfile = pipeline.profile
            val (width, height) = currentProfile.dimensions()
            val sceneId = currentProfile.sceneId
            return sceneRenderer.draw(pipeline.id, width, height,
                com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.programme(sceneId),
                // volatile presence check first; transition() is only paid on frames
                // where a transition is actually in flight.
                if (com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.hasTransition(sceneId))
                    com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.transition(sceneId)
                else null,
                screenTexture = sharedTextureId, screenMatrix = producerTextureTransform,
                screenWidth = sourceWidth, screenHeight = sourceHeight)
        }
        val placement = pipeline.placement
        val crop = placement.sourceCrop
        val sw = pipeline.sourceWidth.toFloat().coerceAtLeast(1f)
        val sh = pipeline.sourceHeight.toFloat().coerceAtLeast(1f)

        // The placement is in pixels; the shader samples in UV.
        // GL's texture origin is bottom-left while the crop rect is
        // top-left, so V is flipped here. Getting this wrong silently
        // produces an upside-down (or mirrored) stream.
        val u0 = (crop.left / sw).coerceIn(0f, 1f)
        val u1 = (crop.right / sw).coerceIn(0f, 1f)
        val v0 = (1f - crop.bottom / sh).coerceIn(0f, 1f)
        val v1 = (1f - crop.top / sh).coerceIn(0f, 1f)

        // The viewport is the WHOLE encoder canvas. The destination rect
        // is the letterboxed picture inside it; anything outside is
        // cleared to black, which is exactly what FIT means on a stream.
        renderer.draw(
            oesTextureId = sharedTextureId,
            producerTransform = producerTextureTransform,
            cropLeft = u0,
            cropTop = v0,
            cropRight = u1,
            cropBottom = v1,
            outputWidth = placement.outputWidth,
            outputHeight = placement.outputHeight,
            destLeft = placement.destination.left,
            destTop = placement.destination.top,
            destWidth = placement.destination.width,
            destHeight = placement.destination.height
        )
        return true
    }

    // The pipeline membership and immutable lifecycle snapshot rarely change;
    // do not rebuild an identical list on every captured/rendered frame.
    // The cache is under frameLock; the volatile version also wakes the
    // render-owner retirement scan when topology changes without a state change.
    @Volatile private var pipelineTopologyVersion = 0L
    private val renderSnapshotCache = RenderSnapshotCache<PipelineSet, Pipeline>()
    private fun snapshot(): List<Pipeline> = synchronized(frameLock) {
        val lifecycleSnapshot = state
        renderSnapshotCache.get(lifecycleSnapshot, pipelineTopologyVersion) {
            pipelines.filter { pipeline ->
                groupFor(pipeline.id).any { member ->
                    val lifecycle = lifecycleSnapshot.byId(member.id)
                    lifecycle != null && lifecycle.state.isActive && lifecycle.state != PipelineState.RECONNECTING
                }
            }
        }
    }

    /**
     * Start the single shared audio encode.
     *
     * Failure here is reported to the startup caller; it must refuse the
     * requested session rather than silently keep a video-only broadcast. The caller
     * decides how to surface it.
     */
    private fun startAudio(): Boolean = synchronized(audioLifecycleLock) {
        audioEncoderActive = false
        val source = audioSource ?: return true
        audioFailureLeg = null
        try {
            // Match the shared path: effects apply only to the microphone-capable
            // source, which still protects its acoustic speaker-compatibility route.
            val microphoneEffects = source is ProcessedMixAudioSource
            audioOwned = true
            if (!source.init(audioSampleRate, audioStereo, microphoneEffects, microphoneEffects)) {
                Log.w(TAG, "audio source init failed")
                // The mixed source knows which leg failed (microphone or game audio).
                audioFailureLeg = (source as? ProcessedMixAudioSource)?.failedLeg
                stopAudio()
                return false
            }
            val encoder = AudioEncoder(audioDataCallback)
            // Own partial codec preparation as well as a successfully started codec.
            audioEncoder = encoder
            if (!encoder.prepareAudioEncoder(audioBitrate, audioSampleRate, audioStereo)) {
                // init() succeeded, so the source holds real resources.
                // Release it here: no frames will ever be pulled from it,
                // and leaving it initialized leaks the audio input.
                Log.w(TAG, "audio encoder prepare failed; refusing requested stream")
                audioFailureLeg = AudioLeg.ENCODER
                stopAudio()
                return false
            }
            encoder.start(sessionEpochNs / 1_000L)
            audioEncoderActive = encoder.isRunning
            val inputToken = pcmIngress.bind(source, encoder)
            source.start(microphoneCallback(source, inputToken))
            bindAudioEvidence(source)
            Log.i(TAG, "shared audio encode started: $audioSampleRate Hz, ${audioBitrate / 1000} kbps")
            return true
        } catch (error: Exception) {
            Log.w(TAG, "audio start failed: " + sanitizeDiagnosticText(error.message ?: "unknown"))
            // Undo a partial start instead of leaking the encoder or the
            // source; stopAudio() honours audioOwned.
            try { stopAudio() } catch (cleanupError: Throwable) {
                if (cleanupError !== error) error.addSuppressed(cleanupError)
                Probe.record(Probe.Stage.STAGE_ERROR)
            }
            return false
        }
    }

    private fun stopAudio() = synchronized(audioLifecycleLock) {
        audioEncoderActive = false
        lastAudioState = null
        lastAudioStateAtMs = -1L
        pcmIngress.invalidate()
        audioEvidenceFence.invalidate()
        val steps = CleanupSteps()
        if (audioOwned) {
            audioOwned = false
            steps.attempt { audioSource?.stop() }
            steps.attempt { audioSource?.release() }
        }
        val encoder = audioEncoder
        audioEncoder = null
        audioInfo = null
        steps.attempt { encoder?.stop() }
        steps.finish()
    }

    /** Current producer during a worker-side swap; control code also targets
     * the pending input so a mute cannot miss either side of the handoff. */
    fun currentAudioInput(): AudioSource? = audioSource

    /** Replace only projection-dependent input, retaining the AAC encoder and
     * session clock. Call from a worker: AudioRecord stop/start may block. */
    fun replaceAudioSource(replacement: AudioSource, projection: android.media.projection.MediaProjection): Boolean = synchronized(audioLifecycleLock) {
        if (!running.get() || released.get() || captureSuspended || mediaProjection !== projection || audioEncoder == null) {
            replacement.release()
            return false
        }
        val previous = audioSource
        pcmIngress.invalidate() // wait only for the bounded in-flight PCM enqueue, never for stop/join
        audioEvidenceFence.invalidate()
        audioSource = null // late PCM from the previous source is fenced
        audioOwned = false
        try {
            val cleanup = CleanupSteps()
            cleanup.attempt { previous?.stop() }
            cleanup.attempt { previous?.release() }
            cleanup.finish()
            if (!running.get() || released.get() || captureSuspended || mediaProjection !== projection) { replacement.release(); return false }
            val effects = replacement is ProcessedMixAudioSource
            if (!replacement.init(audioSampleRate, audioStereo, effects, effects)) {
                replacement.release(); return false
            }
            audioSource = replacement
            audioOwned = true
            val inputToken = pcmIngress.bind(replacement, checkNotNull(audioEncoder))
            replacement.start(microphoneCallback(replacement, inputToken))
            if (!running.get() || released.get() || captureSuspended || mediaProjection !== projection) {
                pcmIngress.invalidate()
                audioSource = null; audioOwned = false
                replacement.stop(); replacement.release(); return false
            }
            bindAudioEvidence(replacement)
            true
        } catch (error: Throwable) {
            pcmIngress.invalidate()
            audioSource = null; audioOwned = false
            try { replacement.stop() } catch (_: Throwable) { }
            try { replacement.release() } catch (_: Throwable) { }
            Log.w(TAG, "audio input replacement failed: " + error.javaClass.simpleName)
            false
        }
    }

    /** Late-joining transport needs the audio declaration before frames. */
    private fun sendAudioConfigTo(id: String, output: OutputPipeline) {
        if (audioEncoder == null) return
        try {
            output.sendAudioInfo()
        } catch (error: Exception) {
            audioDeliveryFailed(id, error)
        }
    }

    /**
     * Audio could not reach one output. Never swallowed: a live output that
     * cannot take audio is a broken stream, so it fails and is reported.
     * Before the transport is live, the send is logged (nothing is expected
     * to flow yet) and not treated as a fault, so startup is not broken.
     */
    private fun audioDeliveryFailed(id: String, error: Exception) {
        if (released.get()) return
        val message = sanitizeDiagnosticText(error.message ?: error.javaClass.simpleName)
        val lifecycle = state.byId(id) ?: return
        if (lifecycle.state != PipelineState.LIVE) {
            Log.w(TAG, sanitizeDiagnosticText("[$id] audio not yet deliverable: $message"))
            return
        }
        // Honest classification: the audio send could not be delivered to the
        // transport — a transport/destination write failure, never an encoder fault.
        outputFaulted(id, "audio delivery failed: $message", EncoderFailureCategory.NETWORK)
    }

    /**
     * One output faulted after it was live (or while starting). Only that
     * output is failed. The session continues only if another output still runs.
     *
     * Every caller passes the honest category for its failure source. The
     * category is preserved until the failure is routed: only policy-recoverable
     * categories feed the bounded recovery bookkeeping, and no other category
     * may trigger a codec downgrade.
     */
    private fun outputFaulted(id: String, message: String, category: EncoderFailureCategory) {
        // Faults that arrive during teardown are part of the stop, not failures.
        if (released.get()) return
        val lifecycle = state.byId(id) ?: return
        if (!lifecycle.state.isActive) return
        Log.e(TAG, sanitizeDiagnosticText("[$id] output faulted: $message (category=$category)"))
        recordFailureCategory(category, id)
        failOutput(id, failureReasonForCategory(category))
    }

    /** Maps a classified failure to the honest lifecycle reason used for the user-visible
     * outcome. The category is preserved through classification; this is only the label. */
    private fun failureReasonForCategory(category: EncoderFailureCategory): FailureReason =
        when (category) {
            EncoderFailureCategory.NETWORK -> FailureReason.TRANSPORT_FAILED
            EncoderFailureCategory.AUTH_REFUSED -> FailureReason.AUTH_REFUSED
            EncoderFailureCategory.CAPTURE_LOST -> FailureReason.CAPTURE_LOST
            EncoderFailureCategory.INIT_FAILURE, EncoderFailureCategory.DRAIN_ERROR,
            EncoderFailureCategory.OUTPUT_STALLED -> FailureReason.ENCODER_UNAVAILABLE
            EncoderFailureCategory.THERMAL, EncoderFailureCategory.INTERNAL,
            EncoderFailureCategory.UNKNOWN -> FailureReason.INTERNAL
        }

    /** Feed recovery bookkeeping ONLY for policy-recoverable categories. A drain death or
     * an encoder init failure is real, bounded evidence; thermal/network/auth/capture/
     * internal/unknown failures must never claim encoder-failure evidence. */
    private fun recordFailureCategory(category: EncoderFailureCategory, id: String) {
        if (!EncoderRecoveryPolicy.isRecoverable(category)) return
        val counters = recoveryCountersFor(groupFor(id).first().id)
        when (category) {
            EncoderFailureCategory.DRAIN_ERROR -> counters.drainErrors += 1
            EncoderFailureCategory.INIT_FAILURE -> counters.initFailures += 1
            else -> { /* no fabricated evidence: no counters for internal/unknown/stall/thermal */ }
        }
    }

    private fun initEgl(): Boolean {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) return false
        val version = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return false
        // EGL_WINDOW_BIT + EGL_RECORDABLE_ANDROID are REQUIRED to create a
        // window surface on a MediaCodec input surface. Without them
        // eglCreateWindowSurface fails at runtime on real devices.
        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        if (!EGL14.eglChooseConfig(eglDisplay, attribs, 0, configs, 0, 1, numConfigs, 0) ||
            numConfigs[0] <= 0
        ) {
            return false
        }
        val chosen = configs[0] ?: return false
        eglConfig = chosen
        eglContext = EGL14.eglCreateContext(
            eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
        )
        if (eglContext == EGL14.EGL_NO_CONTEXT) return false
        scratchSurface = EGL14.eglCreatePbufferSurface(eglDisplay, eglConfig,
            intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        if (scratchSurface == EGL14.EGL_NO_SURFACE) {
            Log.e(TAG, "Capture EGL drawable creation failed: " + EGL14.eglGetError())
            return false
        }
        return true
    }

    /** The Surface the single VirtualDisplay renders into. */
    fun captureSurfaceOrNull(): Surface? = captureSurface

    /**
     * Create the session's single VirtualDisplay onto the shared surface.
     *
     * Returns false (rather than throwing) when the projection is gone or
     * Android refuses. The caller reports a startup refusal; it must not try
     * a second VirtualDisplay on this projection as a silent fallback.
     */
    private fun createVirtualDisplay(): Boolean {
        if (released.get() || !running.get()) return false
        val projection = mediaProjection ?: run {
            Log.w(TAG, "no MediaProjection supplied; engine cannot own capture")
            return false
        }
        // The service owns one VirtualDisplay feeding the native OES texture for every Scene.
        // Do not substitute ProgrammeCapture/ImageReader when a Scene is assigned.
        val surface = captureSurface ?: return false
        if (!projectionUse.beginDisplayAttempt(projection)) {
            captureEvent("virtual_display_reuse_refused")
            return false
        }
        return try {
            virtualDisplay = projection.createVirtualDisplay(
                "MobileGamingStreamer-Dual",
                sourceWidth,
                sourceHeight,
                densityDpi,
                android.hardware.display.DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                surface,
                null,
                null
            )
            val created = virtualDisplay != null
            captureEvent(if (created) "virtual_display_attached" else "virtual_display_missing")
            if (created) {
                Log.i(TAG, "virtual display created at ${sourceWidth}x$sourceHeight")
            }
            created
        } catch (error: Exception) {
            captureEvent("virtual_display_failed", "exception=${error.javaClass.simpleName}")
            Log.e(TAG, "createVirtualDisplay refused: " + sanitizeDiagnosticText(error.message ?: "unknown"))
            virtualDisplay = null
            false
        }
    }

    /** True once this engine really owns the session's capture. */
    val ownsCapture: Boolean get() = virtualDisplay != null

    /**
     * Stop ONE pipeline without disturbing the other.
     *
     * GL surface teardown must happen with the context current, so the
     * pipeline is removed from the render set first (the next pass stops
     * drawing it) and its resources are then destroyed after making the
     * shared context current on the CALLER's thread. The render loop
     * cannot be doing that at the same time: it re-enters `eglMakeCurrent`
     * per draw and tolerates the removed surface being gone.
     */
    fun stopPipeline(id: String) {
        synchronized(stateLock) {
            cancelTimerLocked(id)
            state = state.stop(id)
            outputs[id]?.supersedeTransport()
        }
        // Never migrate/destroy the live EGL context from a service/callback thread.
        synchronized(frameAvailableLock) { frameAvailableLock.notifyAll() }
    }

    /** Only the render owner retires window surfaces, between frame passes. */
    private fun retireTerminalPipelinesOnRenderThread() {
        for (input in inputs) {
            if (state.byId(input.id)?.state?.isTerminal == true && retiredDestinations.add(input.id)) {
                val output = outputs[input.id] ?: continue
                // Same bounded retirement policy as every other cleanup path.
                retiredReleases["destination:${input.id}"] = retirementCoordinator.retireEmergency(
                    RetirementCoordinator.RetiredEncoder(label = input.id, generation = 0L,
                        cleanup = { steps -> steps.attempt { output.releaseDestination() } }))
            }
        }
        val retired = synchronized(frameLock) {
            if (pipelines.none { !groupAlive(it.id) }) emptyList()
            else {
                val terminal = pipelines.filter { !groupAlive(it.id) }
                if (terminal.isNotEmpty()) {
                    pipelines.removeAll(terminal.toSet())
                    pipelineTopologyVersion++
                }
                terminal
            }
        }
        for (pipeline in retired) {
            outputs.remove(pipeline.id, pipeline.output)
            EGL14.eglMakeCurrent(eglDisplay, scratchSurface, scratchSurface, eglContext)
            pipeline.presentation.retireProducer()
            sceneRenderer.releaseOutput(pipeline.id)
            // Whole-pipeline retirement via the shared coordinator: the render
            // owner never waits on the old codec, drain worker or presenter worker.
            val future = pipeline.output.releaseWith(retirementCoordinator, pipeline.presentation)
            for (member in groupFor(pipeline.id)) {
                if (member.id != pipeline.id) outputs.remove(member.id)?.releaseWith(retirementCoordinator)
            }
            retiredReleases[pipeline.id] = future
        }
        if (retired.isNotEmpty() && synchronized(frameLock) { pipelines.isEmpty() }) {
            releaseAsync()
        }
    }

    /**
     * Non-blocking teardown, safe from the main thread.
     *
     * Marks the engine stopped and wakes the renderer synchronously, then
     * hands the blocking part (joining the render thread, then EGL
     * teardown) to a short-lived background thread. Returns immediately.
     *
     * Because the stop is synchronous, a concurrent start sees a stopped
     * engine rather than a half-live one; because the expensive part is
     * off the caller's thread, calling this from a broadcast service
     * lifecycle callback cannot produce an ANR.
     */
    fun releaseAsync(): java.util.concurrent.CompletableFuture<Unit> {
        // Stop accepting frames and wake the renderer FIRST, on the
        // caller's thread, so no new frame work starts behind our back.
        running.set(false)
        // Close new retirement admission immediately; everything already owned
        // must still be cleaned up through the coordinator below.
        retirementCoordinator.close()
        captureCommands.close()
        synchronized(frameAvailableLock) {
            frameAvailableLock.notifyAll()
        }
        // The GL teardown must not run on the main looper: it joins the
        // render thread and then issues EGL calls. Hand the whole sequence
        // to a short-lived background thread.
        return releaseCompletion.submitOnce(java.util.concurrent.Executor { task ->
            Thread(task, "DualOutputEngine-release").apply { isDaemon = true; start() }
        }) {
            val started = android.os.SystemClock.elapsedRealtime()
            com.jubersaleem.mobilegamingstreamer.diagnostics.PipelineRecording.note(
                com.jubersaleem.mobilegamingstreamer.diagnostics.PipelineEvent.CLEANUP_STARTED)
            try {
                releaseInternal(blocking = true)
                com.jubersaleem.mobilegamingstreamer.diagnostics.PipelineRecording.note(
                    com.jubersaleem.mobilegamingstreamer.diagnostics.PipelineEvent.CLEANUP_COMPLETED,
                    durationMs = android.os.SystemClock.elapsedRealtime() - started)
            } catch (error: Throwable) {
                Log.e(TAG, "Engine cleanup incomplete: " + error.javaClass.simpleName)
                Probe.record(Probe.Stage.STAGE_ERROR)
                com.jubersaleem.mobilegamingstreamer.diagnostics.PipelineRecording.note(
                    com.jubersaleem.mobilegamingstreamer.diagnostics.PipelineEvent.CLEANUP_FAILED,
                    durationMs = android.os.SystemClock.elapsedRealtime() - started)
                throw error
            }
        }
    }

    private fun releaseInternal(blocking: Boolean) {
        if (!released.compareAndSet(false, true)) return
        clearDualCodecEvidence()
        releaseRecoveryState()
        mediaGraphTransactions.retire(android.os.SystemClock.elapsedRealtime())
        audioSocketLineage.retire()
        val retirementSteps = CleanupSteps()
        running.set(false)
        captureHealthName = "STOPPING"
        // The EGL worker may be in an attach command. Do not manipulate its
        // projection or display until it has exited below.
        // Invalidate every transport and cancel every recovery BEFORE any teardown.
        // From here on, a retry or a late callback is discarded.
        val superseded = synchronized(stateLock) {
            for (id in timers.keys.toList()) cancelTimerLocked(id)
            scheduler?.shutdownNow()
            scheduler = null
            outputs.values.map { output -> Pair(output, output.supersedeTransport()) }
        }
        // Wake the renderer out of its bounded frame wait so teardown is
        // prompt instead of up to FRAME_WAIT_MS late.
        synchronized(frameAvailableLock) {
            frameAvailableLock.notifyAll()
        }
        if (blocking) {
            val worker = renderThread
            var interrupted = false
            // This is the background release thread. A timed join followed by
            // EGL destruction raced a still-drawing renderer on slow devices.
            while (worker != null && worker !== Thread.currentThread() && worker.isAlive) {
                try { worker.join() } catch (_: InterruptedException) { interrupted = true }
            }
            if (interrupted) Thread.currentThread().interrupt()
        }
        renderThread = null
        unregisterResizeCallback()
        captureSizes.clear()
        retiredReleases.values.forEach { pending -> retirementSteps.attempt { pending.join() } }
        retiredReleases.clear()
        // Setup can finish late after a startup timeout. Joining above ensures
        // it cannot start audio or publish another output behind this cleanup.
        retirementSteps.attempt { virtualDisplay?.release() }
        virtualDisplay = null
        // Stop the shared audio encoder BEFORE the transports it feeds are
        // released. Otherwise a buffer can reach a released RtmpClient, which
        // fails an output during a deliberate stop. `released` is already set,
        // so any late callback is dropped by the guards above.
        retirementSteps.attempt { stopAudio() }
        // Only now close the superseded sockets: the producer is gone first.
        for ((output, old) in superseded) retirementSteps.attempt { output.closeTransport(old, requireCompletion = true) }


        // GL objects belong to the render thread's context. Make it
        // current here (the thread has exited, but the context object is
        // still valid on this thread) before deleting anything.
        var eglSafeToDestroy = true
        if (eglDisplay != EGL14.EGL_NO_DISPLAY && eglContext != EGL14.EGL_NO_CONTEXT) {
            try {
                val current = EGL14.eglMakeCurrent(eglDisplay, scratchSurface, scratchSurface, eglContext)
                retirementSteps.attempt { check(current) { "Cleanup EGL context unavailable: " + EGL14.eglGetError() } }
                synchronized(frameLock) {
                    for (pipeline in pipelines) {
                        retirementSteps.attempt { pipeline.presentation.retireProducer() }
                        try {
                            pipeline.output.releaseWith(retirementCoordinator, pipeline.presentation).join()
                        } catch (error: Throwable) {
                            retirementSteps.attempt { throw error }
                            eglSafeToDestroy = false
                        }
                    }
                    pipelines.clear()
                    pipelineTopologyVersion++
                }
                if (current && eglSafeToDestroy) {
                    retirementSteps.attempt { nativePreview.release() }
                    retirementSteps.attempt { sceneRenderer.release() }
                    retirementSteps.attempt { renderer.release() }
                }
                if (current && eglSafeToDestroy && sharedTextureId != 0) {
                    val textures = intArrayOf(sharedTextureId)
                    GLES20.glDeleteTextures(1, textures, 0)
                    sharedTextureId = 0
                }
            } catch (error: Exception) {
                retirementSteps.attempt { throw error }
                Log.w(TAG, "GL teardown: " + error.javaClass.simpleName)
            }
        } else {
            synchronized(frameLock) {
                for (pipeline in pipelines) {
                    try {
                        pipeline.output.releaseWith(retirementCoordinator, pipeline.presentation).join()
                    } catch (error: Throwable) {
                        retirementSteps.attempt { throw error }
                        eglSafeToDestroy = false
                    }
                }
                pipelines.clear()
                pipelineTopologyVersion++
            }
        }

        for (output in outputs.values) {
            try {
                output.releaseWith(retirementCoordinator).join()
            } catch (error: Throwable) {
                retirementSteps.attempt { throw error }
                eglSafeToDestroy = false
            }
        }
        outputs.clear()
        retirementSteps.attempt { captureSurface?.release() }
        captureSurface = null
        retirementSteps.attempt { surfaceTexture?.setOnFrameAvailableListener(null) }
        retirementSteps.attempt { surfaceTexture?.release() }
        surfaceTexture = null
        captureEvents?.let { events ->
            events.quitSafely()
            if (events !== Thread.currentThread()) {
                var interrupted = false
                while (events.isAlive) {
                    try { events.join() } catch (_: InterruptedException) { interrupted = true }
                }
                if (interrupted) Thread.currentThread().interrupt()
            }
        }
        captureEvents = null
        hasLatchedFrame = false
        frameAvailable = false

        // Await every retirement still in flight BEFORE destroying shared EGL.
        // A retired generation that has not proven its cleanup keeps the parent
        // display/context alive — resources are never released under a live worker.
        for (future in retirementCoordinator.outstandingFutures()) {
            try {
                future.join()
            } catch (error: Throwable) {
                retirementSteps.attempt { throw error }
                eglSafeToDestroy = false
            }
        }

        // Quarantine gate: a retirement that failed its safety gates must never
        // destroy shared EGL. Its resources are retained by the coordinator; the
        // shutdown must keep the display/context alive and remain unfinished.
        val quarantined = retirementCoordinator.quarantined()
        if (quarantined.isNotEmpty()) {
            val summary = quarantined.joinToString("; ") { "${it.label}#${it.generation}: ${it.reason.javaClass.simpleName}" }
            Log.w(TAG, sanitizeDiagnosticText("EGL teardown withheld: quarantined retirement(s) remain: $summary"))
            retirementSteps.attempt { throw IllegalStateException("Quarantined retirement(s) remain: $summary") }
            eglSafeToDestroy = false
        }

        if (eglDisplay != EGL14.EGL_NO_DISPLAY && eglSafeToDestroy) {
            try {
                EGL14.eglMakeCurrent(
                    eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT
                )
                if (scratchSurface != EGL14.EGL_NO_SURFACE) {
                    retirementSteps.attempt { check(EGL14.eglDestroySurface(eglDisplay, scratchSurface)) { "Scratch EGL surface release failed" } }
                }
                retirementSteps.attempt { check(EGL14.eglDestroyContext(eglDisplay, eglContext)) { "EGL context release failed" } }
                retirementSteps.attempt { check(EGL14.eglTerminate(eglDisplay)) { "EGL display release failed" } }
            } catch (error: Exception) {
                retirementSteps.attempt { throw error }
                Log.w(TAG, "EGL teardown: " + error.javaClass.simpleName)
            }
        }
        if (!eglSafeToDestroy) {
            Log.w(TAG, "EGL display/context kept alive: retired generations remain unproven")
        } else {
            scratchSurface = EGL14.EGL_NO_SURFACE
            eglDisplay = EGL14.EGL_NO_DISPLAY
            eglContext = EGL14.EGL_NO_CONTEXT
        }
        mutate { it.stopAll() }
        outputs.clear()
        callbacks.onAllPipelinesEnded()
        retirementSteps.finish()
        captureHealthName = "STOPPED"
        Log.i(TAG, "engine released")
    }

    private companion object {
        const val TAG = "MGS-DualEngine"
        /** EGL_RECORDABLE_ANDROID (0x3142): required for codec input surfaces. */
        const val EGL_RECORDABLE_ANDROID = 0x3142
        /**
         * Upper bound on waiting for a producer frame before re-checking. Kept
         * well under [FramePacing.REPEAT_INTERVAL_NS] so repeats are not late.
         */
        const val FRAME_WAIT_MS = 50L
    }
}
