package com.arcstream.studio.ui.model

/**
 * How a scene arrives on the broadcast.
 *
 * ## Why this lives in the model and not in the navigation
 *
 * A transition that animates Compose is a transition the viewer never sees. These are applied to the **frames**:
 * the compositor draws the outgoing scene and the incoming one, mixed, and the encoder publishes the mixture. The
 * enum is here so the scene file can carry the user's choice and the pure timeline can be tested without a device.
 *
 * ## Why only these three
 *
 * Each one can be produced by drawing, with no extra frame buffer and no extra codec work:
 *
 *  - [CUT] is the absence of a transition, and is what a broadcaster uses for most switches;
 *  - [FADE] mixes two scenes by drawing the incoming one over the outgoing at increasing alpha;
 *  - [FADE_THROUGH_BLACK] is the same mix against a black field, in two halves.
 *
 * A slide or a wipe needs either a per-frame offscreen buffer at output size (16 MB, twice, every switch) or a
 * second compositing pass per frame, and it is the one thing here that could cost frames on a mid-range phone during
 * a live stream. It is deliberately not implemented rather than shipped as a stub — see the report.
 */
enum class SceneTransition(
    val label: String,
    val detail: String,
    /** How long the switch takes, in milliseconds. Zero means an instant cut. */
    val durationMs: Long
) {
    CUT("Cut", "Instant — no frames are mixed", 0L),
    FADE("Fade", "The new scene dissolves over the old one", 400L),
    FADE_THROUGH_BLACK("Through black", "The old scene fades out, then the new one fades in", 600L);

    companion object {
        val DEFAULT = FADE

        /** Longest a switch may take. A two-second transition is a gag, not a broadcast control. */
        const val MAX_DURATION_MS = 2000L
    }
}

/**
 * One moment of a transition, as what to draw.
 *
 * Pure data, so the compositor does no clock arithmetic and the timeline is testable. [outgoingAlpha] and
 * [incomingAlpha] are both in 0..1; [clearToBlack] says whether the frame must be blacked before the outgoing scene
 * is drawn, which is the difference between a dissolve and a fade through black.
 */
data class TransitionFrame(
    val upcoming: SceneState,
    val outgoing: SceneState,
    val transition: SceneTransition,
    val progress: Float,
    val outgoingAlpha: Float,
    val incomingAlpha: Float,
    val clearToBlack: Boolean
) {
    /** True once the transition has finished and the programme is simply the incoming scene. */
    val isComplete: Boolean get() = progress >= 1f
}

/**
 * The clock of one scene switch.
 *
 * ## Why a timeline instead of a coroutine
 *
 * The encoder renders on its own thread at a fixed cadence. A transition driven by an animation coroutine would
 * advance on the *main* thread's clock, which is exactly the thread that stalls when the user scrolls the source
 * list — and a transition that stops mid-dissolve while frames keep being published is a stream that freezes in
 * front of the audience. This timeline is asked "where are you now?" once per rendered frame, on the render thread,
 * with the same clock the frames use. It cannot fall behind the picture or run ahead of it.
 *
 * A later [take] while one is running simply replaces it: the interrupted transition's current mixture is not
 * snapshotted, because snapshotting needs that extra buffer, and because "the newest instruction wins" is what a
 * broadcaster expects from a second press of the same button.
 */
class TransitionTimeline(
    val outgoing: SceneState,
    val upcoming: SceneState,
    val transition: SceneTransition,
    private val startedAtMillis: Long
) {
    /** Where the switch has got to at [nowMillis], or null once it is over. */
    fun frameAt(nowMillis: Long): TransitionFrame? {
        if (transition == SceneTransition.CUT) return null
        val elapsed = nowMillis - startedAtMillis
        if (elapsed < 0L) {
            // The clock went backwards (a rebase). Treat it as the start rather than emitting a negative progress.
            return TransitionFrame(outgoing, upcoming, transition, 0f, 1f, 0f, clearToBlack = false)
        }
        val duration = transition.durationMs.coerceIn(1L, SceneTransition.MAX_DURATION_MS)
        if (elapsed >= duration) return null
        val progress = (elapsed.toFloat() / duration).coerceIn(0f, 1f)
        return when (transition) {
            SceneTransition.CUT -> null
            SceneTransition.FADE -> TransitionFrame(
                upcoming = upcoming,
                outgoing = outgoing,
                transition = transition,
                progress = progress,
                // The outgoing scene stays fully drawn and the incoming one is laid over it: a dissolve does not dim
                // the picture underneath, it replaces it progressively.
                outgoingAlpha = 1f,
                incomingAlpha = ease(progress),
                clearToBlack = false
            )
            SceneTransition.FADE_THROUGH_BLACK -> {
                // First half: the outgoing scene dims to black. Second half: the incoming scene brightens from it.
                val half = progress <= 0.5f
                TransitionFrame(
                    upcoming = upcoming,
                    outgoing = outgoing,
                    transition = transition,
                    progress = progress,
                    outgoingAlpha = if (half) ease(1f - progress * 2f) else 0f,
                    incomingAlpha = if (half) 0f else ease((progress - 0.5f) * 2f),
                    clearToBlack = true
                )
            }
        }
    }

    private fun ease(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        // Smoothstep. Linear alpha ramps read as a mechanical fade on a video stream, because the eye's response is
        // not linear; this costs two multiplications and removes the visible "pop" at both ends.
        return x * x * (3f - 2f * x)
    }
}
