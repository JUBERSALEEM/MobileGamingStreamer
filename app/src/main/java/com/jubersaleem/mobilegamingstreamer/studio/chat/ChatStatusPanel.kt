package com.jubersaleem.mobilegamingstreamer.studio.chat

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.jubersaleem.mobilegamingstreamer.*

@Composable
fun ArcstreamChatStatusPanel(providerName: String, status: String, canReconnect: Boolean, onReconnect: () -> Unit) {
    ArcstreamCard {
        Text(providerName, color = ArcstreamDesign.text)
        Text(status, color = ArcstreamDesign.muted)
        ArcstreamAction("Reconnect chat", enabled = canReconnect, onClick = onReconnect)
    }
}
