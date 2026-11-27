package com.jubersaleem.mobilegamingstreamer

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Fixed ARCSTREAM design tokens, derived from the supplied sky reference, deepened after device feedback. */
object ArcstreamDesign {
    val background = listOf(Color(0xFFE2EDF8), Color(0xFFD2E0EF), Color(0xFFC2D3E6))
    val pill = listOf(Color(0xFFECF3FB), Color(0xFFC8D9EB))
    val card = listOf(Color(0xFFE7F0FA), Color(0xFFC9DAEC))
    val circle = listOf(Color.White, Color(0xFFE5EEF8))
    val switchOff = listOf(Color(0xFFD5E2F0), Color(0xFFE8F0F9))
    val switchOn = listOf(Color(0xFF16A34A), Color(0xFF15803D))
    val brand = listOf(Color(0xFF3B82F6), Color(0xFF1D4ED8))
    val text = Color(0xFF0F253D)
    val muted = Color(0xFF3C536E)
    val navy = Color(0xFF1E3A5F)
    val blue = Color(0xFF2563EB)
    val sky = Color(0xFF0284C7)
    val border = Color.White.copy(alpha = 0.48f)
    val shadow = Color(0xFF667F9E).copy(alpha = 0.60f)
}

/** No palette preference, wallpaper, material selector or legacy composition locals. */
@Composable
fun ArcstreamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = ArcstreamDesign.blue,
            background = ArcstreamDesign.background.first(),
            surface = ArcstreamDesign.card.first(),
            onSurface = ArcstreamDesign.text,
            onBackground = ArcstreamDesign.text
        ),
        content = content
    )
}
