package com.arcstream.studio.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Movie
import android.graphics.Paint
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.State
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/** A requested image source; GIFs animate while ordinary images remain on the static image path. */
data class AnimatedImageRequest(val uri: String)

/**
 * Bounded GIF decoder shared by preview and broadcast.
 *
 * Source bytes are limited to 16 MiB, output frames to 1024 px on the long edge, and frame cadence to 8 fps.
 * Decoding is performed on one low-priority worker; renderers only read the latest immutable frame. Non-GIF images
 * deliberately return no frame and continue through their existing still-image path.
 */
object AnimatedImageProvider {
    private const val MAX_SOURCE_BYTES = 16 * 1024 * 1024
    private const val MAX_FRAME_EDGE = 1024
    private const val MAX_ACTIVE_SOURCES = 3
    private const val FRAME_INTERVAL_MS = 125L

    private data class Entry(
        val uri: String,
        val movie: Movie,
        val width: Int,
        val height: Int,
        val durationMs: Int,
        val frame: MutableState<Bitmap?>,
        val startedAtMs: Long
    )

    private val worker: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "arcstream-animated-image").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }
    }
    private val entries = ConcurrentHashMap<String, Entry>()
    private val frames = ConcurrentHashMap<String, MutableState<Bitmap?>>()

    fun sync(context: Context, sources: Collection<AnimatedImageRequest>) {
        val desired = sources.asSequence().map { it.uri }.filter { it.isNotBlank() }.distinct()
            .take(MAX_ACTIVE_SOURCES).toSet()
        worker.execute {
            (entries.keys - desired).forEach { uri ->
                entries.remove(uri)
                frames.remove(uri)
            }
            desired.forEach { uri ->
                if (entries.containsKey(uri)) return@forEach
                val parsed = runCatching { Uri.parse(uri) }.getOrNull() ?: return@forEach
                val bytes = readBounded(context, parsed) ?: return@forEach
                val movie = runCatching { Movie.decodeByteArray(bytes, 0, bytes.size) }.getOrNull() ?: return@forEach
                val width = movie.width()
                val height = movie.height()
                if (width <= 0 || height <= 0) return@forEach
                val state = frames.computeIfAbsent(uri) { mutableStateOf(null) }
                val entry = Entry(uri, movie, width, height, movie.duration().coerceAtLeast(100), state,
                    SystemClock.elapsedRealtime())
                entries[uri] = entry
                renderNext(entry)
            }
        }
    }

    /** Latest animated frame, or null when this is a still image/not yet decoded. */
    fun bitmap(uri: String?): Bitmap? = uri?.let { frames[it]?.value }

    /** Compose-observable state, used so a new decoded frame invalidates the preview. */
    fun frameState(uri: String): State<Bitmap?> = frames.computeIfAbsent(uri) { mutableStateOf(null) }

    private fun readBounded(context: Context, uri: Uri): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > MAX_SOURCE_BYTES) return null
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
    }.getOrNull()

    private fun renderNext(entry: Entry) {
        if (entries[entry.uri] !== entry) return
        val (outWidth, outHeight) = animatedFrameSize(entry.width, entry.height, MAX_FRAME_EDGE)
        val bitmap = runCatching {
            Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888).also { target ->
                val canvas = Canvas(target)
                canvas.scale(outWidth.toFloat() / entry.width, outHeight.toFloat() / entry.height)
                val time = ((SystemClock.elapsedRealtime() - entry.startedAtMs) % entry.durationMs).toInt()
                entry.movie.setTime(time)
                entry.movie.draw(canvas, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            }
        }.getOrNull()
        if (entries[entry.uri] !== entry) return
        if (bitmap != null) entry.frame.value = bitmap
        worker.schedule({ renderNext(entry) }, FRAME_INTERVAL_MS, TimeUnit.MILLISECONDS)
    }
}
