package com.jubersaleem.mobilegamingstreamer.studio.accounts

import androidx.compose.material3.Text
import androidx.compose.runtime.*
import com.jubersaleem.mobilegamingstreamer.*

/** Account metadata only: tokens and passwords never enter the view state. */
data class ArcstreamAccountUi(val id: String, val name: String, val status: String, val linked: Boolean, val busy: Boolean)

@Composable
fun ArcstreamAccountsPage(accounts: List<ArcstreamAccountUi>, onBack: () -> Unit,
    onSignIn: (String) -> Unit, onDisconnect: (String) -> Unit, extraContent: @Composable () -> Unit = {}) {
    ArcstreamPage("Accounts", onBack) {
        accounts.forEach { account ->
            ArcstreamCard {
                Text(account.name, color = ArcstreamDesign.text)
                Text(account.status, color = ArcstreamDesign.muted)
                ArcstreamAction(if (account.linked) "Disconnect" else "Sign in", enabled = !account.busy, onClick = {
                    if (account.linked) onDisconnect(account.id) else onSignIn(account.id)
                })
            }
        }
        extraContent()
        if (accounts.isEmpty()) Text("No account providers available.", color = ArcstreamDesign.muted)
    }
}

@Composable
fun ArcstreamYouTubeDualSection(snapshot: com.jubersaleem.mobilegamingstreamer.destinations.YouTubeDualVerticalSettings.Snapshot,
    onToggle: (Boolean) -> Unit, onSave: (String, String) -> String?, onClearKey: () -> Unit) {
    var server by androidx.compose.runtime.remember(snapshot.serverUrl) { androidx.compose.runtime.mutableStateOf(snapshot.serverUrl) }
    var key by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    var error by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    ArcstreamCard {
        Text("YouTube dual stream", color = ArcstreamDesign.text)
        Text(com.jubersaleem.mobilegamingstreamer.destinations.YouTubeDualStreamPolicy.STUDIO_SETUP_STEPS.joinToString("\n\n"), color = ArcstreamDesign.muted)
        ArcstreamSwitch(snapshot.enabled, snapshot.keySaved && snapshot.serverUrl.isNotBlank(), "YouTube vertical feed") { onToggle(!snapshot.enabled) }
        ArcstreamField("Backup RTMPS server URL", server, { server = it })
        ArcstreamField(if(snapshot.keySaved) "Second stream key (saved; blank keeps it)" else "Second stream key", key, { key = it }, secret = true)
        error?.let { Text(it, color = ArcstreamDesign.muted) }
        ArcstreamAction("Save vertical feed", onClick = { error = onSave(server, key); if(error == null) key = "" })
        ArcstreamAction("Clear saved key", enabled = snapshot.keySaved, onClick = onClearKey)
    }
}
