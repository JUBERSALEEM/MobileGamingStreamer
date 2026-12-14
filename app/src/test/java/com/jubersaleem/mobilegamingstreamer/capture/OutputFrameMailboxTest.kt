package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class OutputFrameMailboxTest {
    private fun enqueue(m: OutputFrameMailbox, pts: Long = 1): OutputFrameMailbox.Lease {
        val l = m.acquire()!!; m.publish(l, pts, pts); return l
    }
    @Test fun blockedConsumerNeverOwnsSiblingSlots() {
        val slow = OutputFrameMailbox(); val fast = OutputFrameMailbox()
        enqueue(slow); val held = slow.take()!!; enqueue(slow)
        repeat(10000) { assertNull(slow.acquire()); enqueue(fast); fast.complete(fast.take()!!) }
        assertEquals(2, slow.owned()); assertEquals(0, fast.owned())
        slow.complete(held); assertNotNull(slow.acquire())
    }
    @Test fun multipleBlockedOutputsHaveFixedMemory() {
        val outputs = List(8) { OutputFrameMailbox() }
        outputs.forEach { enqueue(it); enqueue(it) }
        repeat(10000) { outputs.forEach { assertNull(it.acquire()); assertEquals(2, it.owned()) } }
    }
    @Test fun fifoRecoveryAndNoReuseBeforeCompletion() {
        val m = OutputFrameMailbox(); val a = enqueue(m, 1); enqueue(m, 2)
        val f = m.take()!!; assertEquals(a, f.lease); assertNull(m.acquire())
        m.complete(f); assertNotNull(m.acquire()); assertEquals(2L, m.take()!!.ptsNs)
    }
    @Test fun retirementDrainsButNeverPresentsPendingFrames() {
        val m = OutputFrameMailbox(); enqueue(m); m.close()
        assertNull(m.acquire()); val f = m.take()!!; assertFalse(m.presentable(f, 2))
        m.complete(f); assertEquals(0,m.owned()); assertNull(m.take())
    }
    @Test fun reconfigurationInvalidatesOnlyOldEpoch() {
        val m = OutputFrameMailbox(); enqueue(m); val f=m.take()!!;m.invalidate()
        assertFalse(m.presentable(f,2)); m.complete(f);enqueue(m,3)
        assertTrue(m.presentable(m.take()!!,4))
    }
    @Test fun invalidationDuringGpuWaitRevokesFrameBeforeSwapWithoutBlockingProducer() {
        val m = OutputFrameMailbox(); enqueue(m); val frame = m.take()!!
        assertTrue(m.presentable(frame, 2)) // consumer passed its first check
        m.invalidate() // producer resized while consumer waited on its GPU fence
        assertFalse(m.presentable(frame, 3)) // post-fence check must suppress swap
        m.complete(frame); enqueue(m, 4)
        val fresh = m.take()!!; assertTrue(m.presentable(fresh, 5)); m.complete(fresh)
    }
    @Test fun frameExpiringDuringGpuWaitIsNotPresentable() {
        val m = OutputFrameMailbox(); enqueue(m); val frame = m.take()!!
        assertTrue(m.presentable(frame, 2))
        // A slow GPU wait exceeding MAX_AGE_NS (250 ms) but within MAX_GPU_WAIT_NS (2,000 ms)
        // must remain presentable because the frame was fresh when admitted at t=2.
        assertTrue(m.presentable(frame, OutputFrameMailbox.MAX_AGE_NS + 2))
        // Exceeding the bounded GPU completion budget (MAX_GPU_WAIT_NS) revokes presentation.
        assertFalse(m.presentable(frame, OutputFrameMailbox.MAX_GPU_WAIT_NS + 3))
        assertFalse(m.recordPresented(frame))
        m.complete(frame)
    }
    @Test fun freshFrameCompletesAfterDelayedGpuWaitWithinGpuBudget() {
        val m = OutputFrameMailbox()
        val lease = m.acquire()!!
        val capturedAt = 1_000L
        val submittedAt = capturedAt + 10_000_000L // 10 ms capture-to-submit
        val takenAt = submittedAt + 20_000_000L    // 20 ms queue wait (<= 250 ms MAX_AGE_NS)
        m.publish(lease, 100L, submittedAt, capturedAt)
        val frame = m.take()!!
        assertTrue(m.presentable(frame, takenAt))
        // Simulate 650 ms SwiftShader GPU fence wait (> 250 ms MAX_AGE_NS, <= 2,000 ms MAX_GPU_WAIT_NS)
        val afterGpuNs = takenAt + 650_000_000L
        assertTrue(m.presentable(frame, afterGpuNs))
        assertTrue(m.recordPresented(frame))
        m.complete(frame)
    }
    @Test fun staleContentIsNotAdvertisedAsFreshAfterStall() {
        val m=OutputFrameMailbox();enqueue(m);val f=m.take()!!
        assertFalse(m.presentable(f,OutputFrameMailbox.MAX_AGE_NS+2))
        // Slow GPU drain after failing pre-GPU admission must never make a stale frame presentable.
        assertFalse(m.presentable(f,OutputFrameMailbox.MAX_AGE_NS+10))
        assertFalse(m.recordPresented(f))
        m.complete(f)
        enqueue(m,OutputFrameMailbox.MAX_AGE_NS+3);assertTrue(m.presentable(m.take()!!,OutputFrameMailbox.MAX_AGE_NS+4))
    }
    @Test fun staleCaptureFrameAtSubmissionIsRejectedEvenWhenDequeuedImmediately() {
        val m = OutputFrameMailbox()
        val lease = m.acquire()!!
        val capturedAt = 1_000L
        val submittedAt = capturedAt + OutputFrameMailbox.MAX_AGE_NS + 1L
        m.publish(lease, 50L, submittedAt, capturedAt)
        val frame = m.take()!!
        assertFalse(m.presentable(frame, submittedAt + 1L))
        assertFalse(m.recordPresented(frame))
        m.complete(frame)
    }
    @Test fun retiredGenerationDuringGpuWaitCannotPresentOldFrames() {
        val m = OutputFrameMailbox(); enqueue(m, 10L); val frame = m.take()!!
        assertTrue(m.presentable(frame, 12L))
        m.close()
        assertFalse(m.presentable(frame, 20L))
        assertFalse(m.recordPresented(frame))
        m.complete(frame)
        assertNull(m.acquire())
    }
    @Test fun gpuWaitFailureClosesMailboxBeforeReuseAndNeverSignalsPresentation() {
        val m = OutputFrameMailbox(); enqueue(m, 10L); val frame = m.take()!!
        assertTrue(m.presentable(frame, 12L))
        // Consumer GPU failure closes mailbox BEFORE returning lease in finally {}
        m.close()
        assertFalse(m.presentable(frame, 20L))
        assertFalse(m.recordPresented(frame))
        m.complete(frame)
        assertNull(m.acquire())
        assertEquals(0, m.owned())
    }
    @Test fun presentationTimestampsRemainStrictlyMonotonic() {
        val m = OutputFrameMailbox()
        val l1 = m.acquire()!!; m.publish(l1, 100L, 100L)
        val f1 = m.take()!!
        assertTrue(m.presentable(f1, 110L))
        assertTrue(m.presentable(f1, 120L))
        assertTrue(m.recordPresented(f1))
        m.complete(f1)

        // Equal timestamp must be rejected.
        val lSame = m.acquire()!!; m.publish(lSame, 100L, 130L)
        val fSame = m.take()!!
        assertFalse(m.presentable(fSame, 140L))
        assertFalse(m.recordPresented(fSame))
        m.complete(fSame)

        // Older timestamp must be rejected.
        val lOlder = m.acquire()!!; m.publish(lOlder, 90L, 150L)
        val fOlder = m.take()!!
        assertFalse(m.presentable(fOlder, 160L))
        assertFalse(m.recordPresented(fOlder))
        m.complete(fOlder)

        // Strictly newer timestamp must be accepted.
        val lNewer = m.acquire()!!; m.publish(lNewer, 101L, 170L)
        val fNewer = m.take()!!
        assertTrue(m.presentable(fNewer, 180L))
        assertTrue(m.presentable(fNewer, 190L))
        assertTrue(m.recordPresented(fNewer))
        m.complete(fNewer)
    }
    @Test fun closeWakesIdleConsumerWithoutPolling() {
        val m=OutputFrameMailbox();val started=CountDownLatch(1); val done=CountDownLatch(1)
        val t=Thread { started.countDown();assertNull(m.take());done.countDown() };t.start()
        assertTrue(started.await(1,TimeUnit.SECONDS));m.close();assertTrue(done.await(1,TimeUnit.SECONDS));t.join()
    }
    @Test fun interruptedWaitDoesNotConsumeOrLeakFrame() {
        val m=OutputFrameMailbox();val entered=CountDownLatch(1);val canceled=CountDownLatch(1)
        val t=Thread { entered.countDown();try { m.take();fail("Consumer was not interrupted") } catch (_:InterruptedException) { canceled.countDown() } };t.start()
        assertTrue(entered.await(1,TimeUnit.SECONDS));t.interrupt();assertTrue(canceled.await(1,TimeUnit.SECONDS));t.join();assertEquals(0,m.owned())
    }
    @Test fun repeatedStartStopHasNoOutstandingLeases() {
        repeat(1000) { val m=OutputFrameMailbox();enqueue(m);m.close();m.complete(m.take()!!);assertNull(m.take());assertEquals(0,m.owned()) }
    }
    @Test fun abandonedRenderReturnsOnlyItsOwnSlot() {
        val m=OutputFrameMailbox();val a=m.acquire()!!;enqueue(m);m.abandon(a);assertEquals(1,m.owned())
    }
    @Test fun staleLeaseCannotPublishIntoReusedSlot() {
        val m=OutputFrameMailbox();val a=m.acquire()!!;m.abandon(a);val b=m.acquire()!!
        try { m.publish(a,1,1);fail("Stale lease accepted") } catch (_:IllegalStateException) {}
        m.publish(b,2,2);m.complete(m.take()!!)
    }
    @Test fun singleSlotPreviewNeverReusesUntilConsumerCompletionAcrossInvalidation() {
        val preview = OutputFrameMailbox(1)
        enqueue(preview); val held = preview.take()!!
        preview.invalidate()
        assertFalse(preview.presentable(held, 2)); assertNull(preview.acquire())
        preview.complete(held)
        enqueue(preview, 3); val next = preview.take()!!
        assertTrue(preview.presentable(next, 4))
        preview.close(); assertFalse(preview.presentable(next, 5)); assertNull(preview.acquire())
        preview.complete(next); assertNull(preview.take())
    }
    @Test fun oneSlotPacingCannotAdmitASecondLease() {
        val preview = OutputFrameMailbox(1)
        val first = preview.acquire()!!
        assertNull(preview.acquire()); preview.abandon(first)
        assertNotNull(preview.acquire())
        try { preview.setLimit(2); fail("expected failure") } catch (_: IllegalArgumentException) {}
    }
    @Test fun replacementAndReconnectKeepOldLeaseIsolatedUntilCompletion() {
        val old = OutputFrameMailbox(2)
        enqueue(old, 1); val inFlight = old.take()!!
        old.close()
        val replacement = OutputFrameMailbox(2)
        val newLease = enqueue(replacement, 2)
        assertNotNull(newLease)
        assertFalse(old.presentable(inFlight, 3))
        assertNull(old.acquire())
        assertEquals(1, old.owned())
        old.complete(inFlight)
        val current = replacement.take()!!
        assertTrue(replacement.presentable(current, 3))
        replacement.complete(current); replacement.close()
        assertNull(replacement.take())
    }
}
