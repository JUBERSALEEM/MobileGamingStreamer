package com.jubersaleem.mobilegamingstreamer.destinations

/** Explicit general Video Quality edit; per-destination editors remain independent. */
internal object SelectedVideoSettings {
    fun apply(
        profiles: Map<String, DestinationProfile>, ids: Set<String>,
        quality: String? = null, fps: Int? = null
    ): Map<String, DestinationProfile> {
        require(quality == null || quality in DestinationProfileRules.QUALITIES)
        require(fps == null || fps == 30 || fps == 60)
        return profiles.mapValues { (id, profile) ->
            if (id !in ids) profile else profile.copy(
                quality = quality ?: profile.quality,
                fps = fps ?: profile.fps,
                // Old manual bitrate may be invalid for the newly requested profile.
                videoBitrateKbps = if ((quality != null && quality != profile.quality) ||
                    (fps != null && fps != profile.fps)) 0 else profile.videoBitrateKbps
            )
        }
    }
}
