package com.jubersaleem.mobilegamingstreamer

/** No stream keys or endpoint URLs belong in the sharing summary. */
object BroadcastConsentText {
    fun build(destinationLabels: List<String>, audioMode: String, youtubePrivacy: String?, plainRtmp: Boolean): String = buildString {
        append("Destinations: ")
        append(destinationLabels.joinToString(", ").ifBlank { "None selected — setup validation will be required" })
        append("\n\nAndroid will ask you to select one app or your screen. Only continue if you want that content transmitted to the selected destinations.")
        append("\n\nAudio: ")
        append(when (audioMode) {
            "GAME" -> "Capturable game/playback audio. Microphone is not requested by this mode."
            "MIC" -> "Microphone, including your voice and nearby sounds."
            else -> "Microphone and capturable game/playback audio; your voice and nearby sounds may be broadcast."
        })
        append(" Android and the source app control which audio can be captured.")
        if (youtubePrivacy != null) {
            append("\n\nYouTube visibility: ${youtubePrivacy.uppercase()}. ")
            append(when (youtubePrivacy.lowercase()) {
                "public" -> "Anyone may watch."
                "unlisted" -> "Anyone with the link may watch."
                "private" -> "Access is governed by YouTube's private-sharing settings."
                else -> "Check the broadcast's visibility in YouTube."
            })
        }
        append(" Destinations may record or publish your stream under their own settings and policies.")
        if (plainRtmp) append("\n\nUnencrypted connection selected: at least one destination uses RTMP, not RTMPS. Audio/video may be exposed in transit. Use RTMPS if the provider supports it.")
        append("\n\nAvoid displaying passwords, private messages or other people's information. Stop using the app, floating controls or broadcast notification. This confirmation does not grant Android permissions or start capture by itself.")
    }
}
