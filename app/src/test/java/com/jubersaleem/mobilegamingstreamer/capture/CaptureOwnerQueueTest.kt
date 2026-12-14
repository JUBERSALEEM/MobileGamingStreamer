package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class CaptureOwnerQueueTest {
    @Test fun ownerSerializesDetachThenFreshAttachWithoutTouchingOutputs() {
        val queue = CaptureOwnerQueue()
        var projection = "old"
        val outputs = mutableListOf("first live", "second live")
        val detach = queue.submit { projection = ""; true }
        val attach = queue.submit { check(projection.isEmpty()); projection = "new consent"; true }
        assertFalse(detach.isDone); assertFalse(attach.isDone)
        queue.runPending()
        assertTrue(detach.get()); assertTrue(attach.get())
        assertEquals("new consent", projection)
        assertEquals(listOf("first live", "second live"), outputs)
    }
    @Test fun stopRejectsQueuedAndLaterAttachEvenWhenACommandIsInFlight() {
        val queue = CaptureOwnerQueue()
        val taken = CountDownLatch(1); val unblock = CountDownLatch(1)
        val first = queue.submit { taken.countDown(); unblock.await(5, TimeUnit.SECONDS); true }
        val oldAttach = queue.submit { throw AssertionError("must not execute") }
        val worker = Thread { queue.runPending() }; worker.start()
        assertTrue(taken.await(5, TimeUnit.SECONDS))
        queue.close(); unblock.countDown(); worker.join(5000)
        assertTrue(first.get()); assertFalse(oldAttach.get())
        assertFalse(queue.submit { true }.get())
    }
    @Test fun failedOperationDoesNotRunOnCallerOrStrandFollowingCleanup() {
        val queue = CaptureOwnerQueue(); var cleaned = false
        val failure = queue.submit { throw IllegalStateException("fixture") }
        val cleanup = queue.submit { cleaned = true; true }
        assertFalse(cleaned); queue.runPending()
        assertTrue(failure.isCompletedExceptionally); assertTrue(cleanup.get()); assertTrue(cleaned)
    }
    @Test fun timedOutQueuedSwitchNeverRunsAfterResourcesAreReleased() {
        val queue = CaptureOwnerQueue()
        var called = false
        val future = queue.submit { called = true; true }
        assertFalse(awaitOwnerCommand(future, 0))
        queue.runPending()
        assertFalse(called)
    }
    @Test fun alreadyRunningSwitchCannotBeCancelledOrMistakenForFailure() {
        val queue = CaptureOwnerQueue()
        val started = CountDownLatch(1); val release = CountDownLatch(1)
        val future = queue.submit { started.countDown(); check(release.await(5, TimeUnit.SECONDS)); true }
        val owner = Thread { queue.runPending() }; owner.start()
        assertTrue(started.await(5, TimeUnit.SECONDS))
        assertFalse(future.cancel(false))
        val waiting = CountDownLatch(1)
        var result = false
        val caller = Thread { waiting.countDown(); result = awaitOwnerCommand(future, 0) }
        caller.start(); assertTrue(waiting.await(5, TimeUnit.SECONDS))
        release.countDown(); caller.join(5000); owner.join(5000)
        assertFalse(caller.isAlive); assertFalse(owner.isAlive); assertTrue(result)
    }
    @Test fun queuedOldPresenterFailureCannotFailReplacementOrRemovedOutput() {
        val q = CaptureOwnerQueue()
        val old = Any(); val replacement = Any()
        var active: Any? = old
        var failures = 0
        val late = q.submitIfCurrent({ active === old }) { failures++ }
        active = replacement // adoption, serialized on the render owner
        q.runPending()
        assertFalse(late.get()); assertEquals(0, failures)
        val current = q.submitIfCurrent({ active === replacement }) { failures++ }
        q.runPending(); assertTrue(current.get()); assertEquals(1, failures)
        val removed = q.submitIfCurrent({ active === replacement }) { failures++ }
        active = null; q.runPending()
        assertFalse(removed.get()); assertEquals(1, failures)
    }
    @Test fun queuedOldCodecFailureRejectsReplacedIdentityAndGeneration() {
        val q = CaptureOwnerQueue()
        val firstOwner = Any(); val replacementOwner = Any()
        var owner = firstOwner; var generation = 7L; var failures = 0
        val late = q.submitIfCurrent({ owner === firstOwner && generation == 7L }) { failures++ }
        generation = 8L; q.runPending(); assertFalse(late.get()); assertEquals(0, failures)
        val staleOwner = q.submitIfCurrent({ owner === firstOwner && generation == 8L }) { failures++ }
        owner = replacementOwner; q.runPending(); assertFalse(staleOwner.get()); assertEquals(0, failures)
        val current = q.submitIfCurrent({ owner === replacementOwner && generation == 8L }) { failures++ }
        q.runPending(); assertTrue(current.get()); assertEquals(1, failures)
    }
}
