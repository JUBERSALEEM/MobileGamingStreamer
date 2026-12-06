package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exercises the same raw-sample entry points used by both production render routes. */
class AsiWorkloadIntegrationTest {
    private fun sample(id: String, pressure: Boolean = false, shared: Boolean = false) =
        AsiCoordinator.WorkloadSample(id, 60, 1920L * 1080 * 60, pressure,
            sharesNetworkEncoder = shared, hasMailbox = !shared)

    @Test fun thermalAndLocalPressureAreArbitratedWithoutConstrainingHealthySibling() {
        val asi = AsiCoordinator()
        asi.evaluateThermal(0, 0, 0, .3f, 0)
        asi.evaluateWorkload(0, listOf(sample("slow", true), sample("healthy")), true)
        val plan = asi.evaluateWorkload(10_000, listOf(sample("slow", true), sample("healthy")), true).plan
        assertEquals(30, plan.groups.getValue("slow").commandedFps)
        assertEquals(1, plan.groups.getValue("slow").commandedSlots)
        assertEquals(60, plan.groups.getValue("healthy").commandedFps)
        assertEquals(2, plan.groups.getValue("healthy").commandedSlots)
    }

    @Test fun sharedRouteUsesSameFpsOwnerButHasNoMailbox() {
        val asi = AsiCoordinator()
        asi.evaluateThermal(0, 4, 0, .95f, 0)
        val result = asi.evaluateWorkload(1, listOf(sample("shared", shared = true)), true)
        assertEquals(15, result.plan.groups.getValue("shared").commandedFps)
        assertEquals(2, result.plan.groups.getValue("shared").commandedSlots)
        assertTrue(result.explanations.getValue("shared").contains("ASI"))
    }

    @Test fun sessionCopiesPreviewHistoryButNotEncoderHistoryAndRejectsOlderWork() {
        val old = AsiCoordinator()
        old.evaluateThermal(0, 4, 0, .95f, 0)
        old.evaluateWorkload(1, listOf(sample("old")), true)
        val next = old.nextSession()
        old.evaluateThermal(2, 0, 2, .2f, 2)
        assertEquals(15, next.snapshot().previewFps)
        next.evaluateThermal(3, 0, 3, .2f, 3)
        val current = next.evaluateWorkload(4, listOf(sample("new")), true).plan
        assertEquals(60, current.groups.getValue("new").commandedFps)
        val stale = next.evaluateWorkload(3, listOf(sample("stale")), true)
        assertFalse(stale.accepted)
        assertEquals(current.sequence, stale.plan.sequence)
        assertFalse(stale.plan.groups.containsKey("stale"))
    }

    @Test fun bitratePolicyAndAcknowledgementBelongToSameSession() {
        val asi = AsiCoordinator()
        var plan = asi.snapshot()
        for (tick in 0..3) {
            val now = tick * 5_000L
            asi.evaluateThermal(now, 0, now, .3f, now)
            asi.evaluateWorkload(now, listOf(sample("shared", shared = true)), true)
            val health = SharedNetworkHealth.assess(now, listOf(SharedNetworkHealth.Destination(
                0, true, StreamHealth.DEGRADED, now, true, 1_000_000.0)))
            plan = asi.evaluateNetwork(SustainableAbrPolicy.Sample(now, tick * 625_000L,
                6_000_000, 6_000_000, 4_000_000, true, true, health.pressuredWriteBps, health.pressuredSlot), "1080p", 30, true, health).plan
        }
        assertEquals(4_000_000, plan.bitrate!!.commandedBps)
        val submitted = asi.recordBitrateResult(15_000, 4_000_000, true, 4_000_000)
        assertEquals("SETTER_RETURNED_UNVERIFIED", submitted.bitrate!!.result)
        assertEquals(submitted.sequence, asi.recordBitrateResult(15_000, 4_000_000, true, 4_000_000).sequence)
        assertEquals(0L, asi.nextSession().measuredSocketBitrateBps())
    }

    @Test fun staleForecastDoesNotMakeRecoverySafe() {
        val asi = AsiCoordinator()
        asi.evaluateThermal(0, 4, 0, .95f, 0)
        asi.evaluateWorkload(0, listOf(sample("a")), true)
        asi.evaluateThermal(20_000, 0, 20_000, .2f, 0)
        val plan = asi.evaluateWorkload(20_000, listOf(sample("a")), true).plan
        assertEquals(15, plan.groups.getValue("a").commandedFps)
        assertEquals(AsiCoordinator.Risk.UNKNOWN, plan.thermalRisk)
        assertFalse(plan.recoveryEligible)
    }
    @Test fun quietVideoHoldsButSustainedQueuePressureCanReachEncoderSetter() {
        val asi = AsiCoordinator()
        val monitor = StreamHealthMonitor()
        monitor.startSession(0)
        val ready = listOf(sample("shared", shared = true))
        var bytes = 0L
        var commands = 0
        for (tick in 0..9) {
            val now = tick * 5_000L
            asi.evaluateThermal(now, 0, now, .3f, now)
            asi.evaluateWorkload(now, ready, true)
            bytes += 625_000L // 1 Mbps, potentially content-dependent
            monitor.onSample(StreamHealthSample(nowMs = now, bytesSendTotal = bytes,
                congested = tick >= 6))
            val health = SharedNetworkHealth.assess(now, listOf(SharedNetworkHealth.Destination(
                0, true, monitor.state, monitor.lastSampleAtMs, monitor.queuePressure, monitor.socketWriteBps)))
            val plan = asi.evaluateNetwork(SustainableAbrPolicy.Sample(now, bytes, 6_000_000,
                6_000_000, 4_000_000, monitor.socketWriteBps != null, health.freshQueuePressure,
                health.pressuredWriteBps ?: health.slowestWriteBps, health.pressuredSlot ?: health.slowestSlot), "1080p", 30, true, health).plan
            val id = plan.bitrate?.commandId
            if (id != null) {
                assertTrue("quiet samples must not cause a command", tick >= 8)
                assertTrue(asi.executeBitrate(now, "shared", id) { target ->
                    assertEquals(4_000_000, target)
                    commands++
                    true
                })
                break
            }
        }
        assertEquals(1, commands)
        assertEquals("SETTER_RETURNED_UNVERIFIED", asi.snapshot().bitrate!!.result)
    }

}
