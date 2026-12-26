package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.sceneengine.CompactUiMetrics

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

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
                    // Surfaced clay action cards, not plain unstructured menu items: each action
                    // is its own raised clay pill with an icon and label on a 48dp touch target.
                    if (actionsOpen) {
                        Popup(
                            onDismissRequest = { actionsOpen = false },
                            properties = PopupProperties(usePlatformDefaultWidth = false)
                        ) {
                            Column(
                                modifier = Modifier
                                    .padding(horizontal = 12.dp)
                                    .then(clayRaisedModifier(RoundedCornerShape(24.dp), ClayDepth.Deep))
                                    .padding(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                ClayMenuAction(icon = Icons.Rounded.Settings, label = "Settings",
                                    p = p, onClick = { actionsOpen = false; onSettings() })
                                ClayMenuAction(icon = if (p.isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                    label = modeLabel, p = p, onClick = { actionsOpen = false; onToggleMode() })
                            }
                        }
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

/**
 * One surfaced clay action card for the three-dot header menu. Each action is its own
 * raised clay pill (48dp touch target) with a tinted icon well and label, so the menu reads
 * as structured sculpted cards rather than plain unstructured menu items.
 */
@Composable
private fun ClayMenuAction(icon: ImageVector, label: String, p: MgsPalette, onClick: () -> Unit) {
    val haptics = rememberStudioHaptics()
    val shape = RoundedCornerShape(20.dp)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val pressFraction by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(durationMillis = CompactUiMetrics.PRESS_MS),
        label = "clayMenuActionPress"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(clayRaisedModifier(shape, ClayDepth.Subtle, MgsSurfaceState(pressed = pressFraction)))
            .clickable(
                interactionSource = source,
                indication = null,
                onClickLabel = label,
                role = Role.Button,
                onClick = { haptics.click(); onClick() }
            )
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clayMaterial(p, CircleShape, p.primarySoft, rank = ClayRank.Control, drop = false),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = p.primaryInk)
        }
        Text(label, color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}
