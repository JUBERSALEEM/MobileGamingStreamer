package com.jubersaleem.mobilegamingstreamer.scene

import com.jubersaleem.mobilegamingstreamer.capture.OutputTransform
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Screen placement is composition, not the phone display's orientation. */
enum class SceneScreenSlot { FULL, TOP, MIDDLE, BOTTOM }
enum class SceneScreenSizing { INHERIT, FIT, WIDTH, HEIGHT, COMPACT, COVER }

data class SceneScreenLayout(
    val slot: SceneScreenSlot = SceneScreenSlot.FULL,
    val sizing: SceneScreenSizing = SceneScreenSizing.INHERIT
) {
    val isLegacy: Boolean get() = slot == SceneScreenSlot.FULL && sizing == SceneScreenSizing.INHERIT
    fun encode(): String = "${slot.name},${sizing.name}"
    companion object {
        fun parse(value: String): SceneScreenLayout? {
            val parts = value.split(',')
            if (parts.size != 2) return null
            return runCatching { SceneScreenLayout(SceneScreenSlot.valueOf(parts[0]),
                SceneScreenSizing.valueOf(parts[1])) }.getOrNull()
        }
    }
}

/** One shared resolver for editor capture background and the production GL viewport.
 * Third edges are derived from the canvas, never from the captured phone's aspect.
 * Width/height modes clip to their slot instead of leaking into adjacent thirds.
 */
internal object SceneScreenLayoutResolver {
    fun slotBounds(layout: SceneScreenLayout, width: Int, height: Int): OutputTransform.Rect {
        require(width > 0 && height > 0)
        val index = when (layout.slot) {
            SceneScreenSlot.TOP -> 0
            SceneScreenSlot.MIDDLE -> 1
            SceneScreenSlot.BOTTOM -> 2
            SceneScreenSlot.FULL -> return OutputTransform.Rect(0, 0, width, height)
        }
        val top = height * index / 3
        return OutputTransform.Rect(0, top, width, height * (index + 1) / 3 - top)
    }

    fun resolve(layout: SceneScreenLayout, sourceWidth: Int, sourceHeight: Int,
        width: Int, height: Int): SceneCapturePlan? {
        if (sourceWidth !in 1..8192 || sourceHeight !in 1..8192 ||
            width !in 1..8192 || height !in 3..8192) return null
        val slot = slotBounds(layout, width, height)
        val sx = slot.width.toDouble() / sourceWidth
        val sy = slot.height.toDouble() / sourceHeight
        val scale = when (layout.sizing) {
            SceneScreenSizing.WIDTH -> sx
            SceneScreenSizing.HEIGHT -> sy
            SceneScreenSizing.COVER -> max(sx, sy)
            SceneScreenSizing.COMPACT -> min(sx, sy) * 0.72
            else -> min(sx, sy)
        }
        val iw = sourceWidth * scale; val ih = sourceHeight * scale
        val ix = slot.left + (slot.width - iw) / 2
        val iy = slot.top + (slot.height - ih) / 2
        val left = max(slot.left.toDouble(), ix)
        val top = max(slot.top.toDouble(), iy)
        val right = min(slot.right.toDouble(), ix + iw)
        val bottom = min(slot.bottom.toDouble(), iy + ih)
        val l = left.roundToInt().coerceIn(slot.left, slot.right - 1)
        val t = top.roundToInt().coerceIn(slot.top, slot.bottom - 1)
        val dest = OutputTransform.Rect(l, t, right.roundToInt().coerceIn(l + 1, slot.right) - l,
            bottom.roundToInt().coerceIn(t + 1, slot.bottom) - t)
        val window = runCatching { SceneSourceWindow(((left - ix) / iw).coerceIn(0.0, 1.0),
            ((top - iy) / ih).coerceIn(0.0, 1.0), ((right - ix) / iw).coerceIn(0.0, 1.0),
            ((bottom - iy) / ih).coerceIn(0.0, 1.0)) }.getOrNull() ?: return null
        return SceneCapturePlan(dest, window, SceneFractionBox(dest.left.toDouble() / width,
            dest.top.toDouble() / height, dest.width.toDouble() / width, dest.height.toDouble() / height))
    }
}
