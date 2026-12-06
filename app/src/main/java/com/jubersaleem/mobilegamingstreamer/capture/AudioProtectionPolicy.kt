package com.jubersaleem.mobilegamingstreamer.capture

/** A stalled input or AAC producer is an interruption, not evidence that video
 * caused it. Protect only optional preview and hold workload increases; never
 * lower stream quality based on audio alone. Unknown cannot clear a protection. */
internal class AudioProtectionPolicy {
    var limited = false; private set
    private var lastAt: Long? = null
    private var stallSince: Long? = null
    private var clearSince: Long? = null
    fun observe(now: Long, state: AudioEncodedProgress.State) {
        if (now < 0 || lastAt?.let { now <= it } == true) return
        if (lastAt?.let { now - it > 5000 } == true) { stallSince = null; clearSince = null }
        lastAt = now
        when (state) {
            AudioEncodedProgress.State.STALLED -> {
                clearSince = null
                if (stallSince == null) stallSince = now
                if (now - checkNotNull(stallSince) >= 6000) limited = true
            }
            AudioEncodedProgress.State.LOCAL_PROGRESS -> {
                stallSince = null
                if (limited) {
                    if (clearSince == null) clearSince = now
                    if (now - checkNotNull(clearSince) >= 30000) { limited = false; clearSince = null }
                }
            }
            else -> { stallSince = null; clearSince = null }
        }
    }
}
