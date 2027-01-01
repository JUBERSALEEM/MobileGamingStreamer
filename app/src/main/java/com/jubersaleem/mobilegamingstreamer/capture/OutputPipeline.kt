package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe as Probe

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.util.Log
import android.view.Surface
import com.pedro.common.ConnectChecker
import com.pedro.common.VideoCodec
import com.pedro.encoder.utils.CodecUtil
import com.pedro.encoder.utils.SpsColorPatcher
import com.pedro.rtmp.rtmp.RtmpClient
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Phase 2 (Android layer): ONE independent output pipeline.
 *
 * Owns exactly one `MediaCodec`, one input `Surface` (drawn into by the
 * shared GL renderer), one drain thread, and the transport for the CURRENT
 * connection. Two of these running side by side is "two independent
 * encoders": their resolutions, frame rates, SPS/PPS and transport are
 * separate, so a failure in one cannot touch the other.
 *
 * ## Transport generations (independent reconnection)
 * A transport (`RtmpClient`) lives for one connection only. When it is lost,
 * [openTransport] creates a NEW client for the next generation. The encoder,
 * its input surface and the shared renderer stay alive, so the healthy output
 * is never touched. Each client's callbacks carry its generation, and any
 * callback from a generation that is no longer current is dropped here, so
 * a late socket event from an old connection cannot change a replacement.
 *
 * Per-connection state is reset on the drain thread when the generation
 * changes: the LIVE proof ([onMediaSent]) and the keyframe gate. The SPS/PPS
 * declaration is cached and re-sent to each new client before it connects.
 *
 * ## Suspension
 * [supersedeTransport] suspends media. While suspended, encoded frames are
 * withheld rather than queued for a dead socket. Media resumes only when the
 * new generation connects ([resumeMedia]), and the new transport starts on a
 * keyframe.
 *
 * ## What this class deliberately does NOT own
 * - the capture session (`MediaProjection`) — there is still exactly one,
 *   owned by the service;
 * - the EGL context — shared, owned by [DualOutputEngine];
 * - the audio encoder — encoding audio twice would capture the mic twice
 *   and drift two clocks apart. Audio declaration is re-sent by the engine
 *   when a generation connects.
 *
 * ## Honesty
 * Encoded output is only ever produced by this pipeline's own codec. It
 * never re-uses another pipeline's buffers, and it reports its own real
 * configured size so the transport advertises the truth.
 */
