package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OptionalOutputGateTest {
    @Test fun dormantSenderIsSkippedAndActivationRemainsSetAcrossRetries() {
        val gate = OptionalOutputGate()
        var primary = 0
        var secondary = 0
        fun fanout() { primary++; if (gate.active) secondary++ }
        repeat(100) { fanout() }
        assertFalse(gate.active)
        assertEquals(100, primary); assertEquals(0, secondary)
        gate.activate()
        repeat(100) { fanout() }
        gate.activate() // reconnect must not retire or replace the gate
        fanout()
        assertTrue(gate.active)
        assertEquals(201, primary); assertEquals(101, secondary)
    }
}
