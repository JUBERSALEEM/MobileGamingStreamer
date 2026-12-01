package com.jubersaleem.mobilegamingstreamer.destinations

import com.jubersaleem.mobilegamingstreamer.destinations.OrientationAssignment.Conflict
import com.jubersaleem.mobilegamingstreamer.destinations.OrientationAssignment.Lane
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 4 acceptance for the two orientation patterns.
 *
 * The directive is explicit that neither platform is assumed to own an
 * orientation, so these tests use BOTH orders and both platforms in both
 * lanes.
 */
class OrientationAssignmentTest {

    private fun a(
        id: String,
        label: String,
        lane: Lane,
        quality: String = "1440p",
        fps: Int = 60
    ) = OrientationAssignment.Assignment(
        destinationId = id,
        label = label,
        lane = lane,
        quality = quality,
        fps = fps
    )

    // ---- either platform may take either orientation ---------------

    @Test
    fun youTubeLandscapePlusRtmpPortraitIsAllowed() {
        val plan = OrientationAssignment.evaluate(
            listOf(
                a("youtube", "YouTube", Lane.LANDSCAPE, "1440p", 60),
                a("default", "Custom RTMP", Lane.PORTRAIT, "1080p", 30)
            )
        )
        assertTrue(plan.isStartable)
        assertTrue(plan.usesBothOrientations)
        assertEquals(1, plan.landscape().size)
        assertEquals(1, plan.portrait().size)
    }

    @Test
    fun youTubePortraitPlusRtmpLandscapeIsAlsoAllowed() {
        // The reversed assignment must work: no platform owns a lane.
        val plan = OrientationAssignment.evaluate(
            listOf(
                a("youtube", "YouTube", Lane.PORTRAIT, "1080p", 30),
                a("default", "Custom RTMP", Lane.LANDSCAPE, "1440p", 60)
            )
        )
        assertTrue(plan.isStartable)
        assertTrue(plan.usesBothOrientations)
        assertEquals("youtube", plan.portrait().single().destinationId)
        assertEquals("default", plan.landscape().single().destinationId)
    }

    @Test
    fun bothPlatformsInOneLaneShareThatEncode() {
        val plan = OrientationAssignment.evaluate(
            listOf(
                a("youtube", "YouTube", Lane.LANDSCAPE),
                a("default", "Custom RTMP", Lane.LANDSCAPE)
            )
        )
        assertTrue(plan.isStartable)
        assertFalse("one lane needs one encoder", plan.usesBothOrientations)
        assertEquals(2, plan.landscape().size)
        assertEquals(0, plan.portrait().size)
    }

    @Test
    fun aSinglePlatformIsStartableInEitherLane() {
        assertTrue(
            OrientationAssignment.evaluate(listOf(a("youtube", "YouTube", Lane.LANDSCAPE)))
                .isStartable
        )
        assertTrue(
            OrientationAssignment.evaluate(listOf(a("youtube", "YouTube", Lane.PORTRAIT)))
                .isStartable
        )
    }

    // ---- refusals ---------------------------------------------------

    @Test
    fun theSamePlatformInBothLanesIsRefusedWithAnActionableMessage() {
        val plan = OrientationAssignment.evaluate(
            listOf(
                a("youtube", "YouTube", Lane.LANDSCAPE),
                a("youtube", "YouTube", Lane.PORTRAIT)
            )
        )
        assertFalse(plan.isStartable)
        val conflict = plan.conflict
        assertTrue(conflict is Conflict.DuplicatePlatform)
        val message = conflict!!.describe()
        assertTrue(message.contains("YouTube"))
        assertTrue(message.contains("both"))
        assertTrue(message.contains("one orientation"))
    }

