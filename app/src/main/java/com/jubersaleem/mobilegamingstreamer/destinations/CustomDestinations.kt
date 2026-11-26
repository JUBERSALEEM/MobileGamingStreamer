package com.jubersaleem.mobilegamingstreamer.destinations

import com.jubersaleem.mobilegamingstreamer.ManualRtmpStatus
import com.jubersaleem.mobilegamingstreamer.StreamDestination
import com.jubersaleem.mobilegamingstreamer.StreamDestinationPolicy

/**
 * Streamlabs-style custom RTMP destinations (Part A / Part E).
 *
 * The legacy app carried ONE global RTMP server URL + stream key. This
 * model carries MANY independently configured destinations — each with
 * its own name, server URL, and vault-held stream key — plus the
 * multi-select GO LIVE selection over YouTube Direct and any subset of
 * customs.
 *
 * Security boundaries (pinned by tests):
 * - The stream key NEVER appears in this model: records carry
 *   configuration only; keys live in [StreamKeyVault] slots and join
 *   the handoff memory-only at GO LIVE time.
 * - `toString` forms never embed URLs with keys (records never hold
 *   keys at all), and the diagnostics encoders below are key-free.
 *
 * Pure Kotlin with no Android dependencies.
 */
data class CustomRtmpDestination(
    /** Stable id (`default` = the migrated legacy setup). */
    val id: String,
    /** User display name (e.g. "Twitch", "Backup server"). */
    val name: String,
    /** RTMP(S) server URL WITHOUT the stream key. */
    val serverUrl: String,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
) {
    /** Display name with a blank-safe fallback. */
    fun displayName(): String = name.trim().ifBlank { "Custom RTMP" }
}

/** One resolved GO LIVE output: identity + key-free endpoint. */
data class OutputRef(
    /** `youtube` for Direct, else the custom destination id. */
    val id: String,
    val label: String,
    /** Server URL (custom) — empty for YouTube (provisioned endpoint). */
    val serverUrl: String,
    val isYouTube: Boolean
)

/**
 * Multi-destination GO LIVE selection: YouTube Direct on/off plus the
 * ordered custom-destination ids to publish to. Empty = nothing armed.
 */
data class LiveSelection(
    val youtube: Boolean = false,
    val customIds: List<String> = emptyList()
) {
    fun isEmpty(): Boolean = !youtube && customIds.isEmpty()
    fun outputCount(): Int = customIds.size + if (youtube) 1 else 0
}

object CustomDestinationPolicy {
    /** Legacy migration target (id + name are stable/pinned). */
    const val LEGACY_ID = "default"
    const val LEGACY_NAME = "Manual RTMP"

    /** YouTube output identity/label (matches the legacy dual labels). */
    const val YOUTUBE_ID = "youtube"
    const val YOUTUBE_LABEL = "YouTube"

    /** Hard cap: the engine, UI rows, and intent budget stay bounded. */
    const val MAX_DESTINATIONS = 8

    const val MAX_NAME_CHARS = 48

    /** True for a usable user-supplied display name. */
    fun isValidName(name: String): Boolean {
        val trimmed = name.trim()
        return trimmed.isNotEmpty() && trimmed.length <= MAX_NAME_CHARS
    }

    /** Configuration state of one destination (key presence, never the key). */
    fun statusOf(destination: CustomRtmpDestination, hasKey: Boolean): ManualRtmpStatus {
        return StreamDestinationPolicy.manualStatus(destination.serverUrl, hasKey)
    }

    /** True when the destination can publish (valid URL + key present). */
    fun isReady(destination: CustomRtmpDestination, hasKey: Boolean): Boolean {
        return statusOf(destination, hasKey) == ManualRtmpStatus.CONFIGURED
    }

    /**
     * Fresh id for a user-added destination. Wall-clock + random suffix
     * keep ids unique without persistence; callers pass both in so
     * tests drive them deterministically.
     */
    fun newId(wallMs: Long, randomSuffix: Int): String {
        val safe = randomSuffix.toString(36).filter { it.isLetterOrDigit() }.take(6).ifBlank { "0" }
        return "d" + wallMs.coerceAtLeast(0L).toString(36) + safe
    }

    /**
     * Migrate the legacy single server/key setup into the destination
     * list (null when no legacy server exists — nothing to migrate).
     * The vault key migrates separately at the Android layer; this only
     * shapes the key-free record.
     */
    fun migrateLegacy(serverUrl: String?): CustomRtmpDestination? {
        val server = serverUrl?.trim().orEmpty()
        if (server.isEmpty()) return null
        return CustomRtmpDestination(
            id = LEGACY_ID,
            name = LEGACY_NAME,
            serverUrl = server
        )
    }

