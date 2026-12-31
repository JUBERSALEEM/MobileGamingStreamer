package com.jubersaleem.mobilegamingstreamer.capture

import java.util.ArrayDeque
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Bounded, shared retirement lifecycle for detached encoder generations.
 *
 * A retired generation owns: codec + input surface + drain worker + presenter
 * worker + GPU fences + EGL-dependent resources + cleanup completion/failure
 * state. Ownership transfers to this coordinator exactly once, before detachment.
 *
 * Bounds and ownership rules, enforced over one consistent lock:
 *  - Admission: `held + inFlight <= capacity`. `reserve()` is non-blocking; it
 *    returns null when the bound is reached or admission is closed.
 *  - Every retirement — normal (via a reservation), rollback, failed startup,
 *    terminal retirement, whole-pipeline release or shutdown — is submitted
 *    through this coordinator. Emergency retirements may be *deferred* (queued)
 *    when the bound is reached; they never spawn unlimited threads and never
 *    drop the obligation.
 *  - One slot is consumed by retirement-or-cancellation, exactly once, and is
 *    released only after cleanup has genuinely completed.
 *  - The render owner never waits on cleanup: the owner only reserves capacity
 *    up front or defers; joining the future is done by the render-owning caller
 *    at teardown (shutdown), never on the render loop.
 *
 * Safety gates and cleanup order, enforced inside the coordinator worker:
 *  1. DRAIN GATE — await the drain worker (join only; the drain may be blocked
 *     on codec/socket). The drain must be positively confirmed exited BEFORE any
 *     codec/surface/destination release may run.
 *  2. PRESENTER GATE — await the presenter worker (= its own EGL owner thread
 *     finishing and proving its cleanup). The presenter must positively confirm
 *     its completion before any codec/surface/destination release may run.
 *  3. ONLY IF both gates pass — call the caller's cleanup body, allowed to stop
 *     the codec and the input surface and to release the shared destination.
 *     Best-effort; recorded failures are surfaced, never silently ignored.
 *  4. Only then does the reservation's slot release and the outstanding
 *     bookkeeping drop.
 *
 * If either gate fails (or a worker cannot start), NO cleanup executes. The
 * generation is quarantined: the coordinator keeps a STRONG reference to the
 * complete obligation — drain thread, presenter and every resource the caller's
 * cleanup lambda captured — so the generation and its dependencies remain owned
 * until safe recovery is explicitly proven or the process terminates. The
 * future completes exceptionally preserving the original failure and the quarantine
 * is tracked for shutdown diagnostics. Quarantines are never released, dropped
 * or reported as success.
 *
 * Failures leave completion exceptional and the resources retained — it is
 * never reported as success.
 */
