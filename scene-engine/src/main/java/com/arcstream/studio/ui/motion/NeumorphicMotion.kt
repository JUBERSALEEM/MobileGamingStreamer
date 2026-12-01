package com.arcstream.studio.ui.motion

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/* ==============================================================================================
 * Global motion
 *
 * Every animated surface in the app reads its timing from [LocalArcMotion]. One switch therefore
 * makes the whole product move — or stand still — consistently, instead of each card inventing its
 * own duration. Durations collapse to zero (not to a different curve) when motion is disabled, so
 * layout still settles exactly where it would have.
 * ============================================================================================ */

/**
 * The animation families the app ships.
 *
 * They are genuinely different patterns, not the same fade with different durations: each one
 * declares which direction blocks come from, how far they travel, how deep the motion feels and how
 * a press responds. Every surface reads its pattern from here, so choosing one changes the whole
 * product coherently.
 */
enum class ArcMotionStyle(val label: String, val blurb: String) {
    /** Restrained soft-UI default: short travel from the side, gentle fade, spring press. */
    CALM("Calm", "Short travel · gentle fade"),

    /** Springy physics: overshoot on release, elastic press, slightly further travel. */
    SPRING("Spring", "Overshoot · weighty spring"),

    /** Depth-based: pages scale up from slightly smaller and rise out of the surface. */
    DEPTH("Depth", "Scale + rise · dimensional"),

    /** Lateral: pages slide in from the left or the right, following the direction of travel. */
    SLIDE("Slide", "Left / right page travel"),

    /** Vertical: sheets and pages rise from the bottom, rows drop in from the top. */
    RISE("Rise", "Up / down page travel"),

    /** No movement at all, only opacity — for accessibility and low-end devices. */
    FADE("Fade", "Cross-fade only · no travel");

    companion object {
        /**
         * Legacy key for SPRINGY, which shipped in 0.2.10. Kept so a preference written by that
         * build still resolves to the same pattern instead of silently resetting to Calm.
         */
        fun fromKey(key: String): ArcMotionStyle? =
            entries.firstOrNull { it.name == key }
                ?: if (key == "SPRINGY") SPRING else null

        val default: ArcMotionStyle = CALM
    }
}

/** Which way a swap is travelling, so a forward move and a back move are not the same animation. */
enum class ArcMotionDirection { FORWARD, BACK, NEUTRAL }

@Immutable
data class ArcMotion(
    val enabled: Boolean = true,
    val style: ArcMotionStyle = ArcMotionStyle.CALM,
    /** Multiplier applied to every duration, so the whole app can be slowed down or sped up. */
    val speed: Float = 1f,
    /**
     * Direction of the swap currently being animated. Set by the caller that knows the semantics.
     *
     * Excluded from equality on purpose: it is per-transition metadata, and a directional flag must
     * not look like a settings change to every animation in the tree.
     */
    val direction: ArcMotionDirection = ArcMotionDirection.NEUTRAL
) {
    // Data-class equality would include `direction`; compare only the settings.
    override fun equals(other: Any?): Boolean =
        this === other ||
            (other is ArcMotion && enabled == other.enabled && style == other.style && speed == other.speed)

    override fun hashCode(): Int = 31 * (31 * enabled.hashCode() + style.hashCode()) + speed.hashCode()

    fun scaled(baseMillis: Int): Int =
        if (!enabled) 0 else (baseMillis * speed).roundToInt().coerceAtLeast(1)

    /**
     * Travel depth in pixels, relative to the container dimension. It is small on purpose: at 60 Hz
     * a 220 ms fade with 3.5% of the width of travel reads as movement; anything larger reads as a
     * slide and fights the eye on every tap.
     */
    val travel: Float
        get() = when (style) {
            ArcMotionStyle.CALM -> 0.045f
            ArcMotionStyle.SPRING -> 0.06f
            ArcMotionStyle.DEPTH -> 0.02f
            ArcMotionStyle.SLIDE -> 0.16f
            ArcMotionStyle.RISE -> 0.10f
            ArcMotionStyle.FADE -> 0f
        }

    /** Enter scale for this style. 1f means no scaling at all. */
    val enterScale: Float
        get() = when (style) {
            ArcMotionStyle.CALM -> 0.99f
            ArcMotionStyle.SPRING -> 0.94f
            ArcMotionStyle.DEPTH -> 0.92f
            ArcMotionStyle.SLIDE -> 1f
            ArcMotionStyle.RISE -> 0.98f
            ArcMotionStyle.FADE -> 1f
        }

    /** Where the outgoing page ends up. Back navigation recedes; forward navigation pushes. */
    val exitScale: Float
        get() = when (style) {
            ArcMotionStyle.DEPTH -> 0.93f
            ArcMotionStyle.CALM -> 1.01f
            ArcMotionStyle.SPRING -> 0.96f
            else -> 1f
        }

    val damping: Float
        get() = when (style) {
            ArcMotionStyle.SPRING -> 0.60f
            ArcMotionStyle.DEPTH -> 0.78f
            ArcMotionStyle.RISE -> 0.80f
            else -> 0.86f
        }

    val stiffness: Float
        get() = when (style) {
            ArcMotionStyle.SPRING -> Spring.StiffnessLow
            ArcMotionStyle.DEPTH -> Spring.StiffnessMediumLow
            ArcMotionStyle.RISE -> Spring.StiffnessMediumLow
            else -> Spring.StiffnessMediumLow
        }

    /** Press feedback scale. Clay squashes instead, but both read this depth. */
    val pressScale: Float
        get() = when (style) {
            ArcMotionStyle.SPRING -> 0.955f
            ArcMotionStyle.DEPTH -> 0.975f
            ArcMotionStyle.FADE -> 0.99f
            else -> 0.968f
        }

    /**
     * The motion value handed to a nested swap. Direction is a property of the transition, not of the
     * app, so a page swap must not inherit the direction of the tab swap that contains it.
     */
    fun nested(direction: ArcMotionDirection): ArcMotion = copy(direction = direction)

    /** Press spring response: quick enough to feel attached to the finger at 60 Hz. */
    val pressDamping: Float
        get() = when (style) {
            ArcMotionStyle.SPRING -> 0.55f
            else -> 0.78f
        }
}

