package com.arcstream.studio.engine

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.util.LruCache
import com.arcstream.studio.capture.ScreenCaptureRegistry
import com.arcstream.studio.capture.CameraCaptureProvider
import com.arcstream.studio.capture.CameraSourceRequest
import android.os.SystemClock
import com.arcstream.studio.ui.model.RenderedLayer
import com.arcstream.studio.ui.model.SceneLayer
import com.arcstream.studio.ui.model.SceneSourceKind
import com.arcstream.studio.ui.model.SceneState
import com.arcstream.studio.ui.model.SceneBackground
import com.arcstream.studio.ui.model.BackgroundMode
import com.arcstream.studio.ui.model.SceneTransition
import com.arcstream.studio.ui.model.MediaDecodeSizing
import com.arcstream.studio.ui.model.timerDisplayText
import com.arcstream.studio.ui.model.TransitionFrame
import com.arcstream.studio.ui.model.TransitionTimeline
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * The scene and its pictures, reachable from the broadcast service.
 *
 * The service is a different component from the activity: it cannot read Compose state or hold a composable. It
 * reads here instead. The editor writes [scene]; the service draws it. That is also what makes "the preview shows
 * the real composition" a structural fact — both draw the same [SceneState] through the same
 * [com.arcstream.studio.ui.model.SceneRenderPlan].
 */
object BroadcastSceneHolder {

    /** The scene to broadcast. Written by the editor on every change, read by the render thread each frame. */
    @Volatile
    var scene: SceneState = SceneState(id = "broadcast", name = "Live")
        set(value) {
            field = value
            syncVideoSources()
        }

    /**
     * The scene the **broadcast** is currently showing, when it differs from [scene].
     *
     * ## Why a second field
     *
     * During a stream the editor and the programme output are two different things: the user composes a scene and
     * then *takes* it, and until they do the stream keeps showing what it was showing. Without this, editing a scene
     * while live changed the broadcast mid-sentence — the composition being typed was already on air.
     *
     * While nothing is live the editor is the programme (the Live page shows the active scene), so this is only set
     * while a stream is running. [programmeScene] is what a renderer should read.
     */
    @Volatile
    var programme: SceneState? = null
        set(value) {
            field = value
            syncVideoSources()
        }

    /** What the broadcast should draw: the taken scene while live, otherwise the scene being edited. */
    fun programmeScene(): SceneState = programme ?: scene

    /**
     * The switch currently running, read on the render thread.
     *
     * `@Volatile` and replaced wholesale, like the scenes themselves: a frame sees one timeline or another, never a
     * half-built one. Null means "draw the programme as it is".
     */
    @Volatile
    private var transition: TransitionTimeline? = null

    /**
     * Takes [next] to air, through [transition].
     *
     * The swap is a single volatile write, so the render thread sees either the whole old scene or the whole new one —
     * never a half-applied composition. It does not touch the RTMP session: the encoder keeps its stream and simply
     * draws different content on the next frame, which is what makes switching scenes mid-broadcast possible at all.
     *
     * The transition is armed **before** the programme is swapped, so no frame can show the incoming scene alone
     * before the timeline exists. A [SceneTransition.CUT] swaps immediately with nothing to mix.
     */
    fun take(next: SceneState, transition: SceneTransition = SceneTransition.DEFAULT) {
        val previous = programme ?: scene
        if (previous.id == next.id && previous == next) {
            // Taking the scene that is already on air is not a switch, and fading to yourself looks like a glitch.
            this.transition = null
            programme = next
            return
        }
        if (transition == SceneTransition.CUT || transition.durationMs <= 0L) {
            this.transition = null
            programme = next
            return
        }
        this.transition = TransitionTimeline(
            outgoing = previous,
            upcoming = next,
            transition = transition,
            startedAtMillis = SystemClock.elapsedRealtime()
        )
        programme = next
    }

    /**
     * Where the running switch is now, for the compositor — or null when the programme is a single scene.
     *
     * Called once per rendered frame on the render thread. The timeline is cleared as soon as it is over, so a
     * finished transition stops costing the save layer it needs.
     */
    fun currentTransition(): TransitionFrame? {
        val running = transition ?: return null
        val frame = running.frameAt(SystemClock.elapsedRealtime())
        if (frame == null) {
            transition = null
            syncVideoSources()
            return null
        }
        return frame
    }

    /** Stops distinguishing programme from preview — called when a stream ends. */
    fun endProgramme() {
        programme = null
        transition = null
        syncVideoSources()
    }

