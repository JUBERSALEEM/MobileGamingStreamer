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
import androidx.compose.material.icons.rounded.Publish
import androidx.compose.material.icons.rounded.Redo
import androidx.compose.material.icons.rounded.Undo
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
import com.jubersaleem.mobilegamingstreamer.scene.LiveApplyStatus
import com.jubersaleem.mobilegamingstreamer.scene.SceneLiveApply

/**
 * R3 editor top bar: back to Scenes, scene name, save state, and
 * scene actions. The SAVED pill states the write-through truth —
 * every edit persists immediately. K8 adds the delivery truth
 * next to it: while the active scene is live, a LIVE / STAGED /
 * INVALID pill shows whether the stream matches the staged
 * edits, and the push action arms only for staged edits (an
 * invalid stage keeps the last-good stream — no push offered).
 */
@Composable
fun SceneEditorTopBar(
    sceneName: String,
    isActive: Boolean,
    liveApplyStatus: LiveApplyStatus = LiveApplyStatus.NOT_LIVE,
    pushLiveInFlight: Boolean = false,
    onBack: () -> Unit,
    onSetActive: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onPushLive: () -> Unit = {},
    /** Undo the last committed edit to this scene (phase 2). */
    onUndo: () -> Unit = {},
    /** Re-apply the last undone edit to this scene. */
    onRedo: () -> Unit = {},
    canUndo: Boolean = false,
    canRedo: Boolean = false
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
        val liveLabel = SceneLiveApply.pillLabel(liveApplyStatus)
        if (liveLabel != null) {
            ClayStatusPill(
                label = liveLabel,
                tone = when (liveApplyStatus) {
                    LiveApplyStatus.IN_SYNC -> ClayTone.Live
                    LiveApplyStatus.APPLIED -> ClayTone.Live
                    LiveApplyStatus.STAGED -> ClayTone.Warning
                    LiveApplyStatus.STAGED_INVALID -> ClayTone.Alert
                    LiveApplyStatus.FAILED -> ClayTone.Alert
                    LiveApplyStatus.NOT_LIVE -> ClayTone.Idle
                }
            )
        }
        if (SceneLiveApply.canPush(liveApplyStatus, pushLiveInFlight)) {
            ClayIconButton(
                icon = Icons.Rounded.Publish,
                contentDescription = "Push staged edits live",
                onClick = onPushLive
            )
        }
        if (!isActive) {
            ClayIconButton(
                icon = Icons.Rounded.Check,
                contentDescription = "Set as active scene",
                onClick = onSetActive
            )
        }
        // Phase 2: undo/redo — the edit-history safety net professional
        // editors provide. Disabled-looking state stays honest: the
        // buttons no-op when the stacks are empty.
        ClayIconButton(
            icon = Icons.Rounded.Undo,
            contentDescription = "Undo last scene edit",
            onClick = onUndo,
            enabled = canUndo
        )
        ClayIconButton(
            icon = Icons.Rounded.Redo,
            contentDescription = "Redo last scene edit",
            onClick = onRedo,
            enabled = canRedo
        )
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
