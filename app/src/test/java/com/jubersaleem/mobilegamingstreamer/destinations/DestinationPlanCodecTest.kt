package com.jubersaleem.mobilegamingstreamer.destinations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 3 acceptance: the session plan carries everything the service
 * needs to start the right engine, and never leaks a stream key into a
 * log line.
 */
class DestinationPlanCodecTest {

    private val ytKey = "rtmp://a.rtmp.youtube.com/live2/abcd-1234-efgh-5678"
    private val rtmpKey = "rtmp://live.example.com/app/secret-key-xyz"

    private fun landscapeEntry(url: String = ytKey) = DestinationPlanCodec.Entry(
        destinationId = "youtube",
        label = "YouTube",
        quality = "1440p",
        fps = 60,
        orientation = "LANDSCAPE",
        videoBitrateKbps = 12_000,
        scaling = ScalingMode.FIT,
        cropPanPercent = 0,
        cropTiltPercent = 0,
        route = DestinationPlanCodec.Route.PIPELINE,
        url = url
    )

    private fun portraitEntry(url: String = rtmpKey) = DestinationPlanCodec.Entry(
        destinationId = "default",
        label = "Custom RTMP",
        quality = "1080p",
        fps = 60,
        orientation = "PORTRAIT",
        videoBitrateKbps = 6_000,
        scaling = ScalingMode.FILL,
        cropPanPercent = 25,
        cropTiltPercent = -10,
        route = DestinationPlanCodec.Route.PIPELINE,
        url = url
    )

    // ---- round trip -------------------------------------------------

    @Test
    fun anIndependentDualPlanSurvivesTheRoundTripIntact() {
        val plan = DestinationPlanCodec.Decoded(listOf(landscapeEntry(), portraitEntry()))
        val decoded = DestinationPlanCodec.decode(DestinationPlanCodec.encode(plan))

        assertNotNull(decoded)
        assertEquals(2, decoded!!.entries.size)

        val yt = decoded.entries[0]
        assertEquals("youtube", yt.destinationId)
        assertEquals("1440p", yt.quality)
        assertEquals(60, yt.fps)
        assertEquals("LANDSCAPE", yt.orientation)
        assertEquals(12_000, yt.videoBitrateKbps)
        assertEquals(ScalingMode.FIT, yt.scaling)
        assertEquals(DestinationPlanCodec.Route.PIPELINE, yt.route)
        assertEquals(ytKey, yt.url)

        val rtmp = decoded.entries[1]
        assertEquals("PORTRAIT", rtmp.orientation)
        assertEquals(ScalingMode.FILL, rtmp.scaling)
        assertEquals(25, rtmp.cropPanPercent)
        assertEquals(-10, rtmp.cropTiltPercent)
        assertEquals(rtmpKey, rtmp.url)
    }

    @Test
    fun eachEntryKeepsItsOwnRealDimensions() {
        val plan = DestinationPlanCodec.Decoded(listOf(landscapeEntry(), portraitEntry()))
        val decoded = DestinationPlanCodec.decode(DestinationPlanCodec.encode(plan))!!
        assertEquals(2560 to 1440, decoded.entries[0].dimensions())
        assertEquals(1080 to 1920, decoded.entries[1].dimensions())
    }

    @Test
    fun theRouteIsPreservedBecauseItDecidesWhichEngineStarts() {
        val shared = landscapeEntry().copy(route = DestinationPlanCodec.Route.SHARED)
        val plan = DestinationPlanCodec.Decoded(listOf(shared, portraitEntry()))
        val decoded = DestinationPlanCodec.decode(DestinationPlanCodec.encode(plan))!!
        assertEquals(1, decoded.sharedEntries.size)
        assertEquals(1, decoded.pipelineEntries.size)
        assertEquals("youtube", decoded.sharedEntries.single().destinationId)
        assertEquals("default", decoded.pipelineEntries.single().destinationId)
    }

    @Test
    fun aSharedOnlyPlanReportsTheProfileTheSharedEncoderUses() {
        val a = landscapeEntry().copy(route = DestinationPlanCodec.Route.SHARED)
        val b = portraitEntry().copy(
            destinationId = "default",
            route = DestinationPlanCodec.Route.SHARED
        )
        val plan = DestinationPlanCodec.Decoded(listOf(a, b))
        val decoded = DestinationPlanCodec.decode(DestinationPlanCodec.encode(plan))!!
        val profile = decoded.sharedProfile()
        assertNotNull(profile)
        assertEquals(OutputOrientation.LANDSCAPE, profile!!.orientation)
        assertEquals("1440p", profile.quality)
    }

    // ---- secret safety: the whole point of the overrides ------------

