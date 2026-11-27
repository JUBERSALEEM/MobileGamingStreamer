package com.jubersaleem.mobilegamingstreamer.studio.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayButton
import com.jubersaleem.mobilegamingstreamer.ClayButtonStyle
import com.jubersaleem.mobilegamingstreamer.ClayIconButton
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette

/**
 * R3 editor bottom bar: the two obvious actions (LAYERS, ADD
 * SOURCE, THEME) plus the contextual quick actions for the
 * current selection. LAYERS opens the R6 Layer Manager sheet;
 * ADD SOURCE opens the R7 Source Picker sheet; THEME opens the
 * K7 theme picker. Every selection action works through the
 * existing K5 handlers.
 */
@Composable
fun SceneEditorToolbar(
    onOpenLayers: () -> Unit,
    onOpenSources: () -> Unit,
    onOpenThemes: () -> Unit,
    selectedLayerName: String?,
    selectedLocked: Boolean,
    selectedVisible: Boolean,
    onDuplicateSelected: () -> Unit,
    onToggleSelectedLock: () -> Unit,
    onToggleSelectedVisibility: () -> Unit,
    onDeleteSelected: () -> Unit,
    onClearSelection: () -> Unit,
    /** Undo the last committed edit to this scene (phase 2). */
    onUndo: () -> Unit = {},
    /** Re-apply the last undone edit to this scene. */
    onRedo: () -> Unit = {},
    canUndo: Boolean = false,
    canRedo: Boolean = false
) {
    val p = LocalMgsPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Phase 2: edit history — UNDO/REDO as first-row buttons (the
        // engines are pure and unit-tested; the funnel captures the
        // pre-edit state). Honest disabled states when the stacks are
        // empty.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ClayButton(
                label = "UNDO",
                onClick = onUndo,
                enabled = canUndo,
                modifier = Modifier.weight(1f),
                style = ClayButtonStyle.Inset
            )
            ClayButton(
                label = "REDO",
                onClick = onRedo,
                enabled = canRedo,
                modifier = Modifier.weight(1f),
                style = ClayButtonStyle.Inset
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ClayButton(
                label = "LAYERS",
                onClick = onOpenLayers,
                modifier = Modifier.weight(1f),
                style = ClayButtonStyle.Raised
            )
            ClayButton(
                label = "ADD SOURCE",
                onClick = onOpenSources,
                modifier = Modifier.weight(1f),
                style = ClayButtonStyle.Raised
            )
            ClayButton(
                label = "THEME",
                onClick = onOpenThemes,
                modifier = Modifier.weight(1f),
                style = ClayButtonStyle.Raised
            )
        }
        if (selectedLayerName != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = selectedLayerName,
                    color = p.text,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                ClayIconButton(
                    icon = Icons.Rounded.ContentCopy,
                    contentDescription = "Duplicate selected layer",
                    onClick = onDuplicateSelected
                )
                ClayIconButton(
                    icon = if (selectedLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    contentDescription = if (selectedLocked) "Unlock selected layer"
                    else "Lock selected layer",
                    onClick = onToggleSelectedLock
                )
                ClayIconButton(
                    icon = if (selectedVisible) Icons.Rounded.Visibility
                    else Icons.Rounded.VisibilityOff,
                    contentDescription = if (selectedVisible) "Hide selected layer"
                    else "Show selected layer",
                    onClick = onToggleSelectedVisibility
                )
                ClayIconButton(
                    icon = Icons.Rounded.Delete,
                    contentDescription = "Delete selected layer",
                    onClick = onDeleteSelected
                )
                ClayIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Clear selection",
                    onClick = onClearSelection
                )
            }
        }
    }
}
