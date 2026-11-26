package com.jubersaleem.mobilegamingstreamer

/**
 * Broadcast metadata (title, description, tags, category, game, thumbnail
 * reference) and reusable presets.
 *
 * Honesty contract (updated for the professional metadata pipeline):
 * - Title, description and privacy go with `liveBroadcasts.insert`
 *   (`YouTubeDirectApi.insertBroadcast`).
 * - Tags, category, game name and the thumbnail are NOT part of the
 *   liveBroadcasts resource: they are written to the broadcast's VIDEO
 *   afterwards — `videos.update` (part=snippet) for tags/category/game
 *   (the game name becomes a tag plus a visible "Game:" line), and
 *   `thumbnails.set` for the custom thumbnail image — for a NEWLY
 *   created broadcast. A REUSED broadcast keeps the title/description
 *   the user may have tuned in YouTube Studio; only the thumbnail is
 *   still uploaded there. See `VideoMetadataPlan` and
 *   `MainActivity.enrichBroadcast`. The UI states exactly this.
 * - Generic RTMP transmits no metadata at all. Everything here is
 *   local-only for RTMP and the UI must say so.
 *
 * Pure Kotlin, no Android types, no secrets (no keys/tokens/URLs).
 */
data class BroadcastMetadata(
    val title: String = "Live gameplay • Mobile Gaming Streamer",
    val description: String = "🔴 Streaming mobile gameplay LIVE right now! " +
        "Drop a like, follow and join the chat.\n\n" +
        "#gaming #live #mobilegaming #esports #gamer",
    val tags: String = "#gaming, #live, #mobilegaming, #esports",
    val category: String = "Gaming",
    val gameName: String = "BGMI",
    val thumbnailRef: String = "",
    val privacy: String = "unlisted"
) {
    /** True when every field is within the app's own limits. */
    val valid: Boolean
        get() = validate(this) == null

    companion object {
        const val MAX_TITLE = 100
        const val MAX_DESCRIPTION = 5000
        const val MAX_TAGS = 500
        const val MAX_CATEGORY = 60
        const val MAX_GAME = 60
        const val MAX_THUMB = 200

        /** YouTube privacy values accepted by the existing API wrapper. */
        val PRIVACY_VALUES = listOf("public", "unlisted", "private")

        fun validate(m: BroadcastMetadata): String? {
            if (m.title.isBlank()) return "Title is required."
            if (m.title.length > MAX_TITLE) return "Title is too long (max $MAX_TITLE)."
            if (m.description.length > MAX_DESCRIPTION) return "Description is too long (max $MAX_DESCRIPTION)."
            if (m.tags.length > MAX_TAGS) return "Tags are too long (max $MAX_TAGS)."
            if (m.category.length > MAX_CATEGORY) return "Category is too long (max $MAX_CATEGORY)."
            if (m.gameName.length > MAX_GAME) return "Game name is too long (max $MAX_GAME)."
            if (m.thumbnailRef.length > MAX_THUMB) return "Thumbnail reference is too long."
            if (m.privacy !in PRIVACY_VALUES) return "Privacy must be public, unlisted or private."
            return null
        }

        /** Trim + cap a field to its limit (UI live-edit helper). */
        fun cap(value: String, max: Int): String =
            if (value.length <= max) value else value.substring(0, max)
    }
}

/** One reusable metadata preset (name + snapshot). */
data class MetadataPreset(
    val id: String,
    val name: String,
    val metadata: BroadcastMetadata
)

/**
 * Versioned prefs codec for metadata + presets.
 *
 * Wire shape (`v1`):
 * ```
 * v1
 * meta<TAB>title<TAB>description<TAB>tags<TAB>category<TAB>game<TAB>thumb<TAB>privacy
 * preset<TAB>id<TAB>name<TAB>title<TAB>description<TAB>tags<TAB>category<TAB>game<TAB>thumb<TAB>privacy
 * ```
 * Tolerant: blank/garbage lines drop; unknown version → defaults.
 */
object BroadcastMetadataCodec {
    private const val VERSION = "v1"
    const val PREFS_KEY = "broadcast_metadata_v1"

    fun encode(metadata: BroadcastMetadata, presets: List<MetadataPreset>): String {
        val lines = mutableListOf(VERSION)
        lines.add(
            listOf(
                "meta",
                enc(metadata.title),
                enc(metadata.description),
                enc(metadata.tags),
                enc(metadata.category),
                enc(metadata.gameName),
                enc(metadata.thumbnailRef),
                enc(metadata.privacy)
            ).joinToString("\t")
        )
        for (p in presets) {
            if (p.id.isBlank()) continue
            val m = p.metadata
            lines.add(
                listOf(
                    "preset",
                    enc(p.id),
                    enc(p.name),
                    enc(m.title),
                    enc(m.description),
                    enc(m.tags),
                    enc(m.category),
                    enc(m.gameName),
                    enc(m.thumbnailRef),
                    enc(m.privacy)
                ).joinToString("\t")
            )
        }
        return lines.joinToString("\n")
    }

    fun decode(raw: String?): Pair<BroadcastMetadata, List<MetadataPreset>> {
        if (raw.isNullOrBlank()) return BroadcastMetadata() to emptyList()
        return try {
            val lines = raw.lines()
            if (lines.firstOrNull()?.trim() != VERSION) {
                return BroadcastMetadata() to emptyList()
            }
            var meta = BroadcastMetadata()
            val presets = mutableListOf<MetadataPreset>()
            for (line in lines.drop(1)) {
                if (line.isBlank()) continue
                val parts = line.split("\t")
                when (parts.firstOrNull()) {
                    "meta" -> {
                        if (parts.size == 8) {
                            meta = BroadcastMetadata(
                                title = dec(parts[1]).ifBlank { BroadcastMetadata().title },
                                description = dec(parts[2]),
                                tags = dec(parts[3]),
                                category = dec(parts[4]).ifBlank { "Gaming" },
                                gameName = dec(parts[5]).ifBlank { "BGMI" },
                                thumbnailRef = dec(parts[6]),
                                privacy = dec(parts[7]).ifBlank { "unlisted" }
                            )
                        }
                    }
                    "preset" -> {
                        if (parts.size == 10) {
                            val id = dec(parts[1]).trim()
                            if (id.isNotEmpty()) {
                                presets.add(
                                    MetadataPreset(
                                        id = id,
                                        name = dec(parts[2]).ifBlank { "Preset" },
                                        metadata = BroadcastMetadata(
                                            title = dec(parts[3]).ifBlank { BroadcastMetadata().title },
                                            description = dec(parts[4]),
                                            tags = dec(parts[5]),
                                            category = dec(parts[6]).ifBlank { "Gaming" },
                                            gameName = dec(parts[7]).ifBlank { "BGMI" },
                                            thumbnailRef = dec(parts[8]),
                                            privacy = dec(parts[9]).ifBlank { "unlisted" }
                                        )
                                    )
                                )
                            }
                        }
                    }
                }
            }
            meta to presets
        } catch (_: Exception) {
            BroadcastMetadata() to emptyList()
        }
    }

    private fun enc(s: String): String =
        s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")

    private fun dec(s: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    't' -> out.append('\t')
                    'n' -> out.append('\n')
                    '\\' -> out.append('\\')
                    else -> out.append(s[i + 1])
                }
                i += 2
            } else {
                out.append(s[i])
                i++
            }
        }
        return out.toString()
    }
}