internal class RetirementCoordinator(
    private val capacity: Int = DEFAULT_CAPACITY,
    /** Injectable for deterministic tests; defaults to daemon threads. */
    private val workerFactory: (Runnable) -> Thread = { runnable ->
        Thread(runnable, "MGS-retire").apply { isDaemon = true }
    }
) {
    companion object {
        const val DEFAULT_CAPACITY = 4
    }

    /** A retirement that failed its safety gates — resources retained, completion unproven.
     *  The retained obligation is kept strongly: drain thread, presenter and every
     *  resource the caller's cleanup lambda captured. It is never released or dropped. */
    data class QuarantineRecord(
        val label: String,
        val generation: Long,
        val reason: Throwable,
        val retained: RetiredEncoder
    )

    /** Everything owned by a retired generation; ownership transfers ONLY via retire(). */
    data class RetiredEncoder(
        val label: String,
        val generation: Long,
        /** Drain worker belonging to this generation; awaited before any codec is touched. */
        val drainThread: Thread? = null,
        /** Records the drain's exceptional termination; must be non-null when the
         *  drain thread is exceptional. */
        val drainFailure: AtomicReference<Throwable>? = null,
        /**
         * EGL worker belonging to this generation. Its own thread finishes the
         * EGL/window/texture teardown; the coordinator only joins it. Awaiting the
         * presenter before releasing the codec/surface is the invariant.
         */
        val presenter: RetireablePresenter? = null,
        /** Stops/releases the codec and surface and releases any remaining resources. */
        val cleanup: (CleanupSteps) -> Unit
    )

    /** Bounded admission handle. Consumed exactly once by retire() or cancel(). */
    internal class Reservation internal constructor(private val coordinator: RetirementCoordinator) {
        private val state = AtomicInteger(STATE_HELD) // 0 = held, 1 = retired, 2 = cancelled
        @Volatile var future: CompletableFuture<Unit>? = null

        /** Idempotent; a cancelled reservation's slot is freed exactly once. */
        fun cancel(): Unit {
            if (state.compareAndSet(STATE_HELD, STATE_CANCELLED)) coordinator.releaseHeld()
        }

        /** Called by the coordinator exactly once; false when already consumed/cancelled. */
        internal fun consumeForRetirement(): Boolean = state.compareAndSet(STATE_HELD, STATE_RETIRED)

        internal fun isRetired(): Boolean = state.get() == STATE_RETIRED

        internal fun isCancelled(): Boolean = state.get() == STATE_CANCELLED

        private companion object {
            const val STATE_HELD = 0
            const val STATE_RETIRED = 1
            const val STATE_CANCELLED = 2
        }
    }


    /** One consistent lock for all admission/execution/bookkeeping state. */
    private val lock = Any()
    private var held = 0
    private var inFlight = 0
    private var closed = false
    private val pending = ArrayDeque<Pair<RetiredEncoder, CompletableFuture<Unit>>>()
    private val outstanding = mutableListOf<CompletableFuture<Unit>>()
    private val quarantined = mutableListOf<QuarantineRecord>()

    /** True when the next detachment could be admitted. */
    fun canAdmit(): Boolean = synchronized(lock) { !closed && held + inFlight < capacity }

    /** Number of admission slots currently occupied (held reservations + in-flight retirements). */
    fun reservedSlots(): Int = synchronized(lock) { held + inFlight }

    /** True once shutdown has begun; new admission is refused while old obligations remain. */
    fun isClosed(): Boolean = synchronized(lock) { closed }

    /** New admission is refused once shutdown begins; already-admitted reservations stay valid. */
    fun close() = synchronized(lock) { closed = true }

    /** Atomically reserve a retirement slot. Returns null when the bound is exhausted or closed. */
    fun reserve(): Reservation? = synchronized(lock) {
        if (closed) return null
        if (held + inFlight >= capacity) return null
        held++
        Reservation(this)
    }

    /** Releases a held slot; admits queued emergency retirements. */
    private fun releaseHeld() = synchronized(lock) {
        held = (held - 1).coerceAtLeast(0)
        admitPendingLocked()
    }

    /**
     * Hand over exactly one retired generation. Never blocks the caller.
     * The reservation's slot is held until cleanup genuinely completes.
     */
    fun retire(reservation: Reservation?, spec: RetiredEncoder): CompletableFuture<Unit> {
        if (reservation == null) return retireEmergency(spec)
        synchronized(reservation) {
            val existing = reservation.future
            if (existing != null) return existing
            if (!reservation.consumeForRetirement()) {
                // Reservation already cancelled or already retired without a visible future:
                // the slot has been released; hand the generation to the bounded emergency
                // path instead of double-consuming the slot.
                val fallbackFuture = retireEmergency(spec)
                reservation.future = fallbackFuture
                return fallbackFuture
            }
            return releaseConsumedReservation(reservation, spec)
        }
    }

    private fun releaseConsumedReservation(reservation: Reservation, spec: RetiredEncoder): CompletableFuture<Unit> {
        val future = CompletableFuture<Unit>()
        reservation.future = future
        synchronized(lock) {
            outstanding.add(future)
            held = (held - 1).coerceAtLeast(0)
            inFlight++
            submitLocked(spec, future)
        }
        return future
    }

    /**
     * Hand over a retired generation without a reservation (terminal retirement,
     * failed startup, whole-pipeline release, shutdown). Bounded like any other
     * path: one cleanup per occupied slot; when the bound is reached the obligation
     * is queued (never dropped) and admitted when a slot frees.
     */
    fun retireEmergency(spec: RetiredEncoder): CompletableFuture<Unit> {
        val future = CompletableFuture<Unit>()
        synchronized(lock) {
            outstanding.add(future)
            admitPendingLocked()
            if (held + inFlight < capacity) {
                inFlight++
                submitLocked(spec, future)
            } else {
                pending.addLast(spec to future)
            }
        }
        return future
    }

    /** Snapshot of futures currently being retired or deferred; shutdown awaits every one of them. */
    fun outstandingFutures(): List<CompletableFuture<Unit>> = synchronized(lock) { outstanding.toList() }

    /** How many emergency obligations are waiting for an admitted slot. */
    fun deferredCount(): Int = synchronized(lock) { pending.size }

    /** How many retirements failed their safety gates; shutdown must not destroy shared EGL while this is non-empty. */
    fun quarantineCount(): Int = synchronized(lock) { quarantined.size }

    /** Snapshot of the quarantined obligations; each record keeps the obligation (and
     *  every resource it owns) strongly retained. Shutdown diagnostics report these. */
    fun quarantined(): List<QuarantineRecord> = synchronized(lock) { quarantined.toList() }

    private fun admitPendingLocked() {
        while (pending.isNotEmpty() && held + inFlight < capacity) {
            val (spec, future) = pending.removeFirst()
            inFlight++
            submitLocked(spec, future)
        }
    }

    private fun submitLocked(spec: RetiredEncoder, future: CompletableFuture<Unit>) {
        fun finish(f: Throwable?) {
            // Bookkeeping happens before the future completes, so any caller that
            // observes completion also observes the released slot and pruned list.
            synchronized(lock) {
                inFlight = (inFlight - 1).coerceAtLeast(0)
                outstanding.remove(future)
                if (f != null) quarantined.add(QuarantineRecord(spec.label, spec.generation, f, spec))
                admitPendingLocked()
            }
            if (f == null) future.complete(Unit) else future.completeExceptionally(f)
        }
        val run = Runnable {
            var fault: Throwable? = null
            try {
                // SAFETY GATES — worker completion must be positively confirmed
                // before any codec/surface/destination release may run.
                if (spec.drainThread != null) {
                    awaitWorkerExit(spec.drainThread)
                    // Distinguish normal drain-thread completion from exceptional termination.
                    val drainError = spec.drainFailure?.get()
                    if (drainError != null) {
                        throw IllegalStateException("Drain worker terminated with ${drainError.javaClass.simpleName}: ${drainError.message}", drainError)
                    }
                }
                if (spec.presenter != null) spec.presenter.awaitCompletion()
            } catch (error: Throwable) {
                fault = error
            }
            if (fault == null) {
                // Gates passed: best-effort cleanup, never bypassing the gates.
                val steps = CleanupSteps()
                steps.attempt { spec.cleanup(steps) }
                try { steps.finish() } catch (error: Throwable) { fault = error }
            }
            finish(fault)
        }
        try {
            workerFactory(run).start()
        } catch (error: Throwable) {
            // Worker could not start at all: the obligation is still real and must be
            // reported as failed, never dropped or silently successful.
            finish(error)
        }
    }

}
