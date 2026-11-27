package com.jubersaleem.mobilegamingstreamer.studio.inspector

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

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
