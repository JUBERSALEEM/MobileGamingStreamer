package com.jubersaleem.mobilegamingstreamer.scene

/**
 * K10 scene/collection import/export: a versioned text envelope over the
 * four existing store codecs (scenes, sources, collections, themes).
 * Pure Kotlin (no Android) — the activity only moves bytes to/from a
 * document and shows [ImportPreview]; every decision here is unit-tested.
 *
 * Envelope (collision-free: no codec emits a line starting with `#` —
 * every encoded line starts with a version tag, a record prefix, or the
 * `===` block separator — and [SceneConfigCodec.escape] forbids raw
 * newlines inside fields):
 *
 *     mgs-exchange:v1
 *     #scenes
 *     <SceneConfigCodec.encodeStore>
 *     #sources
 *     <SceneSourceRegistry.encodeSources>
 *     #collections
 *     <SceneCollectionCodec.encodeCollections>
 *     #themes
 *     <SceneThemes.encodeThemes>
 *
 * Import discipline:
 * - STRICT envelope: wrong/missing version, over-size payload, or a
 *   duplicated section rejects the whole file ([Rejection] explains why —
 *   the live store is never touched by a rejected file).
 * - TOLERANT sections: each section decodes through its store codec
 *   (bad rows drop, unknown versions decode to empty, unknown `#...`
 *   sections are skipped for forward compatibility). A file with zero
 *   valid records anywhere is rejected as empty.
 * - UNSAFE media stripped: imported media URIs outside
 *   [isValidImageUri] (remote URLs, overlong strings) are nulled
 *   (counted in [ImportPreview.strippedUris], never silently kept) —
 *   a crafted file can never smuggle a remote fetch into the
 *   registry. The gate matches decodeLayer exactly, so import can
 *   neither keep what the store rejects nor strip what it accepts.
 * - ID REMAP: every imported id is replaced with a fresh one against the
 *   merged store, and internal refs (layer→source, collection→scene) are
 *   rewritten through the remap. Imports can never collide with — and
 *   therefore never overwrite — existing records.
 * - NO SILENT OVERWRITE: commit keeps every existing record; imported
 *   records that exceed a store cap are dropped and counted
 *   ([ImportReport.dropped]), never squeezed in by eviction.
 */
/** Public: the exchange preview crosses public UI-state boundaries (dialog + shell state). */
object SceneExchange {
    /** Envelope version line. Bump on any envelope change (old files keep parsing). */
    const val ENVELOPE_VERSION = "mgs-exchange:v1"

    /**
     * Largest accepted payload. A maxed-out legit export is ~300KB
     * (16 scenes × 4 layers + 64 sources, all URI-maxed); the cap sits
     * at 3× headroom and rejects hostile multi-megabyte pastes before
     * any split/decode work.
     */
    const val MAX_EXCHANGE_CHARS = 1_000_000

    private const val SECTION_SCENES = "#scenes"
    private const val SECTION_SOURCES = "#sources"
    private const val SECTION_COLLECTIONS = "#collections"
    private const val SECTION_THEMES = "#themes"

    const val REJECT_EMPTY = "That file is empty."
    const val REJECT_TOO_LARGE = "That file is too large to import."
    const val REJECT_NOT_EXCHANGE = "That isn't a Mobile Gaming Streamer exchange file."
    const val REJECT_DUPLICATE_SECTION = "That file is corrupt (a section repeats)."
    const val REJECT_NO_RECORDS = "That file holds no valid scenes, sources, collections, or themes."

    /**
     * Parsed import, ids NOT yet remapped. The UI shows this for
     * confirmation; [commit] turns an accepted preview into merged
     * stores. [droppedBlocks] counts scene blocks that failed decode
     * (reported so a partial import is never a mystery).
     */
    data class ImportPreview(
        val scenes: List<StreamScene>,
        val sources: List<StreamSceneSource>,
        val collections: List<StreamSceneCollection>,
        val themes: List<StreamSceneTheme>,
        val droppedBlocks: Int,
        val strippedUris: Int,
        val unknownSections: List<String>
    )

    /** Parse outcome: a confirmable preview, or a rejection reason. Never throws. */
    sealed interface ImportResult {
        data class Parsed(val preview: ImportPreview) : ImportResult
        data class Rejected(val reason: String) : ImportResult
    }

    /**
     * Merged stores after [commit]: every existing record kept
     * (identity-identical), imported records appended with remapped ids.
     * [imported]/[dropped] count the accepted/rejected-per-cap records
     * per section so the UI can report exactly what landed.
     */
    data class ImportReport(
        val scenes: List<StreamScene>,
        val sources: List<StreamSceneSource>,
        val collections: List<StreamSceneCollection>,
        val themes: List<StreamSceneTheme>,
        val importedScenes: Int,
        val droppedScenes: Int,
        val importedSources: Int,
        val droppedSources: Int,
        val importedCollections: Int,
        val droppedCollections: Int,
        val importedThemes: Int,
        val droppedThemes: Int
    )

