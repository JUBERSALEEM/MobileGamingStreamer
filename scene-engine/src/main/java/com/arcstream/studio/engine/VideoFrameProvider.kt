package com.arcstream.studio.engine

import android.content.Context
import android.graphics.Bitmap
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** One silent video source shared by preview and programme. Source audio is not mixed here. */
data class VideoSourceRequest(val uri: String, val loop: Boolean)

/** Continuous sequential decoding. Never seek/extract a thumbnail for each displayed frame.
 * Each source owns its decoder worker: one slow clip cannot stall every other source.
 * A single pending codec output and one published immutable bitmap bound buffering. Source PTS
 * drives playback up to 60 fps; late frames are dropped, not queued behind real time.
 */
object VideoFrameProvider {
    private const val MAX_ACTIVE_SOURCES = 3
    private const val MAX_FRAME_EDGE = 1280
    private class Entry(val uri: String, @Volatile var loop: Boolean,
        val frame: MutableState<Bitmap?>, val status: MutableState<String>) {
        val worker: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { task ->
            Thread(task, "mgs-video-decoder").apply { isDaemon = true }
        }
        @Volatile var closed = false
        var extractor: MediaExtractor? = null
        var codec: MediaCodec? = null
        val info = MediaCodec.BufferInfo()
        var pending = -1
        var inputEnded = false
        @Volatile var ended = false
        var durationUs = 0L
        var firstPtsUs = 0L
        var lastPtsUs = 0L
        var frameDurationUs = 33_333L
        var offsetUs = 0L
        var epochNs = 0L
        var lastTargetNs = 0L
        var rotation = 0
        var bt709 = false
        var fullRange = false
        var progressNs = SystemClock.elapsedRealtimeNanos()
        var pixels: IntArray? = null
    }
    private val entries = ConcurrentHashMap<String, Entry>()
    private val frames = ConcurrentHashMap<String, MutableState<Bitmap?>>()
    private val statuses = ConcurrentHashMap<String, MutableState<String>>()
    private val revision = AtomicLong()
    val frameRevision: Long get() = revision.get()
    val hasActiveVideo: Boolean get() = entries.values.any { !it.closed && !it.ended }

    @Synchronized fun sync(context: Context, sources: Collection<VideoSourceRequest>) {
        val all = sources.filter { it.uri.isNotBlank() }.distinctBy { it.uri }
        val desired = all.take(MAX_ACTIVE_SOURCES).associateBy { it.uri }
        (entries.keys - desired.keys).forEach { uri -> entries.remove(uri)?.let(::stop) }
        val retained = all.map { it.uri }.toSet()
        (frames.keys - retained).forEach { frames.remove(it); statuses.remove(it) }
        all.drop(MAX_ACTIVE_SOURCES).forEach {
            frames.computeIfAbsent(it.uri) { mutableStateOf(null) }.value = null
            statuses.computeIfAbsent(it.uri) { mutableStateOf("Waiting") }.value = "Unsupported · maximum $MAX_ACTIVE_SOURCES video sources"
        }
        desired.forEach { (uri, request) ->
            val existing = entries[uri]
            if (existing != null) {
                val restart = !existing.loop && request.loop && existing.ended && existing.codec != null
                existing.loop = request.loop
                if (restart) existing.worker.execute {
                    if (!existing.closed && existing.ended) {
                        existing.ended = false
                        existing.offsetUs = 0L
                        existing.epochNs = 0L
                        existing.lastTargetNs = 0L
                        seekLoop(existing)
                        pump(existing)
                    }
                }
            } else {
                val entry = Entry(uri, request.loop,
                    frames.computeIfAbsent(uri) { mutableStateOf(null) },
                    statuses.computeIfAbsent(uri) { mutableStateOf("Loading") })
                entries[uri] = entry
                entry.worker.execute { prepare(context.applicationContext, entry) }
            }
        }
    }
    fun bitmap(uri: String?): Bitmap? = uri?.let { frames[it]?.value }
    fun frameState(uri: String): State<Bitmap?> = frames.computeIfAbsent(uri) { mutableStateOf(null) }
    fun status(uri: String): State<String> = statuses.computeIfAbsent(uri) { mutableStateOf("Waiting") }

