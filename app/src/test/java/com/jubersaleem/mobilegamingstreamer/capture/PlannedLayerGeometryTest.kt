package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

class PlannedLayerGeometryTest {
    /** Box + placed rect -> quad and scissor, with byte parity to the per-frame path. */
    @Test fun quadEqualsBoxPlusPlacement() {
        val g = PlannedLayerGeometry.of(
            10f, 20f, 110f, 120f, 200, 300,
            5f, 5f, 80f, 90f, 0f)
        assertEquals(15f, g.left, 0.00001f)
        assertEquals(25f, g.top, 0.00001f)
        assertEquals(95f, g.right, 0.00001f)
        assertEquals(115f, g.bottom, 0.00001f)
    }

    @Test fun scissorComesFromTheOriginalBoxNotThePlacedRect() {
        // FILL with sideways overflow: the quad overflows the frame sideways,
        // but the scissor is the axis-aligned frame box (identical to per-frame).
        val g = PlannedLayerGeometry.of(
            20f, 100f, 140f, 130f, 200, 300,
            -20f, 2f, 160f, 40f, 0f)
        assertEquals(DirectSceneGeometry.clip(20f, 100f, 140f, 130f, 200, 300).x, g.clipX)
        assertEquals(DirectSceneGeometry.clip(20f, 100f, 140f, 130f, 200, 300).width, g.clipW)
        assertEquals(DirectSceneGeometry.clip(20f, 100f, 140f, 130f, 200, 300).height, g.clipH)
    }

    @Test fun axisAlignedFullCanvasSkipsScissorOnlyWhenBoxFillsCanvas() {
        // Axis-aligned, full-canvas box: the scissor is a no-op.
        val g = PlannedLayerGeometry.of(0f, 0f, 640f, 360f, 640, 360,
            0f, 0f, 640f, 360f, 0f)
        assertTrue(g.skipScissor)
        // Axis-aligned but narrower than the canvas: scissor is real.
        val narrow = PlannedLayerGeometry.of(10f, 10f, 100f, 150f, 640, 360,
            0f, 0f, 90f, 140f, 0f)
        assertFalse(narrow.skipScissor)
        // Full-canvas box with rotation: scissor is still needed.
        val rotated = PlannedLayerGeometry.of(0f, 0f, 640f, 360f, 640, 360,
            0f, 0f, 640f, 360f, 45f)
        assertFalse(rotated.skipScissor)
        // Rotated but the box does not fill canvas: still scissor.
        val rotatedSmall = PlannedLayerGeometry.of(0f, 0f, 100f, 100f, 640, 360,
            0f, 0f, 100f, 100f, 45f)
        assertFalse(rotatedSmall.skipScissor)
    }

    @Test fun yFlippedScissorCoordinatesMatchDirectSceneClip() {
        // DirectSceneGeometry.clip already returns GL (bottom-left) Y; the planned
        // values must not double-flip.
        val g = PlannedLayerGeometry.of(0f, 0f, 640f, 360f, 640, 360,
            0f, 0f, 640f, 360f, 0f)
        assertEquals(DirectSceneGeometry.clip(0f, 0f, 640f, 360f, 640, 360).x, g.clipX)
        assertEquals(DirectSceneGeometry.clip(0f, 0f, 640f, 360f, 640, 360).y, g.clipY)
        assertEquals(DirectSceneGeometry.clip(0f, 0f, 640f, 360f, 640, 360).width, g.clipW)
        assertEquals(DirectSceneGeometry.clip(0f, 0f, 640f, 360f, 640, 360).height, g.clipH)
    }

    @Test fun clippingAndClampingParityWithPerFramePath() {
        // Offscreen and fractional-box parity.
        for (box in listOf(
            floatArrayOf(0f, -30f, 200f, 800f),
            floatArrayOf(120f, 120f, 220f, 220f),
            floatArrayOf(10.2f, 10.2f, 30.2f, 30.2f))) {
            val left = box[0]; val top = box[1]; val right = box[2]; val bottom = box[3]
            val g = PlannedLayerGeometry.of(left, top, right, bottom, 100, 100,
                0f, 0f, (right - left), (bottom - top), 0f)
            val clip = DirectSceneGeometry.clip(left, top, right, bottom, 100, 100)
            assertEquals(clip.x, g.clipX)
            assertEquals(clip.y, g.clipY)
            assertEquals(clip.width, g.clipW)
            assertEquals(clip.height, g.clipH)
        }
    }
}
