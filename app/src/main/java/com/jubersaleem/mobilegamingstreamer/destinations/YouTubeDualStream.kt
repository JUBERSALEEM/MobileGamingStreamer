package com.jubersaleem.mobilegamingstreamer.destinations

import com.jubersaleem.mobilegamingstreamer.StreamUrlValidator
import java.net.URI
import java.util.Locale

/**
 * YouTube Dual-stream policy (pure Kotlin, no Android types).
 *
 * One YouTube channel, one broadcast, one watch URL and shared chat. The
 * horizontal (16:9) feed is the YouTube Direct output. The vertical (9:16)
 * feed is a second, independently encoded output that publishes to the same
 * broadcast with YouTube's SECOND stream key. The second key is entered by the
 * user from Live Control Room; it is never derived from OAuth. The ingest
 * hostname alone identifies neither a channel nor a stream. Distinct keys may
 * use the same public ingest server; primary/backup is not an orientation rule.
 *
 * Nothing in this file prints, logs or returns a URL or key in a message.
 * Every refusal names the destination and what must change.
 */
object YouTubeIngest {

    /** Where a URL points, from its host alone. Keys are never inspected here. */
    enum class Kind {
        /** `a.` ingest: a shared public primary ingest host. */
        PRIMARY,

        /** `b.` ingest: YouTube's redundancy endpoint, not an orientation identity. */
        BACKUP,

        /** Any other YouTube RTMP(S) ingest host. */
        OTHER_YOUTUBE,

        /** Not a YouTube ingest host. Generic Custom RTMP. */
        NOT_YOUTUBE,

        /** Not a usable rtmp or rtmps address. */
        INVALID
    }

    /** `a.rtmp.youtube.com`, `b.rtmps.youtube.com`, `rtmp.youtube.com` and similar. */
    private val YOUTUBE_INGEST_HOST = Regex("""^(?:([a-z0-9-]+)\.)?rtmps?\.youtube\.com$""")

    fun classify(url: String?): Kind {
        if (url.isNullOrBlank() || !StreamUrlValidator.isValidRtmpServerUrl(url)) return Kind.INVALID
        val host = try {
            URI(url.trim()).host?.lowercase(Locale.ROOT)
        } catch (_: Exception) {
            null
        } ?: return Kind.INVALID
        val match = YOUTUBE_INGEST_HOST.matchEntire(host) ?: return Kind.NOT_YOUTUBE
        return when (match.groupValues[1]) {
            "a" -> Kind.PRIMARY
            "b" -> Kind.BACKUP
            else -> Kind.OTHER_YOUTUBE
        }
    }

    fun isYouTube(kind: Kind): Boolean =
        kind == Kind.PRIMARY || kind == Kind.BACKUP || kind == Kind.OTHER_YOUTUBE

    /**
     * The stream key of a complete publish URL: the final path segment when
     * the path has an application segment before it (`/live2/KEY`). Null when
     * there is no key segment. Used for comparison only; never displayed.
     */
    fun streamKeyOf(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val path = try {
            URI(url.trim()).path
        } catch (_: Exception) {
            return null
        } ?: return null
        val segments = path.trim('/').split('/').filter { it.isNotEmpty() }
        return if (segments.size >= 2) segments.last() else null
    }

    /**
     * Identity of a publish target for duplicate detection: scheme, host,
     * effective port, path with trailing slashes removed. Case-insensitive on
     * scheme and host. Query and user info are not part of the identity.
     */
    fun fingerprint(url: String): String? = try {
        val uri = URI(url.trim())
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        val port = if (uri.port != -1) uri.port else if (scheme == "rtmps") 443 else 1935
        val path = (uri.path ?: "").trimEnd('/')
        "$scheme://$host:$port$path"
    } catch (_: Exception) {
        null
    }
}

/** One destination in a planned session, with its complete publish URL. */
class PlannedEndpoint(
    val label: String,
    val role: Role,
    /** Complete publish URL, including the stream key. Never printed. */
    val url: String
) {
    enum class Role {
        /** YouTube Direct: the provisioned horizontal (primary) output. */
        DIRECT_YOUTUBE,

        /** The YouTube Dual-stream vertical output (second key). */
        DUAL_VERTICAL,

        /** Generic Custom RTMP destination. */
        CUSTOM
    }

    /** Never includes the URL: a log line or crash report must not leak the key. */
    override fun toString(): String = "PlannedEndpoint($label, $role, <redacted>)"
}