    /**
     * The Manual RTMP leg resolves through its record. Until the user saves a
     * server, that record was never created, so GO LIVE silently dropped the
     * leg. This adds the record IN MEMORY from the live server field, when the
     * list has none and the server is a valid rtmp(s) address. Nothing is
     * persisted here; an explicit save still writes the store.
     */
    fun withLiveManual(
        stored: List<CustomRtmpDestination>,
        liveServer: String?
    ): List<CustomRtmpDestination> {
        if (stored.any { it.id == LEGACY_ID }) return stored
        val server = liveServer?.trim().orEmpty()
        if (!com.jubersaleem.mobilegamingstreamer.StreamUrlValidator.isValidRtmpServerUrl(server)) {
            return stored
        }
        val record = migrateLegacy(server) ?: return stored
        return stored + record
    }

    /**
     * Merge one migrated/saved legacy record into the stored list:
     * replaces the same-id entry (preserving its position), appends
     * otherwise. Never duplicates ids; never exceeds the cap (an
     * over-cap append is dropped — the UI refuses it first).
     */
    fun upsert(
        stored: List<CustomRtmpDestination>,
        entry: CustomRtmpDestination
    ): List<CustomRtmpDestination> {
        val index = stored.indexOfFirst { it.id == entry.id }
        if (index >= 0) {
            return stored.toMutableList().also { it[index] = entry }
        }
        if (stored.size >= MAX_DESTINATIONS) return stored
        return stored + entry
    }

    /** Remove one destination by id (unknown ids leave the list alone). */
    fun remove(stored: List<CustomRtmpDestination>, id: String): List<CustomRtmpDestination> {
        if (stored.none { it.id == id }) return stored
        return stored.filterNot { it.id == id }
    }
}

/**
 * Versioned prefs codec for the destination list (`v1`, one
 * URL-encoded record per line: id, name, server, created, updated).
 * Tolerant: blank/garbage lines drop, unknown versions decode to
 * empty (never throw, never half-records).
 */
object CustomDestinationCodec {
    private const val VERSION = "v1"
    const val PREFS_KEY = "custom_rtmp_destinations_v1"

    fun encode(destinations: List<CustomRtmpDestination>): String {
        val lines = mutableListOf(VERSION)
        for (destination in destinations) {
            if (destination.id.isBlank()) continue
            lines.add(
                listOf(
                    enc(destination.id.trim()),
                    enc(destination.name.trim()),
                    enc(destination.serverUrl.trim()),
                    destination.createdAtMs.coerceAtLeast(0L).toString(),
                    destination.updatedAtMs.coerceAtLeast(0L).toString()
                ).joinToString("\t")
            )
        }
        return lines.joinToString("\n")
    }

    fun decode(raw: String?): List<CustomRtmpDestination> {
        if (raw.isNullOrBlank()) return emptyList()
        try {
            val lines = raw.lines()
            if (lines.firstOrNull()?.trim() != VERSION) return emptyList()
            val out = mutableListOf<CustomRtmpDestination>()
            for (line in lines.drop(1)) {
                if (line.isBlank()) continue
                val parts = line.split("\t")
                if (parts.size != 5) continue
                val id = dec(parts[0]).trim()
                if (id.isEmpty()) continue
                if (out.any { it.id == id }) continue
                out.add(
                    CustomRtmpDestination(
                        id = id,
                        name = dec(parts[1]),
                        serverUrl = dec(parts[2]),
                        createdAtMs = parts[3].toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
                        updatedAtMs = parts[4].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                    )
                )
                if (out.size >= CustomDestinationPolicy.MAX_DESTINATIONS) break
            }
            return out
        } catch (_: Exception) {
            return emptyList()
        }
    }

    private fun enc(raw: String): String = try {
        java.net.URLEncoder.encode(raw, "UTF-8")
    } catch (_: Exception) {
        ""
    }

    private fun dec(raw: String): String = try {
        java.net.URLDecoder.decode(raw, "UTF-8")
    } catch (_: Exception) {
        ""
    }
}

/** Versioned prefs codec for [LiveSelection] (`v1|youtube|id,id,…`). */
object LiveSelectionCodec {
    private const val VERSION = "v1"
    const val PREFS_KEY = "live_selection_v1"

    fun encode(selection: LiveSelection): String {
        val flag = if (selection.youtube) "1" else "0"
        val ids = selection.customIds.filter { it.isNotBlank() }.joinToString(",")
        return VERSION + "|" + flag + "|" + ids
    }

    fun decode(raw: String?): LiveSelection {
        if (raw.isNullOrBlank()) return LiveSelection()
        try {
            val parts = raw.split("|")
            if (parts.size != 3 || parts[0] != VERSION) return LiveSelection()
            val youtube = parts[1] == "1"
            val ids = parts[2].split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            return LiveSelection(youtube = youtube, customIds = ids)
        } catch (_: Exception) {
            return LiveSelection()
        }
    }
}

