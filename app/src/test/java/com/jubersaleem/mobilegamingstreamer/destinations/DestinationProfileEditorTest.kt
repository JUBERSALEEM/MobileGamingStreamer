package com.jubersaleem.mobilegamingstreamer.destinations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stage 0 acceptance: per-destination profiles are genuinely
 * independent, genuinely persisted, genuinely validated, and the
 * runtime plan is genuinely consumed.
 *
 * Deliberately NOT claimed here: that two destinations stream with
 * different profiles at the same time. That needs independent encoders,
 * which do not exist yet — and [twoSavedProfilesDoNotPretendTheSessionCanRunBoth]
 * pins that the app still says so.
 */
class DestinationProfileEditorTest {

    private val youtubeId = CustomDestinationPolicy.YOUTUBE_ID
    private val rtmpId = "default"

    private fun youtube1440() = DestinationProfile(
        orientation = OutputOrientation.LANDSCAPE,
        quality = "1440p",
        fps = 60
    )

    private fun portrait1080() = DestinationProfile(
        orientation = OutputOrientation.PORTRAIT,
        quality = "1080p",
        fps = 60,
        videoBitrateKbps = 5_000
    )

    // ---- A: two destinations save different profiles ---------------

    @Test
    fun twoDestinationsCanSaveDifferentProfiles() {
        var stored = emptyMap<String, DestinationProfile>()
        stored = DestinationProfileCodec.put(stored, youtubeId, youtube1440())
        stored = DestinationProfileCodec.put(stored, rtmpId, portrait1080())

        assertEquals(2, stored.size)
        assertEquals("1440p", stored.getValue(youtubeId).quality)
        assertEquals(OutputOrientation.LANDSCAPE, stored.getValue(youtubeId).orientation)
        assertEquals("1080p", stored.getValue(rtmpId).quality)
        assertEquals(OutputOrientation.PORTRAIT, stored.getValue(rtmpId).orientation)
        assertEquals(2560 to 1440, stored.getValue(youtubeId).dimensions())
        assertEquals(1080 to 1920, stored.getValue(rtmpId).dimensions())
        assertFalse(
            DestinationProfileRules.sameOutput(
                stored.getValue(youtubeId),
                stored.getValue(rtmpId)
            )
        )
    }

    @Test
    fun savingOneDestinationNeverTouchesAnother() {
        var stored = DestinationProfileCodec.put(emptyMap(), youtubeId, youtube1440())
        stored = DestinationProfileCodec.put(stored, rtmpId, portrait1080())

        // Re-save YouTube with a different rung only.
        val newYoutube = youtube1440().copy(quality = "1080p")
        stored = DestinationProfileCodec.put(stored, youtubeId, newYoutube)

        assertEquals(newYoutube, stored.getValue(youtubeId))
        assertEquals("the RTMP profile must be untouched", portrait1080(), stored.getValue(rtmpId))
    }

    // ---- A persistence: survives a restart -------------------------

    @Test
    fun profilesSurviveApplicationRestart() {
        var stored = DestinationProfileCodec.put(emptyMap(), youtubeId, youtube1440())
        stored = DestinationProfileCodec.put(stored, rtmpId, portrait1080())

        // "Restart": only the persisted string crosses the boundary.
        val persisted = DestinationProfileCodec.encode(stored)
        val afterRestart = DestinationProfileCodec.decode(persisted)

        assertEquals(2, afterRestart.size)
        assertEquals(youtube1440(), afterRestart.getValue(youtubeId))
        assertEquals(portrait1080(), afterRestart.getValue(rtmpId))
        assertEquals(1080 to 1920, afterRestart.getValue(rtmpId).dimensions())
    }

    @Test
    fun aRefusedProfileIsNeverStored() {
        val invalidOversize = youtube1440().copy(quality = "2160p")
        assertFalse(invalidOversize.valid)
        val stored = DestinationProfileCodec.put(emptyMap(), youtubeId, invalidOversize)
        assertTrue("an invalid profile must not be stored", stored.isEmpty())

        // Existing value is preserved rather than replaced by garbage.
        val seeded = DestinationProfileCodec.put(emptyMap(), youtubeId, youtube1440())
        val stillSeeded = DestinationProfileCodec.put(seeded, youtubeId, invalidOversize)
        assertEquals(youtube1440(), stillSeeded.getValue(youtubeId))
    }

