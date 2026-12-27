package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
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

/**
 * ProGlass Claymorphism Dark, reworked for a true-black root with designed, readable
 * dark cards — not a dimmed light UI. The root background is a true-black cool near-black
 * (0x060608), and every card/control surface is a designed dark step clearly above it so
 * clay bevels and shadows read in 3D. The explicitly selected `DEFAULT` family remains
 * Lavender Clay; fresh installs use the separate Matte Black graphite family with a
 * restrained blue-to-indigo action gradient. All inks stay light enough to clear WCAG 4.5:1 on every surface
 * (asserted by ClayContrastTest). Status hues remain semantically distinct.
 */
val ClayDarkPalette = MgsPalette(
    isDark = true,
    background = Color(0xFF060608),        // true-black root (cool near-black)
    backgroundDeep = Color(0xFF020203),    // deeper root
    surface = Color(0xFF16161C),           // designed dark card, clearly above black
    surfaceDeep = Color(0xFF0E0E12),       // recessed well
    elevated = Color(0xFF1E1E26),          // raised surface
    inset = Color(0xFF0A0A0E),             // well fill
    highlight = Color(0xFF2E2E3A),         // cool clay highlight
    text = Color(0xFFF5F5FA),              // high-contrast primary text
    muted = Color(0xFF9AA0B0),             // readable secondary
    disabled = Color(0xFF828898),          // 4.5:1 on the true-black root
    primary = Color(0xFFB79CFF),           // Lavender Clay accent
    primaryDeep = Color(0xFF8E6FE0),       // pressed lavender
    primaryInk = Color(0xFFD4C2FF),        // lavender ink for text on dark surfaces
    primarySoft = Color(0xFF1E1630),       // dark lavender container
    onPrimary = Color(0xFF1A0F2E),         // dark ink on lavender fill
    secondary = Color(0xFF5EE0C0),         // mint secondary
    secondaryDeep = Color(0xFF5EE0C0),
    secondaryInk = Color(0xFF5EE0C0),
    accent = Color(0xFF7CB4FF),            // sky-blue information
    accentDeep = Color(0xFF7CB4FF),
    accentSoft = Color(0xFF122036),        // sky-blue container
    success = Color(0xFF5EE0A8),           // mint success
    successDeep = Color(0xFF5EE0A8),
    successSoft = Color(0xFF0E2A20),       // mint container
    warning = Color(0xFFF0C060),           // amber warning
    warningDeep = Color(0xFFF0C060),
    warningSoft = Color(0xFF2A2010),       // amber container
    danger = Color(0xFFFF8A94),            // red danger
    dangerDeep = Color(0xFFFF8A94),
    dangerSoft = Color(0xFF2A1418),        // red container
    edge = Color(0xFF26262E),              // subtle cool border
    clayShadow = Color(0xFF050507),        // near-black clay shadow on the black root
    clayEdge = Color(0xFF3A3A48),          // cool clay edge
    clayHighlight = Color(0xFF3A3A48),     // cool clay highlight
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
    studio: StudioPalette = StudioPalette.MATTE_BLACK,
    style: MgsStyleSettings = MgsStyleSettings(),
    content: @Composable () -> Unit
) {
    val p = resolveStudioPalette(studio, darkTheme, material)
    val dark = p.isDark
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
    val motionContext = LocalContext.current
    var currentMotion by remember(motionContext) { mutableStateOf(MgsMotionPrefs.load(motionContext)) }
    val updateMotion: (MgsMotionConfig) -> Unit = { next ->
        MgsMotionPrefs.save(motionContext, next)
        currentMotion = next
    }
    CompositionLocalProvider(
        LocalMgsPalette provides p,
        LocalMgsStyle provides style.clamped(),
        LocalMgsMotion provides currentMotion,
        LocalMgsMotionUpdater provides updateMotion
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = studioTypography(material),
            shapes = Shapes(
                extraSmall = RoundedCornerShape(14.compactCorner),
                small = RoundedCornerShape(18.compactCorner),
                medium = RoundedCornerShape(24.compactCorner),
                large = RoundedCornerShape(30.compactCorner),
                extraLarge = RoundedCornerShape(36.compactCorner)
            ),
            content = content
        )
    }
}

/** Convex clay surface. The shadow is cast from the shape only, never from the content. */
@Composable
fun clayRaisedModifier(
    shape: RoundedCornerShape = RoundedCornerShape(24.compactCorner),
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
    shape: RoundedCornerShape = RoundedCornerShape(16.compactCorner),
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
    shape: RoundedCornerShape = RoundedCornerShape(28.compactCorner),
    depth: ClayDepth = ClayDepth.Medium,
    subtone: ClaySubtone = ClaySubtone.LAVENDER,
    accent: ClayAccent? = null,
    /** Distinct per-card pastel/jewel clay pigment; overrides [accent] and [subtone]. */
    pigment: ClayPigment? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalMgsPalette.current
    val surfaceShape = if (depth != ClayDepth.Subtle) RoundedCornerShape(32.dp) else shape
    val usePigment = pigment != null && p.material == MgsMaterial.CLAY
    val fill = if (usePigment) pigment!!.stops(p)[1] else accent?.cardTint(p) ?: claySubtoneFill(p, subtone)
    val surface = if (p.material == MgsMaterial.CLAY) Modifier.clayMaterial(
        palette = p, shape = surfaceShape, fill = fill,
        rank = if (depth == ClayDepth.Subtle) ClayRank.Control else ClayRank.Card,
        lift = depth == ClayDepth.Deep, neutralFill = accent == null && !usePigment,
        pigment = pigment
    ).clip(surfaceShape) else clayRaisedModifier(surfaceShape, depth)
    // Clamp every descendant ink to WCAG AA across all three gradient stops.
    val contentPalette = if (usePigment) p.forPigment(pigment!!) else p
    CompositionLocalProvider(LocalMgsPalette provides contentPalette) {
        Column(modifier = modifier.then(surface), content = content)
    }
}
