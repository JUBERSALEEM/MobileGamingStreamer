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
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    /** Surface material used by clayMaterial: Clay (default), Glass or Neumorphism. */
    val material: MgsMaterial = MgsMaterial.CLAY
)

/** ProGlass Claymorphism Light. Sources: ThemeClaymorphism.Light.xaml and .Light.Extras.xaml. */
val ClayPalette = MgsPalette(
    isDark = false,
    background = Color(0xFFF3F0FB),        // ApplicationBackground
    backgroundDeep = Color(0xFFD8D0EC),    // SurfaceSecondary
    surface = Color(0xFFE4DCF4),           // SurfacePrimary
    surfaceDeep = Color(0xFFD8D0EC),       // SurfaceSecondary
    elevated = Color(0xFFEDE6FA),          // SurfaceElevated
    inset = Color(0xFFD8D0EC),             // SurfaceSecondary (wells)
    highlight = Color(0xFFFFFFFF),         // ClayHighlightColor
    text = Color(0xFF1A1F4D),              // TextPrimary
    muted = Color(0xFF3A4270),             // TextSecondary
    disabled = Color(0xFF5C5676),          // DisabledText, deepened for 4.5:1
    primary = Color(0xFFC81E1E),           // AccentPrimary
    primaryDeep = Color(0xFF8E1414),       // AccentPressed
    primaryInk = Color(0xFFA81818),        // AccentPrimary, one shade deeper for text (7.5:1 on white)
    primarySoft = Color(0xFFFFE8E0),       // AccentSoft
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
    edge = Color(0xFFDDD6F0),              // BorderSubtle
    clayShadow = Color(0xFFA89CBC),        // ClayShadowColor
    clayEdge = Color(0xFF5A5478),          // ClayEdge
    clayHighlight = Color(0xFFFFFFFF),     // ClayHighlightColor
    clay = ClayLightTokens
)

/** ProGlass Claymorphism Dark. Sources: ThemeClaymorphism.Dark.xaml and .Dark.Extras.xaml. */
val ClayDarkPalette = MgsPalette(
    isDark = true,
    background = Color(0xFF32241C),        // ApplicationBackground
    backgroundDeep = Color(0xFF281C16),    // SurfaceSecondary
    surface = Color(0xFF3E3028),           // SurfacePrimary
    surfaceDeep = Color(0xFF281C16),       // SurfaceSecondary
    elevated = Color(0xFF463830),          // SurfaceElevated
    inset = Color(0xFF281C16),             // SurfaceSecondary (wells)
    highlight = Color(0xFFC4A990),         // ClayHighlightColor
    text = Color(0xFFF6EDE4),              // TextPrimary
    muted = Color(0xFFE2D4C6),             // TextSecondary
    disabled = Color(0xFFB8A798),          // DisabledText, lightened for 4.5:1
    primary = Color(0xFFFF8A80),           // AccentPrimary
    primaryDeep = Color(0xFFE07068),       // AccentPressed
    primaryInk = Color(0xFFFF8A80),        // AccentPrimary
    primarySoft = Color(0xFF4A342C),       // AccentSoft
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
    edge = Color(0xFF4A3A32),              // BorderSubtle
    clayShadow = Color(0xFF140E0C),        // ClayShadowColor
    clayEdge = Color(0xFFC8B8A8),          // ClayEdge
    clayHighlight = Color(0xFFC4A990),     // ClayHighlightColor
    clay = ClayDarkTokens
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
    material: MgsMaterial = MgsMaterial.CLAY,
    studio: StudioPalette = StudioPalette.DEFAULT,
    style: MgsStyleSettings = MgsStyleSettings(),
    content: @Composable () -> Unit
) {
    // Every colour family resolves the requested display mode before material finishing.
    val base = studio.palette(darkTheme)
    val dark = base.isDark
    val finish = when {
        material == MgsMaterial.CLAY -> referenceClayPalette(base, studio)
        material == MgsMaterial.NEUMORPHISM -> referenceNeuPalette(base, studio)
        studio != StudioPalette.DEFAULT -> base
        material == MgsMaterial.GLASS || material == MgsMaterial.HYBRID -> glassReferencePalette(base)
        else -> renewedStudioPalette(base)
    }
    val p = finish.withMaterial(material)
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        var context = view.context
        while (context is android.content.ContextWrapper && context !is android.app.Activity) {
            val baseContext = context.baseContext
            if (baseContext === context) break
            context = baseContext
        }
        (context as? android.app.Activity)?.window?.let { window ->
            val bars = androidx.core.view.WindowCompat.getInsetsController(window, view)
            bars.isAppearanceLightStatusBars = !p.isDark
            bars.isAppearanceLightNavigationBars = !p.isDark
            if (android.os.Build.VERSION.SDK_INT < 35) {
                @Suppress("DEPRECATION")
                window.statusBarColor = p.background.toArgb()
                @Suppress("DEPRECATION")
                window.navigationBarColor = p.background.toArgb()
            }
        }
    }
    val scheme = if (dark) {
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
    CompositionLocalProvider(
        LocalMgsPalette provides p,
        LocalMgsStyle provides style.clamped()
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = studioTypography(material),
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
    depth: ClayDepth = ClayDepth.Medium,
    state: MgsSurfaceState = MgsSurfaceState.REST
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
            lift = depth == ClayDepth.Deep,
            state = state
        )
        .clip(shape)
}

/** Concave clay well (ProGlass Relief.Inset): no outer drop, bevel inverted. */
@Composable
fun clayInsetModifier(
    shape: RoundedCornerShape = RoundedCornerShape(16.dp),
    rim: Boolean = true,
    state: MgsSurfaceState = MgsSurfaceState.REST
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
            rim = rim,
            state = state
        )
        .clip(shape)
}

@Composable
fun ClaySurface(
    modifier: Modifier = Modifier.fillMaxWidth(),
    shape: RoundedCornerShape = RoundedCornerShape(28.dp),
    depth: ClayDepth = ClayDepth.Medium,
    subtone: ClaySubtone = ClaySubtone.LAVENDER,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalMgsPalette.current
    val surface = if (p.material == MgsMaterial.CLAY) Modifier.clayMaterial(
        palette = p, shape = shape, fill = claySubtoneFill(p, subtone),
        rank = if (depth == ClayDepth.Subtle) ClayRank.Control else ClayRank.Card,
        lift = depth == ClayDepth.Deep
    ).clip(shape) else clayRaisedModifier(shape, depth)
    Column(modifier = modifier.then(surface), content = content)
}
