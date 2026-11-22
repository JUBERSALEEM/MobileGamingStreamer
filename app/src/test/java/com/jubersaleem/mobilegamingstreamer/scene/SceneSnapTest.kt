package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** R5 snap core: AABBs, deterministic per-axis snap, guides, safe bounds. */
class SceneSnapTest {
    @Test fun aabbComputesRoundedBounds() {
        val quad = floatArrayOf(10.4f, 20.6f, 110.5f, 20.6f, 110.5f, 120.4f, 10.4f, 120.4f)
        assertEquals(SceneRectPx(10, 21, 111, 120), SceneSnapPolicy.aabbFromQuad(quad))
    }

    @Test fun aabbRejectsWrongSize() {
        assertNull(SceneSnapPolicy.aabbFromQuad(FloatArray(6)))
        assertNull(SceneSnapPolicy.aabbFromQuad(FloatArray(10)))
        assertNull(SceneSnapPolicy.aabbFromQuad(FloatArray(0)))
    }

    @Test fun aabbRejectsNonFinite() {
        assertNull(SceneSnapPolicy.aabbFromQuad(floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f, 0f, Float.NaN)))
        assertNull(
            SceneSnapPolicy.aabbFromQuad(
                floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f, 0f, Float.POSITIVE_INFINITY)
            )
        )
    }

    @Test fun aabbRejectsDegenerate() {
        assertNull(SceneSnapPolicy.aabbFromQuad(FloatArray(8) { 5f }))
        assertNull(SceneSnapPolicy.aabbFromQuad(floatArrayOf(0f, 0f, 0f, 0f, 0f, 10f, 0f, 10f)))
    }

    @Test fun gridAttractsWithinThreshold() {
        // Frame (0,0,40,40) + (5,5): min-edge attractors sit 5px off
        // the origin grid lines and pull the frame back to the corner.
        val result = SceneSnapPolicy.snapMove(
            SceneRectPx(0, 0, 40, 40), 5f, 5f, emptyList(), 200, 200, snapEnabled = true
        )
        assertEquals(0f, result.dxPx)
        assertEquals(0f, result.dyPx)
        assertEquals(listOf(0f), result.guides.verticalX)
        assertEquals(listOf(0f), result.guides.horizontalY)
    }

    @Test fun thresholdIsStrict() {
        // Invalid canvas width contributes no grid/canvas X
        // candidates, isolating the peer rule: exactly 12px does NOT
        // attract, 11px does.
        val start = SceneRectPx(0, 0, 40, 40)
        val atTwelve = SceneSnapPolicy.snapMove(
            start, 0f, 0f, listOf(SceneRectPx(52, 0, 92, 40)), 0, 200, snapEnabled = true
        )
        assertEquals(0f, atTwelve.dxPx)
        assertTrue(atTwelve.guides.verticalX.isEmpty())
        val atEleven = SceneSnapPolicy.snapMove(
            start, 0f, 0f, listOf(SceneRectPx(51, 0, 91, 40)), 0, 200, snapEnabled = true
        )
        assertEquals(11f, atEleven.dxPx)
        assertEquals(listOf(51f), atEleven.guides.verticalX)
    }

    @Test fun firstPairWinsTies() {
        // Max-edge attractor sits 8px from peerA-min and 8px from
        // peerB-max; peerA is listed first, so it wins. (Invalid
        // canvas dims silence the grid for a pure peer ordering pin.)
        val result = SceneSnapPolicy.snapMove(
            SceneRectPx(0, 0, 40, 40), 0f, 0f,
            listOf(SceneRectPx(48, 0, 88, 40), SceneRectPx(32, 0, 72, 40)),
            0, 0, snapEnabled = true
        )
        assertEquals(8f, result.dxPx)
        assertEquals(listOf(48f), result.guides.verticalX)
        assertEquals(0f, result.dyPx)
        assertEquals(listOf(0f), result.guides.horizontalY)
    }

    @Test fun peerCenterBeatsNearerGridInOrder() {
        // Center attractor lands exactly on the peer center line
        // (dist 0), which beats the earlier grid attraction (dist 5).
        val result = SceneSnapPolicy.snapMove(
            SceneRectPx(30, 0, 70, 40), 5f, 0f,
            listOf(SceneRectPx(45, 0, 65, 40)), 200, 200, snapEnabled = true
        )
        assertEquals(5f, result.dxPx)
        assertEquals(listOf(55f), result.guides.verticalX)
    }

    @Test fun disabledSnapPassesThroughExactly() {
        val result = SceneSnapPolicy.snapMove(
            SceneRectPx(0, 0, 40, 40), 7.5f, -3.25f,
            listOf(SceneRectPx(100, 100, 140, 140)), 200, 200, snapEnabled = false
        )
        assertEquals(7.5f, result.dxPx)
        assertEquals(-3.25f, result.dyPx)
        assertEquals(SceneSnapGuides.EMPTY, result.guides)
    }

    @Test fun nothingInRangePassesThroughWithEmptyGuides() {
        val result = SceneSnapPolicy.snapMove(
            SceneRectPx(0, 0, 40, 40), 9f, -4f, emptyList(), 0, 0, snapEnabled = true
        )
        assertEquals(9f, result.dxPx)
        assertEquals(-4f, result.dyPx)
        assertEquals(SceneSnapGuides.EMPTY, result.guides)
    }

    @Test fun safeClampKeepsMarginVisible() {
        // 400px frame on a 1000px canvas: center may travel 152px
        // past each edge (200 half-frame minus the 48px margin).
        assertEquals(1152f, SceneSnapPolicy.clampCenterToSafeBounds(1200f, 500f, 400f, 400f, 1000, 1000).first)
        assertEquals(-152f, SceneSnapPolicy.clampCenterToSafeBounds(-500f, 500f, 400f, 400f, 1000, 1000).first)
        assertEquals(900f, SceneSnapPolicy.clampCenterToSafeBounds(900f, 500f, 400f, 400f, 1000, 1000).first)
        // Narrow frames clamp fully inside (no room for the margin).
        assertEquals(0f, SceneSnapPolicy.clampCenterToSafeBounds(-50f, 500f, 40f, 40f, 1000, 1000).first)
        assertEquals(1000f, SceneSnapPolicy.clampCenterToSafeBounds(1050f, 500f, 40f, 40f, 1000, 1000).first)
    }

    @Test fun safeClampNormalizesNegativeZero() {
        // Boxed Float equality distinguishes -0.0 from 0.0, so this
        // pins the +0f normalization (clean compare/encode).
        val (x, y) = SceneSnapPolicy.clampCenterToSafeBounds(-0f, -0f, 400f, 400f, 1000, 1000)
        assertEquals(0f, x)
        assertEquals(0f, y)
    }

    @Test fun safeClampInvalidCanvasIsIdentity() {
        assertEquals(
            Pair(9999f, -9999f),
            SceneSnapPolicy.clampCenterToSafeBounds(9999f, -9999f, 40f, 40f, 0, 1000)
        )
        assertEquals(
            Pair(9999f, -9999f),
            SceneSnapPolicy.clampCenterToSafeBounds(9999f, -9999f, 40f, 40f, 1000, -5)
        )
    }

    @Test fun clampFallbacksNonFiniteToCenter() {
        val (x, y) = SceneSnapPolicy.clampCenterToSafeBounds(
            Float.NaN, Float.NaN, Float.NaN, 40f, 1000, 1000
        )
        assertEquals(500f, x)
        assertEquals(500f, y)
    }

    @Test fun snapMoveClampsBeforeSnapping() {
        // +1000px fling clamps to the 200px edge, then the min edge
        // (180) grid-snaps with zero shift and a guide at 180.
        val result = SceneSnapPolicy.snapMove(
            SceneRectPx(0, 0, 40, 40), 1000f, 0f, emptyList(), 200, 200, snapEnabled = true
        )
        assertEquals(180f, result.dxPx)
        assertEquals(listOf(180f), result.guides.verticalX)
    }

    @Test fun axesSnapIndependently() {
        // Valid width grid-snaps X to the origin; invalid height
        // leaves Y an exact passthrough with no guides.
        val result = SceneSnapPolicy.snapMove(
            SceneRectPx(0, 0, 40, 40), 5f, 7f, emptyList(), 200, 0, snapEnabled = true
        )
        assertEquals(0f, result.dxPx)
        assertEquals(7f, result.dyPx)
        assertEquals(listOf(0f), result.guides.verticalX)
        assertTrue(result.guides.horizontalY.isEmpty())
    }
}
