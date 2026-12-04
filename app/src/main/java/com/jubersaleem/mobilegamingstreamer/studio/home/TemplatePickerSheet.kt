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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayButton
import com.jubersaleem.mobilegamingstreamer.ClayButtonStyle
import com.jubersaleem.mobilegamingstreamer.ClayIconButton
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.clayInsetModifier
import com.jubersaleem.mobilegamingstreamer.scene.SceneTemplates

/**
 * K7 template picker: every template instantiates a REAL-model
 * scene (ordinary layers, fresh ids, normalized z) — editable
 * and duplicable through the normal paths from the first frame.
 * Blank lives here too, so home has a single create path.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplatePickerSheet(
    onPickBlank: () -> Unit,
    onPickTemplate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalMgsPalette.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("template_picker"),
        containerColor = p.surface
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.compactSpace).padding(bottom = 24.compactSpace),
            verticalArrangement = Arrangement.spacedBy(10.compactSpace)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "NEW SCENE — START FRESH OR FROM A TEMPLATE",
                    color = p.muted,
                    fontSize = 9.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.1.sp,
                    modifier = Modifier.weight(1f)
                )
                ClayIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Close template picker",
                    onClick = onDismiss
                )
            }
            Text(
                text = "Templates build real scenes — every layer is editable, duplicable, and persisted like any other.",
                color = p.muted,
                fontSize = 11.compactSp,
                lineHeight = 16.compactLineSp
            )
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.compactSpace)) {
                item {
                    TemplateRow(
                        name = "Blank scene",
                        description = "Start with a single text layer.",
                        actionLabel = "CREATE",
                        onPick = onPickBlank
                    )
                }
                items(SceneTemplates.ALL, key = { it.id }) { template ->
                    TemplateRow(
                        name = template.name,
                        description = template.description,
                        actionLabel = "USE",
                        onPick = { onPickTemplate(template.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TemplateRow(
    name: String,
    description: String,
    actionLabel: String,
    onPick: () -> Unit
) {
    val p = LocalMgsPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.compactCorner))
            .then(clayInsetModifier(RoundedCornerShape(22.compactCorner), rim = false))
            .padding(12.compactSpace),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.compactSpace)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                color = p.text,
                fontSize = 13.compactSp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = description,
                color = p.muted,
                fontSize = 11.compactSp
            )
        }
        ClayButton(
            label = actionLabel,
            onClick = onPick,
            style = ClayButtonStyle.Raised,
            icon = Icons.Rounded.Add
        )
    }
}
