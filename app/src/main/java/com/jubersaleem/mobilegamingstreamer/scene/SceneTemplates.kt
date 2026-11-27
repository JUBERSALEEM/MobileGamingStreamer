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
    const val GAMEPLAY_FIRST = "gameplay_first"
    const val FACECAM_READY = "facecam_ready"
    const val FULL_STACK = "full_stack"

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
        ),
        Template(
            id = GAMEPLAY_FIRST,
            name = "Gameplay first",
            description = "Clean gameplay with one discreet stream-title label."
        ),
        Template(
            id = FACECAM_READY,
            name = "Facecam ready",
            description = "Title, uptime timer and caption — add your frame " +
                "image from the Layers panel."
        ),
        Template(
            id = FULL_STACK,
            name = "Full stack",
            description = "Title, timer, caption and a live status widget."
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
            // Master prompt phase 3: professional gaming layouts. Each is
            // REAL-model (ordinary layers, normalized z) and honest —
            // widgets (timer/status) render live truth, never stored or
            // invented values, and NO empty image slot is fabricated: the
            // model's own validation gate drops content-less image layers
            // (a layer with no content is not a layer), so the user adds
            // their frame/camera art through the normal ADD IMAGE action.
            GAMEPLAY_FIRST -> listOf(
                textLayer("layer-1", "Stream title", SceneOverlayAnchor.BOTTOM_LEFT)
            )
            FACECAM_READY -> listOf(
                textLayer("layer-1", "Stream title", SceneOverlayAnchor.BOTTOM_LEFT),
                timerLayer("layer-2", SceneOverlayAnchor.TOP_RIGHT)
            )
            FULL_STACK -> listOf(
                textLayer("layer-1", "Stream title", SceneOverlayAnchor.BOTTOM_LEFT),
                timerLayer("layer-2", SceneOverlayAnchor.TOP_RIGHT),
                StreamSceneLayer(
                    id = "layer-3",
                    text = "",
                    anchor = SceneOverlayAnchor.TOP_LEFT,
                    zOrder = 3,
                    marginPx = SceneTextLayerLayout.marginPxFor(1080),
                    maxWidthPx = 1920,
                    alpha = 1f,
                    kind = SceneLayerKind.STATUS
                )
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

    /** Live uptime widget (rendered, never stored). */
    private fun timerLayer(id: String, anchor: SceneOverlayAnchor): StreamSceneLayer =
        StreamSceneLayer(
            id = id,
            text = "",
            anchor = anchor,
            zOrder = 1,
            marginPx = SceneTextLayerLayout.marginPxFor(1080),
            maxWidthPx = 1920,
            alpha = 1f,
            kind = SceneLayerKind.TIMER
        )

}
