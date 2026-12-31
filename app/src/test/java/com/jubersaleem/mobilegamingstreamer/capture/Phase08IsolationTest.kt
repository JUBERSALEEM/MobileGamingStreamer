package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/**
 * Phase 08 C6 — per-destination isolation, simulated synchronously through the
 * pure mailbox and fan-out primitives. A slow destination must never block a
 * healthy sibling, and one failure must never terminate siblings.
 */
class Phase08IsolationTest {

    private fun presentFrame(mailbox: OutputFrameMailbox, ptsNs: Long, nowNs: Long): Boolean {
        val lease = mailbox.acquire() ?: return false  // bounded, never queued
        mailbox.publish(lease, ptsNs, nowNs, nowNs)
        val frame = mailbox.take() ?: return false
        val ok = mailbox.presentable(frame, nowNs)
        if (ok && mailbox.recordPresented(frame)) mailbox.complete(frame)
        else mailbox.complete(frame)
        return ok
    }

    @Test fun slowDestinationFillsItsMailboxWhileHealthySiblingStillPresentsEveryFrame() {
        val slow = OutputFrameMailbox(2)
        val healthy = OutputFrameMailbox(2)
        // Slow destination: fills all slots and stops draining.
        repeat(2) { i ->
            val lease = slow.acquire()!!
            slow.publish(lease, (1_000 + i).toLong(), (1_000 + i).toLong(), (1_000 + i).toLong())
        }
        assertNull(slow.acquire())                     // explicit backpressure, never queued
        assertTrue(slow.owned() <= 2)                  // never grows beyond capacity
        // Healthy destination: unaffected by the slow one's mailbox state.
        var presented = 0
        for (frame in 0 until 100) {
            val base = 1_000_000_000L + frame * 1_000_000L
            presented += if (presentFrame(healthy, base, base)) 1 else 0
        }
        assertEquals(100, presented)
        // The slow destination recovers once it drains again.
        repeat(2) {
            val frame = slow.take()
            if (frame != null) {
                if (slow.presentable(frame, 1_000_000_000L)) slow.recordPresented(frame)
                slow.complete(frame)
            }
        }
        val base = 2_000_000_000L
        assertTrue(presentFrame(slow, base, base))
    }

    @Test fun failedDestinationFailureSurfacesOnlyInsideThatDestination() {
        // Mirror of the delivery-isolation path with two pipeline-like values.
        val healthyKeys = mutableListOf<String>()
        val failures = mutableListOf<String>()
        val count = DestinationDeliveryIsolation.deliver(
            listOf("fast", "slow", "failed"),
            { id ->
                if (id == "failed") throw IllegalStateException("enqueue")
                healthyKeys.add(id)
            },
            { id, _ -> failures.add(id) }
        )
        assertEquals(1, failures.size)
        assertEquals(listOf("failed"), failures)
        assertEquals(listOf("fast", "slow"), healthyKeys)
        assertEquals(1, count)
    }

    @Test fun mailboxBackpressureIsBoundedAndNeverGrowsBeyondCapacity() {
        val mailbox = OutputFrameMailbox(3)
        var blocked = 0
        var published = 0
        for (frame in 0 until 20) {
            val lease = mailbox.acquire()
            if (lease == null) { blocked++; continue }
            val pts = frame.toLong() * 1_000_000_000L
            mailbox.publish(lease, pts, pts, pts)
            published++
        }
        assertTrue("blocked frames must be reported", blocked > 0)
        assertTrue(published <= 3)
        assertTrue(mailbox.owned() <= 3)
        // Drain exactly the frames we published: acquire succeeds again.
        repeat(published) { mailbox.take()?.let { mailbox.complete(it) } }
        assertNotNull(mailbox.acquire())
    }
}
