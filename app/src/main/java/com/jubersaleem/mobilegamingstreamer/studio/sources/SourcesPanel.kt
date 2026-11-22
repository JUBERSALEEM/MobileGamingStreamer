package com.jubersaleem.mobilegamingstreamer.studio.sources

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayButton
import com.jubersaleem.mobilegamingstreamer.ClayButtonRow
import com.jubersaleem.mobilegamingstreamer.ClayButtonStyle
import com.jubersaleem.mobilegamingstreamer.ClayIconButton
import com.jubersaleem.mobilegamingstreamer.ClaySectionLabel
import com.jubersaleem.mobilegamingstreamer.ClaySurface
import com.jubersaleem.mobilegamingstreamer.ClayTextField
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.clayInsetModifier
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerKind
import com.jubersaleem.mobilegamingstreamer.scene.SceneSourceRegistry
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneSource
@Composable
fun SourcesPanel(
    scenes: List<StreamScene>,
    sources: List<StreamSceneSource>,
    targetSceneName: String,
    onCreateSource: (SceneLayerKind) -> Unit,
    onRenameSource: (String, String) -> Unit,
    onUpdateSourceText: (String, String) -> Unit,
    onReplaceSourceMedia: (String) -> Unit,
    onDeleteSource: (String) -> Unit,
    onPlaceSource: (String) -> Unit
) {
    val p = LocalMgsPalette.current
    val refCounts = remember(scenes, sources) {
        sources.associate { it.id to SceneSourceRegistry.placementRefCount(scenes, it.id) }
    }
    var expandedSources by remember { mutableStateOf(setOf<String>()) }
    ClaySurface(shape = RoundedCornerShape(30.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ClaySectionLabel("Sources")
            Text(
                text = "Reusable content: one source can sit in many scenes. Edits here update every scene using the source.",
                color = p.muted,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            Text(
                text = "NEW SOURCE:",
                color = p.muted,
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.1.sp
            )
            ClayButtonRow {
                ClayButton(
                    label = "TEXT",
                    onClick = { onCreateSource(SceneLayerKind.TEXT) },
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
                ClayButton(
                    label = "IMAGE",
                    onClick = { onCreateSource(SceneLayerKind.IMAGE) },
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
                ClayButton(
                    label = "VIDEO",
                    onClick = { onCreateSource(SceneLayerKind.VIDEO) },
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
            }
            ClayButtonRow {
                ClayButton(
                    label = "CLOCK",
                    onClick = { onCreateSource(SceneLayerKind.CLOCK) },
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
                ClayButton(
                    label = "TIMER",
                    onClick = { onCreateSource(SceneLayerKind.TIMER) },
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
            }
            sources.forEach { source ->
                SourceRow(
                    source = source,
                    refCount = refCounts[source.id] ?: 0,
                    targetSceneName = targetSceneName,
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

@Composable
private fun SourceRow(
    source: StreamSceneSource,
    refCount: Int,
    targetSceneName: String,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onRenameSource: (String, String) -> Unit,
    onUpdateSourceText: (String, String) -> Unit,
    onReplaceSourceMedia: (String) -> Unit,
    onDeleteSource: (String) -> Unit,
    onPlaceSource: (String) -> Unit
) {
    val p = LocalMgsPalette.current
    val kindLabel = if (source.kind == SceneLayerKind.IMAGE) "Image"
    else if (source.kind == SceneLayerKind.VIDEO) "Video"
    else if (source.kind == SceneLayerKind.CLOCK) "Clock"
    else if (source.kind == SceneLayerKind.TIMER) "Timer"
    else "Text"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .then(clayInsetModifier(RoundedCornerShape(22.dp), rim = false))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = source.name,
                    color = p.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = "$kindLabel • used by $refCount placement" +
                        (if (refCount == 1) "" else "s") +
                        if (source.implicit) " • auto" else "",
                    color = p.muted,
                    fontSize = 10.sp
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
                    fontSize = 11.sp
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
                    fontSize = 11.sp
                )
            }
            ClayButton(
                label = "ADD TO SCENE",
                onClick = { onPlaceSource(source.id) },
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Rounded.Add
            )
            Text(
                text = "Places into \"" + targetSceneName + "\" (the scene being edited).",
                color = p.muted,
                fontSize = 11.sp
            )
        }
    }
}

