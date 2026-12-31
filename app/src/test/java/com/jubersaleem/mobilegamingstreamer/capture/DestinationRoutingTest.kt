package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation
import com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 3 acceptance: destination → endpoint → encoder routing.
 *
 * This is where "the selected destination actually drives the pipeline"
 * becomes a checkable claim instead of a UI promise. It also pins the
 * compatibility guarantee that matters most: a single destination must
 * never be routed into the new engine.
 */
class DestinationRoutingTest {

    private fun landscape() = DestinationProfile(
        orientation = OutputOrientation.LANDSCAPE,
        quality = "1440p",
        fps = 60
    )

    private fun portrait() = DestinationProfile(
        orientation = OutputOrientation.PORTRAIT,
        quality = "1080p",
        fps = 60,
        scaling = ScalingMode.FILL
    )

    private fun req(
        id: String,
        label: String = id,
        profile: DestinationProfile,
        endpoint: Boolean = true
    ) = DestinationRouting.Requested(id, label, profile, endpoint)

    // ---- compatibility: the proven path keeps running ----------------

    @Test
    fun aSingleDestinationAlwaysUsesTheSharedEncoder() {
        // The single-destination guarantee: nothing about Phase 3 may push
        // a one-output session into the new engine.
        val routed = DestinationRouting.route(
            listOf(req("youtube", "YouTube", landscape()))
        )
        assertTrue(routed.isStartable)
        assertNull(routed.refusal)
        assertFalse(routed.usesIndependentPipelines)
        assertEquals(
            DestinationRouting.Route.SHARED_ENCODER,
            routed.bound.single().route
        )
    }

    @Test
    fun twoPairedRtmpEndpointsFromOneSessionStillShare() {
        val routed = DestinationRouting.route(
            listOf(
                req("youtube", "YouTube", landscape()),
                req("default", "Backup", landscape())
            )
        )
        assertTrue(routed.isStartable)
        assertFalse(routed.usesIndependentPipelines)
        assertEquals(2, DestinationRouting.sharedOutputs(routed).size)
        assertTrue(DestinationRouting.independentOutputs(routed).isEmpty())
    }

    // ---- the actual feature: independent orientation per destination --

    @Test
    fun youtubeLandscapeAndRtmpPortraitGetIndependentEncoders() {
        val routed = DestinationRouting.route(
            listOf(
                req("youtube", "YouTube", landscape()),
                req("default", "RTMP", portrait())
            )
        )
        assertTrue(routed.isStartable)
        assertTrue(routed.usesIndependentPipelines)

        val independent = DestinationRouting.independentOutputs(routed)
        assertEquals(2, independent.size)

        val byId = independent.associateBy { it.destinationId }
        assertEquals(2560 to 1440, byId.getValue("youtube").dimensions())
        assertEquals("LANDSCAPE", byId.getValue("youtube").orientationWord)
        assertEquals(1080 to 1920, byId.getValue("default").dimensions())
        assertEquals("PORTRAIT", byId.getValue("default").orientationWord)

        // Genuinely different, because they carry different encoders.
        assertFalse(
            byId.getValue("youtube").dimensions() ==
                byId.getValue("default").dimensions()
        )
    }

    @Test
    fun theAssignmentReversesEitherWay() {
        // YouTube portrait + RTMP landscape must work identically: the
        // engine must not hard-code which platform gets which layout.
        val routed = DestinationRouting.route(
            listOf(
                req("youtube", "YouTube", portrait()),
                req("default", "RTMP", landscape())
            )
        )
        assertTrue(routed.usesIndependentPipelines)
        val byId = DestinationRouting.independentOutputs(routed).associateBy { it.destinationId }
        assertEquals(1080 to 1920, byId.getValue("youtube").dimensions())
        assertEquals("PORTRAIT", byId.getValue("youtube").orientationWord)
        assertEquals(2560 to 1440, byId.getValue("default").dimensions())
        assertEquals("LANDSCAPE", byId.getValue("default").orientationWord)
    }

