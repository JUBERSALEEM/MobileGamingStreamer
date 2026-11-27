package com.jubersaleem.mobilegamingstreamer.studio.inspector

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*
import com.jubersaleem.mobilegamingstreamer.scene.InspectorPolicy

data class ArcstreamLayerGeometry(val x: Float, val y: Float, val width: Float, val height: Float)

@Composable
fun ArcstreamLayerInspector(name: String, geometry: ArcstreamLayerGeometry, locked: Boolean, onApply: (ArcstreamLayerGeometry) -> Unit, onDismiss: () -> Unit) {
    var x by remember(geometry) { mutableStateOf(geometry.x.toString()) }
    var y by remember(geometry) { mutableStateOf(geometry.y.toString()) }
    var w by remember(geometry) { mutableStateOf(geometry.width.toString()) }
    var h by remember(geometry) { mutableStateOf(geometry.height.toString()) }
    val numbers = listOf(x, y, w, h).map { it.toFloatOrNull() }
    val valid = numbers.all { it != null && it.isFinite() } && (numbers[2] ?: 0f) > 0f && (numbers[3] ?: 0f) > 0f
    ArcstreamDialog(name, onDismiss) {
        ArcstreamField("X", x, { x = it }); ArcstreamField("Y", y, { y = it })
        ArcstreamField("Width", w, { w = it }); ArcstreamField("Height", h, { h = it })
        ArcstreamAction("Apply", enabled = valid && !locked, onClick = {
            if (valid && !locked) onApply(ArcstreamLayerGeometry(numbers[0]!!, numbers[1]!!, numbers[2]!!, numbers[3]!!))
        })
    }
}

@Composable
fun ArcstreamLayerStyleControls(sceneId: String, layer: com.jubersaleem.mobilegamingstreamer.scene.StreamSceneLayer, actions: StudioActions) {
    fun change(value: Float, action: (String, String, Int) -> Unit) { if (!layer.locked) action(sceneId, layer.id, value.toInt()) }
    Text("Margin", color = ArcstreamDesign.muted)
    androidx.compose.material3.Slider(InspectorPolicy.displayMargin(layer.marginPx), { change(it, actions.onLayerMargin) }, enabled = !layer.locked, valueRange = 0f..InspectorPolicy.MARGIN_MAX_PX.toFloat())
    Text("Maximum width", color = ArcstreamDesign.muted)
    androidx.compose.material3.Slider(InspectorPolicy.displayMaxWidth(layer.maxWidthPx), { change(it, actions.onLayerMaxWidth) }, enabled = !layer.locked, valueRange = InspectorPolicy.MAX_WIDTH_MIN_PX.toFloat()..InspectorPolicy.MAX_WIDTH_MAX_PX.toFloat())
    Text("Opacity", color = ArcstreamDesign.muted)
    androidx.compose.material3.Slider(InspectorPolicy.displayAlpha(layer.alpha), { if (!layer.locked) actions.onLayerAlpha(sceneId, layer.id, it) }, enabled = !layer.locked)
    Text("Border", color = ArcstreamDesign.muted)
    androidx.compose.material3.Slider(InspectorPolicy.displayBorder(layer.borderWidthPx), { change(it, actions.onLayerBorderWidth) }, enabled = !layer.locked, valueRange = 0f..InspectorPolicy.BORDER_MAX_PX.toFloat())
    Text("Corner radius", color = ArcstreamDesign.muted)
    androidx.compose.material3.Slider(InspectorPolicy.displayRadius(layer.cornerRadiusPx), { change(it, actions.onLayerCornerRadius) }, enabled = !layer.locked, valueRange = 0f..InspectorPolicy.RADIUS_MAX_PX.toFloat())
    Text("Shadow", color = ArcstreamDesign.muted)
    androidx.compose.material3.Slider(InspectorPolicy.displayShadow(layer.shadowOffsetPx), { change(it, actions.onLayerShadowOffset) }, enabled = !layer.locked, valueRange = 0f..InspectorPolicy.SHADOW_MAX_PX.toFloat())
}

@Composable
fun ArcstreamLayerTransformControls(sceneId: String, layer: com.jubersaleem.mobilegamingstreamer.scene.StreamSceneLayer, actions: StudioActions) {
    val transform = layer.transform.sanitized()
    fun save(value: com.jubersaleem.mobilegamingstreamer.scene.SceneLayerTransform) {
        if (!layer.locked) actions.onUpdateLayerTransform(sceneId, layer.id, value.clamped())
    }
    Text("Horizontal position", color = ArcstreamDesign.muted)
    androidx.compose.material3.Slider(transform.dxPx.toFloat().coerceIn(-1920f,1920f), { save(transform.copy(dxPx = it.toInt())) }, enabled = !layer.locked, valueRange = -1920f..1920f)
    Text("Vertical position", color = ArcstreamDesign.muted)
    androidx.compose.material3.Slider(transform.dyPx.toFloat().coerceIn(-1920f,1920f), { save(transform.copy(dyPx = it.toInt())) }, enabled = !layer.locked, valueRange = -1920f..1920f)
    Text("Scale", color = ArcstreamDesign.muted)
    androidx.compose.material3.Slider(transform.scalePct.toFloat(), { save(com.jubersaleem.mobilegamingstreamer.scene.SceneInspector.transformForScale(transform,it.toInt())) }, enabled = !layer.locked, valueRange = 1f..400f)
    Text("Rotation", color = ArcstreamDesign.muted)
    androidx.compose.material3.Slider(transform.rotDeg.toFloat(), { save(com.jubersaleem.mobilegamingstreamer.scene.SceneInspector.transformForRotation(transform,it.toInt())) }, enabled = !layer.locked, valueRange = 0f..359f)
}
