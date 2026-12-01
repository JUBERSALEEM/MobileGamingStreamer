package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionMediaClockTest {
    @Test fun deviceUptimeIsNotSentAsVideoTime() {
        val epoch=7L*24*60*60*1_000_000_000L
        val videoNs=SessionMediaClock.videoPresentationNs(epoch+250_000_000L,epoch,0L)
        assertEquals(250_000L,videoNs/1000L)
        // AAC at the same clock instant subtracts the same epoch in microseconds.
        assertEquals((epoch+250_000_000L)/1000L-epoch/1000L,videoNs/1000L)
    }
    @Test fun outputAndReconnectDoNotRebaseSessionTime() {
        val epoch=9_000_000_000L
        val a=SessionMediaClock.videoPresentationNs(epoch+30_000_000_000L,epoch,0L)
        val b=SessionMediaClock.videoPresentationNs(epoch+30_000_000_000L,epoch,1_000_000L)
        assertEquals(a,b)
        val recovered=SessionMediaClock.videoPresentationNs(epoch+35_000_000_000L,epoch,a)
        assertEquals(35_000_000_000L,recovered)
    }
    @Test fun timestampsRemainStrictlyIncreasing() {
        val first=SessionMediaClock.videoPresentationNs(100L,100L,0L)
        val next=SessionMediaClock.videoPresentationNs(99L,100L,first)
        assertTrue(first>0L)
        assertTrue(next>first)
    }
}