    /**
     * Pictures decoded from media Uris.
     *
     * Sized by bytes, not entries: a cached 12 MP photo costs far more than a cached thumbnail, and an entry count
     * cannot express that difference.
     */
    private val mediaCache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val decodesInFlight = ConcurrentHashMap.newKeySet<String>()
    private val timerTextCache = ConcurrentHashMap<String, String>()
    private val decoder = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "arcstream-decode").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }
    }

    /** Set once at startup so gallery images can be read. */
    @Volatile
    var resolver: ContentResolver? = null

    @Volatile
    private var applicationContext: Context? = null

    /**
     * The picture for one layer, or null when there is not one yet.
     *
     * Called on the render thread for every visible layer every frame, so it must not decode, read a file or block.
     * A missing image returns null and the compositor draws the layer as empty for that frame; the decode finishes
     * in the background and the following frames have it.
     */
    /** Current source picture aspect for the shared render plan, when a live frame has one. */
    fun sourceAspect(layer: SceneLayer): Float? = when (layer.kind) {
        SceneSourceKind.CAMERA -> CameraCaptureProvider.frame(layer.cameraFacing)?.bitmap?.let {
            it.width.toFloat() / it.height.coerceAtLeast(1)
        }
        SceneSourceKind.VIDEO -> VideoFrameProvider.bitmap(layer.mediaUri)?.let {
            it.width.toFloat() / it.height.coerceAtLeast(1)
        }
        else -> null
    }

    fun layerBitmap(layer: RenderedLayer): Bitmap? = when (layer.layer.kind) {
        SceneSourceKind.SCREEN -> screenFrame()
        SceneSourceKind.IMAGE -> AnimatedImageProvider.bitmap(layer.layer.mediaUri)
            ?: mediaBitmap(layer.layer.mediaUri)
        SceneSourceKind.VIDEO -> VideoFrameProvider.bitmap(layer.layer.mediaUri)
        SceneSourceKind.CAMERA -> CameraCaptureProvider.bitmap(layer.layer.cameraFacing)
        SceneSourceKind.TEXT, SceneSourceKind.CHAT, SceneSourceKind.ALERT, SceneSourceKind.TIMER ->
            cardFor(layer.layer)
    }

    /** The requested non-layer background picture. A captured frame is supplied from the pipeline's per-tick snapshot. */
    fun background(background: SceneBackground): Bitmap? = when (background.mode) {
        BackgroundMode.IMAGE -> mediaBitmap(background.imageUri)
        BackgroundMode.BLUR -> screenFrame()
        else -> null
    }

    /** Monotonic frame counter of the last screen frame handed to a renderer, for diagnostics. */
    @Volatile
    var lastScreenSequence: Long = -1L
        private set

    /**
     * The current capture frame, if it is **current**.
     *
     * Returned as the registry's own bitmap, not a copy: the producer replaces the frame rather than writing into the
     * one it published, and the compositor draws it synchronously inside the same tick, so a copy would cost a
     * full-screen allocation at 30 fps and buy nothing.
     *
     * A frame older than [ScreenCaptureRegistry.STALE_AFTER_MS] is **not** returned. This is the broadcast half of
     * the honesty rule the editor's caption follows: a projection can remain alive while its reader stops delivering,
     * and republishing the last picture forever is a stream that claims to be live footage of a game that has not
     * moved in ten minutes. Refusing the frame makes the compositor draw the background for that source, which is a
     * visible fact — and the pipeline's own diagnostics report the stall.
     */
    private fun screenFrame(): Bitmap? {
        val frame = ScreenCaptureRegistry.frame.value ?: return null
        val age = android.os.SystemClock.elapsedRealtime() - frame.capturedAtMillis
        if (age > ScreenCaptureRegistry.STALE_AFTER_MS) return null
        lastScreenSequence = frame.sequence
        return frame.bitmap
    }

    /**
     * A decoded file, for the framing screen.
     *
     * The framing UI needs the picture synchronously enough to draw it; it is not a render-thread caller, so it can
     * wait a frame or two and must never *trigger* a block. Same cache, so the picture being framed is the picture
     * that will be drawn — not a second decode at a different subsample that would frame the wrong pixels.
     */
    fun mediaForFraming(uri: String): Bitmap? = mediaBitmap(uri)

    private fun mediaBitmap(uri: String?): Bitmap? {
        if (uri.isNullOrBlank()) return null
        mediaCache.get(uri)?.let { return it }
        if (decodesInFlight.add(uri)) {
            // Decoding a gallery photo takes tens of milliseconds; on the render thread that is dropped frames.
            decoder.execute {
                try {
                    decode(uri)?.let { mediaCache.put(uri, it) }
                } finally {
                    decodesInFlight.remove(uri)
                }
            }
        }
        return null
    }

    private fun decode(uri: String): Bitmap? {
        val activeResolver = resolver ?: return null
        val parsed = Uri.parse(uri)
        // Pass one reads only the dimensions, so pass two can decode at a size the composition can actually use:
        // a 12 MP photo decoded whole is 48 MB for pixels that are then scaled down to a 1080-wide box.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        activeResolver.openInputStream(parsed)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = MediaDecodeSizing.sampleSize(bounds.outWidth, bounds.outHeight, MAX_DECODE_EDGE)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return activeResolver.openInputStream(parsed)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, options)
        }
    }

    /**
     * A card for the text-like kinds.
     *
     * These kinds are modelled and positioned but have no live content in this build, so the broadcast draws the same
     * card the editor draws. Drawing nothing would make the stream disagree with the preview; drawing a fabricated
     * message would be worse. The card shows the layer's own label, which is what the user typed.
     */
    private fun cardFor(source: SceneLayer): Bitmap {
        val isTimer = source.kind == SceneSourceKind.TIMER
        val key = if (isTimer) "timer:${source.id}" else "card:${source.kind.name}:${source.label}"
        val text = if (isTimer) {
            timerDisplayText(source.timerStartedAtEpochMs, System.currentTimeMillis())
        } else source.label.ifBlank { source.kind.label }
        val cached = mediaCache.get(key)
        if (cached != null) {
            if (!isTimer || timerTextCache[source.id] == text) return cached
            drawWidgetCard(cached, text)
            timerTextCache[source.id] = text
            return cached
        }
        val bitmap = Bitmap.createBitmap(720, 240, Bitmap.Config.ARGB_8888)
        drawWidgetCard(bitmap, text)
        mediaCache.put(key, bitmap)
        if (isTimer) timerTextCache[source.id] = text
        return bitmap
    }

    private fun drawWidgetCard(bitmap: Bitmap, text: String) {
        val canvas = Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
        val width = bitmap.width.toFloat()
        val height = bitmap.height.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0xFF15171C.toInt()
        canvas.drawRoundRect(RectF(0f, 0f, width, height), 28f, 28f, paint)
        paint.color = 0xFF7BE0C8.toInt()
        canvas.drawRoundRect(RectF(0f, 0f, 10f, height), 5f, 5f, paint)
        paint.color = 0xFFFFFFFF.toInt()
        paint.textSize = if (text.length > 14) 42f else 54f
        paint.isSubpixelText = true
        canvas.drawText(text, 44f, height / 2f + 18f, paint)
    }

    /**
     * Points the holder at the content resolver so a gallery image can be decoded.
     *
     * Called once at startup. A plain object cannot reach a `Context` on its own, and passing one into the render
     * thread would be a leak waiting to happen — the resolver is the only thing the decode path actually needs.
     */
    fun install(context: Context) {
        applicationContext = context.applicationContext
        resolver = context.applicationContext.contentResolver
        syncVideoSources()
    }

    /** Reconciles capture sources after Activity visibility changes. */
    /** Host-owned frozen per-output programmes; included in source lifetime arbitration. */
    var outputScenes: List<SceneState> = emptyList()
        set(value) { field = value; syncVideoSources() }

    fun refreshSources() = syncVideoSources()

    /** Keep decoders and the active camera feed scoped to sources in preview, programme or a transition. */
    private fun syncVideoSources() {
        val context = applicationContext ?: return
        val activeScenes = buildList {
            // When a live programme and the editor contain the same Uri with different loop settings,
            // the on-air scene owns the shared playback clock until it is taken off air.
            programme?.let(::add)
            addAll(outputScenes)
            transition?.let { timeline ->
                add(timeline.outgoing)
                add(timeline.upcoming)
            }
            add(scene)
        }
        val activeTimerIds = activeScenes.flatMap { state ->
            state.sources.asSequence().filter { it.visible && it.kind == SceneSourceKind.TIMER }.map { it.id }.toList()
        }.toSet()
        timerTextCache.keys.retainAll(activeTimerIds)
        val requests = activeScenes.flatMap { state ->
            state.sources.asSequence()
                .filter { it.visible && it.kind == SceneSourceKind.VIDEO && !it.mediaUri.isNullOrBlank() }
                .map { VideoSourceRequest(it.mediaUri!!, it.loop) }
                .toList()
        }.distinctBy { it.uri }
        VideoFrameProvider.sync(context, requests)
        val imageRequests = activeScenes.flatMap { state ->
            state.sources.asSequence()
                .filter { it.visible && it.kind == SceneSourceKind.IMAGE && !it.mediaUri.isNullOrBlank() }
                .map { AnimatedImageRequest(it.mediaUri!!) }
                .toList()
        }.distinctBy { it.uri }
        AnimatedImageProvider.sync(context, imageRequests)
        val cameraRequests = activeScenes.flatMap { state ->
            state.sources.asSequence()
                .filter { it.visible && it.kind == SceneSourceKind.CAMERA }
                .map { CameraSourceRequest(it.id, it.cameraFacing, it.cameraZoom) }
                .toList()
        }.distinctBy { it.layerId }
        CameraCaptureProvider.sync(context, cameraRequests)
    }

    /** Drops decoded pictures when a stream ends, returning the memory to the app. */
    fun release() {
        mediaCache.evictAll()
        decodesInFlight.clear()
        timerTextCache.clear()
    }

    private const val MAX_DECODE_EDGE = 2048
}
