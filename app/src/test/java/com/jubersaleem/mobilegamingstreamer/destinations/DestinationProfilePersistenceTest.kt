package com.jubersaleem.mobilegamingstreamer.destinations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Part B/F: profiles persist independently across restarts and migrate
 * from the legacy single-session settings without losing anything.
 */
class DestinationProfilePersistenceTest {

    private fun sample(): Map<String, DestinationProfile> = linkedMapOf(
        "youtube" to DestinationProfile(
            orientation = OutputOrientation.LANDSCAPE,
            quality = "1440p",
            fps = 60
        ),
        "default" to DestinationProfile(
            orientation = OutputOrientation.PORTRAIT,
            quality = "1080p",
            fps = 60,
            videoBitrateKbps = 5_000,
            scaling = ScalingMode.CROP,
            cropPanPercent = 25,
            cropTiltPercent = -10
        )
    )

    @Test
    fun roundTripPreservesEveryFieldPerDestination() {
        val decoded = DestinationProfileCodec.decode(DestinationProfileCodec.encode(sample()))
        assertEquals(2, decoded.size)
        val yt = decoded.getValue("youtube")
        assertEquals(OutputOrientation.LANDSCAPE, yt.orientation)
        assertEquals("1440p", yt.quality)
        assertEquals(60, yt.fps)

        val rtmp = decoded.getValue("default")
        assertEquals(OutputOrientation.PORTRAIT, rtmp.orientation)
        assertEquals("1080p", rtmp.quality)
        assertEquals(60, rtmp.fps)
        assertEquals(5_000, rtmp.videoBitrateKbps)
        assertEquals(ScalingMode.CROP, rtmp.scaling)
        assertEquals(25, rtmp.cropPanPercent)
        assertEquals(-10, rtmp.cropTiltPercent)
    }

    @Test
    fun theTwoDestinationsStayIndependentThroughPersistence() {
        val decoded = DestinationProfileCodec.decode(DestinationProfileCodec.encode(sample()))
        // This is the user's core requirement, checked after a restart.
        assertFalse(
            DestinationProfileRules.sameOutput(
                decoded.getValue("youtube"),
                decoded.getValue("default")
            )
        )
        assertEquals(2560 to 1440, decoded.getValue("youtube").dimensions())
        assertEquals(1080 to 1920, decoded.getValue("default").dimensions())
    }

    @Test
    fun corruptAndForeignBlobsDegradeToDefaultsNeverThrow() {
        assertEquals(emptyMap<String, DestinationProfile>(), DestinationProfileCodec.decode(null))
        assertEquals(emptyMap<String, DestinationProfile>(), DestinationProfileCodec.decode(""))
        assertEquals(emptyMap<String, DestinationProfile>(), DestinationProfileCodec.decode("v2\nx"))
        assertEquals(
            emptyMap<String, DestinationProfile>(),
            DestinationProfileCodec.decode("garbage without a version")
        )
        // A short/wrong-arity line is dropped, the good one survives.
        val mixed = "v1\nyoutube\tLANDSCAPE\t1440p\n" +
            "default\tPORTRAIT\t1080p\t60\t0\tavc\t\taac\t128\t48000\tstereo\tFIT\t0\t0"
        val decoded = DestinationProfileCodec.decode(mixed)
        assertEquals(setOf("default"), decoded.keys)
    }

    @Test
    fun aStoredProfileThisBuildRejectsFallsBackToTheDefault() {
        // An old build wrote 2160p; this build caps at 1440p. The entry
        // survives (so the destination keeps its key/URL elsewhere) but
        // resets to a documented profile instead of streaming garbage.
        val raw = "v1\nyoutube\tLANDSCAPE\t2160p\t60\t0\tavc\t\taac\t128\t48000\tstereo\tFIT\t0\t0"
        val decoded = DestinationProfileCodec.decode(raw)
        assertEquals(1, decoded.size)
        val profile = decoded.getValue("youtube")
        assertEquals(DestinationProfileRules.DEFAULT_QUALITY, profile.quality)
        assertTrue(profile.valid)
    }

    @Test
    fun invalidNonGeometryFieldsCannotConvertPortraitToLandscapeOnReload() {
        for (orientation in OutputOrientation.values()) {
            for (scaling in ScalingMode.values()) {
                val selected = DestinationProfile(orientation = orientation,
                    scaling = scaling, cropPanPercent = 35, cropTiltPercent = -20)
                val stale = listOf(
                    selected.copy(quality = "2160p"),
                    selected.copy(fps = 0),
                    selected.copy(videoCodec = "hevc"),
                    selected.copy(audioCodec = "opus"),
                    selected.copy(videoBitrateKbps = -1),
                    selected.copy(audioBitrateKbps = -1),
                    selected.copy(audioSampleRate = 12345)
                )
                for (profile in stale) {
                    val raw = DestinationProfileCodec.encode(mapOf("rtmp" to profile))
                    val reloaded = DestinationProfileCodec.decode(raw).getValue("rtmp")
                    assertTrue(reloaded.valid)
                    assertEquals(orientation, reloaded.orientation)
                    assertEquals(scaling, reloaded.scaling)
                    assertEquals(35, reloaded.cropPanPercent)
                    assertEquals(-20, reloaded.cropTiltPercent)
                    // A second restart must not undo the repaired geometry either.
                    assertEquals(reloaded, DestinationProfileCodec.decode(
                        DestinationProfileCodec.encode(mapOf("rtmp" to reloaded))).getValue("rtmp"))
                }
            }
        }
    }

