package com.jubersaleem.mobilegamingstreamer.scene

/**
 * R6 Layer Manager decision core: front-first display order,
 * drag-reorder to a display index, stepper enablement, and the row
 * vocabulary (titles, kind tags, status suffixes). Pure Kotlin: no
 * Android, threads, or I/O.
 *
 * Ordering truth stays with K5: list order is back-to-front and the
 * activity reassigns zOrder 1..N via [StreamScene.normalizedZ] after
 * every structural edit. [moveLayerToIndex] returns LIST order (for
 * that funnel) — never hand-made z values.
 */
internal object LayerManagerPolicy {
    /**
     * Front-first display order: back-to-front draw order (z, then
     * id) reversed, so the top row draws last.
     */
    fun displayOrder(layers: List<StreamSceneLayer>): List<StreamSceneLayer> =
        layers.sortedWith(compareBy({ it.zOrder }, { it.id })).asReversed()

    /**
     * Drag-reorders [layerId] to front-first display index [toIndex]
     * (clamped to the list). Returns the new LIST order for the
     * normalizedZ funnel; unknown ids return the input unchanged.
     */
    fun moveLayerToIndex(
        layers: List<StreamSceneLayer>,
        layerId: String,
        toIndex: Int
    ): List<StreamSceneLayer> {
        val from = layers.indexOfFirst { it.id == layerId }
        if (from < 0) return layers
        val clamped = toIndex.coerceIn(0, layers.lastIndex)
        // Display index d maps to list index (n-1-d): front (d=0)
        // is the list end, back (d=n-1) the list start.
        val target = layers.lastIndex - clamped
        if (from == target) return layers.toList()
        val reordered = layers.toMutableList()
        val moved = reordered.removeAt(from)
        reordered.add(target.coerceIn(0, reordered.size), moved)
        return reordered
    }

    /** Stepper enablement in front-first display coordinates. */
    fun canMoveTowardFront(displayIndex: Int): Boolean = displayIndex > 0

    fun canMoveTowardBack(displayIndex: Int, size: Int): Boolean = displayIndex < size - 1

    /** Row title vocabulary (content-first for text, kind-first otherwise). */
    fun layerTitle(layer: StreamSceneLayer): String = when (layer.kind) {
        SceneLayerKind.IMAGE -> "Image layer"
        SceneLayerKind.VIDEO -> "Video layer"
        SceneLayerKind.CLOCK -> "Clock widget"
        SceneLayerKind.TIMER -> "Stream timer"
        SceneLayerKind.VIEWERS -> "Viewer count"
        SceneLayerKind.STATUS -> "On-air status"
        SceneLayerKind.TEXT -> if (layer.text.isBlank()) "(empty text)" else layer.text
    }

    /** Short kind tag for row subtitles and picker reuse lines. */
    fun kindTag(kind: SceneLayerKind): String = when (kind) {
        SceneLayerKind.TEXT -> "TEXT"
        SceneLayerKind.IMAGE -> "IMAGE"
        SceneLayerKind.VIDEO -> "VIDEO"
        SceneLayerKind.CLOCK -> "CLOCK"
        SceneLayerKind.TIMER -> "TIMER"
        SceneLayerKind.VIEWERS -> "VIEWERS"
        SceneLayerKind.STATUS -> "STATUS"
    }

    /** Visibility/lock suffix appended to the row subtitle. */
    fun statusSuffix(layer: StreamSceneLayer): String =
        (if (layer.enabled) "" else " • hidden") +
            (if (layer.locked) " • locked" else "")
}
