package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure recipe checks. Added for later execution; no renderer/pixel claims. */
class GlassEngineSpecTest {
    @Test fun ordinaryGlassIsTranslucentAndActionsRemainLegible() {
        val card = GlassEngineSpec.resolve(false, false, false, 0f, false)
        val action = GlassEngineSpec.resolve(false, true, false, 0f, false)
        assertEquals(.14f, card.fillAlpha, .0001f)
        assertTrue(action.fillAlpha > .90f)
        assertEquals(0f, action.colourTransmission, .0001f)
    }
    @Test fun darkModeAndHybridHaveExplicitRecipes() {
        val dark = GlassEngineSpec.resolve(true, false, false, 0f, false)
        val hybrid = GlassEngineSpec.resolve(false, false, false, 0f, true)
        assertEquals(.28f, dark.fillAlpha, .0001f)
        assertTrue(hybrid.fillAlpha > .14f)
    }
    @Test fun pressureIsBoundedAndNonFiniteValuesAreSafe() {
        fun sheen(p: Float) = GlassEngineSpec.resolve(false, false, false, p, false).sheenAlpha
        assertEquals(sheen(0f), sheen(Float.NaN), .0001f)
        assertEquals(sheen(1f), sheen(5f), .0001f)
        assertTrue(sheen(1f) < sheen(0f))
    }
    @Test fun plateRolesHaveDistinctOpticsWithoutTintingPrimaryActions() {
        val card = GlassEngineSpec.resolve(false, false, false, 0f, false, level = 2)
        val chip = GlassEngineSpec.resolve(false, false, false, 0f, false, level = 0)
        val action = GlassEngineSpec.resolve(false, true, false, 0f, false)
        assertTrue(card.plateAlpha > chip.plateAlpha)
        assertEquals(0f, action.plateAlpha, .0001f)
    }

}
