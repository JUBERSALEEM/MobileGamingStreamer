package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unified-destination regression: one shared [StreamDestination] model,
 * an honest GO LIVE gate, and selection persistence that never touches
 * chat authorization. YouTube stays unstreamable (chat-only link) so
 * the gate must block it even when the account is connected.
 */
class StreamDestinationTest {

    @Test fun manualValidationMirrorsTheGate() {
        assertEquals(
            ManualRtmpStatus.MISSING_SERVER,
            StreamDestinationPolicy.manualStatus("", hasKey = true)
        )
        assertEquals(
            ManualRtmpStatus.INVALID_SERVER,
            StreamDestinationPolicy.manualStatus("https://stream.example.com/live", hasKey = true)
        )
        assertEquals(
            ManualRtmpStatus.MISSING_KEY,
            StreamDestinationPolicy.manualStatus("rtmp://a.rtmp.youtube.com/live2", hasKey = false)
        )
        assertEquals(
            ManualRtmpStatus.CONFIGURED,
            StreamDestinationPolicy.manualStatus(" rtmp://a.rtmp.youtube.com/live2 ", hasKey = true)
        )
    }

    @Test fun gateBlocksNone() {
        assertEquals(
            "Select a streaming destination first.",
            StreamDestinationPolicy.goLiveBlockReason(
                StreamDestination.NONE,
                ManualRtmpStatus.CONFIGURED
            )
        )
    }

    @Test fun gateAlwaysBlocksYouTubeEvenWhenConnected() {
        // The gate takes no linkage flag at all: a linked YouTube
        // account is a chat grant, never a broadcast capability.
        val reason = StreamDestinationPolicy.goLiveBlockReason(
            StreamDestination.YOUTUBE,
            ManualRtmpStatus.CONFIGURED
        )
        assertNotNull(reason)
        assertTrue(reason!!.contains("Manual RTMP"))
    }

    @Test fun gateBlocksIncompleteManualWithHonestReasons() {
        assertEquals(
            "Enter your RTMP server URL before going live.",
            StreamDestinationPolicy.goLiveBlockReason(
                StreamDestination.MANUAL_RTMP,
                ManualRtmpStatus.MISSING_SERVER
            )
        )
        assertTrue(
            StreamDestinationPolicy.goLiveBlockReason(
                StreamDestination.MANUAL_RTMP,
                ManualRtmpStatus.INVALID_SERVER
            )!!.startsWith("Enter a valid RTMP server URL")
        )
        assertEquals(
            "Enter your stream key before going live.",
            StreamDestinationPolicy.goLiveBlockReason(
                StreamDestination.MANUAL_RTMP,
                ManualRtmpStatus.MISSING_KEY
            )
        )
    }

    @Test fun gateAllowsConfiguredManual() {
        assertNull(
            StreamDestinationPolicy.goLiveBlockReason(
                StreamDestination.MANUAL_RTMP,
                ManualRtmpStatus.CONFIGURED
            )
        )
    }

    @Test fun gateIsPureAndNeverSwitchesSelection() {
        // The gate takes no store and returns only a message: calling it
        // cannot persist or change anything, so a blocked start can never
        // silently switch the destination.
        val first = StreamDestinationPolicy.goLiveBlockReason(
            StreamDestination.MANUAL_RTMP,
            ManualRtmpStatus.MISSING_KEY
        )
        val second = StreamDestinationPolicy.goLiveBlockReason(
            StreamDestination.MANUAL_RTMP,
            ManualRtmpStatus.MISSING_KEY
        )
        assertEquals(first, second)
    }

    @Test fun defaultSelectionKeepsWorkingManualSetups() {
        assertEquals(
            StreamDestination.MANUAL_RTMP,
            StreamDestinationPolicy.defaultSelection(manualConfigured = true)
        )
        assertEquals(
            StreamDestination.NONE,
            StreamDestinationPolicy.defaultSelection(manualConfigured = false)
        )
    }

    @Test fun parseSelectionRejectsUnknownValues() {
        assertEquals(
            StreamDestination.MANUAL_RTMP,
            StreamDestinationPolicy.parseSelection("MANUAL_RTMP")
        )
        assertNull(StreamDestinationPolicy.parseSelection(null))
        assertNull(StreamDestinationPolicy.parseSelection(""))
        assertNull(StreamDestinationPolicy.parseSelection("TWITCH"))
        assertNull(StreamDestinationPolicy.parseSelection("manual_rtmp"))
    }

    @Test fun describeSelectionLabelsEveryState() {
        assertEquals(
            "No destination selected",
            StreamDestinationPolicy.describeSelection(
                StreamDestination.NONE,
                ManualRtmpStatus.MISSING_KEY,
                youTubeConnected = false
            )
        )
        assertEquals(
            "YouTube — Connected (chat only; streaming not available)",
            StreamDestinationPolicy.describeSelection(
                StreamDestination.YOUTUBE,
                ManualRtmpStatus.CONFIGURED,
                youTubeConnected = true
            )
        )
        assertEquals(
            "YouTube — Not connected",
            StreamDestinationPolicy.describeSelection(
                StreamDestination.YOUTUBE,
                ManualRtmpStatus.CONFIGURED,
                youTubeConnected = false
            )
        )
        assertEquals(
            "Manual RTMP — Configured",
            StreamDestinationPolicy.describeSelection(
                StreamDestination.MANUAL_RTMP,
                ManualRtmpStatus.CONFIGURED,
                youTubeConnected = false
            )
        )
        assertEquals(
            "Manual RTMP — Needs setup",
            StreamDestinationPolicy.describeSelection(
                StreamDestination.MANUAL_RTMP,
                ManualRtmpStatus.MISSING_SERVER,
                youTubeConnected = false
            )
        )
    }

    @Test fun prefsRoundTripWithoutTouchingChatState() {
        // The destination store holds only the selection + server: no
        // chat tokens, grants, or provider flags pass through it, so
        // unlinking chat can never erase the manual RTMP setup.
        val prefs: DestinationPrefs = MapDestinationPrefs()
        assertNull(prefs.selected())
        assertNull(prefs.savedServer())
        prefs.setSelected(StreamDestination.MANUAL_RTMP.name)
        prefs.setSavedServer("rtmp://a.rtmp.youtube.com/live2")
        assertEquals(
            StreamDestination.MANUAL_RTMP,
            StreamDestinationPolicy.parseSelection(prefs.selected())
        )
        assertEquals("rtmp://a.rtmp.youtube.com/live2", prefs.savedServer())
    }
}
