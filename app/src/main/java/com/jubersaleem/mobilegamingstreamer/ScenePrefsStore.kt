package com.jubersaleem.mobilegamingstreamer

import android.content.Context
import com.jubersaleem.mobilegamingstreamer.scene.SceneConfigCodec
import com.jubersaleem.mobilegamingstreamer.scene.SceneSourceRegistry
import com.jubersaleem.mobilegamingstreamer.scene.SceneThemes
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneSource
import com.jubersaleem.mobilegamingstreamer.scene.SceneTransition
import com.jubersaleem.mobilegamingstreamer.scene.SceneTransitions
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneTheme

/**
 * H5 scene persistence: thin Android wrapper over the pure
 * [SceneConfigCodec]. Scenes live in a private SharedPreferences file,
 * written through on every editor mutation, so they survive Activity
 * recreation, app closure, and device restart.
 *
 * Corrupt or missing data never crashes and never blocks streaming: load
 * self-heals to a valid state (dropping bad entries, reseeding the
 * default scene when nothing valid remains) and persists the repaired
 * form. No bitmaps or textures are stored — text + geometry only, with
 * the codec's caps bounding the file.
 */
object ScenePrefsStore {
    const val PREFS = "mgs_scenes"
    const val KEY_SCENES = "scenes_v1"
    const val KEY_ACTIVE = "active_scene_id"
    const val KEY_TRANSITION = "scene_transition_v1"
    const val KEY_SOURCES = "scene_sources_v1"
    const val KEY_STUDIO_PAGE = "studio_page_v1"
    const val KEY_SCENE_ROUTE = "scene_route_v1"
    const val KEY_SELECTIONS = "editor_selections_v1"
    const val KEY_THEMES = "scene_themes_v1"

    /** Loaded state: valid scenes (never empty) + active id + sources + themes. */
    data class Loaded(
        val scenes: List<StreamScene>,
        val activeSceneId: String,
        val sources: List<StreamSceneSource>,
        val themes: List<StreamSceneTheme> = emptyList()
    )

    fun load(context: Context): Loaded {
        try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val resolved = SceneConfigCodec.resolveStoredScenes(
                prefs.getString(KEY_SCENES, null),
                prefs.getString(KEY_ACTIVE, null)
            )
            // K2: bind placements to the source registry (implicit
            // materialization + dangling heal + implicit GC). Binding may
            // fill in layer sourceIds, so the scenes key rewrite must use
            // the BOUND encoding, not the pre-bind repaired form.
            val bound = SceneSourceRegistry.resolveStoredSources(
                prefs.getString(KEY_SOURCES, null),
                resolved.scenes
            )
            val boundScenesEncoding = SceneConfigCodec.encodeStore(bound.scenes)
            // K7: themes decode tolerantly; a repaired form that
            // differs is rewritten (same self-heal contract).
            val storedThemes = prefs.getString(KEY_THEMES, null)
            val themes = SceneThemes.decodeThemes(storedThemes)
            val themesEncoding = SceneThemes.encodeThemes(themes)
            if (resolved.rewriteScenes || resolved.rewriteActive ||
                bound.scenes != resolved.scenes || bound.rewriteSources ||
                storedThemes != themesEncoding
            ) {
                // Self-heal: persist the repaired/normalized form so a
                // corrupt file cannot linger and surprise a later load.
                prefs.edit().apply {
                    if (resolved.rewriteScenes || bound.scenes != resolved.scenes) {
                        putString(KEY_SCENES, boundScenesEncoding)
                    }
                    putString(KEY_ACTIVE, resolved.activeSceneId)
                    if (bound.rewriteSources) putString(KEY_SOURCES, bound.repairedEncoding)
                    if (storedThemes != themesEncoding) putString(KEY_THEMES, themesEncoding)
                }.apply()
            }
            return Loaded(bound.scenes, resolved.activeSceneId, bound.sources, themes)
        } catch (_: Exception) {
            // Unreadable store (e.g. corrupt prefs XML): fall back to the
            // default scene in memory; the next mutation rewrites the file.
            val seeded = SceneConfigCodec.defaultScene()
            return Loaded(listOf(seeded), seeded.id, emptyList())
        }
    }

    /**
     * J4 global switch effect: the default transition applied to live
     * scene switches. Corrupt or missing data self-heals to CUT (never
     * crashes, never a half-config) and persists the repaired form.
     */
    fun loadTransition(context: Context): SceneTransition {
        return try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val stored = prefs.getString(KEY_TRANSITION, null)
            val parsed = SceneTransitions.parseExtra(stored)
            if (stored != parsed.encode()) {
                try {
                    prefs.edit().putString(KEY_TRANSITION, parsed.encode()).apply()
                } catch (_: Exception) {
                }
            }
            parsed
        } catch (_: Exception) {
            SceneTransition.DEFAULT
        }
    }

    /** R1 navigation restore: dock page + studio route + selections (raw strings; validated by callers). */
    data class NavLoaded(
        val page: String?,
        val route: String?,
        val selections: String?
    )

    fun loadNav(context: Context): NavLoaded {
        return try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            NavLoaded(
                prefs.getString(KEY_STUDIO_PAGE, null),
                prefs.getString(KEY_SCENE_ROUTE, null),
                prefs.getString(KEY_SELECTIONS, null)
            )
        } catch (_: Exception) {
            NavLoaded(null, null, null)
        }
    }

    fun saveNav(context: Context, page: String, route: String, selections: String) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_STUDIO_PAGE, page)
                .putString(KEY_SCENE_ROUTE, route)
                .putString(KEY_SELECTIONS, selections)
                .apply()
        } catch (_: Exception) {
            // Best effort (same contract as scene saves).
        }
    }

    fun saveTransition(context: Context, transition: SceneTransition) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_TRANSITION, transition.encode())
                .apply()
        } catch (_: Exception) {
            // Best effort: in-memory state stays usable, retries on the
            // next mutation (same contract as scene saves).
        }
    }

    fun save(
        context: Context,
        scenes: List<StreamScene>,
        activeSceneId: String,
        sources: List<StreamSceneSource> = emptyList(),
        themes: List<StreamSceneTheme> = emptyList()
    ) {
        val resolved = SceneConfigCodec.resolveSceneSave(scenes, activeSceneId)
        val savedSources = SceneSourceRegistry.resolveSourceSave(sources, resolved.scenes)
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_SCENES, resolved.encoding)
                .putString(KEY_ACTIVE, resolved.activeSceneId)
                .putString(KEY_SOURCES, savedSources.encoding)
                .putString(KEY_THEMES, SceneThemes.encodeThemes(themes))
                .apply()
        } catch (_: Exception) {
            // Best effort: a failed write keeps the in-memory state (the
            // editor stays usable) and retries on the next mutation.
        }
    }
}
