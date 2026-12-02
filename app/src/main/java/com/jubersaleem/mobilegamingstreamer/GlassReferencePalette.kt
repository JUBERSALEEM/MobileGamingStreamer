package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color

/** Reference-inspired Glass colour roles. Only the default Glass family uses
 * these; saved alternative colour families and the user's display mode survive.
 * No palette from Clay/Neu is changed by this finish.
 */
internal fun glassReferencePalette(base: MgsPalette): MgsPalette = if (base.isDark) base.copy(
    background = Color(0xFF17132D), backgroundDeep = Color(0xFF21163C),
    surface = Color(0xFF292344), surfaceDeep = Color(0xFF201A38),
    elevated = Color(0xFF393052), inset = Color(0xFF251D40),
    text = Color(0xFFF7F3FF), muted = Color(0xFFD8D0EE),
    highlight = Color(0xFFF4E9FF), edge = Color(0xFFA895CD),
    primary = Color(0xFFB8A0FF), primaryDeep = Color(0xFF7050BA),
    primaryInk = Color(0xFFD5C5FF), onPrimary = Color(0xFF21143C)
) else base.copy(
    background = Color(0xFFE9DFFD), backgroundDeep = Color(0xFFC4C5FA),
    surface = Color(0xFFE8DDFB), surfaceDeep = Color(0xFFCDBAF5),
    elevated = Color(0xFFFAF4FF), inset = Color(0xFFEEE7FC),
    text = Color(0xFF201238), muted = Color(0xFF48355E),
    highlight = Color.White, edge = Color(0xFFAE91DA),
    primary = Color(0xFF7534DC), primaryDeep = Color(0xFF4C2199),
    primaryInk = Color(0xFF53258E), primarySoft = Color(0xFFE6D8FA),
    onPrimary = Color.White
)