    @Test
    fun independentRoutingPreservesPublishOrderWhenProfilesRepeatNonAdjacently() {
        val landscape = landscape()
        val portrait = portrait()
        val requested = listOf(
            req("a", "A", landscape),
            req("b", "B", portrait),
            req("c", "C", landscape)
        )

        val routed = DestinationRouting.route(requested)

        assertTrue(routed.isStartable)
        assertEquals(listOf("a", "b", "c"), routed.bound.map { it.destinationId })
        assertEquals("a", routed.bound.first { it.destinationId == "c" }.encoderGroupId)
    }

    @Test
    fun repeatedDestinationIdsRefuseAnAmbiguousPlan() {
        val routed = DestinationRouting.route(listOf(
            req("same", "First", landscape()),
            req("same", "Second", portrait())
        ))

        assertFalse(routed.isStartable)
        assertTrue(routed.refusal is DestinationRouting.Refusal.DuplicateDestination)
    }

    @Test
    fun matchingPortraitSubgroupSharesAlongsideIndependentLandscape() {
        val routed = DestinationRouting.route(listOf(req("youtube", "YouTube", landscape()),
            req("default", "RTMP A", portrait()), req("d2", "RTMP B", portrait())))
        assertTrue(routed.isStartable)
        assertNull(routed.refusal)
        assertEquals(3, routed.bound.size)
        assertEquals(2, DestinationRouting.independentOutputs(routed).size)
        assertTrue(routed.bound.all { it.route == DestinationRouting.Route.INDEPENDENT_PIPELINE })
    }

    @Test
    fun aSelectedDestinationWithoutAnEndpointRefusesTheWholeSession() {
        // Silently starting with one fewer output is the exact failure
        // mode this must prevent.
        val routed = DestinationRouting.route(
            listOf(
                req("youtube", "YouTube", landscape()),
                req("default", "RTMP", portrait(), endpoint = false)
            )
        )
        assertFalse(routed.isStartable)
        val message = routed.refusal!!.describe()
        assertTrue(message.contains("RTMP"))
        assertTrue(message.contains("no stream URL"))
    }

    @Test
    fun noDestinationsIsRefused() {
        val routed = DestinationRouting.route(emptyList())
        assertFalse(routed.isStartable)
        assertTrue(routed.refusal!!.describe().contains("at least one"))
    }

    @Test
    fun anInvalidProfileNamesTheDestinationAndTheField() {
        val routed = DestinationRouting.route(
            listOf(req("youtube", "YouTube", landscape().copy(quality = "2160p")))
        )
        assertFalse(routed.isStartable)
        val message = routed.refusal!!.describe()
        assertTrue(message.contains("YouTube"))
        assertTrue(message.contains("resolution"))
    }

    @Test
    fun twoDifferentOutputsOnTheSameLayoutEachGetTheirOwnPipeline() {
        // Landscape 1440p60 and landscape 1080p30 are both LANDSCAPE. Orientation
        // no longer decides independence: each destination keeps its own profile
        // and its own encoder, fed by the one capture owner.
        val youtube = landscape()
        val backup = DestinationProfile(
            orientation = OutputOrientation.LANDSCAPE,
            quality = "1080p",
            fps = 30
        )
        val routed = DestinationRouting.route(
            listOf(
                req("youtube", "YouTube", youtube),
                req("default", "Backup", backup)
            )
        )
        assertTrue(routed.isStartable)
        assertNull(routed.refusal)
        assertTrue(routed.usesIndependentPipelines)
        val byId = routed.bound.associateBy { it.destinationId }
        assertEquals(youtube, byId.getValue("youtube").profile)
        assertEquals(backup, byId.getValue("default").profile)
        assertEquals(2560 to 1440, byId.getValue("youtube").dimensions())
        assertEquals(1920 to 1080, byId.getValue("default").dimensions())
    }

