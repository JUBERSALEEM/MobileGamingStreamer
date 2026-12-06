package com.jubersaleem.mobilegamingstreamer.capture

import java.util.ArrayDeque
import java.util.concurrent.CompletableFuture

/** Commands are executed only by the GL owner. Closing atomically rejects queued
 * and future work; a command already taken must also check owner/session liveness. */
internal class CaptureOwnerQueue {
    private data class Work(val action: () -> Boolean, val result: CompletableFuture<Boolean>)
    private val pending = ArrayDeque<Work>()
    private var closed = false
    @Synchronized fun submit(action: () -> Boolean): CompletableFuture<Boolean> {
        val result = CompletableFuture<Boolean>()
        if (closed) result.complete(false) else pending.addLast(Work(action, result))
        return result
    }
    fun runPending() {
        while (true) {
            val work = synchronized(this) { if (closed || pending.isEmpty()) null else pending.removeFirst() } ?: return
            try { work.result.complete(work.action()) }
            catch (error: Throwable) { work.result.completeExceptionally(error) }
        }
    }
    @Synchronized fun close() {
        closed = true
        while (pending.isNotEmpty()) pending.removeFirst().result.complete(false)
    }
}
