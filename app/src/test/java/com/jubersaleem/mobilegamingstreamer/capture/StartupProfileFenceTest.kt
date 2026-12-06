package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupProfileFenceTest {
    private val profile = DestinationProfile(quality = "1080p", fps = 60, videoBitrateKbps = 6000, sceneId = "scene")
    @Test fun exactReviewedProfilesAreRequiredAtHandoff() {
        val reviewed = mapOf("a" to profile, "b" to profile.copy(orientation = OutputOrientation.PORTRAIT))
        assertTrue(StartupProfileFence.matches(reviewed, reviewed.toMap()))
        assertFalse(StartupProfileFence.matches(null, reviewed))
        assertFalse(StartupProfileFence.matches(emptyMap(), emptyMap()))
        assertFalse(StartupProfileFence.matches(reviewed, reviewed - "b"))
        assertFalse(StartupProfileFence.matches(reviewed, reviewed + ("c" to profile)))
    }
    @Test fun capabilityOrUserEditsCannotSilentlyChangeTheConfirmedConfiguration() {
        val reviewed = mapOf("a" to profile)
        val changed = listOf(profile.copy(quality = "720p"), profile.copy(fps = 30),
            profile.copy(videoBitrateKbps = 4000), profile.copy(sceneId = "other"),
            profile.copy(encoderName = "another"), profile.copy(audioBitrateKbps = 96))
        changed.forEach { assertFalse(StartupProfileFence.matches(reviewed, mapOf("a" to it))) }
    }
    @Test fun changedOriginalRequestIsRejectedEvenWhenSelectionStaysTheSame() {
        val requested = mapOf("a" to profile)
        val selected = mapOf("a" to profile.copy(fps = 30))
        assertTrue(StartupProfileFence.matchesBoth(requested, selected, requested, selected))
        assertFalse(StartupProfileFence.matchesBoth(requested, selected, mapOf("a" to profile.copy(fps = 30)), selected))
        assertFalse(StartupProfileFence.matchesBoth(null, selected, requested, selected))
    }

}