    /** Whole-studio export: all four sections, always (empties included). */
    fun exportPackage(
        scenes: List<StreamScene>,
        sources: List<StreamSceneSource>,
        collections: List<StreamSceneCollection>,
        themes: List<StreamSceneTheme>
    ): String = listOf(
        ENVELOPE_VERSION,
        SECTION_SCENES,
        SceneConfigCodec.encodeStore(scenes),
        SECTION_SOURCES,
        SceneSourceRegistry.encodeSources(sources),
        SECTION_COLLECTIONS,
        SceneCollectionCodec.encodeCollections(collections),
        SECTION_THEMES,
        SceneThemes.encodeThemes(themes)
    ).joinToString("\n")

    /** Strict-envelope / tolerant-section parse. Never throws. */
    fun previewImport(raw: String?): ImportResult {
        if (raw.isNullOrBlank()) return ImportResult.Rejected(REJECT_EMPTY)
        try {
            if (raw.length > MAX_EXCHANGE_CHARS) return ImportResult.Rejected(REJECT_TOO_LARGE)
            val lines = raw.split("\n")
            if (lines.isEmpty() || lines[0] != ENVELOPE_VERSION) {
                return ImportResult.Rejected(REJECT_NOT_EXCHANGE)
            }
            // Section split: any `#` line is a boundary (unknown ones
            // skipped for forward compatibility); a repeated KNOWN
            // section is ambiguous → reject.
            val blobs = mutableMapOf<String, MutableList<String>>()
            val seen = mutableSetOf<String>()
            val unknown = mutableListOf<String>()
            var current: String? = null
            for (line in lines.drop(1)) {
                if (line.startsWith("#")) {
                    if (line == SECTION_SCENES || line == SECTION_SOURCES ||
                        line == SECTION_COLLECTIONS || line == SECTION_THEMES
                    ) {
                        if (!seen.add(line)) return ImportResult.Rejected(REJECT_DUPLICATE_SECTION)
                        current = line
                        blobs[current] = mutableListOf()
                    } else {
                        if (!unknown.contains(line)) unknown.add(line)
                        current = null
                    }
                } else if (current != null) {
                    blobs[current]!!.add(line)
                }
            }
            val sceneBlob = blobs[SECTION_SCENES]?.joinToString("\n")
            val scenes = SceneConfigCodec.decodeStore(sceneBlob)
            val droppedBlocks = if (sceneBlob.isNullOrBlank()) {
                0
            } else {
                sceneBlob.split("\n===\n").count { SceneConfigCodec.decodeScene(it) == null }
            }
            // Unsafe media never enters the store: strip non-allowlisted
            // source URIs (layer URIs were already gated by decodeLayer,
            // which drops the row instead).
            var stripped = 0
            val sources = SceneSourceRegistry.decodeSources(
                blobs[SECTION_SOURCES]?.joinToString("\n")
            ).map { source ->
                val uri = source.mediaUri
                if (uri != null && !isValidImageUri(uri)) {
                    stripped += 1
                    source.copy(mediaUri = null)
                } else {
                    source
                }
            }
            val collections = SceneCollectionCodec.decodeCollections(
                blobs[SECTION_COLLECTIONS]?.joinToString("\n")
            )
            val themes = SceneThemes.decodeThemes(
                blobs[SECTION_THEMES]?.joinToString("\n")
            )
            if (scenes.isEmpty() && sources.isEmpty() && collections.isEmpty() && themes.isEmpty()) {
                return ImportResult.Rejected(REJECT_NO_RECORDS)
            }
            return ImportResult.Parsed(
                ImportPreview(
                    scenes = scenes,
                    sources = sources,
                    collections = collections,
                    themes = themes,
                    droppedBlocks = droppedBlocks,
                    strippedUris = stripped,
                    unknownSections = unknown
                )
            )
        } catch (_: Exception) {
            return ImportResult.Rejected(REJECT_NO_RECORDS)
        }
    }

