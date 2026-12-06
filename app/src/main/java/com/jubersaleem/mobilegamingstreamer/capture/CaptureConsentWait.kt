package com.jubersaleem.mobilegamingstreamer.capture

import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicBoolean

/** Hold an unused consent result until the old native owner completes cleanup.
 * Completion, timeout and caller invalidation must never invoke more than one
 * continuation. `alive` and the callbacks are evaluated by the caller's owner
 * dispatcher; it fences session, request and cleanup identities. */
internal object CaptureConsentWait {
    fun <T> await(
        cleanup: CompletableFuture<T>, timeoutMs: Long,
        dispatch: (() -> Unit) -> Unit,
        schedule: (Long, () -> Unit) -> Unit,
        alive: () -> Boolean,
        successful: (T?) -> Boolean,
        ready: () -> Unit, failed: () -> Unit, timedOut: () -> Unit
    ) {
        val completed = AtomicBoolean(false)
        cleanup.whenComplete { value, error ->
            dispatch {
                if (alive() && completed.compareAndSet(false, true)) {
                    if (error == null && successful(value)) ready() else failed()
                }
            }
        }
        schedule(timeoutMs) {
            if (!cleanup.isDone && alive() && completed.compareAndSet(false, true)) timedOut()
        }
    }
}
