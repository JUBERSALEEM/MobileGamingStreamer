package com.jubersaleem.mobilegamingstreamer.studio.components

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayDialog
import com.jubersaleem.mobilegamingstreamer.ClayTextField
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette

/**
 * R2 scene-rename dialog. Replaces the old inline rename field:
 * the name is edited in isolation and committed once (blank names
 * keep the confirm disabled, like the stream-key dialog).
 */
@Composable
fun RenameDialog(
    title: String,
    currentName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val p = LocalMgsPalette.current
    var draft by remember(currentName) { mutableStateOf(currentName) }
    ClayDialog(
        title = title,
        onDismiss = onDismiss,
        confirmLabel = "RENAME",
        confirmEnabled = draft.isNotBlank(),
        onConfirm = { onConfirm(draft.trim()) }
    ) {
        Text(
            text = "Choose a clear scene name. Renaming does not change the current broadcast.",
            color = p.muted,
            fontSize = 12.compactSp
        )
        ClayTextField(
            value = draft,
            onValueChange = { draft = it.take(80) },
            label = "Scene name"
        )
    }
}
