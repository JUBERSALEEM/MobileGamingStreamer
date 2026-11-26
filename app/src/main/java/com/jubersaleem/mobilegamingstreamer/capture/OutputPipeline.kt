package com.jubersaleem.mobilegamingstreamer.capture

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.util.Log
import android.view.Surface
import com.pedro.common.ConnectChecker
import com.pedro.common.VideoCodec
import com.pedro.rtmp.rtmp.RtmpClient
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Phase 2 (Android layer): ONE independent output pipeline.
 *
 * Owns exactly one `MediaCodec`, one input `Surface` (drawn into by the
 * shared GL renderer), one drain thread and one `RtmpClient`. Two of
 * these running side by side is "two independent encoders": their
 * resolutions, frame rates, SPS/PPS and transport are separate, so a
 * failure in one cannot touch the other.
 *
 * ## What this class deliberately does NOT own
 * - the capture session (`MediaProjection`) — there is still exactly one,
 *   owned by the service;
 * - the EGL context — shared, owned by [DualOutputEngine];
 * - the audio encoder — encoding audio twice would capture the mic twice
 *   and drift two clocks apart.
 *
 * ## Honesty
 * Encoded output is only ever produced by this pipeline's own codec. It
 * never re-uses another pipeline's buffers, and it reports its own real
 * configured size so the transport advertises the truth.
 */
