package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

class AudioDestinationFanoutTest {
    @Test fun allConnectedDestinationsReceiveOneSharedAccessUnitEvenWhenVideoEncoderIsShared() {
        val destinations = listOf("leader", "shared-child", "independent")
        val bytes = byteArrayOf(1, 2, 3)
        val delivered = mutableListOf<Pair<String, ByteArray>>()
        val failed = mutableListOf<String>()
        assertEquals(0, AudioDestinationFanout.deliver(destinations, { true },
            { delivered += it to bytes }, { id, _ -> failed += id }))
        assertEquals(destinations, delivered.map { it.first })
        assertTrue(delivered.all { it.second === bytes })
        assertTrue(failed.isEmpty())
    }
    @Test fun stoppedLeaderDoesNotSilenceConnectedSiblingAndFaultsAreIsolated() {
        val delivered = mutableListOf<String>(); val failed = mutableListOf<String>()
        val count = AudioDestinationFanout.deliver(listOf("stopped-leader", "broken-child", "healthy-child"),
            { it != "stopped-leader" }, {
                if (it == "broken-child") throw java.io.IOException("enqueue")
                delivered += it
            }, { id, _ -> failed += id; throw IllegalStateException("observer") })
        assertEquals(1, count)
        assertEquals(listOf("healthy-child"), delivered)
        assertEquals(listOf("broken-child"), failed)
    }
    @Test fun reconnectAndLongRunningFanoutRecheckEligibilityForEveryAccessUnit() {
        val destinations = listOf("one", "two"); val counts = mutableMapOf("one" to 0, "two" to 0)
        repeat(10_000) { frame ->
            AudioDestinationFanout.deliver(destinations, { it == "one" || frame >= 5000 },
                { counts[it] = counts.getValue(it) + 1 }, { _, _ -> fail("unexpected error") })
        }
        assertEquals(10_000, counts.getValue("one")); assertEquals(5_000, counts.getValue("two"))
    }
}
