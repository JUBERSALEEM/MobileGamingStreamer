package com.jubersaleem.mobilegamingstreamer.destinations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * YouTube Dual-stream preflight and ingest classification.
 *
 * Fixture keys are obviously fake. Assertions never compare against a
 * printed URL, so a failing test cannot leak a real stream key.
 */
class YouTubeDualStreamTest {

    private val directKey = "fake-primary-key-0001"
    private val verticalKey = "fake-second-key-0002"
    private val customKey = "fake-custom-key-0003"

    private val primaryHost = "rtmp://a.rtmp.youtube.com/live2"
    private val backupHost = "rtmp://b.rtmp.youtube.com/live2"
    private val rtmpsHost = "rtmps://a.rtmps.youtube.com:443/live2"

    // The vertical feed's ingest: YouTube's backup RTMPS address. The real URL is
    // user-supplied from Live Control Room; this constant is a fixture only.
    private val verticalHost = "rtmps://b.rtmps.youtube.com:443/live2"

    private fun direct(key: String = directKey) = PlannedEndpoint(
        "YouTube", PlannedEndpoint.Role.DIRECT_YOUTUBE, "$primaryHost/$key"
    )

    private fun vertical(url: String = "$verticalHost/$verticalKey") = PlannedEndpoint(
        "YouTube vertical", PlannedEndpoint.Role.DUAL_VERTICAL, url
    )

    private fun custom(url: String = "rtmp://example.invalid/live/$customKey") = PlannedEndpoint(
        "Custom", PlannedEndpoint.Role.CUSTOM, url
    )

    @Test
    fun directAndDistinctManualKeyMayShareEveryYouTubeHost() {
        for (host in listOf(primaryHost, backupHost, rtmpsHost)) {
            assertNull(YouTubeDualStreamPolicy.preflight(listOf(direct(), custom("$host/$customKey"))))
            val collision = YouTubeDualStreamPolicy.preflight(listOf(direct(), custom("$host/$directKey")))
            assertNotNull(collision)
            assertFalse(collision!!.contains(directKey))
        }
    }

    @Test
    fun dualLiveTransitionWaitsForBothFeedsInEitherOrder() {
        val horizontal = CustomDestinationPolicy.YOUTUBE_ID
        assertFalse(YouTubeDualStreamPolicy.readyForLiveTransition(emptySet(), true))
        assertFalse(YouTubeDualStreamPolicy.readyForLiveTransition(setOf(horizontal), true))
        assertFalse(YouTubeDualStreamPolicy.readyForLiveTransition(setOf("youtube_vertical"), true))
        assertTrue(YouTubeDualStreamPolicy.readyForLiveTransition(setOf(horizontal, "youtube_vertical"), true))
        assertTrue(YouTubeDualStreamPolicy.readyForLiveTransition(setOf(horizontal), false))
    }

    // Item 2: the same key on two YouTube targets is a duplicate, whatever the host form.
    @Test
    fun sameKeyOnTwoYouTubeTargetsIsRefused() {
        val reason = YouTubeDualStreamPolicy.preflight(
            listOf(direct(), custom("$rtmpsHost/$directKey"))
        )
        assertNotNull(reason)
        assertTrue(reason!!.contains("same stream key"))
    }

    // Item 3: a generic Custom RTMP to a non-YouTube server stays allowed next to Direct.
    @Test
    fun customRtmpToOtherServerStaysAllowedWithDirect() {
        assertNull(YouTubeDualStreamPolicy.preflight(listOf(direct(), custom())))
    }

    // Item 4: generic Custom RTMP alone, including a YouTube ingest, keeps working.
    @Test
    fun customRtmpAloneIsUnchanged() {
        assertNull(YouTubeDualStreamPolicy.preflight(listOf(custom())))
        assertNull(YouTubeDualStreamPolicy.preflight(listOf(custom(primaryHost + "/" + customKey))))
    }

    // Item 5: a valid dual setup passes preflight.
    @Test
    fun validDualStreamPasses() {
        assertNull(YouTubeDualStreamPolicy.preflight(listOf(direct(), vertical())))
    }

    // Item 6: the backup ingest is the vertical target (the primary stays with the horizontal feed).
    @Test
    fun backupIngestIsAcceptedAsVertical() {
        assertNull(
            YouTubeDualStreamPolicy.preflight(listOf(direct(), vertical("$backupHost/$verticalKey")))
        )
    }

    @Test
    fun primaryIngestWithDistinctKeyIsAcceptedAsVertical() {
        assertNull(YouTubeDualStreamPolicy.preflight(listOf(direct(), vertical("$rtmpsHost/$verticalKey"))))
    }

    // Item 7: the vertical feed cannot start without the horizontal YouTube feed.
    @Test
    fun verticalWithoutHorizontalIsRefused() {
        val reason = YouTubeDualStreamPolicy.preflight(listOf(vertical()))
        assertNotNull(reason)
        assertTrue(reason!!.contains("horizontal"))
    }

    // Item 8: the vertical feed must have its own key, not the horizontal one.
    @Test
    fun verticalWithHorizontalKeyIsRefused() {
        val reason = YouTubeDualStreamPolicy.preflight(
            listOf(direct(), vertical("$verticalHost/$directKey"))
        )
        assertNotNull(reason)
        assertTrue(reason!!.contains("same stream key"))
    }

