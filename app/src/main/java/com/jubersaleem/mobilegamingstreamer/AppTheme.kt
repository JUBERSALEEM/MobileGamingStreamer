package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

/**
 * 100% claymorphism design engine for Mobile Gaming Streamer.
 * Every screen uses the same soft, tactile, raised/inset clay language
 * with cohesive light and dark palettes.
 */
data class MgsPalette(
    val isDark: Boolean,
    // Cool neutral surfaces.
    val background: Color,
    val backgroundDeep: Color,
    val surface: Color,
    val surfaceDeep: Color,
    val elevated: Color,
    val inset: Color,
    val highlight: Color,
    // Graphite text.
    val text: Color,
    val muted: Color,
    val disabled: Color,
    // Electric-violet primary actions.
    val primary: Color,
    val primaryDeep: Color,
    val primaryInk: Color,
    val primarySoft: Color,
    val onPrimary: Color,
    // Restrained coral secondary actions.
    val secondary: Color,
    val secondaryDeep: Color,
    val secondaryInk: Color,
    // Teal live / audio / technical accent.
    val accent: Color,
    val accentDeep: Color,
    val accentSoft: Color,
    // Semantic states.
    val success: Color,
    val successDeep: Color,
    val successSoft: Color,
    val warning: Color,
    val warningDeep: Color,
    val warningSoft: Color,
    val danger: Color,
    val dangerDeep: Color,
    val dangerSoft: Color,
    // Sculpted clay material.
    val edge: Color,
    val clayShadow: Color,
    val clayEdge: Color,
    val clayHighlight: Color
)

val ClayPalette = MgsPalette(
    isDark = false,
    background = Color(0xFFE6E8F2),
    backgroundDeep = Color(0xFFD5D9E8),
    surface = Color(0xFFF6F7FC),
    surfaceDeep = Color(0xFFE2E5F0),
    elevated = Color(0xFFFDFDFF),
    inset = Color(0xFFD9DDEA),
    highlight = Color(0xFFFFFFFF),
    text = Color(0xFF232336),
    muted = Color(0xFF5E5B75),
    disabled = Color(0xFFA9A6BD),
    primary = Color(0xFF6C4FF7),
    primaryDeep = Color(0xFF4A31C9),
    primaryInk = Color(0xFF4632BE),
    primarySoft = Color(0xFFE4DEFF),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFFE06A52),
    secondaryDeep = Color(0xFFBE523D),
    secondaryInk = Color(0xFFA33D2C),
    accent = Color(0xFF00A3B5),
    accentDeep = Color(0xFF0B7482),
    accentSoft = Color(0xFFD7F1F5),
    success = Color(0xFF2FA36A),
    successDeep = Color(0xFF1F7654),
    successSoft = Color(0xFFD9F0E3),
    warning = Color(0xFFC28116),
    warningDeep = Color(0xFF8D5C0C),
    warningSoft = Color(0xFFF7ECD0),
    danger = Color(0xFFD93A55),
    dangerDeep = Color(0xFFA9233B),
    dangerSoft = Color(0xFFFADDE3),
    edge = Color(0xFFFFFFFF),
    clayShadow = Color(0xFF9AA2BE),
    clayEdge = Color(0xFFC7CDDE),
    clayHighlight = Color(0xFFFFFFFF)
)

val ClayDarkPalette = MgsPalette(
    isDark = true,
    background = Color(0xFF171926),
    backgroundDeep = Color(0xFF111320),
    surface = Color(0xFF23263A),
    surfaceDeep = Color(0xFF1D2031),
    elevated = Color(0xFF2B2F45),
    inset = Color(0xFF141725),
    highlight = Color(0xFF353A52),
    text = Color(0xFFF1F2FA),
    muted = Color(0xFFB4B7CC),
    disabled = Color(0xFF767B93),
    primary = Color(0xFF8A74FF),
    primaryDeep = Color(0xFF624CE0),
    primaryInk = Color(0xFFC9BEFF),
    primarySoft = Color(0xFF332B5C),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFFFF7B63),
    secondaryDeep = Color(0xFFD45A45),
    secondaryInk = Color(0xFFFFB2A3),
    accent = Color(0xFF3CC6D6),
    accentDeep = Color(0xFF1D93A1),
    accentSoft = Color(0xFF1E3E46),
    success = Color(0xFF4CCB87),
    successDeep = Color(0xFF2D9460),
    successSoft = Color(0xFF1E3D30),
    warning = Color(0xFFF0B247),
    warningDeep = Color(0xFFB07A1D),
    warningSoft = Color(0xFF3E3420),
    danger = Color(0xFFFF637A),
    dangerDeep = Color(0xFFC83C52),
    dangerSoft = Color(0xFF44232D),
    edge = Color(0xFF40465F),
    clayShadow = Color(0xFF080A12),
    clayEdge = Color(0xFF3A4058),
    clayHighlight = Color(0xFF4A5070)
)

