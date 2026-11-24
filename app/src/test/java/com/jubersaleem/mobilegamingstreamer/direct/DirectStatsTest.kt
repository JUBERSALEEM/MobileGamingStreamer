package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.HttpTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectStatsTest {
    private class FakeTransport(
        private val code: Int,
        private val body: String
    ) : HttpTransport {
        override fun wallMs(): Long = 1234L
        override fun get(url: String, headers: Map<String, String>) = HttpTransport.Result(code, body)
        override fun postForm(url: String, fields: Map<String, String>) = null
        override fun postJson(url: String, headers: Map<String, String>, body: String) = null
    }

    @Test
    fun zeroViewersIsRealValue() {
        val t = FakeTransport(200, """{"items":[{"liveStreamingDetails":{"concurrentViewers":"0"},"statistics":{"viewCount":"10"}}]}""")
        val out = DirectStats.fetch(t, "tok", "vid") { true }
        assertTrue(out is DirectStats.Outcome.Ok)
        assertEquals(0L, (out as DirectStats.Outcome.Ok).stats.concurrentViewers)
    }

    @Test
    fun oneViewer() {
        val t = FakeTransport(200, """{"items":[{"liveStreamingDetails":{"concurrentViewers":"1"},"statistics":{"viewCount":"5"}}]}""")
        val out = DirectStats.fetch(t, "tok", "vid") { true } as DirectStats.Outcome.Ok
        assertEquals(1L, out.stats.concurrentViewers)
    }

    @Test
    fun multipleViewers() {
        val t = FakeTransport(200, """{"items":[{"liveStreamingDetails":{"concurrentViewers":"25"},"statistics":{"viewCount":"100"}}]}""")
        val out = DirectStats.fetch(t, "tok", "vid") { true } as DirectStats.Outcome.Ok
        assertEquals(25L, out.stats.concurrentViewers)
    }

    @Test
    fun missingConcurrentViewersIsNullNotZero() {
        val t = FakeTransport(200, """{"items":[{"liveStreamingDetails":{},"statistics":{"viewCount":"100"}}]}""")
        val out = DirectStats.fetch(t, "tok", "vid") { true } as DirectStats.Outcome.Ok
        assertNull(out.stats.concurrentViewers)
        assertEquals(100L, out.stats.totalViews)
    }

    @Test
    fun apiErrorIsUnavailable() {
        val t = FakeTransport(403, """{"error":{"code":403,"message":"forbidden","errors":[{"reason":"forbidden","message":"forbidden"}]}}""")
        val out = DirectStats.fetch(t, "tok", "vid") { true }
        assertTrue(out is DirectStats.Outcome.Unavailable)
    }

    @Test
    fun emptyItemsIsUnavailable() {
        val t = FakeTransport(200, """{"items":[]}""")
        val out = DirectStats.fetch(t, "tok", "vid") { true }
        assertTrue(out is DirectStats.Outcome.Unavailable)
    }
}
