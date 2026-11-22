package com.jubersaleem.mobilegamingstreamer.studio.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayIconButton
import com.jubersaleem.mobilegamingstreamer.ClayStatusPill
import com.jubersaleem.mobilegamingstreamer.ClayTone
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette

/**
 * R3 editor top bar: back to Scenes, scene name, save state, and
 * scene actions. The SAVED pill states the write-through truth —
 * every edit persists immediately; R9 adds unsaved/pending/live
 * distinctions on top of the draft model.
 */
@Composable
fun SceneEditorTopBar(
    sceneName: String,
    isActive: Boolean,
    onBack: () -> Unit,
    onSetActive: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val p = LocalMgsPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ClayIconButton(
            icon = Icons.Rounded.ArrowBack,
            contentDescription = "Back to Scenes",
            onClick = onBack
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = sceneName,
                color = p.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (isActive) "Active scene" else "Editing preview",
                color = p.muted,
                fontSize = 10.sp
            )
        }
        ClayStatusPill(label = "SAVED", tone = ClayTone.Active)
        if (!isActive) {
            ClayIconButton(
                icon = Icons.Rounded.Check,
                contentDescription = "Set as active scene",
                onClick = onSetActive
            )
        }
        ClayIconButton(
            icon = Icons.Rounded.Edit,
            contentDescription = "Rename scene",
            onClick = onRename
        )
        ClayIconButton(
            icon = Icons.Rounded.Delete,
            contentDescription = "Delete scene",
            onClick = onDelete
        )
    }
}
