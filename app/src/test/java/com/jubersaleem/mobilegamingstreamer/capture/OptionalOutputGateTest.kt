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
    @Test fun eachDestinationSkipsOnlyItsOwnDormantPacketCalls() {
        val gates = List(3) { OptionalOutputGate() }
        val video = IntArray(3)
        val audio = IntArray(3)
        fun packets() { gates.forEachIndexed { i, gate -> if (gate.active) { video[i]++; audio[i]++ } } }
        repeat(1_000) { packets() }
        gates[1].activate()
        repeat(1_000) { packets() }
        gates[2].activate()
        repeat(1_000) { packets() }
        assertEquals(listOf(0, 2_000, 1_000), video.toList())
        assertEquals(video.toList(), audio.toList())
        // Repeated activation cannot block a retry or affect siblings.
        gates[1].activate(); packets()
        assertEquals(listOf(0, 2_001, 1_001), video.toList())
    }
}
