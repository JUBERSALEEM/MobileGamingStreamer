package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.encoder.CodecCallbackOwnership
import com.pedro.encoder.CodecCallbackOwnership.QuiescenceResult
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Deterministic JVM tests for the exact production per-codec callback and
 * synchronous-drain execution fence used by BaseEncoder. These exercise the
 * real CodecCallbackOwnership class (no Python simulation, no static pin).
 */
class CodecCallbackOwnershipTest {
    private class FakeCodec(val name: String)

    private fun await(latch: CountDownLatch, label: String) {
        assertTrue("Timed out waiting for $label", latch.await(5, TimeUnit.SECONDS))
    }

    @Test fun retiredCodecCallbacksAreRejectedBeforeReplacementExists() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val old = FakeCodec("old")
        val token = fence.register(old)
        assertTrue(fence.owns(old, token))
        assertEquals(token, fence.beginRetirement(old))
        assertTrue(fence.currentGeneration() > token)
        assertFalse(fence.owns(old, token))
        assertEquals(0L, fence.beginExecution(old, token))
        assertNull(fence.currentInstance())
    }

    @Test fun replacementCodecNeverInheritsRetiredCallbackToken() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val old = FakeCodec("old")
        val oldToken = fence.register(old)
        val replacement = FakeCodec("new")
        val newToken = fence.register(replacement)
        assertTrue(newToken > oldToken)
        assertTrue(fence.owns(replacement, newToken))
        assertFalse(fence.owns(old, oldToken))
        assertFalse(fence.owns(old, newToken))
        assertFalse(fence.owns(replacement, oldToken))
        assertEquals(0L, fence.retire(old).let { if (fence.owns(replacement, newToken)) 0L else 1L })
        assertTrue(fence.owns(replacement, newToken))
        assertFalse(fence.owns(old, oldToken))
    }

    @Test fun retiringCurrentCodecInvalidatesOnlyItsOwnership() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val codec = FakeCodec("only")
        val token = fence.register(codec)
        assertEquals(QuiescenceResult.QUIESCENT, fence.retire(codec))
        assertFalse(fence.owns(codec, token))
        assertNull(fence.currentInstance())
        assertTrue(fence.currentGeneration() > token)
    }

    @Test fun invalidTokensAndNullCodecsAreRejected() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val codec = FakeCodec("c")
        val token = fence.register(codec)
        assertFalse(fence.owns(null, token))
        assertFalse(fence.owns(codec, 0L))
        assertFalse(fence.owns(codec, -1L))
        assertFalse(fence.owns(codec, token + 1L))
        assertEquals(0L, fence.beginRetirement(null))
        assertTrue(fence.owns(codec, token))
    }

    @Test fun callbackEnteringAfterRetirementStartsCannotBeAdmitted() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val codec = FakeCodec("c")
        val token = fence.register(codec)
        val pre = fence.beginExecution(codec, token)
        assertTrue(pre > 0L)
        assertTrue(fence.beginRetirement(codec) > 0L)
        // Race A: callback dispatched after retirement begins is rejected.
        assertEquals(0L, fence.beginExecution(codec, token))
        assertFalse(fence.isActive(pre, codec, token))
        assertEquals(1, fence.activeExecutionCount())
        fence.endExecution(pre)
        assertEquals(0, fence.activeExecutionCount())
        assertEquals(QuiescenceResult.QUIESCENT, fence.awaitQuiescence(100L))
    }

    @Test fun admittedCallbackLosesDownstreamActivityOnRetirement() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val codec = FakeCodec("c")
        val token = fence.register(codec)
        val lease = fence.beginExecution(codec, token)
        assertTrue(lease > 0L)
        assertTrue(fence.isActive(lease, codec, token))
        fence.beginRetirement(codec)
        // Race B: downstream re-check before sendBuffer/formatChanged fails.
        assertFalse(fence.isActive(lease, codec, token))
        fence.endExecution(lease)
    }

    @Test fun quiescenceWaitsForForeignInFlightCallbackWithoutHoldingAdmission() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val codec = FakeCodec("c")
        val token = fence.register(codec)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val worker = Thread {
            val lease = fence.beginExecution(codec, token)
            entered.countDown()
            await(release, "callback release")
            fence.endExecution(lease)
        }
        worker.start()
        await(entered, "callback entry")
        fence.beginRetirement(codec)
        assertEquals(0L, fence.beginExecution(codec, token))
        val awaitResult = AtomicReference<QuiescenceResult>()
        val waiter = Thread { awaitResult.set(fence.awaitQuiescence(2_000L)) }
        waiter.start()
        Thread.sleep(50L)
        assertNull("quiescence must not complete while foreign callback is in flight", awaitResult.get())
        release.countDown()
        worker.join(3_000L)
        waiter.join(3_000L)
        assertEquals(QuiescenceResult.QUIESCENT, awaitResult.get())
        assertEquals(0, fence.activeExecutionCount())
    }

    @Test fun quiescenceTimeoutIsExplicitFailureAndNeverSuccess() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val codec = FakeCodec("c")
        val token = fence.register(codec)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val worker = Thread {
            val lease = fence.beginExecution(codec, token)
            entered.countDown()
            await(release, "callback release")
            fence.endExecution(lease)
        }
        worker.start()
        await(entered, "callback entry")
        fence.beginRetirement(codec)
        assertEquals(QuiescenceResult.TIMED_OUT, fence.awaitQuiescence(50L))
        assertEquals(1, fence.activeExecutionCount())
        release.countDown()
        worker.join(3_000L)
        assertEquals(QuiescenceResult.QUIESCENT, fence.awaitQuiescence(100L))
    }

    @Test fun quiescenceInterruptionIsExplicitFailureAndPreservesInterruptFlag() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val codec = FakeCodec("c")
        val token = fence.register(codec)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val worker = Thread {
            val lease = fence.beginExecution(codec, token)
            entered.countDown()
            await(release, "callback release")
            fence.endExecution(lease)
        }
        worker.start()
        await(entered, "callback entry")
        fence.beginRetirement(codec)
        val result = AtomicReference<QuiescenceResult>()
        val flagPreserved = AtomicBoolean(false)
        val waiter = Thread {
            result.set(fence.awaitQuiescence(5_000L))
            flagPreserved.set(Thread.currentThread().isInterrupted)
        }
        waiter.start()
        Thread.sleep(50L)
        waiter.interrupt()
        waiter.join(3_000L)
        assertEquals(QuiescenceResult.INTERRUPTED, result.get())
        assertTrue("interrupt flag must be preserved", flagPreserved.get())
        assertEquals(1, fence.activeExecutionCount())
        release.countDown()
        worker.join(3_000L)
    }

    @Test fun reentrantThreadOwnedLeaseIsDetectedWithoutDeadlock() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val codec = FakeCodec("c")
        val token = fence.register(codec)
        val lease = fence.beginExecution(codec, token)
        assertTrue(fence.hasActiveExecution(Thread.currentThread()))
        fence.beginRetirement(codec)
        assertTrue("caller owns an active lease, so stop must defer teardown",
            fence.hasActiveExecution(Thread.currentThread()))
        assertFalse(fence.isActive(lease, codec, token))
        fence.endExecution(lease)
        assertFalse(fence.hasActiveExecution(Thread.currentThread()))
        assertEquals(QuiescenceResult.QUIESCENT, fence.awaitQuiescence(100L))
    }

    @Test fun replacementCallbackWorksWhileRetiredLeaseIsRejected() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val old = FakeCodec("old")
        val oldToken = fence.register(old)
        val oldLease = fence.beginExecution(old, oldToken)
        fence.beginRetirement(old)
        val replacement = FakeCodec("new")
        val newToken = fence.register(replacement)
        val newLease = fence.beginExecution(replacement, newToken)
        assertTrue(newLease > 0L)
        assertTrue(fence.isActive(newLease, replacement, newToken))
        assertFalse(fence.isActive(oldLease, old, oldToken))
        assertEquals(0L, fence.beginExecution(old, oldToken))
        fence.endExecution(oldLease)
        fence.endExecution(newLease)
    }

    @Test fun recoveryLeaseEndsBeforeRetirementWaitsForQuiescence() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val failing = FakeCodec("failing")
        val failingGen = fence.register(failing)
        // Stage 1: validate ownership while lease is live, reserve recovery,
        // then release the lease BEFORE any retirement/quiescence wait.
        val stage1Lease = fence.beginExecution(failing, failingGen)
        assertTrue(stage1Lease > 0L)
        assertTrue(fence.isActive(stage1Lease, failing, failingGen))
        assertTrue(fence.endExecution(stage1Lease))
        assertEquals(0, fence.activeExecutionCount())
        // Stage 2: retirement can now quiesce immediately on the same thread
        // that performed Stage 1, with no circular wait.
        assertEquals(failingGen, fence.beginRetirement(failing))
        assertEquals(QuiescenceResult.QUIESCENT, fence.awaitQuiescence(100L))
        val replacement = FakeCodec("replacement")
        val replacementGen = fence.register(replacement)
        assertTrue(replacementGen > failingGen)
        assertEquals(0L, fence.beginExecution(failing, failingGen))
        assertTrue(fence.beginExecution(replacement, replacementGen) > 0L)
    }

    @Test fun staleRecoveryGenerationCannotBeAdmittedAfterReplacement() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val old = FakeCodec("old")
        val oldGen = fence.register(old)
        val oldLease = fence.beginExecution(old, oldGen)
        fence.beginRetirement(old)
        fence.endExecution(oldLease)
        val replacement = FakeCodec("replacement")
        val newGen = fence.register(replacement)
        assertFalse(fence.owns(old, oldGen))
        assertFalse(fence.owns(old, newGen))
        assertEquals(0L, fence.beginExecution(old, oldGen))
        assertFalse(fence.isActive(oldLease, old, oldGen))
        assertTrue(fence.owns(replacement, newGen))
    }

    @Test fun nestedLeasesOnOneOperationAreTrackedAndReleasedExactlyOnce() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val codec = FakeCodec("c")
        val token = fence.register(codec)
        val outer = fence.beginExecution(codec, token)
        val inner = fence.beginExecution(codec, token)
        assertTrue(outer > 0L && inner > 0L && outer != inner)
        assertEquals(2, fence.activeExecutionCount())
        fence.beginRetirement(codec)
        assertEquals(QuiescenceResult.TIMED_OUT, fence.awaitQuiescence(30L))
        assertTrue(fence.endExecution(outer))
        assertFalse("lease must be released exactly once", fence.endExecution(outer))
        assertEquals(1, fence.activeExecutionCount())
        assertTrue(fence.endExecution(inner))
        assertEquals(QuiescenceResult.QUIESCENT, fence.awaitQuiescence(100L))
    }
}
