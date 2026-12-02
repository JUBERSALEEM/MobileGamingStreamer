package com.jubersaleem.mobilegamingstreamer.studio.canvas

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayOptionGroup
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.scene.SceneScreenLayout
import com.jubersaleem.mobilegamingstreamer.scene.SceneScreenSizing
import com.jubersaleem.mobilegamingstreamer.scene.SceneScreenSlot

@Composable
internal fun SceneScreenLayoutControls(layout: SceneScreenLayout, onChange: (SceneScreenLayout) -> Unit) {
    val slots = linkedMapOf("Full" to SceneScreenSlot.FULL, "Top ⅓" to SceneScreenSlot.TOP,
        "Middle ⅓" to SceneScreenSlot.MIDDLE, "Bottom ⅓" to SceneScreenSlot.BOTTOM)
    val sizes = linkedMapOf("Fit" to SceneScreenSizing.FIT, "Width" to SceneScreenSizing.WIDTH,
        "Height" to SceneScreenSizing.HEIGHT, "Compact" to SceneScreenSizing.COMPACT,
        "Cover" to SceneScreenSizing.COVER, "Output profile" to SceneScreenSizing.INHERIT)
    Column(verticalArrangement = Arrangement.spacedBy(8.compactSpace)) {
        ClayOptionGroup("SCREEN REGION · thirds have equal height", slots.keys.toList(),
            slots.entries.first { it.value == layout.slot }.key, { label ->
                onChange(layout.copy(slot = slots.getValue(label),
                    sizing = if (layout.sizing == SceneScreenSizing.INHERIT) SceneScreenSizing.FIT else layout.sizing))
            })
        sizes.keys.toList().chunked(3).forEachIndexed { index, labels ->
            ClayOptionGroup(if (index == 0) "SCREEN SIZE · Width/Height crop overflow inside the region" else "",
                labels, sizes.entries.first { it.value == layout.sizing }.key,
                { label -> onChange(layout.copy(sizing = sizes.getValue(label),
                    slot = if (sizes.getValue(label) == SceneScreenSizing.INHERIT) SceneScreenSlot.FULL else layout.slot)) })
        }
        Text("Fit shows the whole picture. Width/Height fill that axis; overflow is cropped. " +
            "Compact centres a smaller whole picture. Cover fills the region. Empty regions stay black. " +
            "Output profile restores saved destination framing; its editor background is an approximate Fit view.",
            color = LocalMgsPalette.current.muted, fontSize = 11.compactSp)
    }
}
