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
    fun eachIndependentOutputIsListedOnceEvenWithSeveralSockets() {
        // YouTube landscape + two RTMP sockets that both want portrait:
        // two encoders, three sockets.
        val routed = DestinationRouting.route(
            listOf(
                req("youtube", "YouTube", landscape()),
                req("default", "RTMP A", portrait()),
                req("d2", "RTMP B", portrait())
            )
        )
        assertTrue(routed.isStartable)
        assertEquals(2, DestinationRouting.independentOutputs(routed).size)
        assertEquals(3, routed.bound.size)
    }

    // ---- refusals: specific, named, never a silent drop --------------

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
    fun twoDifferentOutputsOnTheSameLayoutAreRefusedWithBothNames() {
        val routed = DestinationRouting.route(
            listOf(
                req("youtube", "YouTube", landscape()),
                req("default", "Backup", landscape().copy(scaling = ScalingMode.FILL))
            )
        )
        assertFalse(routed.isStartable)
        val message = routed.refusal!!.describe()
        assertTrue(message.contains("YouTube"))
        assertTrue(message.contains("Backup"))
        assertTrue(message.contains("LANDSCAPE"))
        assertTrue(message.contains("one encoder"))
    }

    @Test
    fun moreDistinctOutputsThanTheEngineOpensAreRefused() {
        val routed = DestinationRouting.route(
            listOf(
                req("youtube", "YouTube", landscape()),
                req("default", "Portrait A", portrait()),
                req("d2", "Portrait B", portrait().copy(quality = "720p", fps = 30))
            )
        )
        assertFalse(routed.isStartable)
        val message = routed.refusal!!.describe()
        // "Portrait A" and "Portrait B" are both on the PORTRAIT layout
        // with different settings, so the layout conflict is the specific,
        // actionable reason -- and it is reported before the generic
        // "too many encoders" ceiling.
        assertTrue(message.contains("Portrait A"))
        assertTrue(message.contains("Portrait B"))
        assertTrue(message.contains("PORTRAIT"))
        assertTrue(message.contains("one encoder"))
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
    fun aDeviceThatRefusesOneSizeFallsBackToTheSharedEncoderForEveryone() {
        // The destination must still stream, and independence is
        // ALL-OR-NOTHING: the two paths have different capture owners, so
        // running one on each would mean two owners of one capture
        // session. The whole session degrades, and says so.
        val routed = DestinationRouting.route(
            listOf(
                req("youtube", "YouTube", landscape()),
                req("default", "RTMP", portrait())
            ),
            capabilityProbe = { profile -> profile.orientation != OutputOrientation.PORTRAIT }
        )
        assertTrue(routed.isStartable)
        assertFalse("must not claim independence", routed.usesIndependentPipelines)
        assertEquals(2, routed.bound.size)
        assertTrue(routed.bound.all { it.route == DestinationRouting.Route.SHARED_ENCODER })
        assertEquals(
            DestinationRouting.Degradation.CapabilityFallback,
            routed.degradation
        )
        assertTrue(routed.degradation!!.describe().contains("independent"))
    }

    @Test
    fun aDegradedSessionReportsTheResolutionItIsReallySending() {
        // The portrait destination asked for 1080x1920 but will really be
        // sent the landscape encode. sharedProfile must report the truth,
        // or the session lies about its own output.
        val routed = DestinationRouting.route(
            listOf(
                req("youtube", "YouTube", landscape()),
                req("default", "RTMP", portrait())
            ),
            capabilityProbe = { profile -> profile.orientation != OutputOrientation.PORTRAIT }
        )
        assertEquals(2560 to 1440, routed.sharedProfile!!.dimensions())

        // And the per-destination line names both what was asked for and
        // what is being sent.
        val rtmp = routed.bound.first { it.destinationId == "default" }
        val line = rtmp.describe()
        assertTrue(line.contains("1080x1920") || line.contains("asked for"))
        assertTrue(line.contains("shared encoder"))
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