class OutputPipeline(
    val id: String,
    val label: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrateBps: Int,
    val encoderName: String,
    private val checker: ConnectChecker,
    /**
     * Called when the drain loop dies while this pipeline is still running.
     * Without it a dead loop leaves the output reporting LIVE with no media.
     */
    private val onFatal: ((String) -> Unit)? = null,
    /**
     * Called once, on the drain thread, when the transport reports that a
     * video frame has actually been written to the socket. This is the only
     * evidence that lets a pipeline report LIVE: a connection alone is not
     * media. The library counter only moves once its sender is running, so a
     * frame dropped before publish is never counted.
     */
    private val onMediaSent: (() -> Unit)? = null,
    /**
     * The workspace I-frame interval, in seconds, as requested. This pipeline
     * owns its own copy: the value is coerced to the supported 1–4 s window
     * here, so a bad request never reaches MediaCodec, and no other pipeline
     * shares this encoder's configuration.
     */
    requestedIframeSeconds: Int = EncoderConfig.DEFAULT_IFRAME_SECONDS
) {
    /** The interval this encoder is configured with (1–4 s, default 2). */
    val iframeSeconds: Int = EncoderConfig.iframeOrDefault(requestedIframeSeconds)

    /** Drain-thread only. Makes the media callback fire exactly once. */
    private var mediaReported = false

    /** Drain-thread only. Bounds this output's own transport backlog. */
    private val backlog = VideoBacklogPolicy.forOutput(fps)

    private var codec: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var drainThread: Thread? = null
    private val running = AtomicBoolean(false)
    private val info = MediaCodec.BufferInfo()

    private val client = RtmpClient(checker)

    @Volatile private var sentSpsPps = false
    /** This encoder's OWN SPS/PPS, cached for a reconnect's re-declaration. */
    @Volatile private var cachedSps: ByteBuffer? = null
    @Volatile private var cachedPps: ByteBuffer? = null
    @Volatile private var startedAtMs = 0L
    @Volatile private var frameCount = 0L
    @Volatile private var lastError: String? = null

    /** True once the codec is producing and the transport is connected. */
    val isActive: Boolean get() = running.get()

    /** Encoded frames this pipeline has produced (its own, not shared). */
    val encodedFrames: Long get() = frameCount

    val lastErrorLine: String? get() = lastError

    /** Measured fps since start; 0 when nothing has been encoded yet. */
    fun measuredFps(): Double {
        val start = startedAtMs
        if (start <= 0L) return 0.0
        val elapsed = android.os.SystemClock.elapsedRealtime() - start
        if (elapsed <= 0L) return 0.0
        return frameCount * 1000.0 / elapsed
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
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
            )
            setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            // Requested per pipeline from the workspace setting. Whether the
            // hardware honours it is device-verified only, not assumed here.
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, iframeSeconds)
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                setInteger(
                    MediaFormat.KEY_BITRATE_MODE,
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
                )
            }
        }
        val active = try {
            if (encoderName.isNotBlank()) {
                MediaCodec.createByCodecName(encoderName)
            } else {
                MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            }
        } catch (error: Exception) {
            lastError = "encoder create failed: " + (error.message ?: "unknown")
            return null
        }
        return try {
            active.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = active.createInputSurface()
            active.start()
            codec = active
            inputSurface = surface
            running.set(true)
            startedAtMs = android.os.SystemClock.elapsedRealtime()
            frameCount = 0
            sentSpsPps = false
            drainThread = Thread({ drain(active) }, "MGS-pipeline-$id").apply {
                isDaemon = true
                start()
            }
            Log.i(TAG, "[$id] encoder started: ${width}x$height @ ${fps}fps, ${bitrateBps / 1000}kbps")
            surface
        } catch (error: Exception) {
            lastError = "encoder configure failed: " + (error.message ?: "unknown")
            try {
                active.stop()
            } catch (_: Exception) {
            }
            active.release()
            null
        }
    }

    /**
     * Send one shared audio access unit.
     *
     * Audio is encoded ONCE by the engine and fanned out here, so every
     * output carries the same AAC frames on the same clock. Each client
     * clones the buffer into its own queue (RootEncoder 2.8.1
     * `BaseSender.sendMediaFrame`), so sharing it is safe.
     */
    fun sendAudio(buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        client.sendAudio(buffer, info)
    }

    /**
     * Declare the AAC stream before the first audio frame.
     *
     * Verified against RootEncoder 2.8.1: `RtmpClient` exposes only
     * `setAudioInfo(sampleRate, isStereo)` and `RtmpSender` builds the
     * AAC sequence header itself (`AacPacket.sendAudioInfo`). There is no
     * ByteBuffer overload, so the encoder's csd-0 must NOT be passed here.
     */
    fun sendAudioInfo() {
        client.setAudioCodec(com.pedro.common.AudioCodec.AAC)
        client.setAudioInfo(SAMPLE_RATE, true)
    }

    /** Connect this pipeline's own transport. */
    fun connect(url: String) {
        client.setVideoCodec(VideoCodec.H264)
        client.setVideoResolution(width, height)
        client.setFps(fps)
        // The reconnect budget for THIS output's socket. The library resets it
        // on every successful connect, so it is per-episode, like the caller's
        // DualReconnectPolicy bound.
        client.setReTries(DualReconnectPolicy.MAX_ATTEMPTS)
        // Bound the library queue to the backlog policy's window. The library default
        // (400 items) lets a stall build a burst several seconds long.
        try {
            client.resizeCache(VideoBacklogPolicy.queueCapacityFor(fps))
        } catch (error: RuntimeException) {
            Log.w(TAG, "[$id] could not bound transport queue: ${error.message}")
        }
        client.connect(url)
    }

    /** Video frames withheld by the backlog policy (diagnostics). */
    val droppedVideoFrames: Long get() = backlog.droppedFrames

    fun disconnect() {
        try {
            client.disconnect()
        } catch (_: Exception) {
        }
    }

    /** Ask the codec for a keyframe (used when a transport reconnects). */
    fun requestKeyframe() {
        try {
            codec?.setParameters(android.os.Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            })
        } catch (_: Exception) {
        }
    }

    /**
     * Re-dial THIS pipeline's transport after a post-startup drop.
     *
     * Socket-only retry mirroring RootEncoder 2.8.1's own `RtmpStreamClient.reTry`:
     * the library's `shouldRetry` budget check, then `RtmpClient.reConnect(delay)`
     * — the encoder, its input surface and the shared GL context are untouched,
     * so the sibling output cannot be disturbed and no capture consent is needed.
     *
     * A reconnected transport must RE-EARN live: `mediaReported` is reset so the
     * next delivered frame re-fires [onMediaSent] and the model returns the
     * output to LIVE instead of parking it at "connected, waiting for media".
     * Returns false when the library's budget refuses the retry or the client
     * is gone; the caller restores the FAILED state.
     */
    fun retryTransport(delayMs: Long, reason: String): Boolean = try {
        if (!client.shouldRetry(reason)) {
            false
        } else {
            mediaReported = false
            client.reConnect(delayMs)
            true
        }
    } catch (_: Exception) {
        false
    }

    /**
     * Re-declare THIS pipeline's cached SPS/PPS on a reconnected transport.
     *
     * A new RTMP socket has no sequence headers: without this the server
     * receives H.264 NAL units it cannot decode. The engine calls this from
     * its connection-success callback, then requests a keyframe so the next
     * GOP starts clean.
     */
    fun resendVideoInfo() {
        val sps = cachedSps ?: return
        val pps = cachedPps ?: return
        try {
            client.setVideoInfo(sps, pps, null)
        } catch (_: Exception) {
        }
    }

    private fun drain(active: MediaCodec) {
        while (running.get()) {
            try {
                val index = active.dequeueOutputBuffer(info, 10_000)
                when {
                    index >= 0 -> {
                        val buffer: ByteBuffer? = try {
                            active.getOutputBuffer(index)
                        } catch (_: Exception) {
                            null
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
                                frameCount++
                                val isKeyframe = (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                                // Bounded backlog: a stalled transport must not flush
                                // seconds of stale video in a burst after it recovers.
                                when (backlog.onVideoFrame(client.getItemsInCache(), isKeyframe)) {
                                    VideoBacklogPolicy.Action.SEND -> {
                                        buffer.position(info.offset)
                                        buffer.limit(info.offset + info.size)
                                        client.sendVideo(buffer, info)
                                        if (!mediaReported && client.sentVideoFrames > 0L) {
                                            mediaReported = true
                                            onMediaSent?.invoke()
                                        }
                                    }
                                    VideoBacklogPolicy.Action.DROP -> Unit
                                    VideoBacklogPolicy.Action.DROP_AND_REQUEST_KEYFRAME -> {
                                        requestKeyframe()
                                        Log.w(TAG, "[$id] transport backlog: video withheld until a keyframe")
                                    }
                                }
                            }
                        }
                        active.releaseOutputBuffer(index, false)
                    }
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        // Some devices deliver SPS/PPS in the format
                        // instead of a config buffer; handle both.
                        val format = try {
                            active.outputFormat
                        } catch (_: Exception) {
                            null
                        }
                        val sps = format?.getByteBuffer("csd-0")
                        val pps = format?.getByteBuffer("csd-1")
                        if (sps != null && pps != null && !sentSpsPps) {
                            // This pipeline's OWN SPS/PPS. H.264 requires
                            // both; 2.8.1 throws if pps is null.
                            client.setVideoInfo(sps, pps, null)
                            cachedSps = sps
                            cachedPps = pps
                            sentSpsPps = true
                        } else if (sps != null && pps == null) {
                            lastError = "encoder produced SPS without PPS"
                        }
                    }
                }
            } catch (error: IllegalStateException) {
                reportDrainDeath("drain failed: " + (error.message ?: "state"))
                break
            } catch (error: RuntimeException) {
                reportDrainDeath("drain failed: " + (error.message ?: "runtime"))
                break
            }
        }
    }

    private fun reportDrainDeath(message: String) {
        // Only a death while still running is a fault. Release sets running
        // false first, so an orderly stop never reaches the callback.
        if (!running.get()) return
        lastError = message
        onFatal?.invoke(message)
    }

    /** Stop the transport and release the encoder. Safe to call twice. */
    fun release() {
        running.set(false)
        try {
            drainThread?.join(1_000)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        drainThread = null
        val active = codec
        codec = null
        if (active != null) {
            try {
                active.stop()
            } catch (_: Exception) {
            }
            active.release()
        }
        inputSurface?.release()
        inputSurface = null
        disconnect()
        Log.i(TAG, "[$id] pipeline released after $frameCount frames")
    }

    private companion object {
        const val TAG = "MGS-Pipeline"
        /** Matches the engine's single shared audio encode. */
        const val SAMPLE_RATE = 48_000
    }
}
