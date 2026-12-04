package com.jubersaleem.mobilegamingstreamer.destinations

import org.junit.Assert.*
import org.junit.Test

class SelectedVideoSettingsTest {
    @Test fun explicitQualityAndRateReachSelectedDestinationsWithoutChangingGeometry() {
        val youtube = DestinationProfile(quality = "1080p", fps = 30)
        val portrait = youtube.copy(orientation = OutputOrientation.PORTRAIT, videoBitrateKbps = 6000)
        val stored = mapOf("youtube" to youtube, "portrait" to portrait, "off" to youtube)
        val next = SelectedVideoSettings.apply(stored, setOf("youtube", "portrait"), "1440p", 60)
        assertEquals("1440p", next.getValue("youtube").quality)
        assertEquals(60, next.getValue("portrait").fps)
        assertEquals(OutputOrientation.PORTRAIT, next.getValue("portrait").orientation)
        assertEquals(0, next.getValue("portrait").videoBitrateKbps)
        assertEquals(youtube, next.getValue("off"))
        assertEquals(30, stored.getValue("youtube").fps)
    }

    @Test fun qualityOnlyEditDoesNotOverridePerDestinationFrameRate() {
        val profiles = mapOf("a" to DestinationProfile(fps = 30), "b" to DestinationProfile(fps = 60))
        val next = SelectedVideoSettings.apply(profiles, profiles.keys, quality = "1440p")
        assertEquals(30, next.getValue("a").fps)
        assertEquals(60, next.getValue("b").fps)
    }

    @Test fun rateOnlyEditRetainsSeparateResolutionsAndSceneIds() {
        val a = DestinationProfile(quality = "1440p", sceneId = "wide")
        val b = DestinationProfile(quality = "1080p", sceneId = "vertical")
        val next = SelectedVideoSettings.apply(mapOf("a" to a, "b" to b), setOf("a", "b"), fps = 60)
        assertEquals("1440p", next.getValue("a").quality)
        assertEquals("1080p", next.getValue("b").quality)
        assertEquals("vertical", next.getValue("b").sceneId)
    }
}
