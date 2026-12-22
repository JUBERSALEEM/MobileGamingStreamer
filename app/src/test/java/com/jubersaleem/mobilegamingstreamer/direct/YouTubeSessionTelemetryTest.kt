package com.jubersaleem.mobilegamingstreamer.direct

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import com.jubersaleem.mobilegamingstreamer.chat.ChatQuotaLedger
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite
import com.jubersaleem.mobilegamingstreamer.direct.YouTubeSessionTelemetry.FailureAction
import org.junit.Test

/**
 * Reliability & quota-optimization task: the session telemetry policies.
 * TEST TYPE: UNIT — pure Kotlin executed on the JVM.
 *
 * Covers: stats polling modes (5 min / 10 min battery saver / manual),
 * failure backoff ≥ 60s, quota-exhaustion slow retry, bounded Studio
 * broadcast discovery (delayed availability, multiple active broadcasts,
 * deterministic pick, retry limits), per-cause failure actions, and the
 * session quota ledger (accepted reservations × documented local estimates).
 */
class YouTubeSessionTelemetryTest {
    @Test fun automaticStatsFitTwentyFourHoursWithoutConsumingTheControlBudget() {
        val polls = 86_400_000L / YouTubeSessionTelemetry.NORMAL_INTERVAL_MS
        assertEquals(288L, polls)
        assertTrue(polls <= DirectQuota.STATS_CAP)
        assertEquals(144L, 86_400_000L / YouTubeSessionTelemetry.SAVER_INTERVAL_MS)
    }


    // ---- Stats polling policy ----

    @Test
    fun theDefaultCadenceIsFiveMinutesAndSaverDoublesIt() {
        assertEquals(
            300_000L,
            YouTubeSessionTelemetry.statsIntervalMs(
                YouTubeSessionTelemetry.StatsMode.NORMAL, 0, false
            )
        )
        assertEquals(
            600_000L,
            YouTubeSessionTelemetry.statsIntervalMs(
                YouTubeSessionTelemetry.StatsMode.BATTERY_SAVER, 0, false
            )
        )
    }

    @Test
    fun manualModeNeverSchedulesAutomaticPolls() {
        assertNull(
            YouTubeSessionTelemetry.statsIntervalMs(
                YouTubeSessionTelemetry.StatsMode.MANUAL, 0, false
            )
        )
    }

    @Test
    fun failuresBackOffNoEarlierThan60Seconds() {
        val interval = YouTubeSessionTelemetry.statsIntervalMs(
            YouTubeSessionTelemetry.StatsMode.NORMAL,
            YouTubeSessionTelemetry.MAX_SOFT_FAILS, false
        )
        assertTrue("backoff ≥ 60s", interval!! >= 60_000L)
        // A couple of failures does NOT trigger the backoff yet.
        val early = YouTubeSessionTelemetry.statsIntervalMs(
            YouTubeSessionTelemetry.StatsMode.NORMAL,
            YouTubeSessionTelemetry.MAX_SOFT_FAILS - 1, false
        )
        assertEquals(300_000L, early)
    }

    @Test
    fun quotaExhaustionSlowsToABoundedRetryEvenInManualMode() {
        val interval = YouTubeSessionTelemetry.statsIntervalMs(
            YouTubeSessionTelemetry.StatsMode.MANUAL, 0, true
        )
        // The spec floor: retry no earlier than 60 s; the policy is kinder.
        assertTrue(interval!! >= 60_000L)
        assertTrue(interval <= YouTubeSessionTelemetry.QUOTA_EXHAUSTED_RETRY_MS)
    }

    @Test
    fun modeEncodingRoundTripsAndUnknownFallsBackToNormal() {
        for (mode in YouTubeSessionTelemetry.StatsMode.entries) {
            assertEquals(mode, YouTubeSessionTelemetry.decodeMode(YouTubeSessionTelemetry.encodeMode(mode)))
        }
        assertEquals(
            YouTubeSessionTelemetry.StatsMode.NORMAL,
            YouTubeSessionTelemetry.decodeMode("garbage")
        )
        assertEquals(
            YouTubeSessionTelemetry.StatsMode.NORMAL,
            YouTubeSessionTelemetry.decodeMode(null)
        )
    }

    // ---- Studio-managed broadcast discovery ----