/** Baseline durations. One place, so a card can never disagree with its neighbour. */
object ArcMotionDefaults {
    const val PRESS = 110
    const val STATE = 200
    const val SWAP = 240
    const val SHEET = 240
    const val ROW = 260
}

/**
 * The global motion settings.
 *
 * Deliberately a `compositionLocalOf`, not `staticCompositionLocalOf`: the plate is static, but
 * motion is read by every animation in the tree and changes rarely, so scope-local reads are cheap
 * and a change still invalidates only the readers. The value exposes a few derived properties rather
 * than being re-created per frame.
 */
val LocalArcMotion = compositionLocalOf { ArcMotion() }

/**
 * Tween that obeys the global motion switch.
 *
 * `FastOutSlowInEasing` is Compose's 3-point bezier; it is what the platform uses for its own
 * transitions, so app motion stays in the same family as the system's.
 */
@Composable
fun <T> arcTween(
    durationMillis: Int = ArcMotionDefaults.STATE,
    delayMillis: Int = 0
): FiniteAnimationSpec<T> {
    val motion = LocalArcMotion.current
    return tween(
        durationMillis = motion.scaled(durationMillis),
        delayMillis = motion.scaled(delayMillis),
        easing = FastOutSlowInEasing
    )
}

/** Spring that obeys the global motion switch and the chosen style's bounce. */
@Composable
fun <T> arcSpring(
    dampingRatio: Float = LocalArcMotion.current.damping,
    stiffness: Float = LocalArcMotion.current.stiffness
): FiniteAnimationSpec<T> {
    val motion = LocalArcMotion.current
    return if (motion.enabled && motion.style != ArcMotionStyle.FADE) {
        spring(dampingRatio = dampingRatio, stiffness = stiffness)
    } else {
        tween(durationMillis = 0)
    }
}

/**
 * Global visibility animation for conditional rows and cards.
 *
 * The pattern decides the axis: Slide comes in from the side the user is travelling toward, Rise
 * comes up from below, Depth grows with a stronger scale, Calm/Spring settle in place, Fade only
 * cross-fades. Used for every conditional row so the reveal direction is never inconsistent.
 */
