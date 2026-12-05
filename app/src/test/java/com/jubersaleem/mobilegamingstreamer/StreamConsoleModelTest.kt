package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamConsoleModelTest {
    @Test fun initialEvidenceNeverClaimsHealthyOrReceiverAudio() {
        val rows = StreamConsoleModel.readouts("NOT_STARTED", false, false, "UNKNOWN", false)
        assertEquals(listOf("Not confirmed", "Not confirmed", "Not confirmed", "Unverified"), rows.map { it.value })
        assertTrue(rows.none { it.active })
    }
    @Test fun realLocalProgressAndInterruptedStatesAreDistinct() {
        val running = StreamConsoleModel.readouts("ACTIVE", true, true, "HEALTHY", true)
        assertEquals(listOf("Sharing", "Output seen", "Progressing", "Muted"), running.map { it.value })
        assertEquals(listOf(true, true, true, false), running.map { it.active })
        val interrupted = StreamConsoleModel.readouts("REAUTHORIZATION_REQUIRED", true, false, "DEGRADED", false)
        assertEquals("Interrupted", interrupted[0].value)
        assertFalse(interrupted[0].active)
        assertEquals("Degraded", interrupted[2].value)
        assertFalse(interrupted[2].active)
    }
}
