package com.arcstream.studio.ui.model

/**
 * Ready-made scene layouts.
 *
 * These are not decorations. Each one is the composition a specific kind of broadcast actually uses,
 * expressed the way a canvas understands it: full-width bands, sources at their own aspect ratios, and
 * a *stage* that is deliberately the biggest object on the frame. That last point is what separates a
 * professional layout from a stack of equal stripes — in every one of these, one element owns the
 * picture and everything else is support around it.
 *
 * The proportions follow how these layouts are built by hand in OBS/Streamlabs:
 *
 *  - a portrait phone frame is 9:16, so a 16:9 camera or screen share can never fill it vertically.
 *    The stage therefore spans the **width** and takes the height its own shape needs, and the space
 *    that leaves is where chat, alerts and the info bar live;
 *  - chat and alerts are *narrow* columns, not wide bars, because a message is short and a bar wastes
 *    the stage;
 *  - the goal / subscriber strip is a thin band at an edge, so it reads as an overlay, not content.
 *
 * Geometry is given as fractions of the canvas, exactly like a layer, so a template lands identically
 * at 1080×1920 and at 720×1280. Slots are filled with the source kinds the app can actually render.
 */
enum class SceneTemplate(
    val id: String,
    val title: String,
    val tagline: String,
    val detail: String
) {

    /** The default: one big stage and a chat column beside it. */
    GAMEPLAY_STAGE(
        id = "gameplay_stage",
        title = "Gameplay + chat",
        tagline = "Big screen share · chat column",
        detail = "Screen share owns the middle of the frame, chat runs down the left edge, a thin " +
            "info bar sits at the bottom. The layout most phone streamers actually use."
    ),

    /** Face + game: the camera is the personality, the game is the context. */
    CAMERA_PLUS_GAME(
        id = "camera_plus_game",
        title = "Camera + game",
        tagline = "Camera stage · game strip",
        detail = "The camera gets the large portion of the frame and the game sits above it, so the " +
            "streamer's face is always readable — the opposite of the usual screen-first layout."
    ),

    /** Two up: talk over slides, or a co-stream. */
    DUAL_PANEL(
        id = "dual_panel",
        title = "Split stage",
        tagline = "Camera + screen, equal halves",
        detail = "Two equal panels stacked vertically with a chat strip and a bottom info band. Good " +
            "for tutorials, co-streams and anything where both feeds matter equally."
    ),

    /** Just chatting: camera large, chat beside, goal bar underneath. */
    JUST_CHATTING(
        id = "just_chatting",
        title = "Just chatting",
        tagline = "Camera · chat · goal bar",
        detail = "Camera takes the top two thirds at its own shape, chat fills the rest, with an alert " +
            "box and a goal strip. The layout a talking stream runs on."
    ),

    /** Tournaments: an overlay-first layout where alerts and a timer own the edges. */
    TOURNAMENT(
        id = "tournament",
        title = "Tournament",
        tagline = "Stage · alerts · timer · chat",
        detail = "Screen share stage with an alert box in the top corner, a timer strip and chat below. " +
            "Built for scrims and community tournaments where the score is the story."
    );

    /**
     * The slots, in placement order, top band first.
     *
     * Every layout is a **cascade of bands that tiles the frame**: each band begins where the previous
     * one ended, so the layout is a partition by construction. That is the fix for "the fields do not
     * fill their regions" — previously every slot carried its own `top`/`height`, so a layout was only
     * right when a dozen numbers happened to add up, and every edit risked a strip of empty canvas.
     *
     * Two kinds of band, because sources are of two kinds:
     *
     *  - [Layout.picture] — a stage that spans the frame. Its height is **derived from its own aspect
     *    ratio**, so a 16:9 screen share across a 9:16 frame is 0.316 of the height: exactly what 16:9
     *    across that width is. It is never stretched into a box that does not match it.
     *  - [Layout.bar] — a row of sources side by side, tiling the band edge to edge. Text (chat, alerts,
     *    timer, score) fills its cell; a picture in a row fills its cell too, and its own content is
     *    fitted inside that box at its native shape, so the region is filled without the media being
     *    distorted.
     *
     * The last band of every layout takes whatever height is left, so the cascade totals exactly 1.
     */
    fun slots(canvas: SceneAspect): List<TemplateSlot> = when (this) {
        // Chat and alerts read across the top, the stage owns the middle, the streamer takes the rest.
        GAMEPLAY_STAGE -> Layout(canvas)
            .bar(SceneSourceKind.CHAT to 0.62f, SceneSourceKind.ALERT to 0.38f, height = 0.10f)
            .picture(SceneSourceKind.SCREEN)
            // The rest of a portrait frame is where the streamer, their logo and the goal strip live:
            // three filled cells rather than one wide empty band with a small tag in it.
            .bar(
                SceneSourceKind.CAMERA to 0.40f,
                SceneSourceKind.IMAGE to 0.24f,
                SceneSourceKind.TEXT to 0.36f,
                labels = listOf("Camera", "Logo", "Info bar")
            )
            .slots

        // The face is the format: a large camera panel beside chat, the game under it, goal at the foot.
        CAMERA_PLUS_GAME -> Layout(canvas)
            .bar(SceneSourceKind.CAMERA to 0.60f, SceneSourceKind.CHAT to 0.40f, height = 0.45f)
            .picture(SceneSourceKind.SCREEN, title = "Game")
            .bar(
                SceneSourceKind.TIMER to 0.28f,
                SceneSourceKind.IMAGE to 0.22f,
                SceneSourceKind.TEXT to 0.50f,
                labels = listOf("Timer", "Logo", "Goal bar")
            )
            .slots

        // Two panels that genuinely share the frame, then the reading furniture underneath.
        DUAL_PANEL -> Layout(canvas)
            .bar(SceneSourceKind.CAMERA to 0.50f, SceneSourceKind.CHAT to 0.50f, height = 0.34f)
            .picture(SceneSourceKind.SCREEN, title = "Screen share")
            .bar(
                SceneSourceKind.ALERT to 0.28f,
                SceneSourceKind.IMAGE to 0.22f,
                SceneSourceKind.TEXT to 0.50f,
                labels = listOf("Alerts", "Logo", "Info bar")
            )
            .slots

        // A talking stream: the face is the picture, chat beside it, the goal closes the frame.
        JUST_CHATTING -> Layout(canvas)
            .bar(SceneSourceKind.CAMERA to 0.58f, SceneSourceKind.CHAT to 0.42f, height = 0.62f)
            .bar(
                SceneSourceKind.ALERT to 0.28f,
                SceneSourceKind.IMAGE to 0.22f,
                SceneSourceKind.TEXT to 0.50f,
                labels = listOf("Alerts", "Logo", "Goal bar")
            )
            .slots

        // Overlays own the edges: the clock and the alert box first, the match, then chat and the score.
        TOURNAMENT -> Layout(canvas)
            .bar(SceneSourceKind.TIMER to 0.34f, SceneSourceKind.ALERT to 0.36f, height = 0.10f)
            .picture(SceneSourceKind.SCREEN, title = "Stage")
            .bar(
                SceneSourceKind.CAMERA to 0.30f,
                SceneSourceKind.IMAGE to 0.20f,
                SceneSourceKind.CHAT to 0.50f,
                labels = listOf("Caster cam", "Sponsor", "Chat")
            )
            .slots
    }
}

