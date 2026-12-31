package com.jubersaleem.mobilegamingstreamer.studio.home

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayButton
import com.jubersaleem.mobilegamingstreamer.ClayButtonRow
import com.jubersaleem.mobilegamingstreamer.ClayButtonStyle
import com.jubersaleem.mobilegamingstreamer.ClayIconButton
import com.jubersaleem.mobilegamingstreamer.ClayPigment
import com.jubersaleem.mobilegamingstreamer.ClaySectionLabel
import com.jubersaleem.mobilegamingstreamer.ClaySurface
import com.jubersaleem.mobilegamingstreamer.ClayTextField
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.scene.ALL_SCENES_COLLECTION_ID
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneCollection
@Composable
fun CollectionSelector(
    scenes: List<StreamScene>,
    sceneCollections: List<StreamSceneCollection>,
    activeCollectionId: String,
    onSelectCollection: (String) -> Unit,
    onCreateCollection: () -> Unit,
    onDeleteCollection: (String) -> Unit,
    onRenameCollection: (String, String) -> Unit
) {
    val p = LocalMgsPalette.current
    ClaySurface(shape = RoundedCornerShape(30.compactCorner), pigment = ClayPigment.forCard(0)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.compactSpace),
            verticalArrangement = Arrangement.spacedBy(10.compactSpace)
        ) {
            ClaySectionLabel("Collections")
            Text(
                text = "Collections are saved views over your scenes — switching never changes the live scene.",
                color = p.muted,
                fontSize = 11.compactSp,
                lineHeight = 16.compactLineSp
            )
            CollectionRow(
                name = "All Scenes",
                count = scenes.size,
                selected = activeCollectionId == ALL_SCENES_COLLECTION_ID,
                onSelect = { onSelectCollection(ALL_SCENES_COLLECTION_ID) },
                onDelete = null
            )
            sceneCollections.forEach { collection ->
                val count = collection.sceneIds.count { id -> scenes.any { it.id == id } }
                CollectionRow(
                    name = collection.name,
                    count = count,
                    selected = collection.id == activeCollectionId,
                    onSelect = { onSelectCollection(collection.id) },
                    onDelete = { onDeleteCollection(collection.id) }
                )
                if (collection.id == activeCollectionId) {
                    ClayTextField(
                        value = collection.name,
                        onValueChange = { onRenameCollection(collection.id, it) },
                        label = "Collection name"
                    )
                }
            }
            ClayButton(
                label = "NEW COLLECTION",
                onClick = onCreateCollection,
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Rounded.Add
            )
        }
    }
}

@Composable
private fun CollectionRow(
    name: String,
    count: Int,
    selected: Boolean,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)?
) {
    ClayButtonRow {
        ClayButton(
            label = (if (selected) "✓ " else "") + name + " (" + count + ")",
            onClick = onSelect,
            modifier = Modifier.weight(1f),
            style = if (selected) ClayButtonStyle.Filled else ClayButtonStyle.Raised
        )
        if (onDelete != null) {
            ClayIconButton(
                icon = Icons.Rounded.Delete,
                contentDescription = "Delete " + name,
                onClick = onDelete
            )
        }
    }
}

@Composable
fun CollectionMemberPicker(
    scenes: List<StreamScene>,
    sceneCollections: List<StreamSceneCollection>,
    activeCollectionId: String,
    onAddScene: (String) -> Unit
) {
    val collection = sceneCollections.firstOrNull { it.id == activeCollectionId } ?: return
    val candidates = scenes.filterNot { collection.sceneIds.contains(it.id) }
    if (candidates.isEmpty()) return
    val p = LocalMgsPalette.current
    ClaySurface(shape = RoundedCornerShape(30.compactCorner), pigment = ClayPigment.forCard(1)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.compactSpace),
            verticalArrangement = Arrangement.spacedBy(10.compactSpace)
        ) {
            ClaySectionLabel("Add to " + collection.name)
            Text(
                text = "Scenes stay in All Scenes too — collections only reference them.",
                color = p.muted,
                fontSize = 11.compactSp,
                lineHeight = 16.compactLineSp
            )
            candidates.forEach { scene ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.compactSpace)
                ) {
                    Text(
                        text = scene.name,
                        color = p.text,
                        fontSize = 14.compactSp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    ClayButton(
                        label = "ADD",
                        onClick = { onAddScene(scene.id) },
                        icon = Icons.Rounded.Add
                    )
                }
            }
        }
    }
}

