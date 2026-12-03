package com.jubersaleem.mobilegamingstreamer.capture

/** Synchronous bounded enqueue fanout only. No socket I/O or retained codec buffers.
 * A destination's enqueue/observer failure cannot kill the shared codec drain.
 * Returns failure count even when a failure observer itself throws.
 */
internal object DestinationDeliveryIsolation {
    inline fun <T> deliver(items: Iterable<T>, send: (T) -> Unit, failed: (T, RuntimeException) -> Unit): Int {
        var failures = 0
        for (item in items) {
            try { send(item) }
            catch (error: RuntimeException) {
                failures++
                try { failed(item, error) } catch (_: RuntimeException) { /* caller observes count */ }
            }
        }
        return failures
    }
}
