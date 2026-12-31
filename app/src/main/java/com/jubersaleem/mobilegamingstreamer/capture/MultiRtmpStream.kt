package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe as Probe

import android.content.Context
import android.media.MediaCodec
import android.os.Build
import androidx.annotation.RequiresApi
import com.pedro.common.AudioCodec
import com.pedro.common.ConnectChecker
import com.pedro.common.VideoCodec
import com.pedro.common.onMainThreadHandler
import com.pedro.encoder.input.sources.audio.AudioSource
import com.pedro.encoder.input.sources.video.VideoSource
import com.pedro.library.base.StreamBase
import com.pedro.library.util.streamclient.RtmpStreamClient
import com.pedro.library.util.streamclient.StreamBaseClient
import com.pedro.library.util.streamclient.StreamClientListener
import com.pedro.rtmp.rtmp.RtmpClient
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList

/**
 * N2 true-multistream engine: ONE capture session, ONE video encoder,
 * ONE audio encoder, and TWO independent RTMP outputs fed the same
 * encoded packets. Subclasses the library's [StreamBase] (the same
 * seam `GenericStream` uses) instead of replacing the engine: the
 * encoder, GL, sources, preview, and recording paths are inherited
 * untouched — only the client fan-out is ours.
 *
 * - Primary output: the classic `startStream(url)` / `stopStream()`
 *   lifecycle (also owns the shared encoder lifecycle).
 * - Secondary output: [startSecondaryStream]/[stopSecondaryStream],
 *   attachable/detachable while the encoder runs.
 * - With only the primary connected this behaves EXACTLY like the
 *   previous `GenericStream` (same encoder path, one client, same
 *   checker, primary telemetry) — the safe migration step.
 * - Isolation (audited in RootEncoder 2.8.1 `BaseSender`): a
 *   disconnected client drops `sendVideo/sendAudio` as a no-op, and
 *   a stalled-but-running client sheds load through its own bounded
 *   queue with per-client drop counters. One destination can fail,
 *   stall, or retry without touching the other's bytes.
 *
 * Device-gated (MediaCodec/StreamBase cannot run on the JVM):
 * verified by Android compilation, lint, CI packaging, structure
 * pins (`MultiStreamStructureTest`), and the N-device gates.
 */
