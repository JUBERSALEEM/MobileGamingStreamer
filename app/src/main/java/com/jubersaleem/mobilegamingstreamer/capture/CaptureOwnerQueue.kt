package com.jubersaleem.mobilegamingstreamer.capture

import java.util.ArrayDeque
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger

/** Commands are executed only by the GL owner. Closing atomically rejects queued
 * and future work; a command already taken must also check owner/session liveness. */
internal class CaptureOwnerQueue {
    /** Cancellation succeeds only before the owner starts using the command's resources. */
    private class OwnerFuture : CompletableFuture<Boolean>() {
        private val state = AtomicInteger(0) // queued, running, finished/cancelled
        fun start(): Boolean = state.compareAndSet(0, 1)
        fun finished() { state.set(2) }
        override fun cancel(mayInterruptIfRunning: Boolean): Boolean {
            if (!state.compareAndSet(0, 2)) return false
            return super.cancel(false)
        }
    }
    private data class Work(val action: () -> Boolean, val result: OwnerFuture)
    private val pending = ArrayDeque<Work>()
    private var closed = false
    @Synchronized fun submit(action: () -> Boolean): CompletableFuture<Boolean> {
        val result = OwnerFuture()
        if (closed) result.complete(false) else pending.addLast(Work(action, result))
        return result
    }
    /** The condition and action run together on the capture owner. The caller
     * must also serialize changes to the tested identity on that owner. */
    fun submitIfCurrent(isCurrent: () -> Boolean, action: () -> Unit): CompletableFuture<Boolean> =
        submit { if (!isCurrent()) false else { action(); true } }
    fun runPending() {
        while (true) {
            val work = synchronized(this) { if (closed || pending.isEmpty()) null else pending.removeFirst() } ?: return
            if (!work.result.start()) continue
            try { work.result.complete(work.action()) }
            catch (error: Throwable) { work.result.completeExceptionally(error) }
            finally { work.result.finished() }
        }
    }
    @Synchronized fun close() {
        closed = true
        while (pending.isNotEmpty()) pending.removeFirst().result.complete(false)
    }
}

/** Do not release resources after a timeout if the render owner already started.
 * Queued commands are cancelled; running commands must acknowledge completion.
 * Interrupts are restored after completion rather than turning a live command
 * into a false failure while it still uses codec/EGL resources. */
internal fun awaitOwnerCommand(future: CompletableFuture<Boolean>, timeoutMs: Long): Boolean {
    var interrupted = false
    try {
        try { return future.get(timeoutMs, TimeUnit.MILLISECONDS) == true }
        catch (_: InterruptedException) { interrupted = true }
        catch (_: TimeoutException) { }
        catch (_: Exception) { return false }
        if (future.cancel(false)) return false
        while (true) {
            try { return future.get() == true }
            catch (_: InterruptedException) { interrupted = true }
            catch (_: Exception) { return false }
        }
    } finally {
        if (interrupted) Thread.currentThread().interrupt()
    }
}
