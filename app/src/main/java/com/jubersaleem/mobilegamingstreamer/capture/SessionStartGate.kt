package com.jubersaleem.mobilegamingstreamer.capture

import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Part 4 — bounded, generation-fenced session-start reservation.
 *
 * A session start holds the reservation from the moment the attempt begins until the
 * attempt returns (success, refusal, abort or rollback). A second concurrent attempt
 * cannot allocate encoders/EGL for the same engine and returns honestly — it cannot
 * overcommit the device. The reservation is released exactly once per attempt, on
 * every exit path, so a failed start never blocks a later retry.
 *
 * The token is identity-fenced: releasing a foreign token is impossible, and a
 * stale token from a retired attempt can never release a new reservation.
 */
internal class SessionStartGate {
    private val current = AtomicReference<Token?>(null)
    private val counter = AtomicLong(0)

    /** Identity token representing one reservation; never reused across attempts. */
    class Token private constructor(val id: Long) {
        companion object { internal fun of(id: Long): Token = Token(id) }
    }

    /** Attempt to take the reservation; returns null when one is already held. */
    fun tryAcquire(): Token? {
        val t = Token.of(counter.incrementAndGet())
        return if (current.compareAndSet(null, t)) t else null
    }

    /** Release the reservation held by [token]. No-op and returns false for a foreign token. */
    fun release(token: Token): Boolean = current.compareAndSet(token, null)

    /** True while a reservation is held (for diagnostics). */
    val inFlight: Boolean get() = current.get() != null

    /** Total number of reservations acquired (for diagnostics). Never decreases. */
    val attempts: Long get() = counter.get()
}
