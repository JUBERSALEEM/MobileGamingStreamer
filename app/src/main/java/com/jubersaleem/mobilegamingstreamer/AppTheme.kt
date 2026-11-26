package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Claymorphism design engine for Mobile Gaming Streamer.
 *
 * Palette values are the ProGlassAutomation 3.0 Claymorphism tokens (branch
 * ThemeStudio-9): ThemeClaymorphism.{Light,Dark}.xaml for the surface, text and
 * accent colours, and the matching .Extras.xaml for the clay tokens. Clay
 * material is drawn by [clayMaterial] (ClayMaterial.kt) from the pure lighting
 * port in ClayLighting.kt. Nothing here is a screen-local palette.
 *
 * Where ProGlass has no separate token, the value repeats its base colour:
 * for example secondaryDeep and successDeep equal the base colour. Tokens with
 * no consumer in the source are not used (the glow and pressed-shade values).
 */
data class MgsPalette(
    val isDark: Boolean,
    val background: Color,
    val backgroundDeep: Color,
    val surface: Color,
    val surfaceDeep: Color,
    val elevated: Color,
    val inset: Color,
    val highlight: Color,
    val text: Color,
    val muted: Color,
    val disabled: Color,
    val primary: Color,
    val primaryDeep: Color,
    val primaryInk: Color,
    val primarySoft: Color,
    val onPrimary: Color,
    val secondary: Color,
    val secondaryDeep: Color,
    val secondaryInk: Color,
    val accent: Color,
    val accentDeep: Color,
    val accentSoft: Color,
    val success: Color,
    val successDeep: Color,
    val successSoft: Color,
    val warning: Color,
    val warningDeep: Color,
    val warningSoft: Color,
    val danger: Color,
    val dangerDeep: Color,
    val dangerSoft: Color,
    val edge: Color,
    val clayShadow: Color,
    val clayEdge: Color,
    val clayHighlight: Color,
    val clay: ClayTokens,
    /**
     * The dynamic plate wash for the MAIN CARDS (device ask: choosing a
     * color plate must be visible on the big surfaces too, not only the
     * accents). Drawn OVER the clay material and UNDER the content, so
     * text contrast is untouched. The base palettes carry a gentle
     * default wash too (device-reported: fully transparent read as
     * "no colour adaptation"); choosing a plate changes the wash.
     */
    val cardTint: Color = Color(0x12C81E1E)
)

/**
 * ProGlass Claymorphism Light on warm WHITE & CREAM (device ask: the app
 * opens on a white/cream paper by default; the plates tint the main
 * cards dynamically). The text/semantic colours keep their tuned
 * contrast values — only the surfaces moved from lavender to cream.
 */
val ClayPalette = MgsPalette(
    isDark = false,
    background = Color(0xFFF6F4F1),        // ApplicationBackground (warm-neutral paper, not beige)
    backgroundDeep = Color(0xFFEAE6E0),    // SurfaceSecondary
    surface = Color(0xFFFCFBFA),           // SurfacePrimary (clean card, not cream)
    surfaceDeep = Color(0xFFE8E4DE),       // SurfaceSecondary
    elevated = Color(0xFFFFFFFF),          // SurfaceElevated (white)
    inset = Color(0xFFECE8E2),             // SurfaceSecondary (wells)
    highlight = Color(0xFFFFFFFF),         // ClayHighlightColor
    text = Color(0xFF1A1F4D),              // TextPrimary
    muted = Color(0xFF3A4270),             // TextSecondary
    disabled = Color(0xFF5C5676),          // DisabledText, deepened for 4.5:1
    primary = Color(0xFFC81E1E),           // AccentPrimary
    primaryDeep = Color(0xFF8E1414),       // AccentPressed
    primaryInk = Color(0xFFA81818),        // AccentPrimary, one shade deeper for text (7.5:1 on white)
    primarySoft = Color(0xFFF7DCD3),       // AccentSoft (red-tinted, not peach)
    onPrimary = Color(0xFFFFFFFF),         // TextOnAccent
    secondary = Color(0xFF10603D),         // AccentSecondary, deepened for text (5.1:1 on the inset)
    secondaryDeep = Color(0xFF10603D),
    secondaryInk = Color(0xFF10603D),
    accent = Color(0xFF2158A8),            // StatusInformation
    accentDeep = Color(0xFF2158A8),
    accentSoft = Color(0xFFD6E8FF),        // StatusInformationSurface
    success = Color(0xFF10603D),           // StatusSuccess
    successDeep = Color(0xFF10603D),
    successSoft = Color(0xFFD4F5E4),       // StatusSuccessSurface
    warning = Color(0xFF8A4B00),           // StatusWarning
    warningDeep = Color(0xFF8A4B00),
    warningSoft = Color(0xFFFFE7C2),       // StatusWarningSurface
    danger = Color(0xFFA11E2C),            // StatusError, deepened for text (5.2:1 on inset)
    dangerDeep = Color(0xFF9A1B28),
    dangerSoft = Color(0xFFFFD9DE),        // StatusErrorSurface
    edge = Color(0xFFDCD7CF),              // BorderSubtle
    clayShadow = Color(0xFFB7B1A8),        // ClayShadowColor (neutral warm)
    clayEdge = Color(0xFF55514B),          // ClayEdge (neutral charcoal)
    clayHighlight = Color(0xFFFFFFFF),     // ClayHighlightColor
    clay = ClayLightTokens
)

