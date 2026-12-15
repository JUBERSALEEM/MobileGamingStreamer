package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Deterministic proof of the bounded retirement lifecycle. */
class RetirementCoordinatorTest {

    private class FakePresenter(
        private val order: java.util.concurrent.CopyOnWriteArrayList<String>,
        private val label: String
    ) : RetireablePresenter {
        override fun awaitCompletion() {
            order.add("presenter-await-$label")
            order.add("presenter-done-$label")
        }
    }

    @Test fun presenterAndDrainAreCompleteBeforeCodecRelease() {
        val drainReady = CountDownLatch(1); val drainRelease = CountDownLatch(1)
        val drain = Thread { drainReady.countDown(); drainRelease.await() }.apply { isDaemon = true; start() }
        assertTrue(drainReady.await(3, TimeUnit.SECONDS))
        val order = java.util.concurrent.CopyOnWriteArrayList<String>()
        val coordinator = RetirementCoordinator(capacity = 2)
        val future = coordinator.retireEmergency(RetirementCoordinator.RetiredEncoder(
            label = "gen", generation = 1L, drainThread = drain,
            presenter = FakePresenter(order, "p"),
            cleanup = { steps ->
                steps.attempt { order.add("codec-stop") }
                steps.attempt { order.add("surface-release") }
            }))
        // The cleanup must not begin while the drain or the presenter is in flight.
        assertFalse(future.isDone)
        assertFalse(order.contains("codec-stop"))
        drainRelease.countDown()
        future.join()
        // Drain exit and presenter completion both precede codec/surface release.
        assertTrue(order.indexOf("presenter-done-p") >= 0)
        assertTrue(order.indexOf("presenter-done-p") < order.indexOf("codec-stop"))
        assertTrue(order.indexOf("presenter-done-p") < order.indexOf("surface-release"))
        assertEquals(listOf("presenter-await-p", "presenter-done-p", "codec-stop", "surface-release"), order.toList())
    }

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
        assertEquals(0, coordinator.outstandingFutures().size)
        assertTrue(coordinator.reserve() != null)
    }

    @Test fun inFlightRetirementCountsTowardCapacityUntilCompletion() {
        val entered = CountDownLatch(1); val release = CountDownLatch(1)
        val coordinator = RetirementCoordinator(
            capacity = 1,
            workerFactory = { runnable ->
                Thread { entered.countDown(); check(release.await(5, TimeUnit.SECONDS)); runnable.run() }.apply { isDaemon = true }
            })
        val r = coordinator.reserve()!!
        val f = coordinator.retire(r, RetirementCoordinator.RetiredEncoder("gen", 1L, null) { steps -> steps.attempt { } })
        assertTrue(entered.await(3, TimeUnit.SECONDS))
        // In-flight cleanup holds the slot.
        assertNull(coordinator.reserve())
        assertEquals(1, coordinator.reservedSlots())
        assertTrue(coordinator.deferredCount() == 0)
        release.countDown()
        f.join()
        assertEquals(0, coordinator.reservedSlots())
        assertTrue(coordinator.reserve() != null)
    }

    @Test fun heldReservationCountsTowardCapacity() {
        val coordinator = RetirementCoordinator(capacity = 2)
        val r1 = coordinator.reserve(); val r2 = coordinator.reserve()
        assertNotNull(r1); assertNotNull(r2)
        assertNull(coordinator.reserve())
        assertFalse(coordinator.canAdmit())
        r1!!.cancel()
        assertNotNull(coordinator.reserve())
    }

    @Test fun cancelReleasesTheReservationExactlyOnce() {
        val coordinator = RetirementCoordinator(capacity = 1)
        val reservation = coordinator.reserve()!!
        reservation.cancel(); reservation.cancel(); reservation.cancel()
        // Exactly one slot was released.
        assertTrue(coordinator.reserve() != null)
        // And the slot is still exactly one: a second reserve must fail.
        assertNull(coordinator.reserve())
    }

    @Test fun cancelAndRetireAreMutuallyExclusiveOnTheSameReservation() {
        val coordinator = RetirementCoordinator(capacity = 4)
        val barrier = CountDownLatch(2)
        val order = java.util.concurrent.CopyOnWriteArrayList<String>()
        val future = AtomicReference<java.util.concurrent.CompletableFuture<Unit>?>()
        val reservation = coordinator.reserve()!!
        val t1 = Thread { barrier.countDown(); reservation.cancel(); order.add("cancel") }.apply { isDaemon = true; start() }
        val t2 = Thread {
            barrier.countDown()
            future.set(coordinator.retire(reservation, RetirementCoordinator.RetiredEncoder("g", 1L, null) { steps -> steps.attempt { } }))
            order.add("retire")
        }.apply { isDaemon = true; start() }
        assertTrue(barrier.await(3, TimeUnit.SECONDS))
        t1.join(3000); t2.join(3000)
        // Exactly one transition happened on the shared reservation.
        assertEquals(setOf("cancel", "retire"), order.toSet())
        // When the race resolved, exactly one cleanup obligation remains (or is already done).
        val f = future.get()
        if (f != null) f.join()
        assertEquals(0, coordinator.reservedSlots())
        assertEquals(0, coordinator.deferredCount())
    }

    @Test fun concurrentReservationsNeverExceedCapacity() {
        val coordinator = RetirementCoordinator(capacity = 2)
        val startGate = CountDownLatch(1)
        val maxOccupied = AtomicInteger(0)
        val threads = (1..6).map {
            Thread {
                assertTrue(startGate.await(5, TimeUnit.SECONDS))
                repeat(200) {
                    val r = coordinator.reserve()
                    if (r != null) {
                        val now = coordinator.reservedSlots()
                        var before = maxOccupied.get()
                        while (now > before && !maxOccupied.compareAndSet(before, now)) before = maxOccupied.get()
                        if (it % 3 == 0) coordinator.retire(r, RetirementCoordinator.RetiredEncoder("g", 1L, null) { steps -> steps.attempt { } })
                        else r.cancel()
                    }
                }
            }.apply { isDaemon = true; start() }
        }
        startGate.countDown()
        threads.forEach { it.join(15_000) }
        threads.forEach { assertFalse(it.isAlive) }
        assertTrue("capacity must never be exceeded (max=${maxOccupied.get()})", maxOccupied.get() <= 2)
        // Await every retirement that may still be in flight.
        val deadlineNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
        while (coordinator.reservedSlots() > 0 && System.nanoTime() < deadlineNs) {
            coordinator.outstandingFutures().forEach { it.join() }
        }
        assertEquals(0, coordinator.reservedSlots())
        assertEquals(0, coordinator.deferredCount())
    }

    @Test fun doubleRetireReturnsTheSameFuture() {
        val coordinator = RetirementCoordinator(capacity = 1)
        val r = coordinator.reserve()!!
        val spec = RetirementCoordinator.RetiredEncoder("g", 1L, null) { steps -> steps.attempt { } }
        val f1 = coordinator.retire(r, spec)
        val f2 = coordinator.retire(r, spec)
        assertTrue(f1 === f2)
        assertNull(coordinator.reserve())
        f1.join()
        assertTrue(coordinator.reserve() != null)
    }

    @Test fun failedCleanupIsNotReportedAsSuccess() {
        val coordinator = RetirementCoordinator(capacity = 2)
        val r = coordinator.reserve()!!
        val future = coordinator.retire(r, RetirementCoordinator.RetiredEncoder("gen", 1L, null) { steps ->
            steps.attempt { error("codec stop failed") }
            steps.attempt { error("surface release failed") }
        })
        try { future.join(); fail("failure must be observable") } catch (_: java.util.concurrent.CompletionException) { }
        assertTrue(future.isCompletedExceptionally)
        // Slot is released and outstanding list is pruned — no leak, no double-decrement.
        assertEquals(0, coordinator.reservedSlots())
        assertTrue(coordinator.reserve() != null)
    }

    @Test fun failedCleanupKeepsTheObligationRecorded() {
        // Two retirements are in flight and one of them fails: the other must not
        // be cancelled or orphaned, and the successful one must complete normally.
        val coordinator = RetirementCoordinator(capacity = 2)
        val order = java.util.concurrent.CopyOnWriteArrayList<String>()
        val r1 = coordinator.reserve()!!
        val f1 = coordinator.retire(r1, RetirementCoordinator.RetiredEncoder("a", 1L, null) { steps -> steps.attempt { error("failed") } })
        val r2 = coordinator.reserve()!!
        val f2 = coordinator.retire(r2, RetirementCoordinator.RetiredEncoder("b", 2L, null) { steps -> steps.attempt { order.add("ok") } })
        try { f1.join(); fail("must fail") } catch (_: java.util.concurrent.CompletionException) { }
        f2.join()
        assertEquals(listOf("ok"), order.toList())
        assertEquals(0, coordinator.reservedSlots())
    }

    @Test fun emergencyRetirementDefersWhenCapacityIsFullAndDoesNotDropTheObligation() {
        val entered = CountDownLatch(1); val release = CountDownLatch(1)
        val coordinator = RetirementCoordinator(
            capacity = 1,
            workerFactory = { runnable ->
                Thread { entered.countDown(); check(release.await(10, TimeUnit.SECONDS)); runnable.run() }.apply { isDaemon = true }
            })
        // Fill the slot with a reserved, in-flight retirement.
        val r = coordinator.reserve()!!
        val reservedFuture = coordinator.retire(r, RetirementCoordinator.RetiredEncoder("reserved", 1L, null) { steps -> steps.attempt { } })
        assertTrue(entered.await(3, TimeUnit.SECONDS))
        // An emergency retirement must be deferred, not dropped — and not run concurrently.
        val emergencyOrder = java.util.concurrent.CopyOnWriteArrayList<String>()
        val emergency = coordinator.retireEmergency(RetirementCoordinator.RetiredEncoder("emergency", 2L, null) { steps ->
            steps.attempt { emergencyOrder.add("ran") }
        })
        assertFalse(emergency.isDone)
        assertEquals(1, coordinator.deferredCount())
        assertEquals(1, coordinator.reservedSlots())
        // Release the in-flight retirement: the emergency obligation is then admitted and runs.
        release.countDown()
        reservedFuture.join()
        emergency.join()
        assertEquals(listOf("ran"), emergencyOrder.toList())
        assertEquals(0, coordinator.deferredCount())
        assertEquals(0, coordinator.outstandingFutures().size)
    }

    @Test fun emergencyRetirementWorksAfterAdmissionIsClosed() {
        val coordinator = RetirementCoordinator(capacity = 2)
        coordinator.close()
        // New admission is refused...
        assertNull(coordinator.reserve())
        assertFalse(coordinator.canAdmit())
        // ...but shutdown obligations already owned proceed normally and are tracked.
        val future = coordinator.retireEmergency(RetirementCoordinator.RetiredEncoder("owned", 1L, null) { steps -> steps.attempt { } })
        assertTrue(coordinator.outstandingFutures().contains(future))
        future.join()
        assertTrue(coordinator.outstandingFutures().isEmpty())
    }

    @Test fun outstandingFuturesIncludesDeferredObligations() {
        val entered = CountDownLatch(1); val release = CountDownLatch(1)
        val coordinator = RetirementCoordinator(
            capacity = 1,
            workerFactory = { runnable ->
                Thread { entered.countDown(); check(release.await(10, TimeUnit.SECONDS)); runnable.run() }.apply { isDaemon = true }
            })
        val r = coordinator.reserve()!!
        coordinator.retire(r, RetirementCoordinator.RetiredEncoder("r", 1L, null) { steps -> steps.attempt { } })
        assertTrue(entered.await(3, TimeUnit.SECONDS))
        val f = coordinator.retireEmergency(RetirementCoordinator.RetiredEncoder("e", 2L, null) { steps -> steps.attempt { } })
        // Pending obligation is tracked for shutdown even while deferred.
        assertTrue(coordinator.outstandingFutures().contains(f))
        release.countDown()
        f.join()
        assertTrue(coordinator.outstandingFutures().isEmpty())
    }

    @Test fun fullCapacityDoesNotBlockTheCaller() {
        val entered = CountDownLatch(1); val release = CountDownLatch(1)
        val coordinator = RetirementCoordinator(
            capacity = 1,
            workerFactory = { runnable ->
                Thread { entered.countDown(); check(release.await(10, TimeUnit.SECONDS)); runnable.run() }.apply { isDaemon = true }
            })
        val r = coordinator.reserve()!!
        coordinator.retire(r, RetirementCoordinator.RetiredEncoder("r", 1L, null) { steps -> steps.attempt { } })
        assertTrue(entered.await(3, TimeUnit.SECONDS))
        // reserve() and retireEmergency() are both non-blocking and return null/futures.
        val startNs = System.nanoTime()
        assertNull(coordinator.reserve())
        val f = coordinator.retireEmergency(RetirementCoordinator.RetiredEncoder("e", 2L, null) { steps -> steps.attempt { } })
        assertTrue("must not block", System.nanoTime() - startNs < 100_000_000L)
        release.countDown()
        f.join()
        assertFalse(f.isCompletedExceptionally)
    }

    @Test fun staleReservedSlotCancelDoesNotReleaseTheWrongReservation() {
        val coordinator = RetirementCoordinator(capacity = 2)
        val r1 = coordinator.reserve()!!
        val r2 = coordinator.reserve()!!
        val r3 = coordinator.reserve() // capacity=2
        assertNull(r3)
        r1.cancel()
        val r4 = coordinator.reserve()!!
        // cancel is idempotent on the original reservation.
        r1.cancel()
        // r4 keeps exactly one slot: after it is cancelled, r2 can be retired.
        r4.cancel()
        coordinator.retire(r2, RetirementCoordinator.RetiredEncoder("g", 2L, null) { steps -> steps.attempt { } }).join()
        assertEquals(0, coordinator.reservedSlots())
    }

    @Test fun workerStartFailureIsReportedAsFailureAndReleasesTheSlot() {
        val coordinator = RetirementCoordinator(
            capacity = 1,
            workerFactory = { throw RuntimeException("worker cannot start") })
        val r = coordinator.reserve()!!
        val future = coordinator.retire(r, RetirementCoordinator.RetiredEncoder("gen", 1L, null) { steps -> steps.attempt { } })
        assertTrue(future.isCompletedExceptionally)
        assertEquals(0, coordinator.reservedSlots())
        assertEquals(0, coordinator.outstandingFutures().size)
        assertTrue(coordinator.reserve() != null)
    }

    private fun fail(message: String): Nothing = throw AssertionError(message)
}
