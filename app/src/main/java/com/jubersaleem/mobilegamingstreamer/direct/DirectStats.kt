package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.HttpTransport
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.arr
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.obj
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.str
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi

/**
 * N6 genuine YouTube live stats (1 documented local estimate per videos.list attempt).
 *
 * Reads `videos.list(part=liveStreamingDetails,statistics)` for the
 * session's video id and reports the two numbers YouTube actually
 * distinguishes:
 *
 * - [Stats.concurrentViewers]: people watching RIGHT NOW (null =
 *   YouTube hasn't published one yet — typical for the first
 *   ~30-60s of a broadcast, and during ingest gaps; rendered as
 *   "counting…", never as zero).
 * - [Stats.totalViews]: cumulative views across the whole video
 *   (null only when the API omits statistics).
 *
 * Honesty rules the callers must keep: concurrent is DELAYED
 * server-side (tens of seconds) and deliberately excludes some
 * views — including, per YouTube's documented behavior, views the
 * platform discounts (repeated refreshes; watching your own stream
 * from the same account does not reliably count). The UI therefore
 * labels the number "watching now (delayed)" with the poll time,
 * and the total "views (cumulative)".
 *
 * Blocking (network); callers poll on a worker at
 * [POLL_INTERVAL_MS] while a YouTube Direct session is live, and
 * spend from the Direct guardrail before every call.
 */
object DirectStats {
    /** Normal cadence: 1 local estimate per five-minute videos.list attempt. */
    const val POLL_INTERVAL_MS = 300_000L
    const val COST = 1

    data class Stats(
        /** Live watchers now (null = not published yet — show "counting…"). */
        val concurrentViewers: Long?,
        /** Cumulative views (null = omitted — show "—"). */
        val totalViews: Long?,
        /** Wall ms of the poll that produced this reading. */
        val polledAtMs: Long,
        /**
         * `liveStreamingDetails.actualStartTime` as epoch millis (null
         * while YouTube has not started the broadcast).
         *
         * This is the AUTHORITATIVE live start: the dashboard's duration
         * must be measured from here, never from the local encoder
         * start. The encoder can be running while the broadcast is
         * still `ready`, in which case a local timer would claim
         * minutes of "live" time that never happened on YouTube.
         */
        val actualStartMs: Long? = null,
        /**
         * `statistics.likeCount` — likes the video has accumulated
         * (null = omitted). YouTube does not publish a live-only like
         * delta; this is the video's running total, refreshed with
         * every poll at no extra quota (same videos.list answer).
         */
        val likes: Long? = null,
        /** `liveStreamingDetails.actualEndTime` (null = still live/unknown). */
        val actualEndMs: Long? = null
    )

    sealed interface Outcome {
        val requestAttempted: Boolean

        data class Ok(val stats: Stats) : Outcome {
            override val requestAttempted: Boolean = true
        }
        /**
         * Soft: keep the last reading. [responseReceived] distinguishes
         * an observed HTTP answer from an ambiguous transport failure;
         * [requestAttempted] distinguishes a local refusal/cancel-before-I/O
         * from a request whose transport outcome is unknown. Neither is a
         * Google quota receipt.
         */
        data class Unavailable(
            val failure: DirectErrors.Failure,
            val responseReceived: Boolean = false,
            override val requestAttempted: Boolean = responseReceived,
            /** Local reservation was refused, so no HTTP attempt was made. */
            val localRefusal: Boolean = false
        ) : Outcome
    }