    @Test
    fun equalRungAndFpsAcrossOrientationsAreDifferentCanvases() {
        val plan = OrientationAssignment.evaluate(
            listOf(
                a("youtube", "YouTube", Lane.LANDSCAPE, "1080p", 30),
                a("default", "Custom RTMP", Lane.PORTRAIT, "1080p", 30)
            )
        )
        assertTrue(plan.isStartable)
        assertTrue(plan.usesBothOrientations)
        assertEquals(1920 to 1080, plan.landscape().first().toProfile().dimensions())
        assertEquals(1080 to 1920, plan.portrait().first().toProfile().dimensions())

    }

    @Test
    fun anEmptyAssignmentIsRefused() {
        val plan = OrientationAssignment.evaluate(emptyList())
        assertFalse(plan.isStartable)
        assertTrue(plan.conflict is Conflict.Empty)
        assertTrue(plan.conflict!!.describe().contains("at least one"))
    }

    @Test
    fun twoPlatformsInOneLaneMustAgreeEvenWithoutTheOtherLane() {
        // One encoder serves the whole lane, so two different resolutions
        // inside it are impossible -- whether or not a second lane exists.
        val plan = OrientationAssignment.evaluate(
            listOf(
                a("youtube", "YouTube", Lane.LANDSCAPE, "1440p", 60),
                a("default", "Custom RTMP", Lane.LANDSCAPE, "1080p", 30)
            )
        )
        assertFalse(plan.isStartable)
        assertTrue(plan.conflict is Conflict.SameOutputTwice)
        assertTrue(plan.conflict!!.describe().contains("disagree"))
    }

    @Test
    fun theDuplicateIsReportedBeforeTheOutputClash() {
        // The more actionable fact comes first.
        val plan = OrientationAssignment.evaluate(
            listOf(
                a("youtube", "YouTube", Lane.LANDSCAPE, "1080p", 30),
                a("youtube", "YouTube", Lane.PORTRAIT, "1080p", 30)
            )
        )
        assertTrue(plan.conflict is Conflict.DuplicatePlatform)
    }

    // ---- transitions ------------------------------------------------

    @Test
    fun movingAPlatformBetweenLanesReversesTheAssignment() {
        var assignments = OrientationAssignment.defaultAssignment(
            listOf("youtube" to "YouTube", "default" to "Custom RTMP"),
            quality = "1440p",
            fps = 60
        )
        assertTrue(assignments.all { it.lane == Lane.LANDSCAPE })

        assignments = OrientationAssignment.moveTo(assignments, "default", Lane.PORTRAIT)
        assertEquals(
            Lane.PORTRAIT,
            assignments.first { it.destinationId == "default" }.lane
        )
        assertEquals(
            "the other platform must not move",
            Lane.LANDSCAPE,
            assignments.first { it.destinationId == "youtube" }.lane
        )
    }

    @Test
    fun movingToPortraitSwitchesToFILLBecauseCroppingBeatsLetterboxing() {
        val assignments = OrientationAssignment.defaultAssignment(
            listOf("youtube" to "YouTube"),
            quality = "1080p",
            fps = 30
        )
        val moved = OrientationAssignment.moveTo(assignments, "youtube", Lane.PORTRAIT)
        assertEquals(ScalingMode.FILL, moved.single().scaling)

        val back = OrientationAssignment.moveTo(moved, "youtube", Lane.LANDSCAPE)
        assertEquals(ScalingMode.FIT, back.single().scaling)
    }

    @Test
    fun laneOutputCanBeChangedWithoutTouchingTheOtherLane() {
        var assignments = listOf(
            a("youtube", "YouTube", Lane.LANDSCAPE, "1440p", 60),
            a("default", "Custom RTMP", Lane.PORTRAIT, "1080p", 30)
        )
        assignments = OrientationAssignment.setLaneOutput(
            assignments, Lane.PORTRAIT, quality = "720p", fps = 30
        )
        assertEquals("720p", assignments.first { it.lane == Lane.PORTRAIT }.quality)
        assertEquals("1440p", assignments.first { it.lane == Lane.LANDSCAPE }.quality)
        assertTrue("still startable", OrientationAssignment.evaluate(assignments).isStartable)
    }

