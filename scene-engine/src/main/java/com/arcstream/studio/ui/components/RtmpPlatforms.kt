package com.arcstream.studio.ui.components

import androidx.compose.ui.graphics.Color

/**
 * Where a destination gets its credential.
 *
 * This is a behavioural distinction, not cosmetic: a platform that hands you a server URL is ready
 * the moment the key is pasted, while a platform that only issues a per-session URL cannot be
 * pre-filled at all and has to be opened first.
 */
enum class IngestMode {
    /** Account sign-in (OAuth-style) — no server URL to paste. */
    SIGN_IN,

    /** The platform publishes one shared ingest host, so the URL is filled in for the user. */
    SHARED_SERVER,

    /** The platform issues a per-account / per-session URL — the user must open it and paste both. */
    PER_STREAM
}

/**
 * Everything the pipeline needs to know about one platform.
 *
 * [serverUrl] is only non-empty when the platform genuinely publishes a shared ingest host. For
 * per-stream platforms it stays blank on purpose: pre-filling a guessed URL is how a stream silently
 * fails at 3 a.m. instead of telling the user what to paste.
 */
data class RtmpPlatform(
    val id: String,
    val title: String,
    val mode: IngestMode,
    val serverUrl: String = "",
    val brandColor: Color,
    /** Where the key/URL lives, e.g. "Creator Dashboard → Settings → Stream". */
    val keyLocation: String,
    /** Short honest note shown in the chain step. */
    val note: String,
    /** Hardware the platform expects, shown before the user pastes anything. */
    val spec: String
)

/**
 * The catalogue behind "Add destination".
 *
 * Ordered the way a streamer actually thinks: the account-linked platform first, then the RTMP
 * platforms with a shared host (fill in a key and go), then the ones that issue per-session URLs.
 */
object RtmpPlatformCatalog {

    const val YOUTUBE_RTMP = "youtube_rtmp"

