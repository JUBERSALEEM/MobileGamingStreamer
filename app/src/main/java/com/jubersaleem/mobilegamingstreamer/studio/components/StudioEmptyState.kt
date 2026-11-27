package com.jubersaleem.mobilegamingstreamer.studio.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.*

@Composable
fun StudioEmptyState(title: String, subtitle: String, actionLabel: String, onAction: () -> Unit) {
    ArcstreamCard {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = ArcstreamDesign.text)
        Text(subtitle, fontSize = 12.sp, lineHeight = 17.sp, color = ArcstreamDesign.muted)
        ArcstreamAction(actionLabel, onClick = onAction)
    }
}
