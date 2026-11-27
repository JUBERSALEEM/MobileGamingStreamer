package com.jubersaleem.mobilegamingstreamer.product

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

@Composable
fun ArcstreamOrientationLanes(landscape: Boolean, portrait: Boolean, canEdit: Boolean, onLandscape: (Boolean) -> Unit, onPortrait: (Boolean) -> Unit) {
    ArcstreamCard {
        Text("Output orientation", color = ArcstreamDesign.text)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Landscape", color = ArcstreamDesign.muted)
            ArcstreamSwitch(landscape, canEdit, "Landscape output") { onLandscape(!landscape) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Portrait", color = ArcstreamDesign.muted)
            ArcstreamSwitch(portrait, canEdit, "Portrait output") { onPortrait(!portrait) }
        }
    }
}
