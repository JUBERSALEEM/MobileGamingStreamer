package com.jubersaleem.mobilegamingstreamer

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

@Composable
fun ArcstreamAboutPage(version: String, onBack: () -> Unit, onTerms: () -> Unit = {}, onPrivacy: () -> Unit = {}) {
    ArcstreamPage("About ARCSTREAM", onBack) {
        ArcstreamCard {
            Text("ARCSTREAM", color = ArcstreamDesign.text)
            Text("Multi-Relay Deck • $version", color = ArcstreamDesign.muted)
            Text("A mobile-first RTMP streaming studio for sharing gameplay with your community.", color = ArcstreamDesign.muted)
            Text("Developed by Juber Saleem", color = ArcstreamDesign.text)
            Text("Independent Android app developer · BGMI / PUBG Mobile streamer", color = ArcstreamDesign.muted)
            Text("Simple controls, clear capture consent and transparent status. Compatibility depends on Android, the device, game and streaming platform.", color = ArcstreamDesign.muted)
            Text("ARCSTREAM is an independent product, not affiliated with Krafton, Tencent, BGMI, PUBG MOBILE or Google. Third-party marks belong to their owners.", color = ArcstreamDesign.muted)
            Text("Developer project: github.com/JUBERSALEEM/MobileGamingStreamer", color = ArcstreamDesign.muted)
            ArcstreamAction("Privacy Policy", onClick = onPrivacy)
            ArcstreamAction("Terms & Conditions", onClick = onTerms)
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
