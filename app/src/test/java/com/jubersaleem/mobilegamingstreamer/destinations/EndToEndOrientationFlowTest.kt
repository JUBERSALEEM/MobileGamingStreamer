package com.jubersaleem.mobilegamingstreamer.destinations

import com.jubersaleem.mobilegamingstreamer.capture.DestinationRouting
import com.jubersaleem.mobilegamingstreamer.destinations.OrientationAssignment.Lane
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 5 regression: the whole seam, not each link.
 *
 * Every stage of the orientation path has its own unit tests, and they all
 * pass. What none of them proves is that the orientation the user picks on
 * the stream page is the orientation the service actually decodes — a
 * mismatch anywhere in
 *
 *     lane assignment -> profiles -> routing -> plan v2 wire -> service decode
 *
 * would leave two destinations both receiving the same shape while every
 * individual unit test stayed green. That is precisely the class of bug
 * that "a green build is not a working stream" is about, so it gets its
 * own test.
 */
class EndToEndOrientationFlowTest {

    private val youtubeKey = "rtmp://a.rtmp.youtube.com/live2/yt-secret-1111"
    private val rtmpKey = "rtmp://live.example.com/app/rtmp-secret-2222"
    private val endpoints = setOf("youtube", "default")

    /** The full path, exactly as GO LIVE composes it. */
    private fun flow(assignments: List<OrientationAssignment.Assignment>): DestinationPlanCodec.Decoded? {
        // 1. The lanes produce the profiles the encoder will be built for.
        val profiles = OrientationAssignment.toProfiles(assignments)
        if (profiles.isEmpty()) return null

        // 2. The same assignments become the routing request.
        val requested = OrientationAssignment.toRequested(assignments, endpoints)

        // 3. Routing decides shared vs independent (all-or-nothing).
        val routed = DestinationRouting.route(requested)
        if (!routed.isStartable) return null

        // 4. Routing's decision becomes the wire plan, with endpoints.
        val urls = mapOf("youtube" to youtubeKey, "default" to rtmpKey)
        val bound = routed.bound.map { item ->
            DestinationPlanCodec.BoundOutput(
                destinationId = item.destinationId,
                profile = item.profile,
                independent = item.route == DestinationRouting.Route.INDEPENDENT_PIPELINE,
                url = urls.getValue(item.destinationId)
            )
        }
        val plan = DestinationPlanCodec.build(
            bound,
            labels = requested.associate { it.destinationId to it.label }
        )

        // 5. It crosses the process boundary as a string.
        return DestinationPlanCodec.decode(DestinationPlanCodec.encode(plan))
    }

    // ---- the scenarios that matter --------------------------------

    @Test
    fun youTubeLandscapeAndRtmpPortraitSurviveTheWholePathAsDifferentOrientations() {
        val decoded = flow(
            listOf(
                OrientationAssignment.Assignment(
                    "youtube", "YouTube", Lane.LANDSCAPE, "1440p", 60
                ),
                OrientationAssignment.Assignment(
                    "default", "Custom RTMP", Lane.PORTRAIT, "1080p", 30
                )
            )
        )
        assertNotNull("the path must not drop a valid dual plan", decoded)
        assertEquals(2, decoded!!.entries.size)

        val yt = decoded.entries.first { it.destinationId == "youtube" }
        val rtmp = decoded.entries.first { it.destinationId == "default" }

        // Different orientations, which is the entire point.
        assertEquals("LANDSCAPE", yt.orientation)
        assertEquals("PORTRAIT", rtmp.orientation)
        assertEquals(2560 to 1440, yt.dimensions())
        assertEquals(1080 to 1920, rtmp.dimensions())

        // And both routed to their OWN encoder.
        assertEquals(DestinationPlanCodec.Route.PIPELINE, yt.route)
        assertEquals(DestinationPlanCodec.Route.PIPELINE, rtmp.route)
        assertEquals(2, decoded.pipelineEntries.size)
    }

    @Test
    fun theReversedAssignmentSurvivesJustAsWell() {
        // YouTube portrait, RTMP landscape: neither platform owns a lane.
        val decoded = flow(
            listOf(
                OrientationAssignment.Assignment(
                    "youtube", "YouTube", Lane.PORTRAIT, "1080p", 30
                ),
                OrientationAssignment.Assignment(
                    "default", "Custom RTMP", Lane.LANDSCAPE, "1440p", 60
                )
            )
        )
        assertNotNull(decoded)
        val yt = decoded!!.entries.first { it.destinationId == "youtube" }
        val rtmp = decoded.entries.first { it.destinationId == "default" }
        assertEquals("PORTRAIT", yt.orientation)
        assertEquals("LANDSCAPE", rtmp.orientation)
        assertEquals(1080 to 1920, yt.dimensions())
        assertEquals(2560 to 1440, rtmp.dimensions())
    }

