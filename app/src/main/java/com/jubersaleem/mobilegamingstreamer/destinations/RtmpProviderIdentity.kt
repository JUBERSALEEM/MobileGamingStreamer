package com.jubersaleem.mobilegamingstreamer.destinations

import java.net.URI
import java.util.Locale

/** Stable, compact monogram used for a destination's platform mark. */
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

    /** Resolve an app destination. Only YouTube Direct has a hostless fixed identity. */
    fun forDestination(destinationId: String, serverUrl: String?): RtmpProviderIdentity =
        if (destinationId == CustomDestinationPolicy.YOUTUBE_ID) RtmpProviderIdentity.YOUTUBE
        else fromServerUrl(serverUrl)

    /**
     * Preset chips may represent provider-issued endpoints whose hostname is
     * intentionally blank until the user supplies it. Prefer a known endpoint
     * host when present; use the fixed preset identity only while no host exists.
     */
    fun forPreset(presetId: String, serverUrl: String?): RtmpProviderIdentity {
        val host = rtmpHost(serverUrl)
        if (host != null) return fromHost(host)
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
                scheme.equals("rtmps", ignoreCase = true))) return null
        return uri.host?.trimEnd('.')?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
    }
}