    // Item 9: the vertical feed needs a key segment, not only a server.
    @Test
    fun verticalWithoutKeyIsRefused() {
        val reason = YouTubeDualStreamPolicy.preflight(listOf(direct(), vertical(verticalHost)))
        assertNotNull(reason)
        assertTrue(reason!!.contains("second stream key is missing"))
    }

    // Item 10: a non-YouTube URL is not accepted as the vertical feed.
    @Test
    fun nonYouTubeVerticalIsRefused() {
        val reason = YouTubeDualStreamPolicy.preflight(
            listOf(direct(), vertical("rtmp://example.invalid/live/$verticalKey"))
        )
        assertNotNull(reason)
        assertTrue(reason!!.contains("must use the YouTube URL"))
    }

    // Item 11: two verticals are refused.
    @Test
    fun twoVerticalsAreRefused() {
        val second = PlannedEndpoint(
            "Second vertical", PlannedEndpoint.Role.DUAL_VERTICAL, "$verticalHost/fake-third-key-0004"
        )
        val reason = YouTubeDualStreamPolicy.preflight(listOf(direct(), vertical(), second))
        assertNotNull(reason)
        assertTrue(reason!!.contains("Only one"))
    }

    // Item 12: a malformed URL is refused with the destination named.
    @Test
    fun invalidUrlNamesTheDestination() {
        val reason = YouTubeDualStreamPolicy.preflight(listOf(direct(), custom("https://example.invalid/x")))
        assertNotNull(reason)
        assertTrue(reason!!.startsWith("Custom:"))
    }

    // Item 13: classification by host only.
    @Test
    fun classifyDistinguishesPrimaryBackupAndOther() {
        assertEquals(YouTubeIngest.Kind.PRIMARY, YouTubeIngest.classify("$primaryHost/$directKey"))
        assertEquals(YouTubeIngest.Kind.BACKUP, YouTubeIngest.classify("$backupHost/$directKey"))
        assertEquals(YouTubeIngest.Kind.PRIMARY, YouTubeIngest.classify("RTMPS://A.RTMPS.YOUTUBE.COM:443/live2/$directKey"))
        assertEquals(YouTubeIngest.Kind.OTHER_YOUTUBE, YouTubeIngest.classify("rtmp://c.rtmp.youtube.com/live2/$directKey"))
        assertEquals(YouTubeIngest.Kind.NOT_YOUTUBE, YouTubeIngest.classify("rtmp://example.invalid/live/$directKey"))
        assertEquals(YouTubeIngest.Kind.INVALID, YouTubeIngest.classify("https://a.rtmp.youtube.com/live2"))
        assertEquals(YouTubeIngest.Kind.INVALID, YouTubeIngest.classify("rtmp://a.rtmp.youtube.com/live2%2fkey"))
        assertEquals(YouTubeIngest.Kind.INVALID, YouTubeIngest.classify(""))
        assertEquals(YouTubeIngest.Kind.INVALID, YouTubeIngest.classify(null))
    }

    // Item 14: the second key is read from the path, the horizontal key is unaffected.
    @Test
    fun streamKeyComesFromPathSegment() {
        assertEquals(verticalKey, YouTubeIngest.streamKeyOf("$rtmpsHost/$verticalKey"))
        assertEquals("fake key?#", YouTubeIngest.streamKeyOf("$rtmpsHost/fake%20key%3F%23"))
        assertEquals("fake%2Fkey", YouTubeIngest.streamKeyOf("$rtmpsHost/fake%252Fkey"))
        assertNull(YouTubeIngest.streamKeyOf(primaryHost))
        assertNull(YouTubeIngest.streamKeyOf(null))
    }

    // Item 15: the portrait and landscape profiles are the requested sizes, and vertical is never cropped.
    @Test
    fun dualProfilesMatchRequestedGeometry() {
        val horizontal = YouTubeDualStreamPolicy.HORIZONTAL_PROFILE
        val vertical = YouTubeDualStreamPolicy.VERTICAL_PROFILE
        assertNull(DestinationProfileRules.validate(horizontal))
        assertNull(DestinationProfileRules.validate(vertical))
        assertEquals(Pair(2560, 1440), horizontal.dimensions())
        assertEquals(30, horizontal.fps)
        assertEquals(Pair(1440, 2560), vertical.dimensions())
        assertEquals(30, vertical.fps)
        assertEquals(ScalingMode.FIT, vertical.scaling)
    }

    @Test
    fun endpointToStringNeverExposesUrl() {
        val text = vertical().toString()
        assertFalse(text.contains(verticalKey))
        assertTrue(text.contains("<redacted>"))
    }

    @Test
    fun studioSetupStepsCoverTheManualFlow() {
        val steps = YouTubeDualStreamPolicy.STUDIO_SETUP_STEPS.joinToString("\n")
        assertTrue(steps.contains("Encoder"))
        assertTrue(steps.contains("rtmps://"))
        assertTrue(steps.contains("second stream key"))
        assertTrue(steps.contains("before the broadcast starts"))
    }

    @Test
    fun studioSetupStepsStatePrerequisitesForVerticalLayoutEditing() {
        val steps = YouTubeDualStreamPolicy.STUDIO_SETUP_STEPS.joinToString("\n")
        assertTrue(steps.contains("Manage page"))
        assertTrue(steps.contains("Autostart"))
        assertTrue(steps.contains("standard dynamic range"))
    }
}
