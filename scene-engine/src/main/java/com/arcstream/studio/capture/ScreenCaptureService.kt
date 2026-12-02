package com.arcstream.studio.capture

import com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe as Probe

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.compose.runtime.mutableStateOf
import com.arcstream.studio.R
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One frame read off the display, as the canvas needs it.
 *
 * A single immutable snapshot: the consumer reads `bitmap`, the producer swaps in a new one. Never a
 * mutable Bitmap — a bitmap being drawn while it is being rewritten is a tearing artefact at best.
 */
data class ScreenFrame(
    /** Immutable snapshot of the display's pixels, already downscaled for preview and broadcast. */
    val bitmap: Bitmap,
    /** Width ÷ height of the captured content. */
    val aspect: Float,
    /** Monotonic counter, so a consumer can tell a fresh frame from the one it already has. */
    val sequence: Long,
    /** Arrival time in `SystemClock.elapsedRealtime()` terms; used for reliable freshness checks. */
    val capturedAtMillis: Long,
    /** MediaProjection image timestamp, retained for diagnostics and capture-to-render latency analysis. */
    val timestampNanos: Long = 0L
)

/** A capture-path snapshot. Counts reflect frames actually copied out of ImageReader, not UI redraws. */
data class ScreenCaptureDiagnostics(
    val sessionState: String = "idle",
    val projectionActive: Boolean = false,
    val virtualDisplayActive: Boolean = false,
    val surfaceValid: Boolean = false,
    val inputFrames: Long = 0L,
    val lastFrameAtMillis: Long = 0L,
    val lastFrameTimestampNanos: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val framesPerSecond: Float = 0f,
    val lastError: String = ""
) {
    fun frameAgeMillis(nowMillis: Long): Long? =
        lastFrameAtMillis.takeIf { it > 0L }?.let { (nowMillis - it).coerceAtLeast(0L) }
}

/** Converts strided RGBA rows to explicit ARGB pixels without reading absent final-row padding. */
internal fun usesDisplayRotationFallback(sdkInt: Int): Boolean = sdkInt < 34

internal fun rgbaRowsToArgb(
    input: java.nio.ByteBuffer,
    width: Int,
    height: Int,
    pixelStride: Int,
    rowStride: Int,
    output: IntArray = IntArray(width * height)
): IntArray {
    require(width > 0 && height > 0 && pixelStride >= 4) { "invalid RGBA dimensions or pixel stride" }
    val rowBytes = (width - 1) * pixelStride + 4
    require(rowStride >= rowBytes) { "row stride is smaller than the pixel data" }
    require(output.size >= width * height) { "ARGB output buffer is too small" }
    val source = input.duplicate()
    val firstRow = source.position()
    val row = ByteArray(rowBytes)
    for (y in 0 until height) {
        val offset = firstRow + y * rowStride
        require(offset >= 0 && offset + rowBytes <= source.limit()) { "RGBA row $y exceeds the input buffer" }
        source.position(offset)
        source.get(row)
        for (x in 0 until width) {
            val from = x * pixelStride
            val red = row[from].toInt() and 0xFF
            val green = row[from + 1].toInt() and 0xFF
            val blue = row[from + 2].toInt() and 0xFF
            val alpha = row[from + 3].toInt() and 0xFF
            output[y * width + x] = (alpha shl 24) or (red shl 16) or (green shl 8) or blue
        }
    }
    return output
}

/**
 * The live projection registry.
 *
 * One projection exists at a time — Android grants one consent at a time — so this is a singleton by
 * nature. It holds the two things the UI cannot otherwise reach: the display size (known by the service,
 * which owns the virtual display) and the most recent frame.
 *
 * The frame is Compose state because the canvas is a composable: assigning a new one is exactly the
 * invalidation that redraws a screen source. Only one frame is kept — a queue would let the preview fall
 * behind the display and then the picture would lag the app.
 */
