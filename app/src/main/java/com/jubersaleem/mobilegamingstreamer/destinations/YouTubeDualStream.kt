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
 * user from Live Control Room; it is never derived from OAuth. The two feeds
 * use different YouTube ingests: the horizontal feed keeps the PRIMARY ingest,
 * and the vertical feed uses the BACKUP ingest. YouTube rejects two
 * ingestions on the primary URL, and its own error names the backup for the
 * second stream.
 *
 * Nothing in this file prints, logs or returns a URL or key in a message.
 * Every refusal names the destination and what must change.
 */
object YouTubeIngest {

    /** Where a URL points, from its host alone. Keys are never inspected here. */
    enum class Kind {
        /** `a.` ingest: the primary URL YouTube Direct uses. */
        PRIMARY,

        /** `b.` ingest: YouTube's backup. The dual-stream vertical target. */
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

    /** Manual Studio steps. The second key cannot be provisioned by the Data API. */
    val STUDIO_SETUP_STEPS: List<String> = listOf(
        // Prerequisites YouTube Studio shows before the vertical layout can be edited.
        "To edit the vertical layout in YouTube Studio, schedule the stream on the Manage page first.",
        "In Studio, turn off Autostart for the stream, then start sending the ingestion before you edit the vertical layout.",
        // Worded without the uppercase acronym: PhaseMStructureTest bans it in source.
        "Keep your encoder in standard dynamic range (SDR). This app sends SDR video only.",
        "Open the live stream in YouTube Studio and go to the Stream settings.",
        "Set the vertical preview's output to Encoder, and choose the RTMP(S) protocol.",
        "Copy the BACKUP RTMPS Stream URL (b.rtmps.youtube.com) from Live Control Room. It must start with rtmps://, not rtmp://. The horizontal feed keeps the primary URL.",
        "Select the second stream key for the vertical feed and copy it.",
        "Paste the RTMPS Stream URL and the second key into this app. The horizontal feed keeps the primary key.",
        "Add the vertical feed before the broadcast starts. YouTube does not accept a new vertical stream after it has started."
    )

    /**
     * Preflight. Returns null when the endpoints may start together, otherwise
     * a single named reason. Rules, in order:
     *  1. every URL is a usable rtmp or rtmps address;
     *  2. the vertical feed needs the horizontal YouTube feed selected too;
     *  3. the vertical feed must be YouTube's backup ingest or another YouTube
     *     ingest, never the primary ingest the horizontal feed uses;
     *  4. the vertical feed must carry its own stream key;
     *  5. no two targets may publish to the same URL or the same stream key;
     *  6. a generic Custom RTMP destination must not point at a YouTube ingest
     *     while the YouTube horizontal feed is selected. YouTube refuses a
     *     second ingestion on the primary URL ("More than one ingestion is
     *     using the primary URL").
     */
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
            when (YouTubeIngest.classify(vertical.url)) {
                YouTubeIngest.Kind.PRIMARY ->
                    return "${vertical.label} cannot use YouTube's primary ingest, which the horizontal feed " +
                        "already uses. YouTube rejects a second ingestion on the primary URL. " +
                        "Use the backup RTMPS Stream URL for the vertical feed."
                YouTubeIngest.Kind.BACKUP -> Unit
                YouTubeIngest.Kind.NOT_YOUTUBE ->
                    return "${vertical.label} must use the YouTube URL from Live Control Room " +
                        "with the second stream key."
                else -> Unit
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

        if (hasDirect) {
            endpoints.firstOrNull { endpoint ->
                endpoint.role == PlannedEndpoint.Role.CUSTOM &&
                    YouTubeIngest.isYouTube(YouTubeIngest.classify(endpoint.url))
            }?.let { custom ->
                return "${custom.label} points at a YouTube ingest that the YouTube destination " +
                    "already uses. YouTube rejects a second ingestion on the primary URL " +
                    "(\"More than one ingestion is using the primary URL\"). Remove ${custom.label}, " +
                    "or set up the YouTube Dual-stream vertical feed instead."
            }
        }
        return null
    }
}