    @Test
    fun describingAnEntryNeverPrintsTheStreamKey() {
        val entry = landscapeEntry()
        val safe = entry.describeSafe()
        assertFalse("must not leak the URL", safe.contains("abcd-1234"))
        assertFalse(safe.contains("rtmp://"))
        assertTrue(safe.contains("YouTube"))
        assertTrue(safe.contains("LANDSCAPE"))
        assertTrue(safe.contains("own encoder"))
    }

    @Test
    fun describingAPlanNeverPrintsAnyStreamKey() {
        val plan = DestinationPlanCodec.Decoded(listOf(landscapeEntry(), portraitEntry()))
        val safe = plan.describeSafe()
        assertFalse(safe.contains("abcd-1234"))
        assertFalse(safe.contains("secret-key-xyz"))
        assertFalse(safe.contains("rtmp://"))
        assertTrue(safe.contains("YouTube"))
        assertTrue(safe.contains("Custom RTMP"))
    }

    @Test
    fun aBoundOutputDoesNotPrintItsUrlInToString() {
        // toString() is what an accidental interpolation in a log would
        // call, so it must be safe by construction.
        val bound = DestinationPlanCodec.BoundOutput(
            destinationId = "youtube",
            profile = DestinationProfile(quality = "1440p", fps = 60),
            independent = true,
            url = ytKey
        )
        val text = bound.toString()
        assertFalse(text.contains("abcd-1234"))
        assertFalse(text.contains("rtmp://"))
        assertTrue(text.contains("youtube"))
    }

    // ---- tolerant decode: corrupt input must not become a wrong plan -

    @Test
    fun anEmptyOrNullPayloadDecodesToNull() {
        assertNull(DestinationPlanCodec.decode(null))
        assertNull(DestinationPlanCodec.decode(""))
        assertNull(DestinationPlanCodec.decode("   "))
    }

    @Test
    fun anUnknownVersionDecodesToNullSoTheCallerFallsBackToScalars() {
        val encoded = DestinationPlanCodec.encode(
            DestinationPlanCodec.Decoded(listOf(landscapeEntry()))
        )
        val v1 = encoded.replaceFirst("v2", "v1")
        assertNull(DestinationPlanCodec.decode(v1))
    }

    @Test
    fun aTruncatedRecordIsDroppedRatherThanHalfRead() {
        val encoded = DestinationPlanCodec.encode(
            DestinationPlanCodec.Decoded(listOf(landscapeEntry(), portraitEntry()))
        )
        val lines = encoded.lines().toMutableList()
        // Simulate an intent-limit truncation of the second record.
        lines[2] = lines[2].substring(0, lines[2].length / 2)
        val decoded = DestinationPlanCodec.decode(lines.joinToString("\n"))
        assertNotNull(decoded)
        assertEquals("the intact record must survive", 1, decoded!!.entries.size)
        assertEquals("youtube", decoded.entries.single().destinationId)
    }

    @Test
    fun aRecordWithAnUnparseableNumberIsDropped() {
        val encoded = DestinationPlanCodec.encode(
            DestinationPlanCodec.Decoded(listOf(landscapeEntry(), portraitEntry()))
        )
        val lines = encoded.lines().toMutableList()
        val parts = lines[2].split("\t").toMutableList()
        parts[3] = "sixty" // fps
        lines[2] = parts.joinToString("\t")
        val decoded = DestinationPlanCodec.decode(lines.joinToString("\n"))
        assertNotNull(decoded)
        assertEquals(1, decoded!!.entries.size)
        assertEquals("youtube", decoded.entries.single().destinationId)
    }

    @Test
    fun anEntryWithoutAnEndpointIsDroppedBecauseItCannotStart() {
        val encoded = DestinationPlanCodec.encode(
            DestinationPlanCodec.Decoded(listOf(landscapeEntry(), portraitEntry()))
        )
        val lines = encoded.lines().toMutableList()
        val parts = lines[2].split("\t").toMutableList()
        parts[10] = "" // url
        lines[2] = parts.joinToString("\t")
        val decoded = DestinationPlanCodec.decode(lines.joinToString("\n"))
        assertNotNull(decoded)
        assertEquals(1, decoded!!.entries.size)
        assertEquals("youtube", decoded.entries.single().destinationId)
    }

    @Test
    fun anUnknownRouteIsDroppedRatherThanGuessed() {
        val encoded = DestinationPlanCodec.encode(
            DestinationPlanCodec.Decoded(listOf(landscapeEntry(), portraitEntry()))
        )
        val lines = encoded.lines().toMutableList()
        val parts = lines[2].split("\t").toMutableList()
        parts[9] = "MAGIC"
        lines[2] = parts.joinToString("\t")
        val decoded = DestinationPlanCodec.decode(lines.joinToString("\n"))
        assertNotNull(decoded)
        assertEquals(1, decoded!!.entries.size)
    }

