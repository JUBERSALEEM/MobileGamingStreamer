package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation
import com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 2 acceptance: the independent-output CONTRACT.
 *
 * What this proves without hardware: the engine mode is chosen from real
 * profiles, independent pipelines really are independent, one failing
 * cannot stop the other, and an unsupportable request is refused with a
 * reason rather than silently downgraded.
 *
 * What it does NOT prove: that two hardware encoders can run at once on
 * the S25 Ultra. That stays NOT VERIFIED until a device test.
 */
class DualOutputPipelineTest {

    private fun landscape1440() = DestinationProfile(
        orientation = OutputOrientation.LANDSCAPE,
        quality = "1440p",
        fps = 60
    )

    private fun portrait1080() = DestinationProfile(
        orientation = OutputOrientation.PORTRAIT,
        quality = "1080p",
        fps = 60,
        scaling = ScalingMode.FILL
    )

    private fun assignment(
        id: String,
        label: String = id,
        profile: DestinationProfile
    ) = DualOutputPlan.Assignment(id, label, profile)

    // ---- engine mode selection --------------------------------------

    @Test
    fun oneDestinationUsesTheProvenSharedPath() {
        val decision = DualOutputPlan.decide(
            listOf(assignment("youtube", "YouTube", landscape1440()))
        ).getOrThrow()
        assertEquals(DualOutputPlan.EngineMode.SHARED_ENCODER, decision.mode)
        assertFalse(decision.isDual)
        assertEquals(landscape1440(), decision.sharedProfile)
    }

    @Test
    fun identicalProfilesStayOnTheSharedPath() {
        // This is the regression guard: the path that already works must
        // not be replaced by the new engine just because two
        // destinations are selected.
        val decision = DualOutputPlan.decide(
            listOf(
                assignment("youtube", "YouTube", landscape1440()),
                assignment("default", "Manual RTMP", landscape1440())
            )
        ).getOrThrow()
        assertEquals(DualOutputPlan.EngineMode.SHARED_ENCODER, decision.mode)
        assertEquals(1, DualOutputPlan.pipelinesOf(decision).size)
    }

    @Test
    fun landscapeAndPortraitSelectTheDualPipeline() {
        val decision = DualOutputPlan.decide(
            listOf(
                assignment("youtube", "YouTube", landscape1440()),
                assignment("default", "Custom RTMP", portrait1080())
            )
        ).getOrThrow()
        assertEquals(DualOutputPlan.EngineMode.DUAL_PIPELINE, decision.mode)
        assertTrue(decision.isDual)
        assertEquals("each pipeline owns its own profile", null, decision.sharedProfile)
        assertEquals(2, DualOutputPlan.pipelinesOf(decision).size)
    }

    @Test
    fun eachPipelineGetsItsOwnRealDimensionsAndOrientation() {
        val decision = DualOutputPlan.decide(
            listOf(
                assignment("youtube", "YouTube", landscape1440()),
                assignment("default", "Custom RTMP", portrait1080())
            )
        ).getOrThrow()
        val pipelines = DualOutputPlan.pipelinesOf(decision)
        val byId = pipelines.associateBy { it.destinationId }

        val yt = byId.getValue("youtube")
        assertEquals(2560 to 1440, yt.dimensions())
        assertEquals("LANDSCAPE", yt.orientationWord())

        val rtmp = byId.getValue("default")
        assertEquals(1080 to 1920, rtmp.dimensions())
        assertEquals("PORTRAIT", rtmp.orientationWord())

        // Genuinely different, not a label.
        assertFalse(yt.dimensions() == rtmp.dimensions())
    }

