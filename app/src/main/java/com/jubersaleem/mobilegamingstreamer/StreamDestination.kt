package com.jubersaleem.mobilegamingstreamer

/**
 * Streaming destination selection: the single source of truth shared
 * by the Stream page (select + configure) and Settings (YouTube
 * account management). Persisted across restarts; the chat
 * authorization behind the YouTube card lives separately in the chat
 * stack, so unlinking chat never erases the manual RTMP setup.
 *
 * YOUTUBE is selectable as an *intended* destination, but GO LIVE
 * stays blocked while it is selected: in-app YouTube broadcast
 * creation/selection is not implemented (see docs/INTEGRATIONS.md),
 * and the UI says so instead of faking a start.
 *
 * Pure Kotlin with no Android dependencies.
 */
enum class StreamDestination {
    NONE,
    YOUTUBE,
    MANUAL_RTMP
}

/** Manual RTMP configuration state (key presence only — never the key). */
enum class ManualRtmpStatus {
    CONFIGURED,
    MISSING_SERVER,
    INVALID_SERVER,
    MISSING_KEY
}

object StreamDestinationPolicy {
    const val PREFS_NAME = "mgs_preferences"
    const val KEY_SELECTED = "stream_destination"
    const val KEY_SAVED_SERVER = "rtmp_server"

    /** Validate manual fields (pure; mirrors the GO LIVE gate). */
    fun manualStatus(server: String, hasKey: Boolean): ManualRtmpStatus {
        if (server.isBlank()) return ManualRtmpStatus.MISSING_SERVER
        if (!StreamUrlValidator.isValidRtmpServerUrl(server.trim())) {
            return ManualRtmpStatus.INVALID_SERVER
        }
        if (!hasKey) return ManualRtmpStatus.MISSING_KEY
        return ManualRtmpStatus.CONFIGURED
    }

    /**
     * First-run selection: keep existing users on their working manual
     * setup, otherwise force an explicit choice (never a silent one).
     */
    fun defaultSelection(manualConfigured: Boolean): StreamDestination {
        return if (manualConfigured) StreamDestination.MANUAL_RTMP else StreamDestination.NONE
    }

    /** Parse a persisted selection (unknown/corrupt → null → caller defaults). */
    fun parseSelection(raw: String?): StreamDestination? {
        return try {
            if (raw.isNullOrBlank()) null
            else StreamDestination.valueOf(raw)
        } catch (_: Exception) {
            null
        }
    }

    /** Selected-destination line for the Stream page header. */
    fun describeSelection(
        selection: StreamDestination,
        manual: ManualRtmpStatus,
        youTubeConnected: Boolean
    ): String {
        return when (selection) {
            StreamDestination.NONE -> "No destination selected"
            StreamDestination.YOUTUBE -> if (youTubeConnected) {
                "YouTube — Connected (chat only; streaming not available)"
            } else {
                "YouTube — Not connected"
            }
            StreamDestination.MANUAL_RTMP -> if (manual == ManualRtmpStatus.CONFIGURED) {
                "Manual RTMP — Configured"
            } else {
                "Manual RTMP — Needs setup"
            }
        }
    }

    /**
     * GO LIVE gate: null = allowed, otherwise the exact message to
     * show. YouTube is always blocked (chat link only — no broadcast
     * support, so linkage never unblocks a start); manual needs
     * valid fields. Errors never change the selection.
     */
    fun goLiveBlockReason(
        selection: StreamDestination,
        manual: ManualRtmpStatus
    ): String? {
        return when (selection) {
            StreamDestination.NONE ->
                "Select a streaming destination first."
            StreamDestination.YOUTUBE ->
                "YouTube broadcast streaming isn't available in the app yet — " +
                    "switch to Manual RTMP and use your YouTube Studio stream key."
            StreamDestination.MANUAL_RTMP -> when (manual) {
                ManualRtmpStatus.CONFIGURED -> null
                ManualRtmpStatus.MISSING_SERVER -> "Enter your RTMP server URL before going live."
                ManualRtmpStatus.INVALID_SERVER ->
                    "Enter a valid RTMP server URL, such as rtmp://server.example/live"
                ManualRtmpStatus.MISSING_KEY -> "Enter your stream key before going live."
            }
        }
    }
}

/** Persisted selection store (prefs-backed in the activity). */
interface DestinationPrefs {
    fun selected(): String?
    fun setSelected(value: String)
    fun savedServer(): String?
    fun setSavedServer(value: String)
}

/** In-memory prefs (tests + previews). */
class MapDestinationPrefs : DestinationPrefs {
    private var selection: String? = null
    private var server: String? = null

    override fun selected(): String? = selection
    override fun setSelected(value: String) {
        selection = value
    }

    override fun savedServer(): String? = server
    override fun setSavedServer(value: String) {
        server = value
    }
}