/**
 * Selection gating + legacy mapping (pure).
 *
 * [blockReason] is the GO LIVE gate: null = allowed, else the exact
 * user-facing line. YouTube needs a linked account; every selected
 * custom needs a valid URL + key. Legacy [StreamDestination] mapping
 * keeps the persisted single-selection and existing dashboards
 * meaningful during migration.
 */
object LiveSelectionPolicy {
    /**
     * GO LIVE gate over the multi-select model. [hasKey] reports vault
     * key presence per custom id (never the key itself).
     */
    fun blockReason(
        selection: LiveSelection,
        customs: List<CustomRtmpDestination>,
        hasKey: (String) -> Boolean,
        youTubeLinked: Boolean,
        youTubeChannelMissing: Boolean = false
    ): String? {
        if (selection.isEmpty()) return "Select at least one destination first."
        if (selection.youtube && !youTubeLinked) {
            return "Link your YouTube account first — GO LIVE provisions the broadcast on your channel."
        }
        // Signed in, but the account has no channel: GO LIVE cannot
        // provision anything, and "link your account" would be a lie
        // (the account IS linked). Name the actual fix.
        if (selection.youtube && youTubeChannelMissing) {
            return "Google sign-in worked, but this account has no YouTube channel. " +
                "Create one at youtube.com/create_channel, then tap GO LIVE again."
        }
        val byId = customs.associateBy { it.id }
        for (id in selection.customIds) {
            val destination = byId[id] ?: return "A selected destination no longer exists. Review your selection."
            when (CustomDestinationPolicy.statusOf(destination, hasKey(id))) {
                ManualRtmpStatus.CONFIGURED -> { }
                ManualRtmpStatus.MISSING_SERVER,
                ManualRtmpStatus.INVALID_SERVER ->
                    return "“${destination.displayName()}” needs a valid RTMP server URL."
                ManualRtmpStatus.MISSING_KEY ->
                    return "“${destination.displayName()}” needs its stream key."
            }
        }
        return null
    }

    /** One-line selection summary for the Stream page header. */
    fun describe(
        selection: LiveSelection,
        customs: List<CustomRtmpDestination>,
        youTubeLinked: Boolean
    ): String {
        if (selection.isEmpty()) return "No destination selected"
        val parts = mutableListOf<String>()
        if (selection.youtube) {
            parts.add(if (youTubeLinked) "YouTube — Linked" else "YouTube — Not connected")
        }
        val byId = customs.associateBy { it.id }
        for (id in selection.customIds) {
            parts.add(byId[id]?.displayName() ?: "Removed destination")
        }
        return parts.joinToString(" + ")
    }

    /**
     * Resolve the ordered GO LIVE outputs: YouTube Direct first (when
     * selected), then the selected customs in selection order. Unknown
     * ids drop (the gate refuses them first — this never invents one).
     */
    fun orderedOutputs(
        selection: LiveSelection,
        customs: List<CustomRtmpDestination>
    ): List<OutputRef> {
        val out = mutableListOf<OutputRef>()
        if (selection.youtube) {
            out.add(
                OutputRef(
                    id = CustomDestinationPolicy.YOUTUBE_ID,
                    label = CustomDestinationPolicy.YOUTUBE_LABEL,
                    serverUrl = "",
                    isYouTube = true
                )
            )
        }
        val byId = customs.associateBy { it.id }
        for (id in selection.customIds) {
            val destination = byId[id] ?: continue
            out.add(
                OutputRef(
                    id = destination.id,
                    label = destination.displayName(),
                    serverUrl = destination.serverUrl.trim(),
                    isYouTube = false
                )
            )
        }
        return out
    }

    /**
     * Legacy mapping: the persisted single-selection becomes an
     * equivalent multi-select (manual/dual resolve to the legacy
     * default custom id when it exists).
     */
    fun fromLegacy(
        selection: StreamDestination,
        legacyCustomId: String?
    ): LiveSelection {
        val custom = listOfNotNull(legacyCustomId)
        return when (selection) {
            StreamDestination.NONE -> LiveSelection()
            StreamDestination.YOUTUBE -> LiveSelection(youtube = true)
            StreamDestination.MANUAL_RTMP -> LiveSelection(customIds = custom)
            StreamDestination.DUAL -> LiveSelection(youtube = true, customIds = custom)
        }
    }

    /** Multi-select back to the closest legacy selection (dashboards). */
    fun toLegacy(selection: LiveSelection): StreamDestination {
        return when {
            selection.youtube && selection.customIds.isNotEmpty() -> StreamDestination.DUAL
            selection.youtube -> StreamDestination.YOUTUBE
            selection.customIds.isNotEmpty() -> StreamDestination.MANUAL_RTMP
            else -> StreamDestination.NONE
        }
    }
}
