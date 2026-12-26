package com.jubersaleem.mobilegamingstreamer.studio.home

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayButton
import com.jubersaleem.mobilegamingstreamer.ClayButtonRow
import com.jubersaleem.mobilegamingstreamer.ClayButtonStyle
import com.jubersaleem.mobilegamingstreamer.ClayIconButton
import com.jubersaleem.mobilegamingstreamer.ClayPigment
import com.jubersaleem.mobilegamingstreamer.ClayStatusPill
import com.jubersaleem.mobilegamingstreamer.ClaySurface
import com.jubersaleem.mobilegamingstreamer.ClaySubtone
import com.jubersaleem.mobilegamingstreamer.ClayTone
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.scene.SceneDesignOrientation
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene

/**
 * R2 home scene card: schematic preview, name, layer counts,
 * orientation, ACTIVE pill, and one explicit overflow row. Tapping
 * the card or OPEN enters the editor; no geometry or source
 * configuration lives here.
 */
@Composable
fun SceneHomeCard(
    scene: StreamScene,
    isActive: Boolean,
    onOpen: () -> Unit,
    onSetActive: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onRemoveFromCollection: (() -> Unit)?
) {
    val p = LocalMgsPalette.current
    val visibleCount = scene.layers.count { it.enabled }
    ClaySurface(shape = RoundedCornerShape(30.compactCorner),
        subtone = if (isActive) ClaySubtone.PERIWINKLE else ClaySubtone.BLUSH, pigment = ClayPigment.forCard(0)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen)
                .testTag("scene_card_" + scene.id)
                .padding(16.compactSpace),
            verticalArrangement = Arrangement.spacedBy(10.compactSpace)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.compactSpace)
            ) {
                MiniScenePreview(scene = scene, modifier = Modifier.width(84.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.compactSpace)
                ) {
                    Text(
                        text = scene.name,
                        color = p.text,
                        fontSize = 16.compactSp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${scene.layers.size} layers • $visibleCount visible • " +
                            if (scene.orientation == SceneDesignOrientation.PORTRAIT) "9:16 Portrait"
                            else "16:9 Landscape",
                        color = p.muted,
                        fontSize = 11.compactSp
                    )
                }
                if (isActive) {
                    ClayStatusPill(label = "ACTIVE", tone = ClayTone.Live)
                }
            }
            ClayButtonRow {
                ClayButton(
                    label = "OPEN",
                    onClick = onOpen,
                    modifier = Modifier.weight(1f),
                    style = ClayButtonStyle.Filled
                )
                ClayIconButton(
                    icon = Icons.Rounded.Check,
                    contentDescription = "Set as active scene",
                    onClick = onSetActive
                )
                ClayIconButton(
                    icon = Icons.Rounded.Edit,
                    contentDescription = "Rename scene",
                    onClick = onRename
                )
                ClayIconButton(
                    icon = Icons.Rounded.ContentCopy,
                    contentDescription = "Duplicate scene",
                    onClick = onDuplicate
                )
                ClayIconButton(
                    icon = Icons.Rounded.Delete,
                    contentDescription = "Delete scene",
                    onClick = onDelete
                )
                if (onRemoveFromCollection != null) {
                    ClayIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Remove from collection",
                        onClick = onRemoveFromCollection
                    )
                }
            }
        }
    }
}
