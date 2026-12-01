package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.capture.StreamingMode

/** Compact reference reading order, bound to the existing mode policy (not mock 2K60 presets). */
@Composable
internal fun NeuLiveQualityCard(mode: StreamingMode, onMode: (StreamingMode) -> Unit,
    quality: String, fps: String, onCustomize: () -> Unit) {
    val p = LocalMgsPalette.current
    ClaySurface(shape = RoundedCornerShape(32.dp)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ClaySectionLabel("Stream clarity")
                Text("Video quality", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.fillMaxWidth().then(clayInsetModifier(RoundedCornerShape(26.dp)))
                .selectableGroup().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StreamingMode.entries.forEach { option ->
                    val chosen = mode == option
                    val shape = RoundedCornerShape(22.dp)
                    Row(Modifier.fillMaxWidth().then(if (chosen) Modifier.clayMaterial(p, shape,
                        p.elevated, rank = ClayRank.Control) else Modifier)
                        .clip(shape).selectable(selected = chosen, role = Role.RadioButton) { onMode(option) }
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(option.label, color = if (chosen) p.primaryInk else p.text,
                            fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.25f))
                        Text(when (option) {
                            StreamingMode.AUTO -> "Adapts to network"
                            StreamingMode.HIGH_QUALITY -> "Prioritizes detail"
                            StreamingMode.PERFORMANCE -> "Prioritizes stability"
                            StreamingMode.CUSTOM -> "$quality · $fps FPS"
                        }, color = p.muted, fontSize = 11.sp, modifier = Modifier.weight(.75f))
                    }
                }
            }
            Text("Quality follows the selected mode, encoder support and network conditions. " +
                "Each platform keeps its reviewed output profile.", color = p.muted, fontSize = 12.sp, lineHeight = 18.sp)
            ClayButton("CUSTOMIZE ORIENTATION, RESOLUTION & FRAME RATE", onCustomize,
                style = ClayButtonStyle.Raised, modifier = Modifier.fillMaxWidth())
        }
    }
}
