package com.jubersaleem.mobilegamingstreamer.studio.navigation

/**
 * R1 activity-owned Scene Studio navigation state.
 *
 * The activity holds one instance and mirrors [current] into a
 * Compose `mutableStateOf` after every transition (this class stays
 * framework-free so the transition rules run on the JVM harness).
 * Screens are stateless: they navigate only through callbacks.
 *
 * Back order: sheet/inspector (R6–R8 plug in here) → editor →
 * Scenes Home → (caller returns to Studio). This class owns up to
 * Home; the activity owns the Studio step.
 */
class SceneStudioNavState(
    initial: SceneStudioRoute = SceneStudioRoute.Home
) {
    var current: SceneStudioRoute = initial
        private set

    /** True while the studio can consume a back press itself. */
    val canGoBackInStudio: Boolean
        get() = current is SceneStudioRoute.Editor

    /** Home → Editor. Blank ids are ignored, never stored. */
    fun openEditor(sceneId: String) {
        if (sceneId.isBlank()) return
        current = SceneStudioRoute.Editor(sceneId)
    }

    /** Editor → Home (closing any editor session). */
    fun goHome() {
        current = SceneStudioRoute.Home
    }

    /**
     * System-back step. Editor → Home (consumed); Home → false so
     * the caller falls through to the Studio destination. R6–R8
     * sheets check first: an open sheet closes and consumes here.
     */
    fun handleBack(): Boolean {
        if (current is SceneStudioRoute.Editor) {
            current = SceneStudioRoute.Home
            return true
        }
        return false
    }

    /**
     * Keeps the route valid across scene list changes: an editor
     * whose scene was deleted (or a list that became empty)
     * returns Home instead of pointing at a ghost.
     */
    fun onScenesChanged(remainingIds: Collection<String>) {
        val route = current
        if (route is SceneStudioRoute.Editor && !remainingIds.contains(route.sceneId)) {
            current = SceneStudioRoute.Home
        }
    }

    /** Encodes [current] for persistence (see [encodeSceneStudioRoute]). */
    fun encode(): String = encodeSceneStudioRoute(current)
}
