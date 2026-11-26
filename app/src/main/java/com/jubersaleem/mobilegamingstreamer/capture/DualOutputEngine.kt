package com.jubersaleem.mobilegamingstreamer.capture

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
import com.pedro.common.ConnectChecker
import com.pedro.encoder.Frame
import com.pedro.encoder.audio.AudioEncoder
import com.pedro.encoder.audio.GetAudioData
import com.pedro.encoder.input.audio.GetMicrophoneData
import com.pedro.encoder.input.sources.audio.AudioSource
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
 * No frame is copied through the CPU, no bitmap exists, and no second
 * capture session is created.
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
    private val audioSource: AudioSource?,
    private val audioBitrate: Int,
    private val audioSampleRate: Int,
    /**
     * The ONE capture session for this broadcast.
     *
     * This engine creates the single VirtualDisplay that feeds it, and
     * only after that display exists may the service start RootEncoder.
     * On API 34+ calling createVirtualDisplay twice on one projection
     * throws SecurityException, so a session runs exactly one of the two
     * paths -- never both.
     */
    private val mediaProjection: android.media.projection.MediaProjection? = null,
    private val densityDpi: Int = 320,
    private val callbacks: DualEngineEvents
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

    interface Callbacks : DualEngineEvents

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    /** Chosen once in [initEgl]; used only while a context exists. */
    private lateinit var eglConfig: EGLConfig
    private var sharedTextureId = 0
    private var surfaceTexture: SurfaceTexture? = null
    private var captureSurface: Surface? = null

    private val renderer = OutputGlProgram()
    private val running = AtomicBoolean(false)

    /** One-shot: teardown runs exactly once even if start and the service both release. */
    private val released = AtomicBoolean(false)

    /**
     * Why the last start() refused, naming each destination and its cause.
     * Empty when start() succeeded or refused for a reason not tied to one output.
     */
    @Volatile
    private var refusal: String = ""

    /** Human-readable refusal from the last failed start(), for the status line. */
    fun refusalSummary(): String = refusal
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
        val profile: DestinationProfile,
        val url: String,
        val output: OutputPipeline,
        val eglSurface: EGLSurface,
        val placement: OutputTransform.Placement,
        val sourceWidth: Int,
        val sourceHeight: Int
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
    private fun promoteToLive(id: String): Boolean {
        val promoted = synchronized(stateLock) {
            val before = state.byId(id)?.state
            state = state.onMediaSent(id)
            before == PipelineState.CONNECTED && state.byId(id)?.state == PipelineState.LIVE
        }
        if (promoted) callbacks.onPipelineLive(id)
        return promoted
    }

    // ---- audio: encoded ONCE, fanned out ----------------------------
    // Encoding audio per pipeline would capture the microphone twice and
    // run two independent clocks, which drifts the two outputs apart.
    // One AAC stream shared by every transport keeps A/V aligned by
    // construction and halves the audio cost.
    private var audioEncoder: AudioEncoder? = null
    @Volatile private var audioInfo: android.media.MediaFormat? = null

    private val microphoneCallback = object : GetMicrophoneData {
        override fun inputPCMData(frame: Frame) {
            audioEncoder?.inputPCMData(frame)
        }
    }

    private val audioDataCallback = object : GetAudioData {
        override fun getAudioData(audioBuffer: java.nio.ByteBuffer, info: android.media.MediaCodec.BufferInfo) {
            // Once release has begun, transports are being torn down. A late
            // buffer must not reach them or fault an output during a stop.
            if (released.get()) return
            // Same buffer to every live transport; each client clones it
            // into its own queue (RootEncoder 2.8.1 BaseSender).
            for (pipeline in pipelines) {
                val lifecycle = state.byId(pipeline.id)
                if (lifecycle == null || !lifecycle.state.isActive) continue
                try {
                    pipeline.output.sendAudio(audioBuffer, info)
                } catch (error: Exception) {
                    audioDeliveryFailed(pipeline.id, error)
                }
            }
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
        if (running.get()) return true
        this.sourceWidth = sourceWidth
        this.sourceHeight = sourceHeight

        // eglInitialize / eglCreateContext do NOT require a current
        // context, so they are safe on the caller's thread.
        if (!initEgl()) {
            Log.e(TAG, "EGL init failed")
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
            glOk.set(eglMakeCurrentOnRenderThread() && setupGlOnRenderThread())
            ready.countDown()
            if (glOk.get()) renderLoop()
            running.set(false)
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
            // The render thread has already exited, so there is nothing to
            // join: tear down inline. Queuing via releaseAsync here would
            // also be wrong, because the caller fails the session immediately
            // and must not overlap with GL teardown.
            releaseInternal(blocking = false)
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
        if (eglDisplay == EGL14.EGL_NO_DISPLAY || eglContext == EGL14.EGL_NO_CONTEXT) return false
        // The config is chosen for WINDOW surfaces (required for codec
        // input surfaces), and such a config has no pbuffer bit. Bind the
        // context with no surface at all first: that is legal for the
        // texture/program work done below, and avoids depending on a
        // pbuffer this config may not support.
        return try {
            if (!EGL14.eglMakeCurrent(
                    eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, eglContext
                )
            ) {
                return false
            }
            // A 1x1 pbuffer is attempted only as a convenience draw target;
            // if the config cannot provide one, surface-less current is
            // still sufficient for creating textures and programs.
            try {
                val attribs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
                val pbuffer = EGL14.eglCreatePbufferSurface(eglDisplay, eglConfig, attribs, 0)
                if (pbuffer != EGL14.EGL_NO_SURFACE) {
                    scratchSurface = pbuffer
                    EGL14.eglMakeCurrent(eglDisplay, pbuffer, pbuffer, eglContext)
                }
            } catch (_: Exception) {
            }
            true
        } catch (_: Exception) {
            false
        }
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
        val texture = SurfaceTexture(sharedTextureId)
        texture.setDefaultBufferSize(sourceWidth, sourceHeight)
        // The producer signals here each time the VirtualDisplay draws.
        // `updateTexImage` must only run after this fires, otherwise it
        // throws and the render loop would exit on its first pass.
        texture.setOnFrameAvailableListener(
            SurfaceTexture.OnFrameAvailableListener {
                synchronized(frameAvailableLock) {
                    frameAvailable = true
                    frameAvailableLock.notifyAll()
                }
            },
            android.os.Handler(android.os.Looper.getMainLooper())
        )
        surfaceTexture = texture
        captureSurface = Surface(texture)

        if (!renderer.build()) {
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
            Log.e(TAG, "refusing dual session: $refusal")
            return false
        }

        // Audio is part of the session: if the shared source could not be
        // started, the caller must be told so it can fall back to the
        // proven path rather than silently delivering a video-only stream.
        if (audioSource != null && !startAudio()) {
            Log.e(TAG, "shared audio could not start; refusing the dual session")
            refusal = AudioStartFailure.refusalText(audioFailureLeg)
            // The render thread is already running here, so teardown must use
            // the async path that stops it and joins it first. An inline
            // release would destroy EGL while the renderer still draws.
            releaseAsync()
            return false
        }
        return true
    }

    private fun bringUp(input: PipelineInput, sourceWidth: Int, sourceHeight: Int) {
        val (outW, outH) = input.profile.dimensions()
        val resolution = OutputTransform.resolveFor(sourceWidth, sourceHeight, input.profile)
        if (resolution !is OutputTransform.Result.Success) {
            val reason = (resolution as OutputTransform.Result.Failure).rejection
            Log.e(TAG, "[${input.id}] transform refused: ${reason.message()}")
            mutate { it.fail(input.id, FailureReason.INTERNAL) }
            callbacks.onPipelineFailed(input.id, FailureReason.INTERNAL)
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
            encoderName = input.profile.encoderName,
            checker = pipelineChecker(input.id),
            onFatal = { message -> outputFaulted(input.id, message) },
            onMediaSent = { promoteToLive(input.id) },
            requestedIframeSeconds = input.iframeSeconds
        )

        val encoderSurface = output.startEncoder()
        if (encoderSurface == null) {
            // Honest, explicit failure for THIS pipeline only. No silent
            // downgrade to a smaller size, and the sibling is untouched.
            Log.e(TAG, "[${input.id}] encoder unavailable at ${outW}x$outH")
            mutate { it.fail(input.id, FailureReason.ENCODER_UNAVAILABLE) }
            callbacks.onPipelineFailed(input.id, FailureReason.ENCODER_UNAVAILABLE)
            return
        }

        val windowSurface = EGL14.eglCreateWindowSurface(
            eglDisplay, eglConfig, encoderSurface, intArrayOf(EGL14.EGL_NONE), 0
        )
        if (windowSurface == null || windowSurface == EGL14.EGL_NO_SURFACE) {
            Log.e(TAG, "[${input.id}] eglCreateWindowSurface failed")
            output.release()
            mutate { it.fail(input.id, FailureReason.ENCODER_UNAVAILABLE) }
            callbacks.onPipelineFailed(input.id, FailureReason.ENCODER_UNAVAILABLE)
            return
        }

        pipelines.add(
            Pipeline(
                id = input.id,
                label = input.label,
                profile = input.profile,
                url = input.url,
                output = output,
                eglSurface = windowSurface,
                placement = placement,
                sourceWidth = sourceWidth,
                sourceHeight = sourceHeight
            )
        )
        output.connect(input.url)
    }

    private fun pipelineChecker(id: String): ConnectChecker = object : ConnectChecker {
        override fun onConnectionStarted(url: String) {
            Log.i(TAG, "[$id] connecting")
        }

        override fun onConnectionSuccess() {
            // The transport accepted the publish. That is NOT live: LIVE waits
            // for media actually sent (see promoteToLive).
            mutate { it.onConnected(id) }
            // A successful connect ends the reconnect episode: the next drop
            // starts with a fresh attempt budget.
            synchronized(stateLock) { episodeAttempts[id] = 0 }
            pipelines.firstOrNull { it.id == id }?.let {
                sendAudioConfigTo(it)
                // The new socket has no sequence headers: re-declare this
                // pipeline's cached SPS/PPS, then ask the encoder for a fresh
                // keyframe — the transport joined mid-GOP and the backlog
                // policy withholds video until one arrives (VideoBacklogPolicy).
                it.output.resendVideoInfo()
                it.output.requestKeyframe()
            }
        }

        override fun onConnectionFailed(reason: String) {
            // One transport failing is reported for THAT output only.
            Log.w(TAG, "[$id] connection failed: $reason")
            mutate { it.fail(id, FailureReason.TRANSPORT_FAILED) }
            callbacks.onPipelineFailed(id, FailureReason.TRANSPORT_FAILED)
        }

        override fun onDisconnect() {
            Log.i(TAG, "[$id] disconnected")
            // A transport that drops while this output is still active is a
            // failure of this output only. Before this fix the model kept the
            // output LIVE after its socket had gone. A deliberate stop has
            // already moved the output to STOPPED (or the engine is released),
            // so it is ignored here and is not reported as a fault.
            if (released.get()) return
            val current = state.byId(id) ?: return
            if (!current.state.isActive) return
            Log.w(TAG, "[$id] transport dropped while ${current.state}")
            mutate { it.fail(id, FailureReason.TRANSPORT_FAILED) }
            callbacks.onPipelineFailed(id, FailureReason.TRANSPORT_FAILED)
        }

        override fun onAuthError() {
            Log.w(TAG, "[$id] auth error")
            mutate { it.fail(id, FailureReason.TRANSPORT_FAILED) }
            callbacks.onPipelineFailed(id, FailureReason.TRANSPORT_FAILED)
        }

        override fun onAuthSuccess() {
        }

        override fun onNewBitrate(bitrate: Long) {
            // Per-pipeline telemetry only; never surfaced as a headline
            // number the engine has not measured itself.
            Log.i(TAG, "[$id] bitrate ${bitrate / 1000} kbps")
        }
    }

    private fun renderLoop() {
        var frames = 0L
        // Render-thread only. See the presentation block below.
        var hasLatchedFrame = false
        var lastPtsNs = 0L
        // Last presentation per output id. Each output is paced to its own frame rate.
        val lastPresentNs = HashMap<String, Long>()
        var windowStart = android.os.SystemClock.elapsedRealtime()
        while (running.get()) {
            val texture = surfaceTexture ?: break

            // 1. Wait for the producer (VirtualDisplay) to signal a frame.
            //    Bounded so teardown can always stop this thread.
            val gotFrame = synchronized(frameAvailableLock) {
                if (!frameAvailable && running.get()) {
                    try {
                        frameAvailableLock.wait(FRAME_WAIT_MS)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                    }
                }
                val fresh = frameAvailable
                frameAvailable = false
                fresh
            }
            if (!running.get()) break

            // 2. A new capture frame is latched and presented. Without one, the
            //    last latched frame is presented again once the repeat interval
            //    has elapsed, so the encoders keep receiving input on a static
            //    screen. Before any frame has arrived, the surface is cleared.
            val nowNs = System.nanoTime()
            if (gotFrame) {
                try {
                    texture.updateTexImage()
                } catch (_: Exception) {
                    // Surface abandoned during teardown.
                    break
                }
                hasLatchedFrame = true
            }
            // 2b. Each output is presented at its own configured frame rate. A
            //     new capture frame that arrives sooner than an output's period
            //     is skipped for that output only; the latch above keeps the
            //     newest content for its next due presentation.
            val due = snapshot().filter { pipeline ->
                OutputFramePacing.isPresentDue(
                    nowNs = nowNs,
                    lastPresentNs = lastPresentNs[pipeline.id] ?: 0L,
                    periodNs = OutputFramePacing.periodNsFor(pipeline.output.fps),
                    hasNewFrame = gotFrame
                )
            }
            if (due.isEmpty()) continue

            // Monotonic presentation time on one clock for every frame.
            val ptsNs = FramePacing.nextPresentationNs(nowNs, lastPtsNs)
            lastPtsNs = ptsNs

            // 3. Present into every due pipeline with its own transform.
            var drewAny = false
            for (pipeline in due) {
                if (EGL14.eglMakeCurrent(
                        eglDisplay, pipeline.eglSurface, pipeline.eglSurface, eglContext
                    )
                ) {
                    if (hasLatchedFrame) drawPipeline(pipeline) else clearPipeline(pipeline)
                    EGLExt.eglPresentationTimeANDROID(eglDisplay, pipeline.eglSurface, ptsNs)
                    if (!EGL14.eglSwapBuffers(eglDisplay, pipeline.eglSurface)) {
                        Log.w(TAG, "[${pipeline.id}] swapBuffers failed")
                    }
                    lastPresentNs[pipeline.id] = nowNs
                    drewAny = true
                }
            }
            if (drewAny) frames++

            val now = android.os.SystemClock.elapsedRealtime()
            val elapsed = now - windowStart
            if (elapsed >= 1_000L) {
                callbacks.onRenderFps(frames * 1000.0 / elapsed)
                frames = 0
                windowStart = now
            }
        }
    }

    /**
     * Clear this pipeline's canvas to opaque black. Used only before the
     * first capture frame, so the encoder gets defined pixels instead of
     * undefined texture contents.
     */
    private fun clearPipeline(pipeline: Pipeline) {
        GLES20.glViewport(0, 0, pipeline.placement.outputWidth, pipeline.placement.outputHeight)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
    }

    private fun drawPipeline(pipeline: Pipeline) {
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
    }

    private fun snapshot(): List<Pipeline> = synchronized(frameLock) {
        pipelines.filter { pipeline ->
            val lifecycle = state.byId(pipeline.id)
            lifecycle != null && lifecycle.state.isActive
        }
    }

    /**
     * Start the single shared audio encode.
     *
     * Failure here is reported but does not kill the video pipelines: a
     * silent-but-live stream is better than no stream, and the caller
     * decides how to surface it.
     */
    private fun startAudio(): Boolean {
        val source = audioSource ?: return true
        audioFailureLeg = null
        try {
            if (!source.init(audioSampleRate, true, false, false)) {
                Log.w(TAG, "audio source init failed")
                // The mixed source knows which leg failed (microphone or game audio).
                audioFailureLeg = (source as? ProcessedMixAudioSource)?.failedLeg
                return false
            }
            val encoder = AudioEncoder(audioDataCallback)
            if (!encoder.prepareAudioEncoder(audioBitrate, audioSampleRate, true)) {
                // init() succeeded, so the source holds real resources.
                // Release it here: no frames will ever be pulled from it,
                // and leaving it initialized leaks the audio input.
                Log.w(TAG, "audio encoder prepare failed; streaming video only")
                audioFailureLeg = AudioLeg.ENCODER
                try {
                    source.release()
                } catch (_: Exception) {
                }
                return false
            }
            // Take ownership BEFORE starting anything, so a throw halfway
            // through still releases whatever was acquired.
            audioOwned = true
            audioEncoder = encoder
            encoder.start(com.pedro.common.TimeUtils.getCurrentTimeMicro())
            source.start(microphoneCallback)
            Log.i(TAG, "shared audio encode started: $audioSampleRate Hz, ${audioBitrate / 1000} kbps")
            return true
        } catch (error: Exception) {
            Log.w(TAG, "audio start failed: " + (error.message ?: "unknown"))
            // Undo a partial start instead of leaking the encoder or the
            // source; stopAudio() honours audioOwned.
            stopAudio()
            return false
        }
    }

    private fun stopAudio() {
        // Only touch the shared source if this engine took it over. When a
        // dual start failed before starting audio, the service keeps using
        // the same source for the shared fallback path, and releasing it
        // here would silently mute that stream.
        if (audioOwned) {
            try {
                audioSource?.stop()
            } catch (_: Exception) {
            }
            try {
                audioSource?.release()
            } catch (_: Exception) {
            }
            audioOwned = false
        }
        try {
            audioEncoder?.stop()
        } catch (_: Exception) {
        }
        audioEncoder = null
        audioInfo = null
    }

    /** Late-joining transport needs the audio declaration before frames. */
    private fun sendAudioConfigTo(pipeline: Pipeline) {
        if (audioEncoder == null) return
        try {
            pipeline.output.sendAudioInfo()
        } catch (error: Exception) {
            audioDeliveryFailed(pipeline.id, error)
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
        val message = error.message ?: error.javaClass.simpleName
        val lifecycle = state.byId(id) ?: return
        if (lifecycle.state != PipelineState.LIVE) {
            Log.w(TAG, "[$id] audio not yet deliverable: $message")
            return
        }
        Log.e(TAG, "[$id] audio delivery failed: $message")
        outputFaulted(id, "audio delivery failed: $message")
    }

    /**
     * One output faulted after it was live (or while starting). Only that
     * output is failed. The session continues only if another output still runs.
     */
    private fun outputFaulted(id: String, message: String) {
        // Faults that arrive during teardown are part of the stop, not failures.
        if (released.get()) return
        val lifecycle = state.byId(id) ?: return
        if (!lifecycle.state.isActive) return
        Log.e(TAG, "[$id] output faulted: $message")
        mutate { it.fail(id, FailureReason.INTERNAL) }
        callbacks.onPipelineFailed(id, FailureReason.INTERNAL)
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
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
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
        return eglContext != EGL14.EGL_NO_CONTEXT
    }

    /** The Surface the single VirtualDisplay renders into. */
    fun captureSurfaceOrNull(): Surface? = captureSurface

    /**
     * Create the session's single VirtualDisplay onto the shared surface.
     *
     * Returns false (rather than throwing) when the projection is gone or
     * Android refuses, so the caller can fall back to the proven shared
     * path instead of dying mid-start.
     */
    private fun createVirtualDisplay(): Boolean {
        val projection = mediaProjection ?: run {
            Log.w(TAG, "no MediaProjection supplied; engine cannot own capture")
            return false
        }
        val surface = captureSurface ?: return false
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
            if (created) {
                Log.i(TAG, "virtual display created at ${sourceWidth}x$sourceHeight")
            }
            created
        } catch (error: Exception) {
            Log.e(TAG, "createVirtualDisplay refused: " + (error.message ?: "unknown"))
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

    /**
     * Reconnect attempts consumed in the CURRENT episode, per pipeline id.
     * An episode opens on a transport failure and closes on a successful
     * connect (the checker resets the count), so every later drop gets a
     * fresh bounded budget. Guarded by [stateLock] like the pipeline states.
     */
    private val episodeAttempts = HashMap<String, Int>()

    /**
     * Retry ONE failed output's transport after a post-startup drop.
     *
     * Socket-only retry through [OutputPipeline.retryTransport] (the library's
     * `reConnect`): the encoder, EGL surface and shared GL context are
     * untouched, so the sibling output is never disturbed. The bounded budget
     * and backoff are [DualReconnectPolicy]; the delay is handed to the
     * library, which reconnects after it on its own IO dispatcher — no timer
     * of ours to cancel on stop, because the release path's disconnect
     * cancels the pending retry coroutine.
     *
     * Called by the service (main thread) after its startup rule decided this
     * output may recover. Returns true only when the retry was accepted and
     * the output is STARTING again.
     */
    fun retryPipeline(id: String, reason: FailureReason, reasonText: String): Boolean {
        if (released.get()) return false
        val lifecycle = state.byId(id) ?: return false
        if (lifecycle.state != PipelineState.FAILED) return false
        if (!DualReconnectPolicy.isRetryable(reason, reasonText)) return false
        val used = synchronized(stateLock) { episodeAttempts[id] ?: 0 }
        if (!DualReconnectPolicy.canRetry(used)) return false
        val pipeline = synchronized(frameLock) { pipelines.firstOrNull { it.id == id } }
            ?: return false
        val attempt = used + 1
        val accepted = pipeline.output.retryTransport(
            DualReconnectPolicy.retryDelayMs(attempt), reasonText
        )
        if (!accepted) {
            Log.w(TAG, "[$id] transport retry refused; output stays failed")
            return false
        }
        synchronized(stateLock) {
            episodeAttempts[id] = attempt
            state = state.start(id)
        }
        Log.i(TAG, "[$id] transport retry accepted (attempt $attempt); awaiting reconnect")
        // The output is recovering on its own: report the episode so the
        // service can name it (attempt N of the budget) and mark the
        // recovery once this output is live again.
        callbacks.onPipelineReconnecting(id, attempt, reason)
        return true
    }

    /** True when this output's reconnect budget is exhausted (honest reporting). */
    fun reconnectsExhausted(id: String): Boolean =
        synchronized(stateLock) {
            !DualReconnectPolicy.canRetry(episodeAttempts[id] ?: 0)
        }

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
        mutate { it.stop(id) }
        // Removing from `pipelines` under the lock makes the very next
        // render pass skip it. If that was the last output, the session
        // is over and the loop exits.
        val removed = synchronized(frameLock) {
            val target = pipelines.firstOrNull { it.id == id }
            pipelines.removeAll { it.id == id }
            target
        }
        if (removed != null && eglDisplay != EGL14.EGL_NO_DISPLAY) {
            try {
                EGL14.eglMakeCurrent(
                    eglDisplay, scratchSurface, scratchSurface, eglContext
                )
                releasePipelineResources(removed)
            } catch (error: Exception) {
                Log.w(TAG, "[$id] stop: " + (error.message ?: "error"))
            }
        } else if (removed != null) {
            removed.output.release()
        }
        if (pipelines.isEmpty()) {
            running.set(false)
            synchronized(frameAvailableLock) { frameAvailableLock.notifyAll() }
        }
    }

    /**
     * Destroy one pipeline's EGL surface and encoder.
     *
     * MUST be called with the shared context current, i.e. from the
     * render thread. Releasing a window surface from an arbitrary thread
     * is undefined behaviour in EGL.
     */
    private fun releasePipelineResources(pipeline: Pipeline) {
        try {
            EGL14.eglDestroySurface(eglDisplay, pipeline.eglSurface)
        } catch (_: Exception) {
        }
        pipeline.output.release()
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
    fun releaseAsync() {
        // Stop accepting frames and wake the renderer FIRST, on the
        // caller's thread, so no new frame work starts behind our back.
        running.set(false)
        synchronized(frameAvailableLock) {
            frameAvailableLock.notifyAll()
        }
        // The GL teardown must not run on the main looper: it joins the
        // render thread and then issues EGL calls. Hand the whole sequence
        // to a short-lived background thread.
        Thread({
            try {
                releaseInternal(blocking = true)
            } catch (error: Throwable) {
                Log.e(TAG, "async engine release failed", error)
            }
        }, "DualOutputEngine-release").start()
    }

    private fun releaseInternal(blocking: Boolean) {
        if (!released.compareAndSet(false, true)) return
        running.set(false)
        // Release capture BEFORE the GL objects it renders into.
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
        }
        virtualDisplay = null
        // Stop the shared audio encoder BEFORE the transports it feeds are
        // released. Otherwise a buffer can reach a released RtmpClient, which
        // fails an output during a deliberate stop. `released` is already set,
        // so any late callback is dropped by the guards above.
        stopAudio()
        // Wake the renderer out of its bounded frame wait so teardown is
        // prompt instead of up to FRAME_WAIT_MS late.
        synchronized(frameAvailableLock) {
            frameAvailableLock.notifyAll()
        }
        if (blocking) {
            try {
                renderThread?.join(1_500)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        renderThread = null

        // GL objects belong to the render thread's context. Make it
        // current here (the thread has exited, but the context object is
        // still valid on this thread) before deleting anything.
        if (eglDisplay != EGL14.EGL_NO_DISPLAY && eglContext != EGL14.EGL_NO_CONTEXT) {
            try {
                EGL14.eglMakeCurrent(
                    eglDisplay, scratchSurface, scratchSurface, eglContext
                )
                synchronized(frameLock) {
                    for (pipeline in pipelines) {
                        EGL14.eglDestroySurface(eglDisplay, pipeline.eglSurface)
                        pipeline.output.release()
                    }
                    pipelines.clear()
                }
                renderer.release()
                if (sharedTextureId != 0) {
                    val textures = intArrayOf(sharedTextureId)
                    GLES20.glDeleteTextures(1, textures, 0)
                    sharedTextureId = 0
                }
            } catch (error: Exception) {
                Log.w(TAG, "GL teardown: " + (error.message ?: "error"))
            }
        } else {
            synchronized(frameLock) {
                for (pipeline in pipelines) pipeline.output.release()
                pipelines.clear()
            }
        }

        captureSurface?.release()
        captureSurface = null
        surfaceTexture?.release()
        surfaceTexture = null

        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            try {
                EGL14.eglMakeCurrent(
                    eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT
                )
                if (scratchSurface != EGL14.EGL_NO_SURFACE) {
                    EGL14.eglDestroySurface(eglDisplay, scratchSurface)
                }
                EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglTerminate(eglDisplay)
            } catch (error: Exception) {
                Log.w(TAG, "EGL teardown: " + (error.message ?: "error"))
            }
        }
        scratchSurface = EGL14.EGL_NO_SURFACE
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglContext = EGL14.EGL_NO_CONTEXT
        mutate { it.stopAll() }
        callbacks.onAllPipelinesEnded()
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