object ScreenCaptureRegistry {

    /**
     * A frame older than this is not live.
     *
     * The producer targets 30 fps, so 1.5 s is ~45 missed frames — long past a hiccup, short enough that a stall is
     * reported while the user is still looking at the screen. Chosen against the defect: a projection can be alive
     * while its reader has stopped delivering (a vendor that pauses a virtual display when the app is backgrounded,
     * a display that was destroyed but whose projection was not). Drawing the last frame forever is a preview that
     * says "live" about a still picture, and on the broadcast path it would publish a frozen frame indefinitely.
     */
    const val STALE_AFTER_MS = 1500L

    /** The live frame, or null while the projection is starting, stopped, or refused. */
    val frame = mutableStateOf<ScreenFrame?>(null)

    /** Why a share stopped by itself. Empty while live or idle. */
    val stopReason = mutableStateOf("")
    val diagnostics = mutableStateOf(ScreenCaptureDiagnostics())

    private var fpsWindowStartMs = 0L
    private var fpsWindowFrames = 0L

    /** The mirrored display's size, published by the service once its virtual display exists. */
    @Volatile
    var displaySize: Pair<Int, Int>? = null
        private set

    @Synchronized
    internal fun beginning() {
        displaySize = null
        frame.value = null
        stopReason.value = ""
        fpsWindowStartMs = 0L
        fpsWindowFrames = 0L
        diagnostics.value = ScreenCaptureDiagnostics(sessionState = "starting")
    }

    @Synchronized
    internal fun capturing(projectionActive: Boolean, displayActive: Boolean, surfaceValid: Boolean) {
        if (diagnostics.value.sessionState == "stopped") return
        stopReason.value = ""
        diagnostics.value = diagnostics.value.copy(
            sessionState = "capturing",
            projectionActive = projectionActive,
            virtualDisplayActive = displayActive,
            surfaceValid = surfaceValid,
            lastError = ""
        )
    }

    @Synchronized
    internal fun publishSize(width: Int, height: Int, surfaceValid: Boolean = true) {
        if (diagnostics.value.sessionState == "stopped") return
        displaySize = width to height
        diagnostics.value = diagnostics.value.copy(
            width = width,
            height = height,
            virtualDisplayActive = true,
            surfaceValid = surfaceValid
        )
    }

    @Synchronized
    internal fun publish(frame: ScreenFrame) {
        // A read already in progress can finish while stop/revoke runs on the service thread. Never let that late
        // callback resurrect a frame after `ended()` has invalidated the capture session.
        val state = diagnostics.value.sessionState
        if (state != "starting" && state != "capturing") return
        this.frame.value = frame
        val now = frame.capturedAtMillis
        if (fpsWindowStartMs == 0L) fpsWindowStartMs = now
        fpsWindowFrames++
        val elapsed = now - fpsWindowStartMs
        val old = diagnostics.value
        val fps = if (elapsed >= 1000L) {
            (fpsWindowFrames * 1000f / elapsed).also {
                fpsWindowFrames = 0L
                fpsWindowStartMs = now
            }
        } else old.framesPerSecond
        diagnostics.value = old.copy(
            sessionState = "capturing",
            projectionActive = true,
            virtualDisplayActive = true,
            surfaceValid = true,
            inputFrames = old.inputFrames + 1,
            lastFrameAtMillis = now,
            lastFrameTimestampNanos = frame.timestampNanos,
            framesPerSecond = fps,
            width = frame.bitmap.width,
            height = frame.bitmap.height
        )
    }

    @Synchronized
    internal fun ended(reason: String) {
        stopReason.value = reason
        displaySize = null
        frame.value = null
        fpsWindowStartMs = 0L
        fpsWindowFrames = 0L
        diagnostics.value = diagnostics.value.copy(
            sessionState = "stopped",
            projectionActive = false,
            virtualDisplayActive = false,
            surfaceValid = false,
            framesPerSecond = 0f,
            lastError = reason
        )
    }
}

