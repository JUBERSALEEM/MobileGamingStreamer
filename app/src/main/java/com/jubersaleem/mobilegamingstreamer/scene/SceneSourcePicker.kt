package com.jubersaleem.mobilegamingstreamer.scene

/**
 * R7 Source Picker decision core: library display order, place /
 * create enablement, row vocabulary, and the delete-refusal rule.
 * Pure Kotlin: no Android, threads, or I/O.
 *
 * Conventions (pinned by tests):
 * - The picker shows every source: explicit library membership
 *   first, AUTO (implicit) placements after, stored order kept
 *   inside each group (creation order is the stable mental model;
 *   refcounts make sharing explicit).
 * - `createSource` is LIBRARY-ONLY: it mints a source the user
 *   places later. A brand-new thing in the scene NOW goes through
 *   the direct-add actions (the manager's ADD buttons), never
 *   create-then-place — the picker never places what it creates.
 * - Place is gated on the target scene's layer cap; create is
 *   gated on the source cap. Delete is refused while referenced
 *   (the registry rule stays authoritative — the UI only words it).
 */
internal object SourcePickerPolicy {
    /**
     * Picker display order: explicit sources first, AUTO
     * (implicit) sources after; stored order stable within each
     * group.
     */
    fun pickerOrder(sources: List<StreamSceneSource>): List<StreamSceneSource> {
        if (sources.none { it.implicit }) return sources.toList()
        if (sources.all { it.implicit }) return sources.toList()
        return sources.filterNot { it.implicit } + sources.filter { it.implicit }
    }

    /** Place enablement: the target scene must have room for one more layer. */
    fun canPlace(targetLayerCount: Int): Boolean =
        targetLayerCount < MAX_STATIC_OVERLAY_LAYERS

    /** Create enablement: the library must have room for one more source. */
    fun canCreate(sourceCount: Int): Boolean =
        sourceCount < MAX_STORED_SOURCES

    /** Short kind word for row subtitles. */
    fun kindLabel(kind: SceneLayerKind): String = when (kind) {
        SceneLayerKind.TEXT -> "Text"
        SceneLayerKind.IMAGE -> "Image"
        SceneLayerKind.VIDEO -> "Video"
        SceneLayerKind.CLOCK -> "Clock"
        SceneLayerKind.TIMER -> "Timer"
        SceneLayerKind.VIEWERS -> "Viewers"
        SceneLayerKind.STATUS -> "Status"
    }

    /**
     * Full row subtitle: kind, placement count (singular/plural),
     * and the AUTO badge for implicit sources.
     */
    fun rowSubtitle(kind: SceneLayerKind, refCount: Int, implicit: Boolean): String =
        kindLabel(kind) + " • used by " + refCount + " placement" +
            (if (refCount == 1) "" else "s") +
            if (implicit) " • auto" else ""

    /**
     * Delete-refusal wording, or null when the delete may arm.
     * The registry refusal stays authoritative; this only words
     * the activity's pre-check identically for every caller.
     */
    fun deleteRefusalReason(name: String, refCount: Int): String? {
        if (refCount <= 0) return null
        return "\"" + name + "\" is used by " + refCount +
            " placement" + (if (refCount == 1) "" else "s") +
            ". Unlink or remove them first."
    }

    /** Target note under the per-row place action. */
    fun placeTargetNote(targetSceneName: String): String =
        "Places into \"" + targetSceneName + "\" (the scene being edited)."

    /** Cap note shown when placing is disabled. */
    fun layerCapNote(): String =
        "Layer limit reached ($MAX_STATIC_OVERLAY_LAYERS per scene). Remove a layer to place another."

    /** Cap note shown when creating is disabled. */
    fun sourceCapNote(): String =
        "Source limit reached ($MAX_STORED_SOURCES). Delete a source to add another."
}
