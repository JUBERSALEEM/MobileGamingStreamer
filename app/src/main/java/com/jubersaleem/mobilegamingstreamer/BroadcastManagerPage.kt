package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

data class ArcstreamBroadcastProfileUi(val id: String, val name: String, val details: String)

@Composable
fun ArcstreamBroadcastManager(profiles: List<ArcstreamBroadcastProfileUi>, onSelect: (String) -> Unit, onCreate: () -> Unit, onBack: () -> Unit) {
    ArcstreamPage("Broadcast Manager", onBack) {
        ArcstreamAction("New profile", onClick = onCreate)
        if (profiles.isEmpty()) Text("No saved broadcast profiles.", color = ArcstreamDesign.muted)
        profiles.forEach { profile ->
            ArcstreamCard {
                Text(profile.details, color = ArcstreamDesign.muted)
                ArcstreamAction(profile.name, onClick = { onSelect(profile.id) })
            }
        }
    }
}
