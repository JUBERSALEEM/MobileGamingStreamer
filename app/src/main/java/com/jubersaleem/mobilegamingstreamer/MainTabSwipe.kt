package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.composed
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import kotlin.math.abs

internal val referenceMainTabs = listOf("STREAM", "SCENES", "ACCOUNTS", "OUTPUT_ENGINEERING", "DIAGNOSTICS")

/** No wraparound; nested Settings pages are not silently replaced by a tab swipe. */
internal fun swipedMainTab(current: String, horizontal: Float): String? {
    val tabs = referenceMainTabs
    val index = tabs.indexOf(current)
    if (index < 0 || !horizontal.isFinite() || horizontal == 0f) return null
    return tabs.getOrNull(index + if (horizontal < 0f) 1 else -1)
}

/** Observe only unclaimed horizontal gestures. Sliders, scene manipulation,
 * nested horizontal selectors and vertical scrolling keep their own gestures.
 */
internal fun Modifier.mainTabSwipe(current: String, enabled: Boolean,
    onSelect: (String) -> Unit): Modifier = composed {
    val select by rememberUpdatedState(onSelect)
    pointerInput(current, enabled) {
        if (!enabled) return@pointerInput
        val threshold = maxOf(64.dp.toPx(), viewConfiguration.touchSlop * 3f)
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.isConsumed) return@awaitEachGesture
            var horizontal = 0f
            var vertical = 0f
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                if (event.changes.size != 1) break
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                // Final observes all child Main-pass decisions: never steal a control's drag.
                if (change.isConsumed) break
                val delta = change.positionChange()
                horizontal += delta.x
                vertical += delta.y
                if (abs(vertical) > viewConfiguration.touchSlop && abs(vertical) > abs(horizontal)) break
                if (!change.pressed) {
                    if (abs(horizontal) >= threshold && abs(horizontal) > abs(vertical) * 1.5f) {
                        swipedMainTab(current, horizontal)?.let(select)
                    }
                    break
                }
            }
        }
    }
}
