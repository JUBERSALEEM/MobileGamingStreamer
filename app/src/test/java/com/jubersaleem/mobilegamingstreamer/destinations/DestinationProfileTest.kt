package com.jubersaleem.mobilegamingstreamer.destinations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Part B/F: per-destination profiles are genuinely independent — the
 * user's central requirement is that changing the portrait RTMP never
 * touches the YouTube landscape profile.
 */
class DestinationProfileTest {

    private fun youtube() = DestinationProfile(
        orientation = OutputOrientation.LANDSCAPE,
        quality = "1440p",
        fps = 60
    )

    private fun customRtmp() = DestinationProfile(
        orientation = OutputOrientation.PORTRAIT,
        quality = "1080p",
        fps = 60
    )

    // ---- independence -------------------------------------------------

    @Test
    fun changingThePortraitProfileDoesNotTouchTheYouTubeProfile() {
        val yt = youtube()
        val rtmpBefore = customRtmp()

        // The user edits the RTMP destination: portrait → different fps
        // → different bitrate. The YouTube value is a separate object.
        val rtmpAfter = rtmpBefore.copy(fps = 30, videoBitrateKbps = 4_000)

        assertEquals("1440p", yt.quality)
        assertEquals(60, yt.fps)
        assertEquals(OutputOrientation.LANDSCAPE, yt.orientation)
        assertNotEquals(rtmpBefore.fps, rtmpAfter.fps)
        // And they are genuinely different outputs.
        assertFalse(DestinationProfileRules.sameOutput(yt, rtmpAfter))
    }

    @Test
    fun changingYouTubeResolutionDoesNotTouchTheCustomProfile() {
        val rtmp = customRtmp()
        val yt = youtube().copy(quality = "1080p")
        assertEquals("1080p", rtmp.quality)
        assertEquals(OutputOrientation.PORTRAIT, rtmp.orientation)
        assertEquals(1_080, rtmp.dimensions().first)
        assertEquals(1_920, rtmp.dimensions().second)
        assertEquals(1_920, yt.dimensions().first)
        assertEquals(1_080, yt.dimensions().second)
    }

    // ---- dimensions ---------------------------------------------------

    @Test
    fun dimensionsAreRealEncodableSizes() {
        assertEquals(2560 to 1440, DestinationProfileRules.dimensionsOf("1440p", false))
        assertEquals(1440 to 2560, DestinationProfileRules.dimensionsOf("1440p", true))
        assertEquals(1920 to 1080, DestinationProfileRules.dimensionsOf("1080p", false))
        assertEquals(1080 to 1920, DestinationProfileRules.dimensionsOf("1080p", true))
        assertEquals(1280 to 720, DestinationProfileRules.dimensionsOf("720p", false))
        assertEquals(720 to 1280, DestinationProfileRules.dimensionsOf("720p", true))
    }

    @Test
    fun portraitIsAGenuineTransposedCanvasNotARotationFlag() {
        val portrait = DestinationProfile(orientation = OutputOrientation.PORTRAIT, quality = "1080p")
        val (w, h) = portrait.dimensions()
        assertTrue("portrait must be taller than wide", h > w)
        assertEquals(1080, w)
        assertEquals(1920, h)
        // All dimensions are even (required by H.264 encoders).
        for (q in DestinationProfileRules.QUALITIES) {
            for (p in listOf(true, false)) {
                val (a, b) = DestinationProfileRules.dimensionsOf(q, p)
                assertEquals("$q portrait=$p width even", 0, a % 2)
                assertEquals("$q portrait=$p height even", 0, b % 2)
            }
        }
    }

    // ---- limits -------------------------------------------------------

    @Test
    fun nothingAbove1440pIsEverAccepted() {
        for (ruined in listOf("2160p", "4k", "4320p", "", "   ")) {
            val profile = DestinationProfile(quality = ruined)
            assertNotEquals(null, DestinationProfileRules.validate(profile))
            assertFalse(profile.valid)
        }
        // And the rung list itself stops at 1440p.
        assertEquals(listOf("720p", "1080p", "1440p"), DestinationProfileRules.QUALITIES)
    }

