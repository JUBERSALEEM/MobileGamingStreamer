package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.HttpTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N6 stats pins: concurrent-vs-cumulative parsing, absent
 * concurrent reads as null (rendered "counting…", never zero),
 * guardrail-first spend, and soft failures that keep the last
 * reading instead of fabricating one.
 */
class DirectStatsTest {
    private class FakeTransport(
        var handler: (url: String) -> HttpTransport.Result? = { null }
    ) : HttpTransport {
        val calls = mutableListOf<String>()
        override fun wallMs(): Long = 9_000L
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? {
            calls.add(url)
            return handler(url)
        }

        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? = null
        override fun postJson(
            url: String,
            headers: Map<String, String>,
            body: String
        ): HttpTransport.Result? = null
    }

    @Test fun parsesConcurrentAndCumulative() {
        val t = FakeTransport {
            HttpTransport.Result(
                200,
                "{\"items\":[{\"id\":\"v\",\"liveStreamingDetails\":" +
                    "{\"concurrentViewers\":\"42\"},\"statistics\":{\"viewCount\":\"137\"}}]}"
            )
        }
        var spent = 0
        val outcome = DirectStats.fetch(t, "tok", "v") { cost -> spent += cost; true }
        val stats = (outcome as DirectStats.Outcome.Ok).stats
        assertEquals(42L, stats.concurrentViewers)
        assertEquals(137L, stats.totalViews)
        assertEquals(9_000L, stats.polledAtMs)
        assertEquals(1, spent)
        assertTrue(t.calls.single().contains("part=liveStreamingDetails,statistics"))
    }

    @Test fun missingConcurrentStaysNullNeverZero() {
        val t = FakeTransport {
            HttpTransport.Result(
                200,
                "{\"items\":[{\"id\":\"v\",\"liveStreamingDetails\":{},\"statistics\":{}}]}"
            )
        }
        val outcome = DirectStats.fetch(t, "tok", "v") { true }
        val stats = (outcome as DirectStats.Outcome.Ok).stats
        assertNull(stats.concurrentViewers)
        assertNull(stats.totalViews)
    }

    @Test fun blankVideoAndSpentGuardrailStaySoft() {
        val t = FakeTransport { HttpTransport.Result(200, "{\"items\":[]}") }
        val blank = DirectStats.fetch(t, "tok", " ") { true }
        assertTrue(blank is DirectStats.Outcome.Unavailable)
        assertTrue(t.calls.isEmpty())
        val guarded = DirectStats.fetch(t, "tok", "v") { false }
        val failure = (guarded as DirectStats.Outcome.Unavailable).failure
        assertEquals(DirectErrors.Kind.QUOTA, failure.kind)
        assertTrue(t.calls.isEmpty())
    }
}
