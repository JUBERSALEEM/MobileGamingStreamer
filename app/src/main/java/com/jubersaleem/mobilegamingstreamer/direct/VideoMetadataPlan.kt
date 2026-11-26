package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.BroadcastMetadata

/**
 * The professional YouTube metadata pipeline (device ask: title,
 * description, tags, category and game name must actually reach
 * YouTube — the old session shipped a hard-coded description and kept
 * tags/category/game local-only forever).
 *
 * What is sent, and the honesty rules:
 * - For a FRESHLY CREATED broadcast this session, the user's full
 *   metadata is written with `videos.update` (part=snippet): title,
 *   description (blank falls back to the previous stock line), tags,
 *   category and the game name (a tag plus a visible "Game:" line in
 *   the description — YouTube's Data API has no game-name field).
 * - For a REUSED broadcast the snippet is NOT rewritten (the user may
 *   have tuned title/description in YouTube Studio); only the thumbnail
 *   upload (which touches no snippet field) is still offered.
 * - Quota: videos.update = 50 units, thumbnails.set = 50 units — both
 *   best-effort behind the Direct guardrail; a failure is recorded and
 *   never fails the session.
 *
 * Pure Kotlin: the service-side callers inject the transport; this
 * object only decides WHAT to send.
 */
object VideoMetadataPlan {

    /** YouTube video category ids (the ones a streamer actually uses). */
    val CATEGORY_IDS: Map<String, String> = mapOf(
        "Gaming" to "20",
        "Music" to "10",
        "People & Blogs" to "22",
        "Entertainment" to "24",
        "Education" to "27",
        "Science & Technology" to "28"
    )

    const val DEFAULT_CATEGORY_ID = "20" // Gaming
    const val GAME_DESCRIPTION_PREFIX = "🎮 Game: "

    /**
     * The games a mobile-gaming streamer actually plays, as one-tap
     * quick picks for the game-name field (device ask: "in game
     * category pubg bgmi and many other missing").
     */
    val GAME_QUICK_PICKS: List<String> = listOf(
        "BGMI", "PUBG Mobile", "Free Fire MAX", "Valorant Mobile",
        "Call of Duty: Warzone Mobile", "Fortnite", "Minecraft",
        "GTA V", "Clash of Clans", "Ludo King", "Among Us", "Roblox"
    )

    /** The metadata sent for one broadcast, as videos.update wants it. */
    data class VideoSnippetUpdate(
        val title: String,
        val description: String,
        val tags: List<String>,
        val categoryId: String
    )

    /**
     * The update decision for one session. Null = send no snippet update
     * (reused broadcast). [sessionTitle] is the same title the broadcast
     * was created with (videos.update requires the full snippet: omitted
     * fields are cleared — title and categoryId are REQUIRED).
     */
    fun snippetFor(
        metadata: BroadcastMetadata,
        freshBroadcast: Boolean,
        sessionTitle: String
    ): VideoSnippetUpdate? {
        if (!freshBroadcast) return null
        val description = metadata.description.ifBlank {
            "Streamed live from Mobile Gaming Streamer."
        }
        val withGame = if (metadata.gameName.isNotBlank()) {
            val line = GAME_DESCRIPTION_PREFIX + metadata.gameName.trim()
            if (description.contains(line, ignoreCase = true)) {
                description
            } else {
                "$description\n$line"
            }
        } else {
            description
        }
        val tags = parseTags(metadata.tags) +
            (if (metadata.gameName.isNotBlank()) listOf(metadata.gameName.trim()) else emptyList())
        return VideoSnippetUpdate(
            title = sessionTitle,
            description = withGame,
            tags = tags.distinct(),
            categoryId = CATEGORY_IDS[metadata.category.trim()] ?: DEFAULT_CATEGORY_ID
        )
    }

    /** Comma/semicolon separated tags → clean tag list. */
    fun parseTags(raw: String): List<String> = raw
        .split(',', ';')
        .map { it.trim() }
        .filter { it.isNotBlank() }

    /** The thumbnail file to upload, or null (none / not usable). */
    fun thumbnailFor(metadata: BroadcastMetadata, freshBroadcast: Boolean): String? {
        if (metadata.thumbnailRef.isBlank()) return null
        // Reused broadcasts keep their Studio thumbnail unless a new file
        // was chosen — the caller decides by passing the fresh flag only
        // when no thumbnail was set before; here we honour "a chosen
        // file is an explicit instruction".
        return metadata.thumbnailRef
    }
}
