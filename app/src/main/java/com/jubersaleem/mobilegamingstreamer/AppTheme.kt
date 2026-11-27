package com.jubersaleem.mobilegamingstreamer

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Fixed ARCSTREAM design tokens, transcribed from the supplied Compose reference. */
object ArcstreamDesign {
    val background = listOf(Color(0xFFF2F8FE), Color(0xFFE6EFF9), Color(0xFFDCE8F6))
    val pill = listOf(Color(0xFFF8FBFF), Color(0xFFE7F0FA))
    val card = listOf(Color(0xFFF5F9FE), Color(0xFFE4EEF9))
    val circle = listOf(Color.White, Color(0xFFE5EEF8))
    val switchOff = listOf(Color(0xFFD5E2F0), Color(0xFFE8F0F9))
    val switchOn = listOf(Color(0xFF16A34A), Color(0xFF15803D))
    val brand = listOf(Color(0xFF3B82F6), Color(0xFF1D4ED8))
    val text = Color(0xFF0F253D)
    val muted = Color(0xFF5C738D)
    val navy = Color(0xFF1E3A5F)
    val blue = Color(0xFF2563EB)
    val sky = Color(0xFF0284C7)
    val border = Color.White.copy(alpha = 0.88f)
    val shadow = Color(0xFF9AB2CE).copy(alpha = 0.36f)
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
