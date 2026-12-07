package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.pedro.rtmp.rtmp.DeliveryStats

class SharedSocketAdaptationTest {
    @Test fun slowPressuredSiblingDoesNotDownshiftHealthySharedPeer() {
        val asi = AsiCoordinator(); var commands = 0
        for (n in 0..5) {
            val now = n * 5_000L
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
            val health = SharedNetworkHealth.assess(now, listOf(
                SharedNetworkHealth.Destination(0, true, StreamHealth.HEALTHY, now, false, 8_000_000.0),
                SharedNetworkHealth.Destination(1, true, StreamHealth.DEGRADED, now, true, 1_000_000.0)))
            val sample = SustainableAbrPolicy.Sample(now, n * 5_000_000L, 8_000_000, 8_000_000,
                4_000_000, true, health.freshQueuePressure, health.pressuredWriteBps)
            val decision = asi.evaluateNetwork(sample, "1080p", 30, true, health).plan.bitrate!!
            decision.commandId?.let { asi.executeBitrate(now, "shared", it) { commands++; true } }
            assertTrue(decision.reason.contains("common encoder target held"))
        }
        assertEquals(0, commands)
        assertEquals(AsiCoordinator.Risk.CAUTION, asi.snapshot().networkRisk)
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
    @Test fun mixedPressureHoldsCommonEncoderAndRequiresNewAllPeerStreak() {
        val asi = AsiCoordinator(); var commands = 0
        fun tick(n: Int, both: Boolean) {
            val now = n * 5_000L
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
            val health = SharedNetworkHealth.assess(now, listOf(
                SharedNetworkHealth.Destination(0, true, if (both) StreamHealth.DEGRADED else StreamHealth.HEALTHY,
                    now, both, if (both) 1_000_000.0 else 8_000_000.0),
                SharedNetworkHealth.Destination(1, true, StreamHealth.DEGRADED, now, true, 1_000_000.0)))
            val sample = SustainableAbrPolicy.Sample(now, n * 5_000_000L, 8_000_000, 8_000_000,
                4_000_000, true, health.freshQueuePressure, health.pressuredWriteBps, health.pressuredSlot)
            val decision = asi.evaluateNetwork(sample, "1080p", 30, true, health).plan.bitrate!!
            decision.commandId?.let { assertTrue(asi.executeBitrate(now, "shared", it) { commands++; true }) }
        }
        for (n in 0..6) tick(n, false)
        assertEquals(0, commands)
        // Mixed evidence must not contribute to the all-member downshift streak.
        for (n in 7..9) tick(n, true)
        assertEquals(0, commands)
        tick(10, true)
        assertEquals(1, commands)
    }

    @Test fun executionTimePeerChangeRejectsPendingCommonDownshiftWithoutCallingSetter() {
        val asi = AsiCoordinator()
        var pending: Long? = null
        var latest = SharedNetworkHealth.assess(0, emptyList())
        for (n in 0..3) {
            val now = n * 5_000L
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
            latest = SharedNetworkHealth.assess(now, listOf(
                SharedNetworkHealth.Destination(0, true, StreamHealth.DEGRADED, now, true, 1_000_000.0),
                SharedNetworkHealth.Destination(1, true, StreamHealth.DEGRADED, now, true, 1_000_000.0)))
            val sample = SustainableAbrPolicy.Sample(now, 0, 8_000_000, 8_000_000, 4_000_000,
                true, true, latest.pressuredWriteBps, latest.pressuredSlot)
            pending = asi.evaluateNetwork(sample, "1080p", 30, true, latest).plan.bitrate!!.commandId
        }
        val proposal = checkNotNull(pending)
        val before = latest.memberSlots
        latest = SharedNetworkHealth.assess(15_001, listOf(
            SharedNetworkHealth.Destination(0, true, StreamHealth.HEALTHY, 15_001, false, 8_000_000.0),
            SharedNetworkHealth.Destination(1, true, StreamHealth.DEGRADED, 15_001, true, 1_000_000.0)))
        var calls = 0
        assertFalse(asi.executeBitrate(15_001, "shared", proposal,
            validate = { latest.memberSlots == before && latest.allFreshQueuePressure }) { calls++; true })
        assertEquals(0, calls)
        assertFalse(asi.isBitrateTargetUncertain("shared"))
        assertEquals("REJECTED", asi.snapshot().bitrate!!.result)
    }

    @Test fun pendingDownshiftIsSupersededByMixedObservationAndMembershipChangeRearms() {
        val asi = AsiCoordinator()
        fun tick(n: Int, slots: List<Int>, mixed: Boolean = false): AsiCoordinator.BitratePlan {
            val now = n * 5_000L
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
            val health = SharedNetworkHealth.assess(now, slots.mapIndexed { index, slot ->
                SharedNetworkHealth.Destination(slot, true, StreamHealth.HEALTHY, now,
                    !(mixed && index == 0), 1_000_000.0)
            })
            return asi.evaluateNetwork(SustainableAbrPolicy.Sample(now, 0, 8_000_000, 8_000_000,
                4_000_000, true, health.freshQueuePressure, health.pressuredWriteBps, health.pressuredSlot),
                "1080p", 30, true, health).plan.bitrate!!
        }
        for (n in 0..2) assertNull(tick(n, listOf(0, 1)).commandId)
        val id = checkNotNull(tick(3, listOf(0, 1)).commandId)
        assertNull(tick(4, listOf(0, 1), mixed = true).commandId)
        var calls = 0
        assertFalse(asi.executeBitrate(20_000, "shared", id) { calls++; true })
        assertEquals(0, calls)
        for (n in 5..6) assertNull(tick(n, listOf(0, 1)).commandId)
        // A failed or removed member must not allow its old pressure streak to
        // become proof about the surviving member's new membership.
        for (n in 7..9) assertNull(tick(n, listOf(1)).commandId)
        assertTrue(tick(10, listOf(1)).commandId != null)
    }
    @Test fun staleOrRateUnknownPeerPreventsAllPeerPressure() {
        val now = 20_000L
        val pressure = SharedNetworkHealth.Destination(0, true, StreamHealth.DEGRADED, now, true, 1_000_000.0)
        val stale = pressure.copy(slot = 1, sampledAtMs = 0)
        val unknown = pressure.copy(slot = 1, socketWriteBps = null)
        assertFalse(SharedNetworkHealth.assess(now, listOf(pressure, stale)).allFreshQueuePressure)
        assertFalse(SharedNetworkHealth.assess(now, listOf(pressure, unknown)).allFreshQueuePressure)
    }

    @Test fun replacementSocketCannotInheritPressureStreakOrAuthorizeOldProposal() {
        val asi = AsiCoordinator()
        fun tick(n: Int, sampled: Long, current: Long): AsiCoordinator.BitratePlan {
            val now = n * 5_000L
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
            val health = SharedNetworkHealth.assess(now, listOf(SharedNetworkHealth.Destination(
                0, true, StreamHealth.DEGRADED, now, true, 1_000_000.0, sampled, current)))
            return asi.evaluateNetwork(SustainableAbrPolicy.Sample(now, 0, 8_000_000, 8_000_000,
                4_000_000, health.pressuredWriteBps != null, health.freshQueuePressure,
                health.pressuredWriteBps, health.pressuredSlot), "1080p", 30, true, health).plan.bitrate!!
        }
        for (n in 0..2) assertNull(tick(n, 1, 1).commandId)
        // New socket already exists, but its monitor sample belongs to the old one.
        assertNull(tick(3, 1, 2).commandId)
        for (n in 4..6) assertNull(tick(n, 2, 2).commandId)
        assertTrue(tick(7, 2, 2).commandId != null)
    }
    @Test fun mismatchBetweenSampleAndCurrentGenerationIsUnknownEvenWhenPreviouslyHealthy() {
        val status = SharedNetworkHealth.assess(10_000, listOf(SharedNetworkHealth.Destination(
            0, true, StreamHealth.HEALTHY, 10_000, false, 8_000_000.0, 1, 2)))
        assertFalse(status.healthy)
        assertNull(status.slowestWriteBps)
        assertEquals(listOf(0), status.unknownSlots)
        assertEquals(2L, status.memberGenerations.getValue(0))
    }

    @Test fun sharedManualIncreaseCannotUseEvidenceFromReplacedSocket() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.observeAudio(0, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.evaluateThermal(0, 0, 0, .2f, 0)
        asi.updateGroups(1, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
        fun health(gen: Long) = SharedNetworkHealth.assess(1, listOf(SharedNetworkHealth.Destination(
            0, true, StreamHealth.HEALTHY, 1, false, 8_000_000.0, gen, gen)))
        asi.evaluateNetwork(SustainableAbrPolicy.Sample(1, 0, 4_000_000, 8_000_000,
            2_000_000, true, false, 8_000_000.0, 0), "720p", 30, true, health(1))
        assertTrue(asi.sharedTransportClearForIncrease(2, health(1)))
        assertFalse(asi.sharedTransportClearForIncrease(20_000, health(1)))
        val mismatched = SharedNetworkHealth.assess(2, listOf(SharedNetworkHealth.Destination(
            0, true, StreamHealth.HEALTHY, 2, false, 8_000_000.0, 1, 2)))
        assertFalse(asi.sharedTransportClearForIncrease(2, mismatched))
        val withoutRate = SharedNetworkHealth.assess(2, listOf(SharedNetworkHealth.Destination(
            0, true, StreamHealth.HEALTHY, 2, false, null, 1, 1)))
        assertFalse(asi.sharedTransportClearForIncrease(2, withoutRate))
        val plan = asi.requestManualBitrates(2, listOf(AsiCoordinator.ManualBitrateRequest(
            "shared", 6_000_000, 4_000_000, true))).manualBitrates.getValue("shared")
        val command = checkNotNull(plan.commandId)
        var calls = 0
        assertFalse(asi.executeBitrate(2, "shared", command,
            validate = { asi.sharedTransportClearForIncrease(2, health(2)) }) { calls++; true })
        assertEquals(0, calls)
        assertFalse(asi.isBitrateTargetUncertain("shared"))
        assertEquals("REJECTED", asi.snapshot().manualBitrates.getValue("shared").result)
    }

    @Test fun sharedManualIncreaseRechecksVideoOnCurrentSocketBeforeSetter() {
        var now = 1L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        stats.written(true, 100, config = true); stats.written(true, 100, keyframe = true)
        fun health(): SharedNetworkHealth.Assessment {
            val gen = stats.generation()
            val destination = SharedNetworkHealth.Destination(0, true, StreamHealth.HEALTHY, now,
                false, 8_000_000.0, gen, gen)
            return SharedNetworkHealth.assess(now, listOf(SharedOutputReadiness.constrain(
                destination, stats.readinessSnapshot(), now)))
        }
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.observeAudio(0, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.evaluateThermal(0, 0, 0, .2f, 0)
        asi.updateGroups(1, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
        asi.evaluateNetwork(SustainableAbrPolicy.Sample(1, 0, 4_000_000, 8_000_000,
            2_000_000, true, false, 8_000_000.0, 0), "720p", 30, true, health())
        assertTrue(asi.sharedTransportClearForIncrease(now, health()))
        val plan = asi.requestManualBitrates(2, listOf(AsiCoordinator.ManualBitrateRequest(
            "shared", 6_000_000, 4_000_000, true))).manualBitrates.getValue("shared")
        now = 2; stats.event(DeliveryStats.Event.WRITE_FAILED)
        var calls = 0
        assertFalse(asi.executeBitrate(now, "shared", checkNotNull(plan.commandId),
            validate = { asi.sharedTransportClearForIncrease(now, health()) }) { calls++; true })
        assertEquals(0, calls)
        assertFalse(asi.isBitrateTargetUncertain("shared"))
    }

    @Test fun uncorrelatedSharedMediaRetainsSafeDownshiftOnFreshCommonPressure() {
        val asi = AsiCoordinator()
        var calls = 0
        for (n in 1..6) {
            val now = n * 5_000L
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
            val health = SharedMediaEvidence.constrainIncrease(SharedNetworkHealth.assess(now, listOf(
                SharedNetworkHealth.Destination(0, true, StreamHealth.DEGRADED, now, true, 1_000_000.0, 1, 1))))
            val sample = SustainableAbrPolicy.Sample(now, 0, 8_000_000, 8_000_000, 4_000_000,
                true, health.freshQueuePressure, health.pressuredWriteBps, health.pressuredSlot)
            val command = asi.evaluateNetwork(sample, "1080p", 30, true, health).plan.bitrate?.commandId
            command?.let { assertTrue(asi.executeBitrate(now, "shared", it,
                validate = { health.allFreshQueuePressure }) { calls++; true }) }
        }
        assertEquals(1, calls)
    }

    @Test fun uncorrelatedSharedMediaRejectsManualIncreaseEvenAfterEarlierClearNetworkSample() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.observeAudio(0, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.evaluateThermal(0, 0, 0, .2f, 0)
        asi.updateGroups(1, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
        val transport = SharedNetworkHealth.assess(1, listOf(SharedNetworkHealth.Destination(
            0, true, StreamHealth.HEALTHY, 1, false, 8_000_000.0, 1, 1)))
        asi.evaluateNetwork(SustainableAbrPolicy.Sample(1, 0, 4_000_000, 8_000_000,
            2_000_000, true, false, 8_000_000.0, 0), "720p", 30, true, transport)
        assertTrue(asi.sharedTransportClearForIncrease(2, transport))
        val plan = asi.requestManualBitrates(2, listOf(AsiCoordinator.ManualBitrateRequest(
            "shared", 6_000_000, 4_000_000, true))).manualBitrates.getValue("shared")
        var calls = 0
        assertFalse(asi.executeBitrate(2, "shared", checkNotNull(plan.commandId),
            validate = { asi.sharedTransportClearForIncrease(2, SharedMediaEvidence.constrainIncrease(transport)) }) {
                calls++; true
            })
        assertEquals(0, calls)
        assertFalse(asi.isBitrateTargetUncertain("shared"))
    }

}
