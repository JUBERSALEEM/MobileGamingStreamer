package com.jubersaleem.mobilegamingstreamer.studio.themes

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayButton
import com.jubersaleem.mobilegamingstreamer.ClayButtonStyle
import com.jubersaleem.mobilegamingstreamer.ClayIconButton
import com.jubersaleem.mobilegamingstreamer.ClayTextField
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.clayInsetModifier
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneTheme

/**
 * K7 theme picker: applies a captured layer-style bundle to the
 * whole scene (shared chrome everywhere, text color on the kinds
 * that show it). Themes are created by CAPTURE — style a layer,
 * then SAVE STYLE AS THEME in its inspector — so every theme
 * matches a look the user already built. Application copies
 * values, so themes are never referenced and delete cleanly.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemePickerSheet(
    themes: List<StreamSceneTheme>,
    onApplyTheme: (String) -> Unit,
    onRenameTheme: (String, String) -> Unit,
    onDeleteTheme: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalMgsPalette.current
    var expandedThemes by remember { mutableStateOf(setOf<String>()) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("theme_picker"),
        containerColor = p.surface
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.compactSpace).padding(bottom = 24.compactSpace),
            verticalArrangement = Arrangement.spacedBy(10.compactSpace)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "SCENE THEMES — CAPTURED LAYER STYLES",
                    color = p.muted,
                    fontSize = 9.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.1.sp,
                    modifier = Modifier.weight(1f)
                )
                ClayIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Close theme picker",
                    onClick = onDismiss
                )
            }
            Text(
                text = "Applying styles every layer of this scene; identity, geometry, and sources are untouched.",
                color = p.muted,
                fontSize = 11.compactSp,
                lineHeight = 16.compactLineSp
            )
            if (themes.isEmpty()) {
                Text(
                    text = "No themes yet. Style a layer, then SAVE STYLE AS THEME in its inspector.",
                    color = p.muted,
                    fontSize = 11.compactSp
                )
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.compactSpace)) {
                items(themes, key = { it.id }) { theme ->
                    ThemeRow(
                        theme = theme,
                        expanded = expandedThemes.contains(theme.id),
                        onToggleExpand = {
                            expandedThemes = if (expandedThemes.contains(theme.id)) {
                                expandedThemes - theme.id
                            } else {
                                expandedThemes + theme.id
                            }
                        },
                        onApplyTheme = onApplyTheme,
                        onRenameTheme = onRenameTheme,
                        onDeleteTheme = onDeleteTheme
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeRow(
    theme: StreamSceneTheme,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onApplyTheme: (String) -> Unit,
    onRenameTheme: (String, String) -> Unit,
    onDeleteTheme: (String) -> Unit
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
            ThemeDots(theme = theme)
            Text(
                text = theme.name,
                color = p.text,
                fontSize = 13.compactSp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            ClayIconButton(
                icon = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse theme" else "Expand theme",
                onClick = onToggleExpand
            )
            ClayIconButton(
                icon = Icons.Rounded.Delete,
                contentDescription = "Delete " + theme.name,
                onClick = { onDeleteTheme(theme.id) }
            )
        }
        if (expanded) {
            ClayTextField(
                value = theme.name,
                onValueChange = { onRenameTheme(theme.id, it) },
                label = "Theme name"
            )
        }
        ClayButton(
            label = "APPLY TO THIS SCENE",
            onClick = { onApplyTheme(theme.id) },
            modifier = Modifier.fillMaxWidth(),
            style = ClayButtonStyle.Raised,
            icon = Icons.Rounded.Check
        )
    }
}

/** Four color dots previewing the theme (text, background, border, shadow). */
@Composable
private fun ThemeDots(theme: StreamSceneTheme) {
    val p = LocalMgsPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(4.compactSpace)) {
        listOf(
            theme.textColor,
            theme.backgroundColor,
            theme.borderColor,
            theme.shadowColor
        ).forEach { color ->
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .then(
                        if (color == null) Modifier.background(p.warning.copy(alpha = 0.14f))
                        else Modifier.background(Color(color))
                    )
                    .border(1.dp, p.clayEdge.copy(alpha = 0.6f), CircleShape)
            )
        }
    }
}
