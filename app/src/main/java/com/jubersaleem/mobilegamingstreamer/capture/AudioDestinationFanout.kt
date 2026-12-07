package com.jubersaleem.mobilegamingstreamer.capture

/** One AAC access unit must be offered to every selected, currently connected
 * destination, not merely once per video encoder group. No media is retained. */
internal object AudioDestinationFanout {
    inline fun <T> deliver(destinations: Iterable<T>, eligible: (T) -> Boolean,
        send: (T) -> Unit, failed: (T, Exception) -> Unit): Int {
        var failures = 0
        for (destination in destinations) {
            try {
                if (eligible(destination)) send(destination)
            } catch (error: Exception) {
                failures++
                try { failed(destination, error) } catch (_: Exception) { }
            }
        }
        return failures
    }
}
