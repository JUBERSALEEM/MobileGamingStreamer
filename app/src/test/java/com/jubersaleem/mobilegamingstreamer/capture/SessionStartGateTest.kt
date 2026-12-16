package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

class SessionStartGateTest {

    @Test fun acquireThenReleaseEnablesAnotherAttempt() {
        val gate = SessionStartGate()
        val first = gate.tryAcquire()
        assertNotNull(first)
        assertTrue(gate.inFlight)
        assertTrue(gate.release(first!!))
        assertFalse(gate.inFlight)
        val second = gate.tryAcquire()
        assertNotNull(second)
        assertNotEquals(first.id, second!!.id)
        assertTrue(gate.release(second))
    }

    @Test fun concurrentAttemptIsRefusedHonestly() {
        val gate = SessionStartGate()
        val first = gate.tryAcquire()
        assertNotNull(first)
        assertNull(gate.tryAcquire())
        assertNull(gate.tryAcquire())
        assertTrue(gate.release(first!!))
        assertNotNull(gate.tryAcquire())
    }

    @Test fun staleTokenCannotReleaseNewReservation() {
        val gate = SessionStartGate()
        val old = gate.tryAcquire()!!
        assertTrue(gate.release(old))
        val new = gate.tryAcquire()!!
        assertFalse(gate.release(old))
        assertTrue(gate.inFlight)
        assertTrue(gate.release(new))
        assertFalse(gate.inFlight)
    }

    @Test fun foreignTokenCannotRelease() {
        val gate = SessionStartGate()
        val foreignGate = SessionStartGate()
        val foreign = foreignGate.tryAcquire()!!
        val mine = gate.tryAcquire()!!
        assertFalse(gate.release(foreign))
        assertTrue(gate.inFlight)
        assertTrue(gate.release(mine))
        assertTrue(foreignGate.release(foreign))
    }

    @Test fun attemptsAreMonotone() {
        val gate = SessionStartGate()
        val before = gate.attempts
        val token = gate.tryAcquire()!!
        assertTrue(gate.attempts > before)
        assertTrue(gate.release(token))
        assertTrue(gate.attempts >= before + 1)
    }
}
