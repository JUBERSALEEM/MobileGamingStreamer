package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.HttpTransport
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.arr
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.obj
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.str
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi

/**
 * N6 genuine YouTube live stats (1 quota unit per poll).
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
    /**
     * Viewer pace: one `videos.list` unit every 20 seconds, about 360 units
     * for a 2-hour session. Was 60 s, which left the watching figure up to
     * a minute stale. Chat polling (5 units per page) remains the larger cost.
     */
    const val POLL_INTERVAL_MS = 20_000L

    /**
     * After a quota error (from YouTube, or the local guardrail), wait this long
     * before the next poll instead of retrying at the normal pace. The requirement
     * is Part A's 60 s backoff. Other errors keep [POLL_INTERVAL_MS].
     */
    const val QUOTA_BACKOFF_MS = 60_000L

    const val COST = 1

    /** Milliseconds until the next poll, given how the last one ended. */
    fun nextPollDelayMs(outcome: Outcome): Long = when (outcome) {
        is Outcome.Ok -> POLL_INTERVAL_MS
        is Outcome.Unavailable ->
            if (outcome.failure.kind == DirectErrors.Kind.QUOTA) QUOTA_BACKOFF_MS else POLL_INTERVAL_MS
    }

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
        val actualStartMs: Long? = null
    )

    sealed interface Outcome {
        data class Ok(val stats: Stats) : Outcome
        /** Soft: keep the last reading, show the stale age. */
        data class Unavailable(val failure: DirectErrors.Failure) : Outcome
    }

    /**
     * @param refund P4 settlement (see [DirectProvisioning.provision]):
     * returns the unit when the API provably never processed the
     * poll. Sits before [spend] so the guardrail keeps the
     * trailing-lambda slot.
     */
    fun fetch(
        transport: HttpTransport,
        accessToken: String,
        videoId: String,
        refund: (cost: Int) -> Unit = {},
        spend: (cost: Int) -> Boolean
    ): Outcome {
        if (videoId.isBlank()) {
            return Outcome.Unavailable(DirectErrors.transport())
        }
        if (!spend(COST)) {
            return Outcome.Unavailable(DirectErrors.quotaGuardrail())
        }
        val result = transport.get(
            YouTubeChatApi.API_BASE + "/videos" +
                "?part=liveStreamingDetails,statistics" +
                "&id=" + YouTubeChatApi.urlEncode(videoId),
            mapOf("Authorization" to "Bearer $accessToken")
        ) ?: return Outcome.Unavailable(DirectErrors.transport())
        if (result.code != 200) {
            val error = YouTubeChatApi.parseApiError(result.body, result.code, "videos.list", YouTubeChatApi.transportMetaOf(result))
            if (QuotaAccounting.settle(YouTubeChatApi.ApiOutcome.Error(error)) ==
                QuotaAccounting.Settlement.REFUND
            ) {
                try {
                    refund(COST)
                } catch (_: Exception) {
                }
            }
            return Outcome.Unavailable(DirectErrors.fromApi(error))
        }
        val item = JsonLite.parse(result.body)?.arr("items")?.firstOrNull()
            ?: return Outcome.Unavailable(
                DirectErrors.fromApi(
                    YouTubeChatApi.ApiError(result.code, "empty_response", "No video in the answer.")
                )
            )
        return Outcome.Ok(
            Stats(
                concurrentViewers = item.obj("liveStreamingDetails")
                    ?.str("concurrentViewers")?.toLongOrNull()?.coerceAtLeast(0L),
                totalViews = item.obj("statistics")
                    ?.str("viewCount")?.toLongOrNull()?.coerceAtLeast(0L),
                polledAtMs = transport.wallMs(),
                actualStartMs = parseIsoUtcMs(
                    item.obj("liveStreamingDetails")?.str("actualStartTime")
                )
            )
        )
    }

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
