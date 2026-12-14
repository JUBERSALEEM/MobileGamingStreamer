package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaGraphTransactionTest {
    private fun baseSpec(
        groupId: String = "group-a",
        width: Int = 1280,
        height: Int = 720,
        fps: Int = 30,
        bitrateBps: Int = 3_500_000,
        destinations: Set<String> = setOf("yt", "tw")
    ) = MediaGraphTransaction.Spec(
        groupId = groupId,
        width = width,
        height = height,
        fps = fps,
        bitrateBps = bitrateBps,
        videoCodec = "H264",
        encoderName = "c2.hw.avc",
        audioSampleRate = 48_000,
        audioStereo = true,
        audioBitrateBps = 128_000,
        audioInputGeneration = 1L,
        destinationIds = destinations
    )

    private fun directConstraints(
        ceilingBps: Int = 6_000_000,
        minBps: Int = 500_000,
        ceilingFps: Int = 60
    ) = MediaGraphTransaction.Constraints(
        architecture = MediaGraphTransaction.Architecture.DIRECT_DUAL_ENGINE,
        manualCeilingBps = ceilingBps,
        minBitrateBps = minBps,
        manualCeilingFps = ceilingFps
    )

    private class FakeHarness(
        var activeSpec: MediaGraphTransaction.Spec,
        var fence: MediaGraphTransaction.Fence = MediaGraphTransaction.Fence(
            sessionId = 10L,
            groupGeneration = 1L,
            captureGeneration = 1L,
            memberGenerations = activeSpec.destinationIds.associateWith { 1L }
        ),
        var prepareResult: String? = "candidate-encoder-1",
        var switchSuccess: Boolean = true,
        var appliedReadbackOverride: MediaGraphTransaction.Spec? = null,
        var rollbackSuccess: Boolean = true,
        var restoredReadbackOverride: MediaGraphTransaction.Spec? = null,
        val onPrepare: () -> Unit = {},
        val onSwitch: () -> Unit = {}
    ) : MediaGraphTransaction.Hooks<String> {
        var preparedCount = 0
        var switchedCount = 0
        var committedCount = 0
        var rollbackCount = 0
        var cleanupCount = 0

        override fun currentFence(): MediaGraphTransaction.Fence = fence

        override fun prepareCandidate(requested: MediaGraphTransaction.Spec): String? {
            preparedCount++
            onPrepare()
            return prepareResult
        }

        override fun switchToCandidate(candidate: String, requested: MediaGraphTransaction.Spec): Boolean {
            switchedCount++
            onSwitch()
            if (switchSuccess) activeSpec = requested
            return switchSuccess
        }

        override fun readbackApplied(): MediaGraphTransaction.Spec? =
            appliedReadbackOverride ?: activeSpec

        override fun commitCandidate(candidate: String) {
            committedCount++
        }

        override fun rollbackToPrior(prior: MediaGraphTransaction.Spec, candidate: String?): Boolean {
            rollbackCount++
            if (rollbackSuccess) activeSpec = prior
            return rollbackSuccess
        }

        override fun readbackRestored(): MediaGraphTransaction.Spec? =
            restoredReadbackOverride ?: activeSpec

        override fun cleanupCandidate(candidate: String?) {
            cleanupCount++
        }
    }

    @Test
    fun prepareSwitchVerifyAndCommitFollowsFourPhaseLifecycle() {
        val tx = MediaGraphTransaction(sessionId = 10L)
        val current = baseSpec()
        val requested = current.copy(width = 1920, height = 1080, fps = 60, bitrateBps = 5_500_000)
        val harness = FakeHarness(current)

        val switched = tx.execute(
            nowMs = 1_000L,
            kind = MediaGraphTransaction.Kind.VIDEO_PROFILE,
            current = current,
            requested = requested,
            constraints = directConstraints(),
            hooks = harness
        )
        assertEquals(MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM, switched.state)
        assertEquals(requested, switched.appliedReadback)
        assertTrue(tx.isAwaitingDownstream("group-a"))
        assertEquals(0, harness.committedCount)

        // Partial destination verification keeps the transaction awaiting downstream proof
        val partial = tx.observeDownstream(
            groupId = "group-a",
            nowMs = 4_000L,
            nonTerminalDestinations = setOf("yt", "tw"),
            verifiedDestinations = setOf("yt"),
            codecConsistent = true
        )!!
        assertEquals(MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM, partial.state)
        assertEquals(setOf("yt"), partial.verifiedDestinations)
        assertEquals(0, harness.committedCount)

        // A later observation of just the other member must not reuse old proof.
        val otherOnly = tx.observeDownstream(
            groupId = "group-a", nowMs = 5_000L,
            nonTerminalDestinations = setOf("yt", "tw"),
            verifiedDestinations = setOf("tw"), codecConsistent = true
        )!!
        assertEquals(MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM, otherOnly.state)
        assertEquals(setOf("tw"), otherOnly.verifiedDestinations)

        // A single observation must show all affected destinations ready.
        val committed = tx.observeDownstream(
            groupId = "group-a",
            nowMs = 6_000L,
            nonTerminalDestinations = setOf("yt", "tw"),
            verifiedDestinations = setOf("yt", "tw"),
            codecConsistent = true
        )!!
        assertEquals(MediaGraphTransaction.State.COMMITTED_DOWNSTREAM_VERIFIED, committed.state)
        assertEquals(setOf("yt", "tw"), committed.verifiedDestinations)
        assertEquals(1, harness.committedCount)
        assertEquals(0, harness.rollbackCount)
        assertFalse(tx.isAwaitingDownstream("group-a"))
    }

    @Test
    fun prepareFailureAbortsWithoutTouchingActiveSpec() {
        val tx = MediaGraphTransaction(sessionId = 10L)
        val current = baseSpec()
        val requested = current.copy(bitrateBps = 4_500_000)
        val harness = FakeHarness(current, prepareResult = null)

        val outcome = tx.execute(
            nowMs = 1_000L,
            kind = MediaGraphTransaction.Kind.VIDEO_PROFILE,
            current = current,
            requested = requested,
            constraints = directConstraints(),
            hooks = harness
        )
        assertEquals(MediaGraphTransaction.State.ABORTED_PREPARE_FAILED, outcome.state)
        assertEquals(current, harness.activeSpec)
        assertEquals(0, harness.switchedCount)
        assertEquals(1, harness.cleanupCount)
    }

    @Test
    fun switchOrAppliedReadbackMismatchLeavesDownstreamRollbackUnverified() {
        val tx = MediaGraphTransaction(sessionId = 10L)
        val current = baseSpec()
        val requested = current.copy(fps = 60, bitrateBps = 5_000_000)
        // Simulate a vendor encoder that accepted the switch call but read back 30 fps instead of 60 fps
        val harness = FakeHarness(
            current,
            appliedReadbackOverride = requested.copy(fps = 30)
        )

        val outcome = tx.execute(
            nowMs = 1_000L,
            kind = MediaGraphTransaction.Kind.VIDEO_PROFILE,
            current = current,
            requested = requested,
            constraints = directConstraints(),
            hooks = harness
        )
        assertEquals(MediaGraphTransaction.State.ROLLBACK_UNVERIFIED, outcome.state)
        assertTrue(outcome.reason.contains("downstream restoration unverified"))
        assertEquals(current, outcome.restoredReadback)
        assertEquals(current, harness.activeSpec)
        assertEquals(1, harness.rollbackCount)
        assertEquals(1, harness.cleanupCount)
        assertTrue(tx.hasUncertainRollback("group-a"))
        val blocked = tx.execute(2_000L, MediaGraphTransaction.Kind.VIDEO_PROFILE, current, requested,
            directConstraints(), hooks = harness)
        assertEquals(outcome.transactionId, blocked.transactionId)
        assertEquals(MediaGraphTransaction.State.ROLLBACK_UNVERIFIED, blocked.state)
        assertEquals(1, harness.rollbackCount)
    }

    @Test
    fun unverifiedRollbackIsMarkedDistinctlyWhenRestoreReadbackDisagrees() {
        val tx = MediaGraphTransaction(sessionId = 10L)
        val current = baseSpec()
        val requested = current.copy(fps = 60)
        val harness = FakeHarness(
            current,
            switchSuccess = false,
            rollbackSuccess = false,
            restoredReadbackOverride = current.copy(fps = 15)
        )

        val outcome = tx.execute(
            nowMs = 1_000L,
            kind = MediaGraphTransaction.Kind.VIDEO_PROFILE,
            current = current,
            requested = requested,
            constraints = directConstraints(),
            hooks = harness
        )
        assertEquals(MediaGraphTransaction.State.ROLLBACK_UNVERIFIED, outcome.state)
        assertTrue(tx.hasUncertainRollback("group-a"))
    }

    @Test
    fun downstreamTimeoutOrCodecContradictionRollsBackToPriorConfiguration() {
        val tx = MediaGraphTransaction(sessionId = 10L, verificationTimeoutMs = 15_000L)
        val current = baseSpec()
        val requested = current.copy(width = 1920, height = 1080, bitrateBps = 5_000_000)
        val harness = FakeHarness(current)

        val switched = tx.execute(
            nowMs = 1_000L,
            kind = MediaGraphTransaction.Kind.VIDEO_PROFILE,
            current = current,
            requested = requested,
            constraints = directConstraints(),
            hooks = harness
        )
        assertEquals(MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM, switched.state)

        // At deadline (16_000ms), only "yt" verified, "tw" never verified post-switch media
        val rolledBack = tx.observeDownstream(
            groupId = "group-a",
            nowMs = 16_000L,
            nonTerminalDestinations = setOf("yt", "tw"),
            verifiedDestinations = setOf("yt"),
            codecConsistent = true
        )!!
        assertEquals(MediaGraphTransaction.State.ROLLBACK_UNVERIFIED, rolledBack.state)
        assertTrue(rolledBack.reason.contains("downstream restoration unverified"))
        assertEquals(current, rolledBack.restoredReadback)
        assertEquals(current, harness.activeSpec)
        assertEquals(1, harness.rollbackCount)
        assertEquals(1, harness.cleanupCount)
    }

    @Test
    fun constraintsAndUnsupportedTransitionsAreExplicitlyRejectedBeforePreparation() {
        val tx = MediaGraphTransaction(sessionId = 10L)
        val current = baseSpec()
        val harness = FakeHarness(current)

        // 1. Altering selected destinations is rejected
        val destChange = tx.execute(
            nowMs = 1_000L,
            kind = MediaGraphTransaction.Kind.VIDEO_PROFILE,
            current = current,
            requested = current.copy(destinationIds = setOf("yt")),
            constraints = directConstraints(),
            hooks = harness
        )
        assertEquals(MediaGraphTransaction.State.REJECTED_CONSTRAINTS, destChange.state)

        // 2. Orientation flip (landscape -> portrait) is rejected
        val orientationFlip = tx.execute(
            nowMs = 1_000L,
            kind = MediaGraphTransaction.Kind.VIDEO_PROFILE,
            current = current,
            requested = current.copy(width = 720, height = 1280),
            constraints = directConstraints(),
            hooks = harness
        )
        assertEquals(MediaGraphTransaction.State.REJECTED_CONSTRAINTS, orientationFlip.state)

        // 3. Exceeding manual bitrate or FPS ceiling is rejected
        val overCeiling = tx.execute(
            nowMs = 1_000L,
            kind = MediaGraphTransaction.Kind.VIDEO_BITRATE,
            current = current,
            requested = current.copy(bitrateBps = 7_000_000),
            constraints = directConstraints(ceilingBps = 6_000_000),
            hooks = harness
        )
        assertEquals(MediaGraphTransaction.State.REJECTED_CONSTRAINTS, overCeiling.state)

        // 4. Shared RootEncoder mid-session resolution swap is rejected as unsupported
        val sharedResolution = tx.execute(
            nowMs = 1_000L,
            kind = MediaGraphTransaction.Kind.VIDEO_PROFILE,
            current = current,
            requested = current.copy(width = 1920, height = 1080),
            constraints = MediaGraphTransaction.Constraints(
                architecture = MediaGraphTransaction.Architecture.SHARED_ROOTENCODER,
                manualCeilingBps = 6_000_000,
                manualCeilingFps = 60
            ),
            hooks = harness
        )
        assertEquals(MediaGraphTransaction.State.REJECTED_UNSUPPORTED, sharedResolution.state)

        // 5. Mid-session AAC sample-rate or channel-count change is rejected as unsupported
        val audioFormat = tx.execute(
            nowMs = 1_000L,
            kind = MediaGraphTransaction.Kind.AUDIO_FORMAT,
            current = current,
            requested = current.copy(audioSampleRate = 44_100),
            constraints = directConstraints(),
            hooks = harness
        )
        assertEquals(MediaGraphTransaction.State.REJECTED_UNSUPPORTED, audioFormat.state)
        assertEquals(0, harness.preparedCount)
    }

    @Test
    fun generationChangeDuringPreparationOrVerificationTriggersCleanupAndRollback() {
        val tx = MediaGraphTransaction(sessionId = 10L)
        val current = baseSpec()
        val requested = current.copy(bitrateBps = 4_500_000)
        lateinit var harness: FakeHarness
        harness = FakeHarness(
            current,
            onPrepare = {
                // Destination "tw" reconnects to generation 2 while candidate is being prepared
                harness.fence = harness.fence.copy(
                    memberGenerations = mapOf("yt" to 1L, "tw" to 2L)
                )
            }
        )

        val expired = tx.execute(
            nowMs = 1_000L,
            kind = MediaGraphTransaction.Kind.VIDEO_PROFILE,
            current = current,
            requested = requested,
            constraints = directConstraints(),
            hooks = harness
        )
        assertEquals(MediaGraphTransaction.State.SUPERSEDED_OR_EXPIRED, expired.state)
        assertEquals(0, harness.switchedCount)
        assertEquals(1, harness.cleanupCount)
    }

    @Test
    fun siblingEncoderGroupsExecuteIndependentlyAndSessionRetireRollsBackPendingGroup() {
        val tx = MediaGraphTransaction(sessionId = 10L)
        val specA = baseSpec(groupId = "group-a", destinations = setOf("yt"))
        val specB = baseSpec(groupId = "group-b", destinations = setOf("tw"))
        val harnessA = FakeHarness(specA)
        val harnessB = FakeHarness(specB)

        val outA = tx.execute(
            nowMs = 1_000L,
            kind = MediaGraphTransaction.Kind.VIDEO_PROFILE,
            current = specA,
            requested = specA.copy(bitrateBps = 4_500_000),
            constraints = directConstraints(),
            hooks = harnessA
        )
        val outB = tx.execute(
            nowMs = 1_000L,
            kind = MediaGraphTransaction.Kind.VIDEO_PROFILE,
            current = specB,
            requested = specB.copy(bitrateBps = 4_000_000),
            constraints = directConstraints(),
            hooks = harnessB
        )
        assertEquals(MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM, outA.state)
        assertEquals(MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM, outB.state)

        // Commit group-a while group-b is still awaiting downstream proof
        val committedA = tx.observeDownstream(
            groupId = "group-a",
            nowMs = 3_000L,
            nonTerminalDestinations = setOf("yt"),
            verifiedDestinations = setOf("yt"),
            codecConsistent = true
        )!!
        assertEquals(MediaGraphTransaction.State.COMMITTED_DOWNSTREAM_VERIFIED, committedA.state)

        // Retire session: group-b rolls back and verifies restoration; group-a remains committed
        tx.retire(nowMs = 4_000L)
        val snapshot = tx.snapshot()
        assertEquals(MediaGraphTransaction.State.COMMITTED_DOWNSTREAM_VERIFIED, snapshot.getValue("group-a").state)
        assertEquals(MediaGraphTransaction.State.ROLLBACK_UNVERIFIED, snapshot.getValue("group-b").state)
        assertEquals(specB, harnessB.activeSpec)
    }

    @Test
    fun liveVideoProfileCodecSwitchAdvancesEncoderGenerationAndVerifiesOrRollsBack() {
        val tx = MediaGraphTransaction(sessionId = 10L, verificationTimeoutMs = 15_000L)
        val current = baseSpec(width = 1920, height = 1080, fps = 60, bitrateBps = 5_000_000)
        val requested = current.copy(width = 1280, height = 720, fps = 60, bitrateBps = 3_500_000)
        var currentGroupGen = 1L
        var activeSpec = current
        var rollbackCount = 0

        val hooks = object : MediaGraphTransaction.Hooks<MediaGraphTransaction.Spec> {
            override fun currentFence(): MediaGraphTransaction.Fence = MediaGraphTransaction.Fence(
                sessionId = 10L,
                groupGeneration = currentGroupGen,
                captureGeneration = 1L,
                memberGenerations = mapOf("yt" to 1L, "tw" to 1L)
            )
            override fun prepareCandidate(requested: MediaGraphTransaction.Spec): MediaGraphTransaction.Spec = requested
            override fun switchToCandidate(candidate: MediaGraphTransaction.Spec, requested: MediaGraphTransaction.Spec): Boolean {
                currentGroupGen += 1L
                activeSpec = candidate
                return true
            }
            override fun readbackApplied(): MediaGraphTransaction.Spec = activeSpec
            override fun rollbackToPrior(prior: MediaGraphTransaction.Spec, candidate: MediaGraphTransaction.Spec?): Boolean {
                rollbackCount++
                currentGroupGen += 1L
                activeSpec = prior
                return true
            }
            override fun readbackRestored(): MediaGraphTransaction.Spec = activeSpec
            override fun cleanupCandidate(candidate: MediaGraphTransaction.Spec?) {}
        }

        val switched = tx.execute(
            nowMs = 1_000L,
            kind = MediaGraphTransaction.Kind.VIDEO_PROFILE,
            current = current,
            requested = requested,
            constraints = directConstraints(),
            hooks = hooks
        )
        assertEquals(MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM, switched.state)
        assertEquals(2L, switched.fence.groupGeneration)
        assertEquals(requested, activeSpec)

        val committed = tx.observeDownstream(
            groupId = "group-a",
            nowMs = 2_000L,
            nonTerminalDestinations = setOf("yt", "tw"),
            verifiedDestinations = setOf("yt", "tw"),
            codecConsistent = true
        )!!
        assertEquals(MediaGraphTransaction.State.COMMITTED_DOWNSTREAM_VERIFIED, committed.state)
        assertEquals(0, rollbackCount)
    }
    @Test fun losingAMemberDuringVerificationCannotQualifyTheRemainingMember() {
        val tx = MediaGraphTransaction(sessionId = 10L)
        val current = baseSpec()
        val harness = FakeHarness(current)
        tx.execute(1_000L, MediaGraphTransaction.Kind.VIDEO_PROFILE, current,
            current.copy(fps = 60), directConstraints(), hooks = harness)
        // A terminal or omitted destination is not proof of its recovery.
        harness.fence = harness.fence.copy(memberGenerations = mapOf("yt" to 1L))
        val result = tx.observeDownstream("group-a", 2_000L, setOf("yt"), setOf("yt"), true)!!
        assertEquals(MediaGraphTransaction.State.ROLLBACK_UNVERIFIED, result.state)
        assertEquals(0, harness.committedCount)
        assertEquals(1, harness.rollbackCount)
        assertTrue(tx.hasUncertainRollback("group-a"))
    }

    @Test fun rollbackRequiresFreshCompleteEvidenceAndMatchingOwnerFence() {
        val tx = MediaGraphTransaction(sessionId = 10L)
        val current = baseSpec(); val requested = current.copy(width = 1920, height = 1080)
        val harness = FakeHarness(current, switchSuccess = false)
        val failed = tx.execute(1_000, MediaGraphTransaction.Kind.VIDEO_PROFILE, current, requested,
            directConstraints(), hooks = harness)
        assertEquals(MediaGraphTransaction.State.ROLLBACK_UNVERIFIED, failed.state)
        assertTrue(failed.rollbackLocallyRestored)
        fun qualify(at: Long, start: Long, fence: MediaGraphTransaction.Fence?, spec: MediaGraphTransaction.Spec?,
            destinations: Set<String>, codec: Boolean) = tx.requalifyRollback("group-a", at, start, fence, spec, destinations, codec)!!
        assertEquals(MediaGraphTransaction.State.ROLLBACK_UNVERIFIED,
            qualify(3_000, 999, harness.fence, current, current.destinationIds, true).state)
        assertEquals(MediaGraphTransaction.State.ROLLBACK_UNVERIFIED,
            qualify(3_000, 1_000, harness.fence.copy(groupGeneration = 2), current, current.destinationIds, true).state)
        assertEquals(MediaGraphTransaction.State.ROLLBACK_UNVERIFIED,
            qualify(3_000, 1_000, harness.fence, current, setOf("yt"), true).state)
        assertEquals(MediaGraphTransaction.State.ROLLBACK_UNVERIFIED,
            qualify(3_000, 1_000, harness.fence, current, current.destinationIds, false).state)
        val restored = qualify(3_000, 1_000, harness.fence, current, current.destinationIds, true)
        assertEquals(MediaGraphTransaction.State.ROLLED_BACK_VERIFIED, restored.state)
        assertFalse(tx.hasUncertainRollback("group-a"))
        assertEquals(MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM,
            tx.execute(4_000, MediaGraphTransaction.Kind.VIDEO_PROFILE, current, requested,
                directConstraints(), hooks = FakeHarness(current)).state)
    }
    @Test fun failedRollbackCannotBeQualifiedByLaterLocalReadback() {
        val tx = MediaGraphTransaction(sessionId = 10L)
        val current = baseSpec(); val requested = current.copy(width = 1920, height = 1080)
        val harness = FakeHarness(current, switchSuccess = false, rollbackSuccess = false)
        val failed = tx.execute(1_000, MediaGraphTransaction.Kind.VIDEO_PROFILE, current, requested,
            directConstraints(), hooks = harness)
        assertFalse(failed.rollbackLocallyRestored)
        assertEquals(MediaGraphTransaction.State.ROLLBACK_UNVERIFIED,
            tx.requalifyRollback("group-a", 4_000, 2_000, harness.fence, current,
                current.destinationIds, true)!!.state)
        assertTrue(tx.hasUncertainRollback("group-a"))
    }
    @Test fun reconnectRebasesRollbackFenceAndInvalidatesEarlierEvidence() {
        val tx = MediaGraphTransaction(sessionId = 10L)
        val current = baseSpec(); val requested = current.copy(width = 1920, height = 1080)
        val harness = FakeHarness(current, switchSuccess = false)
        tx.execute(1_000, MediaGraphTransaction.Kind.VIDEO_PROFILE, current, requested, directConstraints(), hooks = harness)
        val newer = harness.fence.copy(memberGenerations = mapOf("yt" to 2L, "tw" to 1L))
        val rebased = tx.rebaseRollbackFence("group-a", 2_000, newer, current)!!
        assertEquals(newer, rebased.fence)
        assertEquals(MediaGraphTransaction.State.ROLLBACK_UNVERIFIED,
            tx.requalifyRollback("group-a", 3_000, 1_000, newer, current, current.destinationIds, true)!!.state)
        assertEquals(MediaGraphTransaction.State.ROLLBACK_UNVERIFIED,
            tx.requalifyRollback("group-a", 3_000, 2_000, harness.fence, current, current.destinationIds, true)!!.state)
        assertEquals(MediaGraphTransaction.State.ROLLED_BACK_VERIFIED,
            tx.requalifyRollback("group-a", 3_000, 2_000, newer, current, current.destinationIds, true)!!.state)
    }
}
