package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AudioPcmIngressFenceTest {
    @Test fun retiredTokenCannotFeedNewEncoderEvenWithReusedSourceObject() {
        val events = mutableListOf<String>()
        val fence = AudioPcmIngressFence<Any, StringBuilder, String> { encoder, pcm ->
            events.add("$encoder:$pcm")
        }
        val source = Any(); val first = fence.bind(source, StringBuilder("old"))
        assertTrue(fence.submit(source, first, "before"))
        fence.invalidate()
        val second = fence.bind(source, StringBuilder("new"))
        assertFalse(fence.submit(source, first, "late"))
        assertFalse(fence.submit(Any(), second, "wrong source"))
        assertTrue(fence.submit(source, second, "new"))
        assertEquals(listOf("old:before", "new:new"), events)
        fence.invalidate()
        assertFalse(fence.submit(source, second, "after stop"))
    }

    @Test fun invalidationWaitsForEnqueueButNotForSourceShutdown() {
        val entered = CountDownLatch(1); val release = CountDownLatch(1)
        val invalidationDone = CountDownLatch(1)
        val fence = AudioPcmIngressFence<Any, Any, Any> { _, _ ->
            entered.countDown(); check(release.await(2, TimeUnit.SECONDS))
        }
        val source = Any(); val token = fence.bind(source, Any())
        val submitting = Thread { fence.submit(source, token, Any()) }; submitting.start()
        assertTrue(entered.await(2, TimeUnit.SECONDS))
        val invalidating = Thread { fence.invalidate(); invalidationDone.countDown() }; invalidating.start()
        try {
            assertFalse(invalidationDone.await(100, TimeUnit.MILLISECONDS))
        } finally { release.countDown() }
        submitting.join(2_000); invalidating.join(2_000)
        assertTrue(invalidationDone.await(2, TimeUnit.SECONDS))
        assertFalse(fence.submit(source, token, Any()))
    }
}
