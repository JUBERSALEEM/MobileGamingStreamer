package com.jubersaleem.mobilegamingstreamer

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Deliberate long downward swipe anywhere in the popup, including scroll content.
 * Short scrolling, horizontal sliders and multitouch never trigger dismissal.
 * Dismisses UI only; never maps the gesture to a streaming stop action.
 */
internal fun Modifier.dismissOnLongDownSwipe(onDismiss: () -> Unit): Modifier = composed {
    val dismiss by rememberUpdatedState(onDismiss)
    pointerInput(Unit) {
        val threshold = 150.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.size != 1) break
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                val delta = change.position - down.position
                if (abs(delta.x) > viewConfiguration.touchSlop && abs(delta.x) > abs(delta.y)) break
                if (isDeliberatePopupDismiss(delta.x, delta.y, threshold,
                        change.uptimeMillis - down.uptimeMillis)) {
                    change.consume()
                    dismiss()
                    break
                }
                if (!change.pressed) break
            }
        }
    }
}

/** Shared entrance only; state and validation remain with the dialog owner. */
internal fun Modifier.studioPopupEntrance(): Modifier = composed {
    val motion = studioMotionEnabled()
    val config = LocalMgsMotion.current
    var entered by remember { mutableStateOf(!motion) }
    LaunchedEffect(Unit) { entered = true }
    val fraction by animateFloatAsState(if (entered) 1f else 0f,
        tween(config.duration(StudioMotionPolicy.duration(motion, popup = true))),
        label = "studioPopupEntrance")
    graphicsLayer {
        val remaining = 1f - fraction
        alpha = fraction
        when (config.pattern) {
            MgsMotionPattern.FADE -> Unit
            MgsMotionPattern.SLIDE -> translationX = remaining * 36.dp.toPx()
            MgsMotionPattern.SPRING, MgsMotionPattern.DEPTH -> {
                scaleX = .94f + .06f * fraction
                scaleY = .94f + .06f * fraction
                translationY = remaining * 32.dp.toPx()
            }
            else -> translationY = remaining * 42.dp.toPx()
        }
    }
}

/** Pixel-density independent policy: caller supplies its 150dp threshold in pixels. */
internal fun isDeliberatePopupDismiss(dx: Float, dy: Float, threshold: Float, elapsedMs: Long): Boolean =
    dy >= threshold && dy > abs(dx) * 1.8f && elapsedMs >= 280L
