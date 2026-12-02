package com.jubersaleem.mobilegamingstreamer.studio.sources

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayButton
import com.jubersaleem.mobilegamingstreamer.ClayButtonRow
import com.jubersaleem.mobilegamingstreamer.ClayButtonStyle
import com.jubersaleem.mobilegamingstreamer.ClayIconButton
import com.jubersaleem.mobilegamingstreamer.ClayTextField
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.clayInsetModifier
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerKind
import com.jubersaleem.mobilegamingstreamer.scene.SceneSourceRegistry
import com.jubersaleem.mobilegamingstreamer.scene.SourcePickerPolicy
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneSource

/**
 * R7 Source Picker: the old inline sources panel as a bottom
 * sheet over the shared [SourcePickerPolicy] core. Library
 * first (AUTO placements after), per-row usage counts, place
 * gated on the target scene's layer cap, create gated on the
 * library cap.
 *
 * Creation is LIBRARY-ONLY: NEW TEXT/IMAGE/... mints a source
 * the user places later. A brand-new thing in the scene NOW
 * goes through the manager's direct-add actions instead — the
 * picker never places what it creates.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourcePickerSheet(
    scenes: List<StreamScene>,
    sources: List<StreamSceneSource>,
    targetSceneName: String,
    targetLayerCount: Int,
    onCreateSource: (SceneLayerKind) -> Unit,
    onRenameSource: (String, String) -> Unit,
    onUpdateSourceText: (String, String) -> Unit,
    onReplaceSourceMedia: (String) -> Unit,
    onDeleteSource: (String) -> Unit,
    onPlaceSource: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalMgsPalette.current
    val ordered = remember(sources) { SourcePickerPolicy.pickerOrder(sources) }
    val refCounts = remember(scenes, sources) {
        sources.associate { it.id to SceneSourceRegistry.placementRefCount(scenes, it.id) }
    }
    val canCreate = SourcePickerPolicy.canCreate(sources.size)
    val canPlace = SourcePickerPolicy.canPlace(targetLayerCount)
    var expandedSources by remember { mutableStateOf(setOf<String>()) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("source_picker"),
        containerColor = p.surface
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.compactSpace).padding(bottom = 24.compactSpace),
            verticalArrangement = Arrangement.spacedBy(10.compactSpace)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "SOURCES — REUSE ACROSS SCENES",
                    color = p.muted,
                    fontSize = 9.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.1.sp,
                    modifier = Modifier.weight(1f)
                )
                ClayIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Close source picker",
                    onClick = onDismiss
                )
            }
            Text(
                text = "Reusable content: one source can sit in many scenes. Edits here update every scene using the source.",
                color = p.muted,
                fontSize = 11.compactSp,
                lineHeight = 16.compactLineSp
            )
            Text(
                text = "NEW SOURCE:",
                color = p.muted,
                fontSize = 9.compactSp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.1.sp
            )
            ClayButtonRow {
                ClayButton(
                    label = "TEXT",
                    onClick = { onCreateSource(SceneLayerKind.TEXT) },
                    enabled = canCreate,
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
                ClayButton(
                    label = "IMAGE",
                    onClick = { onCreateSource(SceneLayerKind.IMAGE) },
                    enabled = canCreate,
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
                ClayButton(
                    label = "VIDEO",
                    onClick = { onCreateSource(SceneLayerKind.VIDEO) },
                    enabled = canCreate,
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
            }
            ClayButtonRow {
                ClayButton(
                    label = "CLOCK",
                    onClick = { onCreateSource(SceneLayerKind.CLOCK) },
                    enabled = canCreate,
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
                ClayButton(
                    label = "TIMER",
                    onClick = { onCreateSource(SceneLayerKind.TIMER) },
                    enabled = canCreate,
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
            }
            if (!canCreate) {
                Text(
                    text = SourcePickerPolicy.sourceCapNote(),
                    color = p.muted,
                    fontSize = 11.compactSp
                )
            }
            if (!canPlace) {
                Text(
                    text = SourcePickerPolicy.layerCapNote(),
                    color = p.muted,
                    fontSize = 11.compactSp
                )
            }
            if (ordered.isEmpty()) {
                Text(
                    text = "No sources yet. Create one above, then place it into any scene.",
                    color = p.muted,
                    fontSize = 11.compactSp
                )
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.compactSpace)) {
                items(ordered, key = { it.id }) { source ->
                    PickerRow(
                        source = source,
                        refCount = refCounts[source.id] ?: 0,
                        targetSceneName = targetSceneName,
                        canPlace = canPlace,
                        expanded = expandedSources.contains(source.id),
                        onToggleExpand = {
                            expandedSources = if (expandedSources.contains(source.id)) {
                                expandedSources - source.id
                            } else {
                                expandedSources + source.id
                            }
                        },
                        onRenameSource = onRenameSource,
                        onUpdateSourceText = onUpdateSourceText,
                        onReplaceSourceMedia = onReplaceSourceMedia,
                        onDeleteSource = onDeleteSource,
                        onPlaceSource = onPlaceSource
                    )
                }
            }
        }
    }
}

@Composable
private fun PickerRow(
    source: StreamSceneSource,
    refCount: Int,
    targetSceneName: String,
    canPlace: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onRenameSource: (String, String) -> Unit,
    onUpdateSourceText: (String, String) -> Unit,
    onReplaceSourceMedia: (String) -> Unit,
    onDeleteSource: (String) -> Unit,
    onPlaceSource: (String) -> Unit
) {
    val p = LocalMgsPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.compactCorner))
            .then(clayInsetModifier(RoundedCornerShape(22.compactCorner), rim = false))
            .padding(12.compactSpace),
        verticalArrangement = Arrangement.spacedBy(10.compactSpace)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.compactSpace)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = source.name,
                    color = p.text,
                    fontSize = 13.compactSp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = SourcePickerPolicy.rowSubtitle(source.kind, refCount, source.implicit),
                    color = p.muted,
                    fontSize = 10.compactSp
                )
            }
            ClayIconButton(
                icon = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse source" else "Expand source",
                onClick = onToggleExpand
            )
            ClayIconButton(
                icon = Icons.Rounded.Delete,
                contentDescription = "Delete " + source.name,
                onClick = { onDeleteSource(source.id) }
            )
        }
        if (expanded) {
            ClayTextField(
                value = source.name,
                onValueChange = { onRenameSource(source.id, it) },
                label = "Source name"
            )
            if (source.kind == SceneLayerKind.TEXT) {
                ClayTextField(
                    value = source.text,
                    onValueChange = { onUpdateSourceText(source.id, it) },
                    label = "Source text (updates every scene using it)"
                )
            } else if (source.kind == SceneLayerKind.IMAGE || source.kind == SceneLayerKind.VIDEO) {
                Text(
                    text = if (source.mediaUri == null) "No media attached."
                    else "Media attached.",
                    color = p.muted,
                    fontSize = 11.compactSp
                )
                ClayButton(
                    label = "REPLACE MEDIA",
                    onClick = { onReplaceSourceMedia(source.id) },
                    style = ClayButtonStyle.Raised
                )
            } else {
                Text(
                    text = "No content to edit — time is rendered live.",
                    color = p.muted,
                    fontSize = 11.compactSp
                )
            }
            ClayButton(
                label = "ADD TO SCENE",
                onClick = { onPlaceSource(source.id) },
                enabled = canPlace,
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Rounded.Add
            )
            Text(
                text = SourcePickerPolicy.placeTargetNote(targetSceneName),
                color = p.muted,
                fontSize = 11.compactSp
            )
        }
    }
}
