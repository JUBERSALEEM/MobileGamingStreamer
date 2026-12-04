package com.arcstream.studio.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * High-level render-plan tests for a live camera frame, beyond the Camera2 pixel-coordinate transform tests.
 *
 * The preview's FramedPicture and the broadcast compositor both consume FitMath for this camera box. These assertions
 * pin the resulting destination rectangles at preview/output scales and for both scene orientations.
 */
class CameraScenePresentationTest {
    private val cameraAspect = 4f / 3f
    private val camera = SceneLayer(
        id = "camera",
        label = "Camera",
        kind = SceneSourceKind.CAMERA,
        x = 0.25f,
        y = 0.25f,
        w = 0.5f,
        h = 0.5f,
        fit = LayerFit.FIT,
        mediaAspect = cameraAspect
    )

    @Test
    fun `live landscape camera keeps its true aspect through preview and programme render plans`() {
        val scene = SceneState(
            id = "landscape",
            name = "Landscape",
            aspect = SceneAspect.HORIZONTAL,
            sources = listOf(camera)
        )
        val programme = SceneRenderPlan.of(scene, 1920, 1080) { cameraAspect }
        val preview = SceneRenderPlan.of(scene, 960, 540) { cameraAspect }
        val programmeLayer = programme.layers.single()
        val previewLayer = preview.layers.single()

        assertEquals(cameraAspect, programmeLayer.contentAspect, 0.0001f)
        assertEquals(programmeLayer.left / 2f, previewLayer.left, 0.0001f)
        assertEquals(programmeLayer.top / 2f, previewLayer.top, 0.0001f)
        assertEquals(programmeLayer.width / 2f, previewLayer.width, 0.0001f)
        assertEquals(programmeLayer.height / 2f, previewLayer.height, 0.0001f)

        val previewFit = FitMath.place(previewLayer.width, previewLayer.height, previewLayer.contentAspect, LayerFit.FIT)
        assertEquals(cameraAspect, previewFit.width / previewFit.height, 0.0001f)
        assertTrue("Fit leaves pillarbox bars for a 4:3 image in a 16:9 box", previewFit.width < previewLayer.width)
        assertEquals(previewLayer.height, previewFit.height, 0.001f)
    }

    @Test
    fun `Fill crops a landscape camera proportionally in portrait output without stretching`() {
        val layer = camera.copy(x = 0f, y = 0f, w = 1f, h = 1f, fit = LayerFit.FILL)
        val scene = SceneState(
            id = "portrait",
            name = "Portrait",
            aspect = SceneAspect.VERTICAL,
            sources = listOf(layer)
        )
        val render = SceneRenderPlan.of(scene, 1080, 1920) { cameraAspect }
        val resolved = render.layers.single()
        val fill = FitMath.place(resolved.width, resolved.height, resolved.contentAspect, resolved.layer.fit)

        assertEquals(cameraAspect, fill.width / fill.height, 0.0001f)
        assertTrue("Fill covers the tall scene and crops both horizontal edges", fill.width > 1080f)
        assertEquals(1920f, fill.height, 0.001f)
        assertEquals(-740f, fill.left, 0.5f)
        assertEquals("scene rotation must not rotate the webcam source", cameraAspect, resolved.contentAspect, 0.0001f)
    }

    @Test
    fun `switching scene orientation preserves a user-edited camera box and fit mode`() {
        val store = SceneStudioState()
        val scene = store.active
        val source = requireNotNull(store.addLayer(scene.id, SceneSourceKind.CAMERA, zone = SceneZone.CENTRE))
        store.setMediaAspect(scene.id, source.id, cameraAspect)
        store.setFit(scene.id, source.id, LayerFit.FILL)
        store.resizeLayer(scene.id, source.id, 0.2f, 0.15f, 0.55f, 0.42f)
        store.moveLayer(scene.id, source.id, 0.28f, 0.21f)
        val before = requireNotNull(store.active.layer(source.id))

        store.setAspect(scene.id, SceneAspect.HORIZONTAL)
        val after = requireNotNull(store.active.layer(source.id))

        assertEquals(before.x, after.x, 0f)
        assertEquals(before.y, after.y, 0f)
        assertEquals(before.w, after.w, 0f)
        assertEquals(before.h, after.h, 0f)
        assertEquals(before.fit, after.fit)
        assertEquals(cameraAspect, after.mediaAspect!!, 0.0001f)
    }
}
