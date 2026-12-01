package com.jubersaleem.mobilegamingstreamer.scene

import kotlin.math.abs

/** In-memory bridge only. Never writes the versioned scene store.
 * Receives an ALREADY RESOLVED quad, so legacy anchors, intrinsic image/text
 * sizes, margins and static transforms are not interpreted a second time.
 * Do not migrate an animation sample: migration must use the resting quad.
 */
internal object LegacyScenePlanAdapter {
    fun fromRestingQuad(id: String, kind: NormalizedSceneKind, quadPx: FloatArray,
        canvasWidth: Int, canvasHeight: Int, visible: Boolean = true,
        locked: Boolean = false): NormalizedSceneLayer? {
        if (quadPx.size != 8 || quadPx.any { !it.isFinite() } ||
            canvasWidth !in 1..MAX_SCENE_DIMENSION_PX || canvasHeight !in 1..MAX_SCENE_DIMENSION_PX ||
            id.isBlank() || kind == NormalizedSceneKind.SCREEN) return null
        val frame = SceneTransformResolve.drawFrameFromQuad(quadPx)
        if (frame.halfW <= 0f || frame.halfH <= 0f) return null
        // Rectangular transforms only. Reject shear/reflection instead of silently
        // changing an unsupported legacy shape into a rotated rectangle.
        val reconstructed = FloatArray(8)
        SceneTransformResolve.frameCornersPx(frame, reconstructed)
        val tolerance = maxOf(0.01f, maxOf(frame.halfW, frame.halfH) * 0.00001f)
        if (quadPx.indices.any { abs(quadPx[it] - reconstructed[it]) > tolerance }) return null
        val width = frame.halfW.toDouble() * 2
        val height = frame.halfH.toDouble() * 2
        return runCatching {
            NormalizedSceneLayer(id, kind,
                SceneFractionBox((frame.cx - frame.halfW).toDouble() / canvasWidth,
                    (frame.cy - frame.halfH).toDouble() / canvasHeight,
                    width / canvasWidth, height / canvasHeight),
                // This is the rendered plate aspect, not a new image-content crop.
                // Styling/content remain owned by the legacy texture provider.
                contentAspect = width / height,
                rotationDegrees = frame.rotDeg.toDouble(), visible = visible, locked = locked)
        }.getOrNull()
    }
}