    @Test
    fun aPlanWhoseEveryRecordDropsDecodesToNullNeverAnEmptyPlan() {
        // "no outputs" must never be expressible as a valid plan: the
        // service would then start a stream with nowhere to send it.
        val encoded = DestinationPlanCodec.encode(
            DestinationPlanCodec.Decoded(listOf(landscapeEntry()))
        )
        val lines = encoded.lines().toMutableList()
        val parts = lines[1].split("\t").toMutableList()
        parts[10] = ""
        lines[1] = parts.joinToString("\t")
        assertNull(DestinationPlanCodec.decode(lines.joinToString("\n")))
    }

    // ---- url handling ----------------------------------------------

    @Test
    fun urlsWithSpecialCharactersSurviveEncoding() {
        val tricky = "rtmp://host/app/key?token=a b&x=1%2B2"
        val plan = DestinationPlanCodec.Decoded(listOf(landscapeEntry(tricky)))
        val decoded = DestinationPlanCodec.decode(DestinationPlanCodec.encode(plan))!!
        assertEquals(tricky, decoded.entries.single().url)
    }

    @Test
    fun labelsWithSpacesAndSymbolsSurvive() {
        val entry = landscapeEntry().copy(label = "My Channel · Main")
        val decoded = DestinationPlanCodec.decode(
            DestinationPlanCodec.encode(DestinationPlanCodec.Decoded(listOf(entry)))
        )!!
        assertEquals("My Channel · Main", decoded.entries.single().label)
    }

    @Test
    fun aBlankLabelFallsBackToTheDestinationId() {
        val encoded = DestinationPlanCodec.encode(
            DestinationPlanCodec.Decoded(listOf(landscapeEntry().copy(label = "")))
        )
        val decoded = DestinationPlanCodec.decode(encoded)!!
        assertEquals("youtube", decoded.entries.single().label)
    }

    // ---- build() from routed destinations --------------------------

    @Test
    fun buildMapsTheRouteToTheIndependentFlag() {
        val bound = listOf(
            DestinationPlanCodec.BoundOutput(
                destinationId = "youtube",
                profile = DestinationProfile(
                    orientation = OutputOrientation.LANDSCAPE,
                    quality = "1440p",
                    fps = 60
                ),
                independent = true,
                url = ytKey
            ),
            DestinationPlanCodec.BoundOutput(
                destinationId = "default",
                profile = DestinationProfile(
                    orientation = OutputOrientation.PORTRAIT,
                    quality = "1080p",
                    fps = 60,
                    scaling = ScalingMode.FILL
                ),
                independent = true,
                url = rtmpKey
            )
        )
        val plan = DestinationPlanCodec.build(
            bound,
            labels = mapOf("youtube" to "YouTube", "default" to "Custom RTMP")
        )
        assertEquals(2, plan.pipelineEntries.size)
        assertEquals("YouTube", plan.entries[0].label)
        assertEquals("Custom RTMP", plan.entries[1].label)
        assertEquals(1080 to 1920, plan.entries[1].dimensions())
    }

    @Test
    fun buildDropsADestinationThatHasNoUrl() {
        val bound = listOf(
            DestinationPlanCodec.BoundOutput(
                destinationId = "youtube",
                profile = DestinationProfile(quality = "1440p", fps = 60),
                independent = false,
                url = ytKey
            ),
            DestinationPlanCodec.BoundOutput(
                destinationId = "default",
                profile = DestinationProfile(quality = "1080p", fps = 30),
                independent = false,
                url = ""
            )
        )
        val plan = DestinationPlanCodec.build(bound)
        assertEquals(1, plan.entries.size)
        assertEquals("youtube", plan.entries.single().destinationId)
    }

    @Test
    fun buildSnapsTheFrameRateLikeTheEncoderDoes() {
        // snapFps is ">= 60 means 60, otherwise 30", so 45 snaps DOWN to
        // 30. Asserting the real ladder rather than assuming half-up.
        assertEquals(30, DestinationProfileRules.snapFps(45))
        assertEquals(30, DestinationProfileRules.snapFps(29))
        assertEquals(30, DestinationProfileRules.snapFps(30))
        assertEquals(60, DestinationProfileRules.snapFps(60))
        assertEquals(60, DestinationProfileRules.snapFps(120))

        val bound = listOf(
            DestinationPlanCodec.BoundOutput(
                destinationId = "youtube",
                profile = DestinationProfile(quality = "1080p", fps = 45),
                independent = false,
                url = ytKey
            )
        )
        val plan = DestinationPlanCodec.build(bound)
        assertEquals(30, plan.entries.single().fps)
    }
}
