package com.jubersaleem.mobilegamingstreamer.destinations

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the Manual RTMP (Custom RTMP) wiring that the Output Layout page and the
 * Destination Settings toggle read. Before the fix, the page and the toggle read
 * stored records only, so the Manual RTMP row was missing until the user saved,
 * and its toggle stayed disabled. Source-level, so a refactor fails the build.
 */
class CustomRtmpWiringStructureTest {

    private fun src(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $path")
        return file.readText()
    }

    @Test
    fun settingsAndStudioStateReadTheLiveManualRecord() {
        val activity = src("MainActivity.kt")
        assertTrue(activity.contains("customDestinations = liveCustomRecords(),"))
        assertTrue(activity.contains("customDestinationKeys = liveCustomRecords().associate"))
    }

    @Test
    fun streamListShowsEveryLiveRecordWithoutAPlaceholder() {
        val activity = src("MainActivity.kt")
        val start = activity.indexOf("private fun buildOutputLayoutDestinations()")
        assertTrue("destination list builder missing", start > 0)
        val body = activity.substring(start, activity.indexOf("private fun loadStreamingMode", start))
        assertTrue(body.contains("val records = liveCustomRecords()"))
        assertTrue(body.contains("records.forEach { custom ->"))
        // No fake Manual RTMP row: the Stream tab offers ADD when none exist.
        assertFalse(body.contains("records.none { it.id == CustomDestinationPolicy.LEGACY_ID }"))
        assertFalse(body.contains("customDestinations.forEach"))
    }

    @Test
    fun goLiveBlockCheckResolvesTheLiveManualRecord() {
        val activity = src("MainActivity.kt")
        assertTrue(activity.contains("customs = liveCustomRecords(),"))
    }

    @Test
    fun destinationMarksUseSavedEndpointHostInsteadOfCustomNameInitials() {
        val activity = src("MainActivity.kt")
        val start = activity.indexOf("private fun buildOutputLayoutDestinations()")
        assertTrue("destination list builder missing", start > 0)
        val body = activity.substring(start, activity.indexOf("private fun loadStreamingMode", start))
        assertTrue(body.contains(
            "providerIdentity = RtmpProviderResolver.forDestination(custom.id, custom.serverUrl)"
        ))
        assertFalse(body.contains("custom.displayName().take(2).uppercase()"))

        val settings = src("AetherSettingsPage.kt")
        assertTrue(settings.contains("RtmpProviderResolver.forDestination(dest.id, record?.serverUrl)"))
        assertTrue(settings.contains("RtmpProviderResolver.forDestination(record.id, record.serverUrl)"))
        assertTrue(settings.contains("ProviderMark(providerIdentity"))
        assertFalse(settings.contains("name.contains(\"twitch\", true)"))

        val streamPage = src("StreamControlCentre.kt")
        assertTrue(streamPage.contains("ProviderMark(dest.providerIdentity"))
        val marks = src("ProviderMarks.kt")
        assertTrue(marks.contains("painterResource(ProviderMarkAssets.drawable(identity))"))
    }

    @Test
    fun serviceMatchesTheReviewedPlanToBoundedEndpointScalarsBeforeChatBinding() {
        val service = src("capture/RtmpBroadcastService.kt")
        val planCheck = service.indexOf("DestinationPlanCodec.matchesScalarEndpoints(")
        val chatBinding = service.indexOf("ChatManagerHolder.bindChatSessionIfPresent(")

        assertTrue("service plan endpoint comparison missing", planCheck >= 0)
        assertTrue("chat binding missing", chatBinding >= 0)
        assertTrue("plan endpoints must be checked before session side effects", planCheck < chatBinding)
        assertTrue(service.contains("rawStreamUrl.takeIf { it.length <= DestinationPlanCodec.MAX_ENDPOINT_CHARS }"))
        assertTrue(service.contains("suppliedExtraUrls.size > DestinationPlanCodec.MAX_OUTPUTS - 2"))
    }

    @Test
    fun typedManualKeyCountsWithoutRememberKey() {
        val activity = src("MainActivity.kt")
        assertTrue(
            activity.contains(
                "if (id == CustomDestinationPolicy.LEGACY_ID && key.isNotBlank()) return true"
            )
        )
    }
}