val LocalMgsPalette = staticCompositionLocalOf { ClayPalette }

enum class ClayDepth { Subtle, Medium, Deep }

@Composable
fun MgsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val p = if (darkTheme) ClayDarkPalette else ClayPalette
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

@Composable
fun clayRaisedModifier(
    shape: RoundedCornerShape = RoundedCornerShape(24.dp),
    depth: ClayDepth = ClayDepth.Medium
): Modifier {
    val p = LocalMgsPalette.current
    val (radius, offset, shadowAlpha, highlightAlpha) = when (depth) {
        ClayDepth.Subtle -> listOf(10.dp, DpOffset(3.dp, 4.dp), 0.34f, if (p.isDark) 0.10f else 0.85f)
        ClayDepth.Medium -> listOf(16.dp, DpOffset(6.dp, 8.dp), 0.42f, if (p.isDark) 0.12f else 0.90f)
        ClayDepth.Deep -> listOf(22.dp, DpOffset(9.dp, 11.dp), 0.50f, if (p.isDark) 0.14f else 0.95f)
    }.let { v -> Quad(v[0] as androidx.compose.ui.unit.Dp, v[1] as DpOffset, v[2] as Float, v[3] as Float) }
    val gradTop = if (p.isDark) p.elevated else p.elevated
    val gradMid = p.surface
    val gradBottom = p.surfaceDeep
    val rim = Brush.linearGradient(
        listOf(p.clayHighlight.copy(alpha = if (p.isDark) 0.55f else 1f), p.clayEdge, p.clayHighlight.copy(alpha = if (p.isDark) 0.35f else 0.9f))
    )
    return Modifier
        .dropShadow(shape, Shadow(radius = radius, color = p.clayShadow.copy(alpha = shadowAlpha), offset = offset))
        .dropShadow(shape, Shadow(radius = (radius.value - 2f).coerceAtLeast(2f).dp, color = p.clayHighlight.copy(alpha = highlightAlpha), offset = DpOffset(-offset.x, -offset.y)))
        .clip(shape)
        .background(Brush.linearGradient(listOf(gradTop, gradMid, gradBottom)), shape)
        .border(1.dp, rim, shape)
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
fun clayInsetModifier(
    shape: RoundedCornerShape = RoundedCornerShape(16.dp),
    rim: Boolean = true
): Modifier {
    val p = LocalMgsPalette.current
    val darkShadow = p.clayShadow.copy(alpha = if (p.isDark) 0.55f else 0.45f)
    val lightShadow = p.clayHighlight.copy(alpha = if (p.isDark) 0.10f else 0.85f)
    val well = Modifier
        .clip(shape)
        .background(p.inset, shape)
        .innerShadow(shape, Shadow(radius = 10.dp, color = darkShadow, offset = DpOffset(4.dp, 4.dp)))
        .innerShadow(shape, Shadow(radius = 9.dp, color = lightShadow, offset = DpOffset((-4).dp, (-4).dp)))
    return if (rim) well.border(1.dp, p.clayEdge.copy(alpha = if (p.isDark) 0.45f else 0.75f), shape) else well
}

@Composable
fun ClaySurface(
    modifier: Modifier = Modifier.fillMaxWidth(),
    shape: RoundedCornerShape = RoundedCornerShape(28.dp),
    depth: ClayDepth = ClayDepth.Medium,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier.then(clayRaisedModifier(shape, depth)),
        content = content
    )
}
