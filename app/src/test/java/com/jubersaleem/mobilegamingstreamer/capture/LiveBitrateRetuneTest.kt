package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import org.junit.Assert.*
import org.junit.Test

class LiveBitrateRetuneTest {
    @Test fun reachesBothIndependentEncodersWithTheirOwnRails() {
        val calls = linkedMapOf<String, Int>()
        val profiles = linkedMapOf("youtube" to DestinationProfile(), "rtmp" to DestinationProfile(quality = "720p"))
        val applied = LiveBitrateRetune.apply(profiles, 12_000_000) { id, bps -> calls[id] = bps; true }
        assertEquals(mapOf("youtube" to 12_000_000, "rtmp" to 6_000_000), calls)
        assertEquals(calls, applied)
        assertEquals("1440p", profiles.getValue("youtube").quality)
    }
    @Test fun rejectedCodecDoesNotStopSiblingOrClaimSuccess() {
        val calls = mutableListOf<String>()
        val profiles = linkedMapOf("youtube" to DestinationProfile(), "rtmp" to DestinationProfile())
        val applied = LiveBitrateRetune.apply(profiles, 8_000_000) { id, _ ->
            calls += id
            if (id == "youtube") error("codec released")
            true
        }
        assertEquals(listOf("youtube", "rtmp"), calls)
        assertEquals(mapOf("rtmp" to 8_000_000), applied)
    }
    @Test fun noActiveEncoderNeverClaimsApplied() {
        assertTrue(LiveBitrateRetune.apply(mapOf("rtmp" to DestinationProfile()), 12_000_000) { _, _ -> false }.isEmpty())
    }
}
