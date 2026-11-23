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
 * - liveChatMessages.insert = 50 units per send
 * Polling honors the server's pollingIntervalMillis with a [MIN_POLL_MS]
 * floor; every spend goes through the caller's [ChatQuotaLedger], and a
 * quotaExceeded error is terminal-for-the-day (the API is authoritative
 * over the ledger). Sustained 24/7 chat needs a quota extension from
 * Google — documented, not hidden.
 *
 * Auth: OAuth 2.0 device flow (TV / limited-input client type —
 * no SDK, plain HTTPS). Read needs the youtube.readonly scope;
 * sending needs the youtube scope. Tokens live in [StreamKeyVault].
 */
object YouTubeChatApi {
    const val DEVICE_CODE_URL = "https://oauth2.googleapis.com/device/code"
    const val TOKEN_URL = "https://oauth2.googleapis.com/token"
    const val SCOPE_READ = "https://www.googleapis.com/auth/youtube.readonly"
    const val SCOPE_SEND = "https://www.googleapis.com/auth/youtube"
    const val GRANT_DEVICE_CODE = "urn:ietf:params:oauth:grant-type:device_code"
    const val GRANT_REFRESH = "refresh_token"

    const val API_BASE = "https://www.googleapis.com/youtube/v3"
    const val COST_BROADCAST_LIST = 1
    const val COST_CHAT_LIST = 5
    const val COST_CHAT_INSERT = 50
    const val DEFAULT_DAY_CAP = 10_000

    /** Poll floor: the server interval is honored, never undercut below this. */
    const val MIN_POLL_MS = 5_000L

    /** YouTube wire cap for one chat message. */
    const val MAX_TEXT_CHARS = 200

    /** Device-code issue (form POST). Null fields → null (transport failure). */
    fun requestDeviceCode(
        transport: HttpTransport,
        clientId: String
    ): ChatDeviceAuth.IssuedCode? {
        if (clientId.isBlank()) return null
        val result = transport.postForm(
            DEVICE_CODE_URL,
            mapOf("client_id" to clientId, "scope" to "$SCOPE_READ $SCOPE_SEND")
        ) ?: return null
        if (result.code != 200) return null
        val root = JsonLite.parse(result.body) ?: return null
        val deviceCode = root.str("device_code") ?: return null
        val userCode = root.str("user_code") ?: return null
        val verificationUri = root.str("verification_url") ?: return null
        val expiresIn = root.num("expires_in")?.asLong() ?: return null
        val interval = root.num("interval")?.asLong() ?: 5L
        if (deviceCode.isBlank() || userCode.isBlank() || verificationUri.isBlank()) return null
        return ChatDeviceAuth.IssuedCode(
            deviceCode = deviceCode,
            userCode = userCode,
            verificationUri = verificationUri,
            expiresAtMs = transport.wallMs() + expiresIn * 1_000L,
            pollIntervalMs = (interval * 1_000L).coerceAtLeast(1_000L)
        )
    }

    /** One device-poll round: grant, pending/slow-down, denied, or lapsed. */
    sealed interface DevicePoll {
        data class Granted(val tokens: ChatDeviceAuth.Tokens) : DevicePoll
        data object Pending : DevicePoll
        data class SlowDown(val extraDelayMs: Long) : DevicePoll
        data class Denied(val reason: String) : DevicePoll
        data object Lapsed : DevicePoll
        data class Failed(val reason: String) : DevicePoll
    }

