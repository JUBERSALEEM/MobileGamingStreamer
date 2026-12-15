package com.jubersaleem.mobilegamingstreamer.capture

import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicInteger

/**
 * Bounded, shared retirement lifecycle for detached encoder generations.
 *
 * A retired generation owns: codec + input surface + drain worker + presenter
 * worker + GPU fences + EGL-dependent resources + cleanup completion/failure
 * state. Ownership transfers to this coordinator exactly once, before detachment.
 * The render owner never waits on it: retirement runs on its own background
 * worker and the owner only reserves capacity up front or cancels the reservation.
 *
 * Cleanup completes only when every dependent user has exited. Codec buffers are
 * released by the drain worker itself (through the old codec); the coordinator
 * destroys the codec/surface after the drain exits and awaits the presenter's
 * proven cleanup before anyone may destroy the shared EGL display/context.
 * Any fault leaves completion exceptional and the resources retained — it is
 * never reported as success.
 */
internal class RetirementCoordinator(
    private val capacity: Int = DEFAULT_CAPACITY,
    /** Injectable for deterministic tests; defaults to daemon threads. */
    private val workerFactory: (Runnable) -> Thread = { runnable ->
        Thread(runnable, "MGS-retire").apply { isDaemon = true }
    }
) {
    /** Everything owned by a retired generation; ownership transfers ONLY via retire(). */
    data class RetiredEncoder(
        val label: String,
        val generation: Long,
        /** Drain worker belonging to this generation; awaited before any codec is touched. */
        val drainThread: Thread? = null,
        /** Releases codec/surface and awaits the presenter. */
        val cleanup: (CleanupSteps) -> Unit
    )

    /** Bounded admission handle. Must be consumed by retire() or cancelled. */
    internal class Reservation internal constructor(private val coordinator: RetirementCoordinator) {
        private val state = AtomicInteger(STATE_HELD) // 0 = held, 1 = retired, 2 = cancelled

        fun cancel(): Unit {
            if (state.compareAndSet(STATE_HELD, STATE_CANCELLED)) coordinator.releaseReservation(this)
        }

        /** Called by the coordinator exactly once; false when already consumed/cancelled. */
        internal fun consumeForRetirement(): Boolean = state.compareAndSet(STATE_HELD, STATE_RETIRED)

        internal fun isRetired(): Boolean = state.get() == STATE_RETIRED

        private companion object {
            const val STATE_HELD = 0
            const val STATE_RETIRED = 1
            const val STATE_CANCELLED = 2
        }
    }

    private companion object {
        const val DEFAULT_CAPACITY = 4
    }

    private val lock = Any()
    private var reserved = 0
    private val outstanding = mutableListOf<CompletableFuture<Unit>>()

    /** True when the next detachment could be admitted. */
    @Synchronized
    fun canAdmit(): Boolean = reserved < capacity

    /** Atomically reserve a retirement slot. Returns null when the bound is exhausted. */
    @Synchronized
    fun reserve(): Reservation? {
        if (reserved >= capacity) return null
        reserved++
        return Reservation(this)
    }

    internal fun releaseReservation(reservation: Reservation) {
        synchronized(lock) { reserved = (reserved - 1).coerceAtLeast(0) }
    }

    /** Hand over exactly one retired generation. Never blocks the caller. */
    fun retire(reservation: Reservation? = null, spec: RetiredEncoder): CompletableFuture<Unit> {
        val consumed = reservation != null && reservation.consumeForRetirement()
        val future = CompletableFuture<Unit>()
        synchronized(lock) { outstanding.add(future) }
        workerFactory(Runnable {
            var fault: Throwable? = null
            try {
                val steps = CleanupSteps()
                if (spec.drainThread != null) steps.attempt { awaitWorkerExit(spec.drainThread) }
                steps.attempt { spec.cleanup(steps) }
                steps.finish()
            } catch (error: Throwable) {
                fault = error
            } finally {
                // Bookkeeping happens before the future completes, so any
                // caller that observes completion also observes the released slot
                // and the pruned outstanding list.
                synchronized(lock) {
                    if (consumed) reserved = (reserved - 1).coerceAtLeast(0)
                    outstanding.remove(future)
                }
                val error = fault
                if (error == null) future.complete(Unit) else future.completeExceptionally(error)
            }
        }).start()
        return future
    }

    /** A retired generation that does not consume admission (terminal/startup/whole-pipeline retirement). */
    fun retireEmergency(spec: RetiredEncoder): CompletableFuture<Unit> = retire(null, spec)

    /** Snapshot of futures currently being retired; shutdown awaits every one of them. */
    @Synchronized
    fun outstandingFutures(): List<CompletableFuture<Unit>> = outstanding.toList()

    /** Number of admission slots currently held (held reservations + in-flight retirements). */
    @Synchronized
    fun reservedSlots(): Int = reserved
}
