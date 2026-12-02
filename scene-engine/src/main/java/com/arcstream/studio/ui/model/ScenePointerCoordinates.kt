package com.arcstream.studio.ui.model

/**
 * Converts pointer deltas from a canvas node's local pixel coordinates into scene fractions.
 *
 * Compose reports pointer changes in the receiving node's local coordinate space. When that node is
 * inside the canvas' graphics-layer zoom, the coordinates have already been inverse-transformed by
 * the view scale; dividing by the measured frame dimensions therefore keeps edits in scene space at
 * every zoom level and for either canvas aspect. Do not apply the graphics-layer scale a second time.
 */
data class SceneFractionDelta(val x: Float, val y: Float)

object ScenePointerCoordinates {
    fun toSceneFractions(
        localDeltaX: Float,
        localDeltaY: Float,
        frameWidthPx: Float,
        frameHeightPx: Float
    ): SceneFractionDelta {
        if (!localDeltaX.isFinite() || !localDeltaY.isFinite() ||
            !frameWidthPx.isFinite() || !frameHeightPx.isFinite() ||
            frameWidthPx <= 0f || frameHeightPx <= 0f
        ) return SceneFractionDelta(0f, 0f)

        return SceneFractionDelta(localDeltaX / frameWidthPx, localDeltaY / frameHeightPx)
    }
}
