package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileTransactionLineageTest {
    @Test fun requiresFreshCurrentVideoAndAudioForSameDestination() {
        val video = VideoFrameLineage.Match(7, "g", "d", 3, 4, 5, 6, 8, 9, 120, 110, 115, 2)
        val audio = SharedCodecSocketLineage.Match(7, 0, 9, 15, 111, 121, SharedCodecSocketLineage.Media.AUDIO)
        fun check(v: VideoFrameLineage.Match? = video, a: SharedCodecSocketLineage.Match? = audio) =
            ProfileTransactionLineage.fresh(7, "g", "d", 3, 2, 100, 0, true, v, a)
        assertTrue(check())
        assertFalse(check(v = video.copy(captureAcquiredAtMs = 100)))
        assertFalse(check(v = video.copy(encoderGeneration = 1)))
        assertFalse(check(v = video.copy(captureGeneration = 2)))
        assertFalse(check(v = video.copy(destinationId = "other")))
        assertFalse(check(a = null))
        assertFalse(check(a = audio.copy(encodedAtMs = 100)))
        assertFalse(check(a = audio.copy(senderGeneration = 8)))
        assertFalse(check(a = audio.copy(destinationSlot = 1)))
        assertTrue(ProfileTransactionLineage.fresh(7, "g", "d", 3, 2, 100, 0, false, video, null))
    }
}
