package com.arcstream.studio.ui.model

/**
 * A layer, resolved for a specific output size.
 *
 * The model stores fractions; a renderer needs pixels. This is that conversion, done **once** per frame for
 * every layer, in one place — so the preview and the encoder cannot disagree about where a source lands. The
 * editor draws with the same plan at preview scale; the encoder draws with it at output scale.
 *
 * Nothing here decides *what* the picture is — only where the box is and how the picture sits in it.
 */
data class RenderedLayer(
    val layer: SceneLayer,
    /** Destination rectangle in output pixels. May extend outside the frame; the frame clips. */
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    /** Rotation in degrees, clockwise, about the box's centre. */
    val rotation: Float,
    /** The shape the picture presents **after** its crop, for fit/fill/stretch. */
    val contentAspect: Float,
    /**
     * The region of the source picture that is drawn, in source fractions.
     *
     * Carried on the resolved layer rather than read from `layer.framing` at draw time so that a renderer's whole
     * geometry — box, shape and window — arrives as one immutable value. A renderer that had to consult the model
     * again could pick up a newer crop halfway through a frame.
     */
    val crop: SourceCrop = SourceCrop.WHOLE
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centreX: Float get() = (left + right) / 2f
    val centreY: Float get() = (top + bottom) / 2f
}

/**
 * Everything a renderer needs to draw one complete frame, resolved from the scene.
 *
 * ## The single composition authority
 *
 * This is the contract between the model and **both** renderers. The editor's Compose preview and the
 * headless encoder renderer both build one of these from the same [SceneState], and neither is allowed to
 * do its own transform maths. That is what makes "what the preview shows is what is broadcast" a structural
 * property rather than a promise: there is only one place where fractions become pixels.
 *
 * The plan is also where a hidden source disappears: [layers] contains only what will actually be drawn, in
 * z-order. A locked source is included — locking protects it from editing, not from being in the shot.
 */
data class SceneRenderPlan(
    /** Output size in pixels. */
    val width: Int,
    val height: Int,
    val background: SceneBackground,
    /** Visible layers, back to front. */
    val layers: List<RenderedLayer>,
    /** Sources that exist but will not be drawn, with the reason — the editor shows these as hidden. */
    val hiddenCount: Int
) {
    val aspect: Float get() = width.toFloat() / height.toFloat()

    companion object {
        /**
         * Resolves a scene for an output size.
         *
         * The conversion is `pixel = fraction × size`. There is no other scaling anywhere: the preview passes
         * its own measured size and gets the same numbers proportionally, which is why a layer at 0.25..0.75
         * occupies the middle half of the preview and of the broadcast.
         */
        fun of(scene: SceneState, width: Int, height: Int, contentAspect: (SceneLayer) -> Float = { it.croppedAspect }): SceneRenderPlan {
            val w = width.coerceAtLeast(2)
            val h = height.coerceAtLeast(2)
            val visible = scene.sources.filter { it.visible }
            val rendered = visible.map { layer ->
                RenderedLayer(
                    layer = layer,
                    left = layer.x * w,
                    top = layer.y * h,
                    right = (layer.x + layer.w) * w,
                    bottom = (layer.y + layer.h) * h,
                    rotation = layer.rotation,
                    contentAspect = contentAspect(layer).takeIf { it.isFinite() && it > 0f } ?: layer.kind.aspect,
                    crop = layer.framing.crop
                )
            }
            return SceneRenderPlan(
                width = w,
                height = h,
                background = scene.background,
                layers = rendered,
                hiddenCount = scene.sources.size - visible.size
            )
        }
    }
}

/**
 * What a live capture is actually doing, judged from its frames rather than from a flag.
 *
 * ## Why this is a value and not a boolean
 *
 * "Is the screen share live?" was answered by `frame != null`, which is true for the last frame the producer ever
 * published — so a projection whose reader had stalled reported itself live for as long as the process lived. A
 * broadcast would then publish one frozen frame and the editor would draw it as a live share. Frame *age* is the
 * only honest input, and it separates the states a user needs to tell apart: never started, starting, live, stalled,
 * and stopped for a reason.
 *
 * Pure and total: given a frame timestamp and a clock it returns a state, so the transitions are unit-testable
 * without a device, a projection or a clock.
 */
enum class LiveState {
    /** No projection has been started for this source. */
    NOT_SHARING,

    /** A projection exists but no frame has arrived yet — the virtual display is still being configured. */
    STARTING,

    /** Frames are arriving within the staleness budget. */
    LIVE,

