package com.jubersaleem.mobilegamingstreamer.chat

import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.arr
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.bool
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.num
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.obj
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.str

/**
 * L2 YouTube Live Streaming API surface (official Data API v3). Pure
 * request builders + response parsers over an injectable [HttpTransport —
 * production uses HttpURLConnection, tests use fakes. No Android.
 *
 * Quota (default project bucket: 10,000 units/day, midnight PT):
 * - liveBroadcasts.list = 1 unit (liveChatId resolve, once per link)
 * - liveChatMessages.list = 5 units per poll
 * - liveChatMessages.insert = 20 units per send
 * Polling honors the server's pollingIntervalMillis with a [MIN_POLL_MS]
 * floor; every spend goes through the caller's [ChatQuotaLedger], and a
 * quotaExceeded error is terminal-for-the-day (the API is authoritative
 * over the ledger). Sustained 24/7 chat needs a quota extension from
 * Google — documented, not hidden.
 *
 * Auth: Google's Android authorization guide (`AuthorizationClient`,
 * Play services) — a backendless app never holds a refresh token;
 * it re-authorizes silently whenever it needs a token, and Play
 * services mints a fresh one with no UI after the first grant. No
 * client secret exists anywhere (Android clients are public). Read
 * needs the youtube.readonly scope; sending needs the youtube
 * scope. Nothing token-shaped is persisted: the grant lives in the
 * user's Google account, access tokens in Play services' cache.
 */
object YouTubeChatApi {
    const val SCOPE_READ = "https://www.googleapis.com/auth/youtube.readonly"
    const val SCOPE_SEND = "https://www.googleapis.com/auth/youtube"
    const val DEFAULT_API_BASE = "https://www.googleapis.com/youtube/v3"

    @Volatile
    var API_BASE: String = DEFAULT_API_BASE

    /**
     * Test/debug-only override for emulator/mock integration tests.
     * Never call in production flows. Release builds should keep the
     * default Google API base.
     */
    fun overrideApiBaseForTestOnly(base: String) {
        API_BASE = base.trimEnd('/').ifBlank { DEFAULT_API_BASE }
    }

    fun resetApiBaseForTestOnly() {
        API_BASE = DEFAULT_API_BASE
    }
    const val COST_BROADCAST_LIST = 1
    const val COST_CHAT_LIST = 5
    const val COST_CHAT_INSERT = 20
    const val COST_CHANNEL_LIST = 1
    const val DEFAULT_DAY_CAP = 10_000

    /** Poll floor: the server interval is honored, never undercut below this. */
    const val MIN_POLL_MS = 5_000L

    /** YouTube wire cap for one chat message. */
    const val MAX_TEXT_CHARS = 200

    /** Opens YouTube's channel-creation page (no API can create one). */
    const val CREATE_CHANNEL_URL = "https://www.youtube.com/create_channel"

    /**
     * Resolve the active broadcast's liveChatId (1 unit). Null = none/error.
     *
     * Exactly ONE list filter: `mine=true`. Combining it with
     * `broadcastStatus=` makes YouTube answer 400 `incompatibleParameters`
     * (the filters are alternatives) — that combination was the live
     * "YouTube error: incompatibleParameters" outage. Liveness is picked
     * client-side instead: prefer a `live` broadcast, then `liveStarting`,
     * then anything carrying a liveChatId (the id only exists on active
     * broadcasts, and older mocks omit `status` entirely).
     */
    fun resolveLiveChatId(transport: HttpTransport, accessToken: String): ApiOutcome<String?> {
        val result = transport.get(
            "$API_BASE/liveBroadcasts?part=snippet,status&mine=true&maxResults=10",
            mapOf("Authorization" to "Bearer $accessToken")
        ) ?: return ApiOutcome.TransportFailed
        if (result.code != 200) return ApiOutcome.Error(parseApiError(result.body, result.code, "liveBroadcasts.list"))
        return ApiOutcome.Ok(pickLiveChatId(JsonLite.parse(result.body)))
    }

    /** Client-side liveness pick over a broadcasts.list payload (null = no usable broadcast). */
    fun pickLiveChatId(root: JsonLite.Value?): String? {
        val items = root?.arr("items") ?: return null
        fun chatOf(item: JsonLite.Value): String? {
            return item.obj("snippet")?.str("liveChatId")?.ifBlank { null }
        }
        for (stage in listOf("live", "liveStarting")) {
            for (item in items) {
                if (item.obj("status")?.str("lifeCycleStatus") != stage) continue
                val chat = chatOf(item)
                if (chat != null) return chat
            }
        }
        for (item in items) {
            val chat = chatOf(item)
            if (chat != null) return chat
        }
        return null
    }