    @Test
    fun discoveryIsBoundedWithAHonestGiveUp() {
        assertEquals(
            YouTubeSessionTelemetry.DiscoveryAction.WAIT_FIRST,
            YouTubeSessionTelemetry.discoveryDecision(0)
        )
        assertEquals(
            YouTubeSessionTelemetry.DiscoveryAction.DISCOVER,
            YouTubeSessionTelemetry.discoveryDecision(1)
        )
        assertEquals(
            YouTubeSessionTelemetry.DiscoveryAction.DISCOVER,
            YouTubeSessionTelemetry.discoveryDecision(YouTubeSessionTelemetry.DISCOVERY_MAX_ATTEMPTS)
        )
        assertEquals(
            YouTubeSessionTelemetry.DiscoveryAction.GIVE_UP,
            YouTubeSessionTelemetry.discoveryDecision(YouTubeSessionTelemetry.DISCOVERY_MAX_ATTEMPTS + 1)
        )
        assertTrue(
            YouTubeSessionTelemetry.discoveryGiveUpMessage.contains("YouTube Studio")
        )
    }

    @Test
    fun discoveryWaitsForYouTubeToRecognizeTheBroadcast() {
        // The first decision is a WAIT — RTMP connecting does NOT imply
        // an active broadcast exists yet (the documented ingest lag).
        assertTrue(
            YouTubeSessionTelemetry.DISCOVERY_FIRST_DELAY_MS >= 10_000L
        )
    }

    @Test
    fun multipleActiveBroadcastsResolveDeterministically() {
        val a = YouTubeSessionTelemetry.DiscoveredBroadcast(
            broadcastId = "b-two", videoId = null, liveChatId = null,
            lifeCycleStatus = "live", actualStartMs = 2_000L
        )
        val b = YouTubeSessionTelemetry.DiscoveredBroadcast(
            broadcastId = "b-one", videoId = null, liveChatId = null,
            lifeCycleStatus = "live", actualStartMs = 2_000L
        )
        val earliest = YouTubeSessionTelemetry.DiscoveredBroadcast(
            broadcastId = "b-early", videoId = null, liveChatId = null,
            lifeCycleStatus = "live", actualStartMs = 1_000L
        )
        // Same start: lexicographic id decides — every caller picks the same.
        assertEquals("b-one", YouTubeSessionTelemetry.pickBroadcast(listOf(a, b))!!.broadcastId)
        // Earliest start wins.
        assertEquals("b-early", YouTubeSessionTelemetry.pickBroadcast(listOf(a, b, earliest))!!.broadcastId)
        // Completed broadcasts never win.
        val done = YouTubeSessionTelemetry.DiscoveredBroadcast(
            broadcastId = "b-done", videoId = null, liveChatId = null,
            lifeCycleStatus = "complete", actualStartMs = 0L
        )
        assertEquals("b-early", YouTubeSessionTelemetry.pickBroadcast(listOf(done, earliest))!!.broadcastId)
        // Nothing active → null (honest unavailable, never fabricated).
        assertNull(YouTubeSessionTelemetry.pickBroadcast(listOf(done)))
        assertNull(YouTubeSessionTelemetry.pickBroadcast(emptyList()))
    }

    @Test
    fun aMissingVideoIdFallsBackToTheBroadcastIdentity() {
        val discovered = YouTubeSessionTelemetry.DiscoveredBroadcast(
            broadcastId = "abc", videoId = null, liveChatId = null,
            lifeCycleStatus = "live", actualStartMs = null
        )
        assertEquals("abc", discovered.statsVideoId())
        val withVideo = discovered.copy(videoId = "xyz")
        assertEquals("xyz", withVideo.statsVideoId())
    }

    // ---- Per-cause failure handling ----