@Composable
fun ArcAnimatedVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    expand: Boolean = true,
    content: @Composable AnimatedVisibilityScope.() -> Unit
) {
    val motion = LocalArcMotion.current
    val fadeSpec = arcTween<Float>(ArcMotionDefaults.STATE)
    val growSpec = arcTween<Float>(ArcMotionDefaults.ROW)
    val growSizeSpec = arcTween<IntSize>(ArcMotionDefaults.ROW)
    val outSpec = arcTween<Float>(ArcMotionDefaults.PRESS)
    val outSizeSpec = arcTween<IntSize>(ArcMotionDefaults.PRESS)
    val offsetSpec = arcTween<IntOffset>(ArcMotionDefaults.ROW)
    val popSpec = arcSpring<Float>()
    val fromRight = motion.direction == ArcMotionDirection.FORWARD

    val enter = fadeIn(animationSpec = fadeSpec) +
        scaleIn(initialScale = motion.enterScale, animationSpec = popSpec) +
        when (motion.style) {
            ArcMotionStyle.SLIDE -> slideInHorizontally(animationSpec = offsetSpec) { w ->
                (w * motion.travel).roundToInt() * if (fromRight) 1 else -1
            }
            ArcMotionStyle.RISE -> slideInVertically(animationSpec = offsetSpec) { it / 5 }
            ArcMotionStyle.FADE -> EnterTransition.None
            else -> if (expand) {
                expandVertically(animationSpec = growSizeSpec, expandFrom = Alignment.Top)
            } else {
                EnterTransition.None
            }
        }

    val exit = fadeOut(animationSpec = outSpec) +
        scaleOut(targetScale = motion.enterScale, animationSpec = outSpec) +
        when (motion.style) {
            ArcMotionStyle.SLIDE -> ExitTransition.None
            ArcMotionStyle.FADE -> ExitTransition.None
            else -> if (expand) {
                shrinkVertically(animationSpec = outSizeSpec, shrinkTowards = Alignment.Top)
            } else {
                ExitTransition.None
            }
        }

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = enter,
        exit = exit,
        content = content
    )
}

/**
 * Global content swap used by every tab / sub-tab / page switch.
 *
 * Two rules make it read correctly rather than merely move:
 *
 * 1. **Direction.** Forward moves push the new page in from the right while the old one drifts left;
 *    back moves do the exact inverse. Callers say which, via [direction].
 * 2. **Painting order.** The incoming content is drawn *above* the outgoing one. Without this the
 *    arriving page is slid underneath the page that is still on screen, which looks like a glitch
 *    rather than a transition.
 */
@Composable
fun <T> ArcCrossfade(
    targetState: T,
    modifier: Modifier = Modifier,
    label: String = "arcCrossfade",
    direction: ArcMotionDirection = ArcMotionDirection.FORWARD,
    content: @Composable (T) -> Unit
) {
    val motion = LocalArcMotion.current
    // Specs are resolved in the composable scope: transitionSpec is not a composable lambda, so it
    // can only consume values that were already read here.
    val fadeInSpec = arcTween<Float>(ArcMotionDefaults.SWAP)
    val enterOffsetSpec = arcTween<IntOffset>(ArcMotionDefaults.SWAP)
    val exitOffsetSpec = arcTween<IntOffset>(ArcMotionDefaults.PRESS)
    val fadeOutSpec = arcTween<Float>(ArcMotionDefaults.PRESS)
    val popSpec = arcSpring<Float>()
    val style = motion.style
    val travel = motion.travel
    val sign = if (direction == ArcMotionDirection.BACK) -1 else 1

    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        transitionSpec = {
            val enter: EnterTransition = fadeIn(animationSpec = fadeInSpec) +
                scaleIn(initialScale = motion.enterScale, animationSpec = popSpec) +
                when (style) {
                    ArcMotionStyle.SLIDE -> slideInHorizontally(animationSpec = enterOffsetSpec) { w ->
                        (w * travel).roundToInt() * sign
                    }
                    ArcMotionStyle.RISE -> slideInVertically(animationSpec = enterOffsetSpec) { h ->
                        (h * travel).roundToInt()
                    }
                    ArcMotionStyle.DEPTH -> slideInVertically(animationSpec = enterOffsetSpec) { h ->
                        (h * travel * 2f).roundToInt()
                    }
                    ArcMotionStyle.CALM -> slideInHorizontally(animationSpec = enterOffsetSpec) { w ->
                        (w * travel).roundToInt() * sign
                    }
                    ArcMotionStyle.FADE -> EnterTransition.None
                    ArcMotionStyle.SPRING -> EnterTransition.None
                }

            val exit: ExitTransition = fadeOut(animationSpec = fadeOutSpec) +
                scaleOut(targetScale = motion.exitScale, animationSpec = fadeOutSpec) +
                when (style) {
                    ArcMotionStyle.SLIDE -> slideOutHorizontally(animationSpec = exitOffsetSpec) { w ->
                        -(w * travel * 0.45f).roundToInt() * sign
                    }
                    ArcMotionStyle.CALM -> slideOutHorizontally(animationSpec = exitOffsetSpec) { w ->
                        -(w * travel * 0.7f).roundToInt() * sign
                    }
                    ArcMotionStyle.RISE -> slideOutVertically(animationSpec = exitOffsetSpec) { h ->
                        -(h * travel * 0.6f).roundToInt()
                    }
                    ArcMotionStyle.DEPTH -> slideOutVertically(animationSpec = exitOffsetSpec) { h ->
                        -(h * travel).roundToInt()
                    }
                    else -> ExitTransition.None
                }

            // AnimatedContent draws the outgoing content above the incoming one by default, which
            // makes an arriving page slide underneath the one it is replacing and reads as a glitch
            // instead of a transition. Wrapping the transition in a content transform with a higher
            // target z-index puts the new page on top, which is what the directions assume.
            ContentTransform(
                targetContentEnter = enter,
                initialContentExit = exit,
                targetContentZIndex = 1f,
                // No size animation: the outgoing and incoming pages are both full-height, and
                // animating the container between two heights forces a remeasure of every child on
                // every frame of the swap. That remeasure is the most expensive part of a page change.
                sizeTransform = null
            )
        },
        label = label
    ) { state -> content(state) }
}

