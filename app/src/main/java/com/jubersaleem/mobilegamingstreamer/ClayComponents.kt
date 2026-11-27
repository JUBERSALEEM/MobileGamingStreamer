package com.jubersaleem.mobilegamingstreamer

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

/** Shared HW-native surface; content is never covered by a custom blur pass. */
fun Modifier.arcstreamSurface(radius: Dp = 22.dp, elevation: Dp = 7.dp, card: Boolean = false): Modifier {
    val shape = RoundedCornerShape(radius)
    return shadow(elevation, shape, ambientColor = ArcstreamDesign.shadow, spotColor = ArcstreamDesign.shadow)
        .clip(shape)
        .background(Brush.linearGradient(if (card) ArcstreamDesign.card else ArcstreamDesign.pill))
        .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = .8f), Color(0xFF8CA5C2).copy(alpha = .55f))), shape)
}

@Composable
fun ArcstreamIconButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(36.dp).arcstreamSurface(50.dp, 5.dp)
        .clickable(onClickLabel = label, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = ArcstreamDesign.blue, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun ArcstreamSwitch(checked: Boolean, enabled: Boolean, label: String, onClick: () -> Unit) {
    val travel by animateFloatAsState(if (checked) 20f else 0f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow), label = "switch")
    Box(Modifier.width(46.dp).height(26.dp).clip(CircleShape)
        .background(Brush.horizontalGradient(if (checked) ArcstreamDesign.switchOn else ArcstreamDesign.switchOff))
        .border(1.dp, Color.White.copy(alpha = .75f), CircleShape)
        .clickable(enabled = enabled, onClick = onClick)
        .semantics { contentDescription = label; toggleableState = if (checked) ToggleableState.On else ToggleableState.Off }
        .padding(2.5.dp), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.offset(x = travel.dp).size(20.dp).shadow(3.dp, CircleShape).background(Color.White, CircleShape))
    }
}

@Composable
fun ArcstreamNavRow(icon: ImageVector, tint: Color, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().arcstreamSurface().clickable(onClick = onClick)
        .padding(horizontal = 13.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(36.dp).arcstreamSurface(12.dp, 3.dp), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = ArcstreamDesign.text, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = ArcstreamDesign.muted, fontSize = 11.5.sp)
        }
        Text("›", color = ArcstreamDesign.muted, fontSize = 22.sp)
    }
}
