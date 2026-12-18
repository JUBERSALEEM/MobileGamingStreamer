package com.jubersaleem.mobilegamingstreamer.studio

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arcstream.studio.ui.model.SceneState
import com.jubersaleem.mobilegamingstreamer.*

/** Reference home hierarchy: saved scenes, shared source mixer, then the retained live canvas.
 * All preview pixels and actions are supplied by the real scene owner; this component owns no model.
 */
@Composable
internal fun SceneStudioHome(
    scenes: List<SceneState>, active: SceneState, saved: Boolean, broadcastActive: Boolean,
    status: String, onClose: () -> Unit, onAudio: () -> Unit, onToggleMode: () -> Unit,
    onSettings: () -> Unit, onCreate: () -> Unit, onTemplates: () -> Unit,
    onEdit: (String) -> Unit, onAddSource: () -> Unit, onSave: () -> Unit,
    onSelect: (String) -> Unit, onTake: (String) -> Unit, onRename: (String) -> Unit,
    onCopy: (String) -> Unit, onDelete: (String) -> Unit,
    onShare: () -> Unit, onStopShare: () -> Unit, captureStatus: String,
    monitor: @Composable () -> Unit, bottomNavigation: @Composable () -> Unit,
    onStretchScreens: () -> Unit = {}, onMaterial: ((MgsMaterial) -> Unit)? = null
) {
    val p = LocalMgsPalette.current
    var canvasMenu by remember { mutableStateOf(false) }
    var collectionMenu by remember { mutableStateOf(false) }
    // The Scene host consumes the same semantic palette as Stream, Audio and HUD.
    val blue = p.surface
    val lavender = p.primarySoft
    val mint = p.successSoft
    val sand = p.elevated
    val pageTop = p.background
    val chrome = p
    CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyMedium.copy(
        fontFamily = StudioInter, letterSpacing = 0.sp, lineHeight = 18.compactLineSp)) {
    val backdropStyle = LocalMgsStyle.current
    val backdropBrush = rememberStudioBackdropBrush(p, backdropStyle)
    Column(Modifier.fillMaxSize().drawBehind { drawMgsRootBackground(p, size, backdropStyle, backdropBrush) }
        .safeDrawingPadding().testTag("reference_scenes_home")) {
        val liquidGlass = p.material == MgsMaterial.GLASS || p.material == MgsMaterial.HYBRID
        Box(Modifier.fillMaxWidth().padding(horizontal = if (liquidGlass) 16.dp else 16.compactSpace,
            vertical = if (liquidGlass) 16.dp else 16.compactSpace)) {
            CompositionLocalProvider(LocalMgsPalette provides chrome) {
                StudioTopPanel("SCENES", status, onClose, onToggleMode, onSettings, onMaterial = onMaterial)
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("reference_scene_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(if (liquidGlass) 16.dp else 16.compactSpace)) {
            item("page_heading") {
                Column(verticalArrangement = Arrangement.spacedBy(4.compactSpace)) {
                    Text("STUDIO", color = p.primaryInk, fontSize = 11.compactSp, lineHeight = 16.compactLineSp,
                        fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                    Text("Studio deck", color = p.text, fontSize = 20.compactSp, lineHeight = 22.compactLineSp, fontWeight = FontWeight.Bold)
                    Text("Switch scenes and balance microphone vs. game audio.",
                        color = p.muted, fontSize = 11.compactSp, lineHeight = 16.compactLineSp)
                    // The Audio destination is the existing mixer, not a second audio owner.
                    Row(Modifier.fillMaxWidth().then(clayInsetModifier(RoundedCornerShape(50))).padding(4.compactSpace)) {
                        SceneAction("Scenes", {}, Modifier.weight(1f), lavender, compact = true)
                        TextButton(onClick = onAudio, modifier = Modifier.weight(1f).height(28.dp)) {
                            Text("Audio", color = p.muted, fontSize = 11.compactSp, lineHeight = 16.compactLineSp)
                        }
                    }
                }
            }
            item("scene_collection") {
                StudioPlate(lavender, Modifier.testTag("scene_collection")) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.compactSpace)) {
                        SceneEmblem(lavender)
                        Column(Modifier.weight(1f)) {
                            Text("Scenes", color = p.text, fontSize = 12.compactSp, lineHeight = 16.compactLineSp, fontWeight = FontWeight.Bold)
                            Text("${scenes.size} ${if (saved) "saved" else "scenes"} · each keeps its own canvas", color = p.muted,
                                fontSize = 11.compactSp, lineHeight = 16.compactLineSp)
                        }
                        Box {
                            StudioMore("Scene collection actions", { collectionMenu = true })
                            DropdownMenu(collectionMenu, { collectionMenu = false }) {
                                DropdownMenuItem(text = { Text("Rename scene") }, onClick = { collectionMenu = false; onRename(active.id) })
                                DropdownMenuItem(text = { Text("Copy scene") }, onClick = { collectionMenu = false; onCopy(active.id) })
                                DropdownMenuItem(text = { Text("Delete scene") }, enabled = scenes.size > 1,
                                    onClick = { collectionMenu = false; onDelete(active.id) })
                            }
                        }
                    }
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.compactSpace)) {
                        // Two compact cards on a phone, one column for narrow/large-text windows.
                        val fontScale = LocalDensity.current.fontScale
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val columns = if (maxWidth >= 300.dp && fontScale < 1.3f) 2 else 1
                            Column(verticalArrangement = Arrangement.spacedBy(10.compactSpace)) {
                                scenes.chunked(columns).forEach { row ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.compactSpace)) {
                                        row.forEach { entry ->
                                            key(entry.id) {
                                                SceneCollectionCard(entry, entry.id == active.id, broadcastActive,
                                                    scenes.size > 1, Modifier.weight(1f), onEdit, onSelect,
                                                    onRename, onCopy, onDelete, onTake)
                                            }
                                        }
                                        if (row.size < columns) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.compactSpace)) {
                            SceneAction("NEW SCENE", onCreate, Modifier.weight(1f).testTag("scene_create"), lavender, Icons.Rounded.Add)
                            SceneAction("TEMPLATES", onTemplates, Modifier.weight(1f).testTag("scene_templates"), sand, Icons.Rounded.GridView)
                        }
                        SceneAction("RENAME SCENE", { onRename(active.id) }, Modifier.fillMaxWidth(), mint, Icons.Rounded.Edit)
                    }
                }
            }
            item("sound_channels") {
                SourceMixControls()
            }
            item("live_canvas") {
                StudioPlate(blue, Modifier.testTag("scene_live_canvas")) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.compactSpace)) {
                        SceneEmblem(blue)
                        Column(Modifier.weight(1f)) {
                            Text("Live canvas", color = p.text, fontSize = 12.compactSp, lineHeight = 16.compactLineSp, fontWeight = FontWeight.Bold)
                            Text("${active.name} · ${active.aspect.label} · ${active.aspect.pixels}",
                                color = p.muted, fontSize = 11.compactSp, lineHeight = 16.compactLineSp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Row(Modifier.clayMaterial(scenePaintPalette(mint), RoundedCornerShape(50),
                            if (p.material == MgsMaterial.CLAY && !p.isDark) mint else p.successSoft,
                            rank = ClayRank.Chip).padding(horizontal = 7.compactSpace, vertical = 3.compactSpace),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.compactSpace)) {
                            Box(Modifier.size(6.dp).background(p.success, CircleShape))
                            Text(active.sources.size.toString(), color = p.text, fontSize = 11.compactSp, lineHeight = 16.compactLineSp,
                                fontWeight = FontWeight.Bold)
                        }
                        Box {
                            StudioMore("Canvas actions", { canvasMenu = true })
                            DropdownMenu(canvasMenu, { canvasMenu = false }) {
                                DropdownMenuItem(text = { Text("Edit canvas") }, onClick = { canvasMenu = false; onEdit(active.id) })
                                DropdownMenuItem(text = { Text(if (captureStatus == "LIVE") "Shared screen connected" else "Connect shared screen") }, enabled = !broadcastActive,
                                    onClick = { canvasMenu = false; onShare() })
                                DropdownMenuItem(text = { Text("Stretch screen layers in all scenes") },
                                    onClick = { canvasMenu = false; onStretchScreens() })
                                DropdownMenuItem(text = { Text("Stop shared input for all scenes") }, enabled = !broadcastActive,
                                    onClick = { canvasMenu = false; onStopShare() })
                                if (broadcastActive) DropdownMenuItem(text = { Text("Take") }, onClick = { canvasMenu = false; onTake(active.id) })
                                Text("Screen input: $captureStatus", color = p.muted, fontSize = 11.compactSp, modifier = Modifier.padding(16.compactSpace))
                                Text(if (broadcastActive) "Programme composition · not receiver playback" else "Local draft · not broadcasting",
                                    color = p.muted, fontSize = 11.compactSp, modifier = Modifier.padding(16.compactSpace))
                            }
                        }
                    }
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.compactSpace)) {
                        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Edit canvas") { onEdit(active.id) },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.compactSpace)) {
                            Box(Modifier.size(64.dp, 112.dp).clip(RoundedCornerShape(12.compactCorner)).testTag("scene_home_preview"),
                                contentAlignment = Alignment.Center) { monitor() }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.compactSpace)) {
                                Text(active.summary, color = p.text, fontSize = 11.compactSp, lineHeight = 16.compactLineSp, fontWeight = FontWeight.Bold,
                                    maxLines = 3, overflow = TextOverflow.Ellipsis)
                                Text("${active.aspect.pixels} · you place and size every source", color = p.muted,
                                    fontSize = 11.compactSp, lineHeight = 16.compactLineSp)
                                Text(if (saved) "SAVED ON THIS DEVICE · TAP TO EDIT" else "UNSAVED CHANGES · TAP TO EDIT",
                                    color = if (saved) p.successDeep else p.warningDeep, fontSize = 11.compactSp, lineHeight = 16.compactLineSp,
                                    fontWeight = FontWeight.Bold)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.compactSpace)) {
                            SceneAction("ADD SOURCE", onAddSource, Modifier.weight(1f), mint, Icons.Rounded.Add)
                            SceneAction(if (saved) "SAVED" else "SAVE", onSave, Modifier.weight(1f), mint, Icons.Rounded.Save)
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 14.compactSpace, vertical = 8.compactSpace)) {
            CompositionLocalProvider(LocalMgsPalette provides chrome) { bottomNavigation() }
        }
    }
    }
}

