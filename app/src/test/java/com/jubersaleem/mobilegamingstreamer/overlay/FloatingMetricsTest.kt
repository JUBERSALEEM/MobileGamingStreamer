package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FloatingMetricsTest {

    @Test
    fun viewersAreShownOnlyWhileTheBroadcastIsActive() {
        assertEquals("—", FloatingMetrics.viewers(active = false, concurrent = 512L))
        assertEquals("—", FloatingMetrics.viewers(active = true, concurrent = -1L))
        assertEquals("512", FloatingMetrics.viewers(active = true, concurrent = 512L))
        assertEquals("1.2K", FloatingMetrics.viewers(active = true, concurrent = 1_234L))
    }

    @Test
    fun chatIsUnavailableUntilTheFirstMessageArrives() {
        assertEquals("—", FloatingMetrics.chatMessages(null))
        assertEquals("0", FloatingMetrics.chatMessages(0L))
        assertEquals("87", FloatingMetrics.chatMessages(87L))
    }

    @Test
    fun connectedChatWithNoMessagesYetReadsZeroNotUnknown() {
        assertEquals(0L, FloatingMetrics.sessionMessages(chatConnected = true, received = null))
        assertNull(FloatingMetrics.sessionMessages(chatConnected = false, received = null))
        assertEquals(12L, FloatingMetrics.sessionMessages(chatConnected = false, received = 12L))
        assertEquals("0", FloatingMetrics.chatMessages(FloatingMetrics.sessionMessages(true, null)))
        assertEquals("—", FloatingMetrics.chatMessages(FloatingMetrics.sessionMessages(false, null)))
    }

    @Test
    fun durationNeedsAConfirmedLiveStart() {
        assertEquals("—", FloatingMetrics.duration(liveStartMs = null, nowMs = 9_000_000L))
        assertEquals("—", FloatingMetrics.duration(liveStartMs = 0L, nowMs = 9_000_000L))
        assertEquals("01:05", FloatingMetrics.duration(liveStartMs = 1_000_000L, nowMs = 1_065_000L))
        assertEquals("1:02:03", FloatingMetrics.duration(liveStartMs = 1_000L, nowMs = 1_000L + 3_723_000L))
    }

    @Test
    fun resolutionFpsAndBitrateAreUnavailableWhenInactiveOrZero() {
        assertEquals("—", FloatingMetrics.resolution(active = false, label = "1440p"))
        assertEquals("—", FloatingMetrics.resolution(active = true, label = "  "))
        assertEquals("1440p", FloatingMetrics.resolution(active = true, label = "1440p"))

        assertEquals("—", FloatingMetrics.fps(active = true, fps = 0))
        assertEquals("—", FloatingMetrics.fps(active = false, fps = 60))
        assertEquals("60", FloatingMetrics.fps(active = true, fps = 60))

        assertEquals("—", FloatingMetrics.bitrate(active = true, measuredBitsPerSecond = 0L))
        assertEquals("—", FloatingMetrics.bitrate(active = false, measuredBitsPerSecond = 9_000_000L))
        assertEquals("9000 kbps", FloatingMetrics.bitrate(active = true, measuredBitsPerSecond = 9_000_000L))
    }

    @Test
    fun connectionShowsOutputsAndRetriesOrUnavailable() {
        assertEquals("—", FloatingMetrics.connection("", 0, 0))
        assertEquals("YouTube 1440p60 • retries 1/0", FloatingMetrics.connection("YouTube 1440p60", 1, 0))
    }

    @Test
    fun totalViewsIsUnavailableUntilActiveAndSuppliedAndIsNotConcurrentViewers() {
        assertEquals("—", FloatingMetrics.views(active = false, total = 4_000L))
        assertEquals("4K", FloatingMetrics.views(active = true, total = 4_000L))
        // Concurrent and total are separate sources: one never stands in for the other.
        assertEquals("12", FloatingMetrics.viewers(active = true, concurrent = 12L))
    }

    @Test
    fun aPillCountIsTheRealValueOrTheDashNeverZeroByDefault() {
        assertEquals("—", FloatingMetrics.pillCount(null))
        assertEquals("—", FloatingMetrics.pillCount(-1L))
        assertEquals("0", FloatingMetrics.pillCount(0L))
        assertEquals("1.2K", FloatingMetrics.pillCount(1_234L))
    }

    @Test
    fun theStreamTitleIsTheRealTitleOrTheDashNotTheAppName() {
        assertEquals("—", FloatingMetrics.title(""))
        assertEquals("—", FloatingMetrics.title("   "))
        assertEquals("BGMI ranked", FloatingMetrics.title("  BGMI ranked  "))
    }

    @Test
    fun durationIsTheDashBeforeTheLiveStart() {
        assertEquals("—", FloatingMetrics.duration(liveStartMs = null, nowMs = 5_000L))
    }
}
