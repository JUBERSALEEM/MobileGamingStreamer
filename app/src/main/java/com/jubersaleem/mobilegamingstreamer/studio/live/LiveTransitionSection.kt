package com.jubersaleem.mobilegamingstreamer.studio.live

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

@Composable
fun ArcstreamLiveTransitionSection(status: String, canPush: Boolean, busy: Boolean, onPush: () -> Unit) {
    ArcstreamCard {
        Text("Live scene", color = ArcstreamDesign.text)
        Text(status, color = ArcstreamDesign.muted)
        ArcstreamAction(if (busy) "Applying…" else "Push scene live", enabled = canPush && !busy, onClick = onPush)
    }
}