@RequiresApi(Build.VERSION_CODES.LOLLIPOP)
class MultiRtmpStream(
    context: Context,
    private val primaryChecker: ConnectChecker,
    private val secondaryChecker: ConnectChecker,
    videoSource: VideoSource,
    audioSource: AudioSource
) : StreamBase(context, videoSource, audioSource) {

    private companion object {
        val lineageOwners = java.util.concurrent.atomic.AtomicLong()
    }
    // This owner is never reused after stream stop, even if the library is restarted.
    internal val sharedVideoLineage = SharedVideoFrameLineage(lineageOwners.incrementAndGet())
    private val codecSocketLineage = SharedCodecSocketLineage(lineageOwners.incrementAndGet())
    private val audioSocketLineage = SharedCodecSocketLineage(lineageOwners.incrementAndGet(), media = SharedCodecSocketLineage.Media.AUDIO)

    init {
        setVideoLineageObservers(sharedVideoLineage, sharedVideoLineage)
        bindVideoSourceLineage(videoSource)
    }

    override fun onVideoSourceChanging(previous: VideoSource, replacement: VideoSource) {
        (previous as? com.jubersaleem.mobilegamingstreamer.scene.ReferenceSceneSource)?.detachVideoLineage(sharedVideoLineage)
        sharedVideoLineage.invalidateCaptureGeneration()
        bindVideoSourceLineage(replacement)
    }

    override fun onVideoSourceChanged(current: VideoSource) {
        bindVideoSourceLineage(current)
    }

    internal fun bindVideoSourceLineage(source: VideoSource?) {
        (source as? com.jubersaleem.mobilegamingstreamer.scene.ReferenceSceneSource)?.attachVideoLineage(sharedVideoLineage)
    }

    private val keyframeListener = object : StreamClientListener {
        override fun onRequestKeyframe() {
            requestKeyframe()
        }
    }
    private val keyframeCadence = KeyframeCadence()
    private val encoderOutputCounter = EncoderOutputCounter()
    private val audioProgress = AudioEncodedProgress()
    internal fun sampleAudioProgress(now: Long): AudioEncodedProgress.Result =
        audioProgress.sample(now, latestAudioInfo?.first ?: 0)
    internal fun resetAudioProgressObservation() = audioProgress.resetObservation()
    /** Real AAC encoder lifecycle state (not MediaProjection consent). */
    internal fun audioEncoderActive(): Boolean = isAudioEncoderRunning()
    private val encoderOutputEvidence = EncoderOutputEvidence()
    /** Actual prepared dimensions, including encoder rotation. */
    internal fun currentVideoResolution(): android.util.Size = getVideoResolution()

    /** Never retain SPS/PPS/VPS from a retired codec generation. */
    override fun onDiagnosticCodecGenerationRetired() {
        synchronized(this) {
            latestVideoInfo = null
        }
    }

    /** Sampled by the service watchdog; producer counting occurs once before fanout. */
    internal fun encodedFrameCount(): Long = encoderOutputCounter.snapshot().frames
    internal fun encodedOutputSnapshot(): EncoderOutputCounter.Snapshot = encoderOutputCounter.snapshot()
    internal fun sampleEncodedOutput(nowMs: Long): EncoderOutputEvidence.Window? {
        val window = encoderOutputEvidence.sample(nowMs, encoderOutputCounter.snapshot())
        if (window != null) lastEncodedWindow = window
        return window
    }
    /** The most recent window the sampler produced. No fresh sampling — callers treat
     * staleness honestly. Null until observed. */
    @Volatile internal var lastEncodedWindow: EncoderOutputEvidence.Window? = null
        private set
    // Phase-2 (T14): RootEncoder BaseSender logs every video/audio packet by default
    // (isEnableLogs = true). At 30 FPS + ~100 audio packets/s this is real per-packet CPU
    // work on the send thread during multistream. Disable normal per-packet logging at
    // creation; genuine send failures still log via BaseSender's error path regardless.
    private val primaryClient = RtmpClient(primaryChecker).also { it.setLogs(false) }
    private val secondaryClient = RtmpClient(secondaryChecker).also { it.setLogs(false) }
    // A single-output session must not allocate a throwaway MediaFrameInfo
    // for the dormant second sender on every encoded audio/video callback.
    private val secondaryGate = OptionalOutputGate()
    private val primaryStreamClient = RtmpStreamClient(primaryClient, keyframeListener)
    private val secondaryStreamClient = RtmpStreamClient(secondaryClient, keyframeListener)
    private val dualClient = DualRtmpStreamClient(primaryStreamClient, secondaryStreamClient)
    // Part E outputs #3+: same shared encoder, one independent RTMP
    // client per extra destination. Copy-on-write: attach runs on the
    // main thread while the encoder threads fan frames out.
    private data class ExtraOutput(val client: RtmpClient, val checker: ConnectChecker,
        val streamClient: RtmpStreamClient, val gate: OptionalOutputGate = OptionalOutputGate())
    private val extraOutputs = CopyOnWriteArrayList<ExtraOutput>()

    // Encoder metadata may arrive before outputs #3+ are registered.
    // Serialize registration and metadata publication so no late output misses it.
    private var latestVideoCodec = VideoCodec.H264
    private var latestAudioCodec = AudioCodec.AAC
    @Volatile private var latestAudioInfo: Pair<Int, Boolean>? = null
    private data class VideoInfo(val sps: ByteArray, val pps: ByteArray?, val vps: ByteArray?)
    private var latestVideoInfo: VideoInfo? = null

    override fun getStreamClient(): StreamBaseClient = dualClient

    fun deliverySnapshot(slot: Int): com.pedro.rtmp.rtmp.DeliveryStats.Snapshot? = when (slot) {
        0 -> primaryClient.deliveryStats.snapshot()
        1 -> secondaryClient.deliveryStats.snapshot()
        else -> extraOutputs.getOrNull(slot - 2)?.client?.deliveryStats?.snapshot()
    }

    /** Authoritative transport generation for each classic/shared destination.
     * `DeliveryStats.generation` is incremented by `reset()` at every connect
     * attempt; when the owner has never connected, this is null (UNKNOWN). */
    fun diagnosticTransportGeneration(slot: Int): Long? = when (slot) {
        0 -> primaryClient.deliveryStats.generation().takeIf { primaryClient.isStreaming }
        1 -> secondaryClient.deliveryStats.generation().takeIf { secondaryClient.isStreaming }
        else -> extraOutputs.getOrNull(slot - 2)?.client?.deliveryStats?.generation()
            ?.takeIf { extraOutputs[slot - 2].client.isStreaming }
    }

    /** Current-generation publish/video-write evidence without rate-window scans. */
    fun deliveryReadinessSnapshot(slot: Int): com.pedro.rtmp.rtmp.DeliveryStats.Snapshot? = when (slot) {
        0 -> primaryClient.deliveryStats.readinessSnapshot()
        1 -> secondaryClient.deliveryStats.readinessSnapshot()
        else -> extraOutputs.getOrNull(slot - 2)?.client?.deliveryStats?.readinessSnapshot()
    }

    /** Exact local codec-to-write match only; upstream capture linkage is unknown.
     * Reject a replacement or changed write observed during the snapshot/match. */
    internal fun codecSocketMatch(slot: Int, snapshot: com.pedro.rtmp.rtmp.DeliveryStats.Snapshot?,
        nowSocketMs: Long): SharedCodecSocketLineage.Match? {
        if (snapshot == null) return null
        fun current() = deliveryReadinessSnapshot(slot)?.let {
            it.generation == snapshot.generation && it.event == snapshot.event && it.failure == null &&
                it.lastVideoMediaPtsUs == snapshot.lastVideoMediaPtsUs && it.lastVideoMediaMs == snapshot.lastVideoMediaMs
        } == true
        if (!current()) return null
        val match = codecSocketLineage.match(slot, snapshot, nowSocketMs) ?: return null
        return match.takeIf { current() }
    }

    /** End-to-end capture -> scene -> GL -> codec -> destination socket correlation.
     * Rejects a replacement or changed write observed during the snapshot/match. */
    internal fun videoLineageMatch(slot: Int, snapshot: com.pedro.rtmp.rtmp.DeliveryStats.Snapshot?,
        nowSocketMs: Long): VideoFrameLineage.Match? {
        if (snapshot == null) return null
        fun current() = deliveryReadinessSnapshot(slot)?.let {
            it.generation == snapshot.generation && it.event == snapshot.event && it.eventMs == snapshot.eventMs &&
                it.failure == null && snapshot.failure == null &&
                it.lastVideoMediaPtsUs == snapshot.lastVideoMediaPtsUs && it.lastVideoMediaMs == snapshot.lastVideoMediaMs
        } == true
        if (!current()) return null
        val match = sharedVideoLineage.match(slot, "slot-$slot", snapshot, nowSocketMs) ?: return null
        return match.takeIf { current() }
    }

    /** AAC codec callback to this destination's current socket, not input or playback proof. */
    internal fun audioSocketMatch(slot: Int, snapshot: com.pedro.rtmp.rtmp.DeliveryStats.Snapshot?,
        nowSocketMs: Long): SharedCodecSocketLineage.Match? {
        if (snapshot == null) return null
        fun current() = deliveryReadinessSnapshot(slot)?.let {
            it.generation == snapshot.generation && it.event == snapshot.event && it.eventMs == snapshot.eventMs &&
                it.failure == null && snapshot.failure == null &&
                it.lastAudioMediaPtsUs == snapshot.lastAudioMediaPtsUs && it.lastAudioMediaMs == snapshot.lastAudioMediaMs
        } == true
        if (!current()) return null
        val match = audioSocketLineage.match(slot, snapshot, nowSocketMs) ?: return null
        return match.takeIf { current() }
    }

    /** Secondary output handle (telemetry + independent retry). */
    fun getSecondaryStreamClient(): RtmpStreamClient = secondaryStreamClient

    /** True once [startSecondaryStream] connected (library-owned flag). */
    val isSecondaryStreaming: Boolean
        get() = try {
            secondaryClient.isStreaming
        } catch (_: Exception) {
            false
        }

    /**
     * Attach the second output while the encoder runs. Mirrors the
     * primary connect sequence (resolution + fps before connect).
     * RTMP(S) only — both multistream destinations are RTMP.
     */
    fun startSecondaryStream(endPoint: String) {
        if (!(endPoint.startsWith("rtmp://", ignoreCase = true) ||
                endPoint.startsWith("rtmps://", ignoreCase = true))) {
            onMainThreadHandler {
                secondaryChecker.onConnectionFailed(
                    "Unsupported protocol. Only RTMP endpoints are supported."
                )
            }
            return
        }
        val resolution = super.getVideoResolution()
        secondaryClient.setVideoResolution(resolution.width, resolution.height)
        secondaryClient.setFps(super.getVideoFps())
        // Publish before connect; the sender owns its connection/retry gating.
        secondaryGate.activate()
        secondaryClient.connect(endPoint)
    }

    /** Detach the second output; the primary and encoder are untouched. */
    fun stopSecondaryStream() {
        try {
            secondaryClient.disconnect()
        } catch (_: Exception) {
        }
    }

    /**
     * N4 zombie-primary teardown: disconnect the primary output only
     * (a success that arrived after the episode deadline while the
     * secondary keeps the session alive). Fires the primary
     * `onDisconnect` asynchronously — the service treats it as
     * observational while the secondary is live-capable. The
     * secondary, the encoder, and capture are untouched.
     */
    fun stopPrimaryStream() {
        try {
            primaryClient.disconnect()
        } catch (_: Exception) {
        }
    }

    /**
     * Part E: register one extra output (returns its engine index).
     * The [checker] owns this output's callbacks; the client joins
     * the codec-config fan-out immediately. Encoded frames skip the
     * dormant client until its first connect, just like the secondary.
     */
    @Synchronized
    fun addExtraOutput(checker: ConnectChecker): Int {
        val client = RtmpClient(checker).also { it.setLogs(false) }
        client.setVideoCodec(latestVideoCodec)
        client.setAudioCodec(latestAudioCodec)
        val resolution = super.getVideoResolution()
        client.setVideoResolution(resolution.width, resolution.height)
        client.setFps(super.getVideoFps())
        latestAudioInfo?.let { (sampleRate, stereo) -> client.setAudioInfo(sampleRate, stereo) }
        // Only current-generation parameter sets may be installed on a new client.
        if (diagnosticCodecEvidenceGeneration() > 0L) {
            latestVideoInfo?.let { config ->
                client.setVideoInfo(ByteBuffer.wrap(config.sps),
                    config.pps?.let { ByteBuffer.wrap(it) }, config.vps?.let { ByteBuffer.wrap(it) })
            }
        }
        extraOutputs.add(ExtraOutput(client, checker, RtmpStreamClient(client, keyframeListener)))
        return extraOutputs.size - 1
    }

    /** Extra-output handles (telemetry + independent retry), by index. */
    fun getExtraStreamClient(index: Int): RtmpStreamClient? {
        return extraOutputs.getOrNull(index)?.streamClient
    }

    /** Registered extra outputs (0 in single/dual sessions). */
    fun extraOutputCount(): Int = extraOutputs.size

    /**
     * Attach one extra output while the encoder runs. Mirrors the
     * secondary connect sequence (resolution + fps before connect).
     */
    fun startExtraStream(index: Int, endPoint: String) {
        val output = extraOutputs.getOrNull(index) ?: return
        val client = output.client
        if (!(endPoint.startsWith("rtmp://", ignoreCase = true) ||
                endPoint.startsWith("rtmps://", ignoreCase = true))) {
            // Match the primary/secondary contract: an invalid protocol is a
            // destination-specific failure, never a silent no-op.
            onMainThreadHandler {
                output.checker.onConnectionFailed(
                    "Unsupported protocol. Only RTMP endpoints are supported."
                )
            }
            return
        }
        val resolution = super.getVideoResolution()
        client.setVideoResolution(resolution.width, resolution.height)
        client.setFps(super.getVideoFps())
        // Publish before connect, as for the secondary; reconnect semantics
        // remain the client's responsibility after first activation.
        output.gate.activate()
        client.connect(endPoint)
    }

    /** Detach one extra output (idempotent, never throws). */
    fun stopExtraStream(index: Int) {
        try {
            extraOutputs.getOrNull(index)?.client?.disconnect()
        } catch (_: Exception) {
        }
    }

    @Synchronized
    override fun setVideoCodecImp(codec: VideoCodec) {
        if (codec != VideoCodec.H264 && codec != VideoCodec.H265) {
            throw IllegalArgumentException(
                "Unsupported codec: ${codec.name}. MultiRtmpStream only supports H264 and H265"
            )
        }
        latestVideoCodec = codec
        primaryClient.setVideoCodec(codec)
        secondaryClient.setVideoCodec(codec)
        for (output in extraOutputs) {
            val extra = output.client
            try {
                extra.setVideoCodec(codec)
            } catch (_: Exception) {
            }
        }
    }

    @Synchronized
    override fun setAudioCodecImp(codec: AudioCodec) {
        if (codec != AudioCodec.AAC) {
            throw IllegalArgumentException(
                "Unsupported codec: ${codec.name}. MultiRtmpStream only supports AAC audio"
            )
        }
        latestAudioCodec = codec
        primaryClient.setAudioCodec(codec)
        secondaryClient.setAudioCodec(codec)
        for (output in extraOutputs) {
            val extra = output.client
            try {
                extra.setAudioCodec(codec)
            } catch (_: Exception) {
            }
        }
    }

    @Synchronized
    override fun onAudioInfoImp(sampleRate: Int, isStereo: Boolean) {
        latestAudioInfo = sampleRate to isStereo
        primaryClient.setAudioInfo(sampleRate, isStereo)
        secondaryClient.setAudioInfo(sampleRate, isStereo)
        for (output in extraOutputs) {
            val extra = output.client
            try {
                extra.setAudioInfo(sampleRate, isStereo)
            } catch (_: Exception) {
            }
        }
    }

    override fun startStreamImp(endPoint: String) {
        // Keep the GenericStream contract: non-RTMP endpoints fail
        // loudly on the primary checker instead of half-starting.
        if (!(endPoint.startsWith("rtmp://", ignoreCase = true) ||
                endPoint.startsWith("rtmps://", ignoreCase = true))) {
            onMainThreadHandler {
                primaryChecker.onConnectionFailed(
                    "Unsupported protocol. Only RTMP endpoints are supported."
                )
            }
            return
        }
        val resolution = super.getVideoResolution()
        primaryClient.setVideoResolution(resolution.width, resolution.height)
        primaryClient.setFps(super.getVideoFps())
        primaryClient.connect(endPoint)
    }

    override fun stopStreamImp() {
        sharedVideoLineage.retire()
        codecSocketLineage.retire()
        audioSocketLineage.retire()
        try {
            primaryClient.disconnect()
        } catch (_: Exception) {
        }
        try {
            secondaryClient.disconnect()
        } catch (_: Exception) {
        }
        for (output in extraOutputs) {
            val extra = output.client
            try {
                extra.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    override fun getAudioDataImp(audioBuffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
            audioSocketLineage.encoded(info.presentationTimeUs, android.os.SystemClock.elapsedRealtime())
            audioProgress.record(info.size, info.presentationTimeUs)
            Probe.record(Probe.Stage.AUDIO_ENCODED, ptsNs = info.presentationTimeUs * 1000)
        }
        try {
            primaryClient.sendAudio(audioBuffer, info)
        } catch (_: Exception) {
        }
        if (secondaryGate.active) try {
            secondaryClient.sendAudio(audioBuffer, info)
        } catch (_: Exception) {
        }
        // The library clones each send into its own queue (audited in
        // 2.8.1 `BaseSender.sendMediaFrame`), so the shared buffer
        // stays valid for every output in the fan-out.
        for (output in extraOutputs) {
            if (!output.gate.active) continue
            val extra = output.client
            try {
                extra.sendAudio(audioBuffer, info)
            } catch (_: Exception) {
            }
        }
    }

    @Synchronized
    override fun onVideoInfoImp(sps: ByteBuffer, pps: ByteBuffer?, vps: ByteBuffer?) {
        // Use THIS StreamBase owner's generation, never a global registry lookup.
        val generation = diagnosticCodecEvidenceGeneration()
        if (generation <= 0L) return
        fun copy(buffer: ByteBuffer): ByteArray = ByteArray(buffer.remaining()).also {
            buffer.duplicate().get(it)
        }
        latestVideoInfo = VideoInfo(copy(sps), pps?.let { copy(it) }, vps?.let { copy(it) })
        // NAL type 7 = AVC SPS (0x67 after a 3/4-byte start code);
        // HEVC VPS NAL header is 0x40 (type 32). Never infer from a default.
        if (sps.remaining() >= 4) {
            val bytes = copy(sps)
            val avcSps = bytes[0] == 0x00.toByte() && bytes[1] == 0x00.toByte() &&
                (bytes[2] == 0x00.toByte() || bytes[2] == 0x01.toByte()) &&
                (bytes[3].toInt() and 0x1F) == 7
            val hevcVps = (bytes[0].toInt() and 0x7E) == 0x40
            if (avcSps) recordDiagnosticParameterSet(generation, "avc")
            else if (hevcVps) recordDiagnosticParameterSet(generation, "hevc")
        }
        primaryClient.setVideoInfo(sps, pps, vps)
        secondaryClient.setVideoInfo(sps, pps, vps)
        for (output in extraOutputs) {
            val extra = output.client
            try {
                extra.setVideoInfo(sps, pps, vps)
            } catch (_: Exception) {
            }
        }
    }

    override fun getVideoDataImp(videoBuffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        val sendAt = Probe.start()
        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
            // Capture before fanout: the transport copies this exact codec PTS.
            codecSocketLineage.encoded(info.presentationTimeUs, android.os.SystemClock.elapsedRealtime())
            encoderOutputCounter.record(info.size, info.presentationTimeUs)
            Probe.record(Probe.Stage.ENCODED_VIDEO, ptsNs = info.presentationTimeUs * 1000)
            val isKeyframe = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
            if (keyframeCadence.onFrame(info.presentationTimeUs, isKeyframe)) requestKeyframe()
            if (isKeyframe && (keyframeCadence.lastGapUs ?: 0L) > KeyframeCadence.WARNING_GAP_US) {
                android.util.Log.w("MGS-MultiRtmp", "Observed shared-encoder keyframe gap exceeds 4 seconds")
            }
        }
        try {
            primaryClient.sendVideo(videoBuffer, info)
            Probe.record(Probe.Stage.TRANSPORT_ENQUEUE, sendAt, queue = primaryClient.getItemsInCache())
        } catch (_: Exception) {
            Probe.record(Probe.Stage.STAGE_ERROR)
        }
        if (secondaryGate.active) try {
            secondaryClient.sendVideo(videoBuffer, info)
        } catch (_: Exception) {
        }
        for (output in extraOutputs) {
            if (!output.gate.active) continue
            val extra = output.client
            try {
                extra.sendVideo(videoBuffer, info)
            } catch (_: Exception) {
            }
        }
    }
}