    @Test
    fun bothInOneLaneStayOnTheSharedEncoderThroughTheWholePath() {
        // The compatibility guarantee: one lane still means one encode,
        // even with two destinations.
        val decoded = flow(
            listOf(
                OrientationAssignment.Assignment(
                    "youtube", "YouTube", Lane.LANDSCAPE, "1440p", 60
                ),
                OrientationAssignment.Assignment(
                    "default", "Custom RTMP", Lane.LANDSCAPE, "1440p", 60
                )
            )
        )
        assertNotNull(decoded)
        assertEquals(2, decoded!!.entries.size)
        assertTrue(
            "nothing may claim its own encoder on the shared path",
            decoded.pipelineEntries.isEmpty()
        )
        assertEquals(2, decoded.sharedEntries.size)
        assertEquals("LANDSCAPE", decoded.sharedEntries[0].orientation)
        assertEquals("LANDSCAPE", decoded.sharedEntries[1].orientation)
        assertEquals(2560 to 1440, decoded.sharedProfile()!!.dimensions())
    }

    @Test
    fun aSingleDestinationIsAlwaysSharedWhichIsTheBackwardCompatibilityPromise() {
        val decoded = flow(
            listOf(
                OrientationAssignment.Assignment(
                    "youtube", "YouTube", Lane.LANDSCAPE, "1080p", 30
                )
            )
        )
        assertNotNull(decoded)
        assertEquals(1, decoded!!.entries.size)
        assertEquals(
            "one destination must never take the independent path",
            DestinationPlanCodec.Route.SHARED,
            decoded.entries.single().route
        )
        assertTrue(decoded.pipelineEntries.isEmpty())
    }

    @Test
    fun aSinglePortraitDestinationStillDrivesAPortraitEncode() {
        // Backward compatible does not mean "landscape only".
        val decoded = flow(
            listOf(
                OrientationAssignment.Assignment(
                    "default", "Custom RTMP", Lane.PORTRAIT, "1080p", 30
                )
            )
        )
        assertNotNull(decoded)
        assertEquals("PORTRAIT", decoded!!.entries.single().orientation)
        assertEquals(1080 to 1920, decoded.entries.single().dimensions())
    }

    // ---- refusals must not reach the service ----------------------

    @Test
    fun aDuplicatePlatformNeverProducesAPlanAtAll() {
        val decoded = flow(
            listOf(
                OrientationAssignment.Assignment("youtube", "YouTube", Lane.LANDSCAPE, "1440p", 60),
                OrientationAssignment.Assignment("youtube", "YouTube", Lane.PORTRAIT, "1080p", 30)
            )
        )
        assertNull("a refused set must not reach the service", decoded)
    }

    @Test
    fun aMissingEndpointStopsThePathAtRouting() {
        // The user selected a destination whose endpoint is not configured.
        val assignments = listOf(
            OrientationAssignment.Assignment("youtube", "YouTube", Lane.LANDSCAPE, "1440p", 60),
            OrientationAssignment.Assignment("default", "Custom RTMP", Lane.PORTRAIT, "1080p", 30)
        )
        val requested = OrientationAssignment.toRequested(
            assignments,
            endpointsConfigured = setOf("youtube") // RTMP has no endpoint
        )
        val routed = DestinationRouting.route(requested)
        assertFalse("must refuse rather than silently drop an output", routed.isStartable)
        assertTrue(routed.refusal is DestinationRouting.Refusal.MissingEndpoint)
    }

    @Test
    fun anEmptySelectionProducesNothing() {
        assertNull(flow(emptyList()))
    }

    // ---- the plan must stay honest about what it carries ----------

    @Test
    fun theDecodedPlanReportsTheRealDimensionsItWillEncode() {
        val decoded = flow(
            listOf(
                OrientationAssignment.Assignment("youtube", "YouTube", Lane.LANDSCAPE, "720p", 60),
                OrientationAssignment.Assignment("default", "Custom RTMP", Lane.PORTRAIT, "720p", 30)
            )
        )
        assertNotNull(decoded)
        assertEquals(1280 to 720, decoded!!.entries.first { it.destinationId == "youtube" }.dimensions())
        assertEquals(720 to 1280, decoded.entries.first { it.destinationId == "default" }.dimensions())
    }

    @Test
    fun theDecodedPlanKeepsEachDestinationsOwnFrameRate() {
        val decoded = flow(
            listOf(
                OrientationAssignment.Assignment("youtube", "YouTube", Lane.LANDSCAPE, "1440p", 60),
                OrientationAssignment.Assignment("default", "Custom RTMP", Lane.PORTRAIT, "1080p", 30)
            )
        )
        assertNotNull(decoded)
        assertEquals(60, decoded!!.entries.first { it.destinationId == "youtube" }.fps)
        assertEquals(30, decoded.entries.first { it.destinationId == "default" }.fps)
    }

    @Test
    fun noStageOfThePathLeaksAStreamKeyIntoALoggableString() {
        val assignments = listOf(
            OrientationAssignment.Assignment("youtube", "YouTube", Lane.LANDSCAPE, "1440p", 60),
            OrientationAssignment.Assignment("default", "Custom RTMP", Lane.PORTRAIT, "1080p", 30)
        )
        val decoded = flow(assignments)

        val loggable = buildString {
            append(assignments.joinToString { it.describe() })
            append(' ')
            append(OrientationAssignment.evaluate(assignments).describe())
            append(' ')
            decoded?.let {
                append(it.describeSafe())
                append(' ')
                append(it.entries.joinToString { e -> e.describeSafe() })
            }
        }
        assertFalse("no YouTube key", loggable.contains("yt-secret-1111"))
        assertFalse("no RTMP key", loggable.contains("rtmp-secret-2222"))
        assertFalse("no URL at all", loggable.contains("rtmp://"))
    }
}