    private fun prepare(context: Context, e: Entry) {
        try {
            if (e.closed) return
            val extractor = MediaExtractor().also { e.extractor = it }
            extractor.setDataSource(context, Uri.parse(e.uri), null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: error("No video track")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            e.durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            e.frameDurationUs = if (format.containsKey(MediaFormat.KEY_FRAME_RATE))
                1_000_000L / format.getInteger(MediaFormat.KEY_FRAME_RATE).coerceIn(1, 240) else 33_333L
            e.rotation = if (format.containsKey(MediaFormat.KEY_ROTATION)) ((format.getInteger(MediaFormat.KEY_ROTATION) % 360) + 360) % 360 else 0
            // Byte-buffer output is rotated once in conversion, never again by the codec.
            format.setInteger(MediaFormat.KEY_ROTATION, 0)
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            e.firstPtsUs = extractor.sampleTime.coerceAtLeast(0L)
            val codec = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
            e.codec = codec
            codec.configure(format, null, null, 0)
            codec.start()
            e.status.value = "Starting"
            pump(e)
        } catch (_: Exception) { fail(e) }
    }

    private fun pump(e: Entry) {
        if (e.closed || e.ended) return
        try {
            val codec = e.codec ?: return
            val extractor = e.extractor ?: return
            // Small bounded feeding pass; no blocking decoder call on UI/compositor threads.
            repeat(4) {
                if (!e.inputEnded) {
                    val index = codec.dequeueInputBuffer(0)
                    if (index >= 0) {
                        val buffer = requireNotNull(codec.getInputBuffer(index))
                        buffer.clear()
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(index, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            e.inputEnded = true
                        } else {
                            codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
            }
            var delayNs = 1_000_000L
            if (e.pending < 0) e.pending = codec.dequeueOutputBuffer(e.info, 0)
            if (e.pending == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val format = codec.outputFormat
                e.bt709 = format.containsKey(MediaFormat.KEY_COLOR_STANDARD) &&
                    format.getInteger(MediaFormat.KEY_COLOR_STANDARD) == MediaFormat.COLOR_STANDARD_BT709
                e.fullRange = format.containsKey(MediaFormat.KEY_COLOR_RANGE) &&
                    format.getInteger(MediaFormat.KEY_COLOR_RANGE) == MediaFormat.COLOR_RANGE_FULL
                e.pending = -1
            } else if (e.pending >= 0) {
                val now = SystemClock.elapsedRealtimeNanos()
                e.progressNs = now
                if (e.epochNs == 0L) e.epochNs = now
                val target = VideoDecodePacing.targetNs(e.epochNs, e.offsetUs, e.info.presentationTimeUs, e.firstPtsUs)
                if (e.info.size > 0 && target > now) {
                    delayNs = (target - now).coerceAtMost(VideoDecodePacing.MIN_FRAME_NS)
                } else {
                    val eos = e.info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    try {
                        if (e.info.size > 0 && (e.lastTargetNs == 0L || now - target <= VideoDecodePacing.LATE_FRAME_NS) &&
                            VideoDecodePacing.publish(now, target, e.lastTargetNs)) {
                            val image = codec.getOutputImage(e.pending) ?: error("Decoder has no readable YUV output")
                            val bitmap = try { convert(image, e) } finally { image.close() }
                            if (!e.closed) {
                                e.frame.value = bitmap
                                e.lastTargetNs = target
                                e.status.value = "Live"
                                revision.incrementAndGet()
                            }
                        }
                        e.lastPtsUs = maxOf(e.lastPtsUs, e.info.presentationTimeUs - e.firstPtsUs)
                    } finally { codec.releaseOutputBuffer(e.pending, false); e.pending = -1 }
                    if (eos) {
                        if (e.loop) {
                            e.offsetUs = VideoDecodePacing.nextLoopOffsetUs(e.offsetUs, e.durationUs, e.lastPtsUs, e.frameDurationUs)
                            seekLoop(e)
                        } else {
                            e.ended = true
                            e.status.value = "Ended"
                            return // Keep the actual final frame visible, not a black flash.
                        }
                    }
                }
            }
            if (e.pending < 0 && SystemClock.elapsedRealtimeNanos() - e.progressNs > 10_000_000_000L)
                error("Decoder stopped producing output")
            if (!e.closed) e.worker.schedule({ pump(e) }, delayNs, TimeUnit.NANOSECONDS)
        } catch (_: Exception) { fail(e) }
    }
    private fun seekLoop(e: Entry) {
        // One seek/flush per completed loop, not one seek for every frame.
        e.extractor?.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        e.codec?.flush()
        e.inputEnded = false
        e.pending = -1
        e.lastPtsUs = 0L
    }
    private fun fail(e: Entry) {
        e.ended = true
        if (!e.closed && entries[e.uri] === e) {
            e.status.value = "Error · continuous video decoder failed; reselect the source to retry"
            e.frame.value = null
        }
        closeDecoder(e)
    }
    private fun stop(e: Entry) {
        e.closed = true
        e.worker.execute {
            closeDecoder(e)
            // Published bitmaps are immutable and may still be held by a renderer: never recycle them here.
            // A removed source's actor must not blank a new actor that reused the same URI/state.
            if (entries[e.uri] == null && frames[e.uri] !== e.frame) {
                e.frame.value = null
                e.status.value = "Stopped"
            }
            e.worker.shutdown()
        }
    }
    private fun closeDecoder(e: Entry) {
        runCatching { e.codec?.stop() }; runCatching { e.codec?.release() }; e.codec = null
        runCatching { e.extractor?.release() }; e.extractor = null
    }

    /** Read padded/cropped YUV planes directly into the bounded, oriented frame; no second rotate/scale bitmap. */
    private fun convert(image: Image, e: Entry): Bitmap {
        val rotation = e.rotation
        val bt709 = e.bt709
        val crop = image.cropRect
        val sourceW = crop.width(); val sourceH = crop.height()
        val rotated = rotation == 90 || rotation == 270
        val orientedW = if (rotated) sourceH else sourceW
        val orientedH = if (rotated) sourceW else sourceH
        val scale = minOf(1.0, MAX_FRAME_EDGE.toDouble() / maxOf(orientedW, orientedH))
        val width = (orientedW * scale).toInt().coerceAtLeast(1)
        val height = (orientedH * scale).toInt().coerceAtLeast(1)
        val planes = image.planes
        require(planes.size == 3) { "Expected YUV420 image" }
        val buffers = planes.map { it.buffer }
        val positions = buffers.map { it.position() }
        fun sample(plane: Int, x: Int, y: Int): Int {
            val p = planes[plane]
            return buffers[plane].get(positions[plane] + y * p.rowStride + x * p.pixelStride).toInt() and 255
        }
        val pixels = e.pixels?.takeIf { it.size == width * height }
            ?: IntArray(width * height).also { e.pixels = it }
        for (y in 0 until height) for (x in 0 until width) {
            val ox = (x.toLong() * orientedW / width).toInt()
            val oy = (y.toLong() * orientedH / height).toInt()
            val sx = crop.left + when (rotation) { 90 -> oy; 180 -> sourceW - 1 - ox; 270 -> sourceW - 1 - oy; else -> ox }
            val sy = crop.top + when (rotation) { 90 -> sourceH - 1 - ox; 180 -> sourceH - 1 - oy; 270 -> ox; else -> oy }
            pixels[y * width + x] = VideoPixelColor.argb(sample(0, sx, sy),
                sample(1, sx / 2, sy / 2), sample(2, sx / 2, sy / 2), bt709, e.fullRange)
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }
}
