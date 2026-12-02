package com.jubersaleem.mobilegamingstreamer.capture

/**
 * P3 video-source selection policy (pure).
 *
 * Ordinary screen streaming uses the direct screen-capture pipeline
 * ([ScreenSource]); the GL scene compositor ([SceneSource]) runs only
 * when the user actually requested content that requires it:
 *
 * - an explicit scene-source request (the ADB validation override), or
 * - an editor scene configuration with streamable layers that is NOT
 *   the pristine shipped default (the untouched Starter scene is
 *   capture-only intent, not a compositing request).
 *
 * Legacy launch-intent overlay text alone (no specs, no explicit
 * request) stays on the direct pipeline — exactly today's behavior;
 * this policy changes ONE thing: the pristine default no longer
 * drags every GO LIVE through the compositor. The pristine-default
 * comparison happens in the activity (which owns the scene list) and
 * travels to the service as one boolean extra, so this policy stays a
 * pure predicate over small inputs. Scene functionality itself is
 * untouched: any user edit (layer add, toggle, text change) leaves
 * pristine-default behind and selects the compositor with the user's
 * content.
 *
 * Pure Kotlin with no Android dependencies.
 */
object VideoSourcePolicy {
    /**
     * True when the session must composite ([SceneSource]); false
     * selects the direct pipeline ([ScreenSource]).
     *
     * @param explicitSceneExtra the ADB `scene_source` override.
     * @param streamableSpecCount validated overlay specs in the
     * delivered scene encoding (0 when no encoding was delivered).
     * @param pristineDefaultScene true when the delivered encoding is
     * exactly the untouched shipped default (capture-only intent).
     */
    fun shouldUseSceneSource(
        explicitSceneExtra: Boolean,
        streamableSpecCount: Int,
        pristineDefaultScene: Boolean,
        screenLayoutPresent: Boolean = false
    ): Boolean {
        if (explicitSceneExtra || screenLayoutPresent) return true
        if (streamableSpecCount <= 0) return false
        return !pristineDefaultScene
    }

    /**
     * True when [candidate] is exactly the untouched shipped-default
     * encoding for the current output orientation (both sides produced
     * by the same pure codec call, so equality is meaningful). Null on
     * either side is never pristine.
     */
    fun isPristineDefaultEncoding(candidate: String?, defaultEncoding: String?): Boolean {
        if (candidate.isNullOrEmpty() || defaultEncoding.isNullOrEmpty()) return false
        return candidate == defaultEncoding
    }
}

/**
 * P3 no-frame fallback rule (pure): a compositor that STARTED but
 * produces no video frames must not wedge the session in a perpetual
 * starting state.
 *
 * The service evaluates this when the startup bound fires: with a
 * scene source attached, no confirmed output, no fallback attempted
 * yet and no stop in flight, the session swaps live to the direct
 * source and re-arms the bound once instead of stopping. A thrown
 * compositor exception keeps its existing immediate retry path; this
 * rule covers the silent sibling (start ok, frames never arrive).
 *
 * Pure Kotlin with no Android dependencies.
 */
object SceneNoFramePolicy {
    /**
     * True when the startup-bound expiry must fall back to the direct
     * source instead of stopping the session.
     */
    fun shouldFallbackToDirectSource(
        activeIsSceneSource: Boolean,
        anyOutputConfirmed: Boolean,
        fallbackAlreadyDone: Boolean,
        stopping: Boolean,
        hasDisplay: Boolean
    ): Boolean {
        if (!hasDisplay || stopping) return false
        if (!activeIsSceneSource) return false
        if (anyOutputConfirmed) return false
        return !fallbackAlreadyDone
    }
}
