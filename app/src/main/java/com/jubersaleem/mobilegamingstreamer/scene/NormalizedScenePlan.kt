package com.jubersaleem.mobilegamingstreamer.scene

import kotlin.math.cos
import kotlin.math.sin

/** ARCSTREAM-inspired fractional composition contract. Not a persisted format.
 * Pixel/capture/viewport/editor units must never be mixed implicitly.
 * Legacy codecs remain authoritative until a reversible migration is approved.
 */
internal data class SceneFractionBox(val x: Double, val y: Double, val width: Double, val height: Double) {
    init {
        require(listOf(x, y, width, height).all { it.isFinite() })
        require(width in 0.000001..32.0 && height in 0.000001..32.0)
        require(x in -32.0..32.0 && y in -32.0..32.0)
    }
    companion object { val FULL = SceneFractionBox(0.0, 0.0, 1.0, 1.0) }
}

/** Top-left-origin window in the source picture, not a destination rectangle. */
internal data class SceneSourceWindow(val left: Double = 0.0, val top: Double = 0.0,
    val right: Double = 1.0, val bottom: Double = 1.0) {
    init {
        require(listOf(left, top, right, bottom).all { it.isFinite() })
        require(left >= 0.0 && top >= 0.0 && right <= 1.0 && bottom <= 1.0)
        require(right - left >= 0.000001 && bottom - top >= 0.000001)
    }
    val width get() = right - left
    val height get() = bottom - top
}

internal enum class NormalizedSceneKind { SCREEN, TEXT, IMAGE }
internal enum class NormalizedSceneFit { FIT, FILL }

internal data class NormalizedSceneLayer(
    val id: String,
    val kind: NormalizedSceneKind,
    val box: SceneFractionBox,
    val contentAspect: Double,
    val crop: SceneSourceWindow = SceneSourceWindow(),
    val fit: NormalizedSceneFit = NormalizedSceneFit.FIT,
    val rotationDegrees: Double = 0.0,
    val visible: Boolean = true,
    val locked: Boolean = false
) {
    init {
        require(id.isNotBlank())
        require(contentAspect.isFinite() && contentAspect in 0.000001..1000000.0)
        require(rotationDegrees.isFinite())
    }
}

internal data class ScenePixelBox(val left: Double, val top: Double, val width: Double, val height: Double)

/** Geometry only: content/decode/state ownership stays in the existing session. */
internal data class ResolvedNormalizedLayer(
    val id: String, val kind: NormalizedSceneKind,
    val box: ScenePixelBox, val crop: SceneSourceWindow, val rotationDegrees: Double
) {
    /** BL, BR, TL, TR: the existing GL triangle-strip order, Y-down canvas space. */
    fun pixelQuad(): FloatArray {
        val cx = box.left + box.width / 2.0
        val cy = box.top + box.height / 2.0
        val angle = Math.toRadians(rotationDegrees % 360.0)
        val c = cos(angle); val s = sin(angle)
        val points = doubleArrayOf(box.left, box.top + box.height,
            box.left + box.width, box.top + box.height,
            box.left, box.top, box.left + box.width, box.top)
        return FloatArray(8) { index ->
            val offset = index / 2 * 2
            val dx = points[offset] - cx; val dy = points[offset + 1] - cy
            (if (index % 2 == 0) cx + dx * c - dy * s else cy + dx * s + dy * c).toFloat()
        }
    }

    fun ndcQuad(canvasWidth: Int, canvasHeight: Int): FloatArray {
        require(canvasWidth in 1..MAX_SCENE_DIMENSION_PX && canvasHeight in 1..MAX_SCENE_DIMENSION_PX)
        val result = FloatArray(8)
        // Same final conversion used by legacy TEXT/IMAGE GL slots and preview.
        SceneTransformResolve.cornersToNdc(pixelQuad(), canvasWidth, canvasHeight, result)
        return result
    }
}

internal data class NormalizedScenePlan(val width: Int, val height: Int, val layers: List<ResolvedNormalizedLayer>) {
    companion object {
        /** List order is paint order. Lock affects editing only, never visibility. */
        fun resolve(width: Int, height: Int, layers: List<NormalizedSceneLayer>): NormalizedScenePlan {
            require(width in 1..MAX_SCENE_DIMENSION_PX && height in 1..MAX_SCENE_DIMENSION_PX)
            require(layers.map { it.id }.distinct().size == layers.size)
            val resolved = layers.filter { it.visible }.map { layer ->
                val b = layer.box
                var x = b.x * width; var y = b.y * height
                var w = b.width * width; var h = b.height * height
                var crop = layer.crop
                val aspect = layer.contentAspect * crop.width / crop.height
                val boxAspect = w / h
                if (layer.fit == NormalizedSceneFit.FIT) {
                    if (aspect > boxAspect) { val newH = w / aspect; y += (h - newH) / 2; h = newH }
                    else { val newW = h * aspect; x += (w - newW) / 2; w = newW }
                } else if (aspect > boxAspect) {
                    val newWidth = crop.width * boxAspect / aspect
                    val inset = (crop.width - newWidth) / 2
                    crop = crop.copy(left = crop.left + inset, right = crop.right - inset)
                } else {
                    val newHeight = crop.height * aspect / boxAspect
                    val inset = (crop.height - newHeight) / 2
                    crop = crop.copy(top = crop.top + inset, bottom = crop.bottom - inset)
                }
                ResolvedNormalizedLayer(layer.id, layer.kind, ScenePixelBox(x, y, w, h), crop, layer.rotationDegrees)
            }
            return NormalizedScenePlan(width, height, resolved)
        }
    }
}

/** Compose local pointer coordinates are already inverse-transformed by view zoom. */
internal fun normalizedSceneDelta(dx: Float, dy: Float, width: Float, height: Float): Pair<Float, Float> {
    if (!listOf(dx, dy, width, height).all { it.isFinite() } || width <= 0f || height <= 0f) return 0f to 0f
    return dx / width to dy / height
}
