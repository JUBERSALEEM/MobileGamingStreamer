package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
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
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.direct.VideoMetadataPlan

/**
 * One destination's setup sheet (redesign phases 3–4): tapping a
 * destination card on the Live page opens THIS — the only place that
 * destination is configured. Output Layout and Broadcast Manager fold
 * into these sheets:
 *  - YouTube sheet: stream details (title/description/privacy sent to
 *    YouTube via liveBroadcasts.insert), local-only metadata + presets
 *    (YouTube's broadcast API has no fields for them), the vertical
 *    sub-destination, and the destination's own quality profile.
 *  - Custom RTMP sheet: the server vault fields + its quality profile.
 *  - Vertical sheet: deep-links the Account page where its ingest and
 *    key are managed (phase 1 keeps every sign-in/secret task there).
 */
/** The YouTube destination: stream details, presets, vertical, quality. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YouTubeDestinationSheet(
    metadata: BroadcastMetadata,
    presets: List<MetadataPreset>,
    verticalEnabled: Boolean,
    verticalReady: Boolean,
    thumbnailSet: Boolean,
    onPickThumbnail: () -> Unit,
    onClearThumbnail: () -> Unit,
    linked: Boolean,
    quality: OutputLayoutDestination?,
    onMetadataChange: (BroadcastMetadata) -> Unit,
    onSavePreset: (String) -> Unit,
    onApplyPreset: (String) -> Unit,
    onDeletePreset: (String) -> Unit,
    onVerticalToggle: (Boolean) -> Unit,
    onOpenAccounts: () -> Unit,
    onSaveQualityProfile: (DestinationProfile) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalMgsPalette.current
    var presetName by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surface) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SheetHeader(title = "YouTube", onDismiss = onDismiss)
            if (!linked) {
                Text(
                    text = "Not linked. Open the Account page to link YouTube.",
                    color = p.muted,
                    fontSize = 12.sp
                )
                ClayButton(label = "OPEN ACCOUNT PAGE", onClick = onOpenAccounts, style = ClayButtonStyle.Raised)
            }
            ClaySectionLabel("Stream details")
            ClayTextField(
                value = metadata.title,
                onValueChange = {
                    onMetadataChange(
                        metadata.copy(title = BroadcastMetadata.cap(it, BroadcastMetadata.MAX_TITLE))
                    )
                },
                label = "Title (sent to YouTube)"
            )
            ClayTextField(
                value = metadata.description,
                onValueChange = {
                    onMetadataChange(
                        metadata.copy(description = BroadcastMetadata.cap(it, BroadcastMetadata.MAX_DESCRIPTION))
                    )
                },
                label = "Description (sent to YouTube)",
                singleLine = false
            )
            ClayOptionGroup(
                "Privacy",
                BroadcastMetadata.PRIVACY_VALUES,
                metadata.privacy,
                { v -> onMetadataChange(metadata.copy(privacy = v)) }
            )
            ClayOptionGroup(
                "Category",
                VideoMetadataPlan.CATEGORY_IDS.keys.toList(),
                metadata.category,
                { v -> onMetadataChange(metadata.copy(category = v)) }
            )
            ClayGroove()
            ClaySectionLabel("Discoverability (sent with new broadcasts)")
            ClayTextField(
                value = metadata.tags,
                onValueChange = {
                    onMetadataChange(
                        metadata.copy(tags = BroadcastMetadata.cap(it, BroadcastMetadata.MAX_TAGS))
                    )
                },
                label = "Tags (comma separated)"
            )
            ClayTextField(
                value = metadata.gameName,
                onValueChange = {
                    onMetadataChange(
                        metadata.copy(gameName = BroadcastMetadata.cap(it, BroadcastMetadata.MAX_GAME))
                    )
                },
                label = "Game name (a tag + a \"Game:\" line in the description)"
            )
            // Device ask: the games people actually play, as one-tap picks.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                VideoMetadataPlan.GAME_QUICK_PICKS.forEach { game ->
                    Text(
                        text = game,
                        color = if (metadata.gameName == game) p.primaryInk else p.muted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(percent = 50))
                            .background(if (metadata.gameName == game) p.primarySoft else p.inset)
                            .clickable { onMetadataChange(metadata.copy(gameName = game)) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Thumbnail",
                        color = p.text,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (thumbnailSet) {
                            "Custom thumbnail set — uploaded when the broadcast is created."
                        } else {
                            "Pick an image up to 4 MB — it is compressed to YouTube's 2 MB limit automatically."
                        },
                        color = p.muted,
                        fontSize = 10.sp
                    )
                }
                ClayButton(label = "CHOOSE", onClick = onPickThumbnail, style = ClayButtonStyle.Raised)
                if (thumbnailSet) {
                    ClayButton(label = "CLEAR", onClick = onClearThumbnail, style = ClayButtonStyle.Inset)
                }
            }
            val metadataError = BroadcastMetadata.validate(metadata)
            if (metadataError != null) {
                Text(text = metadataError, color = p.dangerDeep, fontSize = 11.sp)
            } else {
                Text(
                    text = "Saved on this device. For a NEW broadcast, title, description, privacy, " +
                        "tags, category, game name and the thumbnail are all sent to YouTube " +
                        "(the game name becomes a tag plus a \"Game:\" line). A REUSED broadcast " +
                        "keeps the title/description you set in YouTube Studio.",
                    color = p.muted,
                    fontSize = 10.sp
                )
            }
            ClayGroove()
            ClaySectionLabel("Metadata presets")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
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
                    fontSize = 11.sp
                )
            } else {
                presets.forEach { preset ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preset.name,
                                color = p.text,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = preset.metadata.title,
                                color = p.muted,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }
                        ClayButton(label = "APPLY", onClick = { onApplyPreset(preset.id) }, style = ClayButtonStyle.Raised)
                        ClayButton(label = "DELETE", onClick = { onDeletePreset(preset.id) }, style = ClayButtonStyle.Inset)
                    }
                }
            }
            ClayGroove()
            ClaySectionLabel("Vertical feed (9:16)")
            Text(
                text = if (verticalReady) {
                    "Second feed on YouTube's backup ingest. Toggling it ON with YouTube makes the stream dual."
                } else {
                    "Set up the vertical feed on the Account page (backup ingest URL + second key)."
                },
                color = p.muted,
                fontSize = 12.sp
            )
            if (verticalReady) {
                ClayToggleRow(
                    title = "YouTube Vertical",
                    description = "Include the 9:16 feed in GO LIVE.",
                    checked = verticalEnabled,
                    onCheckedChange = onVerticalToggle
                )
            } else {
                ClayButton(label = "SET UP ON ACCOUNT PAGE", onClick = onOpenAccounts, style = ClayButtonStyle.Raised)
            }
            quality?.let { dest ->
                ClayGroove()
                ClaySectionLabel("Quality for this destination")
                Text(
                    text = dest.selection?.summaryLine() ?: dest.profile.label(),
                    color = p.primaryInk,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                DestinationQualityEditor(dest = dest, onSaveProfile = onSaveQualityProfile)
            }
        }
    }
}

/** The Custom RTMP destination: the server vault fields + its quality. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomDestinationSheet(
    existingId: String?,
    existingName: String,
    existingServer: String,
    quality: OutputLayoutDestination?,
    onSave: (id: String?, name: String, server: String, key: String) -> Unit,
    onDelete: (() -> Unit)?,
    onSaveQualityProfile: (DestinationProfile) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalMgsPalette.current
    var name by remember { mutableStateOf(existingName) }
    var server by remember { mutableStateOf(existingServer) }
    var key by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surface) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SheetHeader(
                title = if (existingId == null) "Add Custom RTMP" else existingName.ifBlank { "Custom RTMP" },
                onDismiss = onDismiss
            )
            ClayTextField(value = name, onValueChange = { name = it }, label = "Name")
            ClayTextField(value = server, onValueChange = { server = it }, label = "rtmp(s)://server URL")
            ClayTextField(
                value = key,
                onValueChange = { key = it },
                label = if (existingId == null) "Stream key" else "Stream key (leave blank to keep the saved key)",
                password = true
            )
            ClayButton(
                label = "SAVE",
                onClick = { onSave(existingId, name.trim(), server.trim(), key) },
                style = ClayButtonStyle.Filled
            )
            if (onDelete != null) {
                ClayButton(label = "DELETE SERVER", onClick = { onDelete(); onDismiss() }, style = ClayButtonStyle.Raised)
            }
            Text(
                text = "Keys are stored in the device vault and are never displayed again.",
                color = p.muted,
                fontSize = 10.sp
            )
            quality?.let { dest ->
                ClayGroove()
                ClaySectionLabel("Quality for this destination")
                Text(
                    text = dest.selection?.summaryLine() ?: dest.profile.label(),
                    color = p.primaryInk,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                DestinationQualityEditor(dest = dest, onSaveProfile = onSaveQualityProfile)
            }
        }
    }
}

/** The vertical feed's sheet: its configuration lives on the Account page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VerticalDestinationSheet(
    ready: Boolean,
    enabled: Boolean,
    onOpenAccounts: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalMgsPalette.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surface) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SheetHeader(title = "YouTube Vertical", onDismiss = onDismiss)
            Text(
                text = if (ready) {
                    "The 9:16 feed publishes to YouTube's backup ingest with its own second key. " +
                        "Change its settings on the Account page."
                } else {
                    "Not set up yet. On the Account page, paste the BACKUP RTMPS ingest URL " +
                        "(b.rtmps.youtube.com) and the second stream key for the vertical feed."
                },
                color = p.muted,
                fontSize = 12.sp
            )
            if (ready) {
                ClayToggleRow(
                    title = "Include in GO LIVE",
                    description = "YouTube + Vertical ON = dual stream.",
                    checked = enabled,
                    onCheckedChange = { onOpenAccounts() }
                )
                Text(
                    text = "The vertical toggle lives on the Account page with its ingest and key.",
                    color = p.muted,
                    fontSize = 10.sp
                )
            } else {
                ClayButton(label = "SET UP ON ACCOUNT PAGE", onClick = onOpenAccounts, style = ClayButtonStyle.Raised)
            }
        }
    }
}

@Composable
private fun SheetHeader(title: String, onDismiss: () -> Unit) {
    val p = LocalMgsPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title.uppercase(),
            color = p.text,
            fontSize = 15.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.weight(1f)
        )
        ClayIconButton(icon = Icons.Rounded.Close, contentDescription = "Close", onClick = onDismiss)
    }
}