    @Test
    fun portrait1080p60WithPortrait720p30IsIndependentWithEachOwnRate() {
        val first = portrait()
        val second = portrait().copy(quality = "720p", fps = 30)
        val routed = DestinationRouting.route(
            listOf(req("a", "Portrait A", first), req("b", "Portrait B", second))
        )
        assertTrue(routed.isStartable)
        assertTrue(routed.usesIndependentPipelines)
        val byId = routed.bound.associateBy { it.destinationId }
        assertEquals(first, byId.getValue("a").profile)
        assertEquals(second, byId.getValue("b").profile)
        assertEquals(1080 to 1920, byId.getValue("a").dimensions())
        assertEquals(30, byId.getValue("b").profile.fps)
    }

    @Test
    fun aDestinationIsNeverGivenAnotherDestinationsProfile() {
        // Every bound output must carry exactly the profile it asked for.
        val requested = listOf(
            req("youtube", "YouTube", landscape()),
            req("default", "RTMP", portrait())
        )
        val routed = DestinationRouting.route(requested)
        assertTrue(routed.isStartable)
        assertEquals(2, routed.bound.size)
        val asked = requested.associate { it.destinationId to it.profile }
        for (bound in routed.bound) {
            assertEquals("profile swapped for ${bound.label}", asked.getValue(bound.destinationId), bound.profile)
        }
    }

    @Test
    fun moreDistinctOutputsThanTheEngineRunsAreRefusedAndNameTheExtra() {
        val routed = DestinationRouting.route(
            listOf(
                req("youtube", "YouTube", landscape()),
                req("default", "Portrait A", portrait()),
                req("d2", "Portrait B", portrait().copy(quality = "720p", fps = 30))
            )
        )
        assertFalse(routed.isStartable)
        assertTrue(routed.bound.isEmpty())
        val refusal = routed.refusal as DestinationRouting.Refusal.TooManyOutputs
        assertEquals(3, refusal.count)
        assertEquals(DualOutputPlan.MAX_INDEPENDENT_PIPELINES, refusal.max)
        val message = routed.refusal!!.describe()
        // Only the destination over the limit is named as the blocker.
        assertTrue(message.contains("Portrait B"))
        assertFalse(message.contains("YouTube"))
    }

    @Test
    fun ceilingCountsActualEncoderGroupsNotSockets() {
        val routed = DestinationRouting.route(listOf(req("a", "A", landscape()),
            req("b", "B", landscape()), req("c", "C", portrait())))
        assertTrue(routed.isStartable)
        assertEquals(setOf("a","b","c"), routed.bound.map { it.destinationId }.toSet())
        assertEquals(2, DestinationRouting.independentOutputs(routed).size)
    }

    @Test
    fun twoOrientationsIsTheHardCeilingAndItIsReachedExactly() {
        // There are only two orientations and one encoder each, so at most
        // two independent pipelines exist. This pins the boundary: two
        // distinct layouts is allowed, and a third distinct output is
        // impossible to express because it would need a third orientation.
        val twoLayouts = DestinationRouting.route(
            listOf(
                req("a", "A", landscape()),
                req("b", "B", portrait())
            )
        )
        assertTrue(twoLayouts.isStartable)
        assertEquals(2, DestinationRouting.independentOutputs(twoLayouts).size)
        assertEquals(2, DualOutputPlan.MAX_INDEPENDENT_PIPELINES)
    }

    // ---- capability honesty -----------------------------------------

    @Test
    fun aDistinctOutputTheDeviceCannotEncodeIsRefusedByName() {
        // Independence is all-or-nothing. A destination the device cannot
        // encode refuses the WHOLE session, naming it. The session must not
        // quietly start on the shared encoder at another destination's profile.
        val routed = DestinationRouting.route(
            listOf(
                req("youtube", "YouTube", landscape()),
                req("default", "RTMP", portrait())
            ),
            capabilityProbe = { profile -> profile.orientation != OutputOrientation.PORTRAIT }
        )
        assertFalse(routed.isStartable)
        assertTrue(routed.bound.isEmpty())
        assertNull(routed.sharedProfile)
        val refusal = routed.refusal as DestinationRouting.Refusal.UnsupportedOutput
        assertEquals("RTMP", refusal.label)
        assertEquals(1080, refusal.width)
        assertEquals(1920, refusal.height)
        val message = routed.refusal!!.describe()
        assertTrue(message.contains("RTMP"))
        assertTrue(message.contains("1080x1920"))
        assertTrue(message.contains("Nothing was lowered"))
    }

