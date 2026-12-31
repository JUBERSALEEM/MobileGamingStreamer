package com.jubersaleem.mobilegamingstreamer.destinations

import com.jubersaleem.mobilegamingstreamer.StreamUrlValidator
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
     * Preset labels and IDs are presentation/configuration only. Until a
     * provider supplies an endpoint hostname, identity remains generic RTMP.
     */
    fun fromPresetEndpoint(serverUrl: String?): RtmpProviderIdentity = fromServerUrl(serverUrl)

    private fun fromHost(host: String): RtmpProviderIdentity = providerDomains.firstOrNull { (_, domains) ->
        domains.any { domain -> host == domain || host.endsWith(".$domain") }
    }?.first ?: RtmpProviderIdentity.GENERIC_RTMP

    /**
     * Normalize exactly one DNS root dot and reject malformed/non-DNS hosts
     * before any provider suffix comparison. IP literals and IDN lookalikes
     * remain generic; only normalized ASCII DNS names can match provider zones.
     */
    private fun rtmpHost(serverUrl: String?): String? {
        val raw = StreamUrlValidator.parseRtmpServerUrl(serverUrl.orEmpty())?.host
            ?.lowercase(Locale.ROOT) ?: return null
        val host = raw.removeSuffix(".")
        if (host.isBlank() || host.length > 253 || host.endsWith('.')) return null
        val labels = host.split('.')
        if (labels.any { label ->
                label.length !in 1..63 ||
                    label.first() !in 'a'..'z' && label.first() !in '0'..'9' ||
                    label.last() !in 'a'..'z' && label.last() !in '0'..'9' ||
                    label.any { it !in 'a'..'z' && it !in '0'..'9' && it != '-' }
            }) return null
        return host
    }
}
