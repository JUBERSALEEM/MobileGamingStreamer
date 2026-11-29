package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.HttpTransport
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi

/**
 * N3 reuse-or-create provisioning (network over an injected
 * [HttpTransport]; JVM-testable with fakes).
 *
 * One GO LIVE with a YouTube destination provisions exactly one
 * bound broadcast + stream, spending as little quota as possible:
 *
 * 1. `liveStreams.list` (1 unit) → reuse an idle stream when one
 *    exists, else `liveStreams.insert` (1).
 * 2. `liveBroadcasts.list` (1 unit) → reuse an unbound streamable
 *    broadcast when one exists, else `liveBroadcasts.insert` (1).
 * 3. `liveBroadcasts.bind` (1) → the pair that receives this
 *    session's RTMP.
 *
 * Best case 3 units (full reuse), worst case 5 (fresh create). Every
 * call spends from the
 * caller's guardrail FIRST ([spend] returns false → stop before the
 * network, no partial state leaks). The API remains authoritative:
 * a `quotaExceeded` answer fails honestly even when the guardrail
 * had room.
 *
 * Reuse rules are conservative: a stream reuses only when nothing
 * is transmitting on it (`streamStatus` absent or anything but
 * `active`/`error`); a broadcast reuses only when it is streamable
 * AND has no bound stream yet (rebinding a bound broadcast would
 * steal another session's ingest). Fresh inserts carry the session
 * title so the channel's Studio list stays readable.
 *
 * Secrets: the returned [Provisioned.streamKey] is key material —
 * memory only, handed straight to the service intent, never logged
 * (toString redacted), never persisted.
 *
 * Blocking (network); callers run it on a worker thread.
 */
object DirectProvisioning {
    /** A bound, stream-ready YouTube endpoint (key = memory only). */
    class Provisioned(
        /** Full RTMP publish URL (ingestion address + key). */
        val rtmpUrl: String,
        /** Stream key (SECRET — memory only, redacted). */
        val streamKey: String,
        val broadcastId: String,
        /**
         * Watch-page video id for the session's stats poll. The Live
         * Streaming API defines the liveBroadcast and its video as
         * one resource sharing one ID, so this is the broadcast id
         * by construction (pinned) — an explicit, quotable source
         * rather than a downstream guess.
         */
        val videoId: String,
        val broadcastTitle: String,
        /** True when an existing broadcast/stream pair was reused. */
        val reused: Boolean,
        /** Quota units this provisioning spent. */
        val quotaSpent: Int,
        /**
         * The CDN declaration sent to YouTube for this session's
         * stream. Recorded so diagnostics can prove the declared
         * rendition matches what the encoder sends (and so a reused
         * stream's declared profile is visible rather than implied).
         */
        val declaredProfile: CdnProfile? = null
    ) {
        override fun toString(): String {
            return "Provisioned(broadcastId=$broadcastId, title=$broadcastTitle, " +
                "reused=$reused, quotaSpent=$quotaSpent, rtmpUrl=<redacted>, streamKey=<redacted>)"
        }
    }

    sealed interface Outcome {
        data class Ok(val provisioned: Provisioned) : Outcome
        data class Failed(val failure: DirectErrors.Failure, val quotaSpent: Int) : Outcome
    }

