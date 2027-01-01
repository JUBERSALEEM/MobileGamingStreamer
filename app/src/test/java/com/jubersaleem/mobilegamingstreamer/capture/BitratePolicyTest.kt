package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** M3: per-profile ranges, clamps, guidance, manual step-down. */
class BitratePolicyTest {
    @Test
    fun clarityFirstDefaultsCoverEveryRung() {
        assertEquals(6_000_000, BitratePolicy.defaultBitrate("720p", 30))
        assertEquals(9_000_000, BitratePolicy.defaultBitrate("720p", 60))
        assertEquals(10_000_000, BitratePolicy.defaultBitrate("1080p", 30))
        assertEquals(16_000_000, BitratePolicy.defaultBitrate("1080p", 60))
        assertEquals(18_000_000, BitratePolicy.defaultBitrate("1440p", 30))
        assertEquals(22_000_000, BitratePolicy.defaultBitrate("1440p", 60))
    }

    @Test
    fun unknownQualityFallsBackTo1080pRow() {
        assertEquals(10_000_000, BitratePolicy.defaultBitrate("2160p", 30))
    }

    @Test
    fun clampKeepsInRangeChoicesUntouched() {
        assertEquals(8_000_000, BitratePolicy.clampBitrate("1080p", 30, 8_000_000))
    }

    @Test
    fun clampPullsOutsidersIntoProfileRange() {
        assertEquals(18_000_000, BitratePolicy.clampBitrate("1080p", 30, 18_000_000))
        assertEquals(4_000_000, BitratePolicy.clampBitrate("1080p", 30, 1_000_000))
        assertEquals(10_000_000, BitratePolicy.clampBitrate("720p", 30, 18_000_000))
        assertEquals(24_000_000, BitratePolicy.clampBitrate("1440p", 60, 24_000_000))
    }

    @Test
    fun liveManualCeilingIsNeverRaisedToTheProfileFloor() {
        assertNull(BitratePolicy.manualTargetOrNull("1440p", 30, 4_000_000))
        assertNull(BitratePolicy.manualTargetOrNull("720p", 30, 100))
        assertNull(BitratePolicy.manualTargetOrNull("1440p", 30, 8_000_000))
        assertEquals(18_000_000, BitratePolicy.manualTargetOrNull("1080p", 30, 18_000_000))
    }

    @Test
    fun profileRangeWinsOverGlobalRails() {
        // The profile floor/ceiling bind first (2M > global 500k);
        // the global rails are a backstop that never widens a profile.
        assertEquals(2_000_000, BitratePolicy.clampBitrate("720p", 30, 100))
        assertEquals(25_000_000, BitratePolicy.clampBitrate("1440p", 60, 99_000_000))
        assertTrue(BitratePolicy.rangeFor("720p", 30).minBps >= BitratePolicy.GLOBAL_MIN_BPS)
        assertTrue(BitratePolicy.rangeFor("1440p", 60).maxBps <= BitratePolicy.GLOBAL_MAX_BPS)
    }

    @Test
    fun presetsStayWithinRange() {
        assertEquals(listOf(4, 6, 8, 10), BitratePolicy.presetsFor("720p", 30))
        assertEquals(listOf(6, 8, 10, 12, 16, 18, 20, 22), BitratePolicy.presetsFor("1080p", 60))
        assertEquals(listOf(12, 16, 18, 20, 22, 25), BitratePolicy.presetsFor("1440p", 60))
    }

    @Test
    fun guidanceNamesRangeAndDefault() {
        val line = BitratePolicy.guidance("1080p", 30)
        assertTrue(line.contains("4–18 Mbps"))
        assertTrue(line.contains("10 Mbps default"))
    }

    @Test
    fun stepDownNeedsPressureAndHeadroom() {
        assertNull(BitratePolicy.stepDownSuggestion("1080p", 30, 8_000_000, false))
        // Already at the lowest in-range preset: nothing to suggest.
        assertNull(BitratePolicy.stepDownSuggestion("720p", 30, 4_000_000, true))
    }

    @Test
    fun stepDownNamesNearestLowerPreset() {
        val suggestion = BitratePolicy.stepDownSuggestion("1080p", 30, 10_000_000, true)
        assertTrue(suggestion!!.contains("8 Mbps"))
        assertTrue(suggestion.contains("profile minimum 4 Mbps"))
    }

    @Test
    fun stepDownNeverSuggestsBelowMinimum() {
        val suggestion = BitratePolicy.stepDownSuggestion("1080p", 60, 12_000_000, true)
        assertTrue(suggestion!!.contains("10 Mbps"))
    }
}