    @Test
    fun failureCausesStayDistinct() {
        val t = YouTubeSessionTelemetry
        assertEquals(FailureAction.RETRY_WITH_FRESH_TOKEN, t.failureAction(401, "unauthorized"))
        assertEquals(FailureAction.SLOW_RETRY_KEEP_CACHE, t.failureAction(403, "quotaExceeded"))
        assertEquals(FailureAction.STOP_PERMISSIONS, t.failureAction(403, "forbidden"))
        assertEquals(FailureAction.RECOVERY_RETRY, t.failureAction(404, "notFound"))
        assertEquals(FailureAction.KEEP_CACHE_BACKOFF, t.failureAction(0, ""))
        // The messages do not blur the causes.
        assertTrue(t.failureMessage(FailureAction.SLOW_RETRY_KEEP_CACHE).contains("quota"))
        assertTrue(t.failureMessage(FailureAction.STOP_PERMISSIONS).contains("permission"))
        assertFalse(
            t.failureMessage(FailureAction.STOP_PERMISSIONS).contains("quota")
        )
    }

    // ---- Session quota ledger ----

    @Test
    fun theLedgerCountsAttemptReservationsWithDocumentedEstimates() {
        val ledger = YouTubeSessionTelemetry.SessionLedger()
        val now = 1_000L
        ledger.record("videos.list", YouTubeSessionTelemetry.SessionLedger.Costs.VIDEOS_LIST, true, now)
        ledger.record("videos.list", YouTubeSessionTelemetry.SessionLedger.Costs.VIDEOS_LIST, true, now + 1)
        ledger.record("videos.list", YouTubeSessionTelemetry.SessionLedger.Costs.VIDEOS_LIST, false, now + 2)
        ledger.record("liveBroadcasts.list", YouTubeSessionTelemetry.SessionLedger.Costs.LIVE_BROADCASTS_LIST, true, now + 3)
        ledger.record("liveChatMessages.list", YouTubeSessionTelemetry.SessionLedger.Costs.CHAT_LIST, true, now + 4)
        // 3 videos.list (3u) + 1 broadcasts.list (1u) + 1 chat.list (5u) = 9.
        assertEquals(9, ledger.totalUnits())
        assertEquals(5, ledger.totalRequests())
        val stats = ledger.stat("videos.list")!!
        assertEquals(3, stats.requests)
        assertEquals(3, stats.units)
        assertEquals(now + 2, stats.lastFailureMs)
        assertEquals(now + 1, stats.lastSuccessMs)
        assertEquals("YouTube API estimate: ~9 units this session", ledger.toDisplay())
    }

    @Test
    fun localRefusalsAreObservableButNotCountedAsAttemptsOrUnits() {
        val ledger = YouTubeSessionTelemetry.SessionLedger()
        ledger.localRefusal("videos.list")
        val stats = ledger.stat("videos.list")!!
        assertEquals(0, stats.requests)
        assertEquals(0, stats.units)
        assertEquals(1, stats.localRefusals)
        assertEquals(1, ledger.totalLocalRefusals())
        assertEquals(0, ledger.totalRequests())
        assertEquals(0, ledger.totalUnits())
    }

    @Test
    fun anEmptyLedgerHonestyReportsZero() {
        val ledger = YouTubeSessionTelemetry.SessionLedger()
        assertEquals(0, ledger.totalUnits())
        assertEquals(0, ledger.totalRequests())
        assertEquals(0, ledger.totalLocalRefusals())
        assertEquals("YouTube API estimate: ~0 units this session", ledger.toDisplay())
        assertNull(ledger.stat("videos.list"))
    }

    @Test
    fun theDocumentedCostsMatchTheOfficialQuotaTable() {
        // Documented YouTube Data API costs (current Quota Calculator,
        // checked 2026-12-15): list-style reads cost 1 unit,
        // liveChatMessages.list costs 5, and every Live Streaming
        // write — streams.insert, broadcasts.insert/bind/transition —
        // costs ONE unit (the historical 50-unit pricing is retired);
        // videos.update and thumbnails.set keep their separate 50. A
        // change on Google's side must fail HERE, not silently corrupt
        // the counter.
        val c = YouTubeSessionTelemetry.SessionLedger.Costs
        assertEquals(1, c.CHANNELS_LIST)
        assertEquals(1, c.LIVE_BROADCASTS_LIST)
        assertEquals(1, c.LIVE_STREAMS_LIST)
        assertEquals(1, c.VIDEOS_LIST)
        assertEquals(5, c.CHAT_LIST)
        assertEquals(20, c.CHAT_INSERT)
        assertEquals(50, c.VIDEOS_UPDATE)
        assertEquals(50, c.THUMBNAILS_SET)
        assertEquals(1, c.LIVE_STREAMS_INSERT)
        assertEquals(1, c.LIVE_BROADCASTS_INSERT)
        assertEquals(1, c.LIVE_BROADCASTS_BIND)
        assertEquals(1, c.LIVE_BROADCASTS_TRANSITION)
    }

