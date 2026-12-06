package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile

/** The profile confirmed before Android's projection picker must be the one
 * handed to the service. A refreshed codec probe or edited destination may
 * otherwise silently change resolution, FPS, bitrate, scene or routing. */
internal object StartupProfileFence {
    fun matches(reviewed: Map<String, DestinationProfile>?, selected: Map<String, DestinationProfile>): Boolean =
        !reviewed.isNullOrEmpty() && reviewed == selected

    fun matchesBoth(reviewedRequests: Map<String, DestinationProfile>?, reviewedSelections: Map<String, DestinationProfile>?,
        requests: Map<String, DestinationProfile>, selections: Map<String, DestinationProfile>): Boolean =
        matches(reviewedRequests, requests) && matches(reviewedSelections, selections)
}

/** Session-wide media settings confirmed with the per-output profiles. */
internal data class StartupSessionSettings(
    val audioMode: String,
    val iframeSeconds: Int,
    val visualMode: String,
    val visualCustom: String,
    val streamingMode: String = "AUTO"
)
