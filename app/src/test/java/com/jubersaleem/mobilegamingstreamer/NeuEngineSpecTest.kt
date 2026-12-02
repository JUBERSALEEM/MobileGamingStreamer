package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Recipe-only coverage, pending user authorization for test/build execution. */
class NeuEngineSpecTest {
    private fun recipe(pressed: Float = 0f, selected: Boolean = false, inset: Boolean = false,
        extrusion: Float = 1f) = NeuEngineSpec.resolve(2, false, inset, selected, pressed, extrusion, false)

    @Test fun selectionIsRaisedAndOnlyExplicitWellsAreRecessed() {
        assertEquals(0f, recipe(selected = true).depth, .0001f)
        assertEquals(1f, recipe(inset = true).depth, .0001f)
        assertEquals(0f, recipe().depth, .0001f)
    }
    @Test fun pressureAndExtrusionAreBounded() {
        assertEquals(1f, recipe(pressed = 4f).depth, .0001f)
        assertEquals(0f, recipe(pressed = Float.NaN).depth, .0001f)
        assertEquals(recipe().offsetDp, recipe(extrusion = Float.NaN).offsetDp, .0001f)
        assertEquals(0f, recipe(extrusion = -1f).offsetDp, .0001f)
    }
    @Test fun chipAndCardHaveDifferentDepthScales() {
        val chip = NeuEngineSpec.resolve(0, false, false, false, 0f, 1f, false)
        assertTrue(recipe().offsetDp > chip.offsetDp)
    }
}
