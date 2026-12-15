package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Deterministic proof of the bounded retirement lifecycle. */
class RetirementCoordinatorTest {

    @Test fun admissionIsBoundedAndReopensOnCompletion() {
        val coordinator = RetirementCoordinator(capacity = 2)
        val r1 = coordinator.reserve(); val r2 = coordinator.reserve()
        assertNotNull(r1); assertNotNull(r2)
        assertFalse(coordinator.canAdmit())
        assertNull(coordinator.reserve())
        val observed = AtomicInteger(0)
        coordinator.retire(r1!!, RetirementCoordinator.RetiredEncoder("a", 1L, null) { steps ->
            steps.attempt { observed.incrementAndGet() }
        }).join()
        // Completion of the first retirement releases one slot.
        val r3 = coordinator.reserve()
        assertNotNull(r3)
        assertEquals(1, observed.get())
        coordinator.retire(r3!!, RetirementCoordinator.RetiredEncoder("b", 2L, null) { steps -> steps.attempt { } }).join()
        // After both retirements complete, the coordinator returns to zero outstanding.
        assertEquals(0, coordinator.outstandingFutures().size)
        assertTrue(coordinator.reserve() != null)
    }

    @Test fun cancelReleasesTheReservation() {
        val coordinator = RetirementCoordinator(capacity = 1)
        val reservation = coordinator.reserve()!!
        assertNull(coordinator.reserve())
        reservation.cancel()
        assertNotNull(coordinator.reserve())
    }

    @Test fun cancelIsIdempotent() {
        val coordinator = RetirementCoordinator(capacity = 1)
        val reservation = coordinator.reserve()!!
        reservation.cancel(); reservation.cancel(); reservation.cancel()
        assertTrue(coordinator.reserve() != null)
    }

    @Test fun cleanupOrdersDrainExitThenCodecThenSurfaceThenPresenter() {
        val ready = CountDownLatch(1); val release = CountDownLatch(1)
        val thread = Thread { ready.countDown(); release.await() }.apply { isDaemon = true; start() }
        assertTrue(ready.await(3, TimeUnit.SECONDS))
        val order = java.util.concurrent.CopyOnWriteArrayList<String>()
        val coordinator = RetirementCoordinator(capacity = 4)
        val future = coordinator.retireEmergency(RetirementCoordinator.RetiredEncoder("gen", 1L, drainThread = thread) { steps ->
            steps.attempt { order.add("codec-stop") }
            steps.attempt { order.add("codec-release") }
            steps.attempt { order.add("surface-release") }
            steps.attempt { order.add("presenter") }
        })
        // Retirement is pending until the drain exits.
        assertFalse(future.isDone)
        release.countDown()
        future.join()
        assertEquals(listOf("codec-stop", "codec-release", "surface-release", "presenter"), order.toList())
    }

    @Test fun failedCleanupIsNotReportedAsSuccess() {
        val coordinator = RetirementCoordinator(capacity = 2)
        val r = coordinator.reserve()!!
        val future = coordinator.retire(r, RetirementCoordinator.RetiredEncoder("gen", 1L, null) { steps ->
            steps.attempt { error("codec stop failed") }
            steps.attempt { error("surface release failed") }
        })
        try { future.join(); fail("failure must be observable") }
        catch (_: java.util.concurrent.CompletionException) { }
        assertTrue(future.isCompletedExceptionally)
        // The reservation is released when the retirement completes.
        assertEquals(0, coordinator.outstandingFutures().size)
        assertTrue(coordinator.reserve() != null)
    }

    @Test fun unprovenPresenterKeepsFuturePending() {
        val presenter = CountDownLatch(1)
        val coordinator = RetirementCoordinator(capacity = 2)
        val future = coordinator.retireEmergency(RetirementCoordinator.RetiredEncoder("gen", 3L, null) { steps ->
            steps.attempt { presenter.await() }
        })
        assertFalse(future.isDone)
        assertEquals(1, coordinator.outstandingFutures().size)
        presenter.countDown()
        future.get(5, TimeUnit.SECONDS)
        assertTrue(future.isDone)
        assertEquals(0, coordinator.outstandingFutures().size)
    }

    private fun fail(message: String): Nothing = throw AssertionError(message)
}