    @Test
    fun unreadableOrThrowingIndependentProbeIsNotReportedUnsupported() {
        val requests = listOf(req("youtube", "YouTube", landscape()), req("default", "RTMP", portrait()))
        for (probe in listOf<(DestinationProfile) -> Boolean?>(
            { profile -> if (profile.orientation == OutputOrientation.PORTRAIT) null else true },
            { profile -> if (profile.orientation == OutputOrientation.PORTRAIT) throw IllegalStateException() else true }
        )) {
            val result = DestinationRouting.route(requests, capabilityProbe = probe)
            assertFalse(result.isStartable)
            assertTrue(result.bound.isEmpty())
            val refusal = result.refusal as DestinationRouting.Refusal.UnverifiedOutput
            assertEquals("RTMP", refusal.label)
            assertTrue(refusal.describe().contains("could not be verified"))
            assertFalse(refusal.describe().contains("cannot encode"))
        }
    }

    @Test
    fun missingEvidenceDoesNotBlockSingleSharedPreparePath() {
        val result = DestinationRouting.route(listOf(req("one", "One", landscape())), capabilityProbe = { null })
        assertTrue(result.isStartable)
        assertEquals(DestinationRouting.Route.SHARED_ENCODER, result.bound.single().route)
    }

    @Test
    fun aRefusedSessionNeverReportsASharedEncoderSizeItDoesNotSend() {
        val routed = DestinationRouting.route(
            listOf(
                req("youtube", "YouTube", landscape()),
                req("default", "RTMP", portrait())
            ),
            capabilityProbe = { profile -> profile.orientation != OutputOrientation.PORTRAIT }
        )
        assertFalse(routed.describe().contains("shared encoder"))
        assertFalse(routed.describe().contains("own encoder"))
    }

    @Test
    fun aDeviceThatSupportsBothOpensBoth() {
        val routed = DestinationRouting.route(
            listOf(
                req("youtube", "YouTube", landscape()),
                req("default", "RTMP", portrait())
            ),
            capabilityProbe = { true }
        )
        assertTrue(routed.usesIndependentPipelines)
        assertEquals(2, DestinationRouting.independentOutputs(routed).size)
    }

    // ---- honest reporting -------------------------------------------

    @Test
    fun theRoutedDescriptionNeverClaimsIndependenceWhenSharing() {
        val shared = DestinationRouting.route(
            listOf(req("youtube", "YouTube", landscape()))
        )
        assertTrue(shared.describe().contains("shared encoder"))
        assertFalse(shared.describe().contains("own encoder"))

        val dual = DestinationRouting.route(
            listOf(
                req("youtube", "YouTube", landscape()),
                req("default", "RTMP", portrait())
            )
        )
        assertEquals(2, dual.describe().split("own encoder").size - 1)
    }

    @Test
    fun descriptionsCarryNoEndpointsOrKeys() {
        // Bound deliberately holds no URL, so this must always hold.
        val routed = DestinationRouting.route(
            listOf(
                req("youtube", "YouTube", landscape()),
                req("default", "RTMP", portrait())
            )
        )
        val text = routed.describe()
        assertFalse(text.contains("rtmp://"))
        assertFalse(text.contains("http"))
        assertFalse(text.contains("key"))
    }

    @Test
    fun sharedProfileIsReportedOnlyWhenSomethingActuallyShares() {
        val dual = DestinationRouting.route(
            listOf(
                req("youtube", "YouTube", landscape()),
                req("default", "RTMP", portrait())
            )
        )
        assertNull(dual.sharedProfile)

        val shared = DestinationRouting.route(
            listOf(req("youtube", "YouTube", landscape()))
        )
        assertEquals(landscape(), shared.sharedProfile)
    }
}
