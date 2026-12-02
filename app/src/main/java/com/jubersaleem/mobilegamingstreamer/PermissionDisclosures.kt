package com.jubersaleem.mobilegamingstreamer

/** Versioned, feature-specific disclosure; acceptance does not grant Android permissions. */
object PermissionDisclosures {
    const val MICROPHONE_VERSION = 1
    const val MICROPHONE_CONSENT_VERSION_KEY = "microphone_compatibility_disclosure_version"
    const val MICROPHONE_CONSENT_TIME_KEY = "microphone_compatibility_disclosure_accepted_at"

    const val MICROPHONE = """Optional in-game microphone compatibility

Mobile Gaming Streamer uses Android's Accessibility Service as part of its microphone compatibility path while a game uses voice chat. This is not an accessibility tool for people with disabilities. Android and the game still control audio sharing; compatibility with every game or device is not guaranteed.

The service subscribes to window-state events, but its event handler ignores them. It cannot retrieve window content and does not read screen text, inspect UI controls, perform gestures or control other apps.

The service does not start a broadcast by itself. When you explicitly start a microphone-enabled stream and grant Android microphone and screen-sharing permission, your selected screen and audio, including your voice and nearby sounds, are sent to your selected streaming destination. That destination may publish or record them according to your broadcast settings.

Tap NOT NOW to decline this setup. Other streaming modes remain available subject to their permissions. Continuing only opens Android Settings; you must separately enable the service there. You can turn it off at any time in Android Settings → Accessibility. It remains enabled there until you disable it. We keep this disclosure version and acceptance time locally on your device; accepting does not grant microphone or screen-capture permission."""
}
