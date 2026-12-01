package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color

/** The reference's violet/indigo light studio, with a matching dark-mode finish.
 * Saved alternate colour themes remain untouched. Semantic status colours retain
 * their meanings; primary is an action colour, never false LIVE evidence.
 */
internal fun renewedStudioPalette(base: MgsPalette): MgsPalette = if (base.isDark) base.copy(
    background = Color(0xFF191426), backgroundDeep = Color(0xFF100D1C),
    surface = Color(0xFF302642), surfaceDeep = Color(0xFF231B35),
    elevated = Color(0xFF3B3050), inset = Color(0xFF20182E),
    text = Color(0xFFF5EFFF), muted = Color(0xFFD0C4E8),
    highlight = Color(0xFFE5D4FF), clayHighlight = Color(0xFFE5D4FF),
    clayShadow = Color(0xFF0C0619), primary = Color(0xFFBDA0FF),
    primaryDeep = Color(0xFF7751C4), primaryInk = Color(0xFFCFBAFF),
    onPrimary = Color(0xFF221038)
) else base.copy(
    background = Color(0xFFF3EAFF), backgroundDeep = Color(0xFFE2D1FF),
    surface = Color(0xFFE3D6FF), surfaceDeep = Color(0xFFCAB2F5),
    elevated = Color(0xFFF7F3FF), inset = Color(0xFFD5C4F5),
    text = Color(0xFF1A1438), muted = Color(0xFF493568),
    highlight = Color.White, clayHighlight = Color.White,
    clayShadow = Color(0xFF7250B0), primary = Color(0xFF7030D9),
    primaryDeep = Color(0xFF4C1D95), primaryInk = Color(0xFF4C1D95),
    primarySoft = Color(0xFFEADDFF), onPrimary = Color.White
)
