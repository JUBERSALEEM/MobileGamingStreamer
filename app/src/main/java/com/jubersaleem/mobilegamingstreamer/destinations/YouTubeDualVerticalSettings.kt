package com.jubersaleem.mobilegamingstreamer.destinations

import android.content.Context
import com.jubersaleem.mobilegamingstreamer.StreamKeyVault

/**
 * Stored setup for the YouTube Dual-stream vertical feed.
 *
 * The server URL (the RTMPS Stream URL copied from Live Control Room) is
 * non-secret and lives in preferences. The SECOND stream key is a secret and
 * lives only in [StreamKeyVault]. Neither value is ever logged, shown after
 * saving, or built into a constant. The vertical feed is never derived from
 * OAuth and never from YouTube's backup ingest.
 */
object YouTubeDualVerticalSettings {

    const val PREFS_NAME = "youtube_dual_vertical"

    /** Identifies the vertical output in the GO LIVE selection and plan. */
    const val OUTPUT_ID = "youtube_vertical"
    const val OUTPUT_LABEL = "YouTube vertical"

    private const val KEY_ENABLED = "enabled"
    private const val KEY_SERVER = "server_url"
    private const val SLOT_KEY = "youtube_dual_vertical_key_v1"

    /** What the settings UI shows. Holds no key material. */
    data class Snapshot(
        val enabled: Boolean,
        val serverUrl: String,
        val keySaved: Boolean
    )

    fun read(context: Context): Snapshot {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return Snapshot(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            serverUrl = prefs.getString(KEY_SERVER, "").orEmpty(),
            keySaved = !StreamKeyVault.loadSecret(context, SLOT_KEY).isNullOrBlank()
        )
    }

    /** Preference-only check, cheap enough for composition. Never touches the vault. */
    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }

    /**
     * Save the vertical server URL, and the second key when one is typed.
     * A blank key keeps the stored key. Returns a user-facing error, or null.
     */
    fun save(context: Context, serverUrl: String, secondKey: String): String? {
        val server = serverUrl.trim()
        when (YouTubeIngest.classify(server)) {
            YouTubeIngest.Kind.OTHER_YOUTUBE -> Unit
            YouTubeIngest.Kind.PRIMARY ->
                return "YouTube's primary ingest is already used by the horizontal feed, and YouTube " +
                    "rejects a second ingestion on it. The vertical feed cannot use the primary or backup ingest."
            YouTubeIngest.Kind.BACKUP ->
                return "YouTube's backup ingest cannot carry the vertical feed. " +
                    "Copy the RTMPS Stream URL from Live Control Room."
            YouTubeIngest.Kind.NOT_YOUTUBE ->
                return "Enter the RTMPS Stream URL from Live Control Room " +
                    "(it starts with rtmps://)."
            YouTubeIngest.Kind.INVALID ->
                return "Enter a valid rtmps:// or rtmp:// Stream URL."
        }
        val key = secondKey.trim()
        if (key.isNotEmpty()) {
            if (key.any { it.isWhitespace() || it == '/' || it == '?' || it == '#' }) {
                return "The second stream key contains characters that are not allowed."
            }
            StreamKeyVault.saveSecret(context, SLOT_KEY, key)
        } else if (StreamKeyVault.loadSecret(context, SLOT_KEY).isNullOrBlank()) {
            return "Enter the second stream key from Live Control Room."
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SERVER, server)
            .apply()
        return null
    }

    /** Remove the stored second key. The server URL stays for re-entry. */
    fun clearKey(context: Context) {
        StreamKeyVault.clearSecret(context, SLOT_KEY)
    }

    /**
     * The complete publish URL for the vertical feed, or null when either the
     * server URL or the second key is missing. Never logged.
     */
    fun publishUrl(context: Context): String? {
        val server = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SERVER, "").orEmpty().trim()
        if (server.isEmpty()) return null
        val key = StreamKeyVault.loadSecret(context, SLOT_KEY)?.trim()
        if (key.isNullOrEmpty()) return null
        return server.trimEnd('/') + "/" + key
    }
}
