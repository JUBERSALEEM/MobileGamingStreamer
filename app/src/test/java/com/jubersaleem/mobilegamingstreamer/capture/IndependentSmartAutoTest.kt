package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IndependentSmartAutoTest {
    private fun observation(n: Int, generation: Long = 1, pressure: Boolean = true, live: Boolean = true) =
        IndependentSmartAuto.Observation(generation, n * 625_000L, if (pressure) 100 else 0, 90,
            if (pressure) n.toLong() else 0, 0, EncoderOutputCounter.Snapshot(n * 150L, n * 1_000_000L), live, true)

    @Test fun disabledAutoStillObservesTransportAndManualCodecOutputWithoutIssuingAutoCommands() {
        val asi = AsiCoordinator(); val auto = IndependentSmartAuto(asi); var calls = 0
        asi.updateGroups(0, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
        val manual = asi.requestManualBitrates(0, listOf(AsiCoordinator.ManualBitrateRequest("a", 6_000_000, 8_000_000, false)))
        assertTrue(asi.executeBitrate(0, "a", manual.manualBitrates.getValue("a").commandId!!) { true })
        for (n in 1..4) {
            asi.updateGroups(n * 5_000L, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            auto.tick("a", n * 5_000L, observation(n, pressure = false), 8_000_000, 6_000_000, "1080p", 30, false) { calls++; true }
        }
        assertEquals(0, calls)
        assertNotNull(asi.snapshot().executedBitrates.getValue("a").output)
        assertEquals(AsiCoordinator.Risk.CLEAR, asi.snapshot().networkRisk)
        assertEquals(true, asi.snapshot().independentNetworks.getValue("a").transportProgress)
    }

    @Test fun silentOrResetSocketCannotBeReportedAsClearEvenWithCodecProgress() {
        val asi = AsiCoordinator(); val auto = IndependentSmartAuto(asi)
        asi.updateGroups(0, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
        auto.tick("a", 0, observation(0, pressure = false), 8_000_000, 8_000_000, "1080p", 30, true) { false }
        auto.tick("a", 5_000, observation(1, pressure = false).copy(bytes = 0), 8_000_000, 8_000_000, "1080p", 30, true) { false }
        assertEquals(AsiCoordinator.Risk.UNKNOWN, asi.snapshot().networkRisk)
        auto.tick("a", 10_000, observation(2, pressure = false), 8_000_000, 8_000_000, "1080p", 30, true) { false }
        assertEquals(AsiCoordinator.Risk.CLEAR, asi.snapshot().networkRisk)
        auto.tick("a", 15_000, observation(3, pressure = false).copy(bytes = 1), 8_000_000, 8_000_000, "1080p", 30, true) { false }
        assertEquals(AsiCoordinator.Risk.UNKNOWN, asi.snapshot().networkRisk)
    }

    @Test fun independentManualIncreaseRechecksCurrentTransportEvenWithAutoDisabled() {
        val auto = IndependentSmartAuto(AsiCoordinator())
        auto.tick("a", 0, observation(0, pressure = false), 8_000_000, 6_000_000, "1080p", 30, false) { false }
        auto.tick("a", 5_000, observation(1, pressure = false), 8_000_000, 6_000_000, "1080p", 30, false) { false }
        val current = observation(1, pressure = false)
        assertTrue(auto.clearForIncrease("a", 5_000, current))
        assertFalse(auto.clearForIncrease("a", 5_001, current.copy(generation = 2)))
        assertFalse(auto.clearForIncrease("a", 5_001, current.copy(live = false)))
        assertFalse(auto.clearForIncrease("a", 5_001, current.copy(captureHealthy = false)))
        assertFalse(auto.clearForIncrease("a", 5_001, current.copy(droppedVideo = 1)))
        assertFalse(auto.clearForIncrease("a", 5_001, current.copy(queued = current.queueHighWater)))
        assertFalse(auto.clearForIncrease("a", 5_001, current.copy(bytes = 0)))
        assertFalse(auto.clearForIncrease("a", 20_001, current))
    }

    @Test fun congestionExecutesOnlyTheAffectedEncoderAndRecordsPostCommandCodecEvidence() {
        val asi = AsiCoordinator(); val auto = IndependentSmartAuto(asi)
        val calls = mutableListOf<Pair<String, Int>>()
        var a = 8_000_000; var b = 8_000_000
        for (n in 0..4) {
            asi.updateGroups(n * 5_000L, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false), AsiCoordinator.GroupInput("b", 30, 30, 2, false)), true)
            val now = n * 5_000L
            val aResult = auto.tick("a", now, observation(n), 8_000_000, a, "1080p", 30, true) {
                calls += "a" to it; true
            }
            if (aResult.submitted) a = aResult.target!!
            val bResult = auto.tick("b", now, observation(n, pressure = false), 8_000_000, b, "1080p", 30, true) {
                calls += "b" to it; true
            }
            if (bResult.submitted) b = bResult.target!!
        }
        assertEquals(listOf("a" to 6_000_000), calls)
        assertEquals(8_000_000, b)
        assertEquals("SETTER_RETURNED_UNVERIFIED", asi.snapshot().independentBitrates.getValue("a").result)
        assertEquals("AUTO", asi.snapshot().executedBitrates.getValue("a").source)
        // First window after the setter starts at the setter time; only the
        // next entirely post-command window is retained as codec evidence.
        auto.tick("a", 25_000, observation(5), 8_000_000, a, "1080p", 30, true) { false }
        val verified = auto.tick("a", 30_000, observation(6), 8_000_000, a, "1080p", 30, true) { false }
        assertNotNull(asi.snapshot().executedBitrates.getValue("a").output)
        assertTrue(verified.notify)
        assertTrue(verified.reason.contains("Post-command codec output observed"))
        assertTrue(verified.reason.contains("receiver remain unverified"))
    }

    @Test fun silentPostCommandOutputIsReportedAndFurtherChangesHeld() {
        val asi = AsiCoordinator(); val auto = IndependentSmartAuto(asi)
        var target = 8_000_000; var calls = 0
        for (n in 0..4) {
            asi.updateGroups(n * 5_000L, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            val result = auto.tick("a", n * 5_000L, observation(n), 8_000_000, target, "1080p", 30, true) { calls++; true }
            if (result.submitted) target = result.target!!
        }
        val frozen = observation(4).codec
        auto.tick("a", 25_000, observation(5).copy(codec = frozen), 8_000_000, target, "1080p", 30, true) { calls++; true }
        val result = auto.tick("a", 30_000, observation(6).copy(codec = frozen), 8_000_000, target, "1080p", 30, true) { calls++; true }
        assertEquals(1, calls)
        assertTrue(result.notify)
        assertTrue(result.reason.contains("No codec output observed"))
    }

    @Test fun setterFailureRetainsTargetAndRetirementPreventsLaterExecution() {
        val asi = AsiCoordinator(); val auto = IndependentSmartAuto(asi)
        var calls = 0
        for (n in 0..4) {
            asi.updateGroups(n * 5_000L, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            auto.tick("a", n * 5_000L, observation(n), 8_000_000, 8_000_000, "1080p", 30, true) { calls++; false }
        }
        assertEquals(1, calls)
        assertEquals("FAILED", asi.snapshot().independentBitrates.getValue("a").result)
        assertTrue(asi.snapshot().executedBitrates.isEmpty())
        asi.retire()
        for (n in 5..10) auto.tick("a", n * 5_000L, observation(n), 8_000_000, 8_000_000, "1080p", 30, true) { calls++; true }
        assertEquals(1, calls)
    }

    @Test fun reconnectDisabledAndNoEncoderOutputRebaselineInsteadOfActuating() {
        val asi = AsiCoordinator(); val auto = IndependentSmartAuto(asi); var calls = 0
        for (n in 0..3) auto.tick("a", n * 5_000L, observation(n), 8_000_000, 8_000_000, "1080p", 30, true) { calls++; true }
        auto.tick("a", 20_000, observation(4, generation = 2), 8_000_000, 8_000_000, "1080p", 30, true) { calls++; true }
        auto.tick("a", 25_000, observation(5, generation = 2), 8_000_000, 8_000_000, "1080p", 30, false) { calls++; true }
        for (n in 6..10) {
            val silent = observation(n, generation = 2).copy(codec = EncoderOutputCounter.Snapshot(900, 6_000_000))
            auto.tick("a", n * 5_000L, silent, 8_000_000, 8_000_000, "1080p", 30, true) { calls++; true }
        }
        assertEquals(0, calls)
    }

    @Test fun healthyIndependentOutputRecoversOnlyAfterEvidenceAndCooldown() {
        val asi = AsiCoordinator(); val auto = IndependentSmartAuto(asi)
        var target = 8_000_000; val submitted = mutableListOf<Int>()
        for (n in 0..4) {
            asi.updateGroups(n * 5_000L, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            val result = auto.tick("a", n * 5_000L, observation(n), 8_000_000, target, "1080p", 30, true) { submitted += it; true }
            if (result.submitted) target = result.target!!
        }
        for (n in 5..30) {
            val now = n * 5_000L
            asi.observeMemory(now, false); asi.observeAudio(now, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.evaluateThermal(now, 0, now, .2f, now)
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            val sample = observation(n, pressure = false).copy(bytes = 2_500_000L + (n - 4L) * 3_750_000L, droppedVideo = 4)
            val result = auto.tick("a", now, sample, 8_000_000, target, "1080p", 30, true) { submitted += it; true }
            if (result.submitted) target = result.target!!
        }
        assertEquals(listOf(6_000_000, 6_900_000), submitted)
    }

    @Test fun realAutoRecoveryFailureResubmitsPreviousTargetAndHoldsUnknown() {
        val asi = AsiCoordinator(); val auto = IndependentSmartAuto(asi)
        var target = 8_000_000; val calls = mutableListOf<Int>()
        for (n in 0..4) {
            asi.updateGroups(n * 5_000L, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            val result = auto.tick("a", n * 5_000L, observation(n), 8_000_000, target, "1080p", 30, true) {
                calls += it; true
            }
            if (result.submitted) target = result.target!!
        }
        var message = ""
        for (n in 5..30) {
            val now = n * 5_000L
            asi.observeMemory(now, false); asi.observeAudio(now, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.evaluateThermal(now, 0, now, .2f, now)
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            val sample = observation(n, pressure = false).copy(bytes = 2_500_000L + (n - 4L) * 3_750_000L, droppedVideo = 4)
            val result = auto.tick("a", now, sample, 8_000_000, target, "1080p", 30, true) {
                calls += it
                it == 6_000_000
            }
            if (result.notify && asi.isBitrateTargetUncertain("a")) message = result.reason
        }
        assertEquals(listOf(6_000_000, 6_900_000, 6_000_000), calls)
        assertEquals(6_000_000, target)
        assertTrue(asi.isBitrateTargetUncertain("a"))
        assertTrue(message.contains("previous target resubmitted"))
        assertTrue(message.contains("remains unknown"))
    }

    @Test fun healthyRecoveryNeedsFreshDeviceAndEncoderSafety() {
        val asi = AsiCoordinator()
        var last: AsiCoordinator.ManualBitratePlan? = null
        var issuedAt = 0L
        for (n in 0..20) {
            val now = n * 5_000L
            issuedAt = now
            asi.observeMemory(now, false); asi.observeAudio(now, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.evaluateThermal(now, 0, now, .2f, now)
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            val sample = SustainableAbrPolicy.Sample(now, n * 3_750_000L, 6_000_000,
                8_000_000, 4_000_000, true, false)
            last = asi.evaluateIndependentNetwork("a", sample, "1080p", 30, true, transportProgress = true).independentBitrates.getValue("a")
            if (last.commandedBps != null) break
        }
        assertEquals(6_900_000, last!!.commandedBps)
        asi.observeMemory(issuedAt + 1, true)
        var calls = 0
        assertFalse(asi.executeBitrate(issuedAt + 1, "a", last.commandId!!) { calls++; true })
        assertEquals(0, calls)
    }

    @Test fun manualSubmissionCooldownSurvivesReconnectionAndEvidenceReset() {
        val asi = AsiCoordinator(); val auto = IndependentSmartAuto(asi)
        asi.noteIndependentManualSubmission("a", 0, 8_000_000)
        var calls = 0
        val times = listOf(1_000L, 5_000L, 10_000L, 15_000L, 19_000L)
        times.forEachIndexed { n, time ->
            asi.updateGroups(time, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            auto.tick("a", time, observation(n, generation = 2), 8_000_000, 8_000_000, "1080p", 30, true) { calls++; true }
        }
        assertEquals(0, calls)
        asi.updateGroups(21_000, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
        auto.tick("a", 21_000, observation(5, generation = 2), 8_000_000, 8_000_000, "1080p", 30, true) { calls++; true }
        assertEquals(1, calls)
    }

    @Test fun interruptedCaptureCancelsPendingAutomaticDownshiftBeforeCodecSetter() {
        val asi = AsiCoordinator()
        val group = AsiCoordinator.GroupInput("a", 30, 30, 2, false)
        asi.updateGroups(0, listOf(group), true)
        var proposal: AsiCoordinator.ManualBitratePlan? = null
        for (n in 0..3) {
            val sample = SustainableAbrPolicy.Sample(n * 5_000L, n * 625_000L, 8_000_000, 8_000_000, 4_000_000, true, true)
            proposal = asi.evaluateIndependentNetwork("a", sample, "1080p", 30, true).independentBitrates.getValue("a")
        }
        val id = checkNotNull(proposal?.commandId)
        asi.updateGroups(15_001, listOf(group), false) // capture stopped after proposal
        var calls = 0
        assertFalse(asi.executeBitrate(15_001, "a", id) { calls++; true })
        assertEquals(0, calls)
        assertEquals("REJECTED", asi.snapshot().independentBitrates.getValue("a").result)
    }

    @Test fun unknownStaleOrRetiredGroupCannotExecuteAutomaticDownshift() {
        for (condition in listOf("unknown", "stale", "removed")) {
            val asi = AsiCoordinator()
            val group = AsiCoordinator.GroupInput("a", 30, 30, 2, false)
            asi.updateGroups(0, listOf(group), true)
            var proposal: AsiCoordinator.ManualBitratePlan? = null
            for (n in 0..3) {
                val sample = SustainableAbrPolicy.Sample(n * 5_000L, n * 625_000L, 8_000_000, 8_000_000, 4_000_000, true, true)
                proposal = asi.evaluateIndependentNetwork("a", sample, "1080p", 30, true).independentBitrates.getValue("a")
            }
            when (condition) {
                "unknown" -> asi.updateGroups(15_001, listOf(group), null)
                "removed" -> asi.updateGroups(15_001, emptyList(), true)
                // The group sample from time 0 is older than 15 seconds;
                // the command itself was just issued at 15 seconds.
            }
            var calls = 0
            assertFalse(asi.executeBitrate(15_001, "a", checkNotNull(proposal?.commandId)) { calls++; true })
            assertEquals(0, calls)
            assertEquals(if (condition == "removed") "SUPERSEDED" else "REJECTED", asi.snapshot().independentBitrates.getValue("a").result)
        }
    }

    @Test fun manualDownshiftRemainsAvailableDuringCaptureInterruption() {
        val asi = AsiCoordinator()
        asi.updateGroups(0, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), false)
        val command = asi.requestManualBitrates(1, listOf(AsiCoordinator.ManualBitrateRequest("a", 4_000_000, 8_000_000, false)))
            .manualBitrates.getValue("a")
        assertTrue(asi.executeBitrate(1, "a", checkNotNull(command.commandId)) { true })
        assertEquals("SETTER_RETURNED_UNVERIFIED", asi.snapshot().manualBitrates.getValue("a").result)
    }

    @Test fun manualCommandSupersedesAutomaticCommandBeforeExecution() {
        val asi = AsiCoordinator()
        var proposal: AsiCoordinator.ManualBitratePlan? = null
        for (n in 0..3) {
            val sample = SustainableAbrPolicy.Sample(n * 5_000L, n * 625_000L, 8_000_000, 8_000_000, 4_000_000, true, true)
            proposal = asi.evaluateIndependentNetwork("a", sample, "1080p", 30, true).independentBitrates.getValue("a")
        }
        assertNotNull(proposal!!.commandId)
        val manual = asi.requestManualBitrates(15_001, listOf(AsiCoordinator.ManualBitrateRequest("a", 4_000_000, 8_000_000, false))).manualBitrates.getValue("a")
        var calls = 0
        assertFalse(asi.executeBitrate(15_001, "a", proposal.commandId!!) { calls++; true })
        assertTrue(asi.executeBitrate(15_001, "a", manual.commandId!!) { calls++; true })
        assertEquals(1, calls)
    }
    @Test fun ownerValidationRefusalDoesNotPretendSetterFailed() {
        val asi = AsiCoordinator(); val auto = IndependentSmartAuto(asi); var calls = 0
        for (n in 0..4) {
            val now = n * 5_000L
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            auto.tick("a", now, observation(n), 8_000_000, 8_000_000, "1080p", 30, true,
                validate = { false }) { calls++; true }
        }
        assertEquals(0, calls)
        val rejected = asi.snapshot().independentBitrates.getValue("a")
        assertEquals("REJECTED", rejected.result)
        assertEquals(null, rejected.commandedBps)
        assertEquals(null, rejected.commandId)
        assertFalse(asi.isBitrateTargetUncertain("a"))
        // A rejected precondition does not permanently poison the codec target.
        for (n in 5..7) {
            val now = n * 5_000L
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            auto.tick("a", now, observation(n), 8_000_000, 8_000_000, "1080p", 30, true,
                validate = { true }) { calls++; true }
        }
        assertEquals(1, calls)
        assertEquals("SETTER_RETURNED_UNVERIFIED", asi.snapshot().independentBitrates.getValue("a").result)
    }

    @Test fun automaticDecreaseRechecksCurrentPressureAndGeneration() {
        val auto = IndependentSmartAuto(AsiCoordinator())
        auto.tick("a", 0, observation(0), 8_000_000, 8_000_000, "1080p", 30, true) { false }
        auto.tick("a", 5_000, observation(1), 8_000_000, 8_000_000, "1080p", 30, true) { false }
        val current = observation(1)
        assertTrue(auto.clearForDecrease("a", 5_000, current))
        assertFalse(auto.clearForDecrease("a", 5_000, current.copy(queued = 0)))
        assertFalse(auto.clearForDecrease("a", 5_000, current.copy(generation = 2)))
        assertFalse(auto.clearForDecrease("a", 5_000, current.copy(captureHealthy = false)))
        assertFalse(auto.clearForDecrease("a", 5_000, current.copy(queueHighWater = 0)))
        assertFalse(auto.clearForDecrease("a", 5_000, current.copy(queued = -1)))
        assertFalse(auto.clearForDecrease("a", 20_001, current))
        assertTrue(auto.clearForDecrease("a", 5_001, current.copy(queued = 0, droppedVideo = current.droppedVideo + 1)))
    }

}