private const val DEFAULT_PRESS_SCALE = 0.965f

/**
 * Tactile spring pop when pressed vs released (Neumorphism).
 *
 * Callers that need a specific depth (e.g. a carved well) pass it explicitly; everything else
 * inherits the global style's press depth.
 */
@Composable
fun rememberPressPopScale(
    interactionSource: InteractionSource,
    pressedScale: Float = DEFAULT_PRESS_SCALE,
    idleScale: Float = 1f
): Float {
    val isPressed by interactionSource.collectIsPressedAsState()
    val motion = LocalArcMotion.current
    val depth = if (pressedScale != DEFAULT_PRESS_SCALE) pressedScale else motion.pressScale
    val scale by animateFloatAsState(
        targetValue = if (isPressed) depth else idleScale,
        animationSpec = arcSpring(dampingRatio = motion.pressDamping),
        label = "pressPopScale"
    )
    return scale
}

/**
 * Squishy clay deformation on press (Claymorphism): slight horizontal expansion + vertical squash
 * with elastic spring bounce-back on release.
 */
@Composable
fun rememberClaySquashScale(
    interactionSource: InteractionSource
): Pair<Float, Float> {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleX by animateFloatAsState(
        targetValue = if (isPressed) 1.022f else 1f,
        animationSpec = arcSpring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "claySquashX"
    )
    val scaleY by animateFloatAsState(
        targetValue = if (isPressed) 0.955f else 1f,
        animationSpec = arcSpring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "claySquashY"
    )
    return scaleX to scaleY
}

/**
 * Gentle ambient floating motion for studio badges, dock or hero emblems.
 */
@Composable
fun rememberAmbientFloatOffset(
    amplitudeY: Dp = 4.dp,
    amplitudeX: Dp = 0.dp,
    durationMillis: Int = 3200
): IntOffset {
    val transition = rememberInfiniteTransition(label = "ambientFloat")
    val phase by transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMillis, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "floatPhase"
    )
    val yPx = (amplitudeY.value * phase).roundToInt()
    val xPx = (amplitudeX.value * phase).roundToInt()
    return IntOffset(x = xPx, y = yPx)
}

/**
 * Subtle continuous rotation or pulse for live/status indicators.
 */
@Composable
fun rememberLivePulseAlpha(
    minAlpha: Float = 0.45f,
    maxAlpha: Float = 1f,
    durationMillis: Int = 1100
): Float {
    val transition = rememberInfiniteTransition(label = "livePulse")
    val alpha by transition.animateFloat(
        initialValue = minAlpha,
        targetValue = maxAlpha,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "livePulseAlpha"
    )
    return alpha
}

/**
 * Smooth pill switch thumb position & active tint progress.
 */
@Composable
fun rememberPillSwitchMotion(
    checked: Boolean,
    travelDistance: Dp = 20.dp
): Pair<Dp, Float> {
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) travelDistance else 0.dp,
        animationSpec = arcSpring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "pillThumbOffset"
    )
    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = arcTween(durationMillis = ArcMotionDefaults.STATE),
        label = "pillSwitchProgress"
    )
    return thumbOffset to progress
}

