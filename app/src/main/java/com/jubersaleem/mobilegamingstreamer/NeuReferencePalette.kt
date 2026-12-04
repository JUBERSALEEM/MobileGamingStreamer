package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color

/** Lavender tone-on-tone reference finish. Alternate saved colour families keep their own pigment.
 * Surface, page and well are deliberately different: flattening all three destroyed the relief.
 */
internal fun referenceNeuPalette(base: MgsPalette, studio: StudioPalette): MgsPalette {
    if (studio != StudioPalette.DEFAULT) return base
    return if (base.isDark) base.copy(
        background = Color(0xFF211A32), backgroundDeep = Color(0xFF161020),
        surface = Color(0xFF30263F), elevated = Color(0xFF3B304B),
        surfaceDeep = Color(0xFF281F36), inset = Color(0xFF261D34),
        text = Color(0xFFF6F1FF), muted = Color(0xFFCBBFDE), disabled = Color(0xFFAD9EC1),
        primary = Color(0xFFBD9AFF), primaryDeep = Color(0xFF8452CA),
        primaryInk = Color(0xFFD8BEFF), primarySoft = Color(0xFF493164), onPrimary = Color(0xFF211332),
        accent = Color(0xFF71D7BA), accentDeep = Color(0xFF71D7BA), accentSoft = Color(0xFF1C443F),
        highlight = Color(0xFFDDCFED), clayHighlight = Color(0xFFDDCFED),
        clayShadow = Color(0xFF100919), edge = Color(0xFF514262), clayEdge = Color(0xFFAD9EC1)
    ) else base.copy(
        background = Color(0xFFE7E1F2), backgroundDeep = Color(0xFFDED6EB),
        surface = Color(0xFFE9E3F3), elevated = Color(0xFFF4F0FA),
        surfaceDeep = Color(0xFFDAD1E8), inset = Color(0xFFDDD4EB),
        text = Color(0xFF21172F), muted = Color(0xFF594B6A), disabled = Color(0xFF6C5D7C),
        primary = Color(0xFF7C30E8), primaryDeep = Color(0xFF6120BB),
        primaryInk = Color(0xFF572190), primarySoft = Color(0xFFE9DDF9), onPrimary = Color.White,
        secondary = Color(0xFF5746BE), secondaryDeep = Color(0xFF4937AB), secondaryInk = Color(0xFF4937AB),
        accent = Color(0xFF087D68), accentDeep = Color(0xFF08735F), accentSoft = Color(0xFFD9F2EB),
        success = Color(0xFF087D58), successDeep = Color(0xFF076C4D), successSoft = Color(0xFFD8F1E7),
        warning = Color(0xFF9C5405), warningDeep = Color(0xFF8C4800), warningSoft = Color(0xFFFFEBCF),
        danger = Color(0xFFB32C45), dangerDeep = Color(0xFFA0223A), dangerSoft = Color(0xFFFCE2E8),
        highlight = Color.White, clayHighlight = Color.White,
        clayShadow = Color(0xFFA195B8), edge = Color(0xFFD3C8E2), clayEdge = Color(0xFF9E8EB4)
    )
}
