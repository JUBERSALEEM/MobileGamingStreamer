package com.jubersaleem.mobilegamingstreamer.scene

/**
 * K2 reusable source registry: pure model, binding rules, and the
 * `sources:v1` store codec. Pure Kotlin: no Android, threads, or I/O.
 *
 * Core rule: SOURCES own reusable content (one identity); LAYERS are
 * scene-local placements that reference a source by id and keep their
 * own geometry, style, and EXPLICIT overrides (`overrideText` /
 * `overrideUri` — null means "inherit from the source", so sharing is
 * never accidental shared mutable state).
 *
 * Every layer also carries embedded fallback content (the pre-K2
 * `text` / `imageUri` fields). Resolution order per placement:
 * override → source content → embedded fallback. A dangling or
 * kind-mismatched reference degrades to the embedded fallback and
 * the binder heals the registry from it — scenes can never be
 * silently corrupted by source edits or partial stores.
 *
 * Migration: pre-K2 layers have a blank `sourceId` ("implicit
 * legacy"); binding materializes one deterministic implicit source
 * per such layer (`implicitSourceId`, injective over
 * scene/layer ids), so the first bind is byte-identical in rendered
 * content and repeat binds are stable (no id churn, no rewrites).
 * Implicit sources with zero placements are garbage-collected;
 * explicit (user-created or user-touched) sources survive as a
 * library even with zero placements.
 *
 * Deletion rule: a referenced source CANNOT be deleted (refused, with
 * a placement count for the UI message); remove its placements first.
 * Removing a placement never deletes its source.
 */
internal const val MAX_STORED_SOURCES = 64
internal const val MAX_SOURCE_NAME_CHARS = 40
internal const val REPAIRED_SOURCE_NAME = "Untitled source"

/**
 * One reusable content source. Public: UI state crosses public
 * composable boundaries like [StreamScene]. Content validity is
 * render-gated (invalid content renders as absent, exactly like an
 * invalid layer), never a storage gate — records are preserved.
 */
data class StreamSceneSource(
    val id: String,
    val name: String,
    val kind: SceneLayerKind,
    val text: String = "",
    val mediaUri: String? = null,
    val implicit: Boolean = false
)

internal object SceneSourceRegistry {
    const val VERSION = "sources:v1"
    private const val SOURCE_PREFIX = "source:"

    /** First unused `source-N` id (deterministic). */
    fun freshSourceId(sources: List<StreamSceneSource>): String {
        val used = sources.map { it.id }.toSet()
        var n = sources.size + 1
        while (used.contains("source-$n")) n += 1
        return "source-$n"
    }

    /** First unused "Source N" display name (deterministic). */
    fun freshSourceName(sources: List<StreamSceneSource>): String {
        val used = sources.map { it.name }.toSet()
        var n = sources.size + 1
        while (used.contains("Source $n")) n += 1
        return "Source $n"
    }

    /** Blank → repaired; overlong → truncated (store discipline). */
    fun repairedName(name: String): String {
        if (name.isBlank()) return REPAIRED_SOURCE_NAME
        return name.take(MAX_SOURCE_NAME_CHARS)
    }

    /**
     * Deterministic implicit-source slot for a scene/layer pair. The
     * length prefix makes the mapping injective: no two pairs share
     * a slot, so migration can never accidentally couple two layers
     * to one source. Internal ids only — the UI shows names.
     */
    fun implicitSourceId(sceneId: String, layerId: String): String =
        "src-" + sceneId.length + "-" + sceneId + "-" + layerId

    /**
     * Creates an explicit source, or null at the cap / with an
     * invalid media URI (TEXT may hold blank transient text, which
     * renders as absent; media kinds may await a URI, which renders
     * as absent until attached).
     */
    fun createSource(
        sources: List<StreamSceneSource>,
        kind: SceneLayerKind,
        name: String,
        text: String = "",
        mediaUri: String? = null
    ): List<StreamSceneSource>? {
        if (sources.size >= MAX_STORED_SOURCES) return null
        val payload = when (kind) {
            SceneLayerKind.TEXT -> text.take(MAX_TEXT_LAYER_CHARS) to null
            SceneLayerKind.IMAGE, SceneLayerKind.VIDEO -> {
                if (mediaUri != null && !isValidImageUri(mediaUri)) return null
                "" to mediaUri
            }
            SceneLayerKind.CLOCK, SceneLayerKind.TIMER,
            SceneLayerKind.VIEWERS, SceneLayerKind.STATUS -> "" to null
        }
        return sources + StreamSceneSource(
            id = freshSourceId(sources),
            name = repairedName(name),
            kind = kind,
            text = payload.first,
            mediaUri = payload.second,
            implicit = false
        )
    }

