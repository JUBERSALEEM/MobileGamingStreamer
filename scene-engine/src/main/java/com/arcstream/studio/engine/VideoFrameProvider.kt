package com.arcstream.studio.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.State
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import com.arcstream.studio.ui.model.VideoPlaybackClock

/** One video source requested by the current preview/programme scenes. */
data class VideoSourceRequest(val uri: String, val loop: Boolean)

/**
 * Continuously decodes video frames away from both the Compose and broadcast render threads.
 *
 * MediaMetadataRetriever is used as the platform decoder (there is no hidden player UI). Frames are sampled on a
 * monotonic playback clock and the most recent decoded frame is shared by the editor and compositor. Decode cadence
 * is bounded to 12 fps and each frame's long edge to 1280px; slow devices skip ahead on the next clock sample rather
 * than building an unbounded queue. Audio is not routed by this provider.
 */
object VideoFrameProvider {
    private const val MAX_ACTIVE_SOURCES = 3
    private const val MAX_FRAME_EDGE = 1280
    private const val FRAME_INTERVAL_MS = 83L
    private const val ERROR_RETRY_INTERVAL_MS = 1_000L

    private data class Entry(
        val uri: String,
        var loop: Boolean,
        val frame: MutableState<Bitmap?>,
        val status: MutableState<String>,
        var retriever: MediaMetadataRetriever? = null,
        var durationMs: Long = 0L,
        var width: Int = 0,
        var height: Int = 0,
        var rotation: Int = 0,
        var startedAtMs: Long = 0L,
        @Volatile var lastFrameAtMs: Long = 0L,
        var ended: Boolean = false
    )

