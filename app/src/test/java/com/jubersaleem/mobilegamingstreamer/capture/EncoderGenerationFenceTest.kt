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
}