    @Test
    fun changingOneLaneToMatchRungKeepsDifferentOrientationsStartable() {
        var assignments = listOf(
            a("youtube", "YouTube", Lane.LANDSCAPE, "1440p", 60),
            a("default", "Custom RTMP", Lane.PORTRAIT, "1080p", 30)
        )
        assignments = OrientationAssignment.setLaneOutput(
            assignments, Lane.PORTRAIT, quality = "1440p", fps = 60
        )
        val plan = OrientationAssignment.evaluate(assignments)
        assertTrue("different orientations still need different canvases", plan.isStartable)
        assertTrue(plan.usesBothOrientations)
    }

    // ---- conversion to the real pipeline ---------------------------

    @Test
    fun anAssignmentConvertsToTheRealDestinationProfile() {
        val landscape = a("youtube", "YouTube", Lane.LANDSCAPE, "1440p", 60).toProfile()
        assertEquals(OutputOrientation.LANDSCAPE, landscape.orientation)
        assertEquals("1440p", landscape.quality)

        val portrait = a("default", "Custom RTMP", Lane.PORTRAIT, "1080p", 30).toProfile()
        assertEquals(OutputOrientation.PORTRAIT, portrait.orientation)
        assertEquals(ScalingMode.FILL, portrait.scaling)
        assertEquals(1080 to 1920, portrait.dimensions())
    }

    @Test
    fun thePlanDescriptionNeverContainsAUrlOrKey() {
        val plan = OrientationAssignment.evaluate(
            listOf(
                a("youtube", "YouTube", Lane.LANDSCAPE, "1440p", 60),
                a("default", "Custom RTMP", Lane.PORTRAIT, "1080p", 30)
            )
        )
        val text = plan.describe()
        assertFalse(text.contains("rtmp://"))
        assertFalse(text.contains("key"))
        assertTrue(text.contains("YouTube"))
        assertTrue(text.contains("Landscape"))
    }

    @Test
    fun aStartablePlanDescribesItsOutputs() {
        val plan = OrientationAssignment.evaluate(
            listOf(a("youtube", "YouTube", Lane.LANDSCAPE))
        )
        assertNull(plan.conflict)
        assertEquals("YouTube Landscape 1440p@60", plan.describe())
    }

    @Test
    fun aRefusedPlanDescribesTheReasonInsteadOfItsOutputs() {
        val plan = OrientationAssignment.evaluate(
            listOf(
                a("youtube", "YouTube", Lane.LANDSCAPE),
                a("youtube", "YouTube", Lane.PORTRAIT)
            )
        )
        val text = plan.describe()
        assertTrue(text.contains("both"))
        assertFalse("must not list outputs instead of explaining", text.contains("1440p@60"))
    }

    // ---- the default keeps today's behaviour -----------------------

    @Test
    fun theDefaultPlacementIsAllLandscapeSoNothingChangesForExistingUsers() {
        val assignments = OrientationAssignment.defaultAssignment(
            listOf("youtube" to "YouTube", "default" to "Custom RTMP"),
            quality = "1440p",
            fps = 60
        )
        val plan = OrientationAssignment.evaluate(assignments)
        assertTrue(plan.isStartable)
        assertFalse("one lane, one encoder", plan.usesBothOrientations)
        assertEquals(2, plan.landscape().size)
        assertEquals(OutputOrientation.LANDSCAPE, assignments.first().toProfile().orientation)
        assertEquals(ScalingMode.FIT, assignments.first().scaling)
    }

    // ---- the lanes drive the real pipeline -------------------------