    /** Reserve before the request; attempted calls are never refunded from reason strings. */
    fun fetch(
        transport: HttpTransport,
        accessToken: String,
        videoId: String,
        ownsSession: () -> Boolean = { true },
        spend: (cost: Int) -> Boolean
    ): Outcome {
        if (!ownsSession()) {
            return Outcome.Unavailable(DirectErrors.transport(), responseReceived = false, requestAttempted = false)
        }
        if (videoId.isBlank()) {
            return Outcome.Unavailable(DirectErrors.transport(), responseReceived = false, requestAttempted = false)
        }
        if (!spend(COST)) {
            return Outcome.Unavailable(
                DirectErrors.quotaGuardrail(),
                responseReceived = false,
                requestAttempted = false,
                localRefusal = true
            )
        }
        if (!ownsSession()) {
            return Outcome.Unavailable(DirectErrors.transport(), responseReceived = false, requestAttempted = false)
        }
        // The transport callback marks the attempt boundary immediately before I/O.
        // A later cancellation/exception is ambiguous; a fence rejected before that
        // callback is a reservation only, not a request attempt.
        var attemptStarted = false
        val result = try {
            transport.getWhileCurrent(
                YouTubeChatApi.API_BASE + "/videos" +
                    "?part=liveStreamingDetails,statistics" +
                    "&id=" + YouTubeChatApi.urlEncode(videoId),
                mapOf("Authorization" to "Bearer $accessToken"),
                ownsSession
            ) { attemptStarted = true }
        } catch (_: Exception) {
            null
        } ?: return Outcome.Unavailable(
            DirectErrors.transport(), responseReceived = false, requestAttempted = attemptStarted
        )
        // A response that arrives after termination/replacement is still an
        // observed HTTP result, but its stats must not escape into the new session.
        if (!ownsSession()) {
            return Outcome.Unavailable(
                DirectErrors.transport(), responseReceived = true, requestAttempted = true
            )
        }
        if (result.code != 200) {
            val error = YouTubeChatApi.parseApiError(result.body, result.code, "videos.list", YouTubeChatApi.transportMetaOf(result))
            return Outcome.Unavailable(DirectErrors.fromApi(error), responseReceived = true, requestAttempted = true)
        }
        val item = JsonLite.parse(result.body)?.arr("items")?.firstOrNull()
            ?: return Outcome.Unavailable(
                DirectErrors.fromApi(
                    YouTubeChatApi.ApiError(result.code, "empty_response", "No video in the answer.")
                ),
                responseReceived = true,
                requestAttempted = true
            )
        return Outcome.Ok(statsFromItem(item, transport.wallMs()))
    }

    /**
     * Parse ONE videos.list item into [Stats] (unit-tested): the ONE
     * combined request carries concurrentViewers, total views, likes
     * AND the actual start/end instants — null means "not published
     * yet" (never zero). `actualEndTime` from the SAME response feeds
     * external-end detection without a second liveBroadcasts.list.
     */
    internal fun statsFromItem(item: JsonLite.Value, polledAtMs: Long): Stats =
        Stats(
            concurrentViewers = item.obj("liveStreamingDetails")
                ?.str("concurrentViewers")?.toLongOrNull()?.coerceAtLeast(0L),
            totalViews = item.obj("statistics")
                ?.str("viewCount")?.toLongOrNull()?.coerceAtLeast(0L),
            likes = item.obj("statistics")
                ?.str("likeCount")?.toLongOrNull()?.coerceAtLeast(0L),
            polledAtMs = polledAtMs,
            actualStartMs = parseIsoUtcMs(
                item.obj("liveStreamingDetails")?.str("actualStartTime")
            ),
            actualEndMs = parseIsoUtcMs(
                item.obj("liveStreamingDetails")?.str("actualEndTime")
            )
        )

    /**
     * Parse YouTube's RFC3339 UTC timestamp (`2026-11-24T13:42:05Z`, and
     * the `+00:00` variant) to epoch millis. Returns null for blank or
     * unparsable input rather than guessing — a wrong start time is
     * worse than an honest "unavailable".
     */
    fun parseIsoUtcMs(raw: String?): Long? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        // Instant.parse accepts "Z"; normalise the explicit-UTC form and
        // a lowercase z, and leave anything else to fail honestly.
        val normalised = when {
            text.endsWith("z") -> text.dropLast(1) + "Z"
            text.endsWith("+00:00") -> text.dropLast("+00:00".length) + "Z"
            else -> text
        }
        return try {
            java.time.Instant.parse(normalised).toEpochMilli()
        } catch (_: Exception) {
            null
        }
    }
}
