package com.jubersaleem.mobilegamingstreamer.scene

/**
 * K7 user themes: named layer-style bundles (text color + shared
 * chrome) captured from real layers, persisted in prefs, applied
 * to whole scenes. Pure Kotlin: no Android, threads, or I/O.
 *
 * Conventions (pinned by tests):
 * - A theme is created by CAPTURE (from a styled layer) or with
 *   defaults — never hand-typed colors, so every theme matches a
 *   look the user already built and previewed.
 * - Applying styles every layer's shared chrome
 *   (background/border/shadow); text color lands only on the
 *   kinds that show it (the [InspectorPolicy.showsTextColor]
 *   rule — image/video keep their own).
 * - Identity and geometry are never touched: ids, anchors,
 *   margins, transforms, and sources survive application
 *   byte-identical.
 */
internal const val MAX_STORED_THEMES = 32
internal const val MAX_THEME_NAME_CHARS = 40
internal const val REPAIRED_THEME_NAME = "Untitled theme"

internal data class StreamSceneTheme(
    val id: String,
    val name: String,
    val textColor: Int = TEXT_COLOR_DEFAULT,
    val backgroundColor: Int? = null,
    val borderColor: Int = BORDER_COLOR_DEFAULT,
    val shadowColor: Int = SHADOW_COLOR_DEFAULT
)

internal object SceneThemes {
    const val VERSION = "themes:v1"
    private const val THEME_PREFIX = "theme:"

    /** First unused `theme-N` id (deterministic). */
    fun freshThemeId(themes: List<StreamSceneTheme>): String {
        val used = themes.map { it.id }.toSet()
        var n = themes.size + 1
        while (used.contains("theme-$n")) n += 1
        return "theme-$n"
    }

    /** First unused "Theme N" display name (deterministic). */
    fun freshThemeName(themes: List<StreamSceneTheme>): String {
        val used = themes.map { it.name }.toSet()
        var n = themes.size + 1
        while (used.contains("Theme $n")) n += 1
        return "Theme $n"
    }

    /** Blank → repaired; overlong → truncated (store discipline). */
    fun repairedName(name: String): String {
        if (name.isBlank()) return REPAIRED_THEME_NAME
        return name.take(MAX_THEME_NAME_CHARS)
    }

    /**
     * Creates a theme with explicit colors, or null at the cap.
     */
    fun createTheme(
        themes: List<StreamSceneTheme>,
        name: String,
        textColor: Int = TEXT_COLOR_DEFAULT,
        backgroundColor: Int? = null,
        borderColor: Int = BORDER_COLOR_DEFAULT,
        shadowColor: Int = SHADOW_COLOR_DEFAULT
    ): List<StreamSceneTheme>? {
        if (themes.size >= MAX_STORED_THEMES) return null
        return themes + StreamSceneTheme(
            id = freshThemeId(themes),
            name = repairedName(name),
            textColor = textColor,
            backgroundColor = backgroundColor,
            borderColor = borderColor,
            shadowColor = shadowColor
        )
    }

    /**
     * Captures a theme from the first text-showing layer in
     * [layers] (or defaults when no layer shows text), or null
     * at the cap. The donor keeps its style — capture copies.
     */
    fun captureTheme(
        themes: List<StreamSceneTheme>,
        name: String,
        layers: List<StreamSceneLayer>
    ): List<StreamSceneTheme>? {
        if (themes.size >= MAX_STORED_THEMES) return null
        val donor = layers.firstOrNull { InspectorPolicy.showsTextColor(it.kind) }
        return themes + StreamSceneTheme(
            id = freshThemeId(themes),
            name = repairedName(name),
            textColor = donor?.textColor ?: TEXT_COLOR_DEFAULT,
            backgroundColor = donor?.backgroundColor,
            borderColor = donor?.borderColor ?: BORDER_COLOR_DEFAULT,
            shadowColor = donor?.shadowColor ?: SHADOW_COLOR_DEFAULT
        )
    }

    /** Renames a theme (unknown ids are a no-op). */
    fun renameTheme(
        themes: List<StreamSceneTheme>,
        id: String,
        name: String
    ): List<StreamSceneTheme> = themes.map {
        if (it.id != id) it else it.copy(name = repairedName(name))
    }

    /** Deletes a theme (unknown ids are a no-op). */
    fun deleteTheme(
        themes: List<StreamSceneTheme>,
        id: String
    ): List<StreamSceneTheme> = themes.filterNot { it.id == id }

    /**
     * Applies [theme] to [layers]: shared chrome to every layer,
     * text color to the kinds that show it. Identity, geometry,
     * and sources pass through untouched.
     */
    fun applyToLayers(
        layers: List<StreamSceneLayer>,
        theme: StreamSceneTheme
    ): List<StreamSceneLayer> = layers.map { layer ->
        val chromed = layer.copy(
            backgroundColor = theme.backgroundColor,
            borderColor = theme.borderColor,
            shadowColor = theme.shadowColor
        )
        if (InspectorPolicy.showsTextColor(layer.kind)) chromed.copy(textColor = theme.textColor)
        else chromed
    }

    /** Versioned store encoding (cap-truncated, blank ids dropped). */
    fun encodeThemes(themes: List<StreamSceneTheme>): String {
        val lines = mutableListOf(VERSION)
        for (theme in themes.take(MAX_STORED_THEMES)) {
            if (theme.id.isBlank()) continue
            lines.add(
                THEME_PREFIX + SceneConfigCodec.escape(theme.id) + "\t" +
                    SceneConfigCodec.escape(repairedName(theme.name)) + "\t" +
                    theme.textColor + "\t" +
                    (theme.backgroundColor?.toString() ?: "") + "\t" +
                    theme.borderColor + "\t" +
                    theme.shadowColor
            )
        }
        return lines.joinToString("\n")
    }

    /**
     * Structural decode: valid theme records (unknown version →
     * none; unknown lines ignored; duplicate ids keep-first; bad
     * color tokens drop the row; overlong names repaired).
     */
    fun decodeThemes(encoded: String?): List<StreamSceneTheme> {
        if (encoded == null) return emptyList()
        val lines = encoded.split("\n")
        if (lines.isEmpty() || lines[0] != VERSION) return emptyList()
        val themes = mutableListOf<StreamSceneTheme>()
        val seenIds = mutableSetOf<String>()
        for (line in lines.drop(1)) {
            if (!line.startsWith(THEME_PREFIX)) continue
            val fields = line.removePrefix(THEME_PREFIX).split("\t")
            if (fields.size != 6) continue
            val id = SceneConfigCodec.unescape(fields[0]) ?: continue
            if (id.isBlank()) continue
            if (!seenIds.add(id)) continue
            val name = repairedName(SceneConfigCodec.unescape(fields[1]) ?: continue)
            val textColor = fields[2].toIntOrNull() ?: continue
            val backgroundColor = if (fields[3].isBlank()) null else fields[3].toIntOrNull() ?: continue
            val borderColor = fields[4].toIntOrNull() ?: continue
            val shadowColor = fields[5].toIntOrNull() ?: continue
            themes.add(
                StreamSceneTheme(
                    id = id,
                    name = name,
                    textColor = textColor,
                    backgroundColor = backgroundColor,
                    borderColor = borderColor,
                    shadowColor = shadowColor
                )
            )
            if (themes.size >= MAX_STORED_THEMES) break
        }
        return themes
    }
}
