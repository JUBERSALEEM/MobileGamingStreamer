package com.jubersaleem.mobilegamingstreamer.capture

/** A point-in-time Android default-network report, not a probe of any ingest
 * endpoint or a measurement of sustained bandwidth. UNKNOWN includes races,
 * missing permissions, blocked access and missing platform capabilities. */
internal object StartupNetworkEvidence {
    enum class State { UNKNOWN, INTERNET_UNVALIDATED, VALIDATED, CAPTIVE_PORTAL, NO_INTERNET_CAPABILITY }

    fun classify(available: Boolean, internet: Boolean = false, validated: Boolean = false,
        captive: Boolean = false): State = when {
        !available -> State.UNKNOWN
        validated && (captive || !internet) -> State.UNKNOWN // contradictory platform facts
        captive -> State.CAPTIVE_PORTAL
        !internet -> State.NO_INTERNET_CAPABILITY
        validated -> State.VALIDATED
        else -> State.INTERNET_UNVALIDATED
    }

    fun describe(state: State, transport: String = "unknown", metered: Boolean? = null): String {
        val report = when (state) {
            State.UNKNOWN -> "Default network status unknown or unavailable"
            State.INTERNET_UNVALIDATED -> "Android reports internet capability, not validated"
            State.VALIDATED -> "Android reports a validated default network"
            State.CAPTIVE_PORTAL -> "Android reports a captive portal on the default network"
            State.NO_INTERNET_CAPABILITY -> "Android reports no internet capability on the default network"
        }
        val transportLabel = when (transport.uppercase()) {
            "WIFI" -> "Wi-Fi"
            "CELLULAR" -> "mobile data"
            "ETHERNET" -> "Ethernet"
            "VPN" -> "VPN"
            "OTHER" -> "other transport"
            else -> "transport unknown"
        }
        val meteringLabel = when (metered) {
            true -> "metered"
            false -> "unmetered"
            null -> "metering status unknown"
        }
        return "$report ($transportLabel, $meteringLabel) at the last review refresh. " +
            "This is not a destination connection test. A short upload sample, when available, " +
            "is not destination-specific or sustained; receiver playback is not measured. " +
            "Network state can change before publication."
    }
}

/**
 * Process-local generation fence for Android's default network. Network handles
 * identify a route, while this generation also changes when the route's relevant
 * capabilities change or it is lost and later returns. No network identifier is
 * persisted or shown to the user.
 */
internal class StartupNetworkGenerationTracker {
    private var activeIdentity: Long? = null
    private var capabilityIdentityExpected: Long? = null
    private var capabilityFingerprint: String = NO_DEFAULT_NETWORK
    private var generation: Long = 0L

    /** Reconcile a synchronous activeNetwork read with asynchronous callback events. */
    @Synchronized
    fun observeSnapshot(identity: Long?, fingerprint: String): Long {
        capabilityIdentityExpected = identity
        update(identity, if (identity == null) NO_DEFAULT_NETWORK else fingerprint)
        return generation
    }

    @Synchronized
    fun onAvailable(identity: Long): Long {
        capabilityIdentityExpected = identity
        if (activeIdentity != identity) update(identity, CAPABILITIES_PENDING)
        return generation
    }

    @Synchronized
    fun onCapabilitiesChanged(identity: Long, fingerprint: String): Long {
        // Only accept a capability callback after this network was reported
        // available or a synchronous activeNetwork read made it authoritative.
        // This prevents a late callback from resurrecting a route after onLost.
        if (capabilityIdentityExpected != identity) return generation
        if (activeIdentity != null && activeIdentity != identity) return generation
        update(identity, fingerprint)
        return generation
    }

    @Synchronized
    fun onLost(identity: Long): Long {
        if (activeIdentity == identity) {
            update(null, NO_DEFAULT_NETWORK)
            capabilityIdentityExpected = null
        }
        return generation
    }

    @Synchronized
    fun currentGeneration(): Long = generation

    private fun update(identity: Long?, fingerprint: String) {
        if (activeIdentity == identity && capabilityFingerprint == fingerprint) return
        generation = if (generation == Long.MAX_VALUE) 1L else generation + 1L
        activeIdentity = identity
        capabilityFingerprint = fingerprint
    }

    private companion object {
        const val NO_DEFAULT_NETWORK = "NO_DEFAULT_NETWORK"
        const val CAPABILITIES_PENDING = "CAPABILITIES_PENDING"
    }
}