    @Test
    fun aValidAssignmentSetProducesTheProfilesTheEncoderWillUse() {
        val assignments = listOf(
            a("youtube", "YouTube", Lane.LANDSCAPE, "1440p", 60),
            a("default", "Custom RTMP", Lane.PORTRAIT, "1080p", 30)
        )
        val profiles = OrientationAssignment.toProfiles(assignments)

        assertEquals(2, profiles.size)
        assertEquals(
            OutputOrientation.LANDSCAPE,
            profiles.getValue("youtube").orientation
        )
        assertEquals(
            OutputOrientation.PORTRAIT,
            profiles.getValue("default").orientation
        )
        // The real dimensions, not a label: 2560x1440 and 1080x1920.
        assertEquals(2560 to 1440, profiles.getValue("youtube").dimensions())
        assertEquals(1080 to 1920, profiles.getValue("default").dimensions())
    }

    @Test
    fun aReversedAssignmentProducesTheReversedProfiles() {
        val assignments = listOf(
            a("youtube", "YouTube", Lane.PORTRAIT, "1080p", 30),
            a("default", "Custom RTMP", Lane.LANDSCAPE, "1440p", 60)
        )
        val profiles = OrientationAssignment.toProfiles(assignments)
        assertEquals(1080 to 1920, profiles.getValue("youtube").dimensions())
        assertEquals(2560 to 1440, profiles.getValue("default").dimensions())
    }

    @Test
    fun aRefusedAssignmentSetProducesNoProfilesAtAll() {
        // A refused combination must not be able to reach the encoder.
        val duplicated = listOf(
            a("youtube", "YouTube", Lane.LANDSCAPE),
            a("youtube", "YouTube", Lane.PORTRAIT)
        )
        assertTrue(OrientationAssignment.toProfiles(duplicated).isEmpty())

        val clashing = listOf(
            a("youtube", "YouTube", Lane.LANDSCAPE, "1080p", 30),
            a("default", "Custom RTMP", Lane.LANDSCAPE, "720p", 30)
        )
        assertTrue(OrientationAssignment.toProfiles(clashing).isEmpty())

        val differentCanvases = listOf(
            a("youtube", "YouTube", Lane.LANDSCAPE, "720p", 30),
            a("default", "Custom RTMP", Lane.PORTRAIT, "720p", 30)
        )
        assertEquals(2, OrientationAssignment.toProfiles(differentCanvases).size)

        assertTrue(OrientationAssignment.toProfiles(emptyList()).isEmpty())
    }

    @Test
    fun laneMembershipDecidesIndependenceNotThePlatformId() {
        // One lane with both platforms: one shared encode.
        val oneLane = listOf(
            a("youtube", "YouTube", Lane.LANDSCAPE, "1440p", 60),
            a("default", "Custom RTMP", Lane.LANDSCAPE, "1440p", 60)
        )
        val sharedProfiles = OrientationAssignment.toProfiles(oneLane)
        assertEquals(
            sharedProfiles.getValue("youtube"),
            sharedProfiles.getValue("default")
        )

        // Two lanes: different profiles.
        val twoLanes = listOf(
            a("youtube", "YouTube", Lane.LANDSCAPE, "1440p", 60),
            a("default", "Custom RTMP", Lane.PORTRAIT, "1080p", 30)
        )
        val splitProfiles = OrientationAssignment.toProfiles(twoLanes)
        assertTrue(
            splitProfiles.getValue("youtube") != splitProfiles.getValue("default")
        )
    }

    @Test
    fun endpointConfigurationTravelsWithEachAssignment() {
        val assignments = listOf(
            a("youtube", "YouTube", Lane.LANDSCAPE, "1440p", 60),
            a("default", "Custom RTMP", Lane.PORTRAIT, "1080p", 30)
        )
        val requested = OrientationAssignment.toRequested(
            assignments,
            endpointsConfigured = setOf("youtube")
        )
        assertEquals(2, requested.size)
        assertTrue(requested.first { it.destinationId == "youtube" }.endpointConfigured)
        assertFalse(
            "an unconfigured endpoint must not be reported as configured",
            requested.first { it.destinationId == "default" }.endpointConfigured
        )
    }
}
