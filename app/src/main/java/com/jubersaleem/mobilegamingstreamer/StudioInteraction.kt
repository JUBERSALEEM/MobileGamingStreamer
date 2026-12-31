package com.jubersaleem.mobilegamingstreamer

import android.animation.ValueAnimator
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp

/** Android owns the user's haptic preference. No permission or override flags. */
internal class StudioHaptics(private val view: View) {
    fun click() { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
    fun selection() { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
}

@Composable
internal fun rememberStudioHaptics(): StudioHaptics {
    val view = LocalView.current
    return remember(view) { StudioHaptics(view) }
}

/** Injectable for tests/accessibility hosts; Android's animator scale also gates motion. */
internal val LocalStudioMotionEnabled = compositionLocalOf { true }

@Composable
internal fun studioMotionEnabled(): Boolean = LocalStudioMotionEnabled.current &&
    LocalMgsMotion.current.enabled &&
    (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled())

/** Only the current content tree exists. Rapid page changes cancel the old entrance.
 * No outgoing page, bitmap snapshot, live canvas clone or animation-driven recomposition.
 */
internal fun Modifier.studioPageEntrance(route: String, animateInitial: Boolean = false, allowMotion: Boolean = true): Modifier = composed {
    val enabled = studioMotionEnabled() && allowMotion
    val motion = LocalMgsMotion.current
    var previous by remember { mutableStateOf(if (animateInitial) "" else route) }
    var direction by remember { mutableIntStateOf(0) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(route, enabled, motion.pattern, motion.speed) {
        val changed = previous != route
        direction = StudioMotionPolicy.direction(previous, route)
        previous = route
        if (!enabled || !changed) progress.snapTo(1f)
        else {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(motion.duration(StudioMotionPolicy.PAGE_MS), easing = FastOutSlowInEasing))
        }
    }
    graphicsLayer {
        val remaining = 1f - progress.value
        when (motion.pattern) {
            MgsMotionPattern.FADE -> alpha = .55f + .45f * progress.value
            MgsMotionPattern.SLIDE -> {
                alpha = .88f + .12f * progress.value
                translationX = remaining * (if (direction == 0) 1 else direction) * 40.dp.toPx()
            }
            MgsMotionPattern.RISE -> {
                alpha = .88f + .12f * progress.value
                translationY = remaining * 38.dp.toPx()
            }
            MgsMotionPattern.DEPTH -> {
                alpha = .82f + .18f * progress.value
                scaleX = .94f + .06f * progress.value
                scaleY = .94f + .06f * progress.value
                translationY = remaining * 26.dp.toPx()
            }
            MgsMotionPattern.SPRING -> {
                alpha = .88f + .12f * progress.value
                scaleX = .97f + .03f * progress.value
                scaleY = .97f + .03f * progress.value
                translationY = remaining * 18.dp.toPx()
            }
            MgsMotionPattern.CALM -> {
                alpha = .88f + .12f * progress.value
                translationX = remaining * direction * 28.dp.toPx()
                translationY = if (direction == 0) remaining * 12.dp.toPx() else 0f
            }
        }
    }
}
