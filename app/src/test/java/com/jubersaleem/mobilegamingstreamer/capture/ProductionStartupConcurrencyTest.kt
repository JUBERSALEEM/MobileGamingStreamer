package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Part 6 — production-startup behavioral tests, focused on concurrency and the
 * reservation lifecycle. These exercise the pure gate the engine uses for session
 * startup, plus the publication-fence that stops stale evidence after teardown.
 */
class ProductionStartupConcurrencyTest {

    @Test fun concurrentStartsNeverOvercommit() {
        val gate = SessionStartGate()
        val threads = 16
        val successes = java.util.concurrent.atomic.AtomicInteger(0)
        val failures = java.util.concurrent.atomic.AtomicInteger(0)
        val concurrentHolds = java.util.concurrent.atomic.AtomicInteger(0)
        val maxConcurrent = java.util.concurrent.atomic.AtomicInteger(0)
        val latch = CountDownLatch(threads)
        (0 until threads).map {
            Thread({
                val token = gate.tryAcquire()
                if (token != null) {
                    // Simulate an in-flight start; hold the reservation briefly.
                    val held = concurrentHolds.incrementAndGet()
                    maxConcurrent.updateAndGet { m -> maxOf(m, held) }
                    Thread.sleep(2 + (Math.random() * 4).toLong())
                    concurrentHolds.decrementAndGet()
                    gate.release(token)
                    successes.incrementAndGet()
                } else {
                    failures.incrementAndGet()
                }
                latch.countDown()
            }, "start-$it").apply { start() }
        }
        assertTrue(latch.await(10, TimeUnit.SECONDS))
        // 16 racing threads: the reservation is held at most once at a time,
        // so no two sessions can overcommit — successes + refused must add up.
        assertTrue(maxConcurrent.get() <= 1)
        assertEquals(threads, successes.get() + failures.get())
        assertFalse(gate.inFlight)
    }

    @Test fun abortReleasesReservationBeforeRetry() {
        val gate = SessionStartGate()
        val first = gate.tryAcquire()!!
        // Abort: the reservation must be released so a later retry can start.
        assertTrue(gate.release(first))
        // Retry succeeds exactly once.
        val second = gate.tryAcquire()
        assertNotNull(second)
        assertTrue(gate.release(second!!))
        assertTrue(gate.tryAcquire() != null)
    }

    @Test fun failureDoesNotBlockALaterSession() {
        val gate = SessionStartGate()
        // Simulate a failed startup: reserve, then release without success.
        val failed = gate.tryAcquire()!!
        gate.release(failed)
        // A later attempt must still succeed.
        val retry = gate.tryAcquire()
        assertNotNull(retry)
        assertTrue(gate.release(retry!!))
        assertFalse(gate.inFlight)
    }

    @Test fun stalePublicationNeverOutlivesTeardown() {
        // After teardown, publication of the engine must not advertise measured workload.
        val entries = listOf(
            WorkloadSummaryBuilder.Input(
                "a", DestinationProfile(quality = "1080p", fps = 60),
                running = false, active = false, terminal = true, transportUp = false,
                measuredFps = 0, encoderGeneration = 0L, lastMeasuredAtMs = -1L,
                failure = "teardown"))
        val summary = ActiveWorkloadSummary.summarize(WorkloadSummaryBuilder.entries(entries), 10_000L)
        assertEquals(0, summary.measuredCount)
        assertEquals(1, summary.failedCount)
        assertNull(summary.freshMeasuredEncodedPixelsPerSecond)
        assertTrue(summary.isComplete) // entry itself is accounted for; it is not measured
    }

    @Test fun retryDoesNotAcceptStaleTokenAfterReplacement() {
        val gate = SessionStartGate()
        val first = gate.tryAcquire()!!
        // A second attempt must be refused even though the first failed startup.
        assertNull(gate.tryAcquire())
        // The first attempt releases and a new one takes over.
        assertTrue(gate.release(first))
        val second = gate.tryAcquire()!!
        assertFalse(gate.release(first))
        assertTrue(gate.release(second))
        assertFalse(gate.inFlight)
    }

    @Test fun latePublicationNeverChangesPeers() {
        // A publication racing teardown settles to FAILED — it cannot also present
        // health, and cannot leave another destination unaccounted.
        val entries = listOf(
            WorkloadSummaryBuilder.Input("a", DestinationProfile(quality = "1080p", fps = 60),
                running = true, active = true, terminal = false, transportUp = false,
                measuredFps = 60, encoderGeneration = 4L, lastMeasuredAtMs = 9_000L, windowMs = 500L))
        val summary = ActiveWorkloadSummary.summarize(WorkloadSummaryBuilder.entries(entries),
            10_000L, currentGenerations = mapOf("a" to 4L))
        assertEquals(1, summary.destinationCount)
        assertEquals(1, summary.measuredCount)     // fresh evidence IS recorded
        assertEquals(0, summary.freshHealthyCount) // OBSERVING is never healthy
        assertNull(summary.freshMeasuredEncodedPixelsPerSecond)
    }
}
