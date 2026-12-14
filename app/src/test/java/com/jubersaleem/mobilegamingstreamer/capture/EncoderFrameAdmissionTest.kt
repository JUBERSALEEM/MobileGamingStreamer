package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class EncoderFrameAdmissionTest {
    @Test fun pausedOldDrainCannotSubmitAfterReplacement() {
        val encoder = Any(); val transport = Any(); val admission = EncoderFrameAdmission()
        var generation = 1L
        val ready = CountDownLatch(1); val proceed = CountDownLatch(1)
        val queue = mutableListOf<Long>()
        var accepted = EncoderFrameAdmission.Result.SUBMITTED
        val oldDrain = Thread {
            ready.countDown()
            check(proceed.await(5, TimeUnit.SECONDS))
            accepted = admission.submit(encoder, transport, 1, { generation }, { true }, 1) { queue.add(1) }
        }
        oldDrain.start()
        assertTrue(ready.await(5, TimeUnit.SECONDS))
        synchronized(encoder) { generation = 2 }
        proceed.countDown(); oldDrain.join(5000)
        assertFalse(oldDrain.isAlive)
        assertEquals(EncoderFrameAdmission.Result.STALE, accepted)
        assertTrue(queue.isEmpty())
        assertEquals(EncoderFrameAdmission.Result.SUBMITTED,
            admission.submit(encoder, transport, 2, { generation }, { true }, 2) { queue.add(2) })
        assertEquals(listOf(2L), queue)
    }

    @Test fun replacementWaitsForInFlightAdmissionBeforeChangingGeneration() {
        val encoder = Any(); val transport = Any(); val admission = EncoderFrameAdmission()
        var generation = 1L
        val entered = CountDownLatch(1); val attempted = CountDownLatch(1); val proceed = CountDownLatch(1)
        val order = mutableListOf<String>()
        val drain = Thread {
            admission.submit(encoder, transport, 1, { generation }, { true }, 1) {
                entered.countDown()
                check(proceed.await(5, TimeUnit.SECONDS))
                order.add("submitted")
            }
        }
        val replacement = Thread {
            check(entered.await(5, TimeUnit.SECONDS))
            attempted.countDown()
            synchronized(encoder) { generation = 2; order.add("replaced") }
        }
        drain.start(); replacement.start()
        assertTrue(attempted.await(5, TimeUnit.SECONDS))
        proceed.countDown(); drain.join(5000); replacement.join(5000)
        assertFalse(drain.isAlive); assertFalse(replacement.isAlive)
        assertEquals(listOf("submitted", "replaced"), order)
    }

    @Test fun timestampsStayMonotonicAcrossGenerations() {
        val encoder = Any(); val transport = Any(); val admission = EncoderFrameAdmission()
        var generation = 1L
        val queued = mutableListOf<Long>()
        fun submit(gen: Long, pts: Long) = admission.submit(encoder, transport, gen, { generation }, { true }, pts) { queued.add(pts) }
        assertEquals(EncoderFrameAdmission.Result.SUBMITTED, submit(1, 100))
        synchronized(encoder) { generation = 2 }
        assertEquals(EncoderFrameAdmission.Result.STALE, submit(1, 101))
        assertEquals(EncoderFrameAdmission.Result.NON_MONOTONIC, submit(2, 100))
        assertEquals(EncoderFrameAdmission.Result.NON_MONOTONIC, submit(2, 99))
        assertEquals(EncoderFrameAdmission.Result.SUBMITTED, submit(2, 101))
        assertEquals(listOf(100L, 101L), queued)
    }

    @Test fun staleTransportIsRejectedWithoutCallingQueue() {
        var queued = false
        val accepted = EncoderFrameAdmission().submit(Any(), Any(), 2, { 2 }, { false }, 1) { queued = true }
        assertEquals(EncoderFrameAdmission.Result.STALE, accepted); assertFalse(queued)
    }
}