    /** A projection exists and its last frame is too old to be called live. Picture and status both say so. */
    STALLED,

    /** The projection ended, by the user, the system, or a revoke. */
    STOPPED;

    /** Whether a picture should be drawn from the most recent frame at all. */
    val drawsPicture: Boolean get() = this == LIVE || this == STALLED

    /** The line a source draws on itself. Short, because it is drawn inside a small box. */
    val caption: String
        get() = when (this) {
            NOT_SHARING -> "SCREEN · NOT SHARING"
            STARTING -> "SCREEN · STARTING"
            LIVE -> "SCREEN"
            STALLED -> "SCREEN · FRAME STALLED"
            STOPPED -> "SCREEN STOPPED"
        }
}

/**
 * Classifies a capture from its last frame and why it stopped.
 *
 * [nowMillis] and [frameAtMillis] are both `SystemClock.elapsedRealtime()` — the producer stamps frames with it, and a
 * wall clock would make a device that corrects its time look like it had a two-hour stall.
 */
fun liveStateOf(
    frameAtMillis: Long?,
    stoppedReason: String,
    started: Boolean,
    nowMillis: Long,
    staleAfterMillis: Long = 1500L
): LiveState = when {
    !started -> LiveState.NOT_SHARING
    frameAtMillis == null -> if (stoppedReason.isNotEmpty()) LiveState.STOPPED else LiveState.STARTING
    stoppedReason.isNotEmpty() -> LiveState.STOPPED
    nowMillis - frameAtMillis > staleAfterMillis -> LiveState.STALLED
    else -> LiveState.LIVE
}

/**
 * Where a picture actually lands inside its box, given a fit mode.
 *
 * The renderer needs this because the three modes are different *destination* rectangles, not just different
 * sampling settings: [LayerFit.FIT] letterboxes, [LayerFit.FILL] crops, [LayerFit.STRETCH] distorts. Computing
 * them here keeps the headless renderer and the preview identical, and makes the arithmetic testable.
 *
 * Returned as the source rectangle to draw into the destination box, in **destination** coordinates:
 *  - `left/top` may be negative (the picture overflows the box and is clipped by it);
 *  - `width/height` is the drawn size.
 */
data class FitRect(val left: Float, val top: Float, val width: Float, val height: Float)

object FitMath {

    fun place(
        boxWidth: Float,
        boxHeight: Float,
        contentAspect: Float,
        fit: LayerFit
    ): FitRect {
        if (boxWidth <= 0f || boxHeight <= 0f) return FitRect(0f, 0f, 0f, 0f)
        val safeAspect = if (contentAspect.isFinite() && contentAspect > 0f) contentAspect else boxWidth / boxHeight
        return when (fit) {
            // Distorted to the box: the picture is the box.
            LayerFit.STRETCH -> FitRect(0f, 0f, boxWidth, boxHeight)

            // Whole picture inside the box, centred on the shorter axis.
            LayerFit.FIT -> {
                val boxAspect = boxWidth / boxHeight
                if (safeAspect >= boxAspect) {
                    // Wider than the box: full width, shorter height, centred vertically.
                    val drawnHeight = boxWidth / safeAspect
                    FitRect(0f, (boxHeight - drawnHeight) / 2f, boxWidth, drawnHeight)
                } else {
                    val drawnWidth = boxHeight * safeAspect
                    FitRect((boxWidth - drawnWidth) / 2f, 0f, drawnWidth, boxHeight)
                }
            }

            // Cover: full on the shorter axis, overflow on the other, centred so the crop is even.
            //
            // Note the branch is the mirror of FIT's, and deliberately so. A picture wider than its box is
            // width-limited under FIT (shrink it to fit the width) but *height*-limited under FILL (grow it
            // until the height is covered, and let the width overflow). Writing FILL with FIT's branches
            // produces letterboxing that looks almost right — full width, bars top and bottom — which is
            // exactly the "Fill does not fill" defect, and it is why this is unit tested.
            LayerFit.FILL -> {
                val boxAspect = boxWidth / boxHeight
                if (safeAspect >= boxAspect) {
                    // Wider than the box: cover the height, overflow sideways.
                    val drawnWidth = boxHeight * safeAspect
                    FitRect((boxWidth - drawnWidth) / 2f, 0f, drawnWidth, boxHeight)
                } else {
                    // Taller than the box: cover the width, overflow vertically.
                    val drawnHeight = boxWidth / safeAspect
                    FitRect(0f, (boxHeight - drawnHeight) / 2f, boxWidth, drawnHeight)
                }
            }
        }
    }
}
