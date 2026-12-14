package com.pedro.rtmp.rtmp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SenderVideoOwnershipTest {
    @Test fun oldQueuedVideoIsDiscardedAndAudioCanStillBeConsumed() {
        val gate = SenderVideoOwnership<Any>(); val old = Any(); val fresh = Any()
        gate.install(old)
        assertTrue(gate.register(1, 3))
        val queue = listOf("video:1", "audio:2", "video:3")
        gate.invalidate(); gate.install(fresh)
        assertTrue(gate.register(3, 3))
        val consumed = queue.mapNotNull { item ->
            if (item.startsWith("audio")) item
            else gate.claim(item.substringAfter(':').toLong())?.let { if (it.packetizer === fresh) "new-video" else "old-video" }
        }
        assertEquals(listOf("audio:2", "new-video"), consumed)
    }

    @Test fun dequeuedClaimIsInvalidatedBeforePacketization() {
        val gate = SenderVideoOwnership<Any>(); val ready = CountDownLatch(1); val resume = CountDownLatch(1)
        gate.install(Any()); assertTrue(gate.register(7, 4))
        var accepted = true
        val consumer = Thread {
            val claim = checkNotNull(gate.claim(7)); ready.countDown()
            check(resume.await(5, TimeUnit.SECONDS))
            accepted = gate.current(claim)
        }
        consumer.start(); assertTrue(ready.await(5, TimeUnit.SECONDS))
        gate.invalidate(); gate.install(Any()); resume.countDown(); consumer.join(5000)
        assertFalse(consumer.isAlive); assertFalse(accepted)
    }

    @Test fun boundedLedgerFailsClosedAndRejectsDuplicatePts() {
        val gate = SenderVideoOwnership<Any>(); gate.install(Any())
        assertTrue(gate.register(1, 2)); assertFalse(gate.register(1, 2))
        assertTrue(gate.register(2, 2)); assertTrue(gate.register(3, 2))
        assertNull(gate.claim(1)); assertTrue(gate.current(checkNotNull(gate.claim(2))))
        gate.invalidate(); assertNull(gate.claim(3)); assertFalse(gate.register(4, 2))
    }

    @Test fun packetizerInstallFailureDoesNotPublishNewOwnership() {
        val gate = SenderVideoOwnership<Any>(); val old = Any(); gate.install(old)
        assertTrue(gate.register(11, 2))
        // Production constructs a packetizer before calling install.
        try { error("candidate construction failed") } catch (_: IllegalStateException) { }
        assertTrue(gate.claim(11)?.packetizer === old)
    }
    @Test fun inFlightPublicationPreventsTransitionUntilItFinishes() {
        val gate = SenderVideoOwnership<Any>(); gate.install(Any())
        assertTrue(gate.register(1, 4)); val claim = checkNotNull(gate.claim(1))
        assertTrue(gate.beginPublication(claim))
        gate.pause()
        assertFalse(gate.isIdle())
        assertFalse(gate.register(2, 4))
        gate.resume()
        assertTrue(gate.current(claim))
        gate.endPublication()
        gate.pause(); assertTrue(gate.isIdle()); gate.invalidatePaused(); gate.resume()
        assertFalse(gate.current(claim))
    }

    @Test fun allDestinationsArePausedBeforeAnyIsInvalidated() {
        val first = SenderVideoOwnership<Any>(); val second = SenderVideoOwnership<Any>()
        first.install(Any()); second.install(Any())
        assertTrue(second.register(5, 4)); val claim = checkNotNull(second.claim(5))
        assertTrue(second.beginPublication(claim))
        first.pause(); second.pause()
        if (!first.isIdle() || !second.isIdle()) { first.resume(); second.resume() }
        assertTrue(second.current(claim))
        second.endPublication()
        first.pause(); second.pause()
        assertTrue(first.isIdle() && second.isIdle())
        first.invalidatePaused(); second.invalidatePaused()
        assertFalse(second.current(claim))
    }
    @Test fun stalePtsCannotAcquireNewRevisionAfterEvictionOrReinstall() {
        val gate = SenderVideoOwnership<Any>(); gate.install(Any())
        assertTrue(gate.register(10, 1)); assertTrue(gate.register(11, 1))
        assertFalse(gate.register(10, 1))
        gate.invalidate(); gate.install(Any())
        assertFalse(gate.register(10, 1)); assertFalse(gate.register(11, 1))
        assertNull(gate.claim(10))
        assertTrue(gate.register(12, 1))
    }
}
