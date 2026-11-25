package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Advanced Settings: genuine supported settings only.
 *
 * These are the same controls the Stream workspace already owns
 * (bitrate governor, I-frame interval, visual quality). They live here
 * so the Stream control centre stays compact. Nothing here is a
 * developer-only diagnostic dressed up as a preference.
 */
@Composable
fun AdvancedSettingsPage(
    abrEnabled: Boolean,
    onAbrChange: (Boolean) -> Unit,
    iframeSeconds: String,
    onIframeChange: (String) -> Unit,
    visualModeLabel: String,
    onOpenOutputEngineering: () -> Unit,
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
            eyebrow = "Settings · Advanced",
            title = "Encoder & network",
            subtitle = "Only settings the engine actually honours."
        )
        ClaySurface(shape = RoundedCornerShape(28.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ClaySectionLabel("Bitrate governor")
                ClayToggleRow(
                    title = "Auto-adjust bitrate to the network",
                    description = if (abrEnabled) {
                        "Follows measured throughput below your ceiling."
                    } else {
                        "Locked to your manual bitrate."
                    },
                    checked = abrEnabled,
                    onCheckedChange = onAbrChange
                )
                ClaySectionLabel("I-frame interval")
                ClayOptionGroup(
                    "Keyframes",
                    listOf("1", "2", "3", "4"),
                    iframeSeconds,
                    onIframeChange,
                    suffix = " s"
                )
                Text(
                    text = "Visual quality mode: $visualModeLabel. " +
                        "Full visual controls live in Output Engineering.",
                    color = p.muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
                ClayButton(
                    label = "OPEN OUTPUT ENGINEERING",
                    onClick = onOpenOutputEngineering,
                    style = ClayButtonStyle.Raised,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
