package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Candidate recipe tests only, not executed under the current build hold. */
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
}
