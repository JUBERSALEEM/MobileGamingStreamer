package com.jubersaleem.mobilegamingstreamer.chat

/**
 * L2 token persistence contract. Tokens live in [StreamKeyVault]
 * (Keystore-backed, same key as the stream key); providers only see
 * this interface (tests use a map fake). The bundle encoding is pure
 * and versioned: `v1|<url-encoded access>|<url-encoded refresh or
 * empty>|<expiresAtMs>`. Never throws.
 */
interface ChatTokenStore {
    fun load(slot: String): String?
    fun save(slot: String, raw: String)
    fun clear(slot: String)
}

object ChatTokenBundle {
    private const val VERSION = "v1"

    fun encode(tokens: ChatDeviceAuth.Tokens): String? {
        if (tokens.accessToken.isBlank()) return null
        return VERSION + "|" + enc(tokens.accessToken) + "|" +
            enc(tokens.refreshToken ?: "") + "|" + tokens.accessExpiresAtMs
    }

    fun decode(raw: String?): ChatDeviceAuth.Tokens? {
        if (raw.isNullOrBlank()) return null
        try {
            val parts = raw.split("|")
            if (parts.size != 4 || parts[0] != VERSION) return null
            val access = dec(parts[1])
            if (access.isBlank()) return null
            val refresh = dec(parts[2])
            val expires = parts[3].toLongOrNull() ?: return null
            return ChatDeviceAuth.Tokens(
                accessToken = access,
                refreshToken = refresh.ifBlank { null },
                accessExpiresAtMs = expires
            )
        } catch (_: Exception) {
            return null
        }
    }

    private fun enc(raw: String): String = try {
        java.net.URLEncoder.encode(raw, "UTF-8")
    } catch (_: Exception) {
        ""
    }

    private fun dec(raw: String): String = try {
        java.net.URLDecoder.decode(raw, "UTF-8")
    } catch (_: Exception) {
        ""
    }
}