    /**
     * Merges an accepted [preview] into the current stores: fresh ids
     * for every imported record, internal refs rewritten, names
     * uniquified, existing records kept verbatim, caps enforced by
     * dropping the imported overflow (counted, never silent). Never
     * throws; never returns fewer existing records than it received.
     */
    fun commit(
        preview: ImportPreview,
        scenes: List<StreamScene>,
        sources: List<StreamSceneSource>,
        collections: List<StreamSceneCollection>,
        themes: List<StreamSceneTheme>
    ): ImportReport {
        try {
            // Sources first: scene layers rewrite through this map.
            val sourceIdMap = mutableMapOf<String, String>()
            val mergedSources = sources.toMutableList()
            var importedSources = 0
            var droppedSources = 0
            for (source in preview.sources) {
                if (mergedSources.size >= MAX_STORED_SOURCES) {
                    droppedSources += 1
                    continue
                }
                val fresh = SceneSourceRegistry.freshSourceId(mergedSources)
                sourceIdMap[source.id] = fresh
                mergedSources.add(
                    source.copy(
                        id = fresh,
                        name = uniqueName(
                            mergedSources.map { it.name }.toSet(),
                            SceneSourceRegistry.repairedName(source.name),
                            MAX_SOURCE_NAME_CHARS
                        )
                    )
                )
                importedSources += 1
            }
            // Scenes: remap ids, rewrite layer source refs (dangling
            // refs survive for the K2 bind to heal on save).
            val sceneIdMap = mutableMapOf<String, String>()
            val mergedScenes = scenes.toMutableList()
            var importedScenes = 0
            var droppedScenes = 0
            for (scene in preview.scenes) {
                if (mergedScenes.size >= MAX_STORED_SCENES) {
                    droppedScenes += 1
                    continue
                }
                val fresh = SceneConfigCodec.freshSceneId(mergedScenes)
                sceneIdMap[scene.id] = fresh
                mergedScenes.add(
                    scene.copy(
                        id = fresh,
                        name = uniqueName(
                            mergedScenes.map { it.name }.toSet(),
                            scene.name,
                            MAX_SCENE_NAME_CHARS
                        ),
                        layers = scene.layers.map { layer ->
                            val mapped = sourceIdMap[layer.sourceId]
                            if (mapped != null) layer.copy(sourceId = mapped) else layer
                        }
                    )
                )
                importedScenes += 1
            }
            // Collections: remap ids, rewrite member refs (members
            // pointing outside the imported set are pruned — the
            // collection references scenes by the NEW ids only).
            val mergedCollections = collections.toMutableList()
            var importedCollections = 0
            var droppedCollections = 0
            for (collection in preview.collections) {
                if (mergedCollections.size >= MAX_STORED_COLLECTIONS) {
                    droppedCollections += 1
                    continue
                }
                mergedCollections.add(
                    collection.copy(
                        id = SceneCollectionCodec.freshCollectionId(mergedCollections),
                        name = uniqueName(
                            mergedCollections.map { it.name }.toSet(),
                            SceneCollectionCodec.repairedName(collection.name),
                            MAX_COLLECTION_NAME_CHARS
                        ),
                        sceneIds = collection.sceneIds.mapNotNull { sceneIdMap[it] }
                    )
                )
                importedCollections += 1
            }
            // Themes: remap ids (unreferenced by scenes — pure palette
            // records), uniquify names.
            val mergedThemes = themes.toMutableList()
            var importedThemes = 0
            var droppedThemes = 0
            for (theme in preview.themes) {
                if (mergedThemes.size >= MAX_STORED_THEMES) {
                    droppedThemes += 1
                    continue
                }
                mergedThemes.add(
                    theme.copy(
                        id = SceneThemes.freshThemeId(mergedThemes),
                        name = uniqueName(
                            mergedThemes.map { it.name }.toSet(),
                            SceneThemes.repairedName(theme.name),
                            MAX_THEME_NAME_CHARS
                        )
                    )
                )
                importedThemes += 1
            }
            return ImportReport(
                scenes = mergedScenes,
                sources = mergedSources,
                collections = mergedCollections,
                themes = mergedThemes,
                importedScenes = importedScenes,
                droppedScenes = droppedScenes,
                importedSources = importedSources,
                droppedSources = droppedSources,
                importedCollections = importedCollections,
                droppedCollections = droppedCollections,
                importedThemes = importedThemes,
                droppedThemes = droppedThemes
            )
        } catch (_: Exception) {
            // Commit never half-merges: on any failure the existing
            // stores pass through untouched and everything imported
            // counts as dropped.
            return ImportReport(
                scenes = scenes,
                sources = sources,
                collections = collections,
                themes = themes,
                importedScenes = 0,
                droppedScenes = preview.scenes.size,
                importedSources = 0,
                droppedSources = preview.sources.size,
                importedCollections = 0,
                droppedCollections = preview.collections.size,
                importedThemes = 0,
                droppedThemes = preview.themes.size
            )
        }
    }

    /**
     * Name uniquifier: [base] unless taken, else "base (imported)",
     * "base (imported 2)"… — truncated to [maxChars] (suffix kept
     * readable by trimming the stem first).
     */
    private fun uniqueName(used: Set<String>, base: String, maxChars: Int): String {
        val stem = if (base.isBlank()) "Imported" else base.take(maxChars)
        if (!used.contains(stem)) return stem
        var candidate = fittedName(stem, " (imported)", maxChars)
        if (!used.contains(candidate)) return candidate
        var n = 2
        while (used.contains(fittedName(stem, " (imported $n)", maxChars))) n += 1
        return fittedName(stem, " (imported $n)", maxChars)
    }

    private fun fittedName(stem: String, suffix: String, maxChars: Int): String {
        if (stem.length + suffix.length <= maxChars) return stem + suffix
        return stem.take((maxChars - suffix.length).coerceAtLeast(0)) + suffix
    }
}
