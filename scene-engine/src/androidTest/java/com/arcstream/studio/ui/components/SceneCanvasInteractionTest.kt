package com.arcstream.studio.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.arcstream.studio.ui.model.CameraFacing
import com.arcstream.studio.ui.model.SceneAspect
import com.arcstream.studio.ui.model.SceneLayer
import com.arcstream.studio.ui.model.SceneSourceKind
import com.arcstream.studio.ui.model.SceneState
import com.arcstream.studio.ui.theme.ArcStreamTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Runs real Compose pointer routing and touch injection on an Android test activity. */
class SceneCanvasInteractionTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var state: MutableState<SceneState>
    private lateinit var selected: MutableState<String?>

    private fun cameraLayer(
        id: String = "camera",
        x: Float = 0.2f,
        y: Float = 0.2f,
        w: Float = 0.4f,
        h: Float = 0.4f,
        locked: Boolean = false
    ) = SceneLayer(
        id = id,
        label = id,
        kind = SceneSourceKind.CAMERA,
        x = x,
        y = y,
        w = w,
        h = h,
        cameraFacing = CameraFacing.BACK,
        locked = locked
    )

    private fun show(
        layers: List<SceneLayer>,
        selectedId: String? = null,
        aspect: SceneAspect = SceneAspect.HORIZONTAL
    ) {
        state = mutableStateOf(
            SceneState(
                id = "test-scene",
                name = "Touch test",
                aspect = aspect,
                sources = layers
            )
        )
        selected = mutableStateOf(selectedId)
        composeRule.setContent {
            ArcStreamTheme {
                SceneCanvas(
                    scene = state.value,
                    selectedId = selected.value,
                    onSelect = { selected.value = it },
                    onMove = { id, x, y ->
                        state.value = state.value.updateLayer(id) { it.copy(x = x, y = y) }
                    },
                    onResize = { id, x, y, w, h ->
                        state.value = state.value.updateLayer(id) { it.copy(x = x, y = y, w = w, h = h) }
                    },
                    onAddSource = {},
                    showGuides = false,
                    modifier = Modifier.width(320.dp),
                    maxHeight = 180.dp
                )
            }
        }
        composeRule.onNodeWithTag("scene-canvas-frame").assertExists()
    }

    @Test
    fun `tap selects the topmost overlapping layer`() {
        val bottom = cameraLayer(id = "bottom")
        val top = cameraLayer(id = "top")
        show(listOf(bottom, top))

        composeRule.onNodeWithTag("scene-layer-bottom").performTouchInput { click(center) }

        composeRule.runOnIdle { assertEquals("top", selected.value) }
    }

    @Test
    fun `drag follows a touchscreen from an interior grab point without snapping the source to the finger`() {
        val layer = cameraLayer()
        show(listOf(layer))
        val frameSize = composeRule.onNodeWithTag("scene-canvas-frame").fetchSemanticsNode().size
        val dxScreenPx = 90f
        val start = Offset(frameSize.width * (layer.x + layer.w * 0.28f), frameSize.height * (layer.y + layer.h * 0.42f))

        composeRule.onNodeWithTag("scene-canvas-frame").performTouchInput {
            down(start)
            repeat(9) { moveBy(Offset(dxScreenPx / 9f, 0f)) }
            up()
        }

        composeRule.runOnIdle {
            val moved = state.value.sources.single()
            assertEquals(layer.x + dxScreenPx / frameSize.width, moved.x, 0.012f)
            assertEquals("dragging does not resize", layer.w, moved.w, 0.0001f)
            assertEquals("selection occurs in the same gesture", layer.id, selected.value)
        }
    }

    @Test
    fun `drag tracking remains in scene coordinates at two times zoom`() {
        val layer = cameraLayer()
        show(listOf(layer))
        repeat(4) { composeRule.onNodeWithText("+").performClick() }
        val frameSize = composeRule.onNodeWithTag("scene-canvas-frame").fetchSemanticsNode().size
        val zoom = 2f
        val start = Offset(
            frameSize.width / 2f + (frameSize.width * (layer.x + layer.w / 2f) - frameSize.width / 2f) * zoom,
            frameSize.height / 2f + (frameSize.height * (layer.y + layer.h / 2f) - frameSize.height / 2f) * zoom
        )
        val dxScreenPx = 80f

        composeRule.onNodeWithTag("scene-canvas-frame").performTouchInput {
            down(start)
            repeat(8) { moveBy(Offset(dxScreenPx / 8f, 0f)) }
            up()
        }

        composeRule.runOnIdle {
            assertEquals(layer.x + dxScreenPx / (zoom * frameSize.width), state.value.sources.single().x, 0.012f)
        }
    }

    @Test
    fun `portrait canvas tracks horizontal and vertical drags in normalized scene coordinates`() {
        val layer = cameraLayer()
        show(listOf(layer), aspect = SceneAspect.VERTICAL)
        val frameSize = composeRule.onNodeWithTag("scene-canvas-frame").fetchSemanticsNode().size
        val start = Offset(frameSize.width * (layer.x + layer.w / 2f), frameSize.height * (layer.y + layer.h / 2f))
        val delta = Offset(12f, 24f)

        composeRule.onNodeWithTag("scene-canvas-frame").performTouchInput {
            down(start)
            repeat(6) { moveBy(Offset(delta.x / 6f, delta.y / 6f)) }
            up()
        }

        composeRule.runOnIdle {
            val moved = state.value.sources.single()
            assertEquals(layer.x + delta.x / frameSize.width, moved.x, 0.015f)
            assertEquals(layer.y + delta.y / frameSize.height, moved.y, 0.015f)
            assertEquals(layer.w, moved.w, 0.0001f)
            assertEquals(layer.h, moved.h, 0.0001f)
        }
    }

    @Test
    fun `bottom right handle resizes independently and a locked layer ignores drags`() {
        val layer = cameraLayer()
        show(listOf(layer), selectedId = layer.id)
        val width = composeRule.onNodeWithTag("scene-canvas-frame").fetchSemanticsNode().size.width
        composeRule.onNodeWithTag("scene-handle-camera-BOTTOM_RIGHT").performTouchInput {
            down(center)
            repeat(8) { moveBy(Offset(8f, 6f)) }
            up()
        }
        composeRule.runOnIdle {
            val resized = state.value.sources.single()
            assertTrue(resized.w > layer.w)
            assertTrue(resized.h > layer.h)
            assertEquals(layer.x, resized.x, 0.001f)
            assertEquals(layer.y, resized.y, 0.001f)
        }

        val locked = cameraLayer(locked = true)
        show(listOf(locked))
        val lockedFrameSize = composeRule.onNodeWithTag("scene-canvas-frame").fetchSemanticsNode().size
        composeRule.onNodeWithTag("scene-layer-camera").performTouchInput {
            down(center)
            repeat(8) { moveBy(Offset(10f, 8f)) }
            up()
        }
        composeRule.runOnIdle {
            val unchanged = state.value.sources.single()
            assertEquals(locked.x, unchanged.x, 0f)
            assertEquals(locked.y, unchanged.y, 0f)
            assertEquals(locked.w, unchanged.w, 0f)
            assertEquals(locked.h, unchanged.h, 0f)
            assertTrue(lockedFrameSize.width > 0)
        }
    }

    private fun SceneState.updateLayer(id: String, transform: (SceneLayer) -> SceneLayer): SceneState =
        copy(sources = sources.map { if (it.id == id) transform(it) else it })
}