    @Test
    fun theAssignmentCanBeReversedEitherWay() {
        // YouTube portrait + RTMP landscape is equally valid: the engine
        // must not assume YouTube is the landscape one.
        val reversed = DualOutputPlan.decide(
            listOf(
                assignment("youtube", "YouTube", portrait1080()),
                assignment("default", "Custom RTMP", landscape1440())
            )
        ).getOrThrow()
        assertEquals(DualOutputPlan.EngineMode.DUAL_PIPELINE, reversed.mode)
        val byId = DualOutputPlan.pipelinesOf(reversed).associateBy { it.destinationId }
        assertEquals(1080 to 1920, byId.getValue("youtube").dimensions())
        assertEquals(2560 to 1440, byId.getValue("default").dimensions())
        assertEquals("PORTRAIT", byId.getValue("youtube").orientationWord())
        assertEquals("LANDSCAPE", byId.getValue("default").orientationWord())
    }

    @Test
    fun sameSizeButDifferentFramingIsNotSilentlyShared() {
        // Both ask for 1440p60 landscape, but one wants the whole frame and
        // the other wants a filled crop. One encoder cannot produce both, so
        // they must NOT be reported as a shared encode. Each gets its own
        // pipeline, so each keeps its own framing.
        val fitted = landscape1440()
        val filled = landscape1440().copy(scaling = ScalingMode.FILL)
        assertFalse(DualOutputPlan.sameRendering(fitted, filled))

        val result = DualOutputPlan.decide(
            listOf(
                assignment("youtube", "YouTube", fitted),
                assignment("default", "Backup", filled)
            )
        )
        val decision = result.getOrThrow()
        assertEquals(DualOutputPlan.EngineMode.DUAL_PIPELINE, decision.mode)
        val byId = DualOutputPlan.pipelinesOf(decision).associateBy { it.destinationId }
        assertEquals(ScalingMode.FILL, byId.getValue("default").profile.scaling)
        assertEquals(ScalingMode.FIT, byId.getValue("youtube").profile.scaling)
    }

    @Test
    fun theSameFramingDifferenceAcrossTwoLayoutsIsAllowed() {
        // Different framing in DIFFERENT layouts is fine: each layout has
        // its own encoder, so nothing has to be discarded.
        val landscape = landscape1440()
        val portraitFilled = portrait1080().copy(scaling = ScalingMode.CROP)
        val decision = DualOutputPlan.decide(
            listOf(
                assignment("youtube", "YouTube", landscape),
                assignment("default", "Backup", portraitFilled)
            )
        ).getOrThrow()
        assertEquals(DualOutputPlan.EngineMode.DUAL_PIPELINE, decision.mode)
        assertEquals(2, DualOutputPlan.pipelinesOf(decision).size)
    }

    @Test
    fun aDifferentCropPositionIsAlsoNotSilentlyShared() {
        val centered = landscape1440()
        val panned = landscape1440().copy(cropPanPercent = 60)
        assertFalse(DualOutputPlan.sameRendering(centered, panned))
    }

    @Test
    fun identicalFramingStillCountsAsShared() {
        // The stricter rule must not make ordinary identical profiles
        // look different, or every session would jump to dual mode.
        assertTrue(DualOutputPlan.sameRendering(landscape1440(), landscape1440()))
        assertTrue(
            DualOutputPlan.sameRendering(
                portrait1080(),
                portrait1080().copy(fps = 60)
            )
        )
    }

    // ---- refusal instead of silent downgrade ------------------------

    @Test
    fun twoDifferentOutputsInTheSameLayoutGetTheirOwnPipelines() {
        // Orientation does not decide independence. Each distinct output is
        // its own pipeline, and nothing is silently merged onto one encoder.
        val other = DestinationProfile(
            orientation = OutputOrientation.LANDSCAPE,
            quality = "1080p",
            fps = 30
        )
        val result = DualOutputPlan.decide(
            listOf(
                assignment("youtube", "YouTube", landscape1440()),
                assignment("default", "Backup", other)
            )
        )
        val decision = result.getOrThrow()
        assertEquals(DualOutputPlan.EngineMode.DUAL_PIPELINE, decision.mode)
        val byId = DualOutputPlan.pipelinesOf(decision).associateBy { it.destinationId }
        assertEquals(landscape1440(), byId.getValue("youtube").profile)
        assertEquals(other, byId.getValue("default").profile)
    }