/**
 * Reads a [MediaProjection] into downscaled frames.
 *
 * ## The mechanism, and why the numbers are what they are
 *
 * `MediaProjection.createVirtualDisplay` mirrors the device display onto an [ImageReader]'s surface. The
 * surface is fed at the display's resolution — on a 1440p phone about 4.5 MP per frame — and every frame
 * must be copied out of the reader before the next can be drawn. Copying 4.5 MP on every display frame is
 * hundreds of megabytes a second of memory traffic, which shows up as the app itself stuttering while it
 * shares.
 *
 * So the virtual display is created at **at most [MAX_LONG_EDGE] on its long edge**, preserving the
 * display's aspect. The system scales for us, the copy is roughly four times smaller in each dimension,
 * and the picture is drawn into a source box a few hundred dp wide — more than any of that needs.
 *
 * Frames are throttled to [TARGET_FPS]: the reader produces one image per display frame, and copying at
 * 120 Hz for a preview nobody can see that fast is heat. Only the newest image is taken (the reader's
 * notification is always drained), so the picture never lags behind the finger.
 */
internal class ScreenFrameProducer(
    private val projection: MediaProjection,
    densityDpi: Int,
    displayWidth: Int,
    displayHeight: Int,
    private val onSize: (Int, Int) -> Unit,
    private val onFrame: (ScreenFrame) -> Unit,
    private val onError: (String) -> Unit,
    private val maxLongEdge: Int = MAX_LONG_EDGE,
    targetFps: Int = TARGET_FPS
) {
    private val thread = HandlerThread("arc-screen-frames").apply { start() }
    private val handler = Handler(thread.looper)
    private val running = AtomicBoolean(false)
    private var reader: ImageReader? = null
    private var virtualDisplay: VirtualDisplay? = null
    private val cadence = com.jubersaleem.mobilegamingstreamer.sceneengine.CaptureCadence(targetFps)
    private var sequence = 0L
    private val probeCounted = AtomicBoolean(false)
    private val stopRequested = AtomicBoolean(false)
    private val stopCompletion = java.util.concurrent.CompletableFuture<Unit>()
    private val probeDisplay = AtomicBoolean(false)
    private val probeReaders = java.util.Collections.synchronizedSet(
        java.util.Collections.newSetFromMap(java.util.IdentityHashMap<ImageReader, Boolean>()))
    /** Bitmap.setPixels copies synchronously; this staging array is safe to reuse on the producer thread. */
    private var pixelScratch: IntArray? = null
    private var rgbaScratch: java.nio.ByteBuffer? = null

    @Volatile private var sourceWidth = displayWidth.coerceAtLeast(2)
    @Volatile private var sourceHeight = displayHeight.coerceAtLeast(2)
    @Volatile private var sourceDensityDpi = densityDpi
    val isSurfaceValid: Boolean
        get() = running.get() && reader?.surface?.isValid == true && virtualDisplay != null

    /**
     * Proves the virtual display is producing.
     *
     * A projection can be granted, a virtual display created, `start()` return cleanly — and not one image ever
     * arrive. On Android 14+ the usual cause is a projection obtained from a consent that has already been consumed,
     * or a display that the system refuses to mirror into the app's own surface; either way the app is left with a
     * frame reader that is never called. Before this, the source sat on "SCREEN · STARTING" forever and the only
     * symptom was an empty box, which is indistinguishable from a rendering bug — it *was* reported as one.
     *
     * So after [FIRST_FRAME_DEADLINE_MS] with no frame the share is stopped **with a reason**, which the source draws
     * and the user can act on. A timeout is a worse experience than a working share and a far better one than a share
     * that claims to be starting for the rest of the session.
     */
    private val firstFrameDeadline = Runnable {
        if (running.get() && sequence == 0L) {
            onError(
                "the display granted access but sent no frames — stop the share and start it again"
            )
        }
    }

    /** Preserve source aspect and native detail up to the caller's explicit pixel budget. */
    private fun outputSize(width: Int = sourceWidth, height: Int = sourceHeight): Pair<Int, Int> {
        return capturePixelSize(width, height, maxLongEdge)
    }

    fun start(): Boolean {
        if (running.getAndSet(true)) return true
        if (probeCounted.compareAndSet(false, true)) Probe.resource(Probe.Resource.CAPTURE_PRODUCER, 1)
        return runCatching {
            val (width, height) = outputSize()
            reader = newReader(width, height)
            val scale = width.toFloat() / sourceWidth
            virtualDisplay = projection.createVirtualDisplay(
                "arcstream-screen",
                width,
                height,
                (sourceDensityDpi * scale).toInt().coerceAtLeast(DisplayMetrics.DENSITY_LOW),
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader!!.surface,
                null,
                handler
            ) ?: error("Android did not create a virtual display")
            if (probeDisplay.compareAndSet(false, true)) Probe.resource(Probe.Resource.VIRTUAL_DISPLAY, 1)
            Probe.record(Probe.Stage.VIRTUAL_DISPLAY_ATTACHED)
            onSize(width, height)
            handler.postDelayed(firstFrameDeadline, FIRST_FRAME_DEADLINE_MS)
            true
        }.getOrElse {
            running.set(false)
            onError(it.message ?: "the display could not be mirrored")
            false
        }
    }

    private fun newReader(width: Int, height: Int): ImageReader = ImageReader.newInstance(
        width,
        height,
        PixelFormat.RGBA_8888,
        // acquireLatestImage requires at least two slots; old images are always closed in drain().
        3
    ).also { created ->
        probeReaders.add(created)
        Probe.resource(Probe.Resource.IMAGE_READER, 1)
        created.setOnImageAvailableListener({ source ->
            if (source === reader && running.get()) Probe.record(Probe.Stage.CAPTURE_ARRIVAL)
            drain(source)
        }, handler)
    }

    /** Resize the existing virtual display on rotation or Android's captured-content-size callback. */
    fun resize(width: Int, height: Int, densityDpi: Int = sourceDensityDpi) {
        if (width < 2 || height < 2 || !running.get()) return
        handler.post {
            if (!running.get() ||
                (width == sourceWidth && height == sourceHeight && densityDpi == sourceDensityDpi)
            ) return@post
            val display = virtualDisplay ?: return@post
            var replacement: ImageReader? = null
            runCatching {
                val (newWidth, newHeight) = outputSize(width, height)
                val scale = newWidth.toFloat() / width
                val nextReader = newReader(newWidth, newHeight)
                replacement = nextReader
                val previous = reader
                display.resize(
                    newWidth,
                    newHeight,
                    (densityDpi * scale).toInt().coerceAtLeast(DisplayMetrics.DENSITY_LOW)
                )
                display.surface = nextReader.surface
                Probe.record(Probe.Stage.CAPTURE_SURFACE_REPLACED)
                reader = nextReader
                replacement = null
                sourceWidth = width
                sourceHeight = height
                sourceDensityDpi = densityDpi
                cadence.reset()
                previous?.setOnImageAvailableListener(null, null)
                previous?.let(::closeReader)
                onSize(newWidth, newHeight)
            }.onFailure {
                replacement?.let { runCatching { it.setOnImageAvailableListener(null, null); closeReader(it) } }
                onError(it.message ?: "the capture surface could not be resized")
            }
        }
    }

    private fun closeReader(value: ImageReader) {
        try {
            value.close()
            if (probeReaders.remove(value)) Probe.resource(Probe.Resource.IMAGE_READER, -1)
        } catch (error: Exception) {
            Probe.record(Probe.Stage.STAGE_ERROR)
            throw error
        }
    }

    /** Native-close acknowledgement; repeated calls cannot cancel the queued cleanup. */
    fun stop(): java.util.concurrent.CompletableFuture<Unit> {
        if (!stopRequested.compareAndSet(false, true)) return stopCompletion
        running.set(false)
        handler.removeCallbacksAndMessages(null)
        // Serialize behind drain/copy. Never close a plane from a foreign thread.
        val cleanup = Runnable {
            var failure: Throwable? = null
            fun attempt(action: () -> Unit) {
                try { action() } catch (error: Throwable) {
                    Probe.record(Probe.Stage.STAGE_ERROR)
                    val first = failure
                    if (first == null) failure = error else if (first !== error) first.addSuppressed(error)
                }
            }
            attempt {
                virtualDisplay?.release()
                Probe.record(Probe.Stage.VIRTUAL_DISPLAY_RELEASED)
                if (probeDisplay.compareAndSet(true, false)) Probe.resource(Probe.Resource.VIRTUAL_DISPLAY, -1)
            }
            attempt { reader?.setOnImageAvailableListener(null, null) }
            attempt { reader?.let(::closeReader) }
            virtualDisplay = null
            reader = null
            pixelScratch = null
            rgbaScratch = null
            if (probeCounted.compareAndSet(true, false)) Probe.resource(Probe.Resource.CAPTURE_PRODUCER, -1)
            thread.quitSafely()
            val error = failure
            if (error == null) stopCompletion.complete(Unit)
            else stopCompletion.completeExceptionally(error)
        }
        if (android.os.Looper.myLooper() == thread.looper) cleanup.run()
        else if (!handler.post(cleanup)) {
            Probe.record(Probe.Stage.STAGE_ERROR)
            stopCompletion.completeExceptionally(IllegalStateException("Capture cleanup looper unavailable"))
        }
        return stopCompletion
    }

    /**
     * One image, copied out and handed on.
     *
     * The image is **always** closed, on every path: an `Image` that is not closed holds its buffer out of
     * the reader's pool, and after two of those the projection stops delivering frames entirely — a share
     * that goes quietly black after a second, which is what this finally block exists to prevent.
     */
    private fun drain(source: ImageReader) {
        val acquiredAt = Probe.start()
        val image: Image = runCatching { source.acquireLatestImage() }.getOrNull() ?: return
        Probe.record(Probe.Stage.CAPTURE_ACQUIRE, acquiredAt)
        try {
            // A queued callback from a replaced/closed reader is not a frame
            // belonging to the newly attached surface.
            if (!running.get() || source !== reader) return
            val now = System.nanoTime()
            if (!cadence.take(now)) { Probe.record(Probe.Stage.CAPTURE_THROTTLED); return }
            val copyAt = Probe.start()
            val frame = copy(image) ?: return
            Probe.record(Probe.Stage.CAPTURE_COPY, copyAt,
                allocationBytes = frame.bitmap.width.toLong() * frame.bitmap.height * 4)
            sequence += 1
            val publishAt = Probe.start()
            onFrame(frame.copy(sequence = sequence))
            Probe.record(Probe.Stage.CAPTURE_PUBLISH, publishAt, ptsNs = frame.timestampNanos)
        } catch (error: Throwable) {
            Probe.record(Probe.Stage.STAGE_ERROR)
            onError(error.message ?: "a frame could not be read")
        } finally {
            runCatching { image.close() }
        }
    }

    /**
     * Copies one ImageReader image into an immutable Bitmap, honouring both pixel and row stride.
     *
     * The source plane's final row may omit alignment padding; [rgbaRowsToArgb] reads only valid pixel bytes and keeps
     * the Bitmap independent of the Image buffer, which is closed as soon as [drain] returns.
     */
    private fun copy(image: Image): ScreenFrame? {
        val plane = image.planes.firstOrNull() ?: return null
        val width = image.width
        val height = image.height
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        // Image.Plane buffers are row-strided, and the last row commonly omits trailing padding. Copying the whole
        // plane into a padded Bitmap therefore asks for bytes that do not exist (BufferUnderflowException), which
        // used to end the UI's live frame while leaving the service/VirtualDisplay apparently alive. Pack only the
        // four RGBA bytes for each pixel, respecting both strides and the shortened final row.
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            if (pixelStride == 4 && com.jubersaleem.mobilegamingstreamer.sceneengine.BitmapPixelLayout.acceptsRgba) {
                // Common ImageReader RGBA path: bulk native copy, not millions
                // of Kotlin channel shifts plus a second IntArray->Bitmap copy.
                val bytes = Math.multiplyExact(Math.multiplyExact(width, height), 4)
                val scratch = rgbaScratch?.takeIf { it.capacity() == bytes }
                    ?: java.nio.ByteBuffer.allocateDirect(bytes).also { rgbaScratch = it }
                bitmap.copyPixelsFromBuffer(
                    com.jubersaleem.mobilegamingstreamer.sceneengine.packRgbaRows(
                        plane.buffer, width, height, rowStride, scratch))
            } else {
                // Unusual vendor plane layout retains the explicit safe path.
                val pixels = pixelScratch?.takeIf { it.size == width * height }
                    ?: IntArray(width * height).also { pixelScratch = it }
                val packed = rgbaRowsToArgb(plane.buffer, width, height, pixelStride, rowStride, pixels)
                bitmap.setPixels(packed, 0, width, 0, 0, width, height)
            }
        } catch (error: Throwable) {
            bitmap.recycle()
            throw error
        }
        return ScreenFrame(
            bitmap = bitmap,
            aspect = width.toFloat() / height,
            sequence = 0,
            capturedAtMillis = android.os.SystemClock.elapsedRealtime(),
            timestampNanos = image.timestamp
        )
    }

    private companion object {
        /**
         * Long edge of the mirrored surface.
         *
         * 1440 covers any source box on a phone at 3× density while keeping the per-frame copy near 2 MP.
         * The frame is downscaled again by the box it is drawn into, so more resolution would be thrown
         * away by the rasteriser anyway.
         */
        const val MAX_LONG_EDGE = 1440

        /**
         * How long a granted projection may go without a single frame before it is called broken.
         *
         * Four seconds is several times the time a healthy mirror takes to deliver its first image (~100 ms on the
         * devices this was measured on, and the reader is created before the display). Long enough not to fire on a
         * cold start, short enough that the user is still looking at the screen when it does.
         */
        const val FIRST_FRAME_DEADLINE_MS = 4_000L

        /** Preview default; broadcast capture supplies its requested rate (up to 60). */
        const val TARGET_FPS = 30
        const val NANOS_PER_FRAME = 1_000_000_000L / TARGET_FPS
    }
}

