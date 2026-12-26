package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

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
    ClaySurface(shape = RoundedCornerShape(32.compactCorner), pigment = ClayPigment.forCard(0)) {
        Column(Modifier.fillMaxWidth().padding(20.compactSpace), verticalArrangement = Arrangement.spacedBy(18.compactSpace)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.compactSpace)) {
                ClaySectionLabel("Stream clarity")
                Text("Video quality", color = p.text, fontSize = 18.compactSp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.fillMaxWidth().then(clayInsetModifier(RoundedCornerShape(26.compactCorner)))
                .selectableGroup().padding(8.compactSpace), verticalArrangement = Arrangement.spacedBy(6.compactSpace)) {
                StreamingMode.entries.forEachIndexed { index, option ->
                    val chosen = mode == option
                    val optionPigment = ClayPigment.forCard(index + 1)
                    val optionPalette = p.forPigment(optionPigment)
                    val shape = RoundedCornerShape(22.compactCorner)
                    Row(Modifier.fillMaxWidth().then(
                        if (p.material == MgsMaterial.CLAY) Modifier.clayMaterial(p, shape,
                            if (chosen) optionPigment.stops(p)[1]
                            else mixColor(p.surface, optionPigment.stops(p)[1], .45f),
                            rank = if (chosen) ClayRank.Control else ClayRank.Chip,
                            drop = chosen, pigment = optionPigment)
                        else if (chosen) Modifier.clayMaterial(p, shape,
                            p.elevated, rank = ClayRank.Control) else Modifier)
                        .clip(shape).selectable(selected = chosen, role = Role.RadioButton) { onMode(option) }
                        .padding(horizontal = 16.compactSpace, vertical = 18.compactSpace),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.compactSpace)) {
                        Text(option.label, color = if (chosen) optionPalette.primaryInk else optionPalette.text,
                            fontSize = 13.compactSp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.25f))
                        Text(when (option) {
                            StreamingMode.AUTO -> "Selects a starting profile"
                            StreamingMode.HIGH_QUALITY -> "Prioritizes detail"
                            StreamingMode.PERFORMANCE -> "Prioritizes stability"
                            StreamingMode.CUSTOM -> "$quality · $fps FPS"
                        }, color = optionPalette.muted, fontSize = 11.compactSp, modifier = Modifier.weight(.75f))
                    }
                }
            }
            Text(if (mode == StreamingMode.AUTO)
                "Smart Auto searches the full profile ladder against encoder evidence and safety limits. On GO LIVE, a short upload sample on the validated default network may inform the aggregate bitrate budget, including on metered mobile data where your carrier may charge. It is not destination-specific or sustained and does not verify receiver playback. Unknown capacity keeps a stated 720p30 policy target, not a measurement. Each platform keeps its saved profile."
                else "Quality follows the selected mode and encoder support. Network reachability is not upload capacity, and receiver playback is not verified here. Each platform keeps its reviewed profile.",
                color = p.muted, fontSize = 12.compactSp, lineHeight = 18.compactLineSp)
            ClayButton("CUSTOMIZE ORIENTATION, RESOLUTION & FRAME RATE", onCustomize,
                style = ClayButtonStyle.Raised, modifier = Modifier.fillMaxWidth())
        }
    }
}
