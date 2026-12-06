package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules

/** Optional, ordered, consent-fenced diagnostics handoff. No endpoints or
 * identifiers. Never drives encoder configuration or adaptation. An absent,
 * malformed or incomplete handoff is unknown, not a default profile. */
object RequestedMediaEvidence {
    data class Entry(val width: Int, val height: Int, val fps: Int, val explicitBitrateKbps: Int?)
    fun encode(profiles: List<DestinationProfile>): IntArray? {
        if (profiles.isEmpty() || profiles.size > 3 || profiles.any { DestinationProfileRules.validate(it) != null || it.fps !in listOf(30, 60) }) return null
        return profiles.flatMap { profile ->
            val (w, h) = profile.dimensions()
            listOf(w, h, profile.fps, profile.videoBitrateKbps)
        }.toIntArray()
    }
    fun decode(raw: IntArray?, expected: Int): List<Entry>? {
        if (expected !in 1..3 || raw == null || raw.size != expected * 4) return null
        val values = raw.toList().chunked(4)
        if (values.any { (w, h, fps, bitrate) -> w !in 1..8192 || h !in 1..8192 || fps !in listOf(30, 60) || bitrate !in 0..100_000 }) return null
        return values.map { (w, h, fps, bitrate) -> Entry(w, h, fps, bitrate.takeIf { it > 0 }) }
    }
}
