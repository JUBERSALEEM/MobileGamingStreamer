package com.arcstream.studio.engine

import org.junit.Assert.*
import org.junit.Test

class VideoPixelColorTest {
    @Test fun limitedRangeBlackAndWhite() {
        assertEquals(0xFF000000.toInt(), VideoPixelColor.argb(16, 128, 128, false, false))
        assertEquals(0xFFFFFFFF.toInt(), VideoPixelColor.argb(235, 128, 128, true, false))
    }
    @Test fun fullRangeBlackAndWhite() {
        assertEquals(0xFF000000.toInt(), VideoPixelColor.argb(0, 128, 128, true, true))
        assertEquals(0xFFFFFFFF.toInt(), VideoPixelColor.argb(255, 128, 128, false, true))
    }
    @Test fun bt601RedDoesNotBecomePurpleOrTransparent() {
        val color = VideoPixelColor.argb(81, 90, 240, false, false)
        assertEquals(255, color ushr 24)
        assertTrue((color ushr 16 and 255) >= 250)
        assertTrue((color and 255) <= 3)
    }
}
