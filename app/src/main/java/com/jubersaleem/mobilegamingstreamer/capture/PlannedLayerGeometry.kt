package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Pre-resolved geometry for one layer of one cached Direct scene plan.
 *
 * This is the pure, device-free half of the plan: how a layer's destination
 * box and fit-placed rectangle become the quad vertices and the scissor
 * rectangle the renderer draws with. The renderer consumes a plan once per
 * frame instead of re-deriving it for every quad — the value never changes
 * between frames of one plan (scene/size/aspect/aspects all invalidate the
 * plan).
 *
 * Geometry parity with the per-frame path is pinned by PlannedLayerGeometryTest.
 */
internal data class PlannedLayerGeometry(
    /** Quad's drawn rectangle (box + placement), output pixels. */
    val left: Float, val top: Float, val right: Float, val bottom: Float,
    /** Scissor from the original axis-aligned box, y flipped for GL (bottom-left origin). */
    val clipX: Int, val clipY: Int, val clipW: Int, val clipH: Int,
    /** True when the scissor is a no-op for the drawn quad (full canvas, axis-aligned). */
    val skipScissor: Boolean
) {
    companion object {
        /**
         * @param boxLeft/boxTop/boxRight/boxBottom the layer's destination box, output pixels.
         * @param width/height the output size.
         * @param placedLeft/placedTop/placedWidth/placedHeight the fit-placed rectangle, relative to the box.
         * @param rotation rotation in degrees, clockwise.
         */
        fun of(boxLeft: Float, boxTop: Float, boxRight: Float, boxBottom: Float,
               width: Int, height: Int,
               placedLeft: Float, placedTop: Float, placedWidth: Float, placedHeight: Float,
               rotation: Float): PlannedLayerGeometry {
            val left = boxLeft + placedLeft
            val top = boxTop + placedTop
            val right = left + placedWidth
            val bottom = top + placedHeight
            val clip = DirectSceneGeometry.clip(boxLeft, boxTop, boxRight, boxBottom, width, height)
            val bounds = clip.width == width && clip.height == height && clip.x == 0 && clip.y == 0
            return PlannedLayerGeometry(
                left = left, top = top, right = right, bottom = bottom,
                clipX = clip.x, clipY = clip.y, clipW = clip.width, clipH = clip.height,
                skipScissor = rotation == 0f && bounds
            )
        }
    }
}
