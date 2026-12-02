package com.jubersaleem.mobilegamingstreamer.sceneengine

/** Serializes ownership check AND registry mutation. Checking an AtomicLong then
 * publishing outside its lock lets an old frame overwrite a newer session's state.
 * Actions must be bounded in-memory updates, never joins, callbacks or native IO.
 */
internal class CaptureEpoch {
    private var sequence = 0L
    private var active = 0L
    @Synchronized fun begin(reset: () -> Unit): Long {
        active = ++sequence
        reset()
        return active
    }
    @Synchronized fun publish(token: Long, update: () -> Unit): Boolean {
        if (token == 0L || token != active) return false
        update()
        return true
    }
    @Synchronized fun end(token: Long, clear: () -> Unit): Boolean {
        if (token == 0L || token != active) return false
        active = 0L
        clear()
        return true
    }
}