    val platforms: List<RtmpPlatform> = listOf(
        RtmpPlatform(
            id = "youtube",
            title = "YouTube",
            mode = IngestMode.SIGN_IN,
            brandColor = PlatformBrand.YouTube,
            keyLocation = "Sign in with your YouTube creator account",
            note = "Account publisher — no key needed",
            spec = "H.264 · AAC · up to 4K60"
        ),
        RtmpPlatform(
            id = YOUTUBE_RTMP,
            title = "YouTube RTMP",
            mode = IngestMode.SHARED_SERVER,
            serverUrl = "rtmp://a.rtmp.youtube.com/live2",
            brandColor = PlatformBrand.YouTube,
            keyLocation = "YouTube Studio → Go Live → Stream → Streaming software",
            note = "Shared ingest host · paste key",
            spec = "H.264 · AAC-LC · 51.2 kHz audio"
        ),
        RtmpPlatform(
            id = "twitch",
            title = "Twitch",
            mode = IngestMode.SHARED_SERVER,
            serverUrl = "rtmp://ingest.global-contribute.live-video.net/app",
            brandColor = PlatformBrand.Twitch,
            keyLocation = "Creator Dashboard → Settings → Stream → Primary Stream key",
            note = "Global ingest · nearest region chosen by Twitch",
            spec = "H.264 CBR · 2 s keyframe · 6000 kbps"
        ),
        RtmpPlatform(
            id = "rumble",
            title = "Rumble",
            mode = IngestMode.SHARED_SERVER,
            serverUrl = "rtmp://rtmp.rumble.com/live",
            brandColor = PlatformBrand.Rumble,
            keyLocation = "Rumble Studio → Go Live → Get the streamer configuration",
            note = "Use a static key for repeat broadcasts",
            spec = "H.264 · AAC · up to 8000 kbps"
        ),
        RtmpPlatform(
            id = "kick",
            title = "Kick",
            mode = IngestMode.SHARED_SERVER,
            serverUrl = "rtmps://fa723fc1b171.global-contribute.live-video.net:443/app",
            brandColor = PlatformBrand.Kick,
            keyLocation = "Creator Dashboard → Channel → Stream URL & Key",
            note = "RTMPS on 443 · passes locked-down networks",
            spec = "H.264 CBR · 2 s keyframe · max 8000 kbps"
        ),
        RtmpPlatform(
            id = "facebook",
            title = "Facebook Live",
            mode = IngestMode.SHARED_SERVER,
            serverUrl = "rtmps://live-api-s.facebook.com:443/rtmp/",
            brandColor = PlatformBrand.Facebook,
            keyLocation = "Live Producer → Streaming software → Persistent stream key",
            note = "RTMPS only — plain RTMP is refused",
            spec = "RTMPS · H.264 · max 4000 kbps · 8 h cap"
        ),
        RtmpPlatform(
            id = "trovo",
            title = "Trovo",
            mode = IngestMode.SHARED_SERVER,
            serverUrl = "rtmp://livepush.trovo.live/live/",
            brandColor = PlatformBrand.Trovo,
            keyLocation = "studio.trovo.live → Channel → Stream settings",
            note = "Shared ingest host · paste key",
            spec = "H.264 · AAC · up to 1080p60"
        ),
        RtmpPlatform(
            id = "tiktok",
            title = "TikTok LIVE",
            mode = IngestMode.PER_STREAM,
            brandColor = PlatformBrand.TikTok,
            keyLocation = "LIVE Producer (livecenter.tiktok.com) → Server URL + Stream Key",
            note = "URL and key are issued per LIVE",
            spec = "H.264 · AAC · 1080x1920 · ~4000 kbps"
        ),
        RtmpPlatform(
            id = "instagram",
            title = "Instagram Live",
            mode = IngestMode.PER_STREAM,
            brandColor = PlatformBrand.Instagram,
            keyLocation = "Live Producer → Stream key & URL",
            note = "Issued per broadcast · eligibility required",
            spec = "H.264 · AAC · 1080x1920"
        ),
        RtmpPlatform(
            id = "x",
            title = "X / Twitter",
            mode = IngestMode.PER_STREAM,
            brandColor = PlatformBrand.X,
            keyLocation = "Media Studio → Source → Stream settings",
            note = "Issued with your source",
            spec = "H.264 · AAC · max 1080p"
        ),
        RtmpPlatform(
            id = "linkedin",
            title = "LinkedIn Live",
            mode = IngestMode.PER_STREAM,
            brandColor = PlatformBrand.LinkedIn,
            keyLocation = "LinkedIn Live → Manage streams → Event stream URL + key",
            note = "Granted access required",
            spec = "RTMP or RTMPS · max 1080p"
        ),
        RtmpPlatform(
            id = "dailymotion",
            title = "Dailymotion",
            mode = IngestMode.PER_STREAM,
            brandColor = PlatformBrand.Dailymotion,
            keyLocation = "Dailymotion Studio → Live → Stream URL + key",
            note = "Issued per live event",
            spec = "H.264 · AAC · up to 1080p"
        ),
        RtmpPlatform(
            id = "custom",
            title = "Custom RTMP",
            mode = IngestMode.PER_STREAM,
            brandColor = PlatformBrand.Custom,
            keyLocation = "Your provider's ingest panel",
            note = "Any RTMP or RTMPS endpoint",
            spec = "H.264 · AAC"
        )
    )

    fun find(platformId: String): RtmpPlatform? =
        platforms.firstOrNull { it.id == platformId }

    /**
     * The catalogue ids the app seeds into broadcast routing. "YouTube" (account publisher) and
     * "YouTube RTMP" are two different connection paths to the same platform, so the preset ids the
     * old build used (`youtube`, `youtube_rtmp`) still resolve to a brand mark.
     */
    val presetPlatformIds: Set<String> = setOf(
        "youtube", "youtube_rtmp", "twitch", "kick", "rumble", "facebook"
    )
}
