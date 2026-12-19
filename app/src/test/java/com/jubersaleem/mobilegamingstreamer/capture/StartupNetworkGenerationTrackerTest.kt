package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class StartupNetworkGenerationTrackerTest {
    @Test fun generationChangesForRouteAndRelevantCapabilityChangesButNotIdenticalSnapshots() {
        val tracker = StartupNetworkGenerationTracker()
        val first = tracker.observeSnapshot(41L, "validated|wifi|unmetered")
        assertEquals(1L, first)
        assertEquals(first, tracker.observeSnapshot(41L, "validated|wifi|unmetered"))
        assertEquals(first, tracker.onAvailable(41L))
        assertEquals(first, tracker.onCapabilitiesChanged(41L, "validated|wifi|unmetered"))

        val changedCapabilities = tracker.onCapabilitiesChanged(41L, "validated|wifi|metered")
        assertEquals(first + 1L, changedCapabilities)
        assertEquals(changedCapabilities, tracker.onCapabilitiesChanged(41L, "validated|wifi|metered"))

        val changedRoute = tracker.onAvailable(42L)
        assertEquals(changedCapabilities + 1L, changedRoute)
        val newCapabilities = tracker.onCapabilitiesChanged(42L, "validated|cellular|metered")
        assertEquals(changedRoute + 1L, newCapabilities)
    }

    @Test fun lossAndReturnOfSameNetworkGetsAFreshGeneration() {
        val tracker = StartupNetworkGenerationTracker()
        val first = tracker.observeSnapshot(7L, "validated|wifi")
        val lost = tracker.onLost(7L)
        assertEquals(first + 1L, lost)
        val returned = tracker.onAvailable(7L)
        assertEquals(lost + 1L, returned)
        val ready = tracker.onCapabilitiesChanged(7L, "validated|wifi")
        assertEquals(returned + 1L, ready)
        assertEquals(ready, tracker.currentGeneration())
    }

    @Test fun staleCallbacksCannotResurrectOrReplaceTheCurrentDefaultRoute() {
        val tracker = StartupNetworkGenerationTracker()
        tracker.observeSnapshot(1L, "wifi")
        val second = tracker.onAvailable(2L)
        assertEquals(second, tracker.onCapabilitiesChanged(1L, "stale-wifi"))
        assertEquals(second, tracker.onLost(1L))

        val ready = tracker.onCapabilitiesChanged(2L, "cellular")
        assertEquals(second + 1L, ready)
        val lost = tracker.onLost(2L)
        assertEquals(ready + 1L, lost)
        assertEquals(lost, tracker.onCapabilitiesChanged(2L, "late-cellular"))
        assertEquals(lost, tracker.currentGeneration())
    }

    @Test fun synchronousSnapshotIsAuthoritativeAndRejectsLaterStaleCallback() {
        val tracker = StartupNetworkGenerationTracker()
        tracker.onAvailable(8L)
        val reconciled = tracker.observeSnapshot(9L, "validated|ethernet")
        assertEquals(reconciled, tracker.onCapabilitiesChanged(8L, "stale-wifi"))
        assertEquals(reconciled, tracker.onCapabilitiesChanged(9L, "validated|ethernet"))

        val noRoute = tracker.observeSnapshot(null, "NO_DEFAULT_NETWORK")
        assertEquals(reconciled + 1L, noRoute)
        assertEquals(noRoute, tracker.onCapabilitiesChanged(9L, "late-ethernet"))
    }
}
