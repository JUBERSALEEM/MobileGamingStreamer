package com.arcstream.studio.ui.model

import org.junit.Assert.assertEquals
import org.junit.Test

class CameraSourceStateTest {
    @Test
    fun `camera zoom and facing edits do not change the scene rectangle`() {
        val store = SceneStudioState()
        val scene = store.active
        val camera = requireNotNull(store.addLayer(scene.id, SceneSourceKind.CAMERA))
        val original = store.active.sources.single { it.id == camera.id }

        store.setCameraZoom(scene.id, camera.id, 2.5f)
        store.setCameraFacing(scene.id, camera.id, CameraFacing.BACK)

        val updated = store.active.sources.single { it.id == camera.id }
        assertEquals(original.x, updated.x, 0f)
        assertEquals(original.y, updated.y, 0f)
        assertEquals(original.w, updated.w, 0f)
        assertEquals(original.h, updated.h, 0f)
        assertEquals(2.5f, updated.cameraZoom, 0f)
        assertEquals(CameraFacing.BACK, updated.cameraFacing)
    }

    @Test
    fun `camera settings survive scene snapshot restore`() {
        val store = SceneStudioState()
        val scene = store.active
        val camera = requireNotNull(store.addLayer(scene.id, SceneSourceKind.CAMERA))
        store.setCameraFacing(scene.id, camera.id, CameraFacing.BACK)
        store.setCameraZoom(scene.id, camera.id, 2.25f)

        val restored = SceneStudioState().apply { restore(store.snapshot()) }
        val layer = restored.active.sources.single()
        assertEquals(CameraFacing.BACK, layer.cameraFacing)
        assertEquals(2.25f, layer.cameraZoom, 0f)
    }

    @Test
    fun `camera zoom is bounded to supported software range`() {
        val store = SceneStudioState()
        val scene = store.active
        val camera = requireNotNull(store.addLayer(scene.id, SceneSourceKind.CAMERA))
        store.setCameraZoom(scene.id, camera.id, 20f)
        assertEquals(CameraZoomMath.MAX_SOFTWARE_ZOOM, store.active.sources.single().cameraZoom, 0f)
    }
}
