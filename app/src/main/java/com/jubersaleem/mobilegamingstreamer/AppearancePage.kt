package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
    colorPlateId: String,
    onColorPlateChange: (String) -> Unit,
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
            subtitle = "Dark, Light or System, plus a color plate for the accents. The choice is saved on this device and applies everywhere — app and floating HUD."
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
        ClaySurface(shape = RoundedCornerShape(28.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ClaySectionLabel("Color plate")
                Text(
                    text = "One tap re-colours the accents everywhere — buttons, GO LIVE, the LIVE dot and the floating HUD badge. Surfaces stay clay; statuses stay truthful.",
                    color = p.muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
                ColorPlateRegistry.ALL.forEach { spec ->
                    ColorPlateCard(
                        spec = spec,
                        selected = spec.id == colorPlateId,
                        onClick = { onColorPlateChange(spec.id) }
                    )
                }
                Text(
                    text = "Current plate: ${ColorPlateRegistry.resolve(colorPlateId).label}",
                    color = p.text,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/**
 * One plate as a picker card: three live swatches (primary / accent /
 * HUD badge) drawn from THIS plate in the CURRENT mode, the plate's
 * name and hint, and an ACTIVE pill when selected. The whole card is
 * the tap target.
 */
@Composable
private fun ColorPlateCard(
    spec: ColorPlateSpec,
    selected: Boolean,
    onClick: () -> Unit
) {
    val p = LocalMgsPalette.current
    val dark = p.isDark
    val primary = Color(if (dark) spec.darkPrimary else spec.lightPrimary)
    val accent = Color(if (dark) spec.darkAccent else spec.lightAccent)
    val badge = Color(spec.hudMid)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) p.primarySoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PlateSwatchDot(primary, "Primary ${spec.label}")
            PlateSwatchDot(accent, "Accent ${spec.label}")
            PlateSwatchDot(badge, "HUD badge ${spec.label}")
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = spec.label,
                color = p.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = spec.hint,
                color = p.muted,
                fontSize = 11.sp,
                lineHeight = 14.sp
            )
        }
        if (selected) {
            ClayStatusPill(label = "ACTIVE", tone = ClayTone.Active)
        }
    }
}

/** One swatch circle with a subtle edge so pale plates stay visible. */
@Composable
private fun PlateSwatchDot(color: Color, description: String) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(color)
            .border(1.5.dp, LocalMgsPalette.current.clayEdge, CircleShape)
            .semantics { contentDescription = description }
    )
}
