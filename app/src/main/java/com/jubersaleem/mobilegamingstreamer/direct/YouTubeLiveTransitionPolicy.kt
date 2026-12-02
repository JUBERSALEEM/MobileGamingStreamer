package com.jubersaleem.mobilegamingstreamer.direct

/** Transitions are requests, never proof that the broadcast is LIVE. */
object YouTubeLiveTransitionPolicy {
    fun next(lifecycle: String?, monitorEnabled: Boolean, ingestActive: Boolean): String? {
        if (!ingestActive) return null
        return when (lifecycle) {
            "ready" -> if (monitorEnabled) YouTubeDirectApi.Transition.TESTING else YouTubeDirectApi.Transition.LIVE
            "testing" -> YouTubeDirectApi.Transition.LIVE
            else -> null // In-progress, terminal and unknown states must only be polled.
        }
    }
}
