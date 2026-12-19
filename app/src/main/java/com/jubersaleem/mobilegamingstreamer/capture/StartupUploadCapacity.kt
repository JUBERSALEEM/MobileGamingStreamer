package com.jubersaleem.mobilegamingstreamer.capture

/**
 * A short, bounded upload probe is evidence about the path to its test endpoint,
 * not about any RTMP ingest server or sustained delivery.  This pure policy keeps
 * result classification, age checks and the data ceiling testable without Android.
 */
internal object StartupUploadCapacityPolicy {
    const val SAMPLE_COUNT = 2
    const val BYTES_PER_SAMPLE = 128 * 1024
    const val MAX_TOTAL_BYTES = SAMPLE_COUNT * BYTES_PER_SAMPLE
    const val MAX_SAMPLE_ELAPSED_MS = 3_000L
    const val MAX_AGE_MS = 30_000L

    enum class State {
        MEASURED,
        UNKNOWN,
        SKIPPED_METERED,
        UNVALIDATED,
        NETWORK_CHANGED,
        TIMED_OUT,
        FAILED
    }

    data class Sample(
        val bytesUploaded: Int,
        val elapsedMs: Long,
        val responseCode: Int
    )

    /** Network handle is transient and is never persisted or included in user-facing text. */
    data class Evidence(
        val state: State,
        val lowerSampleBps: Int? = null,
        val networkIdentity: Long? = null,
        val measuredAtElapsedMs: Long? = null,
        val bytesSent: Int = 0,
        val sampleCount: Int = 0
    ) {
        val measured: Boolean get() = state == State.MEASURED && lowerSampleBps != null
    }

    fun unknown(state: State = State.UNKNOWN, networkIdentity: Long? = null,
        measuredAtElapsedMs: Long? = null, bytesSent: Int = 0, sampleCount: Int = 0): Evidence =
        Evidence(state, networkIdentity = networkIdentity, measuredAtElapsedMs = measuredAtElapsedMs,
            bytesSent = bytesSent.coerceIn(0, MAX_TOTAL_BYTES), sampleCount = sampleCount.coerceIn(0, SAMPLE_COUNT))

    /**
     * Accept only two complete, successful samples on the same validated,
     * unmetered default network. The lower rate is used so short-term variability
     * cannot increase the startup budget. The selector separately reserves 25%
     * for RTMP/TLS overhead and competing traffic.
     */
    fun measured(samples: List<Sample>, networkIdentity: Long?, validated: Boolean,
        unmetered: Boolean, sameNetwork: Boolean, nowElapsedMs: Long): Evidence {
        if (networkIdentity == null) return unknown(State.UNKNOWN, measuredAtElapsedMs = nowElapsedMs)
        if (!unmetered) return unknown(State.SKIPPED_METERED, networkIdentity, nowElapsedMs)
        if (!validated) return unknown(State.UNVALIDATED, networkIdentity, nowElapsedMs)
        if (!sameNetwork) return unknown(State.NETWORK_CHANGED, networkIdentity, nowElapsedMs)

        val bytes = samples.sumOf { it.bytesUploaded.coerceAtLeast(0) }
        if (bytes > MAX_TOTAL_BYTES) return unknown(State.FAILED, networkIdentity, nowElapsedMs, bytes)
        if (samples.size != SAMPLE_COUNT) {
            val state = if (samples.any { it.elapsedMs > MAX_SAMPLE_ELAPSED_MS }) State.TIMED_OUT else State.UNKNOWN
            return unknown(state, networkIdentity, nowElapsedMs, bytes, samples.size)
        }
        if (samples.any { it.bytesUploaded != BYTES_PER_SAMPLE || it.elapsedMs <= 0L ||
                it.elapsedMs > MAX_SAMPLE_ELAPSED_MS || it.responseCode !in 200..299 }) {
            val state = if (samples.any { it.elapsedMs > MAX_SAMPLE_ELAPSED_MS }) State.TIMED_OUT else State.FAILED
            return unknown(state, networkIdentity, nowElapsedMs, bytes, samples.size)
        }
        val conservativeBps = samples.minOf { sample ->
            ((sample.bytesUploaded.toLong() * 8_000L) / sample.elapsedMs)
                .coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        }
        return Evidence(State.MEASURED, conservativeBps, networkIdentity, nowElapsedMs,
            bytesSent = bytes, sampleCount = samples.size)
    }

    /** No estimate reaches AUTO after a network switch or a stale/negative clock interval. */
    fun usableEstimateBps(evidence: Evidence?, activeNetworkIdentity: Long?, nowElapsedMs: Long): Int? {
        val value = evidence ?: return null
        if (!value.measured || activeNetworkIdentity == null || value.networkIdentity != activeNetworkIdentity) return null
        val measuredAt = value.measuredAtElapsedMs ?: return null
        val age = nowElapsedMs - measuredAt
        if (age < 0L || age > MAX_AGE_MS) return null
        return value.lowerSampleBps
    }

    fun describe(evidence: Evidence?, activeNetworkIdentity: Long?, nowElapsedMs: Long,
        checking: Boolean = false, activeNetworkMetered: Boolean = false): String {
        if (checking) return "Upload check: RUNNING · up to 256 KiB of non-content test bytes on unmetered networks only."
        val value = evidence
        if (value?.measured == true && activeNetworkMetered)
            return "Default network is now metered; the prior upload estimate is not used. Capacity remains UNKNOWN. " +
                "A conservative 720p30 policy target may be used; it is not a measurement or guarantee."
        val estimate = usableEstimateBps(value, activeNetworkIdentity, nowElapsedMs)
        if (estimate != null && value != null) {
            val mbps = estimate / 1_000_000.0
            return "Short upload sample: about ${"%.1f".format(java.util.Locale.US, mbps)} Mbps to Cloudflare's test endpoint " +
                "(slower of two samples; 256 KiB total). AUTO uses a 25% headroom budget; this is not " +
                "destination-specific or sustained capacity, and receiver playback is not measured."
        }
        val reason = when (value?.state) {
            State.SKIPPED_METERED -> "Skipped on a metered network; no test bytes were sent."
            State.UNVALIDATED -> "Network is not validated; upload capacity remains UNKNOWN."
            State.NETWORK_CHANGED -> "Default network changed during the check; result discarded."
            State.TIMED_OUT -> "Upload check timed out; capacity remains UNKNOWN."
            State.FAILED -> "Upload check did not complete successfully; capacity remains UNKNOWN."
            State.MEASURED -> "Upload estimate expired or the default network changed; capacity remains UNKNOWN."
            State.UNKNOWN, null -> "Upload capacity UNKNOWN; no usable upload measurement is available."
        }
        return "$reason A conservative 720p30 policy target may be used; it is not a measurement or guarantee."
    }
}
