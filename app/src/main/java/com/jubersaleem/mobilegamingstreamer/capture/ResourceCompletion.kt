package com.jubersaleem.mobilegamingstreamer.capture

import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

/** A resource operation's completion, not merely acceptance of a stop request.
 * Exactly one caller executes/submits cleanup. Repeated callers observe the same
 * completion (including failure). No new threads, retries, or timeouts live here.
 */
internal class ResourceCompletion {
    private val claimed = AtomicBoolean()
    private val result = CompletableFuture<Unit>()

    fun runOnce(action: () -> Unit): CompletableFuture<Unit> {
        if (claimed.compareAndSet(false, true)) perform(action)
        return result
    }

    fun submitOnce(executor: Executor, action: () -> Unit): CompletableFuture<Unit> {
        if (claimed.compareAndSet(false, true)) {
            try { executor.execute { perform(action) } }
            catch (error: Throwable) { result.completeExceptionally(error) }
        }
        return result
    }

    private fun perform(action: () -> Unit) {
        try { action(); result.complete(Unit) }
        catch (error: Throwable) { result.completeExceptionally(error) }
    }
}

/** Native resources must not be destroyed after a timed join while their owner
 * is still using them. Only use from a teardown worker, never the UI thread.
 * A hung driver leaves completion pending; it is NOT converted into success.
 */
internal fun awaitWorkerExit(worker: Thread?) {
    check(worker !== Thread.currentThread()) { "worker cannot join itself" }
    var interrupted = false
    while (worker?.isAlive == true) {
        try { worker.join() }
        catch (_: InterruptedException) { interrupted = true }
    }
    if (interrupted) Thread.currentThread().interrupt()
}

/** Return an acquired codec/image lease once, even if its consumer fails.
 * Preserve the original fault and attach a release fault rather than masking it.
 */
internal inline fun <T> withFrameLease(release: () -> Unit, consume: () -> T): T {
    var fault: Throwable? = null
    try { return consume() }
    catch (error: Throwable) { fault = error; throw error }
    finally {
        try { release() }
        catch (error: Throwable) {
            val original = fault
            if (original == null) throw error
            if (original !== error) original.addSuppressed(error)
        }
    }
}

/** Attempt every teardown step; never report clean completion after a fault. */
internal class CleanupSteps {
    private var failure: Throwable? = null
    fun attempt(action: () -> Unit) {
        try { action() }
        catch (error: Throwable) {
            val previous = failure
            if (previous == null) failure = error
            else if (previous !== error) previous.addSuppressed(error)
        }
    }
    fun finish() { failure?.let { throw it } }
}

/** Keep the capture owner occupied until the old engine acknowledges cleanup.
 * Exceptional completion deliberately retains the ticket: resource state is uncertain.
 */
internal fun CaptureOwnerGate.releaseAfter(ticket: Long, completion: CompletableFuture<Unit>): CompletableFuture<Unit> =
    completion.thenApply { release(ticket); Unit }

/** Serializes a complete producer/codec ownership transfer with retirement.
 * This lock is deliberately separate from the per-frame codec lock: the old
 * drain must be able to finish while a replacement waits for it. */
internal class CodecRetirementBarrier {
    private val lock = Any()
    fun <T> withReplacement(action: () -> T): T = synchronized(lock, action)
    fun <T> withRetirement(action: () -> T): T = synchronized(lock, action)
}