/** ProGlass Claymorphism Dark. Sources: ThemeClaymorphism.Dark.xaml and .Dark.Extras.xaml. */
val ClayDarkPalette = MgsPalette(
    isDark = true,
    background = Color(0xFF201C1A),        // ApplicationBackground (neutral charcoal)
    backgroundDeep = Color(0xFF171413),    // SurfaceSecondary
    surface = Color(0xFF2A2624),           // SurfacePrimary
    surfaceDeep = Color(0xFF191615),       // SurfaceSecondary
    elevated = Color(0xFF32302E),          // SurfaceElevated
    inset = Color(0xFF1C1918),             // SurfaceSecondary (wells)
    highlight = Color(0xFFC9C2BC),         // ClayHighlightColor
    text = Color(0xFFF4F1EF),              // TextPrimary
    muted = Color(0xFFDBD6D2),             // TextSecondary
    disabled = Color(0xFFABA5A0),          // DisabledText, lightened for 4.5:1
    primary = Color(0xFFFF8A80),           // AccentPrimary
    primaryDeep = Color(0xFFE07068),       // AccentPressed
    primaryInk = Color(0xFFFF8A80),        // AccentPrimary
    primarySoft = Color(0xFF3E2A28),       // AccentSoft (rose-tinted, not brown)
    onPrimary = Color(0xFF2A1814),         // TextOnAccent
    secondary = Color(0xFF5EE0C0),         // AccentSecondary
    secondaryDeep = Color(0xFF5EE0C0),
    secondaryInk = Color(0xFF5EE0C0),
    accent = Color(0xFFB8A8FF),            // StatusInformation
    accentDeep = Color(0xFFB8A8FF),
    accentSoft = Color(0xFF2A2450),        // StatusInformationSurface
    success = Color(0xFF5EE0A8),           // StatusSuccess
    successDeep = Color(0xFF5EE0A8),
    successSoft = Color(0xFF1A3A30),       // StatusSuccessSurface
    warning = Color(0xFFF0C060),           // StatusWarning
    warningDeep = Color(0xFFF0C060),
    warningSoft = Color(0xFF3A3020),       // StatusWarningSurface
    danger = Color(0xFFFF8A94),            // StatusError
    dangerDeep = Color(0xFFFF8A94),
    dangerSoft = Color(0xFF3A1E28),        // StatusErrorSurface
    edge = Color(0xFF3A3531),              // BorderSubtle
    clayShadow = Color(0xFF0E0C0B),        // ClayShadowColor
    clayEdge = Color(0xFFBFB9B3),          // ClayEdge
    clayHighlight = Color(0xFFC9C2BC),     // ClayHighlightColor
    clay = ClayDarkTokens,
    cardTint = Color(0x1A8E1414)           // gentle rose wash on dark cards
)

val LocalMgsPalette = staticCompositionLocalOf { ClayPalette }

/**
 * Raised depth. Subtle is a control (ProGlass Rank.Control), Medium is a card
 * (Rank.Card), and Deep is a card with the lifted shadow.
 */
enum class ClayDepth { Subtle, Medium, Deep }