    /**
     * Own channel title for the "connected as" line (1 unit). Needs no
     * new scope (`youtube.readonly` covers `channels.list&mine=true`);
     * the title is display-only, kept in memory, never persisted.
     * Null = none/error (the UI falls back to a nameless Connected).
     */
    fun fetchOwnChannelTitle(transport: HttpTransport, accessToken: String): ApiOutcome<String?> {
        val result = transport.get(
            "$API_BASE/channels?part=snippet&mine=true&maxResults=1",
            mapOf("Authorization" to "Bearer $accessToken")
        ) ?: return ApiOutcome.TransportFailed
        if (result.code != 200) return ApiOutcome.Error(parseApiError(result.body, result.code, "channels.list"))
        val items = JsonLite.parse(result.body)?.arr("items") ?: return ApiOutcome.Ok(null)
        val first = items.firstOrNull() ?: return ApiOutcome.Ok(null)
        return ApiOutcome.Ok(first.obj("snippet")?.str("title")?.ifBlank { null })
    }

    /** One chat page. */
    data class ChatPage(
        val messages: List<ChatMessage>,
        val nextPageToken: String?,
        /** Server interval, already floored at [MIN_POLL_MS]. */
        val pollDelayMs: Long,
        /** Present when the underlying stream went offline. */
        val offline: Boolean
    )

    /** Poll one page (5 units). [wallMs] stamps arrivals. */
    fun listMessages(
        transport: HttpTransport,
        accessToken: String,
        liveChatId: String,
        pageToken: String?,
        wallMs: Long
    ): ApiOutcome<ChatPage> {
        var url = "$API_BASE/liveChatMessages?liveChatId=${urlEncode(liveChatId)}" +
            "&part=snippet,authorDetails&maxResults=200"
        if (!pageToken.isNullOrBlank()) url += "&pageToken=${urlEncode(pageToken)}"
        val result = transport.get(url, mapOf("Authorization" to "Bearer $accessToken"))
            ?: return ApiOutcome.TransportFailed
        if (result.code != 200) return ApiOutcome.Error(parseApiError(result.body, result.code, "liveChatMessages.list"))
        val root = JsonLite.parse(result.body) ?: return ApiOutcome.TransportFailed
        val messages = root.arr("items").orEmpty().mapNotNull { item ->
            readMessage(item, wallMs)
        }
        val interval = root.num("pollingIntervalMillis")?.asLong() ?: MIN_POLL_MS
        return ApiOutcome.Ok(
            ChatPage(
                messages = messages,
                nextPageToken = root.str("nextPageToken"),
                pollDelayMs = interval.coerceAtLeast(MIN_POLL_MS),
                offline = root.str("offlineAt") != null
            )
        )
    }

    /** Send one message (20 units). Ok(messageId) on success. */
    fun insertMessage(
        transport: HttpTransport,
        accessToken: String,
        liveChatId: String,
        text: String
    ): ApiOutcome<String> {
        val safe = ChatModelLimits.sanitizeText(text, MAX_TEXT_CHARS)
        if (safe.isEmpty()) return ApiOutcome.Error(ApiError(0, "empty_message", "Message is empty."))
        val body = "{\"snippet\":{\"liveChatId\":\"${jsonEscape(liveChatId)}\"," +
            "\"type\":\"textMessageEvent\",\"textMessageDetails\":" +
            "{\"messageText\":\"${jsonEscape(safe)}\"}}}"
        val result = transport.postJson(
            "$API_BASE/liveChatMessages?part=snippet",
            mapOf("Authorization" to "Bearer $accessToken"),
            body
        ) ?: return ApiOutcome.TransportFailed
        if (result.code != 200) return ApiOutcome.Error(parseApiError(result.body, result.code, "liveChatMessages.insert"))
        val id = JsonLite.parse(result.body)?.str("id")
        if (id.isNullOrBlank()) return ApiOutcome.TransportFailed
        return ApiOutcome.Ok(id)
    }

    /** API-level error (transport failures are [ApiOutcome.TransportFailed]). */
    data class ApiError(
        val code: Int,
        val reason: String,
        val message: String,
        val endpoint: String = ""
    ) {
        /** Quota errors are terminal-for-the-day (API authoritative). */
        fun isQuota(): Boolean = reason == "quotaExceeded" || reason == "dailyLimitExceeded"

        /** Auth errors need a re-link (revoked/expired grant). */
        fun isAuth(): Boolean =
            reason == "authError" || reason == "invalidCredentials" || code == 401

        /** The API rejected the request shape itself (never an auth problem). */
        fun isParams(): Boolean = reason == "incompatibleParameters" || reason == "invalidParameter"

        /**
         * Sign-in SUCCEEDED but the chosen Google account has no
         * YouTube channel at all. YouTube answers every authorized
         * Data API call with 401 `youtubeSignupRequired` (or
         * `channels.list` with 404 `channelNotFound`), so retrying,
         * re-linking or refreshing the token never helps — the user
         * must create the channel on YouTube first. Classified apart
         * from [isAuth] so the app can say that instead of claiming
         * the account isn't connected.
         */
        fun isChannelMissing(): Boolean =
            reason == "youtubeSignupRequired" || reason == "channelNotFound"

        /** D2: channel/grant cannot run live streaming (Studio or re-link fixes it). */
        fun isLiveStreamingNotEnabled(): Boolean = reason == "liveStreamingNotEnabled"

        /** D2: the grant/channel lacks live-broadcast rights. */
        fun isInsufficientLivePermissions(): Boolean = reason == "insufficientLivePermissions"

        /** D2: live permission blocked on the channel/grant. */
        fun isLivePermissionBlocked(): Boolean = reason == "livePermissionBlocked"

        /** D2: the polled chat ended with its broadcast (terminal for the session). */
        fun isChatEnded(): Boolean = reason == "liveChatEnded"

        /** D2: live chat is disabled on the broadcast (terminal until re-enabled). */
        fun isChatDisabled(): Boolean = reason == "liveChatDisabled"

        /** D2: the chat id is unknown (wrong/rotated id — re-resolve). */
        fun isChatNotFound(): Boolean = reason == "liveChatNotFound"

        /**
         * The response body was not YouTube's JSON — an HTML 404 page or
         * similar from a VPN/proxy/captive portal between the device and
         * the API. Never terminal, never a not-found: bounded retry.
         */
        fun isGateway(): Boolean = reason == "non_json_gateway"

        /** D2: broadcast/stream/resource ids that no longer exist. */
        fun isNotFound(): Boolean =
            code == 404 && !isGateway() || reason == "notFound" || reason == "broadcastNotFound" ||
                reason == "streamNotFound"

        /** D2: rate limiting (bounded retry; the request was refused unprocessed). */
        fun isRateLimited(): Boolean =
            code == 429 || reason == "rateLimitExceeded" || reason == "userRateLimitExceeded"

        /** D2: YouTube-side failures (bounded retry). */
        fun isServerError(): Boolean = code >= 500

        /** D2: the API project is not enabled/configured (developer setup). */
        fun isAccessNotConfigured(): Boolean =
            reason == "accessNotConfigured" || reason == "apiNotEnabled"
    }

