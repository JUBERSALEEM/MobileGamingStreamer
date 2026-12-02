package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Screenshot-guided capsule header. Navigation/actions stay real host callbacks. */
@Composable
internal fun StudioTopPanel(page: String, status: String, onBack: () -> Unit,
    onToggleMode: () -> Unit, onSettings: () -> Unit, compact: Boolean = false) {
    val p = LocalMgsPalette.current
    var actionsOpen by remember { mutableStateOf(false) }
    val title = when (page) {
        "STREAM" -> "Mobile Gaming Streamer"
        "SCENES" -> "Studio"
        "AUDIO" -> "Audio"
        else -> page.lowercase().replace('_', ' ').replaceFirstChar { it.titlecase() }
    }
    val modeLabel = if (p.isDark) "Switch to light mode" else "Switch to dark mode"
    val modeIcon = if (p.isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.compactSpace),
        verticalAlignment = Alignment.CenterVertically) {
        HeaderAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack, compact)
        Row(Modifier.weight(1f).then(clayRaisedModifier(RoundedCornerShape(50)))
            .padding(horizontal = if (compact) 6.compactSpace else 8.compactSpace, vertical = if (compact) 4.compactSpace else 8.compactSpace),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.compactSpace)) {
            Box(Modifier.size(if (compact) 28.dp else 36.dp).background(p.primary, RoundedCornerShape(12.compactCorner)),
                contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_mgs_clay_mark),
                    contentDescription = "Mobile Gaming Streamer",
                    modifier = Modifier.size(46.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (compact) 2.compactSpace else 3.compactSpace),
                horizontalAlignment = if (compact) Alignment.CenterHorizontally else Alignment.Start) {
                Text(title, color = p.text, fontSize = if (compact) 11.sp else 13.sp, lineHeight = if (compact) 13.sp else 20.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.compactSpace)) {
                    Box(Modifier.size(6.dp).background(p.primary, CircleShape))
                    Text("$status · $MgsVersionName", color = p.muted, fontSize = if (compact) 7.sp else 9.sp, lineHeight = if (compact) 10.sp else 14.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        HeaderAction(modeIcon, modeLabel, onToggleMode, compact)
        Box {
            HeaderAction(Icons.Rounded.MoreHoriz, "More actions", { actionsOpen = true }, compact)
            DropdownMenu(expanded = actionsOpen, onDismissRequest = { actionsOpen = false },
                shape = RoundedCornerShape(28.compactCorner), containerColor = p.surface,
                modifier = Modifier.widthIn(min = 240.dp, max = 320.dp)) {
                Text("ACTIONS", color = p.primary, fontSize = 11.compactSp,
                    fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp,
                    modifier = Modifier.padding(horizontal = 20.compactSpace, vertical = 10.compactSpace))
                DropdownMenuItem(text = {
                    Column {
                        Text("Settings", color = p.text, fontWeight = FontWeight.SemiBold)
                        Text("Appearance, output and app controls", color = p.muted, fontSize = 11.compactSp)
                    }
                }, leadingIcon = { Icon(Icons.Rounded.Settings, null, tint = p.primary) },
                    onClick = { actionsOpen = false; onSettings() })
                DropdownMenuItem(text = { Text(modeLabel, color = p.text) },
                    leadingIcon = { Icon(modeIcon, null, tint = p.primary) },
                    onClick = { actionsOpen = false; onToggleMode() })
            }
        }
    }
}

/** Circular header controls without changing the shape of icon buttons elsewhere. */
@Composable
private fun HeaderAction(icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String, onClick: () -> Unit, compact: Boolean) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    androidx.compose.material3.IconButton(onClick = onClick,
        interactionSource = interaction,
        modifier = Modifier.size(if (compact) 36.dp else 48.dp).then(clayRaisedModifier(CircleShape))) {
        Icon(icon, contentDescription = label, tint = LocalMgsPalette.current.text,
            modifier = Modifier.size(if (compact) 19.dp else 23.dp))
    }
}
