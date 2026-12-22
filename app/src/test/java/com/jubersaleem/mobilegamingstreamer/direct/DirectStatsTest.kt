package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.HttpTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectStatsTest {
    private class FakeTransport(
        private val code: Int,
        private val body: String,
        private val returnResponse: Boolean = true,
        private val throwsOnGet: Boolean = false
    ) : HttpTransport {
        var getCalls = 0
        override fun wallMs(): Long = 1234L
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? {
            getCalls += 1
            if (throwsOnGet) throw java.io.IOException("simulated transport failure")
            return if (returnResponse) HttpTransport.Result(code, body) else null
        }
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
    fun likeCountIsReadLiveFromTheSamePoll() {
        val t = FakeTransport(
            200,
            """{"items":[{"liveStreamingDetails":{"concurrentViewers":"7"},
               "statistics":{"viewCount":"250","likeCount":"42"}}]}"""
        )
        val out = DirectStats.fetch(t, "tok", "vid") { true } as DirectStats.Outcome.Ok
        assertEquals(42L, out.stats.likes)
        assertEquals(7L, out.stats.concurrentViewers)
        assertEquals(250L, out.stats.totalViews)
    }

    @Test
    fun missingLikeCountIsNullNotZero() {
        val t = FakeTransport(200, """{"items":[{"statistics":{"viewCount":"250"}}]}""")
        val out = DirectStats.fetch(t, "tok", "vid") { true } as DirectStats.Outcome.Ok
        assertNull(out.stats.likes)
    }

    @Test
    fun zeroLikesIsARealValue() {
        val t = FakeTransport(200, """{"items":[{"statistics":{"viewCount":"3","likeCount":"0"}}]}""")
        val out = DirectStats.fetch(t, "tok", "vid") { true } as DirectStats.Outcome.Ok
        assertEquals(0L, out.stats.likes)
    }

    @Test
    fun apiErrorIsUnavailable() {
        val t = FakeTransport(403, """{"error":{"code":403,"message":"forbidden","errors":[{"reason":"forbidden","message":"forbidden"}]}}""")
        val out = DirectStats.fetch(t, "tok", "vid") { true }
        assertTrue(out is DirectStats.Outcome.Unavailable)
    }

    @Test
    fun emptyItemsIsUnavailableAfterObservedHttpResponse() {
        val t = FakeTransport(200, """{"items":[]}""")
        val out = DirectStats.fetch(t, "tok", "vid") { true }
        assertTrue(out is DirectStats.Outcome.Unavailable)
        assertTrue((out as DirectStats.Outcome.Unavailable).responseReceived)
        assertEquals(1, t.getCalls)
    }

    @Test
    fun guardrailRefusalMakesNoAttemptOrReservation() {
        val t = FakeTransport(200, """{"items":[]}""")
        var spendChecks = 0
        val out = DirectStats.fetch(t, "tok", "vid") { spendChecks += 1; false }
        assertTrue(out is DirectStats.Outcome.Unavailable)
        assertEquals(0, t.getCalls)
        assertEquals(1, spendChecks)
        assertEquals(false, (out as DirectStats.Outcome.Unavailable).responseReceived)
        assertEquals(false, out.requestAttempted)
        assertEquals(true, out.localRefusal)
    }

    @Test
    fun sessionFenceRejectedBeforeTransportBoundaryIsNotCountedAsAnAttempt() {
        val t = FakeTransport(200, """{"items":[]}""")
        val ownershipChecks = java.util.concurrent.atomic.AtomicInteger()
        val out = DirectStats.fetch(
            t,
            "tok",
            "vid",
            ownsSession = { ownershipChecks.incrementAndGet() <= 2 },
            spend = { true }
        ) as DirectStats.Outcome.Unavailable

        assertEquals(3, ownershipChecks.get()) // initial, post-reservation, transport preflight
        assertEquals(0, t.getCalls)
        assertEquals(false, out.responseReceived)
        assertEquals(false, out.requestAttempted)
        assertEquals(false, out.localRefusal)
    }

    @Test
    fun ambiguousTransportFailureKeepsAttemptButHasNoObservedResponse() {
        val t = FakeTransport(0, "", returnResponse = false)
        val out = DirectStats.fetch(t, "tok", "vid") { true } as DirectStats.Outcome.Unavailable
        assertEquals(1, t.getCalls)
        assertEquals(false, out.responseReceived)
        assertEquals(true, out.requestAttempted)
    }

    @Test
    fun thrownTransportFailureIsAmbiguousAndNotRefunded() {
        val t = FakeTransport(0, "", throwsOnGet = true)
        val out = DirectStats.fetch(t, "tok", "vid") { true } as DirectStats.Outcome.Unavailable
        assertEquals(1, t.getCalls)
        assertEquals(false, out.responseReceived)
        assertEquals(true, out.requestAttempted)
    }

    @Test
    fun apiErrorCountsAsObservedResponse() {
        val t = FakeTransport(503, """{"error":{"code":503,"message":"backend","errors":[{"reason":"backendError"}]}}""")
        val out = DirectStats.fetch(t, "tok", "vid") { true } as DirectStats.Outcome.Unavailable
        assertEquals(true, out.responseReceived)
    }

    @Test
    fun lateStatsResponseAfterSessionReplacementIsObservedButNotDelivered() {
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val active = java.util.concurrent.atomic.AtomicBoolean(true)
        val result = java.util.concurrent.atomic.AtomicReference<DirectStats.Outcome?>()
        val transport = object : HttpTransport {
            override fun wallMs() = 5_000L
            override fun get(url: String, headers: Map<String, String>): HttpTransport.Result {
                entered.countDown()
                check(release.await(5, java.util.concurrent.TimeUnit.SECONDS))
                return HttpTransport.Result(
                    200,
                    """{"items":[{"liveStreamingDetails":{"concurrentViewers":"999"},"statistics":{"viewCount":"999"}}]}"""
                )
            }
            override fun postForm(url: String, fields: Map<String, String>) = null
            override fun postJson(url: String, headers: Map<String, String>, body: String) = null
        }
        val worker = Thread {
            result.set(DirectStats.fetch(
                transport, "tok", "vid", ownsSession = { active.get() }, spend = { true }
            ))
        }.apply { isDaemon = true; start() }
        assertTrue("videos.list did not enter transport", entered.await(5, java.util.concurrent.TimeUnit.SECONDS))
        active.set(false)
        release.countDown()
        worker.join(5_000L)
        assertTrue("stats worker did not finish", !worker.isAlive)
        val stale = result.get() as DirectStats.Outcome.Unavailable
        assertTrue("the HTTP response is app-observed", stale.responseReceived)
        assertTrue(stale.requestAttempted)
        assertEquals(false, stale.localRefusal)
    }

    /**
     * Part D: the dashboard's duration must come from YouTube's
     * authoritative actualStartTime, not from a local encoder timer.
     */
    @Test
    fun actualStartTimeIsParsedIntoTheStats() {
        val t = FakeTransport(
            200,
            """{"items":[{"liveStreamingDetails":{"concurrentViewers":"5",
               "actualStartTime":"2026-11-24T13:42:05Z"},
               "statistics":{"viewCount":"90"}}]}"""
        )
        val out = DirectStats.fetch(t, "tok", "vid") { true }
        val stats = (out as DirectStats.Outcome.Ok).stats
        assertEquals(
            java.time.Instant.parse("2026-11-24T13:42:05Z").toEpochMilli(),
            stats.actualStartMs
        )
    }

    @Test
    fun aBroadcastThatHasNotStartedReportsNoStartTime() {
        val t = FakeTransport(
            200,
            """{"items":[{"liveStreamingDetails":{"concurrentViewers":"0"}}]}"""
        )
        val stats = (DirectStats.fetch(t, "tok", "vid") { true } as DirectStats.Outcome.Ok).stats
        assertEquals(null, stats.actualStartMs)
    }

    @Test
    fun isoParsingAcceptsTheDocumentedUtcFormsAndRefusesGarbage() {
        val expected = java.time.Instant.parse("2026-11-24T13:42:05Z").toEpochMilli()
        assertEquals(expected, DirectStats.parseIsoUtcMs("2026-11-24T13:42:05Z"))
        assertEquals(expected, DirectStats.parseIsoUtcMs("2026-11-24T13:42:05+00:00"))
        assertEquals(expected, DirectStats.parseIsoUtcMs(" 2026-11-24T13:42:05Z "))
        // A non-UTC offset is still a valid INSTANT and must convert
        // correctly (13:42 at +05:30 is 08:12 UTC).
        assertEquals(
            java.time.Instant.parse("2026-11-24T08:12:05Z").toEpochMilli(),
            DirectStats.parseIsoUtcMs("2026-11-24T13:42:05+05:30")
        )
        // Genuine junk is refused rather than guessed.
        assertEquals(null, DirectStats.parseIsoUtcMs("yesterday"))
        assertEquals(null, DirectStats.parseIsoUtcMs(""))
        assertEquals(null, DirectStats.parseIsoUtcMs(null))
    }
}
