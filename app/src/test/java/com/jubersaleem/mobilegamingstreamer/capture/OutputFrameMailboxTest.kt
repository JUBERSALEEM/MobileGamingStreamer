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
        assertFalse(m.presentable(frame, OutputFrameMailbox.MAX_AGE_NS + 2))
        m.complete(frame)
    }
    @Test fun staleContentIsNotAdvertisedAsFreshAfterStall() {
        val m=OutputFrameMailbox();enqueue(m);val f=m.take()!!
        assertFalse(m.presentable(f,OutputFrameMailbox.MAX_AGE_NS+2));m.complete(f)
        enqueue(m,OutputFrameMailbox.MAX_AGE_NS+3);assertTrue(m.presentable(m.take()!!,OutputFrameMailbox.MAX_AGE_NS+4))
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
}