    @Test
    fun fpsIsSnappedOntoTheDocumentedLadder() {
        // Same rule as CdnProfile.frameRateOf: >= 60 is the 60 rung,
        // anything below it is the 30 rung. 59 snapping DOWN to 30 is
        // deliberate — the app never claims a rate the encoder was not
        // asked for.
        assertEquals(30, DestinationProfileRules.snapFps(29))
        assertEquals(30, DestinationProfileRules.snapFps(30))
        assertEquals(30, DestinationProfileRules.snapFps(59))
        assertEquals(60, DestinationProfileRules.snapFps(60))
        assertEquals(60, DestinationProfileRules.snapFps(120))
    }

    // ---- validation ---------------------------------------------------

    @Test
    fun invalidProfilesAreRejectedWithTheFieldNamed() {
        // Each case must name the offending field: "invalid settings" is
        // unactionable.
        val badQuality = DestinationProfileRules.validate(DestinationProfile(quality = "4k"))
        assertTrue(badQuality!!.contains("resolution", ignoreCase = true))

        val badCodec = DestinationProfileRules.validate(
            DestinationProfile(videoCodec = "hevc")
        )
        assertTrue(badCodec!!.contains("H.264"))

        val badAudio = DestinationProfileRules.validate(
            DestinationProfile(audioCodec = "opus")
        )
        assertTrue(badAudio!!.contains("AAC"))

        val badBitrate = DestinationProfileRules.validate(
            DestinationProfile(videoBitrateKbps = 100)
        )
        assertTrue(badBitrate!!.contains("bitrate", ignoreCase = true))

        val badAudioRate = DestinationProfileRules.validate(
            DestinationProfile(audioSampleRate = 22_050)
        )
        assertTrue(badAudioRate!!.contains("sample rate", ignoreCase = true))
    }

    @Test
    fun theMaximumIntendedProfileIsValid() {
        assertTrue(youtube().valid)
        assertTrue(customRtmp().valid)
        assertEquals(2560 to 1440, youtube().dimensions())
        assertEquals(1080 to 1920, customRtmp().dimensions())
    }

    @Test
    fun zeroBitrateMeansUseThePolicyDefault() {
        val profile = DestinationProfile(quality = "1440p", fps = 60, videoBitrateKbps = 0)
        assertEquals(DestinationProfileRules.defaultVideoKbps("1440p", 60), profile.effectiveVideoBitrateKbps())
        // 60 fps is materially higher than 30 fps at the same rung.
        assertTrue(
            DestinationProfileRules.defaultVideoKbps("1440p", 60) >
                DestinationProfileRules.defaultVideoKbps("1440p", 30)
        )
        // An explicit value wins.
        assertEquals(9_000, profile.copy(videoBitrateKbps = 9_000).effectiveVideoBitrateKbps())
    }

    @Test
    fun labelsAreKeyFreeAndReadable() {
        assertEquals("1440p60 · Landscape", youtube().label())
        assertEquals("1080p60 · Portrait", customRtmp().label())
    }

    @Test
    fun sameOutputIgnoresCosmeticFieldsButCatchesRealDifferences() {
        val a = DestinationProfile(quality = "1080p", fps = 60)
        // Same encoded result, different crop pan: crop is a transform,
        // not an encoder setting, so two destinations may differ here.
        assertTrue(DestinationProfileRules.sameOutput(a, a.copy(cropPanPercent = 40)))
        assertFalse(DestinationProfileRules.sameOutput(a, a.copy(fps = 30)))
        assertFalse(DestinationProfileRules.sameOutput(a, a.copy(quality = "1440p")))
        assertFalse(
            DestinationProfileRules.sameOutput(
                a, a.copy(orientation = OutputOrientation.PORTRAIT)
            )
        )
        assertFalse(DestinationProfileRules.sameOutput(a, a.copy(videoBitrateKbps = 12_000)))
    }

    @Test
    fun differenceDescriptionsNameTheFirstRealMismatch() {
        val a = DestinationProfile(quality = "1080p", fps = 60)
        assertNull(DestinationProfileRules.describeDifference(a, a))
        assertTrue(
            DestinationProfileRules.describeDifference(
                a, a.copy(orientation = OutputOrientation.PORTRAIT)
            )!!.contains("orientation")
        )
        assertTrue(
            DestinationProfileRules.describeDifference(a, a.copy(fps = 30))!!
                .contains("frame rate")
        )
    }
}
