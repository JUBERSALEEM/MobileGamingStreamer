package com.jubersaleem.mobilegamingstreamer.studio.canvas

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import com.jubersaleem.mobilegamingstreamer.scene.INSPECTOR_HANDLE_TOUCH_PX
import com.jubersaleem.mobilegamingstreamer.scene.SceneEditorViewport
import com.jubersaleem.mobilegamingstreamer.scene.SceneInspector
import com.jubersaleem.mobilegamingstreamer.scene.SceneInspectorHandle
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerTransform
import com.jubersaleem.mobilegamingstreamer.scene.ScenePickQuad
import com.jubersaleem.mobilegamingstreamer.scene.ScenePreviewBox
import com.jubersaleem.mobilegamingstreamer.scene.SceneRectPx
import com.jubersaleem.mobilegamingstreamer.scene.SceneSnapGuides
import com.jubersaleem.mobilegamingstreamer.scene.SceneSnapPolicy
import com.jubersaleem.mobilegamingstreamer.scene.SceneTransformResolve
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneLayer
import kotlin.math.roundToInt
import kotlin.math.sqrt
internal fun Modifier.canvasGestures(
    sceneId: String,
    boxesState: State<List<ScenePreviewBox>?>,
    layersState: State<List<StreamSceneLayer>>,
    viewportState: MutableState<SceneEditorViewport>,
    selectedId: String?,
    refWidthPx: Int,
    refHeightPx: Int,
    touchSlop: Float,
    snapEnabledState: State<Boolean>,
    guidesState: MutableState<SceneSnapGuides>,
    onUpdateLayerTransform: (String, String, SceneLayerTransform) -> Unit,
    onSelectLayer: (String?) -> Unit
): Modifier = composed {
    val updateTransform by rememberUpdatedState(onUpdateLayerTransform)
    val selectLayer by rememberUpdatedState(onSelectLayer)
    pointerInput(sceneId, selectedId, refWidthPx, refHeightPx, touchSlop) {
        try {
            // awaitEachGesture is the loop (one block run per down→all-up
            // gesture); the AwaitPointerEventScope receiver supplies size,
            // awaitFirstDown, and awaitPointerEvent.
            awaitEachGesture {
                val refW = refWidthPx.toFloat()
                val refH = refHeightPx.toFloat()
                val down = awaitFirstDown(requireUnconsumed = false)
                val w = size.width.toFloat()
                val h = size.height.toFloat()
                if (w <= 0f || h <= 0f || refW <= 0f || refH <= 0f) return@awaitEachGesture
                val baseX = w / refW
                val baseY = h / refH
                // Hit-test once at down (quads are canvas-space).
                var hitId: String? = null
                var startTransform: SceneLayerTransform? = null
                // R5: snap anchors — the dragged frame at gesture start plus
                // peer frames (AABBs of the canvas-space quads). A null start
                // anchor (degenerate quad) falls back to exact unsnapped
                // writes for the whole gesture.
                var startAabb: SceneRectPx? = null
                var peerAabbs: List<SceneRectPx> = emptyList()
                val downBoxes = boxesState.value
                if (downBoxes != null) {
                    val vp = viewportState.value
                    val cx = vp.toCanvasX(down.position.x, w, refW)
                    val cy = vp.toCanvasY(down.position.y, h, refH)
                    val canvasQuads = downBoxes.filter { it.enabled }.map { box ->
                        val q = FloatArray(8)
                        var i = 0
                        while (i < 8) {
                            q[i] = box.quad[i] * refW
                            q[i + 1] = box.quad[i + 1] * refH
                            i += 2
                        }
                        Pair(box.id, q)
                    }
                    val picks = canvasQuads.map { ScenePickQuad(it.first, it.second) }
                    hitId = SceneTransformResolve.pickTopmost(picks, cx, cy)
                    startTransform = layersState.value.firstOrNull { it.id == hitId }?.transform
                    startAabb = canvasQuads.firstOrNull { it.first == hitId }?.second?.let {
                        SceneSnapPolicy.aabbFromQuad(it)
                    }
                    peerAabbs = canvasQuads.filter { it.first != hitId }.mapNotNull {
                        SceneSnapPolicy.aabbFromQuad(it.second)
                    }
                }
                // K5: locked layers reject geometry (drag pans like empty
                // canvas); tap-to-select still works (selection is separate).
                val hitLocked = layersState.value.firstOrNull { it.id == hitId }?.locked == true
                // K4: handle snapshot for the SELECTED layer. Handles belong
                // to the selection and only arm when the down ALSO hit it — a
                // front layer above the handles steals the gesture. Radius is
                // the screen touch size mapped to canvas (tappable at any zoom).
                var pendingHandle: SceneInspectorHandle? = null
                var handleCenterX = 0f
                var handleCenterY = 0f
                var handleCornerX = 0f
                var handleCornerY = 0f
                var handleStartAngle = 0f
                if (downBoxes != null && selectedId != null && hitId == selectedId && !hitLocked) {
                    val selBox = downBoxes.firstOrNull { it.id == selectedId && it.enabled }
                    if (selBox != null) {
                        val vp = viewportState.value
                        val cx = vp.toCanvasX(down.position.x, w, refW)
                        val cy = vp.toCanvasY(down.position.y, h, refH)
                        val q = FloatArray(8)
                        var i = 0
                        while (i < 8) {
                            q[i] = selBox.quad[i] * refW
                            q[i + 1] = selBox.quad[i + 1] * refH
                            i += 2
                        }
                        val layout = SceneInspector.handleLayout(q)
                        val radiusCanvas = INSPECTOR_HANDLE_TOUCH_PX / (baseX * vp.zoom)
                        val armed = SceneInspector.hitHandle(layout, cx, cy, radiusCanvas)
                        if (armed != null) {
                            pendingHandle = armed
                            handleCenterX = SceneTransformResolve.quadCenterX(q)
                            handleCenterY = SceneTransformResolve.quadCenterY(q)
                            val ci = when (armed) {
                                SceneInspectorHandle.CORNER_BL -> 0
                                SceneInspectorHandle.CORNER_BR -> 1
                                SceneInspectorHandle.CORNER_TL -> 2
                                else -> 3
                            }
                            handleCornerX = layout.cornersPx[ci * 2]
                            handleCornerY = layout.cornersPx[ci * 2 + 1]
                            handleStartAngle =
                                SceneInspector.pointerAngleDeg(handleCenterX, handleCenterY, cx, cy)
                        }
                    }
                }
                var mode = 0 // 0 pending, 1 move, 2 pan, 3 pinch, 4 corner, 5 rotate
                var totalX = 0f
                var totalY = 0f
                var lastX = down.position.x
                var lastY = down.position.y
                var pinchDist = 0f
                var pinchX = 0f
                var pinchY = 0f
                var gestureDone = false
                while (!gestureDone) {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.filter { it.pressed }
                    // A layer can be locked/deleted externally while a finger is down.
                    // Never continue writing geometry to that stale gesture target.
                    if (mode == 1 || mode == 4 || mode == 5) {
                        val target = layersState.value.firstOrNull { it.id == hitId }
                        if (target == null || target.locked || !target.enabled) break
                    }
                    if (pressed.isEmpty()) {
                        gestureDone = true
                    } else if (pressed.size >= 2) {
                        val ax = pressed[0].position.x
                        val ay = pressed[0].position.y
                        val bx = pressed[1].position.x
                        val by = pressed[1].position.y
                        val dist = sqrt((ax - bx) * (ax - bx) + (ay - by) * (ay - by))
                        val focusX = (ax + bx) / 2f
                        val focusY = (ay + by) / 2f
                        if (mode != 3) {
                            mode = 3
                            pinchDist = dist
                            pinchX = focusX
                            pinchY = focusY
                        } else if (pinchDist > 1f && dist > 1f) {
                            val vp = viewportState.value
                            val zoomed = vp.zoomAt(focusX, focusY, dist / pinchDist, w, h, refW, refH)
                            // Centroid travel pans on top of the anchored zoom.
                            val panX = (focusX - pinchX) / (baseX * zoomed.zoom)
                            val panY = (focusY - pinchY) / (baseY * zoomed.zoom)
                            viewportState.value = zoomed.copy(
                                centerX = zoomed.centerX - panX,
                                centerY = zoomed.centerY - panY
                            )
                            pinchDist = dist
                            pinchX = focusX
                            pinchY = focusY
                        }
                        pressed.forEach { it.consume() }
                        // R5: guides live only during a move drag.
                        guidesState.value = SceneSnapGuides.EMPTY
                    } else {
                        val change = pressed[0]
                        // Manual deltas from `position` (stable API across
                        // Compose versions — no positionChange() shape dep).
                        val dx = change.position.x - lastX
                        val dy = change.position.y - lastY
                        lastX = change.position.x
                        lastY = change.position.y
                        totalX += dx
                        totalY += dy
                        if (mode == 0 && sqrt(totalX * totalX + totalY * totalY) > touchSlop) {
                            mode = if (hitId != null && startTransform != null && !hitLocked) {
                                when (pendingHandle) {
                                    SceneInspectorHandle.ROTATE -> 5
                                    SceneInspectorHandle.CORNER_BL, SceneInspectorHandle.CORNER_BR,
                                    SceneInspectorHandle.CORNER_TL, SceneInspectorHandle.CORNER_TR -> 4
                                    null -> 1
                                }
                            } else 2
                        }
                        val st = startTransform
                        val hid = hitId
                        if (mode == 1 && hid != null && st != null) {
                            val vp = viewportState.value
                            // R5: the unsnapped proposal funnels through the
                            // pure snap core (safe-clamped, then snapped per
                            // axis with guides); a null anchor writes the
                            // proposal exactly (no drift, no jump).
                            val unsnappedDx = totalX / (baseX * vp.zoom)
                            val unsnappedDy = totalY / (baseY * vp.zoom)
                            val snapped = startAabb?.let {
                                SceneSnapPolicy.snapMove(
                                    it, unsnappedDx, unsnappedDy,
                                    peerAabbs, refWidthPx, refHeightPx, snapEnabledState.value
                                )
                            }
                            guidesState.value = snapped?.guides ?: SceneSnapGuides.EMPTY
                            updateTransform(
                                sceneId, hid,
                                st.copy(
                                    dxPx = st.dxPx + (snapped?.dxPx ?: unsnappedDx).roundToInt(),
                                    dyPx = st.dyPx + (snapped?.dyPx ?: unsnappedDy).roundToInt()
                                )
                            )
                            change.consume()
                        } else if ((mode == 4 || mode == 5) && hid != null && st != null) {
                            // R5: guides live only during a move drag.
                            guidesState.value = SceneSnapGuides.EMPTY
                            // K4 handle drags: absolute writes from the
                            // gesture-start snapshot (same no-drift funnel).
                            val vp = viewportState.value
                            val px = vp.toCanvasX(change.position.x, w, refW)
                            val py = vp.toCanvasY(change.position.y, h, refH)
                            updateTransform(
                                sceneId, hid,
                                if (mode == 4) {
                                    st.copy(
                                        scalePct = SceneInspector.scaleForCornerDrag(
                                            handleCenterX, handleCenterY,
                                            handleCornerX, handleCornerY,
                                            st.scalePct, px, py
                                        )
                                    )
                                } else {
                                    st.copy(
                                        rotDeg = SceneInspector.rotationForRotateDrag(
                                            handleCenterX, handleCenterY,
                                            handleStartAngle, st.rotDeg, px, py
                                        )
                                    )
                                }
                            )
                            change.consume()
                        } else if (mode == 2) {
                            val vp = viewportState.value
                            viewportState.value = vp.copy(
                                centerX = vp.centerX - dx / (baseX * vp.zoom),
                                centerY = vp.centerY - dy / (baseY * vp.zoom)
                            )
                            change.consume()
                            // R5: guides live only during a move drag.
                            guidesState.value = SceneSnapGuides.EMPTY
                        }
                        // mode 3 with one finger left: hold still (no jump).
                    }
                    if (event.changes.all { !it.pressed }) gestureDone = true
                }
                // R5: guides live only during a move drag.
                guidesState.value = SceneSnapGuides.EMPTY
                if (mode == 0) {
                    // Tap (never left touch slop): select, else deselect.
                    // The editor opens the inspector sheet for taps (drags
                    // never reach this branch — mode != 0 past slop).
                    selectLayer(hitId)
                }
            }
        } finally {
            // Orientation/scene changes cancel pointerInput. Never leave stale snap guides.
            guidesState.value = SceneSnapGuides.EMPTY
        }
    }
}

/**
 * K4 layer inspector (editor-only): numeric geometry for the selected
 * layer. X/Y are the resolved home-center in reference-canvas pixels,
 * W/H the resolved frame size (aspect-locked: one degree of freedom),
 * scale/rotation direct. Every conversion routes through the shared
 * pure [SceneInspector] core and every write is an ABSOLUTE transform
 * through [onUpdateLayerTransform] — the same funnel as drags, so
 * numeric edits and direct manipulation can never disagree. Drafts
 * reset whenever the layer transform changes externally (drag writes
 * flow back into the fields); APPLY commits all four frame fields at
 * once, sliders apply immediately.
 */
