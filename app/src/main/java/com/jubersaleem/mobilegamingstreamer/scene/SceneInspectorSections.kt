package com.jubersaleem.mobilegamingstreamer.scene

/**
 * R8 inspector decision core: which sections and rows a layer
 * kind shows, link candidates, display-side slider clamps, and
 * the source vocabulary. Pure Kotlin: no Android, threads, or I/O.
 *
 * The UI ranges live here as the single truth (the
 * studio.components aliases exist only so older import sites
 * keep compiling): stored layers may carry codec-valid values
 * outside the narrower UI ranges (foreign/corrupt prefs), so
 * every display value coerces before it reaches a slider.
 */
internal object InspectorPolicy {
    const val MARGIN_MAX_PX = 256
    const val MAX_WIDTH_MIN_PX = 320
    const val MAX_WIDTH_MAX_PX = 1920
    const val BORDER_MAX_PX = 64
    const val RADIUS_MAX_PX = 64
    const val SHADOW_MAX_PX = 32

    /** Display-side clamps (stored values may exceed UI ranges). */
    fun displayMargin(marginPx: Int): Float =
        marginPx.toFloat().coerceIn(0f, MARGIN_MAX_PX.toFloat())

    fun displayMaxWidth(maxWidthPx: Int): Float =
        maxWidthPx.toFloat().coerceIn(MAX_WIDTH_MIN_PX.toFloat(), MAX_WIDTH_MAX_PX.toFloat())

    fun displayAlpha(alpha: Float): Float = alpha.coerceIn(0f, 1f)

    fun displayBorder(borderWidthPx: Int): Float =
        borderWidthPx.toFloat().coerceIn(0f, BORDER_MAX_PX.toFloat())

    fun displayRadius(cornerRadiusPx: Int): Float =
        cornerRadiusPx.toFloat().coerceIn(0f, RADIUS_MAX_PX.toFloat())

    fun displayShadow(shadowOffsetPx: Int): Float =
        shadowOffsetPx.toFloat().coerceIn(0f, SHADOW_MAX_PX.toFloat())

    /**
     * Sources a placement may link to: same kind, excluding the
     * current link (blank current id keeps every same-kind
     * source — nothing to exclude).
     */
    fun linkCandidates(
        sources: List<StreamSceneSource>,
        kind: SceneLayerKind,
        currentSourceId: String
    ): List<StreamSceneSource> =
        sources.filter { it.kind == kind && it.id != currentSourceId }

    /**
     * Static content note for clock/timer kinds (time renders
     * live — nothing to type); null for kinds with editable
     * content.
     */
    fun staticNote(kind: SceneLayerKind): String? = when (kind) {
        SceneLayerKind.CLOCK -> "Shows the current time (HH:MM)."
        SceneLayerKind.TIMER -> "Counts up from stream start (HH:MM:SS)."
        SceneLayerKind.VIEWERS -> "Shows the live viewer count when a provider reports it."
        SceneLayerKind.STATUS -> "Shows LIVE while broadcasting, OFF AIR otherwise."
        SceneLayerKind.TEXT, SceneLayerKind.IMAGE, SceneLayerKind.VIDEO -> null
    }

    /** Text-color row shows for every kind except image/video. */
    fun showsTextColor(kind: SceneLayerKind): Boolean =
        kind != SceneLayerKind.IMAGE && kind != SceneLayerKind.VIDEO

    /** True when a scene-local override is active on [layer]. */
    fun hasOverride(layer: StreamSceneLayer): Boolean =
        layer.overrideText != null || layer.overrideUri != null

    /** Source identity line (auto vs shared wording). */
    fun sourceLine(name: String, implicit: Boolean, refCount: Int): String =
        "SOURCE: " + name +
            if (implicit) " (auto — private to this layer)"
            else " (shared ×$refCount)"

    /** Dangling-ref repair line. */
    fun missingSourceLine(): String =
        "Source missing — showing embedded content. Unlink to repair."

    /** Shared-source edit warning under the text field. */
    fun sharedSourceNote(): String =
        "Shared source — edits override for this scene only."

    /** Override-active line with the clear action. */
    fun overrideNote(): String =
        "Override active for this scene only."
}
