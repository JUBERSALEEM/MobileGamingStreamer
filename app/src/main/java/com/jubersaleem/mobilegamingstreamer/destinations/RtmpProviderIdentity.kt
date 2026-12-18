package com.jubersaleem.mobilegamingstreamer.destinations

import java.net.URI
import java.util.Locale

/** Stable platform identity; the UI uses vector marks and [badge] is legacy compact text. */
enum class RtmpProviderIdentity(val badge: String) {
    YOUTUBE("YT"),
    TWITCH("TW"),
    TIKTOK("TT"),
    FACEBOOK("f"),
    INSTAGRAM("IG"),
    KICK("K"),
    GENERIC_RTMP("RT")
}

/**
 * Derives destination identity from its saved RTMP(S) endpoint, never the
 * editable display name. Identity is intentionally not stored as a second
 * field: [CustomDestinationCodec] persists the server URL, so the same mark is
 * reconstructed after reload without a prefs-version migration.
 *
 * Host matches are exact-domain or dot-delimited subdomain matches. For
 * example, `live.twitch.tv` is Twitch but `twitch.tv.attacker.example` is not.
 */
object RtmpProviderResolver {
    private val providerDomains = listOf(
        RtmpProviderIdentity.YOUTUBE to listOf("youtube.com", "youtube-nocookie.com"),
        RtmpProviderIdentity.TWITCH to listOf("twitch.tv", "ttvnw.net", "jtvnw.net", "live-video.net"),
        RtmpProviderIdentity.TIKTOK to listOf("tiktok.com", "tiktokcdn.com", "tiktokcdn-us.com", "tiktokv.com"),
        RtmpProviderIdentity.FACEBOOK to listOf("facebook.com", "fbcdn.net"),
        RtmpProviderIdentity.INSTAGRAM to listOf("instagram.com", "cdninstagram.com"),
        RtmpProviderIdentity.KICK to listOf("kick.com")
    )

    private val presetIdentities = mapOf(
        "twitch" to RtmpProviderIdentity.TWITCH,
        "youtube-key" to RtmpProviderIdentity.YOUTUBE,
        "facebook" to RtmpProviderIdentity.FACEBOOK,
        "instagram" to RtmpProviderIdentity.INSTAGRAM,
        "kick" to RtmpProviderIdentity.KICK,
        "tiktok" to RtmpProviderIdentity.TIKTOK
    )

    /** Resolve an RTMP(S) URL; unknown, malformed, and missing hosts stay generic. */
    fun fromServerUrl(serverUrl: String?): RtmpProviderIdentity =
        rtmpHost(serverUrl)?.let(::fromHost) ?: RtmpProviderIdentity.GENERIC_RTMP

    /** Resolve an app destination from its endpoint. Only a not-yet-provisioned YouTube Direct row is hostless. */
    fun forDestination(destinationId: String, serverUrl: String?): RtmpProviderIdentity {
        val raw = serverUrl?.trim().orEmpty()
        if (raw.isEmpty() && destinationId == CustomDestinationPolicy.YOUTUBE_ID) {
            return RtmpProviderIdentity.YOUTUBE
        }
        return fromServerUrl(raw)
    }

    /**
     * Preset IDs are fixed application identifiers, not editable names. Prefer a
     * provider host when present and use the trusted preset ID only for a blank
     * provider-issued host (for example Kick or TikTok before setup).
     */
    fun forPreset(presetId: String, serverUrl: String?): RtmpProviderIdentity {
        val raw = serverUrl?.trim().orEmpty()
        if (raw.isNotEmpty()) return fromServerUrl(raw)
        return presetIdentities[presetId.trim().lowercase(Locale.ROOT)]
            ?: RtmpProviderIdentity.GENERIC_RTMP
    }

    private fun fromHost(host: String): RtmpProviderIdentity = providerDomains.firstOrNull { (_, domains) ->
        domains.any { domain -> host == domain || host.endsWith(".$domain") }
    }?.first ?: RtmpProviderIdentity.GENERIC_RTMP

    private fun rtmpHost(serverUrl: String?): String? {
        val raw = serverUrl?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val uri = try {
            URI(raw)
        } catch (_: Exception) {
            return null
        }
        val scheme = uri.scheme
        if (scheme == null || !(scheme.equals("rtmp", ignoreCase = true) ||
                scheme.equals("rtmps", ignoreCase = true)) || uri.rawUserInfo != null) return null
        return uri.host?.trimEnd('.')?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
    }
}
