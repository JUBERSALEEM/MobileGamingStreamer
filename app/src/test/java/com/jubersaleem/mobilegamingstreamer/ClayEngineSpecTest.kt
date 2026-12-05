package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure rendering budgets; native production-page renders are checked separately. */
class ClayEngineSpecTest {
    private fun recipe(pressed: Float = 0f, action: Boolean = false, inset: Boolean = false) =
        ClayEngineSpec.resolve(2, false, action, inset, pressed, false)
    @Test fun pressureCompressesTheDropWithoutChangingLayout() {
        assertTrue(recipe(1f).dropDp < recipe().dropDp)
        assertEquals(1f, recipe(4f).pressure, .0001f)
        assertEquals(0f, recipe(Float.NaN).pressure, .0001f)
    }
    @Test fun saturatedActionsHaveSmallerWhiteHighlights() {
        assertTrue(recipe(action = true).highlight < recipe().highlight)
    }
    @Test fun insetIsFullyCompressed() {
        assertEquals(1f, recipe(inset = true).pressure, .0001f)
    }
    @Test fun cornerRimBudgetCannotRegressToThickPaintedBorders() {
        for (level in 0..2) {
            val r = ClayEngineSpec.resolve(level, false, false, false, 0f, false)
            assertTrue(r.bevelDp <= 1.5f)
            assertTrue(r.featherDp > r.dropDp * 2f)
        }
    }
    @Test fun darkExtrusionScalesWithRankAndCompressesSafely() {
        assertEquals(3f, ClayEngineSpec.darkExtrusionDp(0, 0f), .0001f)
        assertEquals(6f, ClayEngineSpec.darkExtrusionDp(1, 0f), .0001f)
        assertEquals(11f, ClayEngineSpec.darkExtrusionDp(2, 0f), .0001f)
        assertEquals(2.75f, ClayEngineSpec.darkExtrusionDp(2, 1f), .0001f)
        assertEquals(11f, ClayEngineSpec.darkExtrusionDp(2, Float.NaN), .0001f)
        assertEquals(2.75f, ClayEngineSpec.darkExtrusionDp(2, 2f), .0001f)
    }
    @Test fun darkClayUsesAWiderBevelAndStrongerContrastForVisibleEdges() {
        // Dark clay must read as a physical 3D cushion on the true-black root: a wider
        // bevel band and clearly lit-top / shaded-bottom contrast, not a flat plate.
        for (level in 0..2) {
            val dark = ClayEngineSpec.resolve(level, true, false, false, 0f, false)
            val light = ClayEngineSpec.resolve(level, false, false, false, 0f, false)
            assertTrue("dark bevel must be wider than light", dark.bevelDp > light.bevelDp)
            assertTrue("dark highlight must be clearly lit", dark.highlight > .2f)
            assertTrue("dark shade must be clearly receding", dark.shade > .3f)
        }
    }

}