    /**
     * Provision one bound endpoint.
     *
     * @param refund P4 settlement: returns [cost] units of a
     * reservation the API provably never processed (see
     * [QuotaAccounting.settle]); transport-ambiguous and processed
     * failures keep their charge. Sits BEFORE [spend] so the
     * required guardrail keeps the trailing-lambda slot.
     * @param spend guardrail: return true to authorize spending
     * [cost] units (persist the ledger first); false aborts BEFORE
     * the matching network call.
     */
    fun provision(
        transport: HttpTransport,
        accessToken: String,
        title: String,
        privacy: String,
        scheduledStartIso: String,
        /**
         * The encoder profile this session will ACTUALLY send, as the
         * CDN declaration (resolution + frame rate). Passed in rather
         * than assumed: only the capture pipeline knows which rung of
         * the resolution/fps fallback ladder a device really landed
         * on, and telling YouTube a different rendition is a silent,
         * late failure. Defaults to the app's stock profile.
         */
        profile: CdnProfile = CdnProfile.of("1080p", 30),
        /** Passed to a newly inserted broadcast only. Reused broadcasts keep their stored setting. */
        enableAutoStart: Boolean = true,
        refund: (cost: Int) -> Unit = {},
        /** null retains legacy reuse; an explicit description requires matching reviewed metadata. */
        description: String? = null,
        /** In-memory only: keys already reserved by other selected YouTube outputs. Never log. */
        excludedStreamKeys: Set<String> = emptySet(),
        spend: (cost: Int) -> Boolean
    ): Outcome {
        var spent = 0
        val sessionTitle = title.ifBlank { "Mobile Gaming Streamer" }

        // 1. Stream: reuse an idle one, else mint.
        if (!spend(YouTubeDirectApi.COST_LIST)) {
            return Outcome.Failed(DirectErrors.quotaGuardrail(), spent)
        }
        spent += YouTubeDirectApi.COST_LIST
        val streams = when (val listed = YouTubeDirectApi.listStreams(transport, accessToken)) {
            is YouTubeChatApi.ApiOutcome.Ok -> listed.value
            is YouTubeChatApi.ApiOutcome.Error -> {
                if (settleRefund(listed, YouTubeDirectApi.COST_LIST, refund)) {
                    spent -= YouTubeDirectApi.COST_LIST
                }
                return Outcome.Failed(DirectErrors.fromApi(listed.error), spent)
            }
            YouTubeChatApi.ApiOutcome.TransportFailed -> {
                settleRefund(YouTubeChatApi.ApiOutcome.TransportFailed, YouTubeDirectApi.COST_LIST, refund)
                return Outcome.Failed(DirectErrors.transport(), spent)
            }
        }
        var reused = false
        val stream = streams.firstOrNull { isReusableStream(it, profile) && it.streamKey !in excludedStreamKeys }
            ?.also { reused = true }
            ?: run {
                if (!spend(YouTubeDirectApi.COST_INSERT)) {
                    return Outcome.Failed(DirectErrors.quotaGuardrail(), spent)
                }
                spent += YouTubeDirectApi.COST_INSERT
                when (val created =
                    YouTubeDirectApi.insertStream(
                        transport, accessToken, sessionTitle, profile
                    )) {
                    is YouTubeChatApi.ApiOutcome.Ok -> created.value
                        ?: return Outcome.Failed(
                            DirectErrors.fromApi(
                                YouTubeChatApi.ApiError(
                                    200,
                                    "empty_response",
                                    "YouTube answered without a stream."
                                )
                            ),
                            spent
                        )
                    is YouTubeChatApi.ApiOutcome.Error -> {
                        if (settleRefund(created, YouTubeDirectApi.COST_INSERT, refund)) {
                            spent -= YouTubeDirectApi.COST_INSERT
                        }
                        return Outcome.Failed(DirectErrors.fromApi(created.error), spent)
                    }
                    YouTubeChatApi.ApiOutcome.TransportFailed -> {
                        settleRefund(
                            YouTubeChatApi.ApiOutcome.TransportFailed,
                            YouTubeDirectApi.COST_INSERT, refund
                        )
                        return Outcome.Failed(DirectErrors.transport(), spent)
                    }
                }
            }

        // 2. Broadcast: reuse an unbound streamable one, else create.
        if (!spend(YouTubeDirectApi.COST_LIST)) {
            return Outcome.Failed(DirectErrors.quotaGuardrail(), spent)
        }
        spent += YouTubeDirectApi.COST_LIST
        val broadcasts = when (
            val listed = YouTubeDirectApi.listBroadcasts(
                transport, accessToken, streamableOnly = false
            )
        ) {
            is YouTubeChatApi.ApiOutcome.Ok -> listed.value
            is YouTubeChatApi.ApiOutcome.Error -> {
                if (settleRefund(listed, YouTubeDirectApi.COST_LIST, refund)) {
                    spent -= YouTubeDirectApi.COST_LIST
                }
                return Outcome.Failed(DirectErrors.fromApi(listed.error), spent)
            }
            YouTubeChatApi.ApiOutcome.TransportFailed -> {
                settleRefund(YouTubeChatApi.ApiOutcome.TransportFailed, YouTubeDirectApi.COST_LIST, refund)
                return Outcome.Failed(DirectErrors.transport(), spent)
            }
        }
        val broadcast = broadcasts.firstOrNull { isReusableBroadcast(it) && it.privacy == privacy && it.autoStart == enableAutoStart &&
            (description == null || (it.title == sessionTitle && it.description == description)) }?.also { reused = true }
            ?: run {
                if (!spend(YouTubeDirectApi.COST_INSERT)) {
                    return Outcome.Failed(DirectErrors.quotaGuardrail(), spent)
                }
                spent += YouTubeDirectApi.COST_INSERT
                when (
                    val created = YouTubeDirectApi.insertBroadcast(
                        transport, accessToken, sessionTitle,
                        description ?: "Streamed live from Mobile Gaming Streamer.",
                        privacy, scheduledStartIso, enableAutoStart
                    )
                ) {
                    is YouTubeChatApi.ApiOutcome.Ok -> created.value
                        ?: return Outcome.Failed(
                            DirectErrors.fromApi(
                                YouTubeChatApi.ApiError(
                                    200,
                                    "empty_response",
                                    "YouTube answered without a broadcast."
                                )
                            ),
                            spent
                        )
                    is YouTubeChatApi.ApiOutcome.Error -> {
                        if (settleRefund(created, YouTubeDirectApi.COST_INSERT, refund)) {
                            spent -= YouTubeDirectApi.COST_INSERT
                        }
                        return Outcome.Failed(DirectErrors.fromApi(created.error), spent)
                    }
                    YouTubeChatApi.ApiOutcome.TransportFailed -> {
                        settleRefund(
                            YouTubeChatApi.ApiOutcome.TransportFailed,
                            YouTubeDirectApi.COST_INSERT, refund
                        )
                        return Outcome.Failed(DirectErrors.transport(), spent)
                    }
                }
            }

        // 3. Bind (idempotent for an already-correct pair: binding the
        // reused broadcast to its reused stream is a no-op server-side,
        // but the call still costs quota, so skip it only when the
        // pair is already exactly bound).
        if (broadcast.boundStreamId != stream.id) {
            if (!spend(YouTubeDirectApi.COST_BIND)) {
                return Outcome.Failed(DirectErrors.quotaGuardrail(), spent)
            }
            spent += YouTubeDirectApi.COST_BIND
            val bound = YouTubeDirectApi.bindBroadcast(transport, accessToken, broadcast.id, stream.id)
            when (bound) {
                is YouTubeChatApi.ApiOutcome.Ok -> Unit
                is YouTubeChatApi.ApiOutcome.Error -> {
                    if (settleRefund(bound, YouTubeDirectApi.COST_BIND, refund)) {
                        spent -= YouTubeDirectApi.COST_BIND
                    }
                    // Tag the step: a failed bind is a specific,
                    // diagnosable stage ("BIND_FAILED"), not a generic
                    // rejected request.
                    return Outcome.Failed(
                        DirectErrors.fromApi(bound.error).copy(code = "BIND_FAILED"),
                        spent
                    )
                }
                YouTubeChatApi.ApiOutcome.TransportFailed -> {
                    settleRefund(
                        YouTubeChatApi.ApiOutcome.TransportFailed,
                        YouTubeDirectApi.COST_BIND, refund
                    )
                    return Outcome.Failed(DirectErrors.transport(), spent)
                }
            }
        }

        val address = stream.ingestionAddress.trimEnd('/')
        val key = stream.streamKey.trim()
        if (!com.jubersaleem.mobilegamingstreamer.StreamUrlValidator.isValidRtmpServerUrl(address) || key.isEmpty()) {
            return Outcome.Failed(
                DirectErrors.fromApi(
                    YouTubeChatApi.ApiError(
                        200, "bad_ingestion",
                        "YouTube answered without a usable RTMP endpoint."
                    )
                ),
                spent
            )
        }
        return Outcome.Ok(
            Provisioned(
                rtmpUrl = address + "/" + key,
                streamKey = key,
                broadcastId = broadcast.id,
                // Shared-ID by API definition (liveBroadcast IS its
                // video): the stats poll's explicit video source.
                videoId = broadcast.id,
                broadcastTitle = broadcast.title.ifBlank { sessionTitle },
                reused = reused,
                quotaSpent = spent,
                // A reused stream keeps whatever it was created with;
                // only a freshly minted one carries this declaration.
                declaredProfile = if (reused) null else profile
            )
        )
    }

