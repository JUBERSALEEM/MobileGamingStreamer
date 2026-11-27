package com.jubersaleem.mobilegamingstreamer.studio.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.*

@Composable
fun SceneErrorBanner(sceneError: String?, onDismiss: () -> Unit) {
    if (sceneError.isNullOrBlank()) return
    ArcstreamCard {
        Text(sceneError, color = ArcstreamDesign.navy, fontSize = 12.sp)
        ArcstreamAction("Dismiss", onClick = onDismiss)
    }
}
