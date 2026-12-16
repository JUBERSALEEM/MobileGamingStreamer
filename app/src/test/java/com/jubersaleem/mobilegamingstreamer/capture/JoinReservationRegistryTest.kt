package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/**
 * Part 3 concurrency reservation contract: identity-fenced, bounded, exactly-once.
 * Pure — exercises the same pure class the live-join path uses.
 */
class JoinReservationRegistryTest {

    @Test fun acquireThenReleaseFreesTheSlot() {
        val registry = JoinReservationRegistry(sessionId = 42L, maxDestinations = 4)
        val token = registry.tryAcquire("secondary", configGeneration = 100L)
        assertNotNull(token)
        assertEquals(1, registry.heldCount)
        assertTrue(registry.isHeld("secondary"))
        assertTrue(registry.release(token))
        assertFalse(registry.isHeld("secondary"))
        assertEquals(0, registry.heldCount)
    }

    @Test fun duplicateDestinationIdIsRefusedWhileHeld() {
        val registry = JoinReservationRegistry(sessionId = 1L, maxDestinations = 4)
        val first = registry.tryAcquire("secondary", configGeneration = 7L)
        assertNotNull(first)
        assertNull(registry.tryAcquire("secondary", configGeneration = 8L))
        assertEquals(1, registry.heldCount)
        assertTrue(registry.release(first!!))
        assertNotNull(registry.tryAcquire("secondary", configGeneration = 7L))
    }

    @Test fun capacityBoundIsEnforced() {
        val registry = JoinReservationRegistry(sessionId = 1L, maxDestinations = 2)
        val a = registry.tryAcquire("primary", configGeneration = 1L)
        val b = registry.tryAcquire("secondary", configGeneration = 1L)
        assertNotNull(a); assertNotNull(b)
        assertNull(registry.tryAcquire("extra-0", configGeneration = 1L))
        assertEquals(2, registry.heldCount)
    }

    @Test fun doubleReleaseIsIdempotent() {
        val registry = JoinReservationRegistry(sessionId = 1L, maxDestinations = 4)
        val token = registry.tryAcquire("secondary", configGeneration = 1L)!!
        assertTrue(registry.release(token))
        assertFalse(registry.release(token))
        assertEquals(0, registry.heldCount)
    }

    @Test fun foreignTokenCannotReleaseReservation() {
        val registry = JoinReservationRegistry(sessionId = 7L, maxDestinations = 4)
        val other = JoinReservationRegistry(sessionId = 8L, maxDestinations = 4)
        val token = registry.tryAcquire("secondary", configGeneration = 1L)!!
        val foreignToken = other.tryAcquire("secondary", configGeneration = 1L)!!
        assertTrue(registry.release(token))  // own token releases
        assertFalse(registry.release(foreignToken))  // foreign token cannot release
        assertTrue(registry.isValid(token, 1L).not())  // released token is invalid
        assertTrue(other.release(foreignToken))
    }

    @Test fun staleConfigGenerationIsRejectedByValidation() {
        val registry = JoinReservationRegistry(sessionId = 9L, maxDestinations = 4)
        val token = registry.tryAcquire("secondary", configGeneration = 1L)!!
        assertTrue(registry.isValid(token, currentConfigGeneration = 1L))
        assertFalse(registry.isValid(token, currentConfigGeneration = 2L))
        // a foreign session token can never be valid here
        val otherSession = JoinReservationRegistry(sessionId = 10L, maxDestinations = 4)
        assertFalse(registry.isValid(otherSession.tryAcquire("other", configGeneration = 1L), 1L))
    }

    @Test fun concurrentJoinsCannotExceedTheBound() {
        val registry = JoinReservationRegistry(sessionId = 3L, maxDestinations = 3)
        // Pre-hold 2 of 3 slots so exactly one slot is free.
        val preHeld = (0 until 2).map { registry.tryAcquire("pre-$it", configGeneration = 1L)!! }
        val acquisitions = java.util.concurrent.atomic.AtomicInteger(0)
        val failures = java.util.concurrent.atomic.AtomicInteger(0)
        val threads = (0 until 8).map { i ->
            Thread({
                val t = registry.tryAcquire("other-$i", configGeneration = 1L)
                if (t != null) {
                    acquisitions.incrementAndGet()
                    try { Thread.sleep(2 + (Math.random() * 4).toLong()) } catch (_: InterruptedException) {}
                    registry.release(t)
                } else {
                    failures.incrementAndGet()
                }
            }, "joiner-$i").apply { start() }
        }
        threads.forEach { it.join() }
        preHeld.forEach { registry.release(it) }
        assertEquals(8, acquisitions.get() + failures.get())
        // With one free slot every concurrent racer cannot all succeed — the bound holds.
        assertTrue(failures.get() > 0)
        assertEquals(0, registry.heldCount)
    }

    @Test fun releaseAllClearsEverything() {
        val registry = JoinReservationRegistry(sessionId = 5L, maxDestinations = 8)
        registry.tryAcquire("a", configGeneration = 1L)
        registry.tryAcquire("b", configGeneration = 1L)
        registry.tryAcquire("c", configGeneration = 1L)
        assertEquals(3, registry.heldCount)
        registry.releaseAll()
        assertEquals(0, registry.heldCount)
        assertFalse(registry.isHeld("a"))
        assertTrue(registry.release(registry.tryAcquire("a", 1L)))
    }

    @Test fun releaseAndReturnYieldsDestinationThenIsIdempotent() {
        val registry = JoinReservationRegistry(sessionId = 6L, maxDestinations = 4)
        val token = registry.tryAcquire("extra-0", configGeneration = 1L)!!
        assertEquals("extra-0", registry.releaseAndReturn(token))
        assertNull(registry.releaseAndReturn(token))
    }

    @Test fun heldDestinationIdsIsASnapshot() {
        val registry = JoinReservationRegistry(sessionId = 1L, maxDestinations = 4)
        val a = registry.tryAcquire("secondary", configGeneration = 1L)!!
        val b = registry.tryAcquire("extra-0", configGeneration = 1L)!!
        assertEquals(listOf("extra-0", "secondary"), registry.heldDestinationIds())
        registry.release(a)
        registry.release(b)
    }
}