/**
 * The foreground service a projection requires.
 *
 * Android 14+ refuses to let a `MediaProjection` be used unless a foreground service of type
 * `mediaProjection` is running; without it the virtual display silently produces nothing at all. The
 * service is started with the projection, says what it is doing in its notification, and stops when the
 * share does — a screen read is never a background activity in this app.
 *
 * The service owns the [ScreenFrameProducer], not the composable: a rotation recreates the composable
 * while the projection survives, and tearing the reader down with it would black the share out for a
 * second every time the phone turns.
 */
class ScreenCaptureService : Service() {
    private var captureLease: com.jubersaleem.mobilegamingstreamer.sceneengine.CaptureLeasePolicy.Lease? = null
    private fun releaseLease() { captureLease?.release(); captureLease = null }


    private var producer: ScreenFrameProducer? = null
    private var projection: MediaProjection? = null
    private var displayManager: DisplayManager? = null
    private var displayListener: DisplayManager.DisplayListener? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                if (captureLease != null) ScreenCaptureRegistry.ended("sharing stopped by user")
                release()
                return START_NOT_STICKY
            }
            ACTION_START -> runCatching { start(intent) }.onFailure { error ->
                if (captureLease != null) ScreenCaptureRegistry.ended("screen capture service could not start: ${error.javaClass.simpleName}")
                release()
            }
        }
        // Not sticky: a projection cannot be resumed after the process dies because the consent is gone,
        // so restarting into a half-alive service would show a share that reads nothing.
        return START_NOT_STICKY
    }

    private fun start(intent: Intent) {
        if (producer != null) return
        captureLease = com.jubersaleem.mobilegamingstreamer.sceneengine.CaptureLeasePolicy.acquire()
            ?: run { android.util.Log.w("ScreenCapture", "Another capture owns the input"); stopSelf(); return }
        ScreenCaptureRegistry.beginning()

        // The notification must exist before `startForeground`, and on 14+ the type must be declared on
        // this call or the system throws at start.
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        // The notification is the user's only way to stop a live projection from the shade, and the
        // platform silently drops it when the app may not post notifications. Say so in the log rather
        // than leaving a running share with no visible control that looks like a bug in the service.
        if (!ScreenCapture.canPostNotifications(this)) {
            android.util.Log.w(
                "ScreenCapture",
                "POST_NOTIFICATIONS is not granted: the share will run without a visible notification"
            )
        }

        val manager = ScreenCapture.manager(this)
        if (resultData == null || manager == null) {
            ScreenCaptureRegistry.ended("the screen permission was not handed over")
            release()
            return
        }

        val started = runCatching { manager.getMediaProjection(resultCode, resultData) }.getOrNull()
        if (started == null) {
            ScreenCaptureRegistry.ended("the display refused to be shared")
            release()
            return
        }
        projection = started

        val metrics = displayMetrics()
        val mainHandler = Handler(mainLooper)
        started.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                // Ignore the callback caused by our own release; an old session must never end a newer one.
                if (projection !== started) return
                ScreenCaptureRegistry.ended("MediaProjection permission revoked or stopped")
                release()
            }

            override fun onCapturedContentResize(width: Int, height: Int) {
                // Android 14+ reports the actual selected content size (which can be an app window rather than the
                // whole display). Resize the existing VirtualDisplay; never create a second display for one grant.
                producer?.resize(width, height, displayMetrics().densityDpi)
            }
        }, mainHandler)

        lateinit var created: ScreenFrameProducer
        created = ScreenFrameProducer(
            projection = started,
            densityDpi = metrics.densityDpi,
            displayWidth = metrics.widthPixels,
            displayHeight = metrics.heightPixels,
            onSize = { width, height ->
                if (producer === created) {
                    ScreenCaptureRegistry.publishSize(width, height)
                    ScreenCaptureRegistry.capturing(
                        projectionActive = true,
                        displayActive = true,
                        surfaceValid = created.isSurfaceValid
                    )
                }
            },
            onFrame = { frame -> if (producer === created) ScreenCaptureRegistry.publish(frame) },
            onError = { reason ->
                if (producer === created) {
                    ScreenCaptureRegistry.ended(reason)
                    // A first-frame timeout or malformed plane must tear down the dead producer. Leaving it installed
                    // made the next start silently no-op at `if (producer != null) return` until force-close.
                    mainHandler.post { if (producer === created) release() }
                }
            }
        )
        producer = created
        registerRotationListener(mainHandler)
        if (!created.start()) release()
    }

    private fun registerRotationListener(handler: Handler) {
        // API 34+ reports the selected captured content's actual dimensions through
        // MediaProjection.Callback.onCapturedContentResize. A default-display listener here races that
        // callback and can replace a landscape game/app size with ARCSTREAM's own portrait window size.
        // Keep the display listener only on older Android versions, where no content-size callback exists.
        if (!usesDisplayRotationFallback(Build.VERSION.SDK_INT)) return
        val manager = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                if (displayId != android.view.Display.DEFAULT_DISPLAY) return
                val metrics = displayMetrics()
                producer?.resize(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi)
            }
        }
        displayManager = manager
        displayListener = listener
        manager.registerDisplayListener(listener, handler)
    }

    private fun unregisterRotationListener() {
        val manager = displayManager
        val listener = displayListener
        if (manager != null && listener != null) runCatching { manager.unregisterDisplayListener(listener) }
        displayManager = null
        displayListener = null
    }

    /**
     * The real display size.
     *
     * `WindowManager.currentWindowMetrics` is the supported route on 30+; the deprecated `defaultDisplay`
     * is kept for 26–29, where it is the only one. Both report the **device** display, which is what is
     * being mirrored — this service has no window of its own to ask about.
     */
    @Suppress("DEPRECATION")
    private fun displayMetrics(): DisplayMetrics {
        val metrics = DisplayMetrics()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
            metrics.widthPixels = bounds.width()
            metrics.heightPixels = bounds.height()
            metrics.densityDpi = resources.displayMetrics.densityDpi
        } else {
            (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        }
        return metrics
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Screen sharing", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shown while a scene source is reading this display"
                    setShowBadge(false)
                }
            )
        }
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openIntent = PendingIntent.getActivity(
            this,
            2,
            packageManager.getLaunchIntentForPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val builderWithBasics = builder
            .setSmallIcon(R.drawable.ic_stat_screen_share)
            .setContentTitle("Local scene sharing · NOT LIVE")
            .setContentText("Mobile Gaming Streamer is reading this display for local scene design")
            .setOngoing(true)
            .setContentIntent(openIntent)
        // The stop action needs an icon on 26+; a null icon throws on some OEM builds, so it is left off
        // there rather than risking a notification that cannot be posted at all.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            builderWithBasics.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop sharing", stopIntent)
        } else {
            builderWithBasics.addAction(
                Notification.Action.Builder(
                    android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    "Stop sharing",
                    stopIntent
                ).build()
            )
        }
        return builderWithBasics.build()
    }

    /** The single exit: stop the reader, stop the projection, drop the notification, stop the service. */
    private fun release() {
        unregisterRotationListener()
        val activeProducer = producer
        val activeProjection = projection
        // Clear ownership before stopping: MediaProjection.onStop can be delivered synchronously or queued, and an old
        // callback must not mark a subsequent consent session as stopped.
        producer = null
        projection = null
        activeProducer?.stop()
        ScreenCapture.stop(activeProjection)
        releaseLease()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onDestroy() {
        val ownedCapture = captureLease != null
        unregisterRotationListener()
        producer?.stop()
        producer = null
        ScreenCapture.stop(projection)
        projection = null
        releaseLease()
        if (ownedCapture && ScreenCaptureRegistry.diagnostics.value.sessionState in listOf("starting", "capturing")) {
            ScreenCaptureRegistry.ended("screen capture service was destroyed")
        }
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "arcstream_screen_share"
        private const val NOTIFICATION_ID = 4711
        const val ACTION_START = "com.arcstream.studio.capture.START"
        const val ACTION_STOP = "com.arcstream.studio.capture.STOP"
        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_RESULT_DATA = "resultData"

        /** The mirrored display's size, read by the editor so a source can adopt its shape. */
        val lastSize: Pair<Int, Int>? get() = ScreenCaptureRegistry.displaySize

        /** The intent that starts the service from a consent result. */
        fun intentFor(context: Context, resultCode: Int, data: Intent): Intent =
            Intent(context, ScreenCaptureService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_RESULT_DATA, data)

        fun stop(context: Context) {
            val intent = Intent(context, ScreenCaptureService::class.java).setAction(ACTION_STOP)
            // Already-running service: `startService` is enough, and `startForegroundService` here would
            // demand a `startForeground` call this path does not make.
            runCatching { context.startService(intent) }
        }
    }
}