    /**
     * Renames a source (unknown ids are a no-op). Any user touch
     * promotes an implicit source to explicit library membership.
     */
    fun renameSource(
        sources: List<StreamSceneSource>,
        id: String,
        name: String
    ): List<StreamSceneSource> = sources.map {
        if (it.id != id) it else it.copy(name = repairedName(name), implicit = false)
    }

    /**
     * Retargets TEXT content (other kinds / unknown ids are a no-op).
     * [promote] claims library membership; private-placement edits
     * pass false so AUTO sources stay AUTO.
     */
    fun updateSourceText(
        sources: List<StreamSceneSource>,
        id: String,
        text: String,
        promote: Boolean = true
    ): List<StreamSceneSource> = sources.map {
        if (it.id != id || it.kind != SceneLayerKind.TEXT) it
        else it.copy(text = text.take(MAX_TEXT_LAYER_CHARS), implicit = if (promote) false else it.implicit)
    }

    /**
     * Retargets IMAGE/VIDEO media (other kinds, unknown ids, and
     * invalid URIs are a no-op — the previous URI keeps rendering).
     */
    fun updateSourceMedia(
        sources: List<StreamSceneSource>,
        id: String,
        mediaUri: String,
        promote: Boolean = true
    ): List<StreamSceneSource> {
        if (!isValidImageUri(mediaUri)) return sources
        return sources.map {
            if (it.id != id) it
            else if (it.kind != SceneLayerKind.IMAGE && it.kind != SceneLayerKind.VIDEO) it
            else it.copy(mediaUri = mediaUri, implicit = if (promote) false else it.implicit)
        }
    }

    /**
     * Deletes a source, or null when refusal is required: unknown
     * ids and REFERENCED sources are never deleted (the caller
     * reports [placementRefCount]; remove placements first).
     */
    fun deleteSource(
        sources: List<StreamSceneSource>,
        scenes: List<StreamScene>,
        id: String
    ): List<StreamSceneSource>? {
        if (sources.none { it.id == id }) return null
        if (placementRefCount(scenes, id) > 0) return null
        return sources.filterNot { it.id == id }
    }

    /** Placements referencing [sourceId] across all [scenes]. */
    fun placementRefCount(scenes: List<StreamScene>, sourceId: String): Int {
        if (sourceId.isBlank()) return 0
        return scenes.sumOf { scene -> scene.layers.count { it.sourceId == sourceId } }
    }

    /** Sources with zero placements (GC candidates when implicit). */
    fun orphanSources(
        sources: List<StreamSceneSource>,
        scenes: List<StreamScene>
    ): List<StreamSceneSource> =
        sources.filter { placementRefCount(scenes, it.id) == 0 }

    /**
     * Bakes one placement to a self-contained layer: override wins,
     * else same-kind source content, else the embedded fallback
     * (blank refs, dangling refs, and kind mismatches all degrade to
     * the fallback — never throw, never blank a layer that has
     * fallback content). Blank overrides mean "inherit", matching
     * the codec (which cannot persist a blank-vs-null distinction).
     */
    fun resolvePlacement(
        layer: StreamSceneLayer,
        sources: List<StreamSceneSource>
    ): StreamSceneLayer {
        if (layer.sourceId.isBlank()) return layer
        val source = sources.firstOrNull { it.id == layer.sourceId } ?: return layer
        if (source.kind != layer.kind) return layer
        return when (layer.kind) {
            SceneLayerKind.TEXT ->
                layer.copy(text = layer.overrideText?.ifBlank { null } ?: source.text)
            SceneLayerKind.IMAGE, SceneLayerKind.VIDEO ->
                layer.copy(imageUri = layer.overrideUri?.ifBlank { null } ?: source.mediaUri)
            SceneLayerKind.CLOCK, SceneLayerKind.TIMER,
            SceneLayerKind.VIEWERS, SceneLayerKind.STATUS -> layer
        }
    }

    /** One placement edit: the relayered layer + the retargeted registry. */
    data class PlacementEdit(
        val layer: StreamSceneLayer,
        val sources: List<StreamSceneSource>
    )

