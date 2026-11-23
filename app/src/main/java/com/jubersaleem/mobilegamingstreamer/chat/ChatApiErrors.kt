package com.jubersaleem.mobilegamingstreamer.chat

/**
 * D2 chat-side API error taxonomy (pure).
 *
 * Maps a Data API error to the provider guidance the worker acts on.
 * Chat failures are per-broadcast and often NON-auth: an ended chat,
 * a disabled chat, or a missing chat id must surface their own
 * terminal/transient state — never a generic "sign-in expired" that
 * sends the user re-linking a healthy grant.
 *
 * Pure Kotlin with no Android dependencies.
 */
object ChatApiErrors {
    /** Worker guidance for one API error. */
    enum class Guidance {
        /** Chat ended with its broadcast: terminal for this session. */
        CHAT_ENDED,
        /** Chat disabled on the broadcast: terminal until re-enabled. */
        CHAT_DISABLED,
        /** Chat id unknown (wrong/rotated id): re-resolve, then wait. */
        CHAT_UNKNOWN,
        /** Grant problem: re-link required. */
        AUTH,
        /** Daily quota spent: terminal for the day. */
        QUOTA,
        /** Network/5xx/rate-limit: bounded retry with backoff. */
        RETRY,
        /** Request-shape rejection: wait, do not hot-loop. */
        REQUEST
    }

    data class Verdict(
        val guidance: Guidance,
        /** Exact user-facing line (bus reason + diagnostics). */
        val message: String
    )

    /** Classify one API error. Never throws. */
    fun classify(error: YouTubeChatApi.ApiError): Verdict {
        return try {
            map(error)
        } catch (_: Exception) {
            Verdict(Guidance.RETRY, "YouTube chat hiccup — retrying.")
        }
    }

    private fun map(error: YouTubeChatApi.ApiError): Verdict {
        if (error.isQuota()) {
            return Verdict(Guidance.QUOTA, "YouTube quota spent for today.")
        }
        if (error.isChatEnded()) {
            return Verdict(Guidance.CHAT_ENDED, "The stream ended.")
        }
        if (error.isChatDisabled()) {
            return Verdict(
                Guidance.CHAT_DISABLED,
                "Live chat is disabled on this broadcast. Enable it in YouTube Studio."
            )
        }
        if (error.isChatNotFound()) {
            return Verdict(
                Guidance.CHAT_UNKNOWN,
                "Chat isn't attached to this broadcast yet — waiting."
            )
        }
        if (error.isAuth()) {
            return Verdict(Guidance.AUTH, "YouTube sign-in expired — relink.")
        }
        if (error.isRateLimited() || error.isServerError()) {
            return Verdict(Guidance.RETRY, "YouTube chat hiccup — retrying.")
        }
        if (error.isParams() || error.isNotFound()) {
            return Verdict(
                Guidance.REQUEST,
                "YouTube rejected the chat request (${shortReason(error.reason)})."
            )
        }
        if (error.code == 403) {
            // A 403 that is none of the above is a permission problem
            // on THIS broadcast/chat — not a broken grant.
            return Verdict(
                Guidance.REQUEST,
                "YouTube refused chat access (${shortReason(error.reason)})."
            )
        }
        return Verdict(Guidance.RETRY, "YouTube error: ${shortReason(error.reason)}")
    }

    private fun shortReason(reason: String): String {
        val flat = reason.replace('\n', ' ').replace('\r', ' ').trim()
        if (flat.isEmpty()) return "unknown"
        return if (flat.length <= 40) flat else flat.take(40) + "…"
    }
}
