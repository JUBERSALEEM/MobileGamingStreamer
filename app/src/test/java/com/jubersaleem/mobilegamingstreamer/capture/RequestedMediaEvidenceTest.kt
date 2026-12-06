package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RequestedMediaEvidenceTest {
    @Test fun orderedReviewedProfilesRoundTripWithoutInventingAutomaticBitrate() {
        val profiles = listOf(DestinationProfile(quality = "1080p", fps = 60, videoBitrateKbps = 0),
            DestinationProfile(quality = "720p", fps = 30, orientation = OutputOrientation.PORTRAIT, videoBitrateKbps = 4000))
        val evidence = RequestedMediaEvidence.decode(RequestedMediaEvidence.encode(profiles), 2)!!
        assertEquals(1920, evidence[0].width)
        assertEquals(60, evidence[0].fps)
        assertNull(evidence[0].explicitBitrateKbps)
        assertEquals(720, evidence[1].width)
        assertEquals(1280, evidence[1].height)
        assertEquals(4000, evidence[1].explicitBitrateKbps)
    }
    @Test fun malformedOrPartiallyMatchedHandoffsAreUnknown() {
        assertNull(RequestedMediaEvidence.decode(null, 1))
        assertNull(RequestedMediaEvidence.decode(intArrayOf(1920, 1080, 60, 0), 2))
        assertNull(RequestedMediaEvidence.decode(intArrayOf(1920, 1080, 999, 0), 1))
        assertNull(RequestedMediaEvidence.decode(intArrayOf(0, 1080, 60, 0), 1))
        assertNull(RequestedMediaEvidence.decode(intArrayOf(1920, 1080, 60, -1), 1))
    }
}
