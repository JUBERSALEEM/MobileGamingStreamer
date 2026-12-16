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

    @Test fun hungDrainBlocksAllReleasesAndPresenterAwait() {
        // The drain is still alive: every gate (presenter, resources) must wait.
        val drainRelease = CountDownLatch(1)
        val drain = Thread { drainRelease.await() }.apply { isDaemon = true; start() }
        val presenterSpy = AtomicInteger(0)
        val codecStop = AtomicInteger(0); val surfaceRelease = AtomicInteger(0); val destRelease = AtomicInteger(0)
        val presenter = object : RetireablePresenter {
            override fun awaitCompletion() { presenterSpy.incrementAndGet() }
        }
        val coordinator = RetirementCoordinator(capacity = 1)
        val future = coordinator.retireEmergency(RetirementCoordinator.RetiredEncoder("gen-hung-drain", 1L,
            drainThread = drain, presenter = presenter,
            cleanup = { steps ->
                steps.attempt { codecStop.incrementAndGet() }
                steps.attempt { surfaceRelease.incrementAndGet() }
                steps.attempt { destRelease.incrementAndGet() }
            }))
        // While the drain is alive: future is still pending, nothing has run.
        assertFalse(future.isDone)
        Thread.sleep(100)
        assertEquals(0, presenterSpy.get())
        assertEquals(0, codecStop.get())
        assertEquals(0, surfaceRelease.get())
        assertEquals(0, destRelease.get())
        // Shutdown tracking: outstanding holds the obligation; quarantine empty — it is not proven, not failed.
        assertTrue(coordinator.outstandingFutures().contains(future))
        assertEquals(0, coordinator.quarantineCount())
        // Let the drain exit: gates pass, cleanup runs.
        drainRelease.countDown()
        future.get(5, TimeUnit.SECONDS)
        assertTrue(future.isDone)
        assertEquals(1, codecStop.get())
        assertEquals(1, surfaceRelease.get())
        assertEquals(1, destRelease.get())
        assertEquals(1, presenterSpy.get())
    }

    @Test fun presenterGateFailurePreventsAllReleasesAndQuarantines() {
        val ready = CountDownLatch(1); val release = CountDownLatch(1)
        val drain = Thread { ready.countDown(); release.await() }.apply { isDaemon = true; start() }
        assertTrue(ready.await(3, TimeUnit.SECONDS))
        val codecStop = AtomicInteger(0); val surfaceRelease = AtomicInteger(0); val destRelease = AtomicInteger(0)
        val presenter = object : RetireablePresenter {
            override fun awaitCompletion() { error("EGL worker exited without proving native cleanup") }
        }
        val coordinator = RetirementCoordinator(capacity = 1)
        val future = coordinator.retireEmergency(RetirementCoordinator.RetiredEncoder("gen-presenter-fail", 7L,
            drainThread = drain, presenter = presenter,
            cleanup = { steps ->
                steps.attempt { codecStop.incrementAndGet() }
                steps.attempt { surfaceRelease.incrementAndGet() }
                steps.attempt { destRelease.incrementAndGet() }
            }))
        release.countDown()
        try { future.get(5, TimeUnit.SECONDS); fail("failure must be observable") } catch (_: java.util.concurrent.ExecutionException) { }
        // NOT marked successful, NOT released, quarantined and preserved.
        assertEquals(0, codecStop.get())
        assertEquals(0, surfaceRelease.get())
        assertEquals(0, destRelease.get())
        assertTrue(future.isCompletedExceptionally)
        assertEquals(1, coordinator.quarantineCount())
        val record = coordinator.quarantined().single()
        assertEquals("gen-presenter-fail", record.label)
        assertEquals(7L, record.generation)
        assertTrue(record.reason.message?.contains("EGL worker exited") == true)
        assertEquals(0, coordinator.reservedSlots())
        assertFalse(coordinator.outstandingFutures().contains(future))
    }

    @Test fun successfulDrainAndPresenterRunCleanupInOrder() {
        val drainRelease = CountDownLatch(1)
        val drain = Thread { drainRelease.await() }.apply { isDaemon = true; start() }
        val order = java.util.concurrent.CopyOnWriteArrayList<String>()
        val presenter = object : RetireablePresenter {
            override fun awaitCompletion() { order.add("presenter-await"); order.add("presenter-done") }
        }
        val coordinator = RetirementCoordinator(capacity = 1)
        val future = coordinator.retireEmergency(RetirementCoordinator.RetiredEncoder("gen-clean", 3L,
            drainThread = drain, presenter = presenter,
            cleanup = { steps ->
                steps.attempt { order.add("codec-stop") }
                steps.attempt { order.add("surface-release") }
                steps.attempt { order.add("destination-release") }
            }))
        // Nothing may happen while the drain is still alive.
        assertFalse(future.isDone)
        drainRelease.countDown()
        future.get(5, TimeUnit.SECONDS)
        assertFalse(future.isCompletedExceptionally)
        assertEquals(listOf("presenter-await", "presenter-done", "codec-stop", "surface-release", "destination-release"), order.toList())
        assertEquals(0, coordinator.quarantineCount())
    }

    @Test fun quarantineDoesNotBlockUnrelatedObligations() {
        val ordering = java.util.concurrent.CopyOnWriteArrayList<String>()
        val failingPresenter = object : RetireablePresenter {
            override fun awaitCompletion() { error("worker failed") }
        }
        val healthyPresenter = object : RetireablePresenter {
            override fun awaitCompletion() { ordering.add("healthy-presenter-done") }
        }
        val coordinator = RetirementCoordinator(capacity = 2)
        val failed = coordinator.retireEmergency(RetirementCoordinator.RetiredEncoder("gen-bad", 1L,
            drainThread = null, presenter = failingPresenter,
            cleanup = { steps -> steps.attempt { ordering.add("bad-cleanup-must-not-run") } }))
        val healthy = coordinator.retireEmergency(RetirementCoordinator.RetiredEncoder("gen-good", 2L,
            drainThread = null, presenter = healthyPresenter,
            cleanup = { steps -> steps.attempt { ordering.add("good-cleanup") } }))
        try { failed.get(5, TimeUnit.SECONDS); fail("failure must be observable") } catch (_: java.util.concurrent.ExecutionException) { }
        healthy.get(5, TimeUnit.SECONDS)
        // The unrelated obligation completes normally and the bad one left no residue.
        assertTrue(healthy.isDone)
        assertFalse(healthy.isCompletedExceptionally)
        assertFalse(ordering.contains("bad-cleanup-must-not-run"))
        assertEquals(1, ordering.count { it == "good-cleanup" })
        assertEquals(1, ordering.count { it == "healthy-presenter-done" })
        assertEquals(1, coordinator.quarantineCount())
        assertTrue(coordinator.quarantined().single().label == "gen-bad")
        assertEquals(0, coordinator.reservedSlots())
    }

    @Test fun quarantineRemainsVisibleAfterCloseAndShutdownTracking() {
        val coordinator = RetirementCoordinator(capacity = 2)
        coordinator.close()
        val presenter = object : RetireablePresenter {
            override fun awaitCompletion() { error("unproven") }
        }
        val future = coordinator.retireEmergency(RetirementCoordinator.RetiredEncoder("gen-post-close", 4L,
            drainThread = null, presenter = presenter,
            cleanup = { steps -> steps.attempt { error("must-not-run") } }))
        try { future.get(5, TimeUnit.SECONDS); fail("failure must be observable") } catch (_: java.util.concurrent.ExecutionException) { }
        // Future failed AND is tracked in shutdown-facing diagnostics.
        assertTrue(coordinator.quarantineCount() >= 1)
        val record = coordinator.quarantined().first { it.label == "gen-post-close" }
        assertTrue(record.reason.message?.contains("unproven") == true)
        // Shutdown semantics: quarantine is observable, not silently gone.
        assertTrue(coordinator.quarantined().any { it.label == "gen-post-close" })
    }

    @Test fun bestEffortCleanupRunsAfterGatesPassButFailureIsQuarantined() {
        val healthyPresenter = object : RetireablePresenter {
            override fun awaitCompletion() { }
        }
        val coordinator = RetirementCoordinator(capacity = 1)
        val future = coordinator.retireEmergency(RetirementCoordinator.RetiredEncoder("gen-cleanup-fail", 5L,
            drainThread = null, presenter = healthyPresenter,
            cleanup = { steps ->
                steps.attempt { error("codec stop failed") }
                steps.attempt { error("surface release failed") }
            }))
        try { future.get(5, TimeUnit.SECONDS); fail("failure must be observable") } catch (_: java.util.concurrent.ExecutionException) { }
        assertTrue(future.isCompletedExceptionally)
        // Gates passed; cleanup fault is surfaced as quarantine, not success.
        assertEquals(1, coordinator.quarantineCount())
        assertTrue(coordinator.quarantined().single().reason.message?.contains("codec stop failed") == true)
        assertEquals(0, coordinator.reservedSlots())
    }

    @Test fun unprovenPresenterHangsShutdownTrackingNotFutureCompletion() {
        // A presenter that never completes must not be quarantined (not proven,
        // not failed) — shutdown stays blocked awaiting its outstanding future.
        val parked = CountDownLatch(1)
        val presenter = object : RetireablePresenter {
            override fun awaitCompletion() { parked.await() }
        }
        val coordinator = RetirementCoordinator(capacity = 1)
        val future = coordinator.retireEmergency(RetirementCoordinator.RetiredEncoder("gen-hang", 9L,
            drainThread = null, presenter = presenter,
            cleanup = { steps -> steps.attempt { } }))
        try {
            future.get(400, TimeUnit.MILLISECONDS)
            fail("hanging presenter must keep the retirement pending")
        } catch (_: java.util.concurrent.TimeoutException) { }
        assertFalse(future.isDone)
        assertTrue(coordinator.outstandingFutures().contains(future))
        assertEquals(0, coordinator.quarantineCount())
        parked.countDown()
        future.get(5, TimeUnit.SECONDS)
        assertTrue(future.isDone)
    }

    @Test fun failedPresenterGateRetainsStrongResourceOwnership() {
        val spec = RetirementCoordinator.RetiredEncoder(
            label = "gen-presenter-retention", generation = 42L,
            drainThread = null, presenter = object : RetireablePresenter {
                override fun awaitCompletion() { error("EGL worker exited without proving native cleanup") }
            },
            cleanup = { steps -> steps.attempt { error("must-never-run") } })
        val coordinator = RetirementCoordinator(capacity = 1)
        val future = coordinator.retireEmergency(spec)
        try { future.get(5, TimeUnit.SECONDS); fail("failure must be observable") } catch (_: java.util.concurrent.ExecutionException) { }
        // Strong ownership: the quarantine retains the exact obligation and its dependencies.
        val records = coordinator.quarantined()
        assertEquals(1, records.size)
        assertTrue(records.single().retained === spec)
        assertTrue(records.single().retained.presenter === spec.presenter)
        assertTrue(records.single().retained.cleanup === spec.cleanup)
    }

    @Test fun workerStartFailureRetainsStrongResourceOwnership() {
        val spec = RetirementCoordinator.RetiredEncoder("gen-start-fail-retention", 19L,
            drainThread = null, presenter = null,
            cleanup = { steps -> steps.attempt { } })
        val coordinator = RetirementCoordinator(
            capacity = 1, workerFactory = { throw RuntimeException("worker cannot start") })
        val future = coordinator.retireEmergency(spec)
        try { future.get(5, TimeUnit.SECONDS); fail("failure must be observable") } catch (_: java.util.concurrent.ExecutionException) { }
        val record = coordinator.quarantined().single()
        assertTrue(record.retained === spec)
        assertEquals("gen-start-fail-retention", record.label)
        assertEquals(19L, record.generation)
        assertEquals(0, coordinator.reservedSlots())
    }

    @Test fun exceptionalDrainTerminationIsDetectedAndQuarantined() {
        val drainFailure = java.util.concurrent.atomic.AtomicReference<Throwable>()
        val drain = Thread({
            try { Thread.sleep(30); throw RuntimeException("drain died") }
            catch (error: Throwable) { drainFailure.set(error) }
        }).apply { isDaemon = true; start() }
        val presenterSpy = AtomicInteger(0)
        val codecStop = AtomicInteger(0)
        val presenter = object : RetireablePresenter {
            override fun awaitCompletion() { presenterSpy.incrementAndGet() }
        }
        val spec = RetirementCoordinator.RetiredEncoder("gen-drain-death", 11L,
            drainThread = drain, drainFailure = drainFailure, presenter = presenter,
            cleanup = { steps -> steps.attempt { codecStop.incrementAndGet() } })
        val coordinator = RetirementCoordinator(capacity = 1)
        val future = coordinator.retireEmergency(spec)
        try { future.get(5, TimeUnit.SECONDS); fail("failure must be observable") } catch (_: java.util.concurrent.ExecutionException) { }
        // Exceptional drain termination: quarantined, not silently treated as success.
        assertEquals(0, presenterSpy.get())
        assertEquals(0, codecStop.get())
        val record = coordinator.quarantined().single()
        assertTrue(record.retained === spec)
        assertTrue(record.reason.message?.contains("drain died") == true)
        assertEquals(0, coordinator.reservedSlots())
    }

    @Test fun normalDrainCompletionIsNotMistakenForFailure() {
        val drainFailure = java.util.concurrent.atomic.AtomicReference<Throwable>()
        val drain = Thread { drainFailure.set(null) }.apply { isDaemon = true; start() }
        drain.join()
        val codecStop = AtomicInteger(0)
        val spec = RetirementCoordinator.RetiredEncoder("gen-normal-drain", 12L,
            drainThread = drain, drainFailure = drainFailure,
            cleanup = { steps -> steps.attempt { codecStop.incrementAndGet() } })
        val coordinator = RetirementCoordinator(capacity = 1)
        val future = coordinator.retireEmergency(spec)
        future.get(5, TimeUnit.SECONDS)
        assertEquals(1, codecStop.get())
        assertEquals(0, coordinator.quarantineCount())
    }

    @Test fun cleanupCallbacksAreNeverInvokedAfterFailedGates() {
        val codecRelease = AtomicInteger(0)
        val surfaceRelease = AtomicInteger(0)
        val destinationRelease = AtomicInteger(0)
        val spec = RetirementCoordinator.RetiredEncoder("gen-callbacks-never", 21L,
            drainThread = null,
            presenter = object : RetireablePresenter {
                override fun awaitCompletion() { error("presenter gate failed") }
            },
            cleanup = { steps ->
                steps.attempt { codecRelease.incrementAndGet() }
                steps.attempt { surfaceRelease.incrementAndGet() }
                steps.attempt { destinationRelease.incrementAndGet() }
            })
        val coordinator = RetirementCoordinator(capacity = 1)
        val future = coordinator.retireEmergency(spec)
        try { future.get(5, TimeUnit.SECONDS); fail("failure must be observable") } catch (_: java.util.concurrent.ExecutionException) { }
        assertEquals(0, codecRelease.get())
        assertEquals(0, surfaceRelease.get())
        assertEquals(0, destinationRelease.get())
        // Quarantine keeps the obligation strongly retained beyond future completion.
        assertTrue(coordinator.quarantined().any { it.retained === spec })
    }

    private fun fail(message: String): Nothing = throw AssertionError(message)
}