    // ---- A migration compatibility ---------------------------------

    @Test
    fun legacyGlobalSettingsSeedAnEmptyStoreWithoutOverwritingSavedOnes() {
        // A user upgrading: no profiles yet, global 1440p60 landscape.
        var stored = DestinationProfileCodec.migrateLegacySession(
            emptyMap(), youtubeId, quality = "1440p", fps = 60, landscape = true
        )
        assertEquals("1440p", stored.getValue(youtubeId).quality)
        assertEquals(60, stored.getValue(youtubeId).fps)
        assertEquals(OutputOrientation.LANDSCAPE, stored.getValue(youtubeId).orientation)

        // Now the user edits it explicitly.
        val edited = stored.getValue(youtubeId).copy(quality = "1080p")
        stored = DestinationProfileCodec.put(stored, youtubeId, edited)

        // A later migration pass (e.g. after a restart with old globals
        // still present) must NOT undo the edit.
        stored = DestinationProfileCodec.migrateLegacySession(
            stored, youtubeId, quality = "1440p", fps = 60, landscape = true
        )
        assertEquals("1080p", stored.getValue(youtubeId).quality)
    }

    @Test
    fun legacyPortraitGlobalSeedsAPortraitProfile() {
        val stored = DestinationProfileCodec.migrateLegacySession(
            emptyMap(), rtmpId, quality = "1080p", fps = 30, landscape = false
        )
        val profile = stored.getValue(rtmpId)
        assertEquals(OutputOrientation.PORTRAIT, profile.orientation)
        assertEquals(1080 to 1920, profile.dimensions())
        assertEquals(30, profile.fps)
        // Portrait seeds FILL (matches OrientationAssignment.moveTo), so a
        // migrated landscape game never letterboxes onto a portrait canvas.
        assertEquals(ScalingMode.FILL, profile.scaling)
    }

    @Test
    fun unknownLegacyValuesFallBackInsteadOfStoringGarbage() {
        val stored = DestinationProfileCodec.migrateLegacySession(
            emptyMap(), rtmpId, quality = "4320p", fps = 47, landscape = true
        )
        val profile = stored.getValue(rtmpId)
        assertEquals(DestinationProfileRules.DEFAULT_QUALITY, profile.quality)
        // The documented ladder is >=60 -> 60, everything else -> 30.
        assertEquals(30, DestinationProfileRules.snapFps(profile.fps))
        assertEquals(30, profile.fps)
        assertTrue(profile.valid)
    }

    @Test
    fun aCorruptStoredBlobFallsBackWithoutThrowing() {
        assertEquals(emptyMap<String, DestinationProfile>(), DestinationProfileCodec.decode(null))
        assertEquals(emptyMap<String, DestinationProfile>(), DestinationProfileCodec.decode(""))
        assertEquals(emptyMap<String, DestinationProfile>(), DestinationProfileCodec.decode("v2\njunk"))
        // Right version, unusable records: those records drop, the rest survive.
        val mixed = "v1\n" +
            "youtube\tLANDSCAPE\t1440p\t60\t0\tavc\t\taac\t128\t48000\tstereo\tFIT\t0\t0\n" +
            "broken\trecord\n"
        val decoded = DestinationProfileCodec.decode(mixed)
        assertEquals(1, decoded.size)
        assertNotNull(decoded[youtubeId])
    }

    @Test
    fun deletingADestinationDropsItsProfileAndCannotLeakToARecycledId() {
        var stored = DestinationProfileCodec.put(emptyMap(), youtubeId, youtube1440())
        stored = DestinationProfileCodec.put(stored, "d123abc", portrait1080())

        stored = DestinationProfileCodec.remove(stored, "d123abc")
        assertNull(stored["d123abc"])

        // Retain-only keeps YouTube and whatever is live; a recreated id
        // therefore starts from the default, never the dead profile.
        val retained = DestinationProfileCodec.retainOnly(stored, setOf(youtubeId))
        assertEquals(setOf(youtubeId), retained.keys)
        assertEquals(DestinationProfile(quality = "1080p"), DestinationProfileCodec.profileOrDefault(
            retained, "d123abc", "1080p", 30, true
        ))
    }

