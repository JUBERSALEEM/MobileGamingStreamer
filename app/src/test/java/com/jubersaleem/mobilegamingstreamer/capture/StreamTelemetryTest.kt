package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** M6: telemetry labels, pressure, honest drop wording. */
class StreamTelemetryTest {
    @Test
    fun healthLabels() {
        assertEquals("Healthy", StreamTelemetry(StreamHealth.HEALTHY).healthLabel())
        assertEquals("Degraded", StreamTelemetry(StreamHealth.DEGRADED).healthLabel())
        assertEquals("Stalled", StreamTelemetry(StreamHealth.STALLED).healthLabel())
        assertEquals("Recovering", StreamTelemetry(StreamHealth.RECOVERING).healthLabel())
        assertEquals("Unknown", StreamTelemetry(StreamHealth.UNKNOWN).healthLabel())
    }

    @Test
    fun pressureNeedsDegradedStalledOrDrops() {
        assertFalse(StreamTelemetry(StreamHealth.HEALTHY).hasPressure())
        assertFalse(StreamTelemetry(StreamHealth.UNKNOWN).hasPressure())
        assertTrue(StreamTelemetry(StreamHealth.DEGRADED).hasPressure())
        assertTrue(StreamTelemetry(StreamHealth.STALLED).hasPressure())
        assertTrue(StreamTelemetry(StreamHealth.HEALTHY, droppedVideo = 1L).hasPressure())
        assertTrue(StreamTelemetry(StreamHealth.HEALTHY, droppedAudio = 2L).hasPressure())
    }

    @Test
    fun summaryLinesLabelDropsAsSenderBackpressure() {
        val lines = StreamTelemetry(
            health = StreamHealth.DEGRADED,
            encoderOk = true,
            senderOk = true,
            networkOk = false,
            droppedVideo = 12L,
            droppedAudio = 3L
        ).summaryLines()
        assertEquals(4, lines.size)
        assertTrue(lines[0].contains("producing frames"))
        assertTrue(lines[2].contains("no confirmed flow"))
        assertTrue(lines[3].contains("12V / 3A"))
        val joined = lines.joinToString("\n")
        assertTrue("drops must read as sender/network, never encoder", joined.contains("Sender drops"))
        assertFalse("never claim encoder-measured drops", joined.contains("Encoder drops"))
    }

    @Test
    fun idleSnapshotIsUnkownAndZeroed() {
        val idle = StreamTelemetry.IDLE
        assertEquals(StreamHealth.UNKNOWN, idle.health)
        assertEquals(0L, idle.droppedVideo)
        assertEquals(0L, idle.droppedAudio)
        assertFalse(idle.hasPressure())
    }
}
