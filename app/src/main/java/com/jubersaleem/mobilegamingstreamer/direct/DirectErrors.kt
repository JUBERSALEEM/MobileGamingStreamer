package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi

/**
 * N3 YouTube Direct failure taxonomy (pure).
 *
 * Maps transport outcomes and Data API errors to one honest,
 * actionable user message. Every mapping answers three questions:
 * WHAT failed, WHO can fix it (user action vs retry vs wait), and
 * whether a retry could help ([retryable]). Error text from the API
 * is trimmed and never trusted with secrets (API error payloads
 * carry no tokens or keys, but the message is still length-capped
 * and stripped of line breaks so it is safe for status lines and
 * diagnostics).
 *
 * Pure Kotlin with no Android dependencies.
 */
object DirectErrors {
    /** Failure families with distinct user actions. */
    enum class Kind {
        /** Grant expired/revoked/insufficient: the user must re-link. */
        AUTH,
        /** Daily API quota spent: wait for the Google reset. */
        QUOTA,
        /** Channel not enabled for live streaming: fix in YouTube Studio. */
        ELIGIBILITY,
        /**
         * Sign-in succeeded but the Google account has no YouTube
         * channel (`youtubeSignupRequired`): the user must create
         * one on YouTube — re-linking the same account cannot help.
         */
        NO_CHANNEL,
        /** Network/transport/5xx: retry may help. */
        NETWORK,
        /** The API rejected the request itself (bad id, bad state). */
        REQUEST,
        /** The app's API project is misconfigured (developer setup). */
        SETUP,
        /** Anything else, with the API reason attached. */
        UNKNOWN
    }

    data class Failure(
        val kind: Kind,
        /** Exact user-facing line (status UI + diagnostics). */
        val message: String,
        /** True when an immediate retry could plausibly succeed. */
        val retryable: Boolean,
        /**
         * Stable machine-readable classification for diagnostics and
         * support ("what exactly went wrong?"). Never shown instead of
         * [message]: the user gets the sentence, the log gets the code.
         *
         * Defaults to the [Kind] name so every existing mapping keeps
         * working; specific sites name the canonical code.
         */
        val code: String = kind.name
    )

    /** Transport failure (DNS/TLS/timeout/IO): always retryable. */
    fun transport(): Failure = Failure(
        Kind.NETWORK,
        "Couldn't reach YouTube. Check your connection and retry.",
        true
    )

    /** Local quota guardrail refused the spend (the API is still authoritative). */
    fun quotaGuardrail(): Failure = Failure(
        Kind.QUOTA,
        "The app's safety cap for YouTube control actions is reached for today " +
            "(it protects your real YouTube quota — this is NOT YouTube's own " +
            "limit; check the Account page ledger). Streaming with saved keys " +
            "keeps working; the cap resets at midnight Pacific.",
        false
    )

    /** Silent auth needs user interaction (first grant / revoked grant). */
    fun needsInteraction(): Failure = Failure(
        Kind.AUTH,
        "YouTube needs a fresh sign-in. Re-link the account, then try again.",
        false
    )

    /** Map one API error to a failure. Never throws. */
    fun fromApi(error: YouTubeChatApi.ApiError): Failure {
        return try {
            map(error)
        } catch (_: Exception) {
            Failure(Kind.UNKNOWN, "YouTube rejected the request. Try again.", false)
        }
    }

