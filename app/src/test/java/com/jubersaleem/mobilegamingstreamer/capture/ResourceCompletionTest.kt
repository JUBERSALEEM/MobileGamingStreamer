package com.jubersaleem.mobilegamingstreamer.capture

import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test

/** Exercises the actual ownership helpers used by codec/engine teardown. No native-stop claims. */
class ResourceCompletionTest {
    @Test fun concurrentStopRequestsSubmitOneCleanupAndShareItsCompletion() {
        val operation = ResourceCompletion()
        val executions = AtomicInteger()
        val queued = java.util.concurrent.ConcurrentLinkedQueue<Runnable>()
        val executor = Executor { queued.add(it) }
        val results = java.util.concurrent.ConcurrentLinkedQueue<CompletableFuture<Unit>>()
        val workers = List(24) { Thread { results.add(operation.submitOnce(executor) { executions.incrementAndGet() }) } }
        workers.forEach { it.start() }; workers.forEach { it.join(3000) }
        assertEquals(24, results.size)
        assertEquals(1, queued.size)
        assertEquals(1, results.distinct().size)
        assertFalse(results.first().isDone)
        queued.remove().run()
        results.forEach { it.join() }
        assertEquals(1, executions.get())
    }

    @Test fun repeatedSynchronousReleaseObservesOriginalFailureWithoutRetrying() {
        val operation = ResourceCompletion()
        val failure = IllegalStateException("fault")
        val first = operation.runOnce { throw failure }
        val second = operation.runOnce { error("must not execute") }
        assertTrue(first === second)
        assertTrue(second.isCompletedExceptionally)
        try { second.join(); fail("failure must be observable") }
        catch (error: java.util.concurrent.CompletionException) { assertTrue(error.cause === failure) }
    }

    @Test fun rejectedCleanupSubmissionIsNotSuccessfulOrRetried() {
        val operation = ResourceCompletion()
        val first = operation.submitOnce(Executor { throw java.util.concurrent.RejectedExecutionException() }) { }
        assertTrue(first.isCompletedExceptionally)
        assertTrue(first === operation.submitOnce(Executor { it.run() }) { fail("no retry") })
    }

    @Test fun frameLeaseIsReturnedOnceOnSuccessNullAndProcessingFailure() {
        val returns = AtomicInteger()
        assertEquals(42, withFrameLease({ returns.incrementAndGet() }) { 42 })
        assertNull(withFrameLease({ returns.incrementAndGet() }) { null })
        try { withFrameLease({ returns.incrementAndGet() }) { error("consumer") }; fail("expected fault") }
        catch (_: IllegalStateException) { }
        assertEquals(3, returns.get())
    }

    @Test fun leaseReleaseFailureCannotMaskOriginalProcessingFailure() {
        val processing = IllegalStateException("processing")
        val releasing = IllegalArgumentException("release")
        try { withFrameLease({ throw releasing }) { throw processing }; fail("expected fault") }
        catch (error: IllegalStateException) {
            assertTrue(error === processing)
            assertEquals(1, error.suppressed.size)
            assertTrue(error.suppressed.single() === releasing)
        }
    }

    @Test fun everyCleanupStepRunsAndFailureIsNotDeclaredSuccess() {
        val steps = CleanupSteps()
        val order = mutableListOf<Int>()
        steps.attempt { order.add(1); error("codec stop") }
        steps.attempt { order.add(2) }
        steps.attempt { order.add(3); error("surface release") }
        assertEquals(listOf(1, 2, 3), order)
        try { steps.finish(); fail("expected error") }
        catch (error: IllegalStateException) { assertEquals(1, error.suppressed.size) }
    }

    @Test fun interruptedTeardownDoesNotFreeResourcesBeforeWorkerExits() {
        val release = CountDownLatch(1)
        val waiting = CountDownLatch(1)
        val completed = CountDownLatch(1)
        val interruptRestored = java.util.concurrent.atomic.AtomicBoolean()
        val worker = Thread { release.await() }.apply { start() }
        val waiter = Thread {
            waiting.countDown(); awaitWorkerExit(worker)
            interruptRestored.set(Thread.currentThread().isInterrupted); completed.countDown()
        }.apply { start() }
        try {
            assertTrue(waiting.await(3, TimeUnit.SECONDS))
            waiter.interrupt()
            assertFalse(completed.await(30, TimeUnit.MILLISECONDS))
        } finally { release.countDown(); waiter.join(3000); worker.join(3000) }
        assertEquals(0L, completed.count)
        assertTrue(interruptRestored.get())
    }

    @Test fun captureCannotBeReacquiredUntilSuccessfulResourceCompletion() {
        val gate = CaptureOwnerGate()
        val ticket = gate.acquire(CaptureOwner.BROADCAST)!!
        val completion = CompletableFuture<Unit>()
        val released = gate.releaseAfter(ticket, completion)
        assertNull(gate.acquire(CaptureOwner.BROADCAST))
        assertFalse(released.isDone)
        completion.complete(Unit)
        released.join()
        assertNotNull(gate.acquire(CaptureOwner.BROADCAST))
    }

    @Test fun failedNativeCleanupRetainsCaptureClaimRatherThanAllowingOverlap() {
        val gate = CaptureOwnerGate()
        val ticket = gate.acquire(CaptureOwner.BROADCAST)!!
        val completion = CompletableFuture<Unit>()
        val released = gate.releaseAfter(ticket, completion)
        completion.completeExceptionally(IllegalStateException("cleanup"))
        assertTrue(released.isCompletedExceptionally)
        assertEquals(CaptureOwner.BROADCAST, gate.holder())
        assertNull(gate.acquire(CaptureOwner.DESIGNER))
    }
    @Test fun retirementCannotReleaseAdoptedCodecDuringProducerHandoff() {
        val barrier = CodecRetirementBarrier()
        val adopted = CountDownLatch(1); val finishHandoff = CountDownLatch(1)
        val retiring = CountDownLatch(1); val retired = CountDownLatch(1)
        val order = java.util.concurrent.CopyOnWriteArrayList<String>()
        val replacement = Thread {
            barrier.withReplacement {
                order.add("adopt-codec"); adopted.countDown()
                check(finishHandoff.await(5, TimeUnit.SECONDS))
                order.add("transfer-presentation")
            }
        }
        val retirement = Thread {
            check(adopted.await(5, TimeUnit.SECONDS)); retiring.countDown()
            barrier.withRetirement { order.add("release-codec"); retired.countDown() }
        }
        replacement.start(); retirement.start()
        try {
            assertTrue(retiring.await(5, TimeUnit.SECONDS))
            assertFalse(retired.await(100, TimeUnit.MILLISECONDS))
        } finally { finishHandoff.countDown(); replacement.join(5000); retirement.join(5000) }
        assertFalse(replacement.isAlive); assertFalse(retirement.isAlive)
        assertEquals(listOf("adopt-codec", "transfer-presentation", "release-codec"), order.toList())
    }

    @Test fun failedHandoffReleasesBarrierForRetirement() {
        val barrier = CodecRetirementBarrier()
        try { barrier.withReplacement { throw IllegalStateException("handoff failed") } }
        catch (_: IllegalStateException) { }
        var retired = false
        barrier.withRetirement { retired = true }
        assertTrue(retired)
    }
}
