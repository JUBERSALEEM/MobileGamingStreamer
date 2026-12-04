package com.arcstream.studio.ui.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ScenePointerCoordinatesTest {
    @Test
    fun `local drag deltas become independent frame fractions on portrait canvas`() {
        val delta = ScenePointerCoordinates.toSceneFractions(
            localDeltaX = 45f,
            localDeltaY = 120f,
            frameWidthPx = 360f,
            frameHeightPx = 640f
        )

        assertEquals(0.125f, delta.x, 0.0001f)
        assertEquals(0.1875f, delta.y, 0.0001f)
    }

    @Test
    fun `landscape canvas uses its own measured width and height`() {
        val delta = ScenePointerCoordinates.toSceneFractions(
            localDeltaX = 160f,
            localDeltaY = 45f,
            frameWidthPx = 640f,
            frameHeightPx = 360f
        )

        assertEquals(0.25f, delta.x, 0.0001f)
        assertEquals(0.125f, delta.y, 0.0001f)
    }

    @Test
    fun `same scene movement remains the same at zoom when pointer deltas are local`() {
        // At 1x, 40 screen pixels are 40 local pixels. At 2x, the same scene-space movement is
        // 80 screen pixels but Compose inverse-transforms it to 40 local pixels before dispatch.
        val oneX = ScenePointerCoordinates.toSceneFractions(40f / 1f, 24f / 1f, 400f, 240f)
        val twoX = ScenePointerCoordinates.toSceneFractions(80f / 2f, 48f / 2f, 400f, 240f)

        assertEquals(oneX.x, twoX.x, 0f)
        assertEquals(oneX.y, twoX.y, 0f)
        assertEquals(0.1f, oneX.x, 0.0001f)
        assertEquals(0.1f, oneX.y, 0.0001f)
    }

    @Test
    fun `invalid frame dimensions and nonfinite deltas do not move a source`() {
        assertEquals(
            SceneFractionDelta(0f, 0f),
            ScenePointerCoordinates.toSceneFractions(10f, 20f, 0f, 200f)
        )
        assertEquals(
            SceneFractionDelta(0f, 0f),
            ScenePointerCoordinates.toSceneFractions(Float.NaN, 20f, 100f, 200f)
        )
    }
}
