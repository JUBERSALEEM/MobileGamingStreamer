package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.BroadcastStatusMessages
import com.jubersaleem.mobilegamingstreamer.isStartingBroadcastMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** M4: I-frame window, fallback messaging, STARTING classification. */
class EncoderConfigTest {
    @Test
    fun iframeWindowIsOneToFourWithOneSecondClarityDefault() {
        assertEquals(1, EncoderConfig.DEFAULT_IFRAME_SECONDS)
        assertEquals(listOf(1, 2, 3, 4), EncoderConfig.IFRAME_OPTIONS)
        assertEquals(1, EncoderConfig.iframeOrDefault(0))
        assertEquals(1, EncoderConfig.iframeOrDefault(-5))
        assertEquals(1, EncoderConfig.iframeOrDefault(1))
        assertEquals(4, EncoderConfig.iframeOrDefault(4))
        assertEquals(4, EncoderConfig.iframeOrDefault(99))
    }

    @Test
    fun encoderReadyFormatUnchanged() {
        assertEquals(
            "Encoder ready • 1080p @ 30fps • Connecting…",
            BroadcastStatusMessages.encoderReadyMessage("1080p @ 30fps")
        )
    }

    @Test
    fun fallbackMessageNamesBothProfiles() {
        val line = BroadcastStatusMessages.encoderFallbackMessage("1080p @ 60fps", "1440p @ 60fps")
        assertEquals(
            "Encoder ready • 1080p @ 60fps (fell back from 1440p @ 60fps) • Connecting…",
            line
        )
    }

    @Test
    fun fallbackMessageStillClassifiesAsStarting() {
        assertTrue(
            isStartingBroadcastMessage(
                BroadcastStatusMessages.encoderFallbackMessage("720p @ 30fps", "1440p @ 60fps")
            )
        )
    }
}