    fun pollDeviceGrant(
        transport: HttpTransport,
        clientId: String,
        deviceCode: String
    ): DevicePoll {
        val result = transport.postForm(
            TOKEN_URL,
            mapOf(
                "client_id" to clientId,
                "device_code" to deviceCode,
                "grant_type" to GRANT_DEVICE_CODE
            )
        ) ?: return DevicePoll.Failed("Network error while waiting for approval.")
        if (result.code == 200) {
            val root = JsonLite.parse(result.body)
            val access = root?.str("access_token")
            if (access.isNullOrBlank()) return DevicePoll.Failed("Approval returned no token.")
            val expiresIn = root.num("expires_in")?.asLong() ?: 3_600L
            return DevicePoll.Granted(
                ChatDeviceAuth.Tokens(
                    accessToken = access,
                    refreshToken = root.str("refresh_token"),
                    accessExpiresAtMs = transport.wallMs() + expiresIn * 1_000L
                )
            )
        }
        return when (JsonLite.parse(result.body)?.str("error")) {
            "authorization_pending" -> DevicePoll.Pending
            "slow_down" -> DevicePoll.SlowDown(5_000L)
            "access_denied" -> DevicePoll.Denied("Approval was denied in the browser.")
            "expired_token" -> DevicePoll.Lapsed
            else -> DevicePoll.Failed("Approval failed (HTTP ${result.code}).")
        }
    }

    /** Refresh-token grant. Null = re-link required (or transport failure). */
    fun refreshAccessToken(
        transport: HttpTransport,
        clientId: String,
        refreshToken: String
    ): ChatDeviceAuth.Tokens? {
        val result = transport.postForm(
            TOKEN_URL,
            mapOf(
                "client_id" to clientId,
                "refresh_token" to refreshToken,
                "grant_type" to GRANT_REFRESH
            )
        ) ?: return null
        if (result.code != 200) return null
        val root = JsonLite.parse(result.body) ?: return null
        val access = root.str("access_token")
        if (access.isNullOrBlank()) return null
        val expiresIn = root.num("expires_in")?.asLong() ?: 3_600L
        // Refresh responses may omit a new refresh token (keep the old).
        val rotated = root.str("refresh_token")
        return ChatDeviceAuth.Tokens(
            accessToken = access,
            refreshToken = if (rotated.isNullOrBlank()) refreshToken else rotated,
            accessExpiresAtMs = transport.wallMs() + expiresIn * 1_000L
        )
    }

    /** Resolve the active broadcast's liveChatId (1 unit). Null = none/error. */
    fun resolveLiveChatId(transport: HttpTransport, accessToken: String): ApiOutcome<String?> {
        val result = transport.get(
            "$API_BASE/liveBroadcasts?part=snippet&mine=true&broadcastStatus=active&maxResults=1",
            mapOf("Authorization" to "Bearer $accessToken")
        ) ?: return ApiOutcome.TransportFailed
        if (result.code != 200) return ApiOutcome.Error(parseApiError(result.body, result.code))
        val items = JsonLite.parse(result.body)?.arr("items") ?: return ApiOutcome.Ok(null)
        val first = items.firstOrNull() ?: return ApiOutcome.Ok(null)
        return ApiOutcome.Ok(first.obj("snippet")?.str("liveChatId"))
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
        if (result.code != 200) return ApiOutcome.Error(parseApiError(result.body, result.code))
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

    /** Send one message (50 units). Ok(messageId) on success. */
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
        if (result.code != 200) return ApiOutcome.Error(parseApiError(result.body, result.code))
        val id = JsonLite.parse(result.body)?.str("id")
        if (id.isNullOrBlank()) return ApiOutcome.TransportFailed
        return ApiOutcome.Ok(id)
    }

    /** API-level error (transport failures are [ApiOutcome.TransportFailed]). */
    data class ApiError(val code: Int, val reason: String, val message: String) {
        /** Quota errors are terminal-for-the-day (API authoritative). */
        fun isQuota(): Boolean = reason == "quotaExceeded" || reason == "dailyLimitExceeded"

        /** Auth errors need a re-link (revoked/expired grant). */
        fun isAuth(): Boolean =
            reason == "authError" || reason == "invalidCredentials" || code == 401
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

    fun parseApiError(body: String, code: Int): ApiError {
        val root = JsonLite.parse(body)
        val err = root?.obj("error")
        val errors = err?.arr("errors")?.firstOrNull()
        val reason = errors?.str("reason") ?: err?.str("status") ?: "unknown"
        val message = err?.str("message") ?: "YouTube API error (HTTP $code)."
        return ApiError(code, reason, message)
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
