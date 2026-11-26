package com.jubersaleem.mobilegamingstreamer.overlay

import androidx.compose.ui.graphics.Color
import com.jubersaleem.mobilegamingstreamer.ClayPalette
import com.jubersaleem.mobilegamingstreamer.ClayDarkPalette
import com.jubersaleem.mobilegamingstreamer.ColorPlateSpec
import com.jubersaleem.mobilegamingstreamer.MgsPalette

/**
 * Sizing for the single-row dashboard (Part D §3/§5).
 *
 * The reference image is wide, and this app runs on a phone: the row
 * must SHRINK rather than wrap. Two deliberate modes exist, both of
 * which keep every statistic on the one row:
 *
 * - [expanded] (normal): full padding, labelled statistics.
 * - [compact] (narrow screens): smaller text/padding/icons, and the
 *   statistic LABELS collapse to short forms. No statistic is removed.
 *
 * The choice is a pure function of available width so it is testable;
 * the view never makes the decision itself.
 */
data class LiveDashboardMetrics(
    val heightPx: Int,
    val padHPx: Int,
    val padVPx: Int,
    val iconPx: Int,
    val liveDotPx: Int,
    val previewWidthPx: Int,
    val previewHeightPx: Int,
    val previewRadiusPx: Int,
    val controlPx: Int,
    val gapPx: Int,
    val gapTightPx: Int,
    val statPadHPx: Int,
    val hairlinePx: Int,
    val separatorHeightPx: Int,
    val titleSp: Int,
    val subSp: Int,
    val liveTextSp: Int,
    val statValueSp: Int,
    val statLabelSp: Int,
    val controlSp: Int,
    /**
     * Minimum touch target for a control, and the padding that gives its
     * label breathing room. Text-only buttons previously sized themselves
     * to their glyphs, which is unreadable and hard to hit in a small
     * overlay window.
     */
    val controlPadHPx: Int,
    val controlPadVPx: Int,
    val controlMinWidthPx: Int,
    val controlMinHeightPx: Int,
    val elevationPx: Int,
    val expanded: Boolean,
    // Colours are resolved by the caller (theme-aware); kept as ARGB.
    val surfaceColor: Int,
    val primaryTextColor: Int,
    val secondaryTextColor: Int,
    val separatorColor: Int,
    val liveColor: Int,
    val dangerColor: Int,
    val iconBackground: Int,
    val previewPlaceholderColor: Int,
    val rimLightColor: Int = 0x66FFFFFF,
    val rimShadeColor: Int = 0x33000000,
    /**
     * The 3D clay pills of the HUD pack, resolved from [DashboardColors]:
     * per-stat slate pills, the rose brand badge (three stops).
     */
    val statPillTopColor: Int = 0xFF252B3D.toInt(),
    val statPillBottomColor: Int = 0xFF171B26.toInt(),
    val iconPillTopColor: Int = 0xFFFF5874.toInt(),
    val iconPillMidColor: Int = 0xFFE11D48.toInt(),
    val iconPillBottomColor: Int = 0xFFBE123C.toInt()
) {
    /** Alias used by the view for readability. */
    val iconBackgroundColor: Int get() = iconBackground

    companion object {
        /** Reference-intent width for the full row. */
        const val EXPANDED_WIDTH_DP = 372

        /** Narrow-screen width: same row, tighter. */
        const val COMPACT_WIDTH_DP = 300

        /**
         * Pick a mode for the available screen width.
         *
         * Compact is chosen when the full row would not fit with the
         * caller's margins, so the pill never overflows the screen edge
         * (which would clip the right-hand TIME column).
         */
        fun chooseMode(availableWidthDp: Int, marginDp: Int = 16): Boolean =
            availableWidthDp - marginDp * 2 >= EXPANDED_WIDTH_DP

        /**
         * The dense stage of the compact pill: every element of the same
         * eight-element row with smaller text, padding and gaps. It takes
         * over only when the normal compact row cannot fit the usable screen
         * width, so the pill never clips a metric to fit — the chrome shrinks
         * instead. The values keep every touch target >= 18px*density.
         */
        fun forDensityDense(density: Float, colors: DashboardColors): LiveDashboardMetrics {
            fun dp(value: Float): Int = Math.round(value * density)
            return LiveDashboardMetrics(
                heightPx = dp(42f),
                padHPx = dp(6f),
                padVPx = dp(4f),
                iconPx = dp(22f),
                liveDotPx = dp(5f),
                previewWidthPx = dp(34f),
                previewHeightPx = dp(20f),
                previewRadiusPx = dp(5f),
                controlPx = dp(18f),
                gapPx = dp(3f),
                gapTightPx = dp(3f),
                statPadHPx = dp(4f),
                hairlinePx = maxOf(1, dp(0.75f)),
                separatorHeightPx = dp(18f),
                titleSp = 11,
                subSp = 9,
                liveTextSp = 9,
                statValueSp = 11,
                statLabelSp = 8,
                controlSp = 9,
                controlPadHPx = dp(4f),
                controlPadVPx = dp(2f),
                controlMinWidthPx = dp(24f),
                controlMinHeightPx = dp(18f),
                elevationPx = dp(3f),
                expanded = false,
                surfaceColor = colors.surface,
                primaryTextColor = colors.primaryText,
                secondaryTextColor = colors.secondaryText,
                separatorColor = colors.separator,
                liveColor = colors.live,
                dangerColor = colors.danger,
                iconBackground = colors.iconBackground,
                previewPlaceholderColor = colors.previewPlaceholder,
                rimLightColor = colors.rimLight,
                rimShadeColor = colors.rimShade,
                statPillTopColor = colors.statPillTop,
                statPillBottomColor = colors.statPillBottom,
                iconPillTopColor = colors.iconPillTop,
                iconPillMidColor = colors.iconPillMid,
                iconPillBottomColor = colors.iconPillBottom
            )
        }

        /**
         * Build metrics for a density and mode.
         *
         * @param density device density (px per dp)
         * @param expanded true for the full-width mode
         * @param colors resolved theme colours
         */
        fun forDensity(
            density: Float,
            expanded: Boolean,
            colors: DashboardColors
        ): LiveDashboardMetrics {
            fun dp(value: Float): Int = Math.round(value * density)
            return if (expanded) {
                LiveDashboardMetrics(
                    heightPx = dp(56f),
                    padHPx = dp(12f),
                    padVPx = dp(7f),
                    iconPx = dp(34f),
                    liveDotPx = dp(7f),
                    previewWidthPx = dp(48f),
                    previewHeightPx = dp(28f),
                    previewRadiusPx = dp(6f),
                    controlPx = dp(24f),
                    gapPx = dp(7f),
                    gapTightPx = dp(4f),
                    statPadHPx = dp(9f),
                    hairlinePx = dp(1f),
                    separatorHeightPx = dp(26f),
                    titleSp = 13,
                    subSp = 11,
                    liveTextSp = 10,
                    statValueSp = 15,
                    statLabelSp = 11,
                    controlSp = 9,
                    controlPadHPx = dp(6f),
                    controlPadVPx = dp(3f),
                    controlMinWidthPx = dp(30f),
                    controlMinHeightPx = dp(22f),
                    elevationPx = dp(6f),
                    expanded = true,
                    surfaceColor = colors.surface,
                    primaryTextColor = colors.primaryText,
                    secondaryTextColor = colors.secondaryText,
                    separatorColor = colors.separator,
                    liveColor = colors.live,
                    dangerColor = colors.danger,
                    iconBackground = colors.iconBackground,
                    previewPlaceholderColor = colors.previewPlaceholder,
                    rimLightColor = colors.rimLight,
                    rimShadeColor = colors.rimShade,
                    statPillTopColor = colors.statPillTop,
                    statPillBottomColor = colors.statPillBottom,
                    iconPillTopColor = colors.iconPillTop,
                    iconPillMidColor = colors.iconPillMid,
                    iconPillBottomColor = colors.iconPillBottom
                )
            } else {
                LiveDashboardMetrics(
                    heightPx = dp(54f),
                    padHPx = dp(10f),
                    padVPx = dp(6f),
                    iconPx = dp(32f),
                    liveDotPx = dp(8f),
                    previewWidthPx = dp(38f),
                    previewHeightPx = dp(22f),
                    previewRadiusPx = dp(5f),
                    controlPx = dp(20f),
                    gapPx = dp(6f),
                    gapTightPx = dp(4f),
                    statPadHPx = dp(10f),
                    hairlinePx = maxOf(1, dp(0.75f)),
                    separatorHeightPx = dp(24f),
                    titleSp = 12,
                    subSp = 10,
                    liveTextSp = 11,
                    statValueSp = 14,
                    statLabelSp = 10,
                    controlSp = 9,
                    controlPadHPx = dp(5f),
                    controlPadVPx = dp(3f),
                    controlMinWidthPx = dp(28f),
                    controlMinHeightPx = dp(20f),
                    elevationPx = dp(6f),
                    expanded = false,
                    surfaceColor = colors.surface,
                    primaryTextColor = colors.primaryText,
                    secondaryTextColor = colors.secondaryText,
                    separatorColor = colors.separator,
                    liveColor = colors.live,
                    dangerColor = colors.danger,
                    iconBackground = colors.iconBackground,
                    previewPlaceholderColor = colors.previewPlaceholder,
                    rimLightColor = colors.rimLight,
                    rimShadeColor = colors.rimShade,
                    statPillTopColor = colors.statPillTop,
                    statPillBottomColor = colors.statPillBottom,
                    iconPillTopColor = colors.iconPillTop,
                    iconPillMidColor = colors.iconPillMid,
                    iconPillBottomColor = colors.iconPillBottom
                )
            }
        }
    }
}

