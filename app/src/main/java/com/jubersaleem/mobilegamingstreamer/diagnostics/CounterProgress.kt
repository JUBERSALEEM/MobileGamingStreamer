package com.jubersaleem.mobilegamingstreamer.diagnostics

/** Sample a library sender counter, not enqueue or receiver playback. No timer/thread.
 * Reset/decreasing counters establish a new baseline; never emit negative or invented FPS.
 */
internal class CounterProgress {
    data class Sample(val fps: Double?, val lastProgressMs: Long?, val silentMs: Long?)
    private var session: Long? = null
    private var total: Long? = null
    private var at: Long? = null
    private var lastProgress: Long? = null
    fun sample(sessionId: Long, count: Long?, nowMs: Long): Sample {
        if (session != sessionId || count == null || count < 0 || total == null || count < total!! || nowMs <= (at ?: -1)) {
            session = sessionId; total = count?.takeIf { it >= 0 }; at = nowMs; lastProgress = null
            return Sample(null, null, null)
        }
        val delta = count - total!!
        val fps = delta * 1000.0 / (nowMs - at!!)
        if (delta > 0) lastProgress = nowMs
        total = count; at = nowMs
        return Sample(fps, lastProgress, lastProgress?.let { (nowMs - it).coerceAtLeast(0) })
    }
}
