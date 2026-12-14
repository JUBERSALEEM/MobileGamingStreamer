package com.jubersaleem.mobilegamingstreamer.capture
import org.junit.Assert.*
import org.junit.Test
class GpuCompletionWaitTest {
    @Test fun onlySignaledTransfersOwnership() {
        var now = 0L; var calls = 0
        assertTrue(GpuCompletionWait.await({ _ -> now += 10_000_000; calls++
            if (calls == 3) GpuCompletionWait.Result.SIGNALED else GpuCompletionWait.Result.TIMEOUT }, { now }))
        assertEquals(3, calls)
    }
    @Test fun timeoutNeverTransfersOwnershipAndUsesRemainingBudget() {
        var now = 0L; var maximum = 0L
        assertFalse(GpuCompletionWait.await({ slice -> maximum = maxOf(maximum, slice); now += slice
            GpuCompletionWait.Result.TIMEOUT }, { now }, 125_000_000))
        assertEquals(125_000_000L, now); assertEquals(125_000_000L, maximum)
    }
    @Test fun failedFenceCannotBeTreatedAsCompletion() {
        assertFalse(GpuCompletionWait.await({ GpuCompletionWait.Result.FAILED }, { 0L }))
    }
    @Test fun gpuWaitFailureOrTimeoutNeverFalselySignalsMailboxPresentation() {
        val m = OutputFrameMailbox()
        val lease = m.acquire()!!
        m.publish(lease, 10L, 10L)
        val frame = m.take()!!
        assertTrue(m.presentable(frame, 12L))
        val completed = GpuCompletionWait.await({ GpuCompletionWait.Result.FAILED }, { 20L })
        assertFalse(completed)
        m.close()
        assertFalse(m.presentable(frame, 20L))
        assertFalse(m.recordPresented(frame))
        m.complete(frame)
        assertNull(m.acquire())
        assertEquals(0, m.owned())
    }
    @Test fun delayedGpuFenceWithinBudgetCompletesFreshAdmittedFrame() {
        val m = OutputFrameMailbox()
        val lease = m.acquire()!!
        m.publish(lease, 100L, 1_000L, 900L)
        val frame = m.take()!!
        var now = 1_100L
        assertTrue(m.presentable(frame, now))
        var calls = 0
        val completed = GpuCompletionWait.await({ slice ->
            now += 200_000_000L // 200 ms per slice -> 600 ms total (> 250 ms MAX_AGE_NS, <= 2,000 ms MAX_GPU_WAIT_NS)
            calls++
            if (calls == 3) GpuCompletionWait.Result.SIGNALED else GpuCompletionWait.Result.TIMEOUT
        }, { now })
        assertTrue(completed)
        assertTrue(m.presentable(frame, now))
        assertTrue(m.recordPresented(frame))
        m.complete(frame)
    }
    @Test fun spuriousTimeoutRetriesOnlyWithRemainingBudget() {
        var now = 0L
        val requested = mutableListOf<Long>()
        assertTrue(GpuCompletionWait.await({ timeout ->
            requested.add(timeout)
            now += 10L
            if (requested.size == 2) GpuCompletionWait.Result.SIGNALED else GpuCompletionWait.Result.TIMEOUT
        }, { now }, 100L))
        assertEquals(listOf(100L, 90L), requested)
    }
    @Test fun staleProducerFenceFailureClosesMailboxBeforeLeaseReturns() {
        val m = OutputFrameMailbox(1)
        val lease = m.acquire()!!; m.publish(lease, 1L, 1L)
        val frame = m.take()!!; m.invalidate()
        assertFalse(m.presentable(frame, 2L))
        assertFalse(GpuCompletionWait.await({ GpuCompletionWait.Result.FAILED }, { 0L }))
        m.close(); m.complete(frame)
        assertNull(m.acquire()); assertNull(m.take())
    }
}