internal class OutputPipeline(
    val id: String,
    val label: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrateBps: Int,
    val encoderName: String,
    private val transport: TransportListener,
    /**
     * Called when the drain loop dies while this pipeline is still running.
     * Without it a dead loop leaves the output reporting LIVE with no media.
     * The category is whatever the drain loop's honest failure source claims:
     * a drain death is DRAIN_ERROR, a destination write failure is NETWORK.
     */
    private val onFatal: ((String, EncoderFailureCategory) -> Unit)? = null,
    private val onEncoderFatal: ((OutputPipeline, Long, String, EncoderFailureCategory) -> Unit)? = null,
    /**
     * Called on the drain thread when the transport reports that a video frame
     * has actually been written to the socket, with the generation that did
     * it. This is the only evidence that lets a pipeline report LIVE: a
     * connection alone is not media. The engine ignores a stale generation.
     */
    private val onMediaSent: ((Long) -> Unit)? = null,
    private val onMeasuredBitrate: ((Long) -> Unit)? = null,
    /**
     * The workspace I-frame interval, in seconds, as requested. This pipeline
     * owns its own copy: the value is coerced to the supported 1–4 s window
     * here, so a bad request never reaches MediaCodec, and no other pipeline
     * shares this encoder's configuration.
     */
    requestedIframeSeconds: Int = EncoderConfig.DEFAULT_IFRAME_SECONDS,
    private val audioSampleRate: Int = 48_000,
    private val audioStereo: Boolean = true,
    val diagnosticLane: Int = 1,
    private val onVideoFormat: ((Long, Int, Int, String?) -> Unit)? = null,
    private val lineageSessionId: Long
) {
    /** Receives transport events, each tagged with the generation that produced it. */
    interface TransportListener {
        /** The transport of [generation] accepted the publish. Not LIVE: that needs media. */
        fun onTransportConnected(generation: Long)

        /** The transport of [generation] was lost or refused. Stale generations never arrive. */
        fun onTransportLost(generation: Long, reason: FailureReason, detail: String)
    }

    /** The interval this encoder is configured with (1–4 s, default 2). */
    val iframeSeconds: Int = EncoderConfig.iframeOrDefault(requestedIframeSeconds)

    @Volatile private var activeWidth: Int = width
    @Volatile private var activeHeight: Int = height
    @Volatile private var activeFps: Int = fps
    @Volatile private var activeBitrateBps: Int = bitrateBps
    @Volatile private var activeEncoderName: String = encoderName
    @Volatile private var encoderGeneration: Long = 1L
    /** Owner-scoped codec evidence identity: one group owner, never a global current codec. */
    internal val codecOwnerId: String = "dual-$id-" + System.identityHashCode(this)
    @Volatile private var diagnosticCodecGeneration: Long = 0L
    internal fun diagnosticCodecEvidence(): Probe.CodecIdentityEvidence? =
        Probe.ownerCodecEvidence(codecOwnerId, diagnosticCodecGeneration)
    private fun beginCodecEvidence() {
        diagnosticCodecGeneration = Probe.beginOwnerCodecGeneration(codecOwnerId)
    }
    private fun clearCodecEvidence() {
        diagnosticCodecGeneration = 0L
        Probe.clearOwnerCodecEvidence(codecOwnerId)
    }
    /** Engine teardown clears only this pipeline's owner evidence. */
    internal fun clearDiagnosticOwnerEvidence() = clearCodecEvidence()

    /** Covers codec transfer, drain handoff and presentation-owner transfer as one operation.
     * Serialized against whole-pipeline retirement ([releaseWith]) so the active
     * generation is either swapped atomically or retired atomically — never released
     * mid-transfer. */
    private val ownershipLock = Any()

    internal fun <T> withOwnershipTransfer(action: () -> T): T = synchronized(ownershipLock, action)

    internal data class PreparedCodecCandidate(
        val codec: MediaCodec,
        val surface: Surface,
        val encoderName: String,
        val spec: MediaGraphTransaction.Spec
    )

    /** An active generation given up for retirement. Returned to the engine only —
     * the caller hands it to the retirement coordinator; the old drain is never
     * awaited here. */
    internal class DetachedGenerationReceipt(
        val label: String,
        val generation: Long,
        val codec: MediaCodec,
        val surface: Surface,
        val drainThread: Thread?,
        /** Records the old drain's exceptional termination; null when it exited normally. */
        val drainFailure: java.util.concurrent.atomic.AtomicReference<Throwable>? = null
    )

    /**
     * The exact config key the encoder is currently working at — the live "WxH@fps"
     * this pipeline represents. Used to fence health windows to the live configuration.
     */
    internal fun currentEncoderConfigKey(): String =
        com.jubersaleem.mobilegamingstreamer.capture.DeviceCapabilityQualification.configKey(currentWidth(), currentHeight(), currentFps())

    internal fun currentEncoderGeneration(): Long =
        encoderParent?.currentEncoderGeneration() ?: encoderGeneration

    internal fun currentWidth(): Int = encoderParent?.currentWidth() ?: activeWidth
    internal fun currentHeight(): Int = encoderParent?.currentHeight() ?: activeHeight
    internal fun currentFps(): Int = encoderParent?.currentFps() ?: activeFps
    internal fun currentBitrateBps(): Int = encoderParent?.currentBitrateBps() ?: activeBitrateBps
    internal fun currentEncoderName(): String = encoderParent?.currentEncoderName() ?: activeEncoderName

    internal fun activeSpec(
        destinationIds: Set<String>,
        audioBitrateBps: Int = 128_000,
        audioInputGeneration: Long = 1L
    ): MediaGraphTransaction.Spec {
        encoderParent?.let { return it.activeSpec(destinationIds, audioBitrateBps, audioInputGeneration) }
        return synchronized(codecControlLock) {
            MediaGraphTransaction.Spec(
                groupId = id,
                width = activeWidth,
                height = activeHeight,
                fps = activeFps,
                bitrateBps = activeBitrateBps,
                videoCodec = "H264",
                encoderName = activeEncoderName,
                audioSampleRate = audioSampleRate,
                audioStereo = audioStereo,
                audioBitrateBps = audioBitrateBps,
                audioInputGeneration = audioInputGeneration,
                destinationIds = destinationIds
            )
        }
    }

    // One codec producer, independent bounded RTMP/keyframe/generation state per member.
    @Volatile private var encoderParent: OutputPipeline? = null
    private val groupLock = Any()
    private val destinationReleaseCompletion = ResourceCompletion()
    /** Set once retirement is handed off; the same future is returned to every caller. */
    private var retirementFuture: java.util.concurrent.CompletableFuture<Unit>? = null
    private var actualFormat: Triple<Int, Int, String?>? = null
    /** Verified canvas and generation from INFO_OUTPUT_FORMAT_CHANGED, never a requested profile. */
    fun verifiedCanvas(): Pair<Int, Int>? {
        encoderParent?.let { return it.verifiedCanvas() }
        val (gen, format) = synchronized(codecControlLock) { synchronized(groupLock) {
            encoderGeneration to actualFormat
        } }
        return format?.takeIf { it.third == null && gen > 0L }?.let { it.first to it.second }
    }
    fun activeEncoderGeneration(): Long? {
        val parent = encoderParent
        val gen = synchronized(codecControlLock) { (parent ?: this).encoderGeneration }
        return gen.takeIf { it > 0L }
    }
    /** Only a format reported by the currently active codec generation is evidence. */
    internal fun hasVerifiedVideoFormat(expectedGeneration: Long, width: Int, height: Int): Boolean {
        encoderParent?.let { return it.hasVerifiedVideoFormat(expectedGeneration, width, height) }
        return synchronized(codecControlLock) {
            if (encoderGeneration != expectedGeneration || codec == null) false
            else synchronized(groupLock) {
                actualFormat?.let { it.first == width && it.second == height && it.third == null } == true
            }
        }
    }
    private val consumers = java.util.concurrent.CopyOnWriteArrayList<OutputPipeline>().apply { add(this@OutputPipeline) }
    fun attachConsumer(child: OutputPipeline) {
        check(child !== this && child.encoderParent == null && !closed)
        check(child.width == width && child.height == height && child.fps == fps && child.bitrateBps == bitrateBps && child.iframeSeconds == iframeSeconds)
        val (formatGeneration, format) = synchronized(codecControlLock) { synchronized(groupLock) {
            check(pausedVideoTransition == null) { "encoder transition in progress" }
            child.encoderParent = this
            child.startedAtMs = startedAtMs
            child.running.set(true)
            child.cachedVideoConfig = cachedVideoConfig
            consumers.add(child)
            encoderGeneration to actualFormat
        } }
        format?.let { child.onVideoFormat?.invoke(formatGeneration, it.first, it.second, it.third) }
    }
    /** Ends only this destination; group encoder remains until its final member retires. */
    fun releaseDestination() {
        destinationReleaseCompletion.runOnce {
            synchronized(transportLock) { closed = true; suspended = true; generation++ }
            activeClient.disconnect()
        }.join()
    }

    /** Drain-thread only. Makes the media callback fire once per transport generation. */
    private var mediaReported = false

    /** Drain-thread only. A new transport must begin on a keyframe. */
    private var awaitingKeyframe = true

    /** Drain-thread only. Bounds this output's own transport backlog. */
    private val backlog = VideoBacklogPolicy.forOutput(fps)
    private val frameAdmission = EncoderFrameAdmission()
    private val keyframeCadence = KeyframeCadence()
    private val keyframeRetry = KeyframeRetryPolicy()
    private var lastKeyframeRequestError: String? = null
    private var lastKeyframeRequestLogMs = 0L
    /** Explicit ADB-dumps-only continuity snapshot; drain-thread-owned. */
    internal val keyframeRequestError: String? get() = lastKeyframeRequestError
    internal fun keyframeWithheldMs(now: Long): Long = keyframeRetry.awaitingDurationMs(now)

    /** Start/reset one bounded keyframe withhold episode and issue the first request. */
    private fun beginKeyframeWait(now: Long, issueRequest: Boolean = true) {
        awaitingKeyframe = true
        keyframeDeadlineReported = false
        keyframeRetry.onKeyframeOrResume()
        if (issueRequest && keyframeRetry.onAwaiting(now)) requestKeyframe()
    }

    @Volatile private var codec: MediaCodec? = null
    // Setter/codec teardown linearize without holding any socket or engine lock.
    private val codecControlLock = Any()
    private data class PausedVideoMember(val member: OutputPipeline, val client: RtmpClient, val transportGeneration: Long)
    private var pausedVideoTransition: VideoPublicationBatch<PausedVideoMember>? = null
    private var inputSurface: Surface? = null
    private var drainThread: Thread? = null
    /** Per-drain exceptional-termination records, keyed by drain thread identity. */
    private val drainFailures = java.util.concurrent.ConcurrentHashMap<Thread, java.util.concurrent.atomic.AtomicReference<Throwable>>()
    private val running = AtomicBoolean(false)
    private val info = MediaCodec.BufferInfo()

    /** Serialises generation changes, the client swap and the release. */
    private val transportLock = Any()

    /** Monotonic transport identity. Written only under [transportLock]. */
    @Volatile private var generation: Long = INITIAL_GENERATION

    /** Generation whose transport has connected. Lets a watchdog tell "still connecting". */
    @Volatile private var connectedGeneration: Long = 0L

    /** Set once [release] has begun. No transport may be opened after it. */
    @Volatile private var closed = false

    /** Media is withheld while true: an outage is in progress or no transport is up. */
    @Volatile private var suspended = true

    @Volatile private var activeClient: RtmpClient = RtmpClient(gatedChecker(INITIAL_GENERATION))

    @Volatile private var sentSpsPps = false

    /** The codec's SPS/PPS, cached so every later transport can be declared before it connects. */
    @Volatile private var cachedVideoConfig: EncoderVideoConfig? = null

    @Volatile private var startedAtMs = 0L
    @Volatile private var frameCount = 0L
    @Volatile private var lastError: String? = null

    /** True once the codec is producing. */
    val isActive: Boolean get() = running.get()

    // This is codec-owned rather than destination-owned. A group leader's
    // transport may retire while its encoder still feeds surviving siblings.
    private val encoderOutputCounter = EncoderOutputCounter()
    // Shared-encoder children use their leader's tracker and allocate no ring.
    private val frameLineage by lazy { VideoFrameLineage(lineageSessionId) }
    private fun lineage(): VideoFrameLineage = encoderParent?.lineage() ?: frameLineage
    internal fun offerLineage(ptsNs: Long, captureGeneration: Long, captureSequence: Long,
        producerTimestampNs: Long, captureAcquiredAtMs: Long): Boolean =
        lineage().offer(ptsNs, captureGeneration, captureSequence, producerTimestampNs, captureAcquiredAtMs)
    internal fun renderedLineage(ptsNs: Long, sampledScreen: Boolean) = lineage().rendered(ptsNs, sampledScreen)
    internal fun cancelLineage(ptsNs: Long) = lineage().cancel(ptsNs)
    internal fun presentedLineage(ptsNs: Long, expectedEncoderGeneration: Long): Boolean =
        EncoderGenerationFence.applyIfCurrent(codecControlLock, expectedEncoderGeneration,
            { encoderGeneration }, { running.get() && !closed }) { lineage().presented(ptsNs) }
    internal fun lineageMatch(captureGeneration: Long, nowMs: Long): VideoFrameLineage.Match? {
        val (ownerGeneration, client) = synchronized(transportLock) {
            if (closed || suspended) return null
            generation to activeClient
        }
        val stats = client.deliveryStats.readinessSnapshot()
        val match = lineage().match(captureGeneration, stats, nowMs, ownerGeneration,
            encoderParent?.id ?: id, id) ?: return null
        return synchronized(transportLock) {
            val latest = client.deliveryStats.readinessSnapshot()
            if (!closed && !suspended && generation == ownerGeneration && activeClient === client &&
                latest.generation == stats.generation && latest.event == stats.event && latest.failure == null &&
                latest.lastVideoMediaPtsUs == stats.lastVideoMediaPtsUs && latest.lastVideoMediaMs == stats.lastVideoMediaMs)
                match else null
        }
    }
    internal data class MediaObservation(val first: com.pedro.rtmp.rtmp.DeliveryStats.Snapshot,
        val second: VideoFrameLineage.Match?, val transportGeneration: Long, val owner: OutputPipeline)

    /** Return status and lineage from the same transport observation. A caller
     * must not combine independently sampled snapshots across a reconnect. */
    internal fun deliveryWithLineage(captureGeneration: Long, nowMs: Long, includeRates: Boolean = true): MediaObservation? {
        val result = TransportSnapshotFence.captureCorrelated(
            owner = { synchronized(transportLock) {
                if (closed || suspended) null else generation to activeClient
            } },
            read = { if (includeRates) it.deliveryStats.snapshot() else it.deliveryStats.readinessSnapshot() },
            correlate = { ownerGeneration, stats -> ownerGeneration to lineage().match(captureGeneration, stats, nowMs,
                ownerGeneration, encoderParent?.id ?: id, id) },
            current = { ownerGeneration, client, stats -> synchronized(transportLock) {
                val latest = client.deliveryStats.readinessSnapshot()
                when {
                    closed || suspended || generation != ownerGeneration || activeClient !== client ||
                        latest.generation != stats.generation || latest.event != stats.event ||
                        latest.eventMs != stats.eventMs || latest.failure != stats.failure ||
                        latest.failureMs != stats.failureMs -> TransportSnapshotFence.CorrelationCheck.INVALID
                    latest.lastVideoMediaPtsUs != stats.lastVideoMediaPtsUs ||
                        latest.lastVideoMediaMs != stats.lastVideoMediaMs -> TransportSnapshotFence.CorrelationCheck.MEDIA_CHANGED
                    else -> TransportSnapshotFence.CorrelationCheck.CURRENT
                }
            } }) ?: return null
        val (ownerGeneration, videoMatch) = result.second ?: return null
        return MediaObservation(result.first, videoMatch, ownerGeneration, this)
    }

    /** Match AAC against this exact destination observation, checking the
     * transport owner and sender before and after the correlation read. */
    internal fun audioLineageMatch(tracker: SharedCodecSocketLineage, slot: Int,
        observation: MediaObservation, nowMs: Long): SharedCodecSocketLineage.Match? {
        val (ownerGeneration, client) = synchronized(transportLock) {
            if (observation.owner !== this || closed || suspended || generation != observation.transportGeneration) return null
            generation to activeClient
        }
        fun current(): Boolean = synchronized(transportLock) {
            val latest = client.deliveryStats.readinessSnapshot()
            val expected = observation.first
            !closed && !suspended && generation == ownerGeneration && activeClient === client &&
                latest.generation == expected.generation && latest.event == expected.event &&
                latest.eventMs == expected.eventMs && latest.failure == null && expected.failure == null &&
                latest.lastAudioMediaPtsUs == expected.lastAudioMediaPtsUs &&
                latest.lastAudioMediaMs == expected.lastAudioMediaMs
        }
        if (!current()) return null
        val match = tracker.match(slot, observation.first, nowMs) ?: return null
        return match.takeIf { current() }
    }
    internal fun encodedOutputSnapshot(): EncoderOutputCounter.Snapshot =
        encoderParent?.encodedOutputSnapshot() ?: encoderOutputCounter.snapshot()

    val lastErrorLine: String? get() = lastError

    /** The transport generation currently allowed to act. */
    fun currentGeneration(): Long = generation

    /** True once the transport of [gen] has connected at least once. */
    fun hasConnected(gen: Long): Boolean = connectedGeneration == gen

    /** Measured fps since start; 0 when nothing has been encoded yet. */
    fun measuredFps(): Double {
        val start = startedAtMs
        if (start <= 0L) return 0.0
        val elapsed = android.os.SystemClock.elapsedRealtime() - start
        if (elapsed <= 0L) return 0.0
        return frameCount * 1000.0 / elapsed
    }

    private val spsColorPatcher = SpsColorPatcher()

    /** Shared AVC MediaFormat for initial and switched codecs. BT.709 colour
     * keys are required on API 24+ so the codec emits an SPS VUI matching the
     * SDR signal; hardware otherwise defaults to BT.601/SMPTE170M on 720p/1080p
     * and receivers decode with the wrong colour matrix. */
    private fun configureVideoFormat(format: MediaFormat, requestedBitrateBps: Int,
        requestedFps: Int, iframeSeconds: Int) {
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        format.setInteger(MediaFormat.KEY_BIT_RATE, requestedBitrateBps)
        format.setInteger(MediaFormat.KEY_FRAME_RATE, requestedFps)
        format.setInteger(MediaFormat.KEY_ROTATION, 0)
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, iframeSeconds)
        if (android.os.Build.VERSION.SDK_INT >= 24) {
            format.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            format.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            format.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
        }
    }

    /** Match RootEncoder's classic codec rate control: CBR when the selected
     * hardware encoder advertises it, VBR otherwise. VBR leaves static-then-motion
     * gameplay starved and macroblocked on codecs that conserve bits too eagerly. */
    private fun applyBitrateMode(format: MediaFormat, codecInfo: MediaCodecInfo) {
        // KEY_BITRATE_MODE and CodecUtil.isCBRModeSupported are available from
        // API 21 (matching RootEncoder's VideoEncoder). Guarding at 29 used to
        // leave API 21-28 devices on default VBR even when CBR was advertised.
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.LOLLIPOP) return
        val cbr = try {
            CodecUtil.isCBRModeSupported(codecInfo, MediaFormat.MIMETYPE_VIDEO_AVC)
        } catch (_: Exception) { false }
        format.setInteger(
            MediaFormat.KEY_BITRATE_MODE,
            if (cbr) MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
            else MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
        )
    }

    /**
     * Create and start this pipeline's encoder.
     *
     * @return the encoder input `Surface`, or null when the device refused
     *   (no codec supports the size/rate, or a second session cannot be
     *   opened). A null here is reported as ENCODER_UNAVAILABLE and never
     *   silently falls back to a different resolution.
     */
    fun startEncoder(): Surface? {
        if (codec != null) return inputSurface
        Log.i(TAG, "[$id] encoder I-frame interval configured: ${iframeSeconds}s")
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height)
        configureVideoFormat(format, bitrateBps, fps, iframeSeconds)
        val candidates = try {
            // A generic MIME lookup can choose software despite hardware preflight.
            val discovered = EncoderCapabilityProbe.listSurfaceAvcEncodersDetailed()
            val eligible = discovered.encoders.filter { encoderName.isBlank() || it.name == encoderName }
            var unknown = !discovered.complete
            val matched = eligible.filter {
                when (EncoderCapabilityProbe.comboAnswer(listOf(it), width, height, fps)) {
                    true -> true
                    false -> false
                    null -> { unknown = true; false }
                }
            }
            if (matched.isEmpty()) {
                throw IllegalStateException(if (unknown)
                    "Hardware H.264 configuration could not be verified for ${width}x$height@$fps"
                    else "No matching hardware H.264 encoder advertises ${width}x$height@$fps")
            }
            matched
        } catch (error: Exception) {
            lastError = sanitizeDiagnosticText("encoder create failed: ${error.message ?: "unknown"}")
            return null
        }
        for (hardware in candidates) {
            val initAttempt = EncoderInitConfigurationContext.forEncoder(
                hardware.name, bitrateBps, iframeSeconds
            )?.let { formatContext ->
                EncoderCapabilityProbe.beginInitAttempt(lineageSessionId, width, height, fps, formatContext)
            }
            var initAttemptCompleted = false
            var configureAttempted = false
            var active: MediaCodec? = null
            var createdSurface: Surface? = null
            try {
                val created = MediaCodec.createByCodecName(hardware.name)
                active = created
                configureAttempted = true
                applyBitrateMode(format, hardware)
                created.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                val surface = created.createInputSurface()
                createdSurface = surface
                // Establish this group owner's identity BEFORE the codec starts
                // so its first format/parameter-set callback has a live generation.
                beginCodecEvidence()
                created.start()
                EncoderCapabilityProbe.completeInitAttempt(initAttempt, CapabilityState.SUPPORTED)
                initAttemptCompleted = true
                codec = created
                inputSurface = surface
                activeEncoderName = hardware.name
                running.set(true)
                startedAtMs = android.os.SystemClock.elapsedRealtime()
                frameCount = 0
                sentSpsPps = false
                drainThread = startDrain(created, threadName = "MGS-pipeline-$id")
                Log.i(TAG, "[$id] encoder started (${hardware.name}): ${width}x$height @ ${fps}fps, ${bitrateBps / 1000}kbps")
                return surface
            } catch (error: Exception) {
                clearCodecEvidence()
                lastError = sanitizeDiagnosticText("encoder configure failed: ${error.message ?: "unknown"}")
                EncoderCapabilityProbe.completeInitAttempt(
                    initAttempt, if (configureAttempted) CapabilityState.UNSUPPORTED else CapabilityState.UNKNOWN
                )
                initAttemptCompleted = true
                try { active?.stop() } catch (_: Exception) { }
                try { active?.release() } catch (_: Exception) { }
                try { createdSurface?.release() } catch (_: Exception) { }
            } finally {
                if (!initAttemptCompleted) EncoderCapabilityProbe.cancelInitAttempt(initAttempt)
            }
        }
        return null
    }

    /**
     * Send one shared audio access unit on the current transport.
     *
     * Audio is encoded ONCE by the engine and fanned out here, so every
     * output carries the same AAC frames on the same clock. Each client
     * clones the buffer into its own queue (RootEncoder 2.8.1
     * `BaseSender.sendMediaFrame`), so sharing it is safe.
     */
    fun sendAudio(buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        // Each destination gets independent cursor/metadata state, not another sender's mutations.
        val frameInfo = MediaCodec.BufferInfo().apply {
            set(info.offset, info.size, info.presentationTimeUs, info.flags)
        }
        // RootEncoder copies to its bounded local queue here; it does not do socket I/O.
        // Serialize that admission with supersede/release so an old client cannot
        // receive audio after its transport generation has been retired.
        synchronized(transportLock) {
            if (closed || suspended) return
            activeClient.sendAudio(buffer.duplicate(), frameInfo)
        }
    }

    /**
     * Declare the AAC stream before the first audio frame.
     *
     * Verified against RootEncoder 2.8.1: `RtmpClient` exposes only
     * `setAudioInfo(sampleRate, isStereo)` and `RtmpSender` builds the AAC
     * sequence header itself (`AacPacket.sendAudioInfo`). There is no
     * ByteBuffer overload, so the encoder's csd-0 must NOT be passed here.
     */
    fun sendAudioInfo() {
        activeClient.setAudioCodec(com.pedro.common.AudioCodec.AAC)
        activeClient.setAudioInfo(audioSampleRate, audioStereo)
    }

    private fun configure(client: RtmpClient) {
        client.enableVideoOwnership()
        // Declare audio before RTMP connect builds its metadata/packetizers.
        client.setAudioCodec(com.pedro.common.AudioCodec.AAC)
        client.setAudioInfo(audioSampleRate, audioStereo)
        client.setVideoCodec(VideoCodec.H264)
        // Callers hold the encoder owner's codec lock through transport install,
        // so a concurrent replacement cannot mix or supersede this profile.
        val owner = encoderParent ?: this
        TransportVideoProfile(owner.activeWidth, owner.activeHeight, owner.activeFps).apply(
            client::setVideoResolution, client::setFps) { capacity ->
            try {
                client.resizeCache(capacity)
            } catch (error: RuntimeException) {
                Log.w(TAG, "[$id] could not bound transport queue: ${error.javaClass.simpleName}")
            }
        }
    }

    /** Connect the first transport. Generation [INITIAL_GENERATION]. */
    fun connect(url: String) {
        val owner = encoderParent ?: this
        val current = synchronized(owner.codecControlLock) {
            if (!isCurrent(INITIAL_GENERATION)) return
            activeClient.also { configure(it) }
        }
        try {
            current.connect(url)
        } catch (_: RuntimeException) {
            if (isCurrent(INITIAL_GENERATION)) {
                transport.onTransportLost(INITIAL_GENERATION, FailureReason.TRANSPORT_FAILED, "connect call failed")
            }
        }
        if (!isCurrent(INITIAL_GENERATION)) closeTransport(current)
    }

    /**
     * Open a NEW transport generation for a reconnect attempt, to the SAME
     * [url] the output was created with. The encoder and surface are reused.
     *
     * @return the new generation, [TRANSPORT_TRANSITION_BUSY] while encoder
     *   replacement owns the transport, or [NO_TRANSPORT] after release.
     */
    fun openTransport(url: String): Long {
        val owner = encoderParent ?: this
        var transitionBusy = false
        val opened: Pair<Long, RtmpClient>? = synchronized(owner.codecControlLock) {
            synchronized(transportLock) {
                if (closed || owner.pausedVideoTransition != null) {
                    transitionBusy = !closed && owner.pausedVideoTransition != null
                    null
                } else {
                    val gen = generation + 1
                    generation = gen
                    val client = RtmpClient(gatedChecker(gen))
                    configure(client)
                    // Declare the video before connecting: the new transport must not
                    // wait for the codec to re-announce SPS/PPS, which it does once.
                    cachedVideoConfig?.forGeneration(owner.encoderGeneration)?.let { config ->
                        client.setVideoInfo(ByteBuffer.wrap(config.sps), ByteBuffer.wrap(config.pps), null)
                    }
                    activeClient = client
                    Pair(gen, client)
                }
            }
        }
        if (opened == null) return if (transitionBusy) TRANSPORT_TRANSITION_BUSY else NO_TRANSPORT
        val (gen, client) = opened
        try {
            client.connect(url)
        } catch (error: RuntimeException) {
            // Reported as a failed attempt of THIS generation, never silently dropped.
            transport.onTransportLost(gen, FailureReason.TRANSPORT_FAILED, "connect call failed")
        }
        // A release that began while connect was running may have missed this
        // client. Close it here so no socket outlives the pipeline.
        if (closed) closeTransport(client)
        return gen
    }

    /**
     * End the current transport generation, without touching the socket. Its
     * late callbacks are dropped from this point on, and media is suspended.
     * The encoder keeps running, so a later [openTransport] reuses it.
     *
     * Returns the superseded client for [closeTransport]. Callers invoke that
     * OUTSIDE their own locks: a socket close may join a sender thread that is
     * itself waiting on those locks.
     */
    fun supersedeTransport(): RtmpClient = synchronized(transportLock) {
        generation += 1
        suspended = true
        activeClient
    }

    /** Snapshot belongs to one transport generation; never blocks on network I/O. */
    /** Video-specific delivery progress: authoritative DeliveryStats generation
     * plus the last successful video/audio socket-write timestamps. */
    fun videoDeliveryProgress(): Triple<Long, Long?, Long?>? = synchronized(transportLock) {
        if (closed || suspended) null else {
            val stats = activeClient.deliveryStats
            val ready = stats.readinessSnapshot()
            Triple(stats.generation(), ready.lastVideoMs, ready.lastAudioMs)
        }
    }

    /** One generation's non-blocking transport counters; no socket I/O. */
    internal fun smartAutoObservation(live: Boolean, captureHealthy: Boolean): IndependentSmartAuto.Observation? = synchronized(transportLock) {
        if (closed || suspended) null else IndependentSmartAuto.Observation(
            generation, activeClient.bytesSend, activeClient.getItemsInCache(),
            VideoBacklogPolicy.highWaterFor(currentFps()), activeClient.droppedVideoFrames,
            backlog.droppedFrames, encodedOutputSnapshot(), live, captureHealthy)
    }

    /** Avoid returning the previous client's diagnostics if a transport swap
     * races the bounded rate-window scan. No socket I/O under transportLock. */
    fun deliverySnapshot(): com.pedro.rtmp.rtmp.DeliveryStats.Snapshot? = currentDeliverySnapshot(true)
    /** Authoritative current owner transport generation; null when no transport is active. */
    fun diagnosticTransportGeneration(): Long? = synchronized(transportLock) {
        generation.takeIf { !closed && !suspended && it > 0L }
    }
    internal fun deliveryReadinessSnapshot(): com.pedro.rtmp.rtmp.DeliveryStats.Snapshot? = currentDeliverySnapshot(false)
    private fun currentDeliverySnapshot(includeRates: Boolean): com.pedro.rtmp.rtmp.DeliveryStats.Snapshot? {
        return TransportSnapshotFence.capture(
            owner = { synchronized(transportLock) {
                if (closed || suspended) null else generation to activeClient
            } },
            read = { if (includeRates) it.deliveryStats.snapshot() else it.deliveryStats.readinessSnapshot() },
            current = { ownerGeneration, client, snapshot -> synchronized(transportLock) {
                !closed && !suspended && generation == ownerGeneration && activeClient === client &&
                    client.deliveryStats.isCurrent(snapshot.generation)
            } })
    }

    fun diagnosticSentFrames(): Long? = synchronized(transportLock) {
        if (closed || suspended) null else activeClient.sentVideoFrames
    }

    /** Close a client returned by [supersedeTransport]. Safe to call with any client. */
    fun closeTransport(superseded: RtmpClient, requireCompletion: Boolean = false) {
        try { superseded.disconnect() }
        catch (error: Exception) {
            Probe.record(Probe.Stage.STAGE_ERROR, lane = diagnosticLane)
            Log.w(TAG, "[$id] transport close failed: " + error.javaClass.simpleName)
            if (requireCompletion) throw error
        }
    }

    /**
     * Resume media after [gen] connected. Ignored for a stale generation. The
     * next frame sent is a keyframe, which the codec is asked for now.
     */
    fun resumeMedia(gen: Long) {
        // A callback can pass its initial generation check, then lose the
        // connection while onTransportConnected runs. Serialize the final
        // resume with supersede/release so an old callback cannot re-open it.
        val resumed = TransportGenerationGuard.applyIfCurrent(transportLock, gen,
            { generation }, { closed || !suspended }) { suspended = false }
        if (resumed) requestKeyframe() // codec I/O stays outside the transport lock
    }

    /** Video frames withheld by the backlog policy (diagnostics). */
    val droppedVideoFrames: Long get() = backlog.droppedFrames
    /** Explicit ADB-dumps-only continuity snapshot; drain-thread-owned, never actuation. */
    internal val keyframeGapUs: Long? get() = keyframeCadence.lastGapUs
    internal val awaitingKeyframeNow: Boolean get() = awaitingKeyframe

    fun disconnect() {
        try {
            activeClient.disconnect()
        } catch (_: Exception) {
        }
    }

    /** Runtime retune: no projection, reconnect or YouTube API dependency. */
    fun setVideoBitrate(bps: Int): Boolean {
        encoderParent?.let { return it.setVideoBitrate(bps) }
        return synchronized(codecControlLock) {
            val active = codec
            if (!running.get() || active == null) return@synchronized false
            try {
                active.setParameters(android.os.Bundle().apply {
                    putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, bps)
                })
                activeBitrateBps = bps
                synchronized(groupLock) {
                    for (member in consumers) member.activeBitrateBps = bps
                }
                true
            } catch (error: Exception) {
                Log.w(TAG, "[$id] bitrate retune refused: ${error.javaClass.simpleName}")
                false
            }
        }
    }

    internal fun prepareCandidateCodec(requested: MediaGraphTransaction.Spec): PreparedCodecCandidate? {
        if (encoderParent != null || closed || !running.get()) return null
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, requested.width, requested.height)
        configureVideoFormat(format, requested.bitrateBps, requested.fps, iframeSeconds)
        val candidates = try {
            val discovered = EncoderCapabilityProbe.listSurfaceAvcEncodersDetailed()
            val requestedName = requested.encoderName.ifBlank { activeEncoderName }
            val primaryEligible = discovered.encoders.filter { requestedName.isBlank() || it.name == requestedName }
            val eligible = if (requested.encoderName.isBlank() && primaryEligible.size < discovered.encoders.size) {
                (primaryEligible + discovered.encoders).distinctBy { it.name }
            } else primaryEligible
            var unknown = !discovered.complete
            val matched = eligible.filter {
                when (EncoderCapabilityProbe.comboAnswer(listOf(it), requested.width, requested.height, requested.fps)) {
                    true -> true
                    false -> false
                    null -> { unknown = true; false }
                }
            }
            if (matched.isEmpty()) {
                throw IllegalStateException(if (unknown)
                    "Hardware H.264 configuration could not be verified for ${requested.width}x${requested.height}@${requested.fps}"
                    else "No matching hardware H.264 encoder advertises ${requested.width}x${requested.height}@${requested.fps}")
            }
            matched
        } catch (error: Exception) {
            lastError = sanitizeDiagnosticText("candidate encoder create failed: ${error.message ?: "unknown"}")
            return null
        }
        for (hardware in candidates) {
            val initAttempt = EncoderInitConfigurationContext.forEncoder(
                hardware.name, requested.bitrateBps, iframeSeconds
            )?.let { formatContext ->
                EncoderCapabilityProbe.beginInitAttempt(
                    lineageSessionId, requested.width, requested.height, requested.fps, formatContext
                )
            }
            var initAttemptCompleted = false
            var configureAttempted = false
            var candidateCodec: MediaCodec? = null
            var createdSurface: Surface? = null
            try {
                val created = MediaCodec.createByCodecName(hardware.name)
                candidateCodec = created
                configureAttempted = true
                applyBitrateMode(format, hardware)
                created.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                val surface = created.createInputSurface()
                createdSurface = surface
                created.start()
                EncoderCapabilityProbe.completeInitAttempt(initAttempt, CapabilityState.SUPPORTED)
                initAttemptCompleted = true
                return PreparedCodecCandidate(
                    codec = created,
                    surface = surface,
                    encoderName = hardware.name,
                    spec = requested.copy(encoderName = if (requested.encoderName.isNotBlank()) requested.encoderName else hardware.name)
                )
            } catch (error: Exception) {
                lastError = sanitizeDiagnosticText("candidate encoder configure failed: ${error.message ?: "unknown"}")
                EncoderCapabilityProbe.completeInitAttempt(
                    initAttempt, if (configureAttempted) CapabilityState.UNSUPPORTED else CapabilityState.UNKNOWN
                )
                initAttemptCompleted = true
                try { candidateCodec?.stop() } catch (_: Exception) { }
                try { candidateCodec?.release() } catch (_: Exception) { }
                try { createdSurface?.release() } catch (_: Exception) { }
            } finally {
                if (!initAttemptCompleted) EncoderCapabilityProbe.cancelInitAttempt(initAttempt)
            }
        }
        return null
    }

    /** Pause every destination first, then check that no old packetization/write is
     * in flight. This is non-blocking and must be acquired before the render-owner
     * switch. A busy sender leaves the current codec intact and can be retried. */
    internal fun prepareVideoPublicationTransition(): Boolean {
        if (encoderParent != null) return false
        val prepared = synchronized(codecControlLock) {
            if (pausedVideoTransition != null || !running.get() || closed || codec == null) false
            else {
                val members = synchronized(groupLock) { consumers.toList() }
                val entries = members.mapNotNull { member ->
                    synchronized(member.transportLock) {
                        if (member.closed) null else PausedVideoMember(member, member.activeClient, member.generation)
                    }
                }
                if (entries.size != members.size) false else {
                    val batch = VideoPublicationBatch.acquire(entries,
                        pause = { entry ->
                            entry.client.pauseVideoPublication().also { paused ->
                                if (paused) entry.member.beginKeyframeWait(
                                    android.os.SystemClock.elapsedRealtime(), issueRequest = false)
                            }
                        },
                        idle = { it.client.videoPublicationIdle() },
                        resume = { it.client.resumeVideoPublication() },
                        invalidate = { it.client.invalidatePausedVideoPublication() })
                    pausedVideoTransition = batch
                    batch != null
                }
            }
        }
        if (!prepared) requestKeyframe()
        return prepared
    }

    internal fun cancelVideoPublicationTransition() {
        val cancelled = synchronized(codecControlLock) {
            val paused = pausedVideoTransition ?: return@synchronized false
            pausedVideoTransition = null
            paused.cancel()
            true
        }
        if (cancelled) requestKeyframe()
    }

    /**
     * Atomically swaps in the candidate generation and returns the detached
     * receipt for the previous one. Never waits for the old drain, old presenter
     * or GPU completion: the old drain is free to exit on its own, the old
     * codec/drain/presenter are handed to the retirement coordinator by the
     * caller. The caller must also have paused the shared publication batch.
     *
     * Returns null when the active generation cannot be detached; in that case
     * the switch has NO side effects and the active stream keeps running.
     */
    internal fun switchToCandidateCodec(candidate: PreparedCodecCandidate): DetachedGenerationReceipt? {
        if (encoderParent != null) return null
        var nextGen = 0L
        var receipt: DetachedGenerationReceipt? = null
        synchronized(ownershipLock) {
            val currentCodec = codec
            val currentSurface = inputSurface
            if (!running.get() || closed || currentCodec == null || currentSurface == null) return null
            val priorDrain = drainThread
            val paused = pausedVideoTransition ?: return null
            val liveMembers = synchronized(groupLock) { consumers.toList() }
            if (liveMembers.size != paused.entries.size || !paused.commit { entry ->
                    entry.member in liveMembers && synchronized(entry.member.transportLock) {
                        !entry.member.closed && entry.member.generation == entry.transportGeneration &&
                            entry.member.activeClient === entry.client
                    }
                }) return null
            // Every paused publication finished before ownership was invalidated.
            pausedVideoTransition = null
            codec = candidate.codec
            inputSurface = candidate.surface
            activeWidth = candidate.spec.width
            activeHeight = candidate.spec.height
            activeFps = candidate.spec.fps
            activeBitrateBps = candidate.spec.bitrateBps
            activeEncoderName = candidate.spec.encoderName.ifBlank { candidate.encoderName }
            encoderGeneration += 1L
            nextGen = encoderGeneration
            // Replacement codec ownership is established before its drain starts;
            // only this group's evidence is retired/reissued.
            beginCodecEvidence()
            sentSpsPps = false
            synchronized(groupLock) {
                actualFormat = null
                for (member in consumers) {
                    member.activeWidth = activeWidth
                    member.activeHeight = activeHeight
                    member.activeFps = activeFps
                    member.activeBitrateBps = activeBitrateBps
                    member.activeEncoderName = activeEncoderName
                    member.sentSpsPps = false
                    member.cachedVideoConfig = null
                    member.beginKeyframeWait(android.os.SystemClock.elapsedRealtime(), issueRequest = false)
                    try {
                        member.activeClient.setVideoResolution(activeWidth, activeHeight)
                        member.activeClient.setFps(activeFps)
                    } catch (_: RuntimeException) { }
                }
            }
            check(running.get() && codec === candidate.codec)
            lineage().advanceEncoderGeneration(nextGen)
            drainThread = startDrain(candidate.codec, nextGen, threadName = "MGS-pipeline-$id-$nextGen")
            receipt = DetachedGenerationReceipt(label = id, generation = nextGen - 1L, codec = currentCodec,
                surface = currentSurface, drainThread = priorDrain,
                drainFailure = priorDrain?.let { drainFailures.remove(it) })
        }
        return receipt
    }

    /** Ask the codec for a keyframe (used when a transport reconnects). */
    fun requestKeyframe() {
        encoderParent?.let { it.requestKeyframe(); return }
        try {
            codec?.setParameters(android.os.Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            })
            lastKeyframeRequestError = null
        } catch (error: Exception) {
            lastKeyframeRequestError = error.javaClass.simpleName
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastKeyframeRequestLogMs >= 1_000L) {
                lastKeyframeRequestLogMs = now
                Log.w(TAG, "[$id] sync-frame request failed: ${error.javaClass.simpleName}")
            }
        }
    }

    /** Callbacks for one transport generation. Stale ones are dropped here. */
    private fun gatedChecker(gen: Long): ConnectChecker = object : ConnectChecker {
        override fun onConnectionStarted(url: String) {
            Log.i(TAG, "[$id] connecting (transport $gen)")
        }

        override fun onConnectionSuccess() {
            if (!TransportGenerationGuard.applyIfCurrent(transportLock, gen,
                    { generation }, { closed }) { connectedGeneration = gen }) return
            // The engine declares audio and promotes the transport to CONNECTED
            // first. Media resumes only after that, so audio precedes video.
            transport.onTransportConnected(gen)
            resumeMedia(gen)
        }

        override fun onConnectionFailed(reason: String) {
            val classified = FailureReason.fromRtmpConnectionFailure(reason)
            Log.w(TAG, "[$id] connection failed (transport $gen): ${classified.name}")
            if (isCurrent(gen)) {
                transport.onTransportLost(gen, classified, classified.name)
            }
        }

        override fun onDisconnect() {
            Log.i(TAG, "[$id] disconnected (transport $gen)")
            if (isCurrent(gen)) {
                transport.onTransportLost(gen, FailureReason.TRANSPORT_FAILED, "disconnected")
            }
        }

        override fun onAuthError() {
            Log.w(TAG, "[$id] auth error (transport $gen)")
            // A refused stream key is permanent: retrying the same key cannot help.
            if (isCurrent(gen)) {
                transport.onTransportLost(gen, FailureReason.AUTH_REFUSED, "authentication refused")
            }
        }

        override fun onAuthSuccess() {
        }

        override fun onNewBitrate(bitrate: Long) {
            if (isCurrent(gen)) onMeasuredBitrate?.invoke(bitrate.coerceAtLeast(0L))
        }
    }

    private fun isCurrent(gen: Long): Boolean = !closed && generation == gen

    /** Starts the drain worker and records its exceptional termination. Normal
     *  completion (a break out of the loop or a full exit) leaves the failure
     *  record null; an uncaught throwable leaves it set and is NOT rethrown. */
    private fun startDrain(active: MediaCodec, activeGeneration: Long = currentEncoderGeneration(), threadName: String? = null): Thread {
        val failure = java.util.concurrent.atomic.AtomicReference<Throwable>()
        val name = threadName ?: "MGS-pipeline-$id"
        val thread = Thread({
            try { drain(active, activeGeneration) }
            catch (error: Throwable) { failure.set(error) }
        }, name).apply { isDaemon = true; start() }
        drainFailures[thread] = failure
        return thread
    }

    private fun drain(active: MediaCodec, activeGeneration: Long = currentEncoderGeneration()) {
        val info = MediaCodec.BufferInfo()
        while (running.get() && codec === active) {
            try {
                val drainAt = Probe.start()
                val index = active.dequeueOutputBuffer(info, 10_000)
                Probe.record(Probe.Stage.ENCODER_DRAIN_WAIT, drainAt, lane = diagnosticLane)
                when {
                    index >= 0 -> {
                        withFrameLease(release = { active.releaseOutputBuffer(index, false) }) {
                            if (codec !== active || activeGeneration != currentEncoderGeneration()) return@withFrameLease
                            val buffer = active.getOutputBuffer(index)
                            check(buffer != null || info.size <= 0 ||
                                info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                                "Encoder output buffer unavailable"
                            }
                            if (buffer != null && info.size > 0) {
                                if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                                    // For AVC this buffer carries SPS+PPS
                                    // concatenated with start codes, which
                                    // `setVideoInfo` cannot accept (it needs
                                    // them separate and pps non-null). The
                                    // separate buffers arrive via
                                    // INFO_OUTPUT_FORMAT_CHANGED, which the
                                    // MediaCodec contract guarantees before
                                    // the first frame; that path sends them.
                                } else {
                                    // A codec switch can occur after the earlier check, while
                                    // getOutputBuffer is running. Serialize these in-memory
                                    // observations with that switch; never attribute an old
                                    // drain callback to the replacement generation.
                                    val current = EncoderGenerationFence.applyIfCurrent(codecControlLock, activeGeneration,
                                        { encoderGeneration }, { codec === active }) {
                                        encoderOutputCounter.record(info.size, info.presentationTimeUs)
                                        frameLineage.encoded(info.presentationTimeUs, activeGeneration)
                                    }
                                    if (current) fanout(activeGeneration) { member ->
                                        member.acceptEncoded(buffer.duplicate(), info, activeGeneration)
                                    }
                                }
                            }
                        }
                        // The drain loop MUST keep running while video is withheld
                        // awaiting an IDR. Breaking out here terminates this thread
                        // permanently without retiring the codec generation, and
                        // openTransport() never starts a new drain — so even a later
                        // IDR or reconnect could never restore video. Bounded
                        // withholding releases output buffers and drops deltas until
                        // a real sync frame arrives; the socket-progress watchdog
                        // still owns terminal recovery.
                    }
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        // Some devices deliver SPS/PPS in the format
                        // instead of a config buffer; handle both.
                        val format = try {
                            active.outputFormat
                        } catch (_: Exception) {
                            null
                        }
                        // Read the codec's actual visible canvas, including alignment crop.
                        // A profile label is not proof that the codec honoured its geometry.
                        fun dimension(key: String, fallback: Int = 0): Int =
                            if (format?.containsKey(key) == true) format.getInteger(key) else fallback
                        val rawWidth = dimension(MediaFormat.KEY_WIDTH)
                        val rawHeight = dimension(MediaFormat.KEY_HEIGHT)
                        val actualWidth = dimension("crop-right", rawWidth - 1) - dimension("crop-left") + 1
                        val actualHeight = dimension("crop-bottom", rawHeight - 1) - dimension("crop-top") + 1
                        val rotation = dimension(MediaFormat.KEY_ROTATION)
                        val width = activeWidth
                        val height = activeHeight
                        val geometryError = OutputOrientationContract.mismatch(width, height, actualWidth, actualHeight, rotation)
                        var evidenceGen = 0L
                        val formatConsumers = synchronized(codecControlLock) {
                            if (codec !== active || activeGeneration != encoderGeneration) null
                            else {
                                evidenceGen = diagnosticCodecGeneration
                                synchronized(groupLock) {
                                    actualFormat = Triple(actualWidth, actualHeight, geometryError)
                                    consumers.toList()
                                }
                            }
                        } ?: continue
                        // Diagnostics-only codec identity from the real output format,
                        // fenced inside the SAME lock as format consumers.
                        try {
                            format?.getString(MediaFormat.KEY_MIME)?.let { mime ->
                                Probe.recordOwnerVideoFormat(
                                    codecOwnerId, evidenceGen, mime, actualWidth, actualHeight, null)
                            }
                        } catch (_: Exception) { }
                        fanout(activeGeneration, formatConsumers) { member -> member.onVideoFormat?.invoke(activeGeneration, actualWidth, actualHeight, geometryError) }
                        if (geometryError != null) {
                            reportDrainDeath(geometryError, active, activeGeneration)
                            break
                        }
                        // Hardware encoders often ignore KEY_COLOR_* when building the
                        // SPS VUI; patch colour_primaries/transfer/matrix to BT.709
                        // before the AVCC sequence header reaches any receiver.
                        val sps = format?.getByteBuffer("csd-0")
                            ?.let { spsColorPatcher.patchSpsNalColorToBt709(it.duplicate(), false) }
                        val pps = format?.getByteBuffer("csd-1")
                        if (sps != null && pps != null) {
                            // Cache this encoder's own SPS/PPS for every later transport.
                            var configured = emptyList<OutputPipeline>()
                            EncoderGenerationFence.applyIfCurrent(codecControlLock, activeGeneration,
                                { encoderGeneration }, { codec === active }) {
                                synchronized(groupLock) {
                                    val config = EncoderVideoConfig(activeGeneration, copyOf(sps), copyOf(pps))
                                    cachedVideoConfig = config
                                    configured = consumers.toList()
                                    configured.forEach { member -> member.cachedVideoConfig = config }
                                }
                            }
                            fanout(activeGeneration, configured) { member ->
                                // Packetizer configuration is in-memory, not socket I/O. Serialize
                                // it with replacement and reconnect's client swap.
                                EncoderGenerationFence.applyIfCurrent(codecControlLock, activeGeneration,
                                    { encoderGeneration }, { codec === active }) {
                                    synchronized(member.transportLock) {
                                        val config = member.cachedVideoConfig?.forGeneration(activeGeneration)
                                        if (!member.closed && config != null) {
                                            member.activeClient.setVideoInfo(ByteBuffer.wrap(config.sps), ByteBuffer.wrap(config.pps), null)
                                            member.sentSpsPps = true
                                            // Actual parameter-set syntax confirms AVC/HEVC identity
                                            // only when the NAL header is unambiguous.
                                            val sps = config.sps
                                            if (sps.isNotEmpty()) {
                                                if ((sps[0].toInt() and 0x7E) == 0x40) {
                                                    Probe.recordOwnerParameterSetCodec(
                                                        codecOwnerId, diagnosticCodecGeneration, "hevc")
                                                } else if (sps.size >= 4 && sps[0] == 0x00.toByte() &&
                                                    sps[1] == 0x00.toByte() &&
                                                    (sps[2] == 0x00.toByte() || sps[2] == 0x01.toByte()) &&
                                                    (sps[3].toInt() and 0x1F) == 7) {
                                                    Probe.recordOwnerParameterSetCodec(
                                                        codecOwnerId, diagnosticCodecGeneration, "avc")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (sps != null && pps == null) {
                            EncoderGenerationFence.applyIfCurrent(codecControlLock, activeGeneration,
                                { encoderGeneration }, { codec === active }) {
                                lastError = "encoder produced SPS without PPS"
                            }
                        }
                    }
                }
            } catch (error: IllegalStateException) {
                reportDrainDeath("drain failed: " + (error.message ?: "state"), active, activeGeneration)
                break
            } catch (error: RuntimeException) {
                reportDrainDeath("drain failed: " + (error.message ?: "runtime"), active, activeGeneration)
                break
            }
        }
    }

    private inline fun fanout(sourceGeneration: Long, members: Iterable<OutputPipeline> = consumers,
        send: (OutputPipeline) -> Unit) {
        val failures = DestinationDeliveryIsolation.deliver(members,
            { member -> if (!member.closed) send(member) },
            { member, error ->
                val message = "destination delivery failed: ${error.javaClass.simpleName}"
                val category = EncoderFailureCategory.NETWORK
                val current = EncoderGenerationFence.applyIfCurrent(codecControlLock, sourceGeneration,
                    { encoderGeneration }, { running.get() && !member.closed }) { member.lastError = message }
                if (current) {
                    val callback = member.onEncoderFatal
                    if (callback != null) callback(member, sourceGeneration, message, category)
                    else member.onFatal?.invoke(message, category)
                }
            })
        if (failures > 0) Probe.record(Probe.Stage.STAGE_ERROR, lane = diagnosticLane)
    }

    /** Drain-thread only: report the bounded keyframe deadline once per withhold. */
    private var keyframeDeadlineReported = false
    private var seenTransportGeneration = INITIAL_GENERATION
    /** Drain one encoded access unit. Never terminates the drain loop on withholding. */
    private fun acceptEncoded(buffer: ByteBuffer, info: MediaCodec.BufferInfo, encoderGen: Long) {
        if (encoderGen != currentEncoderGeneration()) return
        val current = generation
        if (current != seenTransportGeneration) {
            seenTransportGeneration = current; mediaReported = false
            beginKeyframeWait(android.os.SystemClock.elapsedRealtime())
        }
        frameCount++
        val nowDrainMs = android.os.SystemClock.elapsedRealtime()
        Probe.record(Probe.Stage.ENCODED_VIDEO, lane = diagnosticLane, ptsNs = info.presentationTimeUs * 1000)
        val isKeyframe = (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
        // The retry timer is intentionally NOT reset here: an encoded IDR can be
        // dropped by VideoBacklogPolicy while the transport is still awaiting a
        // sync frame. Resetting the escalation timer on that dropped IDR pauses
        // bounded keyframe retries for another 500ms-1s and creates multi-second
        // freeze-then-pop cycles. See onKeyframeOrResume() on SUBMITTED below.
        if (!suspended && keyframeCadence.onFrame(info.presentationTimeUs, isKeyframe)) requestKeyframe()
        if (isKeyframe && (keyframeCadence.lastGapUs ?: 0L) > KeyframeCadence.WARNING_GAP_US) {
            Log.w(TAG, "[$id] observed keyframe gap exceeds 4 seconds")
        }
        if (suspended) {
            Probe.record(Probe.Stage.TRANSPORT_WITHHELD, lane = diagnosticLane)
            // Withheld during an outage. Nothing is queued for a dead socket.
        } else if (awaitingKeyframe && !isKeyframe) {
            Probe.record(Probe.Stage.TRANSPORT_WITHHELD, lane = diagnosticLane)
            // A new transport starts only on a keyframe; bounded escalation
            // avoids an unbounded freeze if the codec misses the first request.
            if (keyframeRetry.onAwaiting(nowDrainMs)) requestKeyframe()
            if (keyframeRetry.expired(nowDrainMs)) {
                // Honest bounded withhold: never send a delta into a fresh
                // transport (which would corrupt the receiver's reference chain)
                // and never restart a healthy codec generation just because a
                // sync-frame request was slow. Keep draining and withhold deltas
                // so a later IDR can recover immediately; bounded keyframe
                // retries continue above and the socket-progress watchdog owns
                // terminal recovery if no IDR ever arrives.
                if (!keyframeDeadlineReported) {
                    keyframeDeadlineReported = true
                    Log.w(TAG, "[$id] keyframe withhold deadline exceeded (${keyframeRetry.awaitingDurationMs(nowDrainMs)} ms); drain continuing, deltas withheld pending IDR or watchdog")
                }
                return
            }
        } else {
            val client = synchronized(transportLock) {
                if (closed || suspended || generation != current) null else activeClient
            }
            // Bounded backlog: a stalled transport must not flush
            // seconds of stale video in a burst after it recovers.
            if (client != null) {
                if (!sentSpsPps) {
                    val owner = encoderParent ?: this
                    EncoderGenerationFence.applyIfCurrent(owner.codecControlLock, encoderGen,
                        { owner.encoderGeneration }) {
                        synchronized(transportLock) {
                            if (!closed && client === activeClient && !sentSpsPps) {
                                cachedVideoConfig?.forGeneration(encoderGen)?.let { config ->
                                    client.setVideoInfo(ByteBuffer.wrap(config.sps), ByteBuffer.wrap(config.pps), null)
                                    sentSpsPps = true
                                }
                            }
                        }
                    }
                }
                if (!sentSpsPps) {
                    Probe.record(Probe.Stage.TRANSPORT_WITHHELD, lane = diagnosticLane)
                    return
                }
                when (backlog.onVideoFrame(client.getItemsInCache(), isKeyframe)) {
                    VideoBacklogPolicy.Action.SEND -> {
                        val owner = encoderParent ?: this
                        val sendAt = Probe.start()
                        // RtmpClient.sendVideo copies into a bounded local sender queue;
                        // it does not perform socket I/O. Replacement and reconnect use
                        // the same owner -> transport lock order. A stale drain therefore
                        // cannot submit after either generation has changed.
                        val submitted = frameAdmission.submit(owner.codecControlLock, transportLock,
                            encoderGen, { owner.encoderGeneration },
                            { !closed && !suspended && generation == current && client === activeClient &&
                                sentSpsPps && cachedVideoConfig?.generation == encoderGen }, info.presentationTimeUs) {
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            client.sendVideo(buffer, info)
                            awaitingKeyframe = false
                            keyframeDeadlineReported = false
                            if (isKeyframe) keyframeRetry.onKeyframeOrResume()
                        }
                        if (submitted != EncoderFrameAdmission.Result.SUBMITTED) {
                            Probe.record(Probe.Stage.TRANSPORT_WITHHELD, lane = diagnosticLane)
                            if (submitted == EncoderFrameAdmission.Result.NON_MONOTONIC) {
                                beginKeyframeWait(nowDrainMs)
                            }
                            return
                        }
                        Probe.record(Probe.Stage.TRANSPORT_ENQUEUE, sendAt, lane = diagnosticLane, queue = client.getItemsInCache())
                    }
                    VideoBacklogPolicy.Action.DROP -> Probe.record(Probe.Stage.TRANSPORT_DROP, lane = diagnosticLane)
                    VideoBacklogPolicy.Action.DROP_AND_REQUEST_KEYFRAME -> {
                        Probe.record(Probe.Stage.TRANSPORT_DROP, lane = diagnosticLane)
                        beginKeyframeWait(nowDrainMs)
                        Log.w(TAG, "[$id] transport backlog: video withheld until a keyframe")
                    }
                }
                // Dequeued video and total bytes (which may be audio alone)
                // do not prove video was written. This remains local socket
                // evidence, not receiver delivery or decoder confirmation.
                if (!mediaReported && client.deliveryStats.hasPublishedAvcConfigAndKeyframe()) {
                    mediaReported = true
                    onMediaSent?.invoke(current)
                }
            }
        }
    }

    private fun copyOf(buffer: ByteBuffer): ByteArray {
        val bytes = ByteArray(buffer.remaining())
        buffer.duplicate().get(bytes)
        return bytes
    }

    private fun reportDrainDeath(message: String, sourceCodec: MediaCodec, sourceGeneration: Long) {
        val members = synchronized(codecControlLock) {
            if (!running.get() || codec !== sourceCodec || encoderGeneration != sourceGeneration) return
            lastError = sanitizeDiagnosticText(message)
            synchronized(groupLock) { consumers.toList() }
        }
        // No external callbacks while holding codecControlLock. The engine
        // validates this identity again on its render owner before failing an
        // output, since replacement may start after the lock is released.
        // A drain death is the honest DRAIN_ERROR classification, never a generic INTERNAL.
        val category = EncoderFailureCategory.DRAIN_ERROR
        for (member in members) if (!member.closed) {
            val callback = member.onEncoderFatal
            if (callback != null) callback(member, sourceGeneration, message, category)
            else member.onFatal?.invoke(message, category)
        }
    }

    /**
     * Marks this pipeline retired and hands the ACTIVE generation to the
     * retirement coordinator. Never blocks the caller on old drain workers,
     * presenter workers or GPU completion; join the returned future where the
     * caller needs to destroy shared EGL resources. Safe to call repeatedly:
     * the same future is returned.
     *
     * Order (enforced by the coordinator): await the drain worker, await the
     * presenter worker, then stop/release the codec and surface and release
     * the destination. The caller merely closes the transport generation first
     * (no late callback from any client can reach the engine) and hands the
     * active generation to the coordinator — it never waits on workers here.
     */
    internal fun releaseWith(coordinator: RetirementCoordinator, presenter: IsolatedEncoderSurface? = null): java.util.concurrent.CompletableFuture<Unit> {
        synchronized(ownershipLock) {
            val existing = retirementFuture
            if (existing != null) return existing
            check(Thread.currentThread() !== drainThread) { "drain thread cannot synchronously release itself" }
            encoderParent?.let { parent ->
                running.set(false)
                parent.consumers.remove(this)
                val future = coordinator.retireEmergency(RetirementCoordinator.RetiredEncoder(
                    label = id, generation = 0L, drainThread = null,
                    cleanup = { steps -> steps.attempt { releaseDestination() } }))
                retirementFuture = future
                return future
            }
            synchronized(transportLock) {
                closed = true
                generation += 1
                suspended = true
            }
            running.set(false)
            clearCodecEvidence()
            // Capture and drop the active generation without touching the drain.
            var capturedCodec: MediaCodec? = null
            var capturedSurface: Surface? = null
            var capturedDrain: Thread? = null
            var capturedDrainFailure: java.util.concurrent.atomic.AtomicReference<Throwable>? = null
            var capturedGeneration: Long = 0L
            synchronized(codecControlLock) {
                capturedCodec = codec
                capturedSurface = inputSurface
                capturedDrain = drainThread
                capturedDrainFailure = capturedDrain?.let { drainFailures.remove(it) }
                capturedGeneration = encoderGeneration
                codec = null
                inputSurface = null
                drainThread = null
            }
            val future = coordinator.retireEmergency(RetirementCoordinator.RetiredEncoder(
                label = id,
                generation = capturedGeneration,
                drainThread = capturedDrain,
                drainFailure = capturedDrainFailure,
                presenter = presenter,
                cleanup = { steps ->
                    // Caller guarantees: drain exited and presenter completed before
                    // this body runs (coordinator ordering). Nothing here may touch
                    // the codec or surface before those signals are proven.
                    if (capturedCodec != null) {
                        steps.attempt { capturedCodec!!.stop() }
                        steps.attempt { capturedCodec!!.release() }
                    }
                    steps.attempt { capturedSurface?.release() }
                    steps.attempt { releaseDestination() }
                    Log.i(TAG, "[$id] pipeline released after $frameCount frames")
                }))
            retirementFuture = future
            return future
        }
    }

    companion object {
        /** The generation of the first transport. */
        const val INITIAL_GENERATION = 1L

        /** Returned by [openTransport] when no transport can open. */
        const val NO_TRANSPORT = -1L
        /** Retryable local contention, not a failed network attempt. */
        const val TRANSPORT_TRANSITION_BUSY = -2L

        private const val TAG = "MGS-Pipeline"
    }
}
