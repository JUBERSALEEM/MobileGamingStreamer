package com.jubersaleem.mobilegamingstreamer.destinations

import com.jubersaleem.mobilegamingstreamer.StreamUrlValidator

/**
 * Presenter for the AetherCast sky-neumorphic Settings page's
 * destination cards (pure; TEST TYPE: UNIT on the JVM harness).
 *
 * Maps one destination's REAL state (linked / selected / configured /
 * key presence) to the exact visual contract of the redesign: the
 * state label text, subtitle, status-dot tone, plate style and pill
 * toggle state. It invents nothing: a row without a key says so, and
 * no demo/platform placeholder data ever reaches a card.
 */
object NeuSettingsPresenter {

    /** The pill toggle's three states (mirrors the HTML mockup exactly). */
    enum class Toggle { ON, OFF, LOCKED }

    /** The card plate style (raised-active / ready / action-needed / disabled). */
    enum class Plate { ACTIVE, READY, ACTION, DISABLED }

    /** Status-dot tone ( colours are resolved in the Compose layer). */
    enum class Dot { EMERALD, AMBER, SLATE, ROSE, SKY }

    /** One rendered destination card. */
    data class Meta(
        val stateText: String,
        val subtitle: String,
        val dot: Dot,
        val plate: Plate,
        val toggle: Toggle,
        /** Tapping the toggle can act directly (false = open the sheet). */
        val toggleDirect: Boolean
    )

    /**
     * Present one destination row. [isYouTube] rows follow the account
     * sign-in contract; custom rows follow the server+key contract.
     * [linked] (YouTube) / [urlValid] + [hasKey] (custom) are the real
     * state; [selected] is the GO LIVE selection.
     */
    fun present(
        isYouTube: Boolean,
        linked: Boolean,
        selected: Boolean,
        urlValid: Boolean,
        hasKey: Boolean
    ): Meta = if (isYouTube) {
        when {
            !linked -> Meta(
                stateText = "SIGN IN",
                subtitle = "Sign in required",
                dot = Dot.AMBER,
                plate = Plate.ACTION,
                toggle = Toggle.LOCKED,
                toggleDirect = false
            )
            selected -> Meta(
                stateText = "ON",
                subtitle = "Connected",
                dot = Dot.EMERALD,
                plate = Plate.ACTIVE,
                toggle = Toggle.ON,
                toggleDirect = true
            )
            else -> Meta(
                stateText = "OFF",
                subtitle = "Connected • off",
                dot = Dot.SLATE,
                plate = Plate.READY,
                toggle = Toggle.OFF,
                toggleDirect = true
            )
        }
    } else {
        when {
            !urlValid || !hasKey -> Meta(
                stateText = "OFF",
                subtitle = if (!urlValid) "Invalid server URL" else "Server & key needed",
                dot = Dot.AMBER,
                plate = Plate.ACTION,
                toggle = Toggle.OFF,
                toggleDirect = false
            )
            selected -> Meta(
                stateText = "ON",
                subtitle = "RTMP configured",
                dot = Dot.EMERALD,
                plate = Plate.ACTIVE,
                toggle = Toggle.ON,
                toggleDirect = true
            )
            else -> Meta(
                stateText = "OFF",
                subtitle = "Configured • off",
                dot = Dot.SLATE,
                plate = Plate.READY,
                toggle = Toggle.OFF,
                toggleDirect = true
            )
        }
    }

    /** The "N SELECTED" counter pill text (mockup wording, real count). */
    fun selectedCountText(count: Int): String = "${count.coerceAtLeast(0)} SELECTED"

    /** Rose when something is armed for GO LIVE, muted slate when zero. */
    fun selectedCountIsHot(count: Int): Boolean = count > 0

    /** Fixed public defaults where appropriate; account-issued hosts stay empty.
     * available means the generic RTMP form can be used, NOT provider entitlement.
     */
    data class RtmpPreset(
        val id: String,
        val label: String,
        val badge: String,
        val serverUrl: String,
        val available: Boolean,
        val guidance: String = "Paste your own stream key. Verify the server in your platform dashboard."
    )

    val PRESETS: List<RtmpPreset> = listOf(
        RtmpPreset("twitch", "Twitch", "TW", "rtmp://live.twitch.tv/app", true),
        RtmpPreset("youtube-key", "YouTube (key)", "YT", "rtmps://a.rtmps.youtube.com:443/live2", true,
            "Manual key mode: start/manage the broadcast in YouTube Studio. Do not also select YouTube Direct with the same key."),
        RtmpPreset("facebook", "Facebook Live", "f", "rtmps://live-api-s.facebook.com:443/rtmp", true),
        RtmpPreset("kick", "Kick", "K", "", true,
            "Paste BOTH the server URL and key from your Kick dashboard; the ingest host can vary."),
        RtmpPreset("tiktok", "TikTok", "TT", "", true,
            "Requires account access to RTMP streaming. Paste BOTH the server URL and key issued by TikTok."),
        RtmpPreset("instagram", "Instagram Live", "IG", "", true,
            "Requires Live Producer access. Paste the current session server URL and key from Instagram."),
        RtmpPreset("custom", "Custom RTMP", "RT", "", true,
            "Paste the server URL and key supplied by your streaming service.")
    )

    /**
     * Honest "Test Port" result text. The page cannot do a real TCP
     * handshake from the settings surface, so the test NEVER fakes a
     * latency number — it validates the URL shape and says exactly
     * what is (and is not) verified, and when the real check happens.
     */
    fun testPortMessage(url: String, valid: Boolean): String = when {
        url.isBlank() -> "Enter an RTMP server URL first."
        !valid -> "That is not a valid rtmp:// or rtmps:// server URL."
        else -> "URL format checks out. The endpoint handshake is verified when you GO LIVE — your key is never sent by this test."
    }
    /**
     * The Add sheet's honest pre-flight: the same rules the activity
     * enforces (name length, RTMP URL shape, key presence), returning the
     * banner text to show, or null when the form is valid.
     */
    fun addError(name: String, url: String, key: String): String? = when {
        name.trim().isEmpty() -> "Enter a destination label first."
        !StreamUrlValidator.isValidRtmpServerUrl(url) ->
            "Enter a valid rtmp:// or rtmps:// server URL."
        key.trim().isEmpty() -> "Please enter a Stream Key to add this destination."
        else -> null
    }

    /** The Save Changes pre-flight: name + URL must be valid; the key is optional (null = keep). */
    fun saveError(name: String, url: String): String? = when {
        name.trim().isEmpty() -> "Enter a destination name first."
        !StreamUrlValidator.isValidRtmpServerUrl(url) ->
            "Enter a valid rtmp:// or rtmps:// server URL."
        else -> null
    }
}
