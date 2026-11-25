package com.jubersaleem.mobilegamingstreamer.overlay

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
    val previewPlaceholderColor: Int
) {
    /** Alias used by the view for readability. */
    val iconBackgroundColor: Int get() = iconBackground

    companion object {
        /** Reference-intent width for the full row. */
        const val EXPANDED_WIDTH_DP = 372

        /** Narrow-screen width: same row, tighter. */
        const val COMPACT_WIDTH_DP = 300

        /**
         * Information column (title, channel, start time) widths, in dp.
         * The column is the only flexible part of the bar: it shrinks to
         * [INFO_MIN_DP] before anything else is squeezed, and the bar's
         * window width is measured from the real content, not guessed.
         */
        const val INFO_MIN_DP = 88
        const val INFO_PREFERRED_EXPANDED_DP = 170
        const val INFO_PREFERRED_COMPACT_DP = 140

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
                    padHPx = dp(10f),
                    padVPx = dp(7f),
                    iconPx = dp(28f),
                    liveDotPx = dp(7f),
                    previewWidthPx = dp(48f),
                    previewHeightPx = dp(28f),
                    previewRadiusPx = dp(6f),
                    controlPx = dp(24f),
                    gapPx = dp(7f),
                    gapTightPx = dp(4f),
                    statPadHPx = dp(5f),
                    hairlinePx = dp(1f),
                    separatorHeightPx = dp(26f),
                    titleSp = 13,
                    subSp = 10,
                    liveTextSp = 9,
                    statValueSp = 13,
                    statLabelSp = 8,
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
                    previewPlaceholderColor = colors.previewPlaceholder
                )
            } else {
                LiveDashboardMetrics(
                    heightPx = dp(46f),
                    padHPx = dp(8f),
                    padVPx = dp(5f),
                    iconPx = dp(24f),
                    liveDotPx = dp(6f),
                    previewWidthPx = dp(38f),
                    previewHeightPx = dp(22f),
                    previewRadiusPx = dp(5f),
                    controlPx = dp(20f),
                    gapPx = dp(4f),
                    gapTightPx = dp(3f),
                    statPadHPx = dp(3f),
                    hairlinePx = maxOf(1, dp(0.75f)),
                    separatorHeightPx = dp(20f),
                    titleSp = 11,
                    subSp = 9,
                    liveTextSp = 8,
                    statValueSp = 11,
                    statLabelSp = 7,
                    controlSp = 8,
                    controlPadHPx = dp(5f),
                    controlPadVPx = dp(3f),
                    controlMinWidthPx = dp(28f),
                    controlMinHeightPx = dp(20f),
                    elevationPx = dp(4f),
                    expanded = false,
                    surfaceColor = colors.surface,
                    primaryTextColor = colors.primaryText,
                    secondaryTextColor = colors.secondaryText,
                    separatorColor = colors.separator,
                    liveColor = colors.live,
                    dangerColor = colors.danger,
                    iconBackground = colors.iconBackground,
                    previewPlaceholderColor = colors.previewPlaceholder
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
    val previewPlaceholder: Int
) {
    companion object {
        /**
         * Light glass: a 60% white surface over the game (the game shows
         * through), dark text. The surface alpha is on the BACKGROUND only;
         * the text and icons stay fully opaque.
         */
        val LIGHT = DashboardColors(
            surface = 0x99FFFFFF.toInt(),
            primaryText = 0xFF14181F.toInt(),
            secondaryText = 0xFF3F4754.toInt(),
            separator = 0x2914181F,
            live = 0xFFE5252A.toInt(),
            danger = 0xFFC62828.toInt(),
            iconBackground = 0xFF1F2733.toInt(),
            previewPlaceholder = 0xFFE3E7EC.toInt()
        )

        /**
         * Dark glass: a 64% near-black surface with light text. Follows the
         * app's Dark theme so the bar matches the rest of the app.
         */
        val DARK = DashboardColors(
            surface = 0xA3101418.toInt(),
            primaryText = 0xFFF4F6FA.toInt(),
            secondaryText = 0xFFC3CAD6.toInt(),
            separator = 0x33FFFFFF,
            live = 0xFFFF4D52.toInt(),
            danger = 0xFFFF6B6B.toInt(),
            iconBackground = 0xFF2A3140.toInt(),
            previewPlaceholder = 0xFF2A3140.toInt()
        )

        fun forTheme(isDark: Boolean): DashboardColors = if (isDark) DARK else LIGHT
    }
}
