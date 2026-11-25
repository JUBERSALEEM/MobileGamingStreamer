package com.jubersaleem.mobilegamingstreamer.destinations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Part B/F: the plan is the seam between per-destination settings and
 * the single encoder. It must either honour the single destination
 * exactly, or refuse loudly.
 */
class LiveOutputPlanTest {

    private fun youtube1440() = DestinationProfile(
        orientation = OutputOrientation.LANDSCAPE,
        quality = "1440p",
        fps = 60
    )

    private fun rtmpPortrait() = DestinationProfile(
        orientation = OutputOrientation.PORTRAIT,
        quality = "1080p",
        fps = 60
    )

    @Test
    fun aSinglePortraitDestinationTrulyDrivesTheEncoder() {
        // This is what makes "Custom RTMP only, portrait 1080x1920" real
        // rather than a label: the encoder intent becomes PORTRAIT.
        val plan = LiveOutputPlan.build(listOf("Custom RTMP" to rtmpPortrait()))
            .getOrThrow()
        assertEquals("PORTRAIT", plan.orientationIntent())
        assertEquals("1080p", plan.qualityIntent())
        assertEquals(60, plan.fpsIntent())
        assertTrue(plan.encoderProfile.valid)
    }

    @Test
    fun aSingleYouTubeDestinationKeepsTheVerifiedLandscapeProfile() {
        val plan = LiveOutputPlan.build(listOf("YouTube" to youtube1440())).getOrThrow()
        assertEquals("LANDSCAPE", plan.orientationIntent())
        assertEquals("1440p", plan.qualityIntent())
        assertEquals(60, plan.fpsIntent())
        // The existing verified 2K60 path is byte-identical in intent.
        assertEquals(2560 to 1440, plan.encoderProfile.dimensions())
    }

    @Test
    fun thePlanCarriesTheDestinationsOwnBitrate() {
        val plan = LiveOutputPlan.build(
            listOf("YouTube" to youtube1440().copy(videoBitrateKbps = 9_000))
        ).getOrThrow()
        assertEquals(9_000, plan.bitrateKbpsIntent())
    }

    /**
     * Scope: this is the legacy single-encoder plan (v1), which cannot express
     * two orientations. It is NOT the GO LIVE rule. The real dual-output path
     * (DestinationPlanCodec v2) runs both as independent pipelines, so this
     * refusal does not stop a YouTube + Custom RTMP session from starting.
     */
    @Test
    fun legacySharedPlanRefusesDifferentOrientationOutputs() {
        val result = LiveOutputPlan.build(
            listOf("YouTube" to youtube1440(), "Custom RTMP" to rtmpPortrait())
        )
        assertTrue(result.isFailure)
        val message = result.exceptionOrNull()!!.message.orEmpty()
        assertTrue(message.contains("YouTube"))
        assertTrue(message.contains("Custom RTMP"))
        assertTrue(message.contains("orientation"))
    }

    @Test
    fun twoMatchingOutputsAreAllowedAndShareTheEncoder() {
        val plan = LiveOutputPlan.build(
            listOf(
                "YouTube" to youtube1440(),
                "Custom RTMP" to youtube1440()
            )
        ).getOrThrow()
        assertEquals(2, plan.outputs.size)
        assertTrue(plan.describe().contains("shared encoder"))
    }

    @Test
    fun anInvalidProfileIsRejectedAndNamed() {
        val bad = DestinationProfile(quality = "2160p")
        val result = LiveOutputPlan.build(listOf("YouTube" to bad))
        assertTrue(result.isFailure)
        val message = result.exceptionOrNull()!!.message.orEmpty()
        assertTrue("must name the destination: $message", message.contains("YouTube"))
        assertTrue("must name the field: $message", message.contains("resolution"))
    }

    @Test
    fun anEmptySelectionIsRefused() {
        assertTrue(LiveOutputPlan.build(emptyList()).isFailure)
    }

    @Test
    fun fpsIsSnappedBeforeReachingTheEncoder() {
        val plan = LiveOutputPlan.build(
            listOf("YouTube" to youtube1440().copy(fps = 120))
        ).getOrThrow()
        assertEquals(60, plan.fpsIntent())
    }

    @Test
    fun labelsKeepPublishOrder() {
        val plan = LiveOutputPlan.build(
            listOf("YouTube" to youtube1440(), "Backup" to youtube1440())
        ).getOrThrow()
        assertEquals(listOf("YouTube", "Backup"), plan.labels())
    }

    @Test
    fun describeNamesTheSingleDestinationProfile() {
        val plan = LiveOutputPlan.build(listOf("Custom RTMP" to rtmpPortrait())).getOrThrow()
        val text = plan.describe()
        assertTrue(text.contains("Custom RTMP"))
        assertTrue(text.contains("1080p60"))
        assertTrue(text.contains("Portrait"))
    }
}