    sealed interface ApiOutcome<out T> {
        data class Ok<T>(val value: T) : ApiOutcome<T>
        data class Error(val error: ApiError) : ApiOutcome<Nothing>
        data object TransportFailed : ApiOutcome<Nothing>
    }

    /**
     * One liveChatMessage → [ChatMessage] (null for non-text events:
     * polls, stickers, placeholders — rendered nowhere, retried never).
     * Super chats/funding render as text with their display string.
     */
    fun readMessage(item: JsonLite.Value, wallMs: Long): ChatMessage? {
        val id = item.str("id") ?: return null
        if (id.isBlank()) return null
        val snippet = item.obj("snippet") ?: return null
        val text = when (snippet.str("type")) {
            "textMessageEvent" -> snippet.obj("textMessageDetails")?.str("messageText")
            "superChatEvent" -> snippet.obj("superChatDetails")?.str("userComment")
                ?.ifBlank { null }
                ?: snippet.obj("superChatDetails")?.str("amountDisplayString")
                    ?.let { "Super Chat $it" }
            "fanFundingEvent" -> snippet.obj("fanFundingDetails")?.str("displayString")
            else -> null
        }
        if (text.isNullOrBlank()) return null
        val author = item.obj("authorDetails")
        val name = author?.str("displayName")?.ifBlank { null } ?: "Unknown"
        return ChatMessage(
            id = id,
            provider = ChatProviderId.YOUTUBE,
            author = name.take(ChatModelLimits.MAX_AUTHOR_CHARS),
            text = text,
            wallMs = wallMs,
            moderator = author?.bool("isChatModerator") == true,
            sponsor = author?.bool("isChatSponsor") == true
        )
    }

    fun parseApiError(body: String, code: Int, endpoint: String = ""): ApiError {
        val root = JsonLite.parse(body)
        val err = root?.obj("error")
        // YouTube's API answers errors as JSON. An HTML page (a DOCTYPE
        // body) means the call never reached the API: a VPN, proxy or
        // captive portal intercepted it. Dumping that HTML into the panel
        // is noise; classify it as an intercepted path instead.
        if (root == null || err == null) {
            return ApiError(
                code,
                "non_json_gateway",
                "The path to YouTube returned an invalid response (HTTP $code — a " +
                    "VPN/proxy is intercepting it). Chat keeps retrying — turn the VPN " +
                    "off or switch Wi-Fi/mobile data to connect.",
                endpoint
            )
        }
        val errors = err.arr("errors")?.firstOrNull()
        val reason = errors?.str("reason") ?: err.str("status") ?: "unknown"
        val rawMessage = err.str("message")
            ?: root.str("error_description")
            ?: root.str("message")
        val message = when {
            !rawMessage.isNullOrBlank() -> rawMessage
            body.isBlank() -> "YouTube API error (HTTP $code) with empty response body."
            else -> {
                val snippet = body.replace('\n', ' ').replace('\r', ' ').trim().take(160)
                "YouTube API error (HTTP $code): $snippet"
            }
        }
        return ApiError(code, reason, message, endpoint)
    }

    fun urlEncode(raw: String): String = try {
        java.net.URLEncoder.encode(raw, "UTF-8")
    } catch (_: Exception) {
        raw
    }

    fun jsonEscape(raw: String): String {
        val out = StringBuilder(raw.length + 8)
        for (ch in raw) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (ch < ' ') {
                    out.append(String.format("\\u%04x", ch.code))
                } else {
                    out.append(ch)
                }
            }
        }
        return out.toString()
    }
}
