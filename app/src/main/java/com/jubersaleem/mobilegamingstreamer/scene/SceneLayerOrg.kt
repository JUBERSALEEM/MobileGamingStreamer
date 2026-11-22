package com.jubersaleem.mobilegamingstreamer.scene

/**
 * K5 layer organization: reorder, duplicate, lock, and the canvas
 * edit gate. Pure Kotlin: no Android, threads, or I/O. The activity
 * handlers are thin wrappers (same funnel + persist); all decisions
 * are tested here.
 *
 * Conventions (pinned by tests):
 * - List order is back-to-front (front = later in the list); the
 *   activity reassigns zOrder 1..N via `normalizedZ` after every
 *   structural edit, so provisional z values never persist.
 * - Lock gates GEOMETRY (canvas move/resize/rotate, inspector
 *   writes) — never selection, visibility, or deletion. A locked
 *   layer still taps-to-select and still shows its inspector
 *   (read-only) so its state stays inspectable.
 * - Duplicates keep explicit same-kind source refs (sharing is
 *   override-safe: edits land in overrides, never the source) and
 *   shed implicit/dangling/mismatched refs via the K2 detach rule,
 *   so a duplicate never couples to the original's private source.
 *   The duplicate starts UNLOCKED (a locked copy you cannot move
 *   would be a trap) and copies visibility.
 * - Groups are deliberately NOT modeled: the flat z-normalized list
 *   is the single ordering truth shared by resolve, preview, GL,
 *   and delivery. Nested membership would need ordering/render
 *   surgery across all four — the conditional K5 item stays
 *   deferred with this rationale (see docs/K5_LAYER_ORG.md).
 */
internal object SceneLayerOrg {
    /** Canvas/inspector geometry gate: locked layers reject edits. */
    fun isEditable(layer: StreamSceneLayer): Boolean = !layer.locked

    fun toggleLock(layer: StreamSceneLayer): StreamSceneLayer =
        layer.copy(locked = !layer.locked)

    /**
     * Stepwise reorder (mirrors the activity's long-standing rule):
     * towardFront moves later in the list. Unknown ids and list
     * edges are no-ops (never crash).
     */
    fun moveLayer(
        layers: List<StreamSceneLayer>,
        layerId: String,
        towardFront: Boolean
    ): List<StreamSceneLayer> {
        val index = layers.indexOfFirst { it.id == layerId }
        if (index < 0) return layers
        val swapWith = if (towardFront) index + 1 else index - 1
        if (swapWith !in layers.indices) return layers
        val reordered = layers.toMutableList()
        val moved = reordered.removeAt(index)
        reordered.add(swapWith, moved)
        return reordered
    }

    /**
     * Jump to the front (list end) or back (list start). Already
     * there / unknown ids are no-ops.
     */
    fun moveLayerToEdge(
        layers: List<StreamSceneLayer>,
        layerId: String,
        toFront: Boolean
    ): List<StreamSceneLayer> {
        val index = layers.indexOfFirst { it.id == layerId }
        if (index < 0) return layers
        if (toFront && index == layers.lastIndex) return layers
        if (!toFront && index == 0) return layers
        val reordered = layers.toMutableList()
        val moved = reordered.removeAt(index)
        if (toFront) reordered.add(moved) else reordered.add(0, moved)
        return reordered
    }

    /**
     * Duplicate a placement under [freshId]: same geometry/content/
     * visibility, explicit same-kind refs kept, implicit/dangling/
     * mismatched refs shed (K2 detach — the persist-rebind mints
     * fresh private slots), lock cleared.
     */
    fun duplicateLayer(
        layer: StreamSceneLayer,
        freshId: String,
        sources: List<StreamSceneSource>
    ): StreamSceneLayer {
        val detached =
            SceneSourceRegistry.detachImplicitRefs(listOf(layer), sources).single()
        return detached.copy(id = freshId, locked = false)
    }

    /** Inserts [dup] directly after [originalId] (append if missing). */
    fun insertAfter(
        layers: List<StreamSceneLayer>,
        originalId: String,
        dup: StreamSceneLayer
    ): List<StreamSceneLayer> {
        val index = layers.indexOfFirst { it.id == originalId }
        if (index < 0) return layers + dup
        return layers.subList(0, index + 1) + dup + layers.subList(index + 1, layers.size)
    }
}
