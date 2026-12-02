package com.jubersaleem.mobilegamingstreamer.sceneengine

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class CaptureEpochTest {
    @Test fun oldFramesAndCleanupCannotOverwriteNewSession() {
        val epochs = CaptureEpoch()
        var picture = ""
        val old = epochs.begin { picture = "old" }
        assertTrue(epochs.publish(old) { picture = "frame1" })
        val next = epochs.begin { picture = "starting2" }
        assertFalse(epochs.publish(old) { picture = "stale" })
        assertFalse(epochs.end(old) { picture = "stopped" })
        assertEquals("starting2", picture)
        assertTrue(epochs.publish(next) { picture = "frame2" })
        assertEquals("frame2", picture)
    }
    @Test fun revokedEpochCannotResurrectFramesAndRepeatedStopIsIdempotent() {
        val epochs = CaptureEpoch(); var frames = 0; var clears = 0
        val token = epochs.begin { }
        repeat(100) { epochs.publish(token) { frames++ } }
        assertTrue(epochs.end(token) { clears++ })
        repeat(100) { assertFalse(epochs.publish(token) { frames++ }) }
        assertFalse(epochs.end(token) { clears++ })
        assertEquals(100, frames); assertEquals(1, clears)
    }
    @Test fun inflightOldPublicationFinishesBeforeNewRegistryReset() {
        val epochs = CaptureEpoch()
        var picture = ""
        val old = epochs.begin { }
        val entered = CountDownLatch(1); val proceed = CountDownLatch(1)
        val resetting = CountDownLatch(1); val reset = CountDownLatch(1)
        val writer = Thread { epochs.publish(old) {
            entered.countDown(); check(proceed.await(3, TimeUnit.SECONDS)); picture = "old frame"
        } }
        writer.start(); assertTrue(entered.await(3, TimeUnit.SECONDS))
        val replacement = Thread { resetting.countDown(); epochs.begin { picture = "new session" }; reset.countDown() }
        replacement.start()
        try {
            assertTrue(resetting.await(3, TimeUnit.SECONDS))
            assertFalse(reset.await(30, TimeUnit.MILLISECONDS))
        } finally { proceed.countDown(); writer.join(3000); replacement.join(3000) }
        assertEquals("new session", picture)
        assertEquals(0L, reset.count)
    }
}
