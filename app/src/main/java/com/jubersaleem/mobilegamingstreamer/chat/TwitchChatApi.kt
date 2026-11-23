package com.jubersaleem.mobilegamingstreamer.chat

import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.arr
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.num
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.obj
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.str

/**
 * L3 Twitch HTTP surface (device OAuth, token validation, Helix
 * viewer count). Pure over [HttpTransport], same discipline as
 * [YouTubeChatApi]. Chat itself rides IRC ([TwitchIrc]); these calls
 * are infrequent (link, validate, 60s viewers) and carry no quota
 * ledger — Helix rate limits are generous and 429s are retried with
 * backoff by the provider.
 *
 * Scopes (minimal): chat:read + chat:edit (IRC). Helix Get Streams
 * needs only a valid user token + Client-Id.
 */
object TwitchChatApi {
    const val DEVICE_URL = "https://id.twitch.tv/oauth2/device"
    const val TOKEN_URL = "https://id.twitch.tv/oauth2/token"
    const val VALIDATE_URL = "https://id.twitch.tv/oauth2/validate"
    const val HELIX_BASE = "https://api.twitch.tv/helix"
    const val SCOPES = "chat:read chat:edit"
    const val GRANT_DEVICE_CODE = "urn:ietf:params:oauth:grant-type:device_code"
    const val GRANT_REFRESH = "refresh_token"

    /** Twitch wire cap for one chat message. */
    const val MAX_TEXT_CHARS = 500

    /** Viewers refresh cadence (Helix Get Streams). */
    const val VIEWERS_POLL_MS = 60_000L

    fun requestDeviceCode(
        transport: HttpTransport,
        clientId: String
    ): ChatDeviceAuth.IssuedCode? {
        if (clientId.isBlank()) return null
        val result = transport.postForm(
            DEVICE_URL,
            mapOf("client_id" to clientId, "scopes" to SCOPES)
        ) ?: return null
        if (result.code != 200) return null
        val root = JsonLite.parse(result.body) ?: return null
        val deviceCode = root.str("device_code") ?: return null
        val userCode = root.str("user_code") ?: return null
        val uri = root.str("verification_uri") ?: return null
        val expiresIn = root.num("expires_in")?.asLong() ?: return null
        val interval = root.num("interval")?.asLong() ?: 5L
        if (deviceCode.isBlank() || userCode.isBlank() || uri.isBlank()) return null
        return ChatDeviceAuth.IssuedCode(
            deviceCode = deviceCode,
            userCode = userCode,
            verificationUri = uri,
            expiresAtMs = transport.wallMs() + expiresIn * 1_000L,
            pollIntervalMs = (interval * 1_000L).coerceAtLeast(1_000L)
        )
    }

    /** Device-poll round (Twitch 400s carry the pending/denied signal). */
    sealed interface DevicePoll {
        data class Granted(val tokens: ChatDeviceAuth.Tokens) : DevicePoll
        data object Pending : DevicePoll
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
                "scopes" to SCOPES,
                "device_code" to deviceCode,
                "grant_type" to GRANT_DEVICE_CODE
            )
        ) ?: return DevicePoll.Failed("Network error while waiting for approval.")
        if (result.code == 200) {
            val root = JsonLite.parse(result.body)
            val access = root?.str("access_token")
            if (access.isNullOrBlank()) return DevicePoll.Failed("Approval returned no token.")
            val expiresIn = root.num("expires_in")?.asLong() ?: 14_400L
            return DevicePoll.Granted(
                ChatDeviceAuth.Tokens(
                    accessToken = access,
                    refreshToken = root.str("refresh_token"),
                    accessExpiresAtMs = transport.wallMs() + expiresIn * 1_000L
                )
            )
        }
        val message = JsonLite.parse(result.body)?.str("message") ?: ""
        return when {
            message.contains("pending", ignoreCase = true) -> DevicePoll.Pending
            message.contains("denied", ignoreCase = true) ||
                message.contains("declined", ignoreCase = true) ||
                message.contains("reject", ignoreCase = true) ->
                DevicePoll.Denied("Approval was denied in the browser.")
            message.contains("expir", ignoreCase = true) -> DevicePoll.Lapsed
            else -> DevicePoll.Failed(
                if (message.isBlank()) "Approval failed (HTTP ${result.code})." else message
            )
        }
    }

    /** Refresh grant (public clients may lack it → null means re-link). */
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
        val expiresIn = root.num("expires_in")?.asLong() ?: 14_400L
        val rotated = root.str("refresh_token")
        return ChatDeviceAuth.Tokens(
            accessToken = access,
            refreshToken = if (rotated.isNullOrBlank()) refreshToken else rotated,
            accessExpiresAtMs = transport.wallMs() + expiresIn * 1_000L
        )
    }

    /** Validated identity (login doubles as the IRC nick + channel). */
    data class Identity(val login: String, val userId: String)

    /** Validate a token (null = invalid/transport failure). */
    fun validateToken(transport: HttpTransport, accessToken: String): Identity? {
        val result = transport.get(
            VALIDATE_URL,
            mapOf("Authorization" to "OAuth $accessToken")
        ) ?: return null
        if (result.code != 200) return null
        val root = JsonLite.parse(result.body) ?: return null
        val login = root.str("login")
        if (login.isNullOrBlank()) return null
        return Identity(login = login.lowercase(), userId = root.str("user_id") ?: "")
    }

    /**
     * Live viewer count for [login] (null when offline/error — the
     * caller keeps the last-known value; only successes update the bus).
     */
    fun viewerCount(
        transport: HttpTransport,
        clientId: String,
        accessToken: String,
        login: String
    ): Long? {
        val result = transport.get(
            "$HELIX_BASE/streams?user_login=${YouTubeChatApi.urlEncode(login)}",
            mapOf(
                "Client-Id" to clientId,
                "Authorization" to "Bearer $accessToken"
            )
        ) ?: return null
        if (result.code != 200) return null
        val first = JsonLite.parse(result.body)?.arr("data")?.firstOrNull() ?: return null
        return first.num("viewer_count")?.asLong()?.coerceAtLeast(0L)
    }
}
