package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color

/** Pale ice-blue reference finish. Alternate saved colour families keep their own pigment.
 * Surface, page and well are deliberately different: flattening all three destroyed the relief.
 */
internal fun referenceNeuPalette(base: MgsPalette, studio: StudioPalette): MgsPalette {
    if (studio != StudioPalette.DEFAULT) return base
    return if (base.isDark) base.copy(
        background = Color(0xFF172331), backgroundDeep = Color(0xFF101B28),
        surface = Color(0xFF223242), elevated = Color(0xFF2A3C4F),
        surfaceDeep = Color(0xFF1B2A3A), inset = Color(0xFF192939),
        text = Color(0xFFF0F7FF), muted = Color(0xFFB9CADA), disabled = Color(0xFF92A8BC),
        primary = Color(0xFF8FC1FF), primaryDeep = Color(0xFF3378C6),
        primaryInk = Color(0xFFA8CFFF), primarySoft = Color(0xFF25466B), onPrimary = Color(0xFF102338),
        accent = Color(0xFF71D7BA), accentDeep = Color(0xFF71D7BA), accentSoft = Color(0xFF1C443F),
        highlight = Color(0xFFBCD3E8), clayHighlight = Color(0xFFBCD3E8),
        clayShadow = Color(0xFF070F19), edge = Color(0xFF354D65), clayEdge = Color(0xFF92A8BC)
    ) else base.copy(
        background = Color(0xFFEDF5FC), backgroundDeep = Color(0xFFDDEAF7),
        surface = Color(0xFFF3F8FD), elevated = Color(0xFFFAFCFF),
        surfaceDeep = Color(0xFFE5EFF8), inset = Color(0xFFE2EDF7),
        text = Color(0xFF172333), muted = Color(0xFF536577), disabled = Color(0xFF64778B),
        primary = Color(0xFF1768CC), primaryDeep = Color(0xFF1255AE),
        primaryInk = Color(0xFF1761B4), primarySoft = Color(0xFFD4E7FA), onPrimary = Color.White,
        secondary = Color(0xFF5746BE), secondaryDeep = Color(0xFF4937AB), secondaryInk = Color(0xFF4937AB),
        accent = Color(0xFF087D68), accentDeep = Color(0xFF08735F), accentSoft = Color(0xFFD9F2EB),
        success = Color(0xFF087D58), successDeep = Color(0xFF076C4D), successSoft = Color(0xFFD8F1E7),
        warning = Color(0xFF9C5405), warningDeep = Color(0xFF8C4800), warningSoft = Color(0xFFFFEBCF),
        danger = Color(0xFFB32C45), dangerDeep = Color(0xFFA0223A), dangerSoft = Color(0xFFFCE2E8),
        highlight = Color.White, clayHighlight = Color.White,
        clayShadow = Color(0xFF91B0CC), edge = Color(0xFFD4E2EE), clayEdge = Color(0xFF8B9EB2)
    )
}
