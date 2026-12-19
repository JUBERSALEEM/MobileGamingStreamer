package com.jubersaleem.mobilegamingstreamer.capture

/**
 * A short, bounded upload probe is evidence about the path to its test endpoint,
 * not about any RTMP ingest server or sustained delivery. This pure policy keeps
 * result classification, age/network-generation checks and the data ceiling
 * testable without Android.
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
        UNVALIDATED,
        NETWORK_CHANGED,
        TIMED_OUT,
        FAILED,
        SKIPPED,
        CANCELLED
    }

    data class Sample(
        val bytesUploaded: Int,
        val elapsedMs: Long,
        val responseCode: Int
    )

    /** Network handle and generation are transient and never shown or persisted. */
    data class Evidence(
        val state: State,
        val lowerSampleBps: Int? = null,
        val networkIdentity: Long? = null,
        val networkGeneration: Long? = null,
        val measuredAtElapsedMs: Long? = null,
        val metered: Boolean? = null,
        val networkTransport: String? = null,
        val bytesSent: Int = 0,
        val sampleCount: Int = 0
    ) {
        val measured: Boolean get() = state == State.MEASURED && lowerSampleBps != null
    }

    fun unknown(
        state: State = State.UNKNOWN,
        networkIdentity: Long? = null,
        networkGeneration: Long? = null,
        measuredAtElapsedMs: Long? = null,
        metered: Boolean? = null,
        networkTransport: String? = null,
        bytesSent: Int = 0,
        sampleCount: Int = 0
    ): Evidence = Evidence(
        state = state,
        networkIdentity = networkIdentity,
        networkGeneration = networkGeneration,
        measuredAtElapsedMs = measuredAtElapsedMs,
        metered = metered,
        networkTransport = networkTransport,
        bytesSent = bytesSent.coerceIn(0, MAX_TOTAL_BYTES),
        sampleCount = sampleCount.coerceIn(0, SAMPLE_COUNT)
    )

    /**
     * Accept only two complete, successful samples on the same validated default
     * network generation. The validated default route is required; Wi-Fi,
     * cellular/mobile data and other transports are eligible, including metered
     * connections. The lower rate prevents a faster burst from increasing AUTO's
     * startup budget. The selector still reserves 25% headroom for protocol overhead
     * and competing traffic.
     */
    fun measured(
        samples: List<Sample>,
        networkIdentity: Long?,
        networkGeneration: Long?,
        currentNetworkGeneration: Long?,
        validated: Boolean,
        sameNetwork: Boolean,
        metered: Boolean?,
        networkTransport: String?,
        nowElapsedMs: Long
    ): Evidence {
        val bytes = samples.sumOf { it.bytesUploaded.coerceAtLeast(0).toLong() }
            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        if (networkIdentity == null || networkGeneration == null) {
            return unknown(State.UNKNOWN, networkIdentity, networkGeneration, nowElapsedMs,
                metered, networkTransport, bytes, samples.size)
        }
        if (!sameNetwork || currentNetworkGeneration != networkGeneration) {
            return unknown(State.NETWORK_CHANGED, networkIdentity, networkGeneration, nowElapsedMs,
                metered, networkTransport, bytes, samples.size)
        }
        if (!validated) {
            return unknown(State.UNVALIDATED, networkIdentity, networkGeneration, nowElapsedMs,
                metered, networkTransport, bytes, samples.size)
        }
        if (bytes > MAX_TOTAL_BYTES) {
            return unknown(State.FAILED, networkIdentity, networkGeneration, nowElapsedMs,
                metered, networkTransport, bytes, samples.size)
        }
        if (samples.size != SAMPLE_COUNT) {
            val state = if (samples.any { it.elapsedMs > MAX_SAMPLE_ELAPSED_MS }) State.TIMED_OUT else State.UNKNOWN
            return unknown(state, networkIdentity, networkGeneration, nowElapsedMs,
                metered, networkTransport, bytes, samples.size)
        }
        if (samples.any { it.bytesUploaded != BYTES_PER_SAMPLE || it.elapsedMs <= 0L ||
                it.elapsedMs > MAX_SAMPLE_ELAPSED_MS || it.responseCode !in 200..299 }) {
            val state = if (samples.any { it.elapsedMs > MAX_SAMPLE_ELAPSED_MS }) State.TIMED_OUT else State.FAILED
            return unknown(state, networkIdentity, networkGeneration, nowElapsedMs,
                metered, networkTransport, bytes, samples.size)
        }
        val conservativeBps = samples.minOf { sample ->
            ((sample.bytesUploaded.toLong() * 8_000L) / sample.elapsedMs)
                .coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        }
        return Evidence(
            state = State.MEASURED,
            lowerSampleBps = conservativeBps,
            networkIdentity = networkIdentity,
            networkGeneration = networkGeneration,
            measuredAtElapsedMs = nowElapsedMs,
            metered = metered,
            networkTransport = networkTransport,
            bytesSent = bytes,
            sampleCount = samples.size
        )
    }

    /** No estimate reaches AUTO after a network switch, generation change, or stale/negative clock interval. */
    fun usableEstimateBps(
        evidence: Evidence?,
        activeNetworkIdentity: Long?,
        activeNetworkGeneration: Long?,
        nowElapsedMs: Long
    ): Int? {
        val value = evidence ?: return null
        if (!value.measured || activeNetworkIdentity == null || activeNetworkGeneration == null ||
            value.networkIdentity != activeNetworkIdentity || value.networkGeneration != activeNetworkGeneration) return null
        val measuredAt = value.measuredAtElapsedMs ?: return null
        val age = nowElapsedMs - measuredAt
        if (age < 0L || age > MAX_AGE_MS) return null
        return value.lowerSampleBps
    }

    fun describe(
        evidence: Evidence?,
        activeNetworkIdentity: Long?,
        activeNetworkGeneration: Long?,
        nowElapsedMs: Long,
        checking: Boolean = false,
        activeNetworkMetered: Boolean? = null,
        activeNetworkTransport: String? = null
    ): String {
        if (checking) {
            val transport = transportLabel(activeNetworkTransport)
            val metering = meteringLabel(activeNetworkMetered)
            return "Upload check: RUNNING on $transport ($metering) · up to 256 KiB of generated test bytes per check to Cloudflare. " +
                "A validated default network is required; Wi-Fi/mobile and other default transports are eligible, including metered connections. " +
                "Your carrier or network provider may count these bytes or charge for them."
        }
        val value = evidence
        val estimate = usableEstimateBps(value, activeNetworkIdentity, activeNetworkGeneration, nowElapsedMs)
        if (estimate != null && value != null) {
            val mbps = estimate / 1_000_000.0
            return "Short upload sample: about ${"%.1f".format(java.util.Locale.US, mbps)} Mbps to Cloudflare's test endpoint " +
                "on ${transportLabel(value.networkTransport)} (${meteringLabel(value.metered)}; 256 KiB per check, slower of two samples). " +
                "AUTO uses a 25% headroom budget; this is not destination-specific or sustained capacity, and receiver playback is not measured."
        }
        val reason = when (value?.state) {
            State.UNVALIDATED -> "Network is not validated (or is captive/disconnected); no upload capacity was accepted."
            State.NETWORK_CHANGED -> "Default network identity or generation changed during the check; result discarded."
            State.TIMED_OUT -> "Upload check timed out; capacity remains UNKNOWN."
            State.FAILED -> "Upload check did not complete successfully; capacity remains UNKNOWN."
            State.SKIPPED -> "Upload sample skipped; capacity remains UNKNOWN."
            State.CANCELLED -> "Upload check cancelled; capacity remains UNKNOWN."
            State.MEASURED -> "Upload estimate expired or the default network changed; capacity remains UNKNOWN."
            State.UNKNOWN, null -> "Upload capacity UNKNOWN; no usable upload measurement is available."
        }
        return "$reason A conservative 720p30 policy target may be used; it is not a measurement or guarantee."
    }

    private fun transportLabel(value: String?): String = when (value?.uppercase()) {
        "WIFI" -> "Wi-Fi"
        "CELLULAR" -> "mobile data"
        "ETHERNET" -> "Ethernet"
        "VPN" -> "VPN"
        "OTHER" -> "other transport"
        else -> "current network"
    }

    private fun meteringLabel(value: Boolean?): String = when (value) {
        true -> "metered"
        false -> "unmetered"
        null -> "metering status unknown"
    }
}
