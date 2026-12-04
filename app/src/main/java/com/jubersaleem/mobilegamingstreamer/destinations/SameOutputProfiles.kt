package com.jubersaleem.mobilegamingstreamer.destinations

/** Explicit user action, not an implicit rewrite of independently saved profiles. */
object SameOutputProfiles {
    fun matchSelected(
        selectedIds: List<String>,
        profiles: Map<String, DestinationProfile>
    ): Map<String, DestinationProfile> {
        val ids = selectedIds.distinct()
        require(ids.size >= 2) { "Select at least two destinations first." }
        val reference = requireNotNull(profiles[ids.first()]) { "The first selected destination has no saved output profile." }
        require(DestinationProfileRules.validate(reference) == null) { "Fix the first selected destination's output profile first." }
        require(ids.all { profiles.containsKey(it) }) { "A selected destination no longer has an output profile." }
        return profiles.toMutableMap().apply { ids.forEach { put(it, reference) } }
    }
}
