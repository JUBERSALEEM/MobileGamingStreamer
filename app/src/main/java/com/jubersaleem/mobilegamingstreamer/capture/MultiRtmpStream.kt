package com.jubersaleem.mobilegamingstreamer.capture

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

    private val keyframeListener = object : StreamClientListener {
        override fun onRequestKeyframe() {
            requestKeyframe()
        }
    }
    private val primaryClient = RtmpClient(primaryChecker)
    private val secondaryClient = RtmpClient(secondaryChecker)
    private val primaryStreamClient = RtmpStreamClient(primaryClient, keyframeListener)
    private val secondaryStreamClient = RtmpStreamClient(secondaryClient, keyframeListener)
    private val dualClient = DualRtmpStreamClient(primaryStreamClient, secondaryStreamClient)
    // Part E outputs #3+: same shared encoder, one independent RTMP
    // client per extra destination. Copy-on-write: attach runs on the
    // main thread while the encoder threads fan frames out.
    private val extraClients = CopyOnWriteArrayList<RtmpClient>()
    private val extraStreamClients = CopyOnWriteArrayList<RtmpStreamClient>()

    override fun getStreamClient(): StreamBaseClient = dualClient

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
        if (!endPoint.startsWith("rtmp", ignoreCase = true)) {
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
     * the codec-config + frame fan-out immediately (a disconnected
     * client drops sends as a no-op, exactly like the parked
     * secondary in single-output sessions).
     */
    fun addExtraOutput(checker: ConnectChecker): Int {
        val client = RtmpClient(checker)
        extraClients.add(client)
        extraStreamClients.add(RtmpStreamClient(client, keyframeListener))
        return extraClients.size - 1
    }

    /** Extra-output handles (telemetry + independent retry), by index. */
    fun getExtraStreamClient(index: Int): RtmpStreamClient? {
        return extraStreamClients.getOrNull(index)
    }

    /** Registered extra outputs (0 in single/dual sessions). */
    fun extraOutputCount(): Int = extraClients.size

    /**
     * Attach one extra output while the encoder runs. Mirrors the
     * secondary connect sequence (resolution + fps before connect).
     */
    fun startExtraStream(index: Int, endPoint: String) {
        val client = extraClients.getOrNull(index) ?: return
        if (!endPoint.startsWith("rtmp", ignoreCase = true)) {
            return
        }
        val resolution = super.getVideoResolution()
        client.setVideoResolution(resolution.width, resolution.height)
        client.setFps(super.getVideoFps())
        client.connect(endPoint)
    }

    /** Detach one extra output (idempotent, never throws). */
    fun stopExtraStream(index: Int) {
        try {
            extraClients.getOrNull(index)?.disconnect()
        } catch (_: Exception) {
        }
    }

    override fun setVideoCodecImp(codec: VideoCodec) {
        if (codec != VideoCodec.H264 && codec != VideoCodec.H265) {
            throw IllegalArgumentException(
                "Unsupported codec: ${codec.name}. MultiRtmpStream only supports H264 and H265"
            )
        }
        primaryClient.setVideoCodec(codec)
        secondaryClient.setVideoCodec(codec)
        for (extra in extraClients) {
            try {
                extra.setVideoCodec(codec)
            } catch (_: Exception) {
            }
        }
    }

    override fun setAudioCodecImp(codec: AudioCodec) {
        if (codec != AudioCodec.AAC) {
            throw IllegalArgumentException(
                "Unsupported codec: ${codec.name}. MultiRtmpStream only supports AAC audio"
            )
        }
        primaryClient.setAudioCodec(codec)
        secondaryClient.setAudioCodec(codec)
        for (extra in extraClients) {
            try {
                extra.setAudioCodec(codec)
            } catch (_: Exception) {
            }
        }
    }

    override fun onAudioInfoImp(sampleRate: Int, isStereo: Boolean) {
        primaryClient.setAudioInfo(sampleRate, isStereo)
        secondaryClient.setAudioInfo(sampleRate, isStereo)
        for (extra in extraClients) {
            try {
                extra.setAudioInfo(sampleRate, isStereo)
            } catch (_: Exception) {
            }
        }
    }

    override fun startStreamImp(endPoint: String) {
        // Keep the GenericStream contract: non-RTMP endpoints fail
        // loudly on the primary checker instead of half-starting.
        if (!endPoint.startsWith("rtmp", ignoreCase = true)) {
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
        try {
            primaryClient.disconnect()
        } catch (_: Exception) {
        }
        try {
            secondaryClient.disconnect()
        } catch (_: Exception) {
        }
        for (extra in extraClients) {
            try {
                extra.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    override fun getAudioDataImp(audioBuffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        try {
            primaryClient.sendAudio(audioBuffer, info)
        } catch (_: Exception) {
        }
        try {
            secondaryClient.sendAudio(audioBuffer, info)
        } catch (_: Exception) {
        }
        // The library clones each send into its own queue (audited in
        // 2.8.1 `BaseSender.sendMediaFrame`), so the shared buffer
        // stays valid for every output in the fan-out.
        for (extra in extraClients) {
            try {
                extra.sendAudio(audioBuffer, info)
            } catch (_: Exception) {
            }
        }
    }

    override fun onVideoInfoImp(sps: ByteBuffer, pps: ByteBuffer?, vps: ByteBuffer?) {
        primaryClient.setVideoInfo(sps, pps, vps)
        secondaryClient.setVideoInfo(sps, pps, vps)
        for (extra in extraClients) {
            try {
                extra.setVideoInfo(sps, pps, vps)
            } catch (_: Exception) {
            }
        }
    }

    override fun getVideoDataImp(videoBuffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        try {
            primaryClient.sendVideo(videoBuffer, info)
        } catch (_: Exception) {
        }
        try {
            secondaryClient.sendVideo(videoBuffer, info)
        } catch (_: Exception) {
        }
        for (extra in extraClients) {
            try {
                extra.sendVideo(videoBuffer, info)
            } catch (_: Exception) {
            }
        }
    }
}