/**
 * The scroll motion for list pages: each row rises into place as it arrives, and eases back as it leaves.
 *
 * A long list on a phone is read by throwing it and stopping; the cards that were off-screen used to
 * simply appear at full opacity the instant they were measured, which reads as a jolt at the bottom of a
 * flick. This is the small amount of weight that fixes it: a row fades and lifts in from the direction of
 * travel, over the same global clock as every other animation, and is **skipped entirely** when motion is
 * reduced.
 *
 * Deliberately not a scale. A scaling card in a list re-rasterises its four inner shadows and its clip on
 * every frame, which is the corner shimmer this engine spent a build removing; a translation and an alpha
 * are free.
 */
@Composable
fun Modifier.arcListItem(index: Int): Modifier {
    val motion = LocalArcMotion.current
    if (!motion.enabled) return this
    val enter = remember(index) { Animatable(0f) }
    // The spec is built here, in the composable pass, because `arcSpring` reads `LocalArcMotion` and
    // cannot be called from inside an effect. Spring is the ballistic feel the scroll needs — so does the
    // stagger — but a non-ballistic style gets the plain tween the rest of the app uses for it.
    val spec = if (motion.style == ArcMotionStyle.FADE) {
        tween<Float>(durationMillis = motion.scaled(ArcMotionDefaults.SWAP))
    } else {
        spring<Float>(dampingRatio = 0.82f, stiffness = Spring.StiffnessLow)
    }
    // The effect is launched from a composable scope and the read happens **inside** the graphics layer,
    // so the row recomposes on the clock rather than once.
    LaunchedEffect(index) {
        // A short stagger so a screenful arriving together reads as a cascade rather than a blink, but
        // capped: the eighth card must not wait 400 ms for its turn.
        kotlinx.coroutines.delay(index.coerceAtMost(8) * 28L)
        // The spec is resolved in the composable above and passed in, because `arcSpring` is itself a
        // composable — calling it from inside the effect is a composable call from a non-composable scope.
        enter.animateTo(1f, spec)
    }
    val rise = 18.dp
    return this.graphicsLayer {
        val progress = enter.value
        alpha = progress
        // Rise from 18dp below, in the direction a finger throws the list.
        translationY = (1f - progress) * rise.toPx()
    }
}

/**
 * Staggered entrance pop + rise for cards and pill rows.
 */
@Composable
fun StaggeredPillEntrance(
    visible: Boolean = true,
    delayMillis: Int = 0,
    content: @Composable () -> Unit
) {
    val motion = LocalArcMotion.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(
            animationSpec = arcTween(durationMillis = ArcMotionDefaults.SWAP, delayMillis = delayMillis)
        ) + slideInVertically(
            animationSpec = arcSpring(dampingRatio = 0.78f, stiffness = Spring.StiffnessLow),
            initialOffsetY = { it / 4 }
        ) + scaleIn(
            initialScale = 0.96f,
            animationSpec = arcSpring(dampingRatio = 0.76f)
        ),
        exit = fadeOut(animationSpec = arcTween(durationMillis = ArcMotionDefaults.PRESS)) +
            scaleOut(targetScale = 0.96f, animationSpec = arcTween(durationMillis = ArcMotionDefaults.PRESS)),
        label = if (motion.enabled) "staggerIn" else "staggerOff",
        content = { content() }
    )
}

/**
 * The app's one popup surface: scrim, sheet, drag-to-dismiss, open and close animation.
 *
 * ## Why this was rewritten
 *
 * The previous implementation described the sheet's position twice. Its *open* and *close* were an
 * `AnimatedVisibility` with a slide, while its *drag* was a separate `animateFloatAsState` on the same
 * axis. Three things followed from that, and all three were reported:
 *
 *  - the close ran on mixed clocks (`fadeOut` at 110 ms, slide at 240 ms), so the sheet faded out long
 *    before it had travelled anywhere — it read as *disappearing* rather than closing;
 *  - the drag offset and the exit slide were different numbers feeding the same edge, so a released
 *    drag jumped before it continued;
 *  - the scrim was driven by the `visible` flag, so it snapped to transparent in one frame instead of
 *    leaving with the sheet.
 *
 * Now there is exactly **one** number: the sheet's vertical offset. Opening, closing, a drag in
 * progress and a released drag are all the same value, and the scrim's opacity is derived from it.
 * That is what makes the close look like a close: the sheet leaves the bottom of the screen at the
 * speed it was thrown, and the dimming behind it goes with it.
 *
 * Dismissal is also possible in two ways, which a phone user expects:
 *
 *  - **drag** past 18% of the sheet (or a decisive flick), which continues from wherever the finger
 *    left it — no restart, no jump;
 *  - **tap** the scrim, the close control or a sheet action — which animates the same travel.
 */
