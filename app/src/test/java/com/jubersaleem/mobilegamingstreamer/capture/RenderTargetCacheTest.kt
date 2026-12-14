package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

class RenderTargetCacheTest {
    @Test fun sameSizeIsReusedResizeDisposesOnceAndKeepsSibling() {
        val disposed = mutableListOf<Int>(); val cache = RenderTargetCache<Int> { disposed.add(it) }
        assertEquals(1, cache.get("preview:blur", 640, 360) { 1 })
        assertEquals(1, cache.get("preview:blur", 640, 360) { 99 })
        cache.get("stream:blur", 1920, 1080) { 2 }
        assertEquals(3, cache.get("preview:blur", 800, 450) { 3 })
        assertEquals(listOf(1), disposed)
        cache.releaseOutput("preview")
        assertEquals(listOf(1, 3), disposed)
        assertEquals(2, cache.get("stream:blur", 1920, 1080) { 99 })
        cache.clear(); cache.clear()
        assertEquals(listOf(1, 3, 2), disposed)
    }
    @Test fun failedResizeDoesNotKeepDisposedTarget() {
        val disposed = mutableListOf<Int>(); val cache = RenderTargetCache<Int> { disposed.add(it) }
        cache.get("x", 2, 2) { 7 }
        try { cache.get("x", 3, 3) { error("allocation failed") }; fail("expected failure") } catch (_: IllegalStateException) {}
        assertEquals(8, cache.get("x", 2, 2) { 8 })
        cache.clear(); assertEquals(listOf(7, 8), disposed)
    }
    @Test fun removalIsIdempotentAndPrefixDoesNotTouchOtherOutput() {
        val disposed = mutableListOf<Int>(); val cache = RenderTargetCache<Int> { disposed.add(it) }
        cache.get("a:out", 1, 1) { 1 }; cache.get("ab:out", 1, 1) { 2 }
        cache.releaseOutput("a"); cache.releaseOutput("a"); assertEquals(listOf(1), disposed)
        cache.remove("ab:out"); cache.remove("ab:out"); assertEquals(listOf(1, 2), disposed)
    }
}