    private fun map(error: YouTubeChatApi.ApiError): Failure {
        if (error.isQuota()) {
            return Failure(
                Kind.QUOTA,
                "YouTube API quota is exhausted for today. Wait for the daily " +
                    "reset, or stream with Manual RTMP and a Studio key instead.",
                false,
                code = "QUOTA_EXCEEDED"
            )
        }
        // Sign-in worked but the account has no YouTube channel:
        // YouTube answers youtubeSignupRequired until one exists.
        // Re-linking the same Google account can never fix this.
        if (error.isChannelMissing()) {
            return Failure(
                Kind.NO_CHANNEL,
                "Google sign-in worked, but this account has no YouTube channel yet. " +
                    "Create one at youtube.com/create_channel, then tap GO LIVE again.",
                false,
                code = "NO_CHANNEL"
            )
        }
        if (error.isAuth()) {
            return Failure(
                Kind.AUTH,
                "YouTube rejected the authorization. Re-link the account, then try again.",
                false,
                code = "AUTH_REQUIRED"
            )
        }
        // D2: project/API misconfiguration is developer setup — never
        // presented as a broken user grant.
        if (error.isAccessNotConfigured()) {
            return Failure(
                Kind.SETUP,
                "The app's YouTube API project isn't enabled correctly. " +
                    "Report this to the developer (reason: ${shortReason(error.reason)}).",
                false
            )
        }
        val reason = error.reason
        val detail = error.message
        if (error.isLiveStreamingNotEnabled() ||
            detail.contains("live streaming", ignoreCase = true) &&
            (detail.contains("not enabled", ignoreCase = true) ||
                detail.contains("enable", ignoreCase = true))
        ) {
            return Failure(
                Kind.ELIGIBILITY,
                "This YouTube channel isn't enabled for live streaming. Enable it " +
                    "in YouTube Studio (verification can take up to 24 hours), then retry.",
                false,
                // Channel-level live eligibility, NOT a device encoder
                // limit (that is a separate, local classification set
                // by the capture pipeline's capability gate).
                code = "ELIGIBILITY_REQUIRED"
            )
        }
        // D2: live-permission rejections name the channel/grant (a 403
        // here is NOT a generic auth failure).
        if (error.isInsufficientLivePermissions() || error.isLivePermissionBlocked()) {
            return Failure(
                Kind.ELIGIBILITY,
                "This YouTube channel or grant can't create live broadcasts " +
                    "(${shortReason(reason)}). Check live-streaming eligibility in " +
                    "YouTube Studio, then disconnect and re-link accepting all permissions.",
                false
            )
        }
        // D2: chat-scoped rejections on the control plane (wrong chat
        // association or a disabled/ended chat) are request truth.
        if (error.isChatEnded()) {
            return Failure(
                Kind.REQUEST,
                "That broadcast already ended. Provision a fresh one.",
                false
            )
        }
        if (error.isChatDisabled() || error.isChatNotFound()) {
            return Failure(
                Kind.REQUEST,
                "Live chat isn't available on that broadcast (${shortReason(reason)}). " +
                    "Provision a fresh one.",
                false
            )
        }
        // D2: a refused lifecycle move names the transition problem
        // (the API reason stays in the line — pinned by the taxonomy test).
        if (reason == "invalidTransition") {
            return Failure(
                Kind.REQUEST,
                "YouTube refused the requested lifecycle transition (invalidTransition). " +
                    "Re-read the broadcast lifecycle before deciding recovery.",
                false,
                code = "INVALID_BROADCAST_TRANSITION"
            )
        }
        // The API accepted the insert but stored settings this app
        // cannot stream with (monitor stream kept on, which needs a
        // testing→live transition we never perform). Not a user error:
        // retry once (a fresh broadcast usually takes the settings),
        // and the line says exactly what YouTube changed.
        if (reason == "startupModeRejected") {
            return Failure(Kind.REQUEST,
                "YouTube did not store the requested startup mode. Streaming was not started.",
                false, code = "INVALID_INGEST_CONFIGURATION")
        }
        if (reason == "ingestConfigRejected") {
            return Failure(
                Kind.REQUEST,
                "YouTube created the broadcast with settings this app can't go live " +
                    "with (monitor stream still enabled). Tap GO LIVE again to provision " +
                    "a fresh broadcast.",
                true,
                code = "INVALID_INGEST_CONFIGURATION"
            )
        }
        // An ingestion declaration the API will not accept (bad
        // resolution/frameRate for this channel).
        if (reason == "invalidIngestProfile") {
            return Failure(
                Kind.REQUEST,
                "YouTube rejected the requested stream quality. Pick a lower " +
                    "resolution or frame rate, then tap GO LIVE again.",
                false,
                code = "INVALID_INGEST_CONFIGURATION"
            )
        }
        if (reason == "insufficientPermissions" || reason == "forbidden") {
            return Failure(
                Kind.AUTH,
                "The Google grant doesn't include YouTube uploads. Disconnect and " +
                    "re-link the account, accepting the YouTube permission.",
                false
            )
        }
        if (error.code == 404 || reason == "notFound" || reason == "broadcastNotFound") {
            return Failure(
                Kind.REQUEST,
                "That YouTube broadcast no longer exists. Provision a fresh one.",
                false
            )
        }
        if (error.code == 400 || reason == "invalidParameter" ||
            reason == "incompatibleParameters" || reason == "invalidTransition" ||
            reason == "conflict"
        ) {
            return Failure(
                Kind.REQUEST,
                "YouTube rejected the request (${shortReason(reason)}). " +
                    "Provision a fresh broadcast and retry.",
                false
            )
        }
        if (error.code >= 500 || error.code == 429) {
            return Failure(
                Kind.NETWORK,
                "YouTube had trouble with that request (HTTP ${error.code}). Retry in a bit.",
                true
            )
        }
        return Failure(
            Kind.UNKNOWN,
            "YouTube rejected the request (${shortReason(reason)}). Try again.",
            false
        )
    }

    private fun shortReason(reason: String): String {
        val flat = reason.replace('\n', ' ').replace('\r', ' ').trim()
        if (flat.isEmpty()) return "unknown"
        return if (flat.length <= 48) flat else flat.take(48) + "…"
    }
}