    /**
     * P4 settle one failed call: refund the reservation when the API
     * provably never processed it. Returns true when a refund was
     * issued (the caller nets it out of the reported spend).
     */
    private fun settleRefund(
        outcome: YouTubeChatApi.ApiOutcome<*>,
        cost: Int,
        refund: (cost: Int) -> Unit
    ): Boolean {
        if (QuotaAccounting.settle(outcome) != QuotaAccounting.Settlement.REFUND) return false
        return try {
            refund(cost)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * A stream reuses only when nothing is transmitting on it. The
     * Data API reports `active` while ingest flows; `error` means the
     * endpoint is broken server-side. Anything else (including an
     * absent status on a freshly minted stream) is safe to take.
     */
    fun isReusableStream(
        stream: DirectStream,
        /** The session's actual outgoing rendition; null skips the check. */
        profile: CdnProfile? = null
    ): Boolean {
        if (stream.streamKey.isBlank()) return false
        if (!com.jubersaleem.mobilegamingstreamer.StreamUrlValidator.isValidRtmpServerUrl(stream.ingestionAddress)) return false
        if (stream.streamStatus == "active" || stream.streamStatus == "error") return false
        // Declared rendition must be compatible with what this session
        // will really send. A stream minted for 1080p30 reused by a
        // 1440p60 session makes YouTube's own declaration a lie, and
        // the mismatch surfaces late and vaguely (transcode/quality).
        // An UNSTATED declaration (stream predates the field) is
        // unknown, not contradictory — it stays reusable rather than
        // burning a quota unit to replace it.
        if (profile != null) {
            val declaredResolution = stream.declaredResolution
            val declaredFrameRate = stream.declaredFrameRate
            if (declaredResolution != null && declaredResolution != profile.resolution) return false
            if (declaredFrameRate != null && declaredFrameRate != profile.frameRate) return false
        }
        return true
    }

    /**
     * A broadcast reuses only when a stream can still attach to it
     * AND it has no bound stream (never steal another session's
     * ingest by rebinding) AND it can actually reach `live`:
     *
     * - `ready` with auto-start off is fine (the service explicitly
     *   transitions it `live` after ingest), and so is `testing`.
     * - `ready` with the default monitor stream ON would force the
     *   `testing → live` sequence that this session never enters,
     *   so YouTube would keep it unpublished forever. Such a reused
     *   broadcast is the "signed in, stream running, nothing live"
     *   trap — leave it alone and create a fresh one instead.
     */
    fun isReusableBroadcast(broadcast: DirectBroadcast): Boolean {
        if (!broadcast.streamable) return false
        if (broadcast.boundStreamId != null) return false
        if (broadcast.lifeCycleStatus == "ready" &&
            broadcast.monitorStreamEnabled &&
            !broadcast.autoStart
        ) {
            return false
        }
        return true
    }
}