    private val worker: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "arcstream-video-decode").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }
    }
    private val entries = ConcurrentHashMap<String, Entry>()
    private val frameStates = ConcurrentHashMap<String, MutableState<Bitmap?>>()
    private val statusStates = ConcurrentHashMap<String, MutableState<String>>()
    private val watchdog = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "arcstream-video-watchdog").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }
    }.apply {
        scheduleAtFixedRate({
            val now = SystemClock.elapsedRealtime()
            entries.values.forEach { entry ->
                if (entry.status.value == "Live" && now - entry.lastFrameAtMs > 1_500L) {
                    entry.frame.value = null
                    entry.status.value = "Stalled · no decoded frame for ${(now - entry.lastFrameAtMs) / 1_000L}s"
                }
            }
        }, 500L, 500L, TimeUnit.MILLISECONDS)
    }

    /** Scene changes synchronize source ownership without rebuilding a decoder on every frame. */
    fun sync(context: Context, sources: Collection<VideoSourceRequest>) {
        val all = sources.filter { it.uri.isNotBlank() }.distinctBy { it.uri }
        val desired = all.take(MAX_ACTIVE_SOURCES).associateBy { it.uri }
        val unsupported = all.drop(MAX_ACTIVE_SOURCES)
        worker.execute {
            val retained = desired.keys + unsupported.map { it.uri }
            (entries.keys - retained).forEach { uri ->
                entries.remove(uri)?.let(::releaseEntry)
            }
            (frameStates.keys - retained).forEach { uri ->
                frameStates.remove(uri)
                statusStates.remove(uri)
            }
            unsupported.forEach { source ->
                entries.remove(source.uri)?.let(::releaseEntry)
                frameStates.computeIfAbsent(source.uri) { mutableStateOf(null) }.value = null
                statusStates.computeIfAbsent(source.uri) { mutableStateOf("Waiting") }.value =
                    "Unsupported · maximum $MAX_ACTIVE_SOURCES simultaneous video sources"
            }
            desired.forEach { (uri, request) ->
                val existing = entries[uri]
                if (existing != null) {
                    val wasLooping = existing.loop
                    existing.loop = request.loop
                    if (!wasLooping && request.loop && existing.ended) {
                        existing.ended = false
                        existing.startedAtMs = SystemClock.elapsedRealtime()
                        existing.status.value = "Starting"
                        decodeNext(existing)
                    }
                } else {
                    val entry = Entry(
                        uri = uri,
                        loop = request.loop,
                        frame = frameStates.computeIfAbsent(uri) { mutableStateOf(null) },
                        status = statusStates.computeIfAbsent(uri) { mutableStateOf("Loading") }
                    )
                    entries[uri] = entry
                    prepare(context.applicationContext, entry)
                }
            }
        }
    }

    /** A snapshot of the latest decoded frame; null while loading, failed, or no longer requested. */
    fun bitmap(uri: String?): Bitmap? = uri?.let { frameStates[it]?.value }

    /** Compose-observable state used by the editor preview. */
    fun frameState(uri: String): State<Bitmap?> =
        frameStates.computeIfAbsent(uri) { mutableStateOf(null) }

    fun status(uri: String): State<String> =
        statusStates.computeIfAbsent(uri) { mutableStateOf("Waiting") }

    private fun prepare(context: Context, entry: Entry) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, Uri.parse(entry.uri))
            entry.durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            entry.width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            entry.height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            entry.rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull()?.let { ((it % 360) + 360) % 360 } ?: 0
            if (entry.durationMs <= 0L || entry.width <= 0 || entry.height <= 0) {
                retriever.release()
                entry.status.value = "Error · unsupported video metadata"
                return
            }
            entry.retriever = retriever
            entry.startedAtMs = SystemClock.elapsedRealtime()
            entry.status.value = "Starting"
            decodeNext(entry)
        } catch (error: Exception) {
            runCatching { retriever.release() }
            entry.status.value = "Error · ${error.message ?: error.javaClass.simpleName}"
        }
    }

    private fun decodeNext(entry: Entry) {
        if (entries[entry.uri] !== entry || entry.ended) return
        val retriever = entry.retriever ?: return
        val elapsed = (SystemClock.elapsedRealtime() - entry.startedAtMs).coerceAtLeast(0L)
        val positionMs = VideoPlaybackClock.positionMs(elapsed, entry.durationMs, entry.loop)
        if (VideoPlaybackClock.ended(elapsed, entry.durationMs, entry.loop)) {
            entry.ended = true
            entry.status.value = "Ended"
            return
        }
        val aspect = entry.width.toFloat() / entry.height
        val orientedAspect = if (entry.rotation == 90 || entry.rotation == 270) 1f / aspect else aspect
        val dstWidth = if (orientedAspect >= 1f) MAX_FRAME_EDGE else (MAX_FRAME_EDGE * orientedAspect).toInt().coerceAtLeast(1)
        val dstHeight = if (orientedAspect >= 1f) (MAX_FRAME_EDGE / orientedAspect).toInt().coerceAtLeast(1) else MAX_FRAME_EDGE
        val decoded = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    positionMs * 1_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST,
                    if (entry.rotation == 90 || entry.rotation == 270) dstHeight else dstWidth,
                    if (entry.rotation == 90 || entry.rotation == 270) dstWidth else dstHeight
                )
            } else {
                retriever.getFrameAtTime(positionMs * 1_000L, MediaMetadataRetriever.OPTION_CLOSEST)
            }
        } catch (error: RuntimeException) {
            entry.status.value = "Error · frame decode failed: ${error.message ?: error.javaClass.simpleName}"
            null
        }
        if (decoded != null) {
            val bounded = try {
                val oriented = if (entry.rotation == 90 || entry.rotation == 180 || entry.rotation == 270) {
                    val matrix = Matrix().apply { postRotate(entry.rotation.toFloat()) }
                    Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                        .also { if (it !== decoded) decoded.recycle() }
                } else decoded
                val scale = minOf(
                    1f,
                    MAX_FRAME_EDGE.toFloat() / oriented.width,
                    MAX_FRAME_EDGE.toFloat() / oriented.height
                )
                if (scale < 1f) {
                    Bitmap.createScaledBitmap(
                        oriented,
                        (oriented.width * scale).toInt().coerceAtLeast(1),
                        (oriented.height * scale).toInt().coerceAtLeast(1),
                        true
                    ).also { if (it !== oriented) oriented.recycle() }
                } else oriented
            } catch (error: RuntimeException) {
                runCatching { if (!decoded.isRecycled) decoded.recycle() }
                entry.status.value = "Error · frame resize failed: ${error.message ?: error.javaClass.simpleName}"
                null
            }
            if (bounded != null) {
                entry.lastFrameAtMs = SystemClock.elapsedRealtime()
                entry.frame.value = bounded
                entry.status.value = "Live"
            } else {
                entry.frame.value = null
            }
        } else {
            // A missed decode is not allowed to masquerade as a current moving source: clear any last-good frame
            // and expose the decode failure to both preview and broadcast.
            entry.frame.value = null
            if (!entry.status.value.startsWith("Error")) {
                entry.status.value = "Error · no video frame decoded"
            }
        }
        val delayMs = if (entry.status.value.startsWith("Error")) ERROR_RETRY_INTERVAL_MS else FRAME_INTERVAL_MS
        worker.schedule({ decodeNext(entry) }, delayMs, TimeUnit.MILLISECONDS)
    }

    private fun releaseEntry(entry: Entry) {
        runCatching { entry.retriever?.release() }
        entry.retriever = null
        // Do not recycle a published bitmap here: a preview draw or encoder tick may still hold its reference.
        // Clearing the provider drops its ownership and the bitmap is collected when the last renderer releases it.
        entry.frame.value = null
        entry.status.value = "Stopped"
    }
}
