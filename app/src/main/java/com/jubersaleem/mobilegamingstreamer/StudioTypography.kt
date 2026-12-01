package com.jubersaleem.mobilegamingstreamer

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.ExperimentalTextApi

/** Bundled OFL fonts: no runtime font fetch, permissions or first-frame fallback. */
@OptIn(ExperimentalTextApi::class)
private fun studioFont(resource: Int) = FontFamily(
    listOf(400, 500, 600, 700, 800, 900).map { weight ->
        Font(resource, weight = FontWeight(weight),
            variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
    }
)

val StudioInter = studioFont(R.font.inter)
val StudioNunito = studioFont(R.font.nunito)
val StudioMono = studioFont(R.font.jetbrains_mono)

fun studioTypography(material: MgsMaterial): Typography {
    val family = if (material == MgsMaterial.CLAY) StudioNunito else StudioInter
    val normal = Typography()
    // Explicit small font sizes must not inherit 24sp line boxes and .5sp tracking.
    // That Material default made Neu's compact reference rows unnaturally tall/airy.
    val base = if (material == MgsMaterial.NEUMORPHISM) normal.copy(
        bodyLarge = normal.bodyLarge.copy(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
        bodyMedium = normal.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp, letterSpacing = 0.sp),
        bodySmall = normal.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp, letterSpacing = 0.sp)
    ) else normal
    return base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = family),
        displayMedium = base.displayMedium.copy(fontFamily = family),
        displaySmall = base.displaySmall.copy(fontFamily = family),
        headlineLarge = base.headlineLarge.copy(fontFamily = family),
        headlineMedium = base.headlineMedium.copy(fontFamily = family),
        headlineSmall = base.headlineSmall.copy(fontFamily = family),
        titleLarge = base.titleLarge.copy(fontFamily = family, fontWeight = FontWeight.ExtraBold),
        titleMedium = base.titleMedium.copy(fontFamily = family, fontWeight = FontWeight.Bold),
        titleSmall = base.titleSmall.copy(fontFamily = family, fontWeight = FontWeight.Bold),
        bodyLarge = base.bodyLarge.copy(fontFamily = family),
        bodyMedium = base.bodyMedium.copy(fontFamily = family),
        bodySmall = base.bodySmall.copy(fontFamily = family),
        labelLarge = base.labelLarge.copy(fontFamily = family, fontWeight = FontWeight.Bold),
        labelMedium = base.labelMedium.copy(fontFamily = family),
        labelSmall = base.labelSmall.copy(fontFamily = family)
    )
}
