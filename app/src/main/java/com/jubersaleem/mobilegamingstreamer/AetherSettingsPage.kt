package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*

/** UI-only projection of real destination state. No demo defaults or credentials. */
data class ArcstreamDestinationUi(
    val id: String, val badge: String, val badgeColor: Color,
    val name: String, val status: String, val chip: String,
    val selected: Boolean, val configured: Boolean, val requiresSignIn: Boolean = false
)

/** Implemented by the application bridge, not by local remember-based demo state. */
data class ArcstreamSettingsActions(
    val back: () -> Unit,
    val addDestination: () -> Unit,
    val signInYouTube: () -> Unit,
    val configureDestination: (String) -> Unit,
    val toggleDestination: (String, Boolean) -> Unit,
    val navigate: (String) -> Unit,
    val deleteDestination: (String) -> Unit = {}
)

@Composable
private fun ArcstreamEyebrow(text: String) {
    Text(text, color = ArcstreamDesign.blue, fontSize = 10.5.sp,
        fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
}

/** Normal Settings view, newly written against the user's ARCSTREAM reference. */
@Composable
fun ArcstreamSettingsPage(destinations: List<ArcstreamDestinationUi>, actions: ArcstreamSettingsActions) {
    var menu by remember { mutableStateOf(false) }
    fun activate(item: ArcstreamDestinationUi) {
        when {
            item.requiresSignIn -> actions.signInYouTube()
            !item.configured -> actions.configureDestination(item.id)
            else -> actions.configureDestination(item.id)
        }
    }
    LazyColumn(Modifier.fillMaxSize().background(Brush.verticalGradient(ArcstreamDesign.background)).statusBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ArcstreamIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Go back", actions.back)
                Row(Modifier.weight(1f).arcstreamSurface(50.dp, 6.dp).padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(26.dp).background(Brush.linearGradient(ArcstreamDesign.brand), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(15.dp))
                    }
                    Text("ARCSTREAM", color = ArcstreamDesign.text, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = .2.sp, maxLines = 1)
                }
                ArcstreamIconButton(Icons.Rounded.Add, "Add RTMP destination", actions.addDestination)
                Box {
                    ArcstreamIconButton(Icons.Rounded.MoreVert, "Deck menus", { menu = true })
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        listOf("Stream", "Scenes", "Audio", "Accounts", "Settings").forEach { route ->
                            DropdownMenuItem(text = { Text(route) }, onClick = { menu = false; actions.navigate(route) })
                        }
                    }
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 2.dp, vertical = 4.dp)) {
                ArcstreamEyebrow("BROADCAST ROUTING")
                Spacer(Modifier.height(3.dp))
                Text("Your studio, your rules", fontSize = 25.sp, lineHeight = 29.sp,
                    letterSpacing = (-.5).sp, fontWeight = FontWeight.ExtraBold, color = ArcstreamDesign.text)
                Spacer(Modifier.height(5.dp))
                Text("Configure stream targets, account auth, and encrypted RTMP endpoints.", fontSize = 13.sp, lineHeight = 18.sp, color = ArcstreamDesign.muted)
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Streaming destinations", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = ArcstreamDesign.text)
                Text("${destinations.count { it.selected }} SELECTED", Modifier.arcstreamSurface(50.dp, 4.dp).padding(horizontal = 10.dp, vertical = 5.dp),
                    fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = ArcstreamDesign.muted)
            }
            Text("Tap a destination to configure it. Use its switch to select it for GO LIVE.", fontSize = 11.5.sp, color = ArcstreamDesign.muted)
        }
        items(destinations, key = { it.id }) { item ->
            Row(Modifier.fillMaxWidth().arcstreamSurface(24.dp).clickable { activate(item) }.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(38.dp).arcstreamSurface(50.dp, 3.dp), contentAlignment = Alignment.Center) {
                    Text(item.badge, color = item.badgeColor, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                }
                Column(Modifier.weight(1f)) {
                    Text(item.name, color = ArcstreamDesign.text, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    Text(item.status, color = ArcstreamDesign.muted, fontSize = 11.sp)
                    Text(item.chip, fontSize = 9.5.sp, color = if (item.selected) Color(0xFF15803D) else Color(0xFF854D0E))
                }
                ArcstreamSwitch(item.selected, item.configured && !item.requiresSignIn, item.name) { actions.toggleDestination(item.id, !item.selected) }
            }
            ArcstreamActionGroup {
                ArcstreamAction("Configure ${item.name}", onClick = { if(item.requiresSignIn) actions.signInYouTube() else actions.configureDestination(item.id) })
                if(item.id != com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy.YOUTUBE_ID)
                    ArcstreamAction("Delete ${item.name}", onClick = { actions.deleteDestination(item.id) })
            }
        }
        item {
            Column(Modifier.fillMaxWidth().arcstreamSurface(card = true).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(onClick = actions.addDestination) { Icon(Icons.Rounded.Add, null); Text("Add Destination") }
                Text("Keys stay encrypted locally on this device", fontSize = 11.5.sp, color = ArcstreamDesign.navy)
                HorizontalDivider(color = Color.White.copy(alpha = .75f))
                Text("Selections apply to your next GO LIVE. Custom RTMP streams start directly without YouTube sign-in or quota limits.", fontSize = 11.5.sp, lineHeight = 16.sp, color = ArcstreamDesign.muted)
                Text("Connecting or enabling a platform here only makes it available. Choose which platforms each stream uses on the stream page.", fontSize = 11.5.sp, lineHeight = 16.sp, color = ArcstreamDesign.muted)
            }
        }
        item {
            Column(Modifier.fillMaxWidth().arcstreamSurface(card = true).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ArcstreamEyebrow("APPEARANCE")
                Text("Neumorphism studio", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = ArcstreamDesign.text)
                Text("Every screen, menu and dialog is sculpted from the same sky-blue inset wells and tactile pill states.", fontSize = 12.sp, lineHeight = 17.sp, color = ArcstreamDesign.muted)
                Text("The sky-blue neumorphic palette is the default surface style in the app. No account, no cloud theme and no extra downloads.", fontSize = 11.5.sp, lineHeight = 16.sp, color = ArcstreamDesign.muted)
            }
        }
        item { ArcstreamEyebrow("APP SETTINGS") }
        item { ArcstreamNavRow(Icons.Rounded.WbSunny, ArcstreamDesign.blue, "Appearance", "Light Sky-Blue neumorphic theme.") { actions.navigate("APPEARANCE") } }
        item { ArcstreamNavRow(Icons.Rounded.Person, ArcstreamDesign.sky, "Accounts", "Linked providers and Google sign-in.") { actions.navigate("ACCOUNTS") } }
        item { ArcstreamNavRow(Icons.Rounded.Tune, ArcstreamDesign.blue, "Broadcast Manager", "Stream metadata and saved presets.") { actions.navigate("BROADCAST_MANAGER") } }

        item { ArcstreamNavRow(Icons.Rounded.Tune, ArcstreamDesign.blue, "Advanced Settings", "Bitrate governor, keyframes and encoder options.") { actions.navigate("Advanced") } }
        item { ArcstreamNavRow(Icons.Rounded.ShowChart, Color(0xFF059669), "Stream Diagnostics", "Measured session telemetry. No secrets shown.") { actions.navigate("Diagnostics") } }
        item { ArcstreamEyebrow("LEGAL & PRIVACY") }
        item { ArcstreamNavRow(Icons.Rounded.Info, ArcstreamDesign.sky, "About ARCSTREAM", "The relay engine, build info and studio architecture.") { actions.navigate("About") } }
        item { ArcstreamNavRow(Icons.Rounded.Lock, Color(0xFFE11D48), "Privacy Policy", "What the app captures, stores and shares.") { actions.navigate("Privacy") } }
        item { ArcstreamNavRow(Icons.Rounded.CheckCircle, Color(0xFFF59E0B), "Terms & Conditions", "The rules that apply when you broadcast.") { actions.navigate("Terms") } }
        item { Text("Preferences are saved on this device. No account is required.", Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 18.dp), textAlign = TextAlign.Center, color = ArcstreamDesign.muted, fontSize = 11.sp) }
    }
}
