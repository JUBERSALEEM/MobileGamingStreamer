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
 * Appearance: persistent Dark / Light / System theme selector.
 *
 * Both Claymorphism palettes are complete (surfaces, shadows, highlights,
 * status colours, contrast). Switching updates the whole app via
 * [MgsTheme] + [LocalMgsPalette]; the choice persists in SharedPreferences.
 */
@Composable
fun AppearancePage(
    mode: ThemeMode,
    onModeChange: (ThemeMode) -> Unit,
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
            title = "Claymorphism, your way",
            subtitle = "Dark, Light or System. The choice is saved on this device and applies everywhere."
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
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClaySwatch(ClayPalette.background, Modifier.weight(1f))
                    ClaySwatch(ClayPalette.surface, Modifier.weight(1f))
                    ClaySwatch(ClayPalette.primary, Modifier.weight(1f))
                    ClaySwatch(ClayPalette.secondary, Modifier.weight(1f))
                    ClaySwatch(ClayPalette.accent, Modifier.weight(1f))
                }
                Text(
                    text = "Light: soft raised surfaces on a pale clay ground. " +
                        "Dark: deep graphite clay with lit top edges. " +
                        "System follows Android's theme.",
                    color = p.muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
                Text(
                    text = "Current: ${mode.name}",
                    color = p.text,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
