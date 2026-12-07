package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedEncoderSmartAutoTest {
    private fun o(n: Int, pressured: Boolean, gen: Long = 1, live: Boolean = true) =
        IndependentSmartAuto.Observation(gen, n * 625_000L, if (pressured) 100 else 0, 90,
            if (pressured) n.toLong() else 0, 0, EncoderOutputCounter.Snapshot(n * 150L, n * 1_000_000L), live, true)
    private fun members(n: Int, a: Boolean, b: Boolean) = listOf(
        SharedEncoderSmartAuto.Member("a", o(n, a)), SharedEncoderSmartAuto.Member("b", o(n, b)))

    @Test fun isolatedCongestionDoesNotLowerHealthySiblingsSharedCodec() {
        val asi = AsiCoordinator(); val auto = SharedEncoderSmartAuto(asi); var calls = 0; var notified = false
        for (n in 0..8) {
            val result = auto.tick("a", n * 5_000L, members(n, true, false), o(n, true).codec,
                8_000_000, 8_000_000, "1080p", 30, true) { calls++; true }
            if (result.notify && result.reason.contains("common encoder target is held")) notified = true
        }
        assertEquals(0, calls)
        assertTrue(notified)
    }

    @Test fun sharedPressureExecutesOneGroupCommandAndReportsOutputSeparately() {
        val asi = AsiCoordinator(); val auto = SharedEncoderSmartAuto(asi); val sent = mutableListOf<Int>()
        var applied = 8_000_000
        for (n in 0..4) {
            asi.updateGroups(n * 5_000L, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            val result = auto.tick("a", n * 5_000L, members(n, true, true), o(n, true).codec,
                8_000_000, applied, "1080p", 30, true) { sent += it; true }
            if (result.submitted) applied = result.target!!
        }
        assertEquals(listOf(6_000_000), sent)
        assertEquals("SETTER_RETURNED_UNVERIFIED", asi.snapshot().independentBitrates.getValue("a").result)
        auto.tick("a", 25_000, members(5, true, true), o(5, true).codec, 8_000_000, applied, "1080p", 30, true) { true }
        val proof = auto.tick("a", 30_000, members(6, true, true), o(6, true).codec, 8_000_000, applied, "1080p", 30, true) { true }
        assertTrue(proof.notify)
        assertTrue(proof.reason.contains("receivers remain unverified"))
    }

    @Test fun sharedRecoveryRequiresFreshClearMembersAndDeviceEvidence() {
        val asi = AsiCoordinator(); val auto = SharedEncoderSmartAuto(asi); val sent = mutableListOf<Int>()
        var applied = 8_000_000
        for (n in 0..4) {
            asi.updateGroups(n * 5_000L, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            val result = auto.tick("a", n * 5_000L, members(n, true, true), o(n, true).codec,
                8_000_000, applied, "1080p", 30, true) { sent += it; true }
            if (result.submitted) applied = result.target!!
        }
        for (n in 5..30) {
            val now = n * 5_000L
            asi.observeMemory(now, false); asi.observeAudio(now, AudioEncodedProgress.State.LOCAL_PROGRESS); asi.evaluateThermal(now, 0, now, .2f, now)
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            val sample = o(n, false).copy(bytes = 2_500_000L + (n - 4L) * 3_750_000L, droppedVideo = 4)
            val current = listOf(SharedEncoderSmartAuto.Member("a", sample), SharedEncoderSmartAuto.Member("b", sample))
            val result = auto.tick("a", now, current, sample.codec, 8_000_000, applied, "1080p", 30, true) {
                if (auto.clearForIncrease("a", now, current)) { sent += it; true } else false
            }
            if (result.submitted) applied = result.target!!
        }
        assertEquals(listOf(6_000_000, 6_900_000), sent)
    }

    @Test fun sharedAutoFailedIncreaseRestoresOnceAndReportsUnknown() {
        val asi = AsiCoordinator(); val auto = SharedEncoderSmartAuto(asi); val sent = mutableListOf<Int>()
        var applied = 8_000_000; var message = ""
        for (n in 0..4) {
            asi.updateGroups(n * 5_000L, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            val result = auto.tick("a", n * 5_000L, members(n, true, true), o(n, true).codec,
                8_000_000, applied, "1080p", 30, true) { sent += it; true }
            if (result.submitted) applied = result.target!!
        }
        for (n in 5..30) {
            val now = n * 5_000L
            asi.observeMemory(now, false); asi.observeAudio(now, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.evaluateThermal(now, 0, now, .2f, now)
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            val sample = o(n, false).copy(bytes = 2_500_000L + (n - 4L) * 3_750_000L, droppedVideo = 4)
            val current = listOf(SharedEncoderSmartAuto.Member("a", sample), SharedEncoderSmartAuto.Member("b", sample))
            val result = auto.tick("a", now, current, sample.codec, 8_000_000, applied, "1080p", 30, true,
                validate = { auto.clearForIncrease("a", now, current) }) { target ->
                sent += target; target == 6_000_000
            }
            if (result.notify && asi.isBitrateTargetUncertain("a")) message = result.reason
        }
        assertEquals(listOf(6_000_000, 6_900_000, 6_000_000), sent)
        assertEquals(6_000_000, applied)
        assertTrue(asi.isBitrateTargetUncertain("a"))
        assertTrue(message.contains("previous target resubmitted"))
        assertTrue(message.contains("remains unknown"))
    }

    @Test fun missingReconnectAndMembershipChangesRebaselineBeforeActuation() {
        val asi = AsiCoordinator(); val auto = SharedEncoderSmartAuto(asi); var calls = 0
        for (n in 0..3) auto.tick("a", n * 5_000L, members(n, true, true), o(n, true).codec,
            8_000_000, 8_000_000, "1080p", 30, true) { calls++; true }
        val reconnecting = listOf(SharedEncoderSmartAuto.Member("a", o(4, true)), SharedEncoderSmartAuto.Member("b", o(4, true, gen = 2, live = false)))
        auto.tick("a", 20_000, reconnecting, o(4, true).codec, 8_000_000, 8_000_000, "1080p", 30, true) { calls++; true }
        for (n in 5..8) {
            asi.updateGroups(n * 5_000L, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            val remaining = listOf(SharedEncoderSmartAuto.Member("b", o(n, true, gen = 2)))
            auto.tick("a", n * 5_000L, remaining, o(n, true).codec, 8_000_000, 8_000_000, "1080p", 30, true) { calls++; true }
        }
        assertEquals(0, calls)
        asi.updateGroups(45_000, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
        val surviving = listOf(SharedEncoderSmartAuto.Member("b", o(9, true, gen = 2)))
        auto.tick("a", 45_000, surviving, o(9, true).codec, 8_000_000, 8_000_000, "1080p", 30, true) { calls++; true }
        assertEquals(1, calls)
    }

    @Test fun manualIncreaseNeedsFreshClearEvidenceFromEveryLiveMemberEvenWhenAutoOff() {
        val auto = SharedEncoderSmartAuto(AsiCoordinator())
        auto.tick("a", 0, members(0, false, false), o(0, false).codec, 8_000_000, 6_000_000, "1080p", 30, false) { false }
        assertFalse(auto.clearForIncrease("a", 0, members(0, false, false)))
        auto.tick("a", 5_000, members(1, false, false), o(1, false).codec, 8_000_000, 6_000_000, "1080p", 30, false) { false }
        assertTrue(auto.clearForIncrease("a", 5_000, members(1, false, false)))
        val resetCounter = members(1, false, false).map { member ->
            if (member.id == "b") member.copy(observation = member.observation!!.copy(bytes = 0)) else member
        }
        assertFalse(auto.clearForIncrease("a", 5_001, resetCounter))
        assertFalse(auto.clearForIncrease("a", 5_001, listOf(SharedEncoderSmartAuto.Member("a", o(1, false)), SharedEncoderSmartAuto.Member("b", o(1, true)))))
        assertFalse(auto.clearForIncrease("a", 20_001, members(1, false, false)))
    }
    @Test fun currentPeerPressureAndValidationFenceTheActualCommonSetter() {
        val asi = AsiCoordinator(); val auto = SharedEncoderSmartAuto(asi)
        var calls = 0
        for (n in 0..4) {
            val now = n * 5_000L
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            val current = members(n, true, true)
            auto.tick("a", now, current, o(n, true).codec, 8_000_000, 8_000_000, "1080p", 30, true,
                validate = { _ -> auto.clearForDecrease("a", now, current.map { member ->
                    if (member.id == "b") member.copy(observation = member.observation!!.copy(queued = 0)) else member
                }) }) { calls++; true }
        }
        assertEquals(0, calls)
        assertEquals("REJECTED", asi.snapshot().independentBitrates.getValue("a").result)
        assertFalse(asi.isBitrateTargetUncertain("a"))
        val original = members(4, true, true)
        assertTrue(auto.clearForDecrease("a", 20_000, original))
        assertFalse(auto.clearForDecrease("a", 20_000, original.map {
            if (it.id == "b") it.copy(observation = it.observation!!.copy(generation = 2)) else it
        }))
        assertFalse(auto.clearForDecrease("a", 20_000, original.drop(1)))
        assertFalse(auto.clearForDecrease("a", 20_000, original.map {
            if (it.id == "b") it.copy(observation = it.observation!!.copy(queueHighWater = 0)) else it
        }))
        assertFalse(auto.clearForDecrease("a", 35_001, original))
    }

}
