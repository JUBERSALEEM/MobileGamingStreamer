package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
    onBack: () -> Unit
) {
    val p = LocalMgsPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
            subtitle = "Pick a light or dark base and a surface style. The choices are saved on this device and apply to every card, section and icon."
        )
        ClaySurface(shape = RoundedCornerShape(28.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ClaySectionLabel("Theme")
                ClayOptionGroup(
                    "Mode",
                    listOf("SYSTEM", "LIGHT", "DARK"),
                    mode.name,
                    { v -> onModeChange(ThemeMode.valueOf(v)) }
                )
                ClayOptionGroup(
                    "Surface style",
                    listOf("CLAY", "GLASS", "NEUMORPHISM"),
                    material.name,
                    { v -> onMaterialChange(MgsMaterial.valueOf(v)) }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClaySwatch(p.background, Modifier.weight(1f))
                    ClaySwatch(p.surface, Modifier.weight(1f))
                    ClaySwatch(p.primary, Modifier.weight(1f))
                    ClaySwatch(p.secondary, Modifier.weight(1f))
                    ClaySwatch(p.accent, Modifier.weight(1f))
                }
                Text(
                    text = "Clay: raised, inflated surfaces with a lit top edge. " +
                        "Glass: translucent frosted surfaces over a soft colour field, " +
                        "blurred on Android 12 and newer. " +
                        "Neumorphism: one tone, with soft light and dark shadows. " +
                        "System follows Android's light or dark setting.",
                    color = p.muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
                Text(
                    text = "Current: ${mode.name} · ${material.name}",
                    color = p.text,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
