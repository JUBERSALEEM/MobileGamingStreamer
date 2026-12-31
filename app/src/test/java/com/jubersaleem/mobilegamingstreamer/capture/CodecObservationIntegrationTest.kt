package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Actual coordinator publication with a codec counter; no Android codec or receiver. */
class CodecObservationIntegrationTest {
    @Test fun codecOutputIsVisibleWithoutIssuingAnActuatorCommand() {
        var published = AsiControlFeed.Snapshot()
        val feed = AsiControlFeed { published = it }
        val ticket = feed.begin(true)
        val asi = AsiCoordinator(onDecision = { feed.publish(ticket, it) })
        asi.updateGroups(1_000, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
        val counter = EncoderOutputCounter()
        val window = EncoderOutputEvidence()
        window.sample(1_000, counter.snapshot())
        repeat(30) { counter.record(10_000) }
        val measured = window.sample(2_000, counter.snapshot())!!
        asi.observeEncodedOutput("shared", measured)
        assertEquals(2_400_000.0, published.plan!!.observedCodecOutput.getValue("shared").bitrateBps, 0.1)
        assertTrue(published.plan!!.executedBitrates.isEmpty())
    }
    @Test fun staleOutOfOrderUnknownAndRetiredCannotReplaceCurrentWindow() {
        val asi = AsiCoordinator()
        asi.updateGroups(1, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
        val valid = EncoderOutputEvidence.Window(1_000, 2_000, 30, 1000)
        asi.observeEncodedOutput("a", valid)
        asi.observeEncodedOutput("a", EncoderOutputEvidence.Window(500, 1500, 20, 500))
        asi.observeEncodedOutput("b", EncoderOutputEvidence.Window(2_000, 3_000, 30, 1000))
        asi.observeEncodedOutput("a", EncoderOutputEvidence.Window(2_000, 3_000, -1, 1000))
        assertEquals(mapOf("a" to valid), asi.snapshot().observedCodecOutput)
        asi.updateGroups(4_000, emptyList(), true)
        assertTrue(asi.snapshot().observedCodecOutput.isEmpty())
        asi.retire()
        asi.observeEncodedOutput("a", EncoderOutputEvidence.Window(4_000, 5_000, 30, 1000))
        assertTrue(asi.snapshot().observedCodecOutput.isEmpty())
        assertTrue(asi.nextSession().snapshot().observedCodecOutput.isEmpty())
    }
}
