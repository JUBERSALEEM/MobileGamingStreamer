package com.jubersaleem.mobilegamingstreamer

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

@Composable
fun ArcstreamAboutPage(version: String, onBack: () -> Unit) {
    ArcstreamPage("About ARCSTREAM", onBack) {
        ArcstreamCard {
            Text("ARCSTREAM", color = ArcstreamDesign.text)
            Text("Multi-Relay Deck • $version", color = ArcstreamDesign.muted)
            Text("Broadcast routing, scene composition and creator tools.", color = ArcstreamDesign.muted)
        }
    }
}

/** Legal copy is supplied from the real policy source, not replaced with demo claims. */
@Composable
fun ArcstreamLegalPage(title: String, paragraphs: List<String>, onBack: () -> Unit) {
    ArcstreamPage(title, onBack) {
        ArcstreamCard { paragraphs.forEach { Text(it, color = ArcstreamDesign.text) } }
    }
}
