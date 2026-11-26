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
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Settings › Advanced: the detailed stream settings and overlay controls.
 *
 * The detailed section is hosted through one slot, so each control has one
 * home: the simple page (Stream › Video quality) shows the basics and this
 * page shows the rest.
 */
@Composable
fun AdvancedSettingsPage(
    onBack: () -> Unit,
    floatingControlsAvailable: Boolean = false,
    onEnableFloatingControls: () -> Unit = {},
    /** The detailed stream settings (orientation, bitrate, per-output profiles). */
    streamSettings: (@Composable () -> Unit)? = null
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
            title = "Advanced",
            subtitle = "Detailed video and per-output settings. Most people never need these."
        )
        streamSettings?.invoke()
        // The overlay is started only from here or after GO LIVE. This page is
        // reachable from Settings; the old Tools tab is no longer in the nav.
        ClaySurface(shape = RoundedCornerShape(28.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        ClaySectionLabel("Floating controls")
                        Text(
                            text = "Broadcast overlay",
                            color = p.text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    ClayStatusPill(
                        label = if (floatingControlsAvailable) "READY" else "PERMISSION NEEDED",
                        tone = if (floatingControlsAvailable) ClayTone.Active else ClayTone.Warning
                    )
                }
                Text(
                    text = "Optional: allow Display over other apps. Streaming does not depend on " +
                        "this permission; the small control bubble appears after video is actually " +
                        "being sent.",
                    color = p.muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
                ClayButton(
                    label = if (floatingControlsAvailable) "SHOW FLOATING CONTROLS" else "ENABLE FLOATING CONTROLS",
                    onClick = onEnableFloatingControls,
                    style = ClayButtonStyle.Raised,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