    /**
     * Routes a TEXT keystroke to its owner: private (implicit) sources
     * update in place (staying implicit), shared sources are left alone
     * and the placement takes an explicit override, and unbound /
     * dangling / mismatched placements (whose embedded content is what
     * renders) write the embedded field. Never throws.
     */
    fun editPlacementText(
        layer: StreamSceneLayer,
        sources: List<StreamSceneSource>,
        text: String
    ): PlacementEdit {
        if (layer.kind != SceneLayerKind.TEXT) return PlacementEdit(layer, sources)
        val clean = text.take(MAX_TEXT_LAYER_CHARS)
        val source = sources.firstOrNull { it.id == layer.sourceId }
        if (source == null || source.kind != layer.kind) {
            return PlacementEdit(layer.copy(text = clean), sources)
        }
        if (source.implicit) {
            return PlacementEdit(layer, updateSourceText(sources, source.id, clean, promote = false))
        }
        return PlacementEdit(layer.copy(overrideText = clean.ifBlank { null }), sources)
    }

    /**
     * Media twin of [editPlacementText]: invalid URIs and non-media
     * layers are a no-op (previous media keeps rendering).
     */
    fun editPlacementMedia(
        layer: StreamSceneLayer,
        sources: List<StreamSceneSource>,
        mediaUri: String
    ): PlacementEdit {
        if (layer.kind != SceneLayerKind.IMAGE && layer.kind != SceneLayerKind.VIDEO) {
            return PlacementEdit(layer, sources)
        }
        if (!isValidImageUri(mediaUri)) return PlacementEdit(layer, sources)
        val source = sources.firstOrNull { it.id == layer.sourceId }
        if (source == null || source.kind != layer.kind) {
            return PlacementEdit(layer.copy(imageUri = mediaUri), sources)
        }
        if (source.implicit) {
            return PlacementEdit(layer, updateSourceMedia(sources, source.id, mediaUri, promote = false))
        }
        return PlacementEdit(layer.copy(overrideUri = mediaUri), sources)
    }

    /**
     * Detaches a placement into a private copy: implicit placements
     * sync their effective content into their private source (keeping
     * the ref — zero churn); shared/dangling placements bake content
     * into the layer and detach (the rebind mints a private slot).
     * Unbound layers are a no-op. Never throws.
     */
    fun unlinkPlacement(
        layer: StreamSceneLayer,
        sources: List<StreamSceneSource>
    ): PlacementEdit {
        val source = sources.firstOrNull { it.id == layer.sourceId }
        if (source != null && source.kind == layer.kind && source.implicit) {
            val effective = resolvePlacement(layer, sources)
            val synced = sources.map {
                if (it.id != source.id) it
                else it.copy(text = effective.text, mediaUri = effective.imageUri)
            }
            return PlacementEdit(
                layer.copy(
                    text = effective.text,
                    imageUri = effective.imageUri,
                    overrideText = null,
                    overrideUri = null
                ),
                synced
            )
        }
        if (source == null && layer.sourceId.isBlank()) return PlacementEdit(layer, sources)
        val baked = resolvePlacement(layer, sources)
        return PlacementEdit(
            baked.copy(sourceId = "", overrideText = null, overrideUri = null),
            sources
        )
    }

    /**
     * Detaches copied layers for scene duplication: explicit
     * same-kind refs are KEPT (edits land in overrides, so sharing is
     * safe and visible), while implicit, dangling, and mismatched refs
     * are cleared with their overrides (the rebind mints fresh private
     * slots). Keeping an implicit ref across scenes would couple two
     * layers to one private source — silent cross-scene mutation.
     */
    fun detachImplicitRefs(
        layers: List<StreamSceneLayer>,
        sources: List<StreamSceneSource>
    ): List<StreamSceneLayer> {
        val byId = sources.associateBy { it.id }
        return layers.map { layer ->
            val source = byId[layer.sourceId]
            if (source != null && !source.implicit && source.kind == layer.kind) layer
            else layer.copy(sourceId = "", overrideText = null, overrideUri = null)
        }
    }

    /** Bakes every placement of [scene] (delivery + preview path). */
    fun resolveScene(scene: StreamScene, sources: List<StreamSceneSource>): StreamScene =
        scene.copy(layers = scene.layers.map { resolvePlacement(it, sources) })

