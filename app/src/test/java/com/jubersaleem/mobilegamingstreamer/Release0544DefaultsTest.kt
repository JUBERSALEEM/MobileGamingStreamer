package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.destinations.*
import org.junit.Assert.*
import org.junit.Test

class Release0544DefaultsTest {
    @Test fun newYouTubeAndCustomProfilesUse2k30() {
        for (id in listOf(CustomDestinationPolicy.YOUTUBE_ID, "custom")) {
            val profile = DestinationProfileCodec.put(emptyMap(), id, DestinationProfile()).getValue(id)
            assertEquals("1440p", profile.quality)
            assertEquals(30, profile.fps)
            assertEquals(2560 to 1440, profile.dimensions())
        }
    }
    @Test fun newMetadataIsPublicButExplicitPrivacyRoundTrips() {
        assertEquals("public", BroadcastMetadata().privacy)
        val encoded = BroadcastMetadataCodec.encode(BroadcastMetadata(privacy = "private"), emptyList())
        assertEquals("private", BroadcastMetadataCodec.decode(encoded).first.privacy)
    }
}
