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
    fun describe(state: State): String {
        val report = when (state) {
            State.UNKNOWN -> "Default network status unknown or unavailable"
            State.INTERNET_UNVALIDATED -> "Android reports internet capability, not validated"
            State.VALIDATED -> "Android reports a validated default network"
            State.CAPTIVE_PORTAL -> "Android reports a captive portal on the default network"
            State.NO_INTERNET_CAPABILITY -> "Android reports no internet capability on the default network"
        }
        return "$report at the last review refresh. This is not a destination connection test. " +
            "A short upload sample, when available, is not destination-specific or sustained; receiver playback is not measured. " +
            "Network state can change before publication."
    }
}