    // ---- A validation ----------------------------------------------

    @Test
    fun invalidProfilesAreRejectedWithTheOffendingField() {
        val cases = listOf(
            DestinationProfile(quality = "2160p") to "resolution",
            DestinationProfile(videoBitrateKbps = 100) to "bitrate",
            DestinationProfile(audioBitrateKbps = 999) to "Audio bitrate",
            DestinationProfile(audioSampleRate = 22_050) to "sample rate",
            DestinationProfile(videoCodec = "hevc") to "H.264",
            DestinationProfile(audioCodec = "opus") to "AAC",
            DestinationProfile(cropPanPercent = 200) to "Crop position"
        )
        for ((profile, expected) in cases) {
            val problem = DestinationProfileRules.validate(profile)
            assertNotNull("expected a rejection for $profile", problem)
            assertTrue(
                "message should mention $expected but was: $problem",
                problem!!.contains(expected, ignoreCase = true)
            )
            assertFalse(profile.valid)
        }
    }

    @Test
    fun theDocumentedTargetsAreBothValid() {
        assertTrue(youtube1440().valid)
        assertTrue(portrait1080().valid)
        assertEquals(2560 to 1440, youtube1440().dimensions())
        assertEquals(1080 to 1920, portrait1080().dimensions())
    }

    // ---- B: compatibility reaches both paths -----------------------

    @Test
    fun compatibilityReachesBothTheCompatibleAndIncompatiblePaths() {
        val compatible = MultiOutputCompatibility.check(
            listOf("YouTube" to youtube1440(), "Backup" to youtube1440())
        )
        assertTrue(compatible is MultiOutputCompatibility.Result.Compatible)

        val incompatible = MultiOutputCompatibility.check(
            listOf("YouTube" to youtube1440(), "Custom RTMP" to portrait1080())
        )
        assertTrue(incompatible is MultiOutputCompatibility.Result.Incompatible)
        val conflict = incompatible as MultiOutputCompatibility.Result.Incompatible
        assertEquals("YouTube", conflict.aLabel)
        assertEquals("Custom RTMP", conflict.bLabel)
        assertTrue(conflict.difference.contains("orientation"))
    }

    @Test
    fun twoSavedProfilesDoNotPretendTheSessionCanRunBoth() {
        // Saving independent profiles is configuration. The engine is
        // still one encoder, and the plan must still refuse the pair.
        val built = LiveOutputPlan.build(
            listOf("YouTube" to youtube1440(), "Custom RTMP" to portrait1080())
        )
        assertTrue("the plan must refuse until independent encoders exist", built.isFailure)
        val message = built.exceptionOrNull()!!.message.orEmpty()
        assertTrue(message.contains("YouTube"))
        assertTrue(message.contains("Custom RTMP"))
        assertTrue(message.contains("orientation"))
    }

    @Test
    fun aSingleDestinationIsNeverBlockedByItsOwnProfile() {
        for (profile in listOf(youtube1440(), portrait1080())) {
            val plan = LiveOutputPlan.build(listOf("Only" to profile)).getOrThrow()
            assertEquals(profile, plan.encoderProfile)
            // The intent must MATCH the profile's own orientation. (An
            // earlier version of this test compared against the literal
            // "PORTRAIT" and failed for the landscape profile.)
            val expected = if (profile.orientation == OutputOrientation.PORTRAIT) {
                "PORTRAIT"
            } else {
                "LANDSCAPE"
            }
            assertEquals(expected, plan.orientationIntent())
            assertEquals(profile.quality, plan.qualityIntent())
            assertEquals(profile.dimensions().first, plan.encoderProfile.dimensions().first)
        }
    }

    // ---- B: the plan payload the service consumes ------------------