@Composable
fun ArcPopupOverlay(
    visible: Boolean,
    onDismiss: () -> Unit,
    /**
     * Whether this surface is the one the user is interacting with.
     *
     * Two overlays can be on screen at once — a clause over its document, a document over Settings —
     * and each has its own drag recogniser on the same pixels as the one behind it. Without this flag
     * both would move at once. Only the top surface answers the gesture and takes the taps; the ones
     * underneath stay still and keep their state.
     */
    active: Boolean = true,
    /**
     * Whether a downward pull belongs to this card.
     *
     * A long document scrolls. While its body is anywhere but the top, a downward drag must scroll the
     * text back up, not drag the whole card off the screen — that is what makes a list feel like a list.
     * The owner passes `false` in exactly that state, and the gesture stands down; once the list is at
     * its top the pull is the card's again.
     */
    pullEnabled: Boolean = true,
    /**
     * Whether a **downward** pull belongs to the card at all, as opposed to its scrollable body.
     *
     * This is the flag a sheet with its own scrolling content must pass `false` while that content is
     * not at its top. There is a structural reason it cannot be inferred here: the card's drag
     * recogniser sits *above* the content in the tree, so it sees every vertical drag before the
     * inner `verticalScroll` does — and because it consumes the change, the inner scroll never moves.
     * A tall sheet was therefore undraggable-to-close *and* unscrollable, which is exactly the
     * "can't scroll, can't close" report on Add destination.
     *
     * Upward drags are never the card's: they always belong to the content, so a sheet stays
     * scrollable even while this is `true`.
     */
    dragEnabled: Boolean = true,
    /**
     * Whether this surface paints the dimming behind its card.
     *
     * A sheet is a question asked about a screen you can still see, so it dims what is behind it. A
     * **page** is not a question — it is the screen — and dimming a page is what made the scene editor
     * look ghosted: a grey veil over the canvas that read as a disabled layer on top of the view the
     * user was trying to edit. The owner passes `false` for pages. The overlay, its card and its
     * dismissal all stay exactly as they are; only the veil is gone, and with it the scrim tap that
     * used to be the only way out of the "ghost".
     */
    scrimVisible: Boolean = true,
    sheetContent: @Composable () -> Unit
) {
    val motion = LocalArcMotion.current
    val scope = rememberCoroutineScope()

    /**
     * The animated half of the sheet's position, in pixels below its resting place.
     *
     * Nothing else in this component animates position. Opening, closing and the settle after a
     * released drag are all this one value, which is what stops the close from looking like a
     * disappearance: there is no second, faster clock to fade it out before it has moved.
     */
    val anim = remember { Animatable(0f) }
    /** The live finger offset, added to [anim]. Kept separate so a drag never allocates a coroutine. */
    var dragY by remember { mutableFloatStateOf(0f) }
    /**
     * How far the content itself is scrolled from its top.
     *
     * Reported by a sheet whose body scrolls (see [ArcSheetOffset]). It is the piece information that
     * cannot live in the overlay: only the content knows where its own scroll is. With it, the pull is
     * split correctly at every moment — a downward drag scrolls the body home first, and only once it
     * is home does the same drag move the card, with no state for the caller to keep in sync.
     */
    val bodyOffset = remember { mutableIntStateOf(0) }
    /**
     * The body's own `ScrollState`, when it has one.
     *
     * The card owns the vertical drag over its whole surface — that is what makes "swipe down anywhere
     * on the card" work instead of only from a handle at the top edge. Owning it means the inner
     * `verticalScroll` never sees the gesture, so the card has to *hand it back*: a downward pull while
     * the body is scrolled down is forwarded here, which is the same movement the inner scroll would
     * have made. Short drag = close, long drag = scroll then close, and the boundary between them is
     * simply where the body happens to be.
     */
    var sheetScroll by remember { mutableStateOf<ScrollState?>(null) }
    /** Whether the current drag has been handed to [sheetScroll]. Reset on every new touch. */
    var bodyScrollOwnsDrag by remember { mutableStateOf(false) }
    /** Whether the sheet is in composition. It outlives `visible` so the exit can be watched. */
    var present by remember { mutableStateOf(false) }
    /** The sheet's measured height; the drag threshold is a fraction of it, never of the screen. */
    var sheetHeight by remember { mutableIntStateOf(0) }

    val enterSpec = arcSpring<Float>(dampingRatio = motion.damping)
    // A spring on the way out overshoots the bottom edge and comes back, which reads as indecision.
    // Leaving is monotonic and quick; only a released drag carries the finger's momentum.
    val exitSpec = arcTween<Float>(durationMillis = ArcMotionDefaults.SHEET)
    val settleSpec = arcSpring<Float>(dampingRatio = motion.damping, stiffness = motion.stiffness)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Travel is the **screen**, not the sheet. A sheet whose content is as tall as the window would
        // otherwise only have its own height to move by, and would still be half on screen at the end
        // of its exit. The container's full height is the one distance that always clears the screen.
        val travel = constraints.maxHeight.toFloat()

        LaunchedEffect(visible, travel) {
            if (travel <= 0f) return@LaunchedEffect
            if (visible) {
                if (!present) {
                    present = true
                    // Only a sheet entering from nothing starts below the bottom edge. A sheet that was
                    // already on screen — reopened during its own exit — continues from where it is, so
                    // a quick dismiss-then-open reads as one movement instead of a drop and a rise.
                    if (anim.value <= 0.5f) anim.snapTo(travel)
                    dragY = 0f
                }
                anim.animateTo(0f, enterSpec)
            } else if (present) {
                // Already gone (a drag carried it off): no second travel, or it would flash back.
                if (anim.value + dragY < travel - 1f) {
                    anim.snapTo(anim.value + dragY)
                    dragY = 0f
                    anim.animateTo(travel, exitSpec)
                }
                present = false
                dragY = 0f
                anim.snapTo(0f)
            }
        }

        if (!present) return@BoxWithConstraints

        // One derived value used by every part of the animation, including the scrim. The live drag is
        // added here rather than written into the animated value, so a finger movement never starts a
        // coroutine and never fights the animation for the same state.
        val rendered = (anim.value + dragY).coerceIn(0f, travel)
        val shown = if (travel <= 0f) 1f else (1f - rendered / travel).coerceIn(0f, 1f)

        // The dimming behind the sheet leaves *with* the sheet instead of snapping away in one frame.
        if (scrimVisible) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = shown * 0.46f }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(color = androidx.compose.ui.graphics.Color(0xFF0C1824))
                }
            }

            // Tap-outside to dismiss. Only the top surface takes it, and it never swallows the sheet's
            // own touches: the sheet is drawn over this box.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = active && shown > 0.5f,
                        onClick = onDismiss
                    )
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset { IntOffset(0, (anim.value + dragY).coerceIn(0f, travel).roundToInt()) }
                // The sheet's own height, for the dismissal threshold only.
                .onSizeChanged { if (it.height > 0) sheetHeight = it.height }
                // Swipe down to close — attached here, once, for every sheet in the app, because every
                // sheet in the app is presented by this overlay. A sheet cannot forget it.
                // The gesture is attached to the sheet's own box, so a drag that starts on the sheet
                // moves the sheet and a drag that starts on the scrim does not.
                .pointerInput(visible, active, pullEnabled, dragEnabled) {
                    if (!visible || !active || !pullEnabled || !dragEnabled) return@pointerInput
                    var velocity = 0f
                    detectVerticalDragGestures(
                        onDragStart = {
                            velocity = 0f
                            bodyScrollOwnsDrag = false
                            // The finger takes over from whatever the animation was doing.
                            scope.launch { anim.stop() }
                        },
                        onDragCancel = {
                            velocity = 0f
                            scope.launch {
                                anim.snapTo(anim.value + dragY)
                                dragY = 0f
                                anim.animateTo(0f, settleSpec)
                            }
                        },
                        onDragEnd = {
                            val distance = (anim.value + dragY).coerceIn(0f, travel)
                            // Two ways to commit, both of them things a thumb already does: pull it
                            // most of the way down, or throw it. A slow pull that stops short springs
                            // back to rest and leaves the sheet where it was.
                            val threshold = if (sheetHeight > 0) sheetHeight * DISMISS_FRACTION else travel * 0.1f
                            val passed = distance > threshold || velocity > FLICK
                            scope.launch {
                                // Continue from wherever the finger left it — the settle must not
                                // restart from the top, which is what made a released drag jump.
                                anim.snapTo(distance)
                                dragY = 0f
                                anim.animateTo(if (passed) travel else 0f, settleSpec)
                                // Pulled off the bottom of the screen and let go: that is a close, and
                                // it calls the same callback the card's own Done button calls. The
                                // gesture and the button are one action with two routes.
                                if (passed) onDismiss()
                            }
                        }
                    ) { change, dragAmount ->
                        // A downward drag that starts while the body is scrolled away from its top
                        // belongs to the **body**, not to the card: it scrolls the text home. Inside a
                        // drag this is a one-way door — once any part of the pull has scrolled the body,
                        // the same gesture keeps scrolling rather than being re-read as a dismissal
                        // halfway down, which is what made a long document feel like it was fighting the
                        // finger.
                        if (dragAmount > 0f && bodyOffset.intValue > 0) {
                            bodyScrollOwnsDrag = true
                            // `scrollBy` is not called from the pointer pass synchronously; it needs a
                            // coroutine, and the scroll state applies it on its own clock. Nothing is
                            // consumed here, so the finger keeps ownership of the gesture either way.
                            val target = sheetScroll
                            if (target != null) scope.launch { target.scrollBy(-dragAmount) }
                            return@detectVerticalDragGestures
                        }
                        change.consume()
                        // Downward only: an upward drag belongs to the sheet's own scrolling content.
                        velocity = velocity * 0.7f + dragAmount * 0.3f
                        dragY = (dragY + dragAmount).coerceAtLeast(0f)
                    }
                }
        ) {
            CompositionLocalProvider(
                LocalArcSheetOffset provides bodyOffset,
                LocalArcSheetScroll provides { state -> sheetScroll = state }
            ) {
                sheetContent()
            }
        }
    }
}

