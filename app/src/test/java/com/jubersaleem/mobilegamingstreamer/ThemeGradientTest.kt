package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ThemeGradientTest {
    @Test
    fun balancedGradientHasEqualPlateausAndACenteredSoftTransition() {
        val first = Color(0xFF352B78)
        val second = Color(0xFF236D82)
        val expectedPositions = listOf(0f, .42f, .58f, 1f)

        for (direction in MgsGradient.values()) {
            val stops = direction.balancedColorStops(first, second)
            assertEquals(direction.name, expectedPositions, stops.map { it.first })
            val reversed = direction == MgsGradient.REVERSE_HORIZONTAL ||
                direction == MgsGradient.REVERSE_VERTICAL
            assertEquals(if (reversed) second else first, stops[0].second)
            assertEquals(if (reversed) second else first, stops[1].second)
            assertEquals(if (reversed) first else second, stops[2].second)
            assertEquals(if (reversed) first else second, stops[3].second)
            assertNotNull(direction.balancedBrush(first, second))
        }
    }
}
