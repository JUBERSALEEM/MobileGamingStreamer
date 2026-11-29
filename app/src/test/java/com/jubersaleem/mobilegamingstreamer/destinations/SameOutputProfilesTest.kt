package com.jubersaleem.mobilegamingstreamer.destinations

import com.jubersaleem.mobilegamingstreamer.capture.DestinationRouting
import org.junit.Assert.*
import org.junit.Test

class SameOutputProfilesTest {
    @Test fun matchingCopiesWholeProfileAndKeepsUnselected() {
        val reference = DestinationProfile(quality = "1080p", fps = 30, videoBitrateKbps = 5000,
            scaling = ScalingMode.CROP, cropPanPercent = 20, audioBitrateKbps = 128)
        val other = DestinationProfile(orientation = OutputOrientation.PORTRAIT)
        val original = mapOf("youtube" to reference, "twitch" to other, "backup" to other)
        val next = SameOutputProfiles.matchSelected(listOf("youtube", "twitch"), original)
        assertEquals(reference, next["twitch"])
        assertEquals(other, next["backup"])
        assertEquals(other, original["twitch"])
        val routed = DestinationRouting.route(listOf("youtube", "twitch").map {
            DestinationRouting.Requested(it, it, next.getValue(it), true)
        })
        assertTrue(routed.isStartable)
        assertFalse(routed.usesIndependentPipelines)
        assertTrue(routed.bound.all { it.route == DestinationRouting.Route.SHARED_ENCODER })
    }

    @Test fun matchingManyDestinationsUsesSharedRouteNotTwoEncoderLimit() {
        val profiles = (1..8).associate { "d$it" to DestinationProfile() }
        val next = SameOutputProfiles.matchSelected(profiles.keys.toList(), profiles)
        val route = DestinationRouting.route(next.map { (id, profile) ->
            DestinationRouting.Requested(id, id, profile, true)
        })
        assertTrue(route.isStartable)
        assertEquals(8, route.bound.size)
        assertFalse(route.usesIndependentPipelines)
    }

    @Test fun rejectsSingleSelection() {
        try {
            SameOutputProfiles.matchSelected(listOf("one", "one"), mapOf("one" to DestinationProfile()))
            fail("Duplicate IDs are not two platforms")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun rejectsMissingProfile() {
        try {
            SameOutputProfiles.matchSelected(listOf("one", "missing"), mapOf("one" to DestinationProfile()))
            fail("Missing selected profile must not be invented")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun differingProfilesStillHaveIndependentLimit() {
        val route = DestinationRouting.route(listOf(
            DestinationRouting.Requested("one", "one", DestinationProfile(), true),
            DestinationRouting.Requested("two", "two", DestinationProfile(quality = "720p"), true),
            DestinationRouting.Requested("three", "three", DestinationProfile(quality = "1080p"), true)
        ))
        assertFalse(route.isStartable)
        assertNotNull(route.refusal)
    }
}
