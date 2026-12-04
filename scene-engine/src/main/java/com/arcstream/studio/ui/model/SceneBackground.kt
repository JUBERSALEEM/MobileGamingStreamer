package com.arcstream.studio.ui.model

/**
 * A scene's background, as a first-class compositor layer.
 *
 * ## Why this is not a source
 *
 * In a compositor the background is the **ground the composition sits on**, not one object among many: it
 * cannot be reordered, it cannot be selected on the canvas, and it is the thing that resolves the frame's
 * transparency. Treating it as a source would have made it draggable and deletable, which is a different
 * feature. It is its own small model, rendered first, under everything.
 *
 * ## Modes
 *
 *  - [SOLID] — one colour.
 *  - [GRADIENT] — two stops, a direction, drawn with dithering to avoid banding.
 *  - [IMAGE] — an imported picture, with its own fit, dimming and blur.
 *  - [BLUR] — the broadcast pattern: the live screen capture, scaled to cover, blurred and dimmed, so a
 *    landscape game fills a portrait frame behind a sharp, correctly-proportioned foreground copy.
 *  - [TRANSPARENT] — nothing drawn. Kept because an intermediate composition surface genuinely may be
 *    transparent; the encoder resolves it to [fallback] before the frame leaves, because H.264 over RTMP
 *    carries no alpha channel.
 */
enum class BackgroundMode(val label: String, val detail: String) {
    SOLID("Solid", "One colour"),
    GRADIENT("Gradient", "Two colours, one direction"),
    IMAGE("Image", "A picture behind the scene"),
    BLUR("Blurred capture", "The screen share, filling the frame softly"),
    TRANSPARENT("Transparent", "Nothing behind the scene");
}

/** The eight directions a gradient can run in. Kept coarse on purpose: it is a background, not a paint app. */
enum class GradientDirection(val label: String, val startX: Float, val startY: Float, val endX: Float, val endY: Float) {
    TOP_DOWN("Top to bottom", 0.5f, 0f, 0.5f, 1f),
    BOTTOM_UP("Bottom to top", 0.5f, 1f, 0.5f, 0f),
    LEFT_RIGHT("Left to right", 0f, 0.5f, 1f, 0.5f),
    RIGHT_LEFT("Right to left", 1f, 0.5f, 0f, 0.5f),
    DIAGONAL_DOWN("Diagonal ↘", 0f, 0f, 1f, 1f),
    DIAGONAL_UP("Diagonal ↗", 0f, 1f, 1f, 0f),
    RADIAL("From the centre", 0.5f, 0.5f, 1f, 1f);
}

/**
 * One scene background.
 *
 * Colours are stored as ARGB longs rather than Compose `Color` because this model is data: it is
 * serialised, tested on the JVM and read by the headless renderer, none of which should need a UI toolkit
 * to know what the background looks like.
 */
data class SceneBackground(
    val mode: BackgroundMode = BackgroundMode.SOLID,
    /** Solid colour, and the gradient's first stop. */
    val color: Long = DEFAULT_COLOR,
    /** Gradient's second stop. */
    val color2: Long = DEFAULT_COLOR_2,
    val direction: GradientDirection = GradientDirection.TOP_DOWN,
    /** Imported picture, as a content Uri string. Null means nothing has been picked. */
    val imageUri: String? = null,
    /** How that picture sits in the frame. Fill by default: a background that leaves bars is not a background. */
    val imageFit: LayerFit = LayerFit.FILL,
    /** 0..1 dimming over the image or the blurred capture. Broadcasts are read against a dimmed ground. */
    val dim: Float = 0f,
    /** 0..1 blur radius, mapped to pixels by the renderer's own output size. */
    val blur: Float = 0.55f,
    /** Optional colour wash over a blurred capture, to tie the background to the scene's palette. */
    val tint: Long? = null,
    /** 0..1 strength of that wash. */
    val tintAmount: Float = 0.18f,
    /**
     * What a transparent background resolves to for the encoder.
     *
     * A standard H.264 RTMP stream has no alpha, so "transparent" must become *something* before the frame
     * is published. Black is the honest default for a broadcast canvas; a selected colour is honoured when
     * one is chosen, so transparency never silently becomes arbitrary black over a chosen background.
     */
    val fallback: Long = 0xFF000000
) {
    val usesColour: Boolean get() = mode == BackgroundMode.SOLID || mode == BackgroundMode.GRADIENT

    /** True when the background needs the live capture as its source. */
    val needsCapture: Boolean get() = mode == BackgroundMode.BLUR

    /**
     * The background as the **stream** will draw it.
     *
     * ## Why the preview must not choose these numbers itself
     *
     * The editor's background view used to dim by `dim × 0.75` and wash by `tintAmount × 0.5` while the compositor
     * used the full values, and the two blurs were computed from unrelated formulas — the preview used a mask filter
     * at `blur × 0.06 × shortEdge`, the encoder a downscale-and-up at a different radius. Each of those is a case of
     * the preview showing a different picture from the broadcast, which is exactly what a composer must never do:
     * the user sets a dim of 40 % and the stream delivers 30 %.
     *
     * So the numbers live here, once, and both renderers read them. The preview's job is to *approximate the
     * mechanism* (a mask filter rather than a downsample blur, because a DrawScope cannot afford a scratch bitmap per
     * frame) but never the *strength*.
     */
    val effectiveDim: Float get() = dim.coerceIn(0f, 1f)

    /** The wash's opacity, and its colour, or null when the user has not set one. */
    val effectiveTintAlpha: Float
        get() = if (tint == null) 0f else tintAmount.coerceIn(0f, 1f)

    /**
     * The blur radius, as a fraction of the frame's **short edge**.
     *
     * The encoder blurs a quarter-scale copy and the preview blurs the drawn bitmap, so the two use different
     * mechanisms; they must not use different radii. 0.5 % of the short edge at zero strength up to 8 % at full — at
     * 1080×1920 that is 5 px to 86 px on the 1080 edge, which is "barely" to "a wash of colour".
     */
    val blurRadiusFraction: Float
        get() = 0.005f + 0.075f * blur.coerceIn(0f, 1f)

    companion object {
        const val DEFAULT_COLOR = 0xFF11161F      // the broadcast canvas's own studio dark
        const val DEFAULT_COLOR_2 = 0xFF1E2A3A
        const val WHITE = 0xFFFFFFFF
        const val BLACK = 0xFF000000

        /** Presets offered in the editor: a broadcast palette, not a paint-box. */
        val PRESETS = listOf(
            "Studio" to DEFAULT_COLOR,
            "Ink" to BLACK,
            "Paper" to WHITE,
            "Indigo" to 0xFF1B1B3A,
            "Deep teal" to 0xFF0E2A2A,
            "Plum" to 0xFF2A1030,
            "Slate" to 0xFF2E3440,
            "Warm grey" to 0xFF3A3430
        )
    }
}
