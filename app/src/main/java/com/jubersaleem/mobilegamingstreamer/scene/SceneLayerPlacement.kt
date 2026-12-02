package com.jubersaleem.mobilegamingstreamer.scene

/**
 * R4/K6 per-orientation placement: the geometry half of a layer.
 *
 * A [StreamScene] keeps ONE live layer list plus its [StreamScene.orientation]
 * flag; each layer additionally carries the OTHER orientation's geometry
 * here ([StreamSceneLayer.altPlacement], null when that orientation was
 * never laid out — the legacy state). Switching design orientation swaps
 * live geometry with the stash instead of re-interpreting one layout on
 * the other canvas, so per-orientation edits survive switches.
 *
 * Deliberately geometry-only (anchor, margins, transform): membership,
 * stacking, content, style, scale, animation, source refs, enabled, and
 * lock stay shared, because the scene owns a single ordered list —
 * [StreamScene.normalizedZ], K2 bind/resolve, K5 locks, and H8 switching
 * all keep working on it unchanged, and every `.layers` reader keeps
 * reading the live (current-orientation) list. A stash that fails to
 * parse degrades to null (adopt-live) — auxiliary corruption never drops
 * a layer with valid live content, mirroring the K3/K5 degrade rules.
 */
data class SceneLayerPlacement(
    val anchor: SceneOverlayAnchor,
    val marginPx: Int,
    val maxWidthPx: Int,
    val transform: SceneLayerTransform = SceneLayerTransform.IDENTITY
) {
    /**
     * Compact `ANCHOR,margin,maxWidth,dx,dy,pct,rot` form (the v10
     * layer line's 25th tab field; empty = no stash). No free text, so
     * no escaping — every part is a constrained token.
     */
    fun encode(): String =
        "${anchor.name},$marginPx,$maxWidthPx,${transform.encode()}"

    companion object {
        /**
         * Strict parse of [encode]'s shape. Null on any garbage or
         * out-of-range value; bounds mirror the live-field gates in
         * the codec, so a stash can never hold values the live side
         * could not. Callers degrade to null (adopt-live).
         */
        fun parse(token: String): SceneLayerPlacement? {
            val parts = token.split(",")
            if (parts.size != 7) return null
            val anchor = SceneOverlayAnchor.values()
                .firstOrNull { it.name == parts[0] } ?: return null
            val margin = parts[1].toIntOrNull() ?: return null
            if (margin < 0 || margin > MAX_LAYER_MARGIN_PX) return null
            val maxWidth = parts[2].toIntOrNull() ?: return null
            if (maxWidth <= 0 || maxWidth > MAX_LAYER_MAX_WIDTH_PX) return null
            val transform = SceneLayerTransform.parse(
                parts.subList(3, 7).joinToString(",")
            ) ?: return null
            return SceneLayerPlacement(anchor, margin, maxWidth, transform)
        }
    }
}

/** The opposite design orientation (involution). */
fun SceneDesignOrientation.other(): SceneDesignOrientation =
    if (this == SceneDesignOrientation.PORTRAIT) {
        SceneDesignOrientation.LANDSCAPE
    } else {
        SceneDesignOrientation.PORTRAIT
    }

/**
 * Switches this scene's design orientation to [target], swapping each
 * layer's live geometry with its stashed alternate. A layer with no
 * stash adopts its live geometry for both sides (legacy v1–v9 layers
 * and layers added mid-orientation take this path), then diverges on
 * first edit — switching never loses placed geometry. Switching to the
 * current orientation is a no-op returning an identical scene. Shared
 * state (membership, stacking, content, style, refs, enabled, lock) is
 * untouched; the single production caller is the activity's
 * `onSceneOrientation` path (structurally pinned: no bare
 * `copy(orientation = ...)` writer may exist).
 */
fun StreamScene.switchDesignOrientation(target: SceneDesignOrientation): StreamScene {
    if (target == orientation) return this
    return copy(orientation = target, layers = layers.map { it.switchedPlacement() },
        screenLayout = alternateScreenLayout ?: screenLayout,
        alternateScreenLayout = if (!screenLayout.isLegacy || alternateScreenLayout != null) screenLayout else null)
}

/** One layer's half of [switchDesignOrientation] (adopt-or-swap). */
internal fun StreamSceneLayer.switchedPlacement(): StreamSceneLayer {
    val live = SceneLayerPlacement(anchor, marginPx, maxWidthPx, transform)
    val alt = altPlacement
    if (alt == null) return copy(altPlacement = live)
    return copy(
        anchor = alt.anchor,
        marginPx = alt.marginPx,
        maxWidthPx = alt.maxWidthPx,
        transform = alt.transform,
        altPlacement = live
    )
}

/**
 * Delivery view: this scene with the LIVE geometry set to the requested
 * stream [output] orientation's placements, stashes stripped (the wire
 * carries exactly what the service renders — like K5 locks, alternates
 * never enter delivery). Null (AUTO/unknown output) or an output equal
 * to the design orientation keeps the live list; otherwise each layer
 * materializes its stash, adopting live geometry where no stash exists
 * (identical to today's re-interpretation in that corner, never worse).
 * Pure and non-mutating — the stored scene keeps both sides.
 */
fun StreamScene.forOutputOrientation(output: SceneDesignOrientation?): StreamScene {
    if (output == null || output == orientation) {
        return copy(layers = layers.map { it.copy(altPlacement = null) }, alternateScreenLayout = null)
    }
    return copy(layers = layers.map { it.materializedAlternate() },
        screenLayout = alternateScreenLayout ?: screenLayout, alternateScreenLayout = null)
}

/** One layer's half of [forOutputOrientation] (adopt, then strip). */
internal fun StreamSceneLayer.materializedAlternate(): StreamSceneLayer {
    val alt = altPlacement
    if (alt == null) return copy(altPlacement = null)
    return copy(
        anchor = alt.anchor,
        marginPx = alt.marginPx,
        maxWidthPx = alt.maxWidthPx,
        transform = alt.transform,
        altPlacement = null
    )
}

/**
 * Maps a GO LIVE output token to the concrete design orientation whose
 * placements should stream, or null when ambiguous (AUTO follows the
 * device; unknown/blank tokens are lenient) — delivery then falls back
 * to the scene's design-orientation list.
 */
fun designOrientationForOutputToken(token: String?): SceneDesignOrientation? =
    when (token) {
        "PORTRAIT" -> SceneDesignOrientation.PORTRAIT
        "LANDSCAPE" -> SceneDesignOrientation.LANDSCAPE
        else -> null
    }

/**
 * Honest canvas hint for design/output mismatch. Null unless the stream
 * output is a concrete orientation that differs from the design canvas
 * AND at least one layer has no layout for the output side (those
 * layers reuse the visible placements, capped to fit — the pre-R4
 * behavior). Fully-designed alternates need no warning: the output
 * shows that orientation's own layout.
 */
fun orientationMismatchHint(
    design: SceneDesignOrientation,
    streamOutput: String?,
    hasUndesignedAlternate: Boolean
): String? {
    if (!hasUndesignedAlternate) return null
    val out = designOrientationForOutputToken(streamOutput) ?: return null
    if (out == design) return null
    return if (design == SceneDesignOrientation.PORTRAIT) {
        "Scene is portrait but stream output is landscape — " +
            "layers without a landscape layout reuse these placements (capped to fit)."
    } else {
        "Scene is landscape but stream output is portrait — " +
            "layers without a portrait layout reuse these placements (capped to fit)."
    }
}