/**
 * One source in a template.
 *
 * Geometry is in canvas fractions. [label] is what the source is called on the canvas and in the list,
 * so a template produces a scene that reads like it was built by hand, not a wall of "Image".
 */
data class TemplateSlot(
    val kind: SceneSourceKind,
    val label: String,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float
)

/**
 * A vertical cascade of bands that tiles the canvas exactly.
 *
 * The cascade owns the arithmetic that used to be spread across every slot: a band starts where the
 * previous ended, and the last band is given everything that is left. A template therefore cannot leave
 * an empty strip, and no slot can overlap the next one by being one number wrong.
 */
private class Layout(private val canvas: SceneAspect) {

    private val canvasAspect = canvas.width.toFloat() / canvas.height.toFloat()
    private val out = mutableListOf<TemplateSlot>()

    /** The y where the next band starts: the bottom edge of the last one. */
    private var cursor = 0f

    /** What is still free below the bands already placed, in frame fractions. */
    private val room: Float get() = (1f - cursor).coerceIn(0f, 1f)

    /** The height that makes a source of [aspect] exactly [width] wide. */
    private fun heightFor(width: Float, aspect: Float): Float = width * canvasAspect / aspect

    /**
     * A stage across the whole frame at its own shape.
     *
     * @param height a fixed band height, or null for the height the source's own aspect needs. A stage
     *   is never given more height than its shape can honestly use, because that is what made these
     *   templates look like boxes with air in them.
     */
    fun picture(
        kind: SceneSourceKind,
        aspect: Float = kind.aspect,
        height: Float? = null,
        title: String = kind.label
    ): Layout {
        val natural = heightFor(1f, aspect)
        val band = (height ?: natural).coerceIn(0.02f, room.coerceAtLeast(0.02f))
        val h = minOf(band, natural).coerceAtLeast(0.02f)
        out += TemplateSlot(kind, title, 0f, cursor, 1f, h)
        // The cascade advances by the picture's own height, so the next band starts immediately under
        // it — a stage followed by a bar leaves no seam between them.
        cursor = (cursor + h).coerceIn(0f, 1f)
        return this
    }

    /**
     * A row across the band, tiling it edge to edge.
     *
     * Columns are `kind to share`; the shares are normalised and the last column takes the remainder,
     * so rounding cannot leave a gap at the right edge — the visible defect in the gallery previews.
     *
     * @param height a fixed band height, or null to take the rest of the frame (the closing band).
     */
    fun bar(
        vararg columns: Pair<SceneSourceKind, Float>,
        height: Float? = null,
        /** Names for the cells, in order; unnamed cells fall back to their kind's label. */
        labels: List<String> = emptyList()
    ): Layout {
        val total = columns.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(0.0001f)
        val band = (height ?: room).coerceIn(0.02f, room.coerceAtLeast(0.02f))
        val bandTop = cursor
        var x = 0f
        columns.forEachIndexed { index, column ->
            val w = if (index == columns.lastIndex) 1f - x else column.second / total
            val kind = column.first
            // A cell is filled: the region belongs to the source, and the source's own content is
            // fitted inside it at native shape by the canvas. Widths and heights here are boxes, not
            // pictures, which is why a row has no gaps.
            out += TemplateSlot(
                kind = kind,
                label = labels.getOrElse(index) { kind.label },
                x = x,
                y = bandTop,
                w = w.coerceAtLeast(0.02f),
                h = band
            )
            x += w
        }
        // One advance for the whole row: every column shares the band.
        cursor = (bandTop + band).coerceIn(0f, 1f)
        return this
    }

    /** Slots in placement order. */
    val slots: List<TemplateSlot> get() = out
}
