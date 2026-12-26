package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Appearance: Dark / Light / System mode, and the surface style that every card,
 * section and icon tile uses (Clay, Glass or Neumorphism).
 *
 * Both choices persist in SharedPreferences. They are applied through [MgsTheme]
 * and [LocalMgsPalette], so switching either one updates every surface at once.
 */
@Composable
fun AppearancePage(
    mode: ThemeMode,
    onModeChange: (ThemeMode) -> Unit,
    material: MgsMaterial,
    onMaterialChange: (MgsMaterial) -> Unit,
    studio: StudioPalette,
    onStudioChange: (StudioPalette) -> Unit,
    style: MgsStyleSettings = MgsStyleSettings(),
    onStyleChange: (MgsStyleSettings) -> Unit = {},
    onBack: () -> Unit
) {
    val p = LocalMgsPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(12.compactSpace)) {
        ClayButton(
            label = "BACK TO SETTINGS",
            onClick = onBack,
            style = ClayButtonStyle.Raised,
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            modifier = Modifier.fillMaxWidth()
        )
        ClayPageHeader(
            eyebrow = "Settings · Appearance",
            title = "Theme engine, your way",
            subtitle = "Pick a light or dark base and a surface style. The choice is saved on this device and applies to every card, section, icon, button and field.",
            accent = ClayAccent.Secondary
        )
        ClaySurface(shape = RoundedCornerShape(28.compactCorner), pigment = ClayPigment.forCard(0)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.compactSpace),
                verticalArrangement = Arrangement.spacedBy(10.compactSpace)
            ) {
                ClaySectionLabel("Theme", tone = ClayTone.Active)
                InspectorSlider(
                    label = "Pastel plate richness", valueText = "${(style.plateRichness * 100).toInt()}%",
                    value = style.plateRichness, range = 0f..1f,
                    onChange = { onStyleChange(style.copy(plateRichness = it)) }
                )
                ClayOptionGroup(
                    "Gradient direction", MgsGradient.values().map { it.label }, style.gradient.label,
                    { label -> onStyleChange(style.copy(gradient = MgsGradient.values().first { it.label == label })) }
                )
                ClayOptionGroup(
                    "Mode",
                    listOf("SYSTEM", "LIGHT", "DARK"),
                    mode.name,
                    { v -> onModeChange(ThemeMode.valueOf(v)) }
                )
                ClayOptionGroup(
                    "Surface style",
                    listOf("CLAY", "GLASS", "NEUMORPHISM", "HYBRID"),
                    material.name,
                    { v -> onMaterialChange(MgsMaterial.valueOf(v)) }
                )
                ClayOptionGroup(
                    "Colour theme",
                    StudioPalette.values().map { it.label },
                    studio.label,
                    { v -> onStudioChange(StudioPalette.fromLabel(v)) }
                )
                ClayOptionGroup(
                    "Wallpaper",
                    MgsWallpaper.labels(),
                    style.wallpaper.label,
                    { v -> onStyleChange(style.copy(wallpaper = MgsWallpaper.fromLabel(v))) }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.compactSpace)) {
                    ClaySwatch(p.background, Modifier.weight(1f))
                    ClaySwatch(p.surface, Modifier.weight(1f))
                    ClaySwatch(p.primary, Modifier.weight(1f))
                    ClaySwatch(p.secondary, Modifier.weight(1f))
                    ClaySwatch(p.accent, Modifier.weight(1f))
                }
                val glassControls = material == MgsMaterial.GLASS || material == MgsMaterial.HYBRID
                if (glassControls || material == MgsMaterial.NEUMORPHISM) {
                    ClaySectionLabel("Material controls", tone = ClayTone.Info)
                    if (glassControls) {
                InspectorSlider(
                    label = "Frost blur",
                    valueText = "${style.frostBlurDp.toInt()} dp",
                    value = style.frostBlurDp,
                    range = MgsStyleSettings.FROST_MIN..MgsStyleSettings.FROST_MAX,
                    onChange = { onStyleChange(style.copy(frostBlurDp = it)) }
                )
                    }
                    if (material == MgsMaterial.NEUMORPHISM) {
                InspectorSlider(
                    label = "Neumorphic extrusion",
                    valueText = "${(style.neuExtrude * 100f).toInt()}%",
                    value = style.neuExtrude,
                    range = MgsStyleSettings.EXTRUDE_MIN..MgsStyleSettings.EXTRUDE_MAX,
                    onChange = { onStyleChange(style.copy(neuExtrude = it)) }
                )
                    }
                ClayButton(
                    label = "RESET INSPECTOR",
                    onClick = {
                        val defaults = MgsStyleSettings()
                        onStyleChange(
                            style.copy(frostBlurDp = defaults.frostBlurDp, neuExtrude = defaults.neuExtrude)
                        )
                    },
                    style = ClayButtonStyle.Raised,
                    modifier = Modifier.fillMaxWidth()
                )
                }
                ClaySectionLabel("Surface states", tone = ClayTone.Warning)
                Row(horizontalArrangement = Arrangement.spacedBy(8.compactSpace)) {
                    MgsStatePreview("REST", MgsSurfaceState.REST, Modifier.weight(1f))
                    MgsStatePreview("PRESSED", MgsSurfaceState(pressed = 1f), Modifier.weight(1f))
                    MgsStatePreview("SELECTED", MgsSurfaceState(selected = true), Modifier.weight(1f))
                    MgsStatePreview("FOCUSED", MgsSurfaceState(focused = true), Modifier.weight(1f))
                }
                Text(
                    text = "Clay: raised, inflated surfaces with a lit top edge. " +
                        "Glass: fully clear surfaces over a soft colour field, " +
                        "frosted by blur on Android 12 and newer. " +
                        "Hybrid: a blurred, mostly opaque surface with the glass edge. " +
                        "Neumorphism: one tone, with soft light and dark shadows. " +
                        "Every colour family follows Dark, Light or System. " +
                        "Light palettes use rich pastel surfaces and dark readable ink. " +
                        "System follows Android's light or dark setting.",
                    color = p.muted,
                    fontSize = 11.compactSp,
                    lineHeight = 16.compactLineSp
                )
                Text(
                    text = "Current: ${mode.name} · ${material.name}",
                    color = p.text,
                    fontSize = 12.compactSp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/** One labelled slider with its current value, for the Appearance inspector. */
@Composable
private fun InspectorSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    val p = LocalMgsPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(2.compactSpace)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                color = p.text,
                fontSize = 12.compactSp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Text(text = valueText, color = p.muted, fontSize = 12.compactSp)
        }
        StudioMaterialSlider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = p.accent,
                activeTrackColor = p.accent,
                inactiveTrackColor = p.muted
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** One surface in a fixed interaction state, so the style can be judged before it is used. */
@Composable
private fun MgsStatePreview(label: String, state: MgsSurfaceState, modifier: Modifier) {
    val p = LocalMgsPalette.current
    val shape = RoundedCornerShape(18.compactCorner)
    Column(
        modifier = modifier
            .then(clayRaisedModifier(shape, ClayDepth.Subtle, state))
            .padding(vertical = 14.compactSpace, horizontal = 6.compactSpace),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.compactSpace)
    ) {
        Text(text = label, color = p.text, fontSize = 9.compactSp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}
