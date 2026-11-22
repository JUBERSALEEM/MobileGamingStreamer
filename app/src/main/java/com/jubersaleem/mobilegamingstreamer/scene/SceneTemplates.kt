package com.jubersaleem.mobilegamingstreamer.scene

/**
 * K7 scene templates: built-in starting points that instantiate
 * REAL-model scenes — plain [StreamScene] values built from
 * ordinary layers (fresh ids, normalized z, default geometry),
 * editable and duplicable through the normal paths from the
 * first frame. No hardcoded art, no parallel model: what the
 * picker shows is what the codec persists.
 *
 * Conventions (pinned by tests):
 * - Unknown template ids instantiate to null (never a surprise
 *   scene, never a crash).
 * - Every template survives the store codec round-trip with its
 *   layer structure intact, and every layer places on a 1080p
 *   canvas (no dead-on-arrival templates).
 * - Multi-layer templates keep their frames disjoint (title and
 *   subtitle never overlap).
 */
internal object SceneTemplates {
    data class Template(
        val id: String,
        val name: String,
        val description: String
    )

    const val TITLE_CARD = "title_card"
    const val LOWER_THIRD = "lower_third"
    const val STREAM_TIMER = "stream_timer"

    val ALL: List<Template> = listOf(
        Template(
            id = TITLE_CARD,
            name = "Title card",
            description = "Centered title with a subtitle tucked underneath."
        ),
        Template(
            id = LOWER_THIRD,
            name = "Lower third",
            description = "A single caption band along the bottom edge."
        ),
        Template(
            id = STREAM_TIMER,
            name = "Stream timer",
            description = "Live uptime clock with a caption underneath."
        )
    )

    fun template(id: String): Template? = ALL.firstOrNull { it.id == id }

    /**
     * Instantiates [templateId] as a real scene carrying [sceneId]
     * / [sceneName], or null for unknown ids. Layer geometry
     * mirrors the direct-add defaults (same margins, same caps);
     * z is normalized 1..N in list order.
     */
    fun instantiate(templateId: String, sceneId: String, sceneName: String): StreamScene? {
        val layers = when (templateId) {
            TITLE_CARD -> listOf(
                textLayer("layer-1", "Title", SceneOverlayAnchor.CENTER),
                textLayer("layer-2", "Subtitle", SceneOverlayAnchor.BOTTOM_LEFT)
            )
            LOWER_THIRD -> listOf(
                textLayer("layer-1", "Lower third", SceneOverlayAnchor.BOTTOM_LEFT)
            )
            STREAM_TIMER -> listOf(
                StreamSceneLayer(
                    id = "layer-1",
                    text = "",
                    anchor = SceneOverlayAnchor.TOP_RIGHT,
                    zOrder = 1,
                    marginPx = SceneTextLayerLayout.marginPxFor(1080),
                    maxWidthPx = 1920,
                    alpha = 1f,
                    kind = SceneLayerKind.TIMER
                ),
                textLayer("layer-2", "Elapsed", SceneOverlayAnchor.BOTTOM_LEFT)
            )
            else -> return null
        }
        return StreamScene(id = sceneId, name = sceneName, layers = layers).normalizedZ()
    }

    private fun textLayer(id: String, text: String, anchor: SceneOverlayAnchor): StreamSceneLayer =
        StreamSceneLayer(
            id = id,
            text = text,
            anchor = anchor,
            zOrder = 1,
            marginPx = SceneTextLayerLayout.marginPxFor(1080),
            maxWidthPx = 1920,
            alpha = 1f,
            kind = SceneLayerKind.TEXT
        )
}