    @Test
    fun theEncodedPlanRoundTripsAndDrivesTheEncoderEntry() {
        val plan = LiveOutputPlan.build(
            listOf("YouTube" to youtube1440(), "Backup" to youtube1440())
        ).getOrThrow()

        val wire = LiveOutputPlanCodec.encode(plan)
        val decoded = LiveOutputPlanCodec.decode(wire)
        assertNotNull(decoded)
        assertEquals(2, decoded!!.entries.size)

        val entry = decoded.encoderEntry()
        assertEquals("YouTube", entry.destinationId)
        assertEquals("1440p", entry.quality)
        assertEquals(60, entry.fps)
        assertEquals("LANDSCAPE", entry.orientation)
        // 1440p60 policy default (see DestinationProfileRules).
        assertEquals(18_000, entry.videoBitrateKbps)
    }

    @Test
    fun aPortraitSingleDestinationEncodesAPortraitIntent() {
        val plan = LiveOutputPlan.build(
            listOf("Custom RTMP" to portrait1080())
        ).getOrThrow()
        val decoded = LiveOutputPlanCodec.decode(LiveOutputPlanCodec.encode(plan))!!
        val entry = decoded.encoderEntry()
        assertEquals("1080p", entry.quality)
        assertEquals("PORTRAIT", entry.orientation)
        assertEquals(60, entry.fps)
        assertEquals(5_000, entry.videoBitrateKbps)
    }

    @Test
    fun thePlanPayloadIsTolerantAndNeverInventsAnEmptyPlan() {
        assertNull(LiveOutputPlanCodec.decode(null))
        assertNull(LiveOutputPlanCodec.decode(""))
        assertNull(LiveOutputPlanCodec.decode("v2\nyoutube\t1440p\t60\tLANDSCAPE\t18000\t6"))
        // A truncated record (field-count guard) must drop, not half-read.
        assertNull(LiveOutputPlanCodec.decode("v1\nyoutube\t1440p\t60"))
        // One good record among junk survives.
        val mixed = "v1\n" +
            "garbage\n" +
            "youtube\t1440p\t60\tLANDSCAPE\t18000\t6\n"
        val decoded = LiveOutputPlanCodec.decode(mixed)!!
        assertEquals(1, decoded.entries.size)
        assertEquals("youtube", decoded.entries.first().destinationId)
    }

    @Test
    fun thePlanPayloadCarriesNoSecrets() {
        val plan = LiveOutputPlan.build(
            listOf("YouTube" to youtube1440(), "Backup" to youtube1440())
        ).getOrThrow()
        val wire = LiveOutputPlanCodec.encode(plan)
        assertFalse(wire.contains("rtmp", ignoreCase = true))
        assertFalse(wire.contains("key", ignoreCase = true))
        assertFalse(wire.contains("token", ignoreCase = true))
    }

    // ---- existing YouTube Direct 1440p60 configuration preserved ---

    @Test
    fun youtubeDirect1440p60StaysExactlyAsConfigured() {
        val profile = youtube1440()
        assertEquals("1440p", profile.quality)
        assertEquals(60, DestinationProfileRules.snapFps(profile.fps))
        assertEquals(OutputOrientation.LANDSCAPE, profile.orientation)
        assertEquals(2560 to 1440, profile.dimensions())
        assertEquals(18_000, profile.effectiveVideoBitrateKbps())
        // The session-level CdnProfile mapping is untouched by Stage 0.
        assertEquals(2560, profile.dimensions().first)
    }

    @Test
    fun theTwoTargetProfilesDifferInEveryDimensionThatMatters() {
        val a = youtube1440()
        val b = portrait1080()
        assertFalse(a.orientation == b.orientation)
        assertFalse(a.quality == b.quality)
        assertFalse(a.effectiveVideoBitrateKbps() == b.effectiveVideoBitrateKbps())
        assertFalse(a.dimensions() == b.dimensions())
        // Same fps: frame rate independence is proven separately in the
        // transform tests, and is not needed to show independence here.
        assertEquals(DestinationProfileRules.snapFps(a.fps), DestinationProfileRules.snapFps(b.fps))
    }
}