    @Test
    fun invalidCropDoesNotResetPortraitOrFill() {
        val stale = DestinationProfile(orientation = OutputOrientation.PORTRAIT,
            scaling = ScalingMode.FILL, cropPanPercent = 999, cropTiltPercent = -999)
        val decoded = DestinationProfileCodec.decode(
            DestinationProfileCodec.encode(mapOf("rtmp" to stale))).getValue("rtmp")
        assertTrue(decoded.valid)
        assertEquals(OutputOrientation.PORTRAIT, decoded.orientation)
        assertEquals(ScalingMode.FILL, decoded.scaling)
        assertEquals(100, decoded.cropPanPercent)
        assertEquals(-100, decoded.cropTiltPercent)
    }

    @Test
    fun idsAreStableAndNotBasedOnPosition() {
        val encoded = DestinationProfileCodec.encode(sample())
        // The id is the record's first field, so re-ordering the map does
        // not change which settings belong to which destination.
        val reordered = DestinationProfileCodec.encode(
            linkedMapOf(
                "default" to sample().getValue("default"),
                "youtube" to sample().getValue("youtube")
            )
        )
        // Encode sorts by id, so both orders produce the same blob.
        assertEquals(encoded, reordered)
        // Decoding either blob binds settings to the ID, so a destination
        // cannot inherit another one's profile just by moving in a list.
        val decoded = DestinationProfileCodec.decode(reordered)
        assertEquals("1440p", decoded.getValue("youtube").quality)
        assertEquals("1080p", decoded.getValue("default").quality)
        assertEquals(
            OutputOrientation.PORTRAIT,
            decoded.getValue("default").orientation
        )
    }

    @Test
    fun profileBlobNeverCarriesSecrets() {
        val blob = DestinationProfileCodec.encode(sample())
        for (secret in listOf("rtmp://", "key", "token", "Bearer")) {
            assertFalse(
                "profile blob must never contain \"$secret\": $blob",
                blob.contains(secret, ignoreCase = true)
            )
        }
    }

    // ---- legacy migration ---------------------------------------------

    @Test
    fun legacySessionSeedsBothDestinationsWithTheExistingOutput() {
        // A user upgrading while streaming 1440p60 landscape keeps that
        // output on both destinations rather than being reset.
        var stored = emptyMap<String, DestinationProfile>()
        stored = DestinationProfileCodec.migrateLegacySession(stored, "youtube", "1440p", 60, true)
        stored = DestinationProfileCodec.migrateLegacySession(stored, "default", "1440p", 60, true)
        assertEquals("1440p", stored.getValue("youtube").quality)
        assertEquals(60, stored.getValue("youtube").fps)
        assertEquals("1440p", stored.getValue("default").quality)
        assertEquals(OutputOrientation.LANDSCAPE, stored.getValue("default").orientation)
    }

    @Test
    fun migrationNeverOverwritesAnExistingProfile() {
        val existing = mapOf(
            "youtube" to DestinationProfile(quality = "1080p", fps = 30)
        )
        val migrated = DestinationProfileCodec.migrateLegacySession(
            existing, "youtube", "1440p", 60, true
        )
        assertEquals("1080p", migrated.getValue("youtube").quality)
        assertEquals(30, migrated.getValue("youtube").fps)
    }

    @Test
    fun migrationToleratesGarbageLegacyValues() {
        val migrated = DestinationProfileCodec.migrateLegacySession(
            emptyMap(), "youtube", "not-a-resolution", 999, true
        )
        val profile = migrated.getValue("youtube")
        assertEquals(DestinationProfileRules.DEFAULT_QUALITY, profile.quality)
        assertEquals(60, profile.fps) // snapped, never left unsupported
        assertTrue(profile.valid)
    }

    @Test
    fun portraitLegacySessionMigratesAsPortrait() {
        val migrated = DestinationProfileCodec.migrateLegacySession(
            emptyMap(), "default", "1080p", 60, landscape = false
        )
        assertEquals(OutputOrientation.PORTRAIT, migrated.getValue("default").orientation)
        assertEquals(1080 to 1920, migrated.getValue("default").dimensions())
    }

    @Test
    fun blankDestinationIdIsIgnored() {
        val migrated = DestinationProfileCodec.migrateLegacySession(
            emptyMap(), "  ", "1080p", 60, true
        )
        assertTrue(migrated.isEmpty())
        assertNull(migrated[""])
    }
}
