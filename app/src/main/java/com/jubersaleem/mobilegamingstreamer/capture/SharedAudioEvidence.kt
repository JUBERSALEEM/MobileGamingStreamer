package com.jubersaleem.mobilegamingstreamer.capture

/** Small service-owned fence for shared audio observations. It never owns or
 * starts an input. A replaced render owner or input cannot publish an in-flight
 * sample after invalidation. A sample is local progress, not PCM-to-AAC identity. */
internal class SharedAudioEvidence<T : Any>(private val socketClockMs: () -> Long = { android.os.SystemClock.elapsedRealtime() }) {
    private data class Binding<T>(val owner: Any, val input: T, val generation: Long, val boundAtSocketMs: Long)
    private var nextGeneration = 0L
    private var binding: Binding<T>? = null
    private var latest: AudioDeliveryHealth.Evidence? = null

    @Synchronized fun bind(owner: Any, input: T) {
        nextGeneration++
        binding = Binding(owner, input, nextGeneration, socketClockMs())
        latest = null
    }

    @Synchronized fun invalidate() {
        nextGeneration++
        binding = null
        latest = null
    }

    @Synchronized fun snapshot(): AudioDeliveryHealth.Evidence? = latest

    /** Capture sampling is outside the lock. The codec callback must only sample
     * its in-memory counter: running it under the short fence serializes that
     * sample with invalidation/reset, so an old owner cannot consume the new
     * generation's codec baseline. It must never perform native or socket I/O. */
    fun sample(owner: Any, now: Long, capture: (T) -> AudioCaptureProgress.State?,
        encoded: () -> AudioEncodedProgress.State): AudioDeliveryHealth.Evidence? {
        if (now < 0) return null
        val start = synchronized(this) { binding?.takeIf { it.owner === owner } } ?: return null
        val input = capture(start.input)
        return synchronized(this) {
            if (binding !== start) return@synchronized null
            // Out-of-order or duplicate samples must not replace newer evidence.
            if (latest?.let { now <= it.atElapsedMs } == true) return@synchronized null
            val codec = encoded()
            AudioDeliveryHealth.Evidence(now, input, codec, start.generation, start.boundAtSocketMs).also { latest = it }
        }
    }
}