    @Test
    fun anInvalidProfileIsRefusedAndNamed() {
        val result = DualOutputPlan.decide(
            listOf(assignment("youtube", "YouTube", landscape1440().copy(quality = "2160p")))
        )
        assertTrue(result.isFailure)
        val msg = result.exceptionOrNull()!!.message.orEmpty()
        assertTrue(msg.contains("YouTube"))
        assertTrue(msg.contains("resolution"))
    }

    @Test
    fun noDestinationsIsRefused() {
        assertTrue(DualOutputPlan.decide(emptyList()).isFailure)
    }

    @Test
    fun threeDistinctOutputsExceedTheTwoLayoutsAndAreRefused() {
        val third = DestinationProfile(
            orientation = OutputOrientation.PORTRAIT,
            quality = "720p",
            fps = 30
        )
        val result = DualOutputPlan.decide(
            listOf(
                assignment("youtube", "YouTube", landscape1440()),
                assignment("default", "Portrait A", portrait1080()),
                assignment("d2", "Portrait B", third)
            )
        )
        assertTrue(result.isFailure)
        val msg = result.exceptionOrNull()!!.message.orEmpty()
        assertTrue(msg.contains("independent encoder", ignoreCase = true))
    }

    // ---- lifecycle independence ------------------------------------

    private fun set(): PipelineSet = PipelineSet(
        listOf(
            PipelineLifecycle("landscape"),
            PipelineLifecycle("portrait")
        )
    )

    @Test
    fun startingOnePipelineDoesNotStartTheOther() {
        val after = set().start("landscape")
        assertEquals(PipelineState.STARTING, after.byId("landscape")!!.state)
        assertEquals(PipelineState.IDLE, after.byId("portrait")!!.state)
    }

    @Test
    fun onePipelineFailingLeavesTheOtherLive() {
        var set = set().startAll()
        set = set.onConnected("landscape").onMediaSent("landscape").onConnected("portrait").onMediaSent("portrait")
        assertEquals(PipelineState.LIVE, set.byId("landscape")!!.state)
        assertEquals(PipelineState.LIVE, set.byId("portrait")!!.state)

        set = set.fail("portrait", FailureReason.TRANSPORT_FAILED)

        assertEquals(PipelineState.FAILED, set.byId("portrait")!!.state)
        assertEquals(FailureReason.TRANSPORT_FAILED, set.byId("portrait")!!.failure)
        // The critical assertion: the survivor is untouched.
        assertEquals(PipelineState.LIVE, set.byId("landscape")!!.state)
        assertNull(set.byId("landscape")!!.failure)
        assertTrue(set.anyLive)
        assertTrue("session must keep running", set.sessionShouldContinue)
        assertFalse(set.allEnded)
    }

    @Test
    fun stoppingOnePipelineDoesNotStopTheOther() {
        var set = set().startAll().onConnected("landscape").onMediaSent("landscape").onConnected("portrait").onMediaSent("portrait")
        set = set.stop("portrait")
        assertEquals(PipelineState.STOPPED, set.byId("portrait")!!.state)
        assertEquals(PipelineState.LIVE, set.byId("landscape")!!.state)
        assertTrue(set.sessionShouldContinue)
    }

    @Test
    fun onePipelineCanReconnectWhileTheOtherStaysLive() {
        var set = set().startAll().onConnected("landscape").onMediaSent("landscape").onConnected("portrait").onMediaSent("portrait")
        set = set.fail("portrait", FailureReason.TRANSPORT_FAILED)
        set = set.start("portrait")            // retry
        assertEquals(PipelineState.STARTING, set.byId("portrait")!!.state)
        assertEquals(PipelineState.LIVE, set.byId("landscape")!!.state)
        set = set.onConnected("portrait").onMediaSent("portrait")
        assertEquals(PipelineState.LIVE, set.byId("portrait")!!.state)
        assertEquals(PipelineState.LIVE, set.byId("landscape")!!.state)
        // A restart is counted, for honest telemetry.
        assertEquals(2, set.byId("portrait")!!.startAttempts)
    }

