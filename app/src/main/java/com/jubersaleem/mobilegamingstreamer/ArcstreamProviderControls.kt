package com.jubersaleem.mobilegamingstreamer

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.jubersaleem.mobilegamingstreamer.chat.*
import kotlinx.coroutines.delay

/** Poll only public connection/auth status. Never place tokens in Compose state. */
@Composable
fun ArcstreamProviderControls(manager: ChatSessionManager, onYouTubeSignIn: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { PrefsChatManagerPrefs(context) }
    var client by remember { mutableStateOf(prefs.clientId(ChatProviderId.TWITCH)) }
    var tick by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(manager) { while(true) { delay(1000); tick++ } }
    // tick drives fresh reads; auth tokens are deliberately not retained or printed.
    @Suppress("UNUSED_VARIABLE") val refresh = tick
    ChatProviderId.entries.forEach { id ->
        val linked = manager.authState(id) is ChatDeviceAuth.State.Authorized
        val code = manager.linkCode(id)
        val connection = ChatBus.current.providers[id]
        ArcstreamCard {
            Text(id.name, color = ArcstreamDesign.text)
            Text(connection?.state?.name ?: "DISCONNECTED", color = ArcstreamDesign.text)
            connection?.reason?.let { Text(it, color = ArcstreamDesign.muted) }
            Text("Chat enabled", color = ArcstreamDesign.text)
            ArcstreamSwitch(manager.isEnabled(id), true, "${id.name} chat enabled") { manager.setEnabled(id, !manager.isEnabled(id)); tick++ }
            if(id == ChatProviderId.TWITCH) {
                ArcstreamField("Twitch application client ID (not a password)", client, { client = it; prefs.setClientId(id, it) })
                Text("Use a Twitch developer application client ID to request a device authorization code. Authorize only on Twitch's website.", color = ArcstreamDesign.muted)
            }
            ArcstreamAction(if(linked) "Reconnect ${id.name}" else "Sign in ${id.name}", enabled = id != ChatProviderId.TWITCH || client.isNotBlank(), onClick = {
                error = null
                if(id == ChatProviderId.YOUTUBE) onYouTubeSignIn() else { manager.setEnabled(id, true); manager.beginLink(id) }
            })
            if(code != null) {
                Text("Authorization code: ${code.userCode}\nOpen: ${code.verificationUri}", color = ArcstreamDesign.text)
                ArcstreamAction("Open Twitch authorization", onClick = {
                    try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(code.verificationUri))) }
                    catch (_: Exception) { error = "No browser available. Open the address above on another device." }
                })
            }
            ArcstreamAction("Disconnect ${id.name}", onClick = { manager.unlink(id); manager.setEnabled(id, false); tick++ })
        }
    }
    error?.let { Text(it, color = ArcstreamDesign.text) }
}
