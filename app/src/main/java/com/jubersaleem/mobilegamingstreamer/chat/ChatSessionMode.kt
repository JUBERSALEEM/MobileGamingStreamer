package com.jubersaleem.mobilegamingstreamer.chat

/**
 * Batch 2d chat session window: what the live RTMP session feeds.
 * Bound by the broadcast service at session start, cleared at
 * session stop (null = no session info = legacy behavior: every
 * provider resolves as if unwatched).
 *
 * Session-aware providers gate on it: the YouTube provider
 * resolves a broadcast only when the session actually feeds
 * YouTube — a Direct leg or a YouTube ingest URL among the
 * outputs. A custom-only window parks it with an honest state
 * and zero quota instead of spinning on `mine=true` forever.
 * Twitch ignores the window entirely (IRC joins its own channel
 * either way — see [TwitchChatProvider]).
 *
 * Pure JVM (no Android): the harness pins the assembly below.
 */
data class ChatSessionMode(
    /** True when a Direct leg or a YouTube ingest URL is live. */
    val hasYouTubeLeg: Boolean,
    /** Outputs that do not target YouTube ingest (descriptive). */
    val customOutputCount: Int,
    /** Session wall start (the window the mode belongs to). */
    val startedWallMs: Long,
    /**
     * Exact YouTube Direct broadcast this session provisioned. When
     * present, chat must bind to this broadcast's liveChatId (never
     * an independent mine=true pick over channel history).
     */
    val directBroadcastId: String? = null
) {
    /** True when no session leg can carry YouTube chat. */
    val isCustomOnly: Boolean get() = !hasYouTubeLeg

    companion object {
        /**
         * Assemble the mode for one session start: [directLeg] is
         * true when the provisioned Direct endpoint travels with
         * the session, [outputUrls] every validated publish URL
         * (primary + secondary + extras). Either leg form feeds
         * YouTube — the explicit Direct leg (provisioned on the
         * linked account, so `mine=true` can find it) or a manual
         * URL on YouTube ingest (legacy servers, custom records).
         */
        fun forSession(
            directLeg: Boolean,
            outputUrls: List<String>,
            startedWallMs: Long,
            directBroadcastId: String? = null
        ): ChatSessionMode {
            return ChatSessionMode(
                hasYouTubeLeg = directLeg || outputUrls.any { isYouTubeIngestUrl(it) },
                customOutputCount = outputUrls.count { !isYouTubeIngestUrl(it) },
                startedWallMs = startedWallMs,
                directBroadcastId = directBroadcastId?.ifBlank { null }
            )
        }

        /**
         * Pure YouTube-ingest sniff: true when the URL's host is a
         * documented YouTube RTMP ingest endpoint (primary `a.`
         * + backup `b.`). Case-insensitive, tolerates ports,
         * userinfo, and missing schemes; anything unparseable —
         * watch pages, other ingest, garbage — is not YouTube.
         * Never throws.
         */
        fun isYouTubeIngestUrl(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            return try {
                val trimmed = url.trim()
                val afterScheme = trimmed.substringAfter("://", trimmed)
                val authority = afterScheme
                    .substringBefore("/")
                    .substringBefore("?")
                    .substringBefore("#")
                if (authority.isBlank()) return false
                val host = authority.substringAfterLast("@").substringBefore(":")
                    .trim().lowercase()
                host == "a.rtmp.youtube.com" || host == "b.rtmp.youtube.com" ||
                    // RTMPS ingest (the Dual-stream vertical URL from Live Control Room).
                    host == "a.rtmps.youtube.com" || host == "b.rtmps.youtube.com"
            } catch (_: Exception) {
                false
            }
        }
    }
}
