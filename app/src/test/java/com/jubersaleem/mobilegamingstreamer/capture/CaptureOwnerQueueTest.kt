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
}
