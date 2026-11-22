package com.jubersaleem.mobilegamingstreamer.studio.uitest

import com.jubersaleem.mobilegamingstreamer.scene.SceneDesignOrientation
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerKind
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerTransform
import com.jubersaleem.mobilegamingstreamer.scene.SceneOverlayAnchor
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneCollection
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneLayer
import com.jubersaleem.mobilegamingstreamer.scene.switchDesignOrientation

/**
 * Shared builders for the Gradle-only Scene Studio UI tests
 * (Robolectric interaction + Roborazzi screenshots). Real engine
 * model types throughout — no fake scene data.
 */
internal fun testLayer(
    id: String,
    text: String = "Text $id",
    kind: SceneLayerKind = SceneLayerKind.TEXT,
    z: Int = 1,
    enabled: Boolean = true,
    locked: Boolean = false,
    transform: SceneLayerTransform = SceneLayerTransform.IDENTITY
): StreamSceneLayer = StreamSceneLayer(
    id = id,
    text = text,
    anchor = SceneOverlayAnchor.TOP_LEFT,
    zOrder = z,
    marginPx = 8,
    maxWidthPx = 1920,
    alpha = 1f,
    enabled = enabled,
    kind = kind,
    transform = transform,
    locked = locked
)

internal fun testScene(
    id: String,
    name: String = "Scene $id",
    layers: List<StreamSceneLayer> = listOf(testLayer("l1")),
    orientation: SceneDesignOrientation = SceneDesignOrientation.LANDSCAPE
): StreamScene = StreamScene(id = id, name = name, layers = layers, orientation = orientation)

internal fun testCollection(
    id: String,
    name: String = "Set $id",
    sceneIds: List<String> = emptyList()
): StreamSceneCollection = StreamSceneCollection(id = id, name = name, sceneIds = sceneIds)

/** A layered portrait scene (text + styled text + clock + timer). */
internal fun portraitShowcaseScene(): StreamScene = StreamScene(
    id = "show",
    name = "Showcase",
    layers = listOf(
        testLayer("l1", "Top-left title", z = 1),
        testLayer(
            "l2", "Rotated banner", z = 2,
            transform = SceneLayerTransform(0, 0, 150, 15)
        ),
        testLayer("l3", "", kind = SceneLayerKind.CLOCK, z = 3),
        testLayer(
            "l4", "", kind = SceneLayerKind.TIMER, z = 4,
            enabled = false
        )
    ),
    orientation = SceneDesignOrientation.PORTRAIT
)

/**
 * R4/K6 dual-layout scene: portrait-live placements with a designed
 * landscape alternate (adopted through the real switch path, then
 * diverged) — the editor renders visibly different layouts per side.
 */
internal fun dualLayoutScene(): StreamScene {
    val landscape = StreamScene(
        id = "dual",
        name = "Dual",
        layers = listOf(
            testLayer("l1", "Title", z = 1).copy(
                anchor = SceneOverlayAnchor.BOTTOM_RIGHT, marginPx = 60
            ),
            testLayer("l2", "Banner", z = 2).copy(
                anchor = SceneOverlayAnchor.BOTTOM_LEFT, marginPx = 90,
                transform = SceneLayerTransform(40, 0, 120, 0)
            )
        ),
        orientation = SceneDesignOrientation.LANDSCAPE
    )
    val adopted = landscape.switchDesignOrientation(SceneDesignOrientation.PORTRAIT)
    return adopted.copy(
        layers = listOf(
            adopted.layers[0].copy(
                anchor = SceneOverlayAnchor.TOP_LEFT, marginPx = 24
            ),
            adopted.layers[1].copy(
                anchor = SceneOverlayAnchor.TOP_RIGHT, marginPx = 24,
                transform = SceneLayerTransform(0, 30, 100, 0)
            )
        )
    )
}