@Composable
fun MgsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    /** The persisted color-plate id (see [ColorPlateRegistry]); default = shipped clay. */
    colorPlateId: String = ColorPlateRegistry.DEFAULT_ID,
    content: @Composable () -> Unit
) {
    val p = ColorPlateTheme.paletteFor(colorPlateId, darkTheme)
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = p.primary,
            onPrimary = p.onPrimary,
            primaryContainer = p.primarySoft,
            onPrimaryContainer = p.primaryInk,
            secondary = p.accent,
            onSecondary = Color(0xFF0A1A1D),
            secondaryContainer = p.accentSoft,
            onSecondaryContainer = p.accent,
            tertiary = p.secondary,
            onTertiary = Color.White,
            background = p.background,
            onBackground = p.text,
            surface = p.surface,
            onSurface = p.text,
            surfaceVariant = p.surfaceDeep,
            onSurfaceVariant = p.muted,
            outline = p.clayEdge,
            outlineVariant = p.clayEdge,
            error = p.danger,
            onError = Color.White,
            scrim = Color(0x99000000)
        )
    } else {
        lightColorScheme(
            primary = p.primary,
            onPrimary = p.onPrimary,
            primaryContainer = p.primarySoft,
            onPrimaryContainer = p.primaryInk,
            secondary = p.accent,
            onSecondary = Color.White,
            secondaryContainer = p.accentSoft,
            onSecondaryContainer = p.accentDeep,
            tertiary = p.secondary,
            onTertiary = Color.White,
            background = p.background,
            onBackground = p.text,
            surface = p.surface,
            onSurface = p.text,
            surfaceVariant = p.surfaceDeep,
            onSurfaceVariant = p.muted,
            outline = p.clayEdge,
            outlineVariant = p.clayEdge,
            error = p.danger,
            onError = Color.White,
            scrim = Color(0x661E1B2E)
        )
    }
    CompositionLocalProvider(LocalMgsPalette provides p) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = Shapes(
                extraSmall = RoundedCornerShape(14.dp),
                small = RoundedCornerShape(18.dp),
                medium = RoundedCornerShape(24.dp),
                large = RoundedCornerShape(30.dp),
                extraLarge = RoundedCornerShape(36.dp)
            ),
            content = content
        )
    }
}

/** Convex clay surface. The shadow is cast from the shape only, never from the content. */
@Composable
fun clayRaisedModifier(
    shape: RoundedCornerShape = RoundedCornerShape(24.dp),
    depth: ClayDepth = ClayDepth.Medium
): Modifier {
    val p = LocalMgsPalette.current
    val rank = if (depth == ClayDepth.Subtle) ClayRank.Control else ClayRank.Card
    return Modifier
        .clayMaterial(
            palette = p,
            shape = shape,
            fill = p.surface,
            relief = ClayRelief.Convex,
            rank = rank,
            lift = depth == ClayDepth.Deep
        )
        .clip(shape)
}

/** Concave clay well (ProGlass Relief.Inset): no outer drop, bevel inverted. */
@Composable
fun clayInsetModifier(
    shape: RoundedCornerShape = RoundedCornerShape(16.dp),
    rim: Boolean = true
): Modifier {
    val p = LocalMgsPalette.current
    return Modifier
        .clayMaterial(
            palette = p,
            shape = shape,
            fill = p.inset,
            relief = ClayRelief.Concave,
            rank = ClayRank.Control,
            drop = false,
            rim = rim
        )
        .clip(shape)
}

@Composable
fun ClaySurface(
    modifier: Modifier = Modifier.fillMaxWidth(),
    shape: RoundedCornerShape = RoundedCornerShape(28.dp),
    depth: ClayDepth = ClayDepth.Medium,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalMgsPalette.current
    // The dynamic plate wash (device ask): drawn AFTER the clay material
    // (over its fill, under the content), so the chosen plate is visible
    // on the main cards while every text/status contrast stays exactly
    // as tuned.
    val tinted = if (p.cardTint == Color.Transparent) {
        modifier.then(clayRaisedModifier(shape, depth))
    } else {
        modifier
            .then(clayRaisedModifier(shape, depth))
            .then(Modifier.drawBehind { drawRect(p.cardTint) })
    }
    Column(
        modifier = tinted,
        content = content
    )
}
