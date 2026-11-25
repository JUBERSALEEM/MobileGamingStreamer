package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The compact pill is content-sized and never wider than the screen allows. */
class CompactPillFitTest {

    private val density = 2f // 320dp phone = 640px

    @Test
    fun aSmallPillIsItsContentWidth() {
        // 200dp of content on a 360dp phone fits, so it is not stretched.
        assertEquals(400, CompactPillFit.widthPx(contentPx = 400, screenWidthPx = 720, density = density))
    }

    @Test
    fun aLargePillIsCappedAtTheScreenMinusMargins() {
        // 320dp screen: usable = 320 - 2*12 = 296dp = 592px.
        assertEquals(592, CompactPillFit.widthPx(contentPx = 900, screenWidthPx = 640, density = density))
    }

    @Test
    fun aNarrowScreenNeverOverflowsAnEdge() {
        for (dpScreen in 240..480 step 8) {
            val screenPx = (dpScreen * density).toInt()
            val width = CompactPillFit.widthPx(contentPx = 10_000, screenWidthPx = screenPx, density = density)
            assertTrue("screen ${dpScreen}dp: width $width", width <= screenPx - 2 * 12 * density)
        }
    }

    @Test
    fun aMeasurementOfZeroOrLessIsZeroNotNegative() {
        assertEquals(0, CompactPillFit.widthPx(contentPx = -5, screenWidthPx = 640, density = density))
    }
}
