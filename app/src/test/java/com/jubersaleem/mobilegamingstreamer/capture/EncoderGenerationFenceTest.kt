package com.jubersaleem.mobilegamingstreamer.capture

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EncoderGenerationFenceTest {
    @Test fun stalePublicationAfterReplacementIsRejected() {
        val lock = Any()
        var generation = 1L
        var config: String? = "old"
        val drainReady = CountDownLatch(1)
        val continueDrain = CountDownLatch(1)
        val done = CountDownLatch(1)
        var accepted = true
        val drain = Thread {
            drainReady.countDown()
            check(continueDrain.await(5, TimeUnit.SECONDS))
            accepted = EncoderGenerationFence.applyIfCurrent(lock, 1, { generation }) { config = "late" }
            done.countDown()
        }
        drain.start()
        assertTrue(drainReady.await(5, TimeUnit.SECONDS))
        synchronized(lock) { generation++; config = null }
        continueDrain.countDown()
        assertTrue(done.await(5, TimeUnit.SECONDS))
        drain.join()
        assertFalse(accepted)
        assertEquals(null, config)
        assertTrue(EncoderGenerationFence.applyIfCurrent(lock, 2, { generation }) { config = "new" })
        assertEquals("new", config)
    }

    @Test fun failedCandidateDoesNotAdvanceGenerationOrDiscardCurrentConfig() {
        val lock = Any()
        var generation = 7L
        var config = "current"
        val candidatePrepared = false
        synchronized(lock) { if (candidatePrepared) { generation++; config = "" } }
        assertTrue(EncoderGenerationFence.applyIfCurrent(lock, 7, { generation }) { config = "updated" })
        assertEquals("updated", config)
        assertFalse(EncoderGenerationFence.applyIfCurrent(lock, 7, { generation }, { false }) { config = "bad" })
        assertEquals("updated", config)
    }
    @Test fun oldDrainObservationCannotAdvanceReplacementCounterOrLineage() {
        val lock = Any()
        var generation = 1L
        val counter = EncoderOutputCounter()
        var now = 1001L
        val lineage = VideoFrameLineage(1, socketClockMs = { now })
        val drainReady = CountDownLatch(1)
        val resume = CountDownLatch(1)
        var accepted = true
        val oldDrain = Thread {
            drainReady.countDown()
            check(resume.await(5, TimeUnit.SECONDS))
            accepted = EncoderGenerationFence.applyIfCurrent(lock, 1L, { generation }) {
                counter.record(100, 1000L)
                lineage.encoded(1000L, 1L)
            }
        }
        oldDrain.start()
        assertTrue(drainReady.await(5, TimeUnit.SECONDS))
        synchronized(lock) { generation = 2L; assertTrue(lineage.advanceEncoderGeneration(2L)) }
        resume.countDown(); oldDrain.join()
        assertFalse(accepted)
        assertEquals(0L, counter.snapshot().frames)
        assertTrue(EncoderGenerationFence.applyIfCurrent(lock, 2L, { generation }) {
            counter.record(50, 2000L)
            lineage.encoded(2000L, 2L)
        })
        assertEquals(1L, counter.snapshot().frames)
        assertEquals(50L, counter.snapshot().bytes)
    }
}
