package com.jubersaleem.mobilegamingstreamer.studio.navigation

/**
 * R1 Scene Studio destinations. The studio is a two-level flow —
 * Scenes Home, plus one Scene Editor bound to a scene id — with
 * sheets (picker, layers, inspector) arriving as transient overlay
 * state in R6–R8, not as routes.
 *
 * Pure Kotlin with no Android dependencies: route persistence and
 * back-stack transitions run on the JVM harness.
 */
sealed interface SceneStudioRoute {
    /** Scenes Home: grid, collections, create/overflow actions. */
    data object Home : SceneStudioRoute

    /** Scene Editor bound to the scene being edited. */
    data class Editor(val sceneId: String) : SceneStudioRoute
}

/** Encodes a route for SharedPreferences (`home` / `editor:<id>`). */
fun encodeSceneStudioRoute(route: SceneStudioRoute): String = when (route) {
    SceneStudioRoute.Home -> "home"
    is SceneStudioRoute.Editor -> "editor:" + route.sceneId
}

/**
 * Decodes a stored route. Unknown, corrupt, blank, or dangling
 * (scene id not in [knownSceneIds]) values all degrade to Home —
 * navigation restore must never strand the user or crash.
 */
fun decodeSceneStudioRoute(
    encoded: String?,
    knownSceneIds: Collection<String>
): SceneStudioRoute {
    if (encoded == null) return SceneStudioRoute.Home
    val trimmed = encoded.trim()
    if (trimmed == "home" || trimmed.isEmpty()) return SceneStudioRoute.Home
    if (trimmed.startsWith("editor:")) {
        val id = trimmed.removePrefix("editor:").trim()
        if (id.isNotEmpty() && knownSceneIds.contains(id)) {
            return SceneStudioRoute.Editor(id)
        }
    }
    return SceneStudioRoute.Home
}
