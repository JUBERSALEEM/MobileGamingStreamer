package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Network memory: the previous session's measured uplink becomes the next
 * session's starting hint. Corrupt/missing values mean "no memory" — the
 * hint can never make selection worse than no memory at all.
 */
class NetworkMemoryTest {

    @Test
    fun decodeForgivesMissingCorruptAndNonPositiveValues() {
        assertEquals(0, NetworkMemory.decode(null))
        assertEquals(0, NetworkMemory.decode(""))
        assertEquals(0, NetworkMemory.decode("not a number"))
        assertEquals(0, NetworkMemory.decode("0"))
        assertEquals(0, NetworkMemory.decode("-50"))
        assertEquals(5_700, NetworkMemory.decode("5700"))
        assertEquals(500, NetworkMemory.decode(" 500 "))
    }

    @Test
    fun encodeNeverEmitsANegativeValue() {
        assertEquals("0", NetworkMemory.encodeKbps(-10))
        assertEquals("5700", NetworkMemory.encodeKbps(5_700))
    }

    @Test
    fun capIsNineTenthsOfTheMeasurementNeverBelowTheGlobalMinimum() {
        assertEquals(Int.MAX_VALUE, NetworkMemory.capKbps(0))
        assertEquals(5_130, NetworkMemory.capKbps(5_700))
        // 400 kbps measured → 360, raised to the 500 kbps global floor.
        assertEquals(BitratePolicy.GLOBAL_MIN_BPS / 1000, NetworkMemory.capKbps(400))
    }

    @Test
    fun theCodecRoundTrips() {
        for (kbps in listOf(1, 500, 5_700, 18_000, 100_000)) {
            assertEquals(kbps, NetworkMemory.decode(NetworkMemory.encodeKbps(kbps)))
        }
        assertTrue(BitratePolicy.GLOBAL_MIN_BPS / 1000 == 500)
    }
}
