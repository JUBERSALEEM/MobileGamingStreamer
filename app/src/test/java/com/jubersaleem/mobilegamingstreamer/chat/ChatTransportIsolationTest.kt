package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.assertTrue
import org.junit.Test

/** Cancellation ownership is provider-scoped and must not cross into Twitch or Direct stats. */
class ChatTransportIsolationTest {
    @Test
    fun androidWiringCreatesDistinctYouTubeAndTwitchTransports() {
        val wiring = source("chat/ChatAndroidWiring.kt")
        assertTrue(wiring.contains("val youtubeTransport = UrlConnectionTransport()"))
        assertTrue(wiring.contains("val twitchTransport = UrlConnectionTransport()"))
        assertTrue(wiring.contains("transport = youtubeTransport"))
        assertTrue(wiring.contains("transport = twitchTransport"))
        assertTrue(!wiring.contains("val transport = UrlConnectionTransport()"))
    }

    @Test
    fun directStatsOwnsAndCancelsItsSeparateTransport() {
        val service = source("capture/RtmpBroadcastService.kt")
        assertTrue(service.contains("private val directStatsTransport = UrlConnectionTransport()"))
        assertTrue(service.contains("directStatsTransport.cancelActiveRequests()"))
        assertTrue(service.contains("directStatsRequestInFlight.compareAndSet(false, true)"))
        assertTrue(service.contains("directStatsTransport, token, videoId"))
    }

    private fun source(path: String): String {
        val candidates = listOf(
            java.io.File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            java.io.File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        return candidates.firstOrNull { it.isFile }?.readText()
            ?: throw AssertionError("missing source: $path")
    }
}
