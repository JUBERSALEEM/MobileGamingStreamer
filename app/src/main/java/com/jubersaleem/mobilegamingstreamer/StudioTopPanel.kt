package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Reference hierarchy: one brand/back capsule and one three-finish selector.
 * Overflow preserves settings and light/dark actions without a competing icon row.
 * Narrow/large-text windows wrap the selector instead of shrinking labels or targets.
 */
@Composable
internal fun StudioTopPanel(page: String, status: String, onBack: () -> Unit,
    onToggleMode: () -> Unit, onSettings: () -> Unit, compact: Boolean = false,
    onMaterial: ((MgsMaterial) -> Unit)? = null) {
    val haptics = rememberStudioHaptics()
    val p = LocalMgsPalette.current
    var actionsOpen by remember { mutableStateOf(false) }
    val modeLabel = if (p.isDark) "Switch to light mode" else "Switch to dark mode"
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < 360.dp || fontScale >= 1.3f
        val brand: @Composable (Modifier) -> Unit = { modifier ->
            Row(modifier.then(clayRaisedModifier(RoundedCornerShape(50))),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { haptics.click(); onBack() }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = p.text, modifier = Modifier.size(22.dp))
                }
                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    Text("MGS Studio", color = p.text, fontSize = 13.sp, lineHeight = 18.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("$status · $MgsVersionName", color = p.muted, fontSize = 11.sp, lineHeight = 15.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box {
                    IconButton(onClick = { haptics.click(); actionsOpen = true }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.MoreHoriz, "App actions", tint = p.primaryInk, modifier = Modifier.size(20.dp))
                    }
                    DropdownMenu(actionsOpen, { actionsOpen = false },
                        shape = RoundedCornerShape(20.dp), containerColor = p.surface) {
                        DropdownMenuItem(text = { Text("Settings", color = p.text) },
                            onClick = { actionsOpen = false; onSettings() })
                        DropdownMenuItem(text = { Text(modeLabel, color = p.text) },
                            onClick = { actionsOpen = false; onToggleMode() })
                    }
                }
            }
        }
        if (stacked) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            brand(Modifier.fillMaxWidth())
            if (onMaterial != null) StudioMaterialSelector(onMaterial, Modifier.fillMaxWidth())
        } else Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            brand(Modifier.weight(1f))
            if (onMaterial != null) StudioMaterialSelector(onMaterial, Modifier.width(150.dp))
        }
    }
}

/** Persisted host callback is the only state owner; no second preference store. */
@Composable
private fun StudioMaterialSelector(onMaterial: (MgsMaterial) -> Unit, modifier: Modifier = Modifier) {
    val haptics = rememberStudioHaptics()
    val p = LocalMgsPalette.current
    val shape = RoundedCornerShape(50)
    // The reference track is 34dp high, inside a separate 48dp touch row.
    // Compact appearance must not shrink the selectable/touch bounds.
    Box(modifier.heightIn(min = 48.dp)) {
        Box(Modifier.fillMaxWidth().height(34.dp).align(Alignment.Center)
            .then(clayInsetModifier(shape)))
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectableGroup().padding(horizontal = 3.dp)) {
            listOf("Glass" to MgsMaterial.GLASS, "Clay" to MgsMaterial.CLAY,
                "Neu" to MgsMaterial.NEUMORPHISM).forEach { (label, material) ->
                val selected = p.material == material
                Box(Modifier.weight(1f).heightIn(min = 48.dp)
                    .selectable(selected = selected, role = Role.Tab,
                        onClick = { if (!selected) { haptics.selection(); onMaterial(material) } }), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 30.dp)
                        .then(if (selected) Modifier.clayMaterial(p, shape, p.primary,
                            rank = ClayRank.Control, state = MgsSurfaceState(selected = true)) else Modifier)
                        .clip(shape).padding(horizontal = 2.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center) {
                        Text(label, color = if (selected) p.onPrimary else p.text,
                            fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
