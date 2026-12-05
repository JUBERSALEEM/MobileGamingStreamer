package com.jubersaleem.mobilegamingstreamer.capture

/** Serializes a small state mutation with the transport owner's generation lock.
 * Callers must keep the mutation in-memory; no network or codec I/O under the lock. */
internal object TransportGenerationGuard {
    inline fun applyIfCurrent(lock: Any, expected: Long, current: () -> Long,
        blocked: () -> Boolean, mutate: () -> Unit): Boolean = synchronized(lock) {
        if (expected != current() || blocked()) false
        else { mutate(); true }
    }
}
