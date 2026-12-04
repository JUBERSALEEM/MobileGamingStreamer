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
    val family = StudioInter // Same geometry across finishes; material changes surfaces, not layout.
    val normal = Typography()
    // A single compact hierarchy for all three materials; fontScale is never overridden.
    val base = normal.copy(
        displayLarge = normal.displayLarge.copy(fontSize = 32.sp, lineHeight = 36.sp),
        displayMedium = normal.displayMedium.copy(fontSize = 28.sp, lineHeight = 32.sp),
        displaySmall = normal.displaySmall.copy(fontSize = 22.sp, lineHeight = 27.sp),
        headlineLarge = normal.headlineLarge.copy(fontSize = 24.sp, lineHeight = 29.sp),
        headlineMedium = normal.headlineMedium.copy(fontSize = 22.sp, lineHeight = 27.sp),
        headlineSmall = normal.headlineSmall.copy(fontSize = 20.sp, lineHeight = 25.sp),
        titleLarge = normal.titleLarge.copy(fontSize = 18.sp, lineHeight = 24.sp),
        titleMedium = normal.titleMedium.copy(fontSize = 15.sp, lineHeight = 21.sp),
        titleSmall = normal.titleSmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
        bodyLarge = normal.bodyLarge.copy(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
        bodyMedium = normal.bodyMedium.copy(fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp),
        bodySmall = normal.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp),
        labelLarge = normal.labelLarge.copy(fontSize = 13.sp, lineHeight = 18.sp),
        labelMedium = normal.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
        labelSmall = normal.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp)
    )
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
