package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color

/** Reference-inspired Glass colour roles. Only the default Glass family uses
 * these; saved alternative colour families and the user's display mode survive.
 * No palette from Clay/Neu is changed by this finish.
 */
internal fun glassReferencePalette(base: MgsPalette): MgsPalette = if (base.isDark) base.copy(
    background = Color(0xFF0E1828), backgroundDeep = Color(0xFF182D43),
    surface = Color(0xFF23384E), surfaceDeep = Color(0xFF192D42),
    elevated = Color(0xFF344B62), inset = Color(0xFF192A3E),
    text = Color(0xFFF4F8FF), muted = Color(0xFFC2D1E0),
    highlight = Color(0xFFF1FAFF), edge = Color(0xFF91B3D0),
    primary = Color(0xFFAFD3FF), primaryDeep = Color(0xFF80ADE4),
    primaryInk = Color(0xFFC8E2FF), primarySoft = Color(0xFF294765),
    accent = Color(0xFFB9DCFF), accentDeep = Color(0xFFD6EAFF), accentSoft = Color(0xFF284663),
    clayShadow = Color(0xFF050C17), clayEdge = Color(0xFF7592AE),
    onPrimary = Color(0xFF10233E)
) else base.copy(
    background = Color(0xFFF1F6FC), backgroundDeep = Color(0xFFDCE8F4),
    surface = Color(0xFFF2F7FC), surfaceDeep = Color(0xFFDCE7F1),
    elevated = Color(0xFFFCFDFF), inset = Color(0xFFE2ECF5),
    text = Color(0xFF14283E), muted = Color(0xFF40566D),
    highlight = Color.White, edge = Color(0xFFB1C6D9),
    primary = Color(0xFF235DAB), primaryDeep = Color(0xFF184784),
    primaryInk = Color(0xFF18487F), primarySoft = Color(0xFFDCEBFA),
    accent = Color(0xFF245A91), accentDeep = Color(0xFF194776), accentSoft = Color(0xFFDCEBFA),
    clayShadow = Color(0xFF344F6E), clayEdge = Color(0xFF6B85A0),
    onPrimary = Color.White
)
