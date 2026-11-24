package com.jubersaleem.mobilegamingstreamer.destinations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Part B/F: the session must never silently send one destination's
 * profile to another. One encoder means two DIFFERENT outputs are
 * impossible, and this gate says so out loud instead of pretending.
 */
class MultiOutputCompatibilityTest {

    private val youtube1440 = DestinationProfile(
        orientation = OutputOrientation.LANDSCAPE,
        quality = "1440p",
        fps = 60
    )

    private fun rtmp(portrait: Boolean = false, fps: Int = 60, bitrate: Int = 0) =
        DestinationProfile(
            orientation = if (portrait) OutputOrientation.PORTRAIT else OutputOrientation.LANDSCAPE,
            quality = if (portrait) "1080p" else "1440p",
            fps = fps,
            videoBitrateKbps = bitrate
        )

    @Test
    fun singleDestinationIsAlwaysCompatible() {
        val result = MultiOutputCompatibility.check(listOf("YouTube" to youtube1440))
        assertTrue(result is MultiOutputCompatibility.Result.Compatible)
        assertEquals(
            youtube1440,
            (result as MultiOutputCompatibility.Result.Compatible).shared
        )
    }

    @Test
    fun matchingProfilesShareOneEncoder() {
        // Two destinations, same output: legitimate, and this is the
        // behaviour that already worked before per-destination profiles.
        val result = MultiOutputCompatibility.check(
            listOf("YouTube" to youtube1440, "Manual RTMP" to rtmp())
        )
        assertTrue("expected compatible, got $result",
            result is MultiOutputCompatibility.Result.Compatible)
        val compatible = result as MultiOutputCompatibility.Result.Compatible
        assertEquals(2560 to 1440, compatible.shared.dimensions())
    }

    @Test
    fun landscapeAndPortraitTogetherIsRefusedWithBothNamesAndTheReason() {
        val result = MultiOutputCompatibility.check(
            listOf("YouTube" to youtube1440, "Custom RTMP" to rtmp(portrait = true))
        )
        assertTrue("expected incompatible, got $result",
            result is MultiOutputCompatibility.Result.Incompatible)
        val conflict = result as MultiOutputCompatibility.Result.Incompatible
        assertEquals("YouTube", conflict.aLabel)
        assertEquals("Custom RTMP", conflict.bLabel)
        assertTrue(
            "must name the field: ${conflict.difference}",
            conflict.difference.contains("orientation")
        )
        val message = conflict.message()
        assertTrue(message.contains("YouTube"))
        assertTrue(message.contains("Custom RTMP"))
        assertTrue(message.contains("different", ignoreCase = true))
        // And it must offer a way forward, not just complain.
        assertTrue(
            message.contains("both match") || message.contains("one after the other")
        )
    }

    @Test
    fun theRefusalDescribesThisBuildAndCannotGoStaleLater() {
        val message = (MultiOutputCompatibility.check(
            listOf("YouTube" to youtube1440, "Custom RTMP" to rtmp(portrait = true))
        ) as MultiOutputCompatibility.Result.Incompatible).message()

        // It must be specific about the actual unsupported configuration.
        assertTrue(message.contains("orientation"))
        // It must not carry a capability disclaimer that would become
        // wrong once independent per-destination encoding ships. The
        // diagnosis ("need different X") stays true forever; only the
        // remedy is phase-sensitive.
        for (stale in listOf(
            "encodes all destinations",
            "this build",
            "not supported by this version",
            "cannot encode"
        )) {
            assertFalse(
                "refusal message must not pin a build capability: \"$stale\" in $message",
                message.contains(stale, ignoreCase = true)
            )
        }
        // It must still say why the two cannot run together right now.
        assertTrue(message.contains("one encoder", ignoreCase = true))
    }

    @Test
    fun differingFrameRateOnTheSameResolutionIsAlsoRefused() {
        val result = MultiOutputCompatibility.check(
            listOf("YouTube" to youtube1440, "Custom RTMP" to rtmp(fps = 30))
        )
        val conflict = result as MultiOutputCompatibility.Result.Incompatible
        assertTrue(conflict.difference.contains("frame rate"))
    }

    @Test
    fun differingBitrateIsAlsoRefused() {
        val result = MultiOutputCompatibility.check(
            listOf("YouTube" to youtube1440, "Custom RTMP" to rtmp(bitrate = 4_000))
        )
        assertTrue(result is MultiOutputCompatibility.Result.Incompatible)
        assertTrue(
            (result as MultiOutputCompatibility.Result.Incompatible)
                .difference.contains("bitrate")
        )
    }

    @Test
    fun noDestinationsIsNotAnError() {
        assertEquals(
            MultiOutputCompatibility.Result.NoDestinations,
            MultiOutputCompatibility.check(emptyList())
        )
    }

    @Test
    fun threeDestinationsReportTheFirstRealConflict() {
        val result = MultiOutputCompatibility.check(
            listOf(
                "YouTube" to youtube1440,
                "Backup" to rtmp(),
                "Portrait" to rtmp(portrait = true)
            )
        )
        val conflict = result as MultiOutputCompatibility.Result.Incompatible
        assertEquals("YouTube", conflict.aLabel)
        assertEquals("Portrait", conflict.bLabel)
    }

    @Test
    fun describeIsHonestAboutSharingAndConflict() {
        assertEquals(
            "No destination enabled",
            MultiOutputCompatibility.describe(emptyList())
        )
        assertTrue(
            MultiOutputCompatibility.describe(listOf("YouTube" to youtube1440))
                .contains("1440p60")
        )
        assertTrue(
            MultiOutputCompatibility.describe(
                listOf("YouTube" to youtube1440, "Manual RTMP" to rtmp())
            ).contains("shared encoder")
        )
        // The conflicting case must describe the problem, not pretend.
        assertTrue(
            MultiOutputCompatibility.describe(
                listOf("YouTube" to youtube1440, "Custom RTMP" to rtmp(portrait = true))
            ).contains("different")
        )
    }
}
