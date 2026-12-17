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
            "mark = RtmpProviderResolver.forDestination(custom.id, custom.serverUrl).badge"
        ))
        assertFalse(body.contains("custom.displayName().take(2).uppercase()"))

        val settings = src("AetherSettingsPage.kt")
        assertTrue(settings.contains("RtmpProviderResolver.forDestination(dest.id, record?.serverUrl)"))
        assertTrue(settings.contains("RtmpProviderResolver.forDestination(record.id, record.serverUrl)"))
        assertFalse(settings.contains("name.contains(\"twitch\", true)"))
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