/**
 * The scroll offset of the sheet's own body, for a sheet whose content scrolls.
 *
 * A sheet taller than the card attaches [Modifier.arcSheetOffset] to its scrolling column. The
 * overlay can then tell where the body is, and splits a downward pull the way a hand expects:
 * the body scrolls home first, and only when it is home does the same drag start moving the card.
 *
 * The default reports 0, so every sheet that does not scroll keeps the old behaviour exactly.
 */
val LocalArcSheetOffset = compositionLocalOf<MutableIntState?> { null }

/**
 * How a sheet hands its scrollable body to the overlay.
 *
 * The overlay owns the vertical drag across the whole card, so an inner `verticalScroll` never receives
 * the gesture. That is deliberate — it is what makes a pull work anywhere on the card instead of only
 * from the top edge — but it means the overlay must be able to *drive* the body when the body is the
 * thing that should move. This is that channel: a sheet registers its scroll state, and the overlay
 * forwards short downward pulls to it.
 */
val LocalArcSheetScroll = compositionLocalOf<(ScrollState) -> Unit> { {} }

/**
 * Register this scrollable body with the overlay presenting it.
 *
 * Every long sheet already calls [Modifier.arcSheetOffset] to report its position; this registers the
 * state itself, in the same call, so a sheet cannot do one without the other.
 */
@Composable
private fun rememberSheetScrollRegistration(state: ScrollState) {
    val register = LocalArcSheetScroll.current
    LaunchedEffect(register, state) { register(state) }
}

/**
 * Report this scrollable content's offset to the overlay presenting it.
 *
 * Opt-in on purpose: a sheet that does not call it keeps the immediate-pull behaviour, which is right
 * for content that does not scroll. Only a sheet that can scroll needs the split, because only it can
 * be the one whose drags are being eaten by the card's recogniser.
 */
fun Modifier.arcSheetOffset(state: ScrollState): Modifier = composed {
    val report = LocalArcSheetOffset.current
    if (report != null) {
        // One `Int` per scroll tick, for this one scroll state, for as long as the sheet is composed.
        LaunchedEffect(report, state) {
            snapshotFlow { state.value }.collect { report.intValue = it }
        }
    }
    // And the state itself, so the card can drive this body when a downward pull belongs to it.
    rememberSheetScrollRegistration(state)
    this
}

/** How far the sheet must be dragged before releasing closes it. */
private const val DISMISS_FRACTION = 0.18f

/** Downward speed, in pixels per event, that counts as a flick rather than a pull. */
private const val FLICK = 6f
