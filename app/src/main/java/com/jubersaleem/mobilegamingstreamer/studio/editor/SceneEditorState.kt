package com.jubersaleem.mobilegamingstreamer.studio.editor

import androidx.compose.runtime.mutableStateMapOf

/**
 * R3 activity-owned editor session holder: per-scene layer
 * selection. The canvas reads the selection and reports taps here;
 * the toolbar and the interim inspector read the same value, so
 * selection has exactly one source of truth (it used to live in
 * per-card composition and died on every navigation).
 *
 * Compose-backed (recomposes readers) but logic-tested on the JVM
 * under Gradle CI; the file imports androidx so the kotlinc
 * harness skips it by the pure-only convention.
 */
class SceneEditorState {
    private val selections = mutableStateMapOf<String, String?>()

    /** Selected layer id for [sceneId], or null when none. */
    fun selectedLayerId(sceneId: String): String? = selections[sceneId]

    /** Selects (or, with null, clears) the selection for [sceneId]. */
    fun selectLayer(sceneId: String, layerId: String?) {
        if (sceneId.isBlank()) return
        if (layerId == null) selections.remove(sceneId)
        else selections[sceneId] = layerId
    }

    /** Drops the session for a deleted scene. */
    fun clearScene(sceneId: String) {
        selections.remove(sceneId)
    }

    /** Drops sessions for scenes that no longer exist. */
    fun retainScenes(ids: Collection<String>) {
        selections.keys.retainAll(ids.toSet())
    }

    /** Non-empty selections, for persistence. */
    fun snapshot(): Map<String, String> =
        selections.mapNotNull { (scene, layer) ->
            if (scene.isBlank() || layer.isNullOrBlank()) null
            else scene to layer
        }.toMap()

    /** Restores a [snapshot] (unknown scenes pruned by the caller). */
    fun restore(snapshot: Map<String, String>) {
        selections.clear()
        for ((scene, layer) in snapshot) {
            if (scene.isNotBlank() && layer.isNotBlank()) selections[scene] = layer
        }
    }
}

/**
 * Encodes selections for SharedPreferences (`scene=layer` lines;
 * `\`, `=`, newlines escaped). Corrupt input decodes to whatever
 * entries survive — navigation restore never crashes on it.
 */
fun encodeEditorSelections(snapshot: Map<String, String>): String =
    snapshot.entries.joinToString("\n") { (scene, layer) ->
        escapeSelectionToken(scene) + "=" + escapeSelectionToken(layer)
    }

fun decodeEditorSelections(encoded: String?): Map<String, String> {
    if (encoded.isNullOrBlank()) return emptyMap()
    val out = LinkedHashMap<String, String>()
    for (line in encoded.split("\n")) {
        if (line.isBlank()) continue
        // Split on the first UNESCAPED '=' (scene ids may contain
        // an escaped "\=" that a raw indexOf would mis-split).
        val cut = indexOfUnescapedEquals(line) ?: continue
        if (cut == 0) continue
        val scene = unescapeSelectionToken(line.substring(0, cut))
        val layer = unescapeSelectionToken(line.substring(cut + 1))
        if (scene.isNotBlank() && layer.isNotBlank()) out[scene] = layer
    }
    return out
}

private fun indexOfUnescapedEquals(line: String): Int? {
    var i = 0
    while (i < line.length) {
        when (line[i]) {
            '\\' -> i += 2
            '=' -> return i
            else -> i += 1
        }
    }
    return null
}

private fun escapeSelectionToken(raw: String): String {
    val out = StringBuilder(raw.length)
    for (ch in raw) {
        when (ch) {
            '\\' -> out.append("\\\\")
            '=' -> out.append("\\=")
            '\n' -> out.append("\\n")
            else -> out.append(ch)
        }
    }
    return out.toString()
}

private fun unescapeSelectionToken(escaped: String): String {
    val out = StringBuilder(escaped.length)
    var i = 0
    while (i < escaped.length) {
        val ch = escaped[i]
        if (ch == '\\' && i + 1 < escaped.length) {
            when (escaped[i + 1]) {
                '\\' -> out.append('\\')
                '=' -> out.append('=')
                'n' -> out.append('\n')
                else -> out.append(escaped[i + 1])
            }
            i += 2
        } else {
            out.append(ch)
            i += 1
        }
    }
    return out.toString()
}