    @Test
    fun theCombinedStatsParseKeepsZeroAndUnavailableDistinct() {
        // DirectStats parses the ONE videos.list answer: a missing
        // concurrentViewers is null (rendered "counting…"), never 0;
        // same for likes/views. Actual execution over the real parser.
        val body = """
            {"items":[{"id":"v1","liveStreamingDetails":{"actualStartTime":
              "2026-11-27T10:00:00Z"},"statistics":{"viewCount":"41","likeCount":"7"}}]}
        """.trimIndent()
        val item = with(JsonLite) { parse(body)?.arr("items")?.firstOrNull() }
        assertNotNull(item)
        val stats = DirectStats.statsFromItem(item!!, 1_000L)
        assertNull("no concurrentViewers key → null (counting…)", stats.concurrentViewers)
        assertEquals(41L, stats.totalViews)
        assertEquals(7L, stats.likes)
        assertNotNull(stats.actualStartMs)
        assertNull("no actualEndTime → still live", stats.actualEndMs)
    }

    // ---- Daily combined estimate (instrumentation audit) ----

    @Test
    fun ledgerEntriesCarryTheirCause() {
        val ledger = YouTubeSessionTelemetry.SessionLedger()
        ledger.record(
            "liveBroadcasts.list", YouTubeSessionTelemetry.SessionLedger.Costs.LIVE_BROADCASTS_LIST,
            true, 1_000L, cause = "studio_discovery"
        )
        ledger.record(
            "videos.list", YouTubeSessionTelemetry.SessionLedger.Costs.VIDEOS_LIST,
            true, 2_000L, cause = "stats_poll"
        )
        ledger.record(
            "videos.list", YouTubeSessionTelemetry.SessionLedger.Costs.VIDEOS_LIST,
            false, 3_000L, cause = "stats_poll"
        )
        assertEquals("studio_discovery", ledger.stat("liveBroadcasts.list")!!.lastCause)
        assertEquals("stats_poll", ledger.stat("videos.list")!!.lastCause)
        // A blank cause never clobbers the last known one.
        ledger.record(
            "videos.list", YouTubeSessionTelemetry.SessionLedger.Costs.VIDEOS_LIST,
            true, 4_000L
        )
        assertEquals("stats_poll", ledger.stat("videos.list")!!.lastCause)
    }

    @Test
    fun theDailyEstimateCombinesAllGuardrailsAndDiscovery() {
        val now = 1_800_000_000_000L
        val today = ChatQuotaLedger.dayKey(now)
        val currentDay = ChatQuotaLedger(dayBucket = today, spentUnits = 300)
        val staleDay = ChatQuotaLedger(dayBucket = today - 1, spentUnits = 9_000)
        // chat 300 + direct control 120 + direct stats 40 + discovery 5 = 465.
        assertEquals(
            465,
            YouTubeSessionTelemetry.combinedDailyUnits(
                chatLedgerEncoded = currentDay.encode(),
                directLedgerEncoded = ChatQuotaLedger(
                    dayBucket = today, spentUnits = 120
                ).encode(),
                nowMs = now,
                discoveryUnits = 5,
                directStatsLedgerEncoded = ChatQuotaLedger(
                    dayBucket = today, spentUnits = 40
                ).encode()
            )
        )
        // A stale (previous-day) bucket contributes ZERO — never a
        // yesterday's spend rolled into today's estimate.
        assertEquals(
            5,
            YouTubeSessionTelemetry.combinedDailyUnits(
                chatLedgerEncoded = staleDay.encode(),
                directLedgerEncoded = staleDay.encode(),
                nowMs = now,
                discoveryUnits = 5
            )
        )
        // Missing/garbled ledgers are honest zeros, not guesses.
        assertEquals(
            7,
            YouTubeSessionTelemetry.combinedDailyUnits(null, "garbage", now, 7)
        )
        assertEquals(
            0,
            YouTubeSessionTelemetry.combinedDailyUnits(null, null, now)
        )
    }
}
