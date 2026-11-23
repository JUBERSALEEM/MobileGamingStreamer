package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Batch 2d: the chat session window assembles purely — a Direct
 * leg or any YouTube ingest URL among the outputs bridges
 * YouTube; anything else parks it.
 */
class ChatSessionModeTest {
    @Test
    fun directLegBridgesYouTubeWithNoUrls() {
        val mode = ChatSessionMode.forSession(
            directLeg = true,
            outputUrls = emptyList(),
            startedWallMs = 123L
        )
        assertTrue(mode.hasYouTubeLeg)
        assertFalse(mode.isCustomOnly)
        assertEquals(0, mode.customOutputCount)
        assertEquals(123L, mode.startedWallMs)
    }

    @Test
    fun manualPrimaryYouTubeIngestBridges() {
        val mode = ChatSessionMode.forSession(
            directLeg = false,
            outputUrls = listOf("rtmp://a.rtmp.youtube.com/live2/key"),
            startedWallMs = 0L
        )
        assertTrue(mode.hasYouTubeLeg)
        assertEquals(0, mode.customOutputCount)
    }

    @Test
    fun backupIngestHostAndSecondaryPositionBridge() {
        val mode = ChatSessionMode.forSession(
            directLeg = false,
            outputUrls = listOf(
                "rtmp://live.twitch.tv/app/key",
                "rtmp://b.rtmp.youtube.com/live2?backup=1"
            ),
            startedWallMs = 0L
        )
        assertTrue(mode.hasYouTubeLeg)
        assertEquals(1, mode.customOutputCount)
    }

    @Test
    fun customOnlyWindowParks() {
        val mode = ChatSessionMode.forSession(
            directLeg = false,
            outputUrls = listOf(
                "rtmp://live.twitch.tv/app/a",
                "rtmps://live.facebook.com:443/rtmp/b"
            ),
            startedWallMs = 7L
        )
        assertFalse(mode.hasYouTubeLeg)
        assertTrue(mode.isCustomOnly)
        assertEquals(2, mode.customOutputCount)
        assertEquals(7L, mode.startedWallMs)
    }

    @Test
    fun sniffToleratesCasePortsAndUserinfo() {
        assertTrue(ChatSessionMode.isYouTubeIngestUrl("RTMP://A.RTMP.YOUTUBE.COM/live2/k"))
        assertTrue(ChatSessionMode.isYouTubeIngestUrl("rtmps://a.rtmp.youtube.com:443/live2/k"))
        assertTrue(ChatSessionMode.isYouTubeIngestUrl("rtmp://user@b.rtmp.youtube.com/live2"))
        assertTrue(ChatSessionMode.isYouTubeIngestUrl("a.rtmp.youtube.com/live2"))
    }

    @Test
    fun sniffRejectsNonIngest() {
        assertFalse(ChatSessionMode.isYouTubeIngestUrl(null))
        assertFalse(ChatSessionMode.isYouTubeIngestUrl(""))
        assertFalse(ChatSessionMode.isYouTubeIngestUrl("   "))
        assertFalse(ChatSessionMode.isYouTubeIngestUrl("not a url at all"))
        assertFalse(ChatSessionMode.isYouTubeIngestUrl("rtmp://live.twitch.tv/app/k"))
        // A watch page is YouTube but not ingest: chat could exist
        // there, but the session does not feed it.
        assertFalse(ChatSessionMode.isYouTubeIngestUrl("https://www.youtube.com/watch?v=x"))
        assertFalse(ChatSessionMode.isYouTubeIngestUrl("https://youtube.com/"))
        // Near-miss hosts must not bridge.
        assertFalse(ChatSessionMode.isYouTubeIngestUrl("rtmp://a.rtmp.youtube.com.evil.com/live2"))
        assertFalse(ChatSessionMode.isYouTubeIngestUrl("rtmp://rtmp.youtube.com.evil.com/live2"))
    }
}
