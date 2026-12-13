package com.jubersaleem.mobilegamingstreamer.capture

/** Serializes small in-memory publications with encoder generation changes.
 * Callers own [lock] and must not wait for a codec, network, or callback here. */
internal object EncoderGenerationFence {
    inline fun applyIfCurrent(lock: Any, expected: Long, current: () -> Long,
        valid: () -> Boolean = { true }, publish: () -> Unit): Boolean = synchronized(lock) {
        if (expected != current() || !valid()) false else { publish(); true }
    }
}