    @Test
    fun theSessionEndsOnlyWhenNoPipelineIsLeft() {
        var set = set().startAll().onConnected("landscape").onMediaSent("landscape").onConnected("portrait").onMediaSent("portrait")
        set = set.fail("portrait", FailureReason.TRANSPORT_FAILED)
        assertFalse("one failure must not end the session", set.allEnded)
        set = set.fail("landscape", FailureReason.CAPTURE_LOST)
        assertTrue(set.allEnded)
        assertFalse(set.sessionShouldContinue)
    }

    @Test
    fun aLateCallbackFromAStoppedPipelineCannotResurrectItAsFailed() {
        // A stopped pipeline's socket may still fire a failure. Reporting
        // that as a fault would misdescribe a deliberate stop.
        var set = set().startAll().onConnected("landscape").onMediaSent("landscape")
        set = set.stop("landscape")
        set = set.fail("landscape", FailureReason.TRANSPORT_FAILED)
        assertEquals(PipelineState.STOPPED, set.byId("landscape")!!.state)
        assertNull(set.byId("landscape")!!.failure)
    }

    @Test
    fun pipelineCommandsOnAnUnknownIdAreIgnored() {
        val set = set()
        assertEquals(set, set.start("nope"))
        assertEquals(set, set.stop("nope"))
        assertEquals(set, set.fail("nope", FailureReason.INTERNAL))
    }

    @Test
    fun describeReportsEachOutputHonestly() {
        var set = set().startAll().onConnected("landscape").onMediaSent("landscape").onConnected("portrait").onMediaSent("portrait")
        set = set.fail("portrait", FailureReason.ENCODER_UNAVAILABLE)
        val line = set.describe()
        assertTrue(line.contains("landscape: live"))
        assertTrue(line.contains("portrait: failed"))
        assertTrue(line.contains("encoder"))
        // Never leaks a URL/key (there are none in the model at all).
        assertFalse(line.contains("rtmp"))
    }

    @Test
    fun duplicatePipelineIdsAreRejected() {
        var threw = false
        try {
            PipelineSet(listOf(PipelineLifecycle("x"), PipelineLifecycle("x")))
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    // ---- reporting ------------------------------------------------

    @Test
    fun theDecisionDescribesIndependentEncodersOnlyWhenItReallyIsDual() {
        val dual = DualOutputPlan.decide(
            listOf(
                assignment("youtube", "YouTube", landscape1440()),
                assignment("default", "Custom RTMP", portrait1080())
            )
        ).getOrThrow()
        val line = dual.describe()
        assertTrue(line.contains("independent encoders"))
        assertTrue(line.contains("landscape"))
        assertTrue(line.contains("portrait"))
        assertTrue(line.contains("2560x1440"))
        assertTrue(line.contains("1080x1920"))

        val shared = DualOutputPlan.decide(
            listOf(
                assignment("youtube", "YouTube", landscape1440()),
                assignment("default", "Backup", landscape1440())
            )
        ).getOrThrow()
        assertTrue(shared.describe().contains("shared encoder"))
        assertFalse(shared.describe().contains("independent"))
    }

    @Test
    fun aDualDecisionHasOneEncoderPerDestinationNotSharedByProfile() {
        // Identical profiles are not merged onto one encoder by default. In a
        // dual session each destination is its own pipeline, so each has its
        // own encoder and its own socket.
        val decision = DualOutputPlan.decide(
            listOf(
                assignment("youtube", "YouTube", landscape1440()),
                assignment("default", "RTMP", portrait1080())
            )
        ).getOrThrow()
        assertEquals(DualOutputPlan.EngineMode.DUAL_PIPELINE, decision.mode)
        assertEquals(2, DualOutputPlan.pipelinesOf(decision).size)
        assertEquals(
            decision.assignments.map { it.destinationId },
            DualOutputPlan.pipelinesOf(decision).map { it.destinationId }
        )
    }
}