    /** Bound scenes (refs filled) + registry (healed + GC'd). */
    data class BoundRegistry(
        val scenes: List<StreamScene>,
        val sources: List<StreamSceneSource>
    )

    /**
     * Binds every layer to the registry, healing as it goes:
     * - blank refs adopt their deterministic implicit slot (created
     *   from embedded content when absent; explicit-slot collisions
     *   mint `#n` siblings so migration never joins a layer to a
     *   foreign source);
     * - dangling refs materialize a source WITH the referenced id
     *   from embedded content (repeat-safe: the id is stable);
     * - kind-mismatched refs clear and fall back to the implicit
     *   slot (a foreign-kind record is never overwritten);
     * - at the cap, unbindable layers keep rendering their embedded
     *   fallback and retry on the next bind (never crash, never drop
     *   content).
     * Finally, orphaned IMPLICIT sources are collected; explicit
     * orphans (the user library) survive. Binding is idempotent.
     */
    fun bindScenes(
        scenes: List<StreamScene>,
        sources: List<StreamSceneSource>
    ): BoundRegistry {
        val known = sources.associateBy { it.id }.toMutableMap()
        val healedThisBind = mutableSetOf<String>()
        val boundScenes = scenes.map { scene ->
            scene.copy(
                layers = scene.layers.map { layer -> bindLayer(scene.id, layer, known, healedThisBind) }
            )
        }
        val live = boundScenes.flatMap { it.layers }.map { it.sourceId }.toSet()
        val collected = known.values.filter { !(it.implicit && !live.contains(it.id)) }
        return BoundRegistry(boundScenes, collected)
    }

    private fun bindLayer(
        sceneId: String,
        layer: StreamSceneLayer,
        known: MutableMap<String, StreamSceneSource>,
        healedThisBind: MutableSet<String>
    ): StreamSceneLayer {
        if (layer.sourceId.isBlank()) return adoptImplicitSlot(sceneId, layer, known)
        val target = known[layer.sourceId]
        if (target != null && target.kind == layer.kind) {
            // A co-dangling layer healed this id from DIFFERENT
            // fallback content: do not join it — take a private slot.
            // (Stored records are authoritative and always adopted.)
            if (!healedThisBind.contains(layer.sourceId) ||
                (target.text == layer.text && target.mediaUri == layer.imageUri)
            ) {
                return layer
            }
            return adoptImplicitSlot(sceneId, layer.copy(sourceId = ""), known)
        }
        if (target == null) {
            // Dangling: heal with the referenced id (stable across
            // save/load — the sources key will carry it afterwards).
            if (known.size >= MAX_STORED_SOURCES) return layer
            known[layer.sourceId] = StreamSceneSource(
                id = layer.sourceId,
                name = freshSourceName(known.values.toList()),
                kind = layer.kind,
                text = layer.text,
                mediaUri = layer.imageUri,
                implicit = true
            )
            healedThisBind.add(layer.sourceId)
            return layer
        }
        // Kind mismatch: never overwrite the foreign record — clear
        // the ref and fall back to this layer's implicit slot.
        return adoptImplicitSlot(sceneId, layer.copy(sourceId = ""), known)
    }

    private fun adoptImplicitSlot(
        sceneId: String,
        layer: StreamSceneLayer,
        known: MutableMap<String, StreamSceneSource>
    ): StreamSceneLayer {
        val slot = implicitSourceId(sceneId, layer.id)
        val occupant = known[slot]
        if (occupant != null && occupant.implicit && occupant.kind == layer.kind) {
            return layer.copy(sourceId = slot)
        }
        if (occupant == null && known.size < MAX_STORED_SOURCES) {
            known[slot] = StreamSceneSource(
                id = slot,
                name = freshSourceName(known.values.toList()),
                kind = layer.kind,
                text = layer.text,
                mediaUri = layer.imageUri,
                implicit = true
            )
            return layer.copy(sourceId = slot)
        }
        if (occupant == null) return layer // At cap: fallback renders.
        // Foreign occupant (explicit record or other kind): mint a
        // deterministic `#n` sibling instead of joining it.
        var n = 2
        while (n <= MAX_STORED_SOURCES + 1) {
            val sibling = "$slot#$n"
            val other = known[sibling]
            if (other != null && other.implicit && other.kind == layer.kind &&
                other.text == layer.text && other.mediaUri == layer.imageUri
            ) {
                return layer.copy(sourceId = sibling)
            }
            if (other == null) {
                if (known.size >= MAX_STORED_SOURCES) return layer
                known[sibling] = StreamSceneSource(
                    id = sibling,
                    name = freshSourceName(known.values.toList()),
                    kind = layer.kind,
                    text = layer.text,
                    mediaUri = layer.imageUri,
                    implicit = true
                )
                return layer.copy(sourceId = sibling)
            }
            n += 1
        }
        return layer
    }