/** Preflight for the YouTube destinations of one session. Pure. */
object YouTubeDualStreamPolicy {

    /** Profile for the horizontal feed: 2560x1440 at 30 fps. */
    val HORIZONTAL_PROFILE = DestinationProfile(
        orientation = OutputOrientation.LANDSCAPE,
        quality = "1440p",
        fps = 30
    )

    /** Profile for the vertical feed: 1440x2560 at 30 fps, composed independently. */
    val VERTICAL_PROFILE = DestinationProfile(
        orientation = OutputOrientation.PORTRAIT,
        quality = "1440p",
        fps = 30,
        scaling = ScalingMode.FIT
    )

    /** Studio linking is manual and must apply to the actual broadcast being sent. */
    val STUDIO_SETUP_STEPS: List<String> = listOf(
        "In the Manage page of YouTube Studio, open the actual scheduled broadcast used by Direct. Do not configure an unrelated event.",
        "In Studio, before the broadcast starts, choose Encoder in the vertical preview and select RTMP(S). Use the second stream key selected for that vertical feed.",
        "Copy the Stream URL and second stream key exactly as Studio supplies them. A primary or backup hostname alone does not identify a vertical feed.",
        "Prefer the encrypted rtmps:// Stream URL when Studio offers it. Do not derive a key from Google login or reuse the horizontal key.",
        "Keep Autostart off while preparing both encoder feeds. Send both formats to their corresponding keys before the broadcast starts.",
        "Keep the encoder in standard dynamic range (SDR). This app sends SDR video only.",
        "The app can validate configuration and compare keys, but cannot verify Studio's vertical-key association. Confirm that association in Studio before going live."
    )

    /** Both selected YouTube feeds must connect before requesting LIVE for the event. */
    fun readyForLiveTransition(liveIds: Set<String>, verticalSelected: Boolean): Boolean =
        CustomDestinationPolicy.YOUTUBE_ID in liveIds &&
            (!verticalSelected || "youtube_vertical" in liveIds)

    /** Distinct YouTube keys may share an ingest host. Reject actual key collisions. */
    fun preflight(endpoints: List<PlannedEndpoint>): String? {
        if (endpoints.isEmpty()) return null

        for (endpoint in endpoints) {
            if (YouTubeIngest.classify(endpoint.url) == YouTubeIngest.Kind.INVALID) {
                return "${endpoint.label}: the stream URL is not a valid rtmp or rtmps address."
            }
        }

        val hasDirect = endpoints.any { it.role == PlannedEndpoint.Role.DIRECT_YOUTUBE }
        val verticals = endpoints.filter { it.role == PlannedEndpoint.Role.DUAL_VERTICAL }
        if (verticals.size > 1) {
            return "Only one YouTube vertical feed can be added to a broadcast."
        }
        verticals.firstOrNull()?.let { vertical ->
            if (!hasDirect) {
                return "${vertical.label} needs the YouTube horizontal feed selected as well. " +
                    "Dual-stream publishes both feeds to one broadcast."
            }
            if (!YouTubeIngest.isYouTube(YouTubeIngest.classify(vertical.url))) {
                return "${vertical.label} must use the YouTube URL and second stream key supplied by Live Control Room."
            }
            if (YouTubeIngest.streamKeyOf(vertical.url).isNullOrBlank()) {
                return "${vertical.label}: the second stream key is missing."
            }
        }

        for (i in endpoints.indices) {
            for (j in i + 1 until endpoints.size) {
                val a = endpoints[i]
                val b = endpoints[j]
                val fa = YouTubeIngest.fingerprint(a.url)
                val fb = YouTubeIngest.fingerprint(b.url)
                val sameUrl = fa != null && fa == fb &&
                    YouTubeIngest.streamKeyOf(a.url) == YouTubeIngest.streamKeyOf(b.url)
                val ka = YouTubeIngest.streamKeyOf(a.url)
                val kb = YouTubeIngest.streamKeyOf(b.url)
                val sameYouTubeKey = ka != null && ka == kb &&
                    YouTubeIngest.isYouTube(YouTubeIngest.classify(a.url)) &&
                    YouTubeIngest.isYouTube(YouTubeIngest.classify(b.url))
                if (sameUrl || sameYouTubeKey) {
                    return "${a.label} and ${b.label} would publish to the same stream key. " +
                        "Each destination needs its own key. YouTube accepts one ingestion per key."
                }
            }
        }

        return null
    }
}