@Composable
private fun SceneCollectionCard(entry: SceneState, selected: Boolean, broadcastActive: Boolean,
    canDelete: Boolean, modifier: Modifier, onEdit: (String) -> Unit, onSelect: (String) -> Unit,
    onRename: (String) -> Unit, onCopy: (String) -> Unit, onDelete: (String) -> Unit,
    onTake: (String) -> Unit) {
    val p = LocalMgsPalette.current
    var menu by remember(entry.id) { mutableStateOf(false) }
    val shape = if (p.material == MgsMaterial.GLASS || p.material == MgsMaterial.HYBRID)
        RoundedCornerShape(28.dp) else RoundedCornerShape(20.compactCorner)
    Column(modifier.testTag("reference_scene_card_${entry.id}")
        .clayMaterial(p, shape, if (selected) p.primarySoft else p.elevated, rank = ClayRank.Control,
            state = MgsSurfaceState(selected = selected))
        .clip(shape).clickable(role = Role.Button, onClickLabel = "Edit ${entry.name}") { onEdit(entry.id) }
        .padding(10.compactSpace), verticalArrangement = Arrangement.spacedBy(6.compactSpace)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SceneEmblem(p.surface)
            Spacer(Modifier.weight(1f))
            Box {
                StudioMore("Actions for ${entry.name}", { menu = true }, Modifier.testTag("scene_menu_${entry.id}"))
                DropdownMenu(menu, { menu = false }) {
                    listOf("Edit", "Select", "Rename", "Copy", "Delete").forEach { label ->
                        DropdownMenuItem(text = { Text(label) }, enabled = label != "Delete" || canDelete,
                            onClick = { menu = false; when (label) {
                                "Edit" -> onEdit(entry.id); "Select" -> onSelect(entry.id)
                                "Rename" -> onRename(entry.id); "Copy" -> onCopy(entry.id); else -> onDelete(entry.id)
                            } })
                    }
                    if (broadcastActive) DropdownMenuItem(text = { Text("Take") },
                        onClick = { menu = false; onTake(entry.id) })
                }
            }
        }
        Text(entry.name, color = p.text, style = MaterialTheme.typography.titleSmall,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(entry.aspect.label, color = p.muted, style = MaterialTheme.typography.bodySmall)
        Text(entry.summary, color = p.muted, style = MaterialTheme.typography.bodySmall,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (selected) Text("SELECTED", color = p.primaryInk, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun StudioPlate(tint: Color, modifier: Modifier = Modifier, inner: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalMgsPalette.current
    val glass = p.material == MgsMaterial.GLASS || p.material == MgsMaterial.HYBRID
    val shape = RoundedCornerShape(if (glass) { if (inner) 24.dp else 32.dp }
        else if (inner) 18.compactCorner else 24.compactCorner)
    val fill = if (inner) p.elevated else p.surface
    Column(modifier.fillMaxWidth().clayMaterial(scenePaintPalette(tint), shape, fill, rank = if (inner) ClayRank.Control else ClayRank.Card)
        .padding(12.compactSpace), verticalArrangement = Arrangement.spacedBy(12.compactSpace), content = content)
}

@Composable
private fun SceneAction(label: String, onClick: () -> Unit, modifier: Modifier, tint: Color, icon: ImageVector? = null, compact: Boolean = false) {
    val p = LocalMgsPalette.current
    val shape = RoundedCornerShape(50)
    Row(modifier.clayMaterial(scenePaintPalette(tint), shape, if (p.material == MgsMaterial.CLAY && !p.isDark) tint else p.surface,
        rank = ClayRank.Control).clip(shape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
        .heightIn(min = 48.dp).padding(horizontal = 8.compactSpace, vertical = if (compact) 4.compactSpace else 6.compactSpace),
        horizontalArrangement = Arrangement.spacedBy(6.compactSpace, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, tint = p.text, modifier = Modifier.size(14.dp))
        Text(label, color = p.text, fontSize = 11.compactSp, lineHeight = 16.compactLineSp, fontWeight = FontWeight.Bold, maxLines = 2)
    }
}

@Composable
private fun SceneEmblem(tint: Color) {
    val p = LocalMgsPalette.current
    Box(Modifier.size(36.dp).clayMaterial(scenePaintPalette(tint), CircleShape,
        if (p.material == MgsMaterial.CLAY && !p.isDark) tint else p.elevated, rank = ClayRank.Chip), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Layers, null, tint = p.text, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun StudioMore(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalMgsPalette.current
    IconButton(onClick, modifier.size(48.dp).clayMaterial(p, CircleShape, p.elevated, rank = ClayRank.Chip)) {
        Icon(Icons.Rounded.MoreHoriz, label, tint = p.text)
    }
}

/** Keep sky/mint/sand plates in their own pigment, rather than shading every plate with purple. */
@Composable
private fun scenePaintPalette(tint: Color): MgsPalette {
    val p = LocalMgsPalette.current
    return p
}
