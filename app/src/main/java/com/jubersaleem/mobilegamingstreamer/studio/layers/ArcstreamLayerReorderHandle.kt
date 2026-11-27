package com.jubersaleem.mobilegamingstreamer.studio.layers

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.ArcstreamDesign
import kotlin.math.roundToInt

/** Stable-key gesture dispatches front-first display indices through the Activity policy. */
@Composable
fun ArcstreamLayerReorderHandle(id: String, displayIndex: Int, rowHeight: Int, count: Int, locked: Boolean, onMove: (Int) -> Unit) {
    val indexNow by rememberUpdatedState(displayIndex)
    val heightNow by rememberUpdatedState(rowHeight)
    val moveNow by rememberUpdatedState(onMove)
    Text(if(locked) "Layer order locked" else "↕ Drag to reorder", color = ArcstreamDesign.blue,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(10.dp)
            .semantics { contentDescription = "Reorder layer $id" }
            .pointerInput(id, locked, count) {
                if(!locked) {
                    var anchor = 0; var travel = 0f; var sent = -1
                    detectVerticalDragGestures(onDragStart = { anchor = indexNow; travel = 0f; sent = anchor },
                        onVerticalDrag = { change, amount ->
                            change.consume(); travel += amount
                            val target = (anchor + (travel / heightNow.coerceAtLeast(48)).roundToInt()).coerceIn(0, (count - 1).coerceAtLeast(0))
                            if(target != sent) { sent = target; moveNow(target) }
                        })
                }
            })
}
