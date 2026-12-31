package com.jubersaleem.mobilegamingstreamer

import androidx.compose.runtime.Composable
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Brush

/** Compatibility roles for Settings; values resolve at composition time, never fixed sky ink. */
internal object SettingsThemeTokens {
    val ink @Composable get() = LocalMgsPalette.current.text
    val inkSecondary @Composable get() = LocalMgsPalette.current.muted
    val inkMuted @Composable get() = LocalMgsPalette.current.muted
    val inkFaint @Composable get() = LocalMgsPalette.current.muted
    val sky @Composable get() = LocalMgsPalette.current.primary
    val skyEyebrow @Composable get() = LocalMgsPalette.current.primaryInk
    val rose @Composable get() = LocalMgsPalette.current.danger
    val emerald @Composable get() = LocalMgsPalette.current.success
    val emeraldBadge @Composable get() = LocalMgsPalette.current.successDeep
    val emeraldDot @Composable get() = LocalMgsPalette.current.success
    val amber @Composable get() = LocalMgsPalette.current.warning
    val amberText @Composable get() = LocalMgsPalette.current.warningDeep
    val slateDot @Composable get() = LocalMgsPalette.current.muted
    val soonDot @Composable get() = LocalMgsPalette.current.disabled
    // Transparent overlays let the shared material skin remain visible.
    val raisedBrush @Composable get() = Brush.linearGradient(listOf(
        androidx.compose.ui.graphics.Color.Transparent, androidx.compose.ui.graphics.Color.Transparent))
    val saveBrush @Composable get() = LocalMgsPalette.current.let {
        LocalMgsStyle.current.gradient.balancedBrush(it.primary, it.safePrimaryGradientEnd())
    }
    val signInBrush @Composable get() = saveBrush
    val thumbBrush @Composable get() = LocalMgsPalette.current.let { LocalMgsStyle.current.gradient.brush(listOf(it.highlight, it.elevated)) }
    val brandBrush @Composable get() = saveBrush
    val toggleOnBrush @Composable get() = LocalMgsPalette.current.let { LocalMgsStyle.current.gradient.balancedBrush(it.success, it.successDeep) }
    val sheetBrush @Composable get() = LocalMgsPalette.current.let { LocalMgsStyle.current.gradient.balancedBrush(it.surface, it.surfaceDeep) }
    val scrim @Composable get() = androidx.compose.ui.graphics.Color.Black.copy(alpha = if (LocalMgsPalette.current.isDark) 0.65f else 0.32f)
}

/** Retains old call-site geometry while dispatching to the active material engine. */
internal fun androidx.compose.ui.Modifier.settingsMaterial(
    shape: androidx.compose.ui.graphics.Shape,
    blur: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(12f),
    distance: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(6f)
): androidx.compose.ui.Modifier = this.then(androidx.compose.ui.Modifier.composed {
    clayMaterial(LocalMgsPalette.current, shape, LocalMgsPalette.current.surface)
})
