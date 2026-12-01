package com.jubersaleem.mobilegamingstreamer.capture

/** Socket-byte progress only, not queue consumption or requested bitrate.
 * One instance per output; confined to the engine's recovery scheduler.
 * Counter resets and new transports establish a fresh baseline.
 */
internal class OutputProgressWatchdog(private val timeoutMs: Long = 30_000L) {
    private var generation = Long.MIN_VALUE
    private var bytes = 0L
    private var lastProgressMs = 0L

    fun stalled(currentGeneration: Long, bytesSent: Long, nowMs: Long): Boolean {
        if (generation != currentGeneration || bytesSent != bytes || nowMs < lastProgressMs) {
            generation = currentGeneration
            bytes = bytesSent
            lastProgressMs = nowMs
            return false
        }
        return nowMs - lastProgressMs >= timeoutMs
    }
}
