package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedSocketAdaptationTest {
    @Test fun pressureUsesTheSlowDestinationsSocketInsteadOfPrimaryBytes() {
        val asi = AsiCoordinator(); var commands = 0
        for (n in 0..3) {
            val now = n * 5_000L
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
            val health = SharedNetworkHealth.assess(now, listOf(
                SharedNetworkHealth.Destination(0, true, StreamHealth.HEALTHY, now, false, 8_000_000.0),
                SharedNetworkHealth.Destination(1, true, StreamHealth.DEGRADED, now, true, 1_000_000.0)))
            val sample = SustainableAbrPolicy.Sample(now, n * 5_000_000L, 8_000_000, 8_000_000,
                4_000_000, true, health.freshQueuePressure, health.pressuredWriteBps)
            val decision = asi.evaluateNetwork(sample, "1080p", 30, true, health).plan.bitrate!!
            if (decision.commandId != null) {
                assertEquals(6_000_000, decision.commandedBps)
                assertTrue(asi.executeBitrate(now, "shared", decision.commandId!!) { commands++; true })
            }
        }
        assertEquals(1, commands)
        assertEquals("SETTER_RETURNED_UNVERIFIED", asi.snapshot().bitrate!!.result)
    }

    @Test fun survivingSecondaryUsesSharedCodecEvidenceAfterPrimaryFails() {
        val asi = AsiCoordinator()
        var commands = 0
        for (n in 1..6) {
            val now = n * 5_000L
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
            // The failed primary is absent; the surviving destination supplies
            // its own fresh queue/rate, while codec evidence is group-scoped.
            val health = SharedNetworkHealth.assess(now, listOf(
                SharedNetworkHealth.Destination(1, true, StreamHealth.DEGRADED, now, true, 1_000_000.0)))
            val codec = EncoderOutputEvidence.Window(now - 5_000, now, 150, 3_000_000)
            val valid = SharedNetworkHealth.codecProgress(now, codec) && health.pressuredWriteBps != null
            val sample = SustainableAbrPolicy.Sample(now, 0, 8_000_000, 8_000_000,
                4_000_000, valid, health.freshQueuePressure, health.pressuredWriteBps)
            val plan = asi.evaluateNetwork(sample, "1080p", 30, true, health).plan
            plan.bitrate?.commandId?.let { id ->
                assertTrue(asi.executeBitrate(now, "shared", id) { commands++; true })
            }
        }
        assertEquals(1, commands)
        assertEquals(AsiCoordinator.Risk.CAUTION, asi.snapshot().networkRisk)
    }

    @Test fun aSlowUnpressuredPrimaryDoesNotImplicateAFastPressuredSibling() {
        val asi = AsiCoordinator(); var commands = 0
        for (n in 0..5) {
            val now = n * 5_000L
            val health = SharedNetworkHealth.assess(now, listOf(
                SharedNetworkHealth.Destination(0, true, StreamHealth.HEALTHY, now, false, 1_000_000.0),
                SharedNetworkHealth.Destination(1, true, StreamHealth.HEALTHY, now, true, 8_000_000.0)))
            val sample = SustainableAbrPolicy.Sample(now, n * 625_000L, 8_000_000, 8_000_000,
                4_000_000, true, health.freshQueuePressure, health.pressuredWriteBps)
            val decision = asi.evaluateNetwork(sample, "1080p", 30, true, health).plan.bitrate!!
            if (decision.commandId != null) asi.executeBitrate(now, "shared", decision.commandId!!) { commands++; true }
        }
        assertEquals(0, commands)
    }

    @Test fun freshQueuePressureConstrainsCoordinationBeforeHealthTurnsDegraded() {
        val asi = AsiCoordinator()
        val health = SharedNetworkHealth.assess(1_000, listOf(
            SharedNetworkHealth.Destination(0, true, StreamHealth.HEALTHY, 1_000, true, 4_000_000.0)))
        val sample = SustainableAbrPolicy.Sample(1_000, 0, 8_000_000, 8_000_000,
            4_000_000, true, true, health.pressuredWriteBps, health.pressuredSlot)
        val result = asi.evaluateNetwork(sample, "1080p", 30, true, health).plan
        assertEquals(AsiCoordinator.Risk.CAUTION, result.networkRisk)
    }

    @Test fun switchingLimitingDestinationsDoesNotReuseAnotherSocketsLowRate() {
        val policy = SustainableAbrPolicy(downTicks = 2)
        fun sample(now: Long, slot: Int, rate: Double) = SustainableAbrPolicy.Sample(now, 0,
            8_000_000, 8_000_000, 4_000_000, true, true, rate, slot)
        policy.update(sample(0, 1, 1_000_000.0), "1080p", 30)
        policy.update(sample(5_000, 1, 1_000_000.0), "1080p", 30)
        val changed = policy.update(sample(10_000, 2, 8_000_000.0), "1080p", 30)
        assertEquals(SustainableAbrPolicy.Decision.Hold, changed)
        for (n in 3..6) assertEquals(SustainableAbrPolicy.Decision.Hold,
            policy.update(sample(n * 5_000L, 2, 8_000_000.0), "1080p", 30))
    }

    @Test fun missingOrStaleDestinationRatesNeverBecomeCapacityEvidence() {
        val now = 20_000L
        val unknown = SharedNetworkHealth.assess(now, listOf(
            SharedNetworkHealth.Destination(0, true, StreamHealth.HEALTHY, now, false, 8_000_000.0),
            SharedNetworkHealth.Destination(1, true, StreamHealth.HEALTHY, now, false, null)))
        assertNull(unknown.slowestWriteBps)
        val stale = SharedNetworkHealth.assess(now, listOf(
            SharedNetworkHealth.Destination(1, true, StreamHealth.DEGRADED, 0, true, 1_000_000.0)))
        assertNull(stale.pressuredWriteBps)
        assertFalse(stale.freshQueuePressure)
    }

    @Test fun monitorOnlySuppliesRateFromBoundedNonResetSocketWindow() {
        val monitor = StreamHealthMonitor(); monitor.startSession(0)
        monitor.onSample(StreamHealthSample(nowMs = 1_000, bytesSendTotal = 100))
        assertNull(monitor.socketWriteBps)
        monitor.onSample(StreamHealthSample(nowMs = 6_000, bytesSendTotal = 625_100))
        assertEquals(1_000_000.0, monitor.socketWriteBps!!, .01)
        monitor.onSample(StreamHealthSample(nowMs = 11_000, bytesSendTotal = 20))
        assertNull(monitor.socketWriteBps)
        monitor.onSample(StreamHealthSample(nowMs = 31_000, bytesSendTotal = 500))
        assertNull(monitor.socketWriteBps)
        monitor.onSample(StreamHealthSample(nowMs = 36_000, bytesSendTotal = 600, recovering = true))
        assertNull(monitor.socketWriteBps)
    }
}
