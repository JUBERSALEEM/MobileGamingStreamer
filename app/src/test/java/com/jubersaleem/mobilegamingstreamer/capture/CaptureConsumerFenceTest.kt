package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class CaptureConsumerFenceTest {
    @Test fun delayedOldQueueNotificationCannotAcquireOrProveNewResize() {
        val fence = CaptureConsumerFence<Any>()
        val old = Any(); val fresh = Any()
        val health = CaptureFrameHealth(0)
        fence.replace(old); assertTrue(health.acquired(1, 0, fence.accepts(old)))
        health.resizing(); fence.replace(null); fence.replace(fresh)
        // The old producer's later callback and advancing timestamp are still stale.
        assertFalse(health.acquired(2, 100, fence.accepts(old)))
        assertTrue(health.acquired(3, 101, fence.accepts(fresh)))
    }
    @Test fun callbackQueuedBeforeReplacementIsRejectedAfterOwnerChanges() {
        val fence = CaptureConsumerFence<Any>(); val old = Any(); val fresh = Any()
        val queued = CountDownLatch(1); val release = CountDownLatch(1)
        var admitted = true
        fence.replace(old)
        val callback = Thread { queued.countDown(); release.await(5, TimeUnit.SECONDS); admitted = fence.accepts(old) }
        callback.start(); assertTrue(queued.await(5, TimeUnit.SECONDS))
        fence.replace(null); fence.replace(fresh); release.countDown(); callback.join(5_000)
        assertFalse(callback.isAlive); assertFalse(admitted); assertTrue(fence.accepts(fresh))
    }
}
