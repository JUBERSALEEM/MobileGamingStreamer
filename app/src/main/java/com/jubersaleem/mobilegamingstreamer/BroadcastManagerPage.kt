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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Metadata / Broadcast Manager.
 *
 * YouTube Direct: title + description + privacy are sent via the existing
 * `liveBroadcasts.insert` (same OAuth grant, no new scopes). Tags,
 * category, game name and thumbnail are stored locally as presets —
 * the liveBroadcasts resource has no fields for them, so the UI says so.
 *
 * Generic RTMP: nothing here is transmitted. RTMP has no metadata
 * channel. Everything is local-only and the UI says so.
 */
@Composable
fun BroadcastManagerPage(
    metadata: BroadcastMetadata,
    presets: List<MetadataPreset>,
    onBack: () -> Unit,
    onMetadataChange: (BroadcastMetadata) -> Unit,
    onSavePreset: (String) -> Unit,
    onApplyPreset: (String) -> Unit,
    onDeletePreset: (String) -> Unit
) {
    val p = LocalMgsPalette.current
    var presetName by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(12.compactSpace)) {
        ClayButton(
            label = "BACK TO SETTINGS",
            onClick = onBack,
            style = ClayButtonStyle.Raised,
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            modifier = Modifier.fillMaxWidth()
        )
        ClayPageHeader(
            eyebrow = "Settings · Metadata",
            title = "Broadcast manager",
            subtitle = "Title and description go to YouTube. Tags, category, game and thumbnail are local presets — YouTube's broadcast API has no fields for them. RTMP sends no metadata at all.",
            accent = ClayAccent.Secondary
        )

        ClaySurface(shape = RoundedCornerShape(28.compactCorner), pigment = ClayPigment.forCard(0)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.compactSpace),
                verticalArrangement = Arrangement.spacedBy(10.compactSpace)
            ) {
                ClaySectionLabel("Broadcast details", tone = ClayTone.Active)
                ClayTextField(
                    value = metadata.title,
                    onValueChange = { onMetadataChange(metadata.copy(title = BroadcastMetadata.cap(it, BroadcastMetadata.MAX_TITLE))) },
                    label = "Title (sent to YouTube)"
                )
                ClayTextField(
                    value = metadata.description,
                    onValueChange = { onMetadataChange(metadata.copy(description = BroadcastMetadata.cap(it, BroadcastMetadata.MAX_DESCRIPTION))) },
                    label = "Description (sent to YouTube)",
                    singleLine = false
                )
                ClayOptionGroup(
                    "Privacy",
                    BroadcastMetadata.PRIVACY_VALUES,
                    metadata.privacy,
                    { v -> onMetadataChange(metadata.copy(privacy = v)) }
                )
                ClayGroove()
                ClaySectionLabel("Local-only presets (not sent)")
                ClayTextField(
                    value = metadata.tags,
                    onValueChange = { onMetadataChange(metadata.copy(tags = BroadcastMetadata.cap(it, BroadcastMetadata.MAX_TAGS))) },
                    label = "Tags (local only)"
                )
                ClayTextField(
                    value = metadata.category,
                    onValueChange = { onMetadataChange(metadata.copy(category = BroadcastMetadata.cap(it, BroadcastMetadata.MAX_CATEGORY))) },
                    label = "Category (local only)"
                )
                ClayTextField(
                    value = metadata.gameName,
                    onValueChange = { onMetadataChange(metadata.copy(gameName = BroadcastMetadata.cap(it, BroadcastMetadata.MAX_GAME))) },
                    label = "Game name (local only)"
                )
                ClayTextField(
                    value = metadata.thumbnailRef,
                    onValueChange = { onMetadataChange(metadata.copy(thumbnailRef = BroadcastMetadata.cap(it, BroadcastMetadata.MAX_THUMB))) },
                    label = "Thumbnail reference (local only)"
                )
                val error = BroadcastMetadata.validate(metadata)
                if (error != null) {
                    Text(text = error, color = p.dangerDeep, fontSize = 11.compactSp)
                } else {
                    Text(
                        text = "Saved on this device. Title, description and privacy are used for the next YouTube broadcast.",
                        color = p.muted,
                        fontSize = 10.compactSp,
                        lineHeight = 14.compactLineSp
                    )
                }
            }
        }

        ClaySurface(shape = RoundedCornerShape(28.compactCorner), pigment = ClayPigment.forCard(1)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.compactSpace),
                verticalArrangement = Arrangement.spacedBy(10.compactSpace)
            ) {
                ClaySectionLabel("Metadata presets", tone = ClayTone.Accent)
                Row(horizontalArrangement = Arrangement.spacedBy(8.compactSpace)) {
                    ClayTextField(
                        value = presetName,
                        onValueChange = { presetName = it },
                        label = "Preset name",
                        modifier = Modifier.weight(1f)
                    )
                    ClayButton(
                        label = "SAVE",
                        onClick = {
                            if (presetName.isNotBlank()) {
                                onSavePreset(presetName.trim())
                                presetName = ""
                            }
                        },
                        icon = Icons.Rounded.Add
                    )
                }
                if (presets.isEmpty()) {
                    Text(
                        text = "No presets yet. Save the current details as a preset to reuse them.",
                        color = p.muted,
                        fontSize = 11.compactSp
                    )
                } else {
                    presets.forEach { preset ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.compactSpace)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = preset.name,
                                    color = p.text,
                                    fontSize = 13.compactSp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = preset.metadata.title,
                                    color = p.muted,
                                    fontSize = 11.compactSp,
                                    maxLines = 1
                                )
                            }
                            ClayButton(
                                label = "APPLY",
                                onClick = { onApplyPreset(preset.id) },
                                style = ClayButtonStyle.Raised
                            )
                            ClayButton(
                                label = "DELETE",
                                onClick = { onDeletePreset(preset.id) },
                                style = ClayButtonStyle.Inset
                            )
                        }
                    }
                }
            }
        }
    }
}
