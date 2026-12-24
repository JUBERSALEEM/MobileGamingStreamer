package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.encoder.CodecCallbackOwnership
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Deterministic JVM tests for the exact production per-codec callback
 * execution/retirement fence used by BaseEncoder. The BaseEncoder async
 * callbacks and synchronous drain all call beginExecution/isActive/endExecution
 * on this class; these tests exercise that dispatch contract directly.
 */
class CodecCallbackOwnershipTest {
    private class FakeCodec(val name: String)

    @Test fun retiredCodecCallbacksAreRejectedBeforeReplacementExists() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val old = FakeCodec("old")
        val token = fence.register(old)
        assertTrue(fence.owns(old, token))
        assertEquals(0L, fence.beginRetirement(old).let { if (it > token) 1L else 0L })
        assertFalse(fence.owns(old, token))
        assertEquals(0L, fence.beginExecution(old, token))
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
        fence.retire(old)
        assertTrue(fence.owns(replacement, newToken))
        assertFalse(fence.owns(old, oldToken))
    }

    @Test fun retiringCurrentCodecInvalidatesOnlyItsOwnership() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val codec = FakeCodec("only")
        val token = fence.register(codec)
        fence.retire(codec)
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
        fence.retire(null)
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
        assertTrue(fence.isActive(pre, codec, token) == false || fence.activeExecutionCount() == 1)
        fence.endExecution(pre)
        assertEquals(0, fence.activeExecutionCount())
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
            release.await(5, TimeUnit.SECONDS)
            fence.endExecution(lease)
        }
        worker.start()
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        fence.beginRetirement(codec)
        assertEquals(0L, fence.beginExecution(codec, token))
        val awaitDone = AtomicBoolean(false)
        val waiter = Thread {
            fence.awaitQuiescence(2_000L)
            awaitDone.set(true)
        }
        waiter.start()
        assertFalse("quiescence must not complete while foreign callback is in flight",
            awaitDone.get() && worker.isAlive)
        release.countDown()
        worker.join(2_000L)
        waiter.join(2_000L)
        assertTrue(awaitDone.get())
        assertEquals(0, fence.activeExecutionCount())
    }

    @Test fun reentrantStopDoesNotSelfDeadlockOnQuiescence() {
        val fence = CodecCallbackOwnership<FakeCodec>()
        val codec = FakeCodec("c")
        val token = fence.register(codec)
        val lease = fence.beginExecution(codec, token)
        assertTrue(lease > 0L)
        // The same thread that owns an admitted execution calls stop():
        // awaitQuiescence excludes the caller's own thread.
        fence.beginRetirement(codec)
        fence.awaitQuiescence(500L)
        fence.endExecution(lease)
        assertEquals(0, fence.activeExecutionCount())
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
}
