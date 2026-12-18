package com.jubersaleem.mobilegamingstreamer.destinations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DestinationPlanBoundsTest {
    private fun bound(id: String, url: String = "rtmp://ingest.example.test/live/$id") =
        DestinationPlanCodec.BoundOutput(
            destinationId = id,
            profile = DestinationProfile(quality = "1080p", fps = 30),
            independent = true,
            url = url
        )

    @Test
    fun tenOutputsFitTheBoundedPlan() {
        val plan = DestinationPlanCodec.build((0 until DestinationPlanCodec.MAX_OUTPUTS).map { index ->
            bound("destination-$index")
        })

        val encoded = DestinationPlanCodec.encode(plan)

        assertTrue(encoded.length <= DestinationPlanCodec.MAX_ENCODED_CHARS)
        assertTrue(DestinationPlanCodec.decode(encoded)?.entries?.size == DestinationPlanCodec.MAX_OUTPUTS)
    }

    @Test(expected = IllegalArgumentException::class)
    fun anEleventhOutputCannotBeBuilt() {
        DestinationPlanCodec.build((0..DestinationPlanCodec.MAX_OUTPUTS).map { index ->
            bound("destination-$index")
        })
    }

    @Test(expected = IllegalArgumentException::class)
    fun anEndpointLongerThanTheUrlBoundCannotBeBuilt() {
        val tooLong = "rtmp://ingest.example.test/live/" +
            "x".repeat(DestinationPlanCodec.MAX_ENDPOINT_CHARS)
        DestinationPlanCodec.build(listOf(bound("large", tooLong)))
    }

    @Test
    fun aZeroBitrateProfileIsResolvedToItsPolicyDefaultBeforeHandoff() {
        val profile = DestinationProfile(quality = "1080p", fps = 30, videoBitrateKbps = 0)
        val plan = DestinationPlanCodec.build(listOf(
            DestinationPlanCodec.BoundOutput("default", profile, independent = true,
                url = "rtmp://ingest.example.test/live/default")
        ))
        val decoded = DestinationPlanCodec.decode(DestinationPlanCodec.encode(plan))!!
        val expected = profile.effectiveVideoBitrateKbps()

        assertEquals(expected, plan.entries.single().videoBitrateKbps)
        assertEquals(expected, decoded.entries.single().videoBitrateKbps)
        assertTrue(expected in DestinationProfileRules.MIN_VIDEO_KBPS..DestinationProfileRules.MAX_VIDEO_KBPS)
    }

    @Test
    fun decoderRejectsAnOversizedWireValueBeforeParsingRows() {
        val oversized = "v3\t1\n" + "x".repeat(DestinationPlanCodec.MAX_ENCODED_CHARS)
        assertNull(DestinationPlanCodec.decode(oversized))
    }

    @Test
    fun planEndpointsMustMatchTheTrimmedScalarAndExtraUrlOrderExactly() {
        val urls = listOf(
            "rtmp://ingest.example.test/live/primary",
            "rtmp://ingest.example.test/live/secondary",
            "rtmps://ingest.example.test:443/live/extra"
        )
        val plan = DestinationPlanCodec.build(urls.mapIndexed { index, url -> bound("output-$index", url) })

        assertTrue(DestinationPlanCodec.matchesScalarEndpoints(
            plan, " ${urls[0]} ", " ${urls[1]} ", listOf(" ${urls[2]} ")
        ))
        assertFalse(DestinationPlanCodec.matchesScalarEndpoints(
            plan, urls[0], urls[1], listOf("rtmp://ingest.example.test/live/wrong")
        ))
        assertFalse(DestinationPlanCodec.matchesScalarEndpoints(
            plan, urls[0], null, listOf(urls[2])
        ))
    }

    @Test
    fun endpointListRejectsMissingMalformedAndExcessExtraScalars() {
        val plan = DestinationPlanCodec.build(listOf(bound("primary")))
        assertFalse(DestinationPlanCodec.matchesScalarEndpoints(plan, "", null, emptyList()))
        assertFalse(DestinationPlanCodec.matchesScalarEndpoints(
            plan, "https://ingest.example.test/live/key", null, emptyList()
        ))
        assertFalse(DestinationPlanCodec.matchesScalarEndpoints(
            plan, "rtmp://ingest.example.test/live/primary", null,
            List(DestinationPlanCodec.MAX_OUTPUTS - 1) { "rtmp://ingest.example.test/live/extra-$it" }
        ))
    }

    @Test
    fun scalarPrimarySecondaryAndExtraUrlsAreIndividuallyLengthBounded() {
        val primary = "rtmp://ingest.example.test/live/primary"
        val secondary = "rtmps://ingest.example.test:443/live/secondary"
        val plan = DestinationPlanCodec.build(listOf(bound("primary", primary), bound("secondary", secondary)))
        val oversized = "rtmp://ingest.example.test/live/" +
            "x".repeat(DestinationPlanCodec.MAX_ENDPOINT_CHARS)

        assertFalse(DestinationPlanCodec.matchesScalarEndpoints(plan, oversized, secondary, emptyList()))
        assertFalse(DestinationPlanCodec.matchesScalarEndpoints(plan, primary, oversized, emptyList()))
        assertFalse(DestinationPlanCodec.matchesScalarEndpoints(plan, primary, secondary, listOf(oversized)))
    }
}