    fun encodeSources(sources: List<StreamSceneSource>): String {
        val lines = mutableListOf(VERSION)
        for (source in sources.take(MAX_STORED_SOURCES)) {
            if (source.id.isBlank()) continue
            lines.add(
                SOURCE_PREFIX + SceneConfigCodec.escape(source.id) + "\t" +
                    SceneConfigCodec.escape(repairedName(source.name)) + "\t" +
                    source.kind.name + "\t" +
                    SceneConfigCodec.escape(source.text) + "\t" +
                    SceneConfigCodec.escape(source.mediaUri ?: "") + "\t" +
                    source.implicit
            )
        }
        return lines.joinToString("\n")
    }

    /**
     * Structural decode: valid source records (unknown version →
     * none; unknown lines ignored; duplicate ids keep-first; bad
     * kind/implicit tokens drop the row). Content is stored
     * leniently (render-gated later) so decode never loses records.
     */
    fun decodeSources(encoded: String?): List<StreamSceneSource> {
        if (encoded == null) return emptyList()
        val lines = encoded.split("\n")
        if (lines.isEmpty() || lines[0] != VERSION) return emptyList()
        val sources = mutableListOf<StreamSceneSource>()
        val seenIds = mutableSetOf<String>()
        for (line in lines.drop(1)) {
            if (!line.startsWith(SOURCE_PREFIX)) continue
            val fields = line.removePrefix(SOURCE_PREFIX).split("\t")
            if (fields.size != 6) continue
            val id = SceneConfigCodec.unescape(fields[0]) ?: continue
            if (id.isBlank()) continue
            if (!seenIds.add(id)) continue
            val name = repairedName(SceneConfigCodec.unescape(fields[1]) ?: continue)
            val kind = try {
                SceneLayerKind.valueOf(fields[2])
            } catch (_: IllegalArgumentException) {
                continue
            }
            val text = SceneConfigCodec.unescape(fields[3]) ?: continue
            val uriRaw = SceneConfigCodec.unescape(fields[4]) ?: continue
            val implicit = when (fields[5]) {
                "true" -> true
                "false" -> false
                else -> continue
            }
            sources.add(
                StreamSceneSource(
                    id = id,
                    name = name,
                    kind = kind,
                    text = text,
                    mediaUri = uriRaw.ifBlank { null },
                    implicit = implicit
                )
            )
            if (sources.size >= MAX_STORED_SOURCES) break
        }
        return sources
    }

    /** Pure load resolution: the prefs-store decision core, JVM-tested. */
    data class ResolvedSourceStore(
        val sources: List<StreamSceneSource>,
        val scenes: List<StreamScene>,
        val repairedEncoding: String,
        val rewriteSources: Boolean
    )

    /**
     * Resolves the stored registry against [scenes]: decode, bind
     * (implicit materialization + dangling heal + implicit GC), and
     * rewrite only when the repaired form differs (load idempotent,
     * migration repeat-safe). Never throws, never drops scenes.
     */
    fun resolveStoredSources(
        storedSources: String?,
        scenes: List<StreamScene>
    ): ResolvedSourceStore {
        val bound = bindScenes(scenes, decodeSources(storedSources))
        val repaired = encodeSources(bound.sources)
        return ResolvedSourceStore(
            sources = bound.sources,
            scenes = bound.scenes,
            repairedEncoding = repaired,
            rewriteSources = repaired != (storedSources ?: "")
        )
    }

    /** Pure save resolution: canonical registry + encoding. */
    data class ResolvedSourceSave(
        val sources: List<StreamSceneSource>,
        val encoding: String
    )

    fun resolveSourceSave(
        sources: List<StreamSceneSource>,
        scenes: List<StreamScene>
    ): ResolvedSourceSave {
        // Bind first (idempotent for already-bound state), then
        // round-trip through the codec so saves are always canonical.
        val bound = bindScenes(scenes, sources)
        val canonical = decodeSources(encodeSources(bound.sources))
        return ResolvedSourceSave(canonical, encodeSources(canonical))
    }
}