/** Theme colours for the dashboard (resolved once by the service). */
data class DashboardColors(
    /** Translucent white/glass capsule. */
    val surface: Int,
    val primaryText: Int,
    val secondaryText: Int,
    val separator: Int,
    val live: Int,
    val danger: Int,
    val iconBackground: Int,
    val previewPlaceholder: Int,
    val rimLight: Int = 0x66FFFFFF,
    val rimShade: Int = 0x33000000,
    /**
     * Each statistic sits in its OWN opaque 3D clay pill (the HUD design
     * pack): gradient from [statPillTop] (light clay) to [statPillBottom]
     * (deep clay). Opaque so the numbers stay readable over any game frame.
     */
    val statPillTop: Int = 0xFF252B3D.toInt(),
    val statPillBottom: Int = 0xFF171B26.toInt(),
    /**
     * The app-icon badge: the pack's vibrant rose-red 3D clay circle
     * (#FF5874 → #E11D48 → #BE123C). Brand-fixed in both themes.
     */
    val iconPillTop: Int = 0xFFFF5874.toInt(),
    val iconPillMid: Int = 0xFFE11D48.toInt(),
    val iconPillBottom: Int = 0xFFBE123C.toInt()
) {
    companion object {
        /**
         * Light glass: a 60% white surface over the game (the game shows
         * through), dark text. The surface alpha is on the BACKGROUND only;
         * the text and icons stay fully opaque.
         */
        val LIGHT = fromPalette(ClayPalette, surfaceAlpha = 0xB3)

        /**
         * Dark glass: a 64% near-black surface with light text. Follows the
         * app's Dark theme so the bar matches the rest of the app.
         */
        val DARK = fromPalette(ClayDarkPalette, surfaceAlpha = 0xC0)

        /**
         * The overlay colours come from the ProGlass Clay palette, so the bar
         * matches the app. The glass alpha is on the surface fill only. Text
         * uses the full primary colour (also for secondary and status lines)
         * so it stays legible over a bright or dark game frame. Semantic
         * colours (LIVE, danger) mark dots and icons, which need only 3:1.
         *
         * The per-stat clay pills are OPAQUE (unlike the glass surface): the
         * pack's dark slate in Dark theme, and a light clay equivalent in
         * Light theme so dark text keeps its contrast. The icon badge keeps
         * the pack's rose-red brand gradient in both themes.
         */
        fun fromPalette(p: MgsPalette, surfaceAlpha: Int): DashboardColors = DashboardColors(
            surface = withAlpha(p.surface, surfaceAlpha),
            primaryText = argbOf(p.text),
            secondaryText = argbOf(p.text),
            separator = withAlpha(p.edge, 0x66),
            live = argbOf(p.primaryInk),
            danger = argbOf(p.danger),
            iconBackground = argbOf(p.primary),
            previewPlaceholder = argbOf(p.surfaceDeep),
            rimLight = withAlpha(p.highlight, 0xCC),
            rimShade = withAlpha(p.clayEdge, 0x66),
            statPillTop = if (p.isDark) 0xFF252B3D.toInt() else 0xFFF1ECFB.toInt(),
            statPillBottom = if (p.isDark) 0xFF171B26.toInt() else 0xFFDFD5F2.toInt()
        )

        private fun withAlpha(color: Color, alpha: Int): Int =
            (alpha shl 24) or (argbOf(color) and 0xFFFFFF)

        fun forTheme(isDark: Boolean): DashboardColors = if (isDark) DARK else LIGHT

        /**
         * The dashboard colours for one theme + color plate: the plate
         * re-skins the LIVE dot, the icon disc and the badge gradient
         * (the accent surfaces the gamer sees). The glass surface, the
         * text and the slate stat pills stay the pack's readability
         * values — a plate never trades legibility for style.
         */
        fun forTheme(isDark: Boolean, plate: ColorPlateSpec?): DashboardColors {
            if (plate == null || plate.isDefault) return forTheme(isDark)
            val base = if (isDark) DARK else LIGHT
            val primary = if (isDark) plate.darkPrimary else plate.lightPrimary
            val primaryInk = if (isDark) plate.darkPrimaryInk else plate.lightPrimaryInk
            return base.copy(
                live = primaryInk,
                iconBackground = primary,
                iconPillTop = plate.hudTop,
                iconPillMid = plate.hudMid,
                iconPillBottom = plate.hudBottom
            )
        }
    }
}

/**
 * ARGB from a Compose colour, with no android.graphics call. Plain JVM unit
 * tests build the palette through this, and Compose's own toArgb is not
 * available there.
 */
internal fun argbOf(color: Color): Int =
    ((color.alpha * 255f + 0.5f).toInt() shl 24) or
        ((color.red * 255f + 0.5f).toInt() shl 16) or
        ((color.green * 255f + 0.5f).toInt() shl 8) or
        (color.blue * 255f + 0.5f).toInt()
