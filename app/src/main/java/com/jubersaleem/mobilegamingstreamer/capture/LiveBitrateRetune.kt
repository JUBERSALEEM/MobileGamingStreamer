package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile

/** Retune every independent output without touching a sibling's profile or
 * transport. Only codec acknowledgements are reported as applied. */
internal object LiveBitrateRetune {
    fun apply(profiles: Map<String, DestinationProfile>, requested: Int, retune: (String, Int) -> Boolean): Map<String, Int> {
        val applied = linkedMapOf<String, Int>()
        profiles.forEach { (id, profile) ->
            val target = BitratePolicy.clampBitrate(profile.quality, profile.fps, requested)
            val accepted = try { retune(id, target) } catch (_: Exception) { false }
            if (accepted) applied[id] = target
        }
        return applied
    }
}
