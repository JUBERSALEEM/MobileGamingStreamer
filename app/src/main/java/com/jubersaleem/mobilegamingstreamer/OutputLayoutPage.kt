package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.capture.StreamingMode
import com.jubersaleem.mobilegamingstreamer.capture.StreamingSelection
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation
import com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode
import com.jubersaleem.mobilegamingstreamer.product.MgsPillToggle

/**
 * Output Layout: independent per-platform configuration.
 *
 * Each destination owns its own [DestinationProfile] (resolution, fps,
 * orientation, bitrate) plus picture-quality fields that the encoder
 * actually supports (encoder name, I-frame interval via the shared
 * profile, scaling). The pill toggle is the exact [MgsPillToggle] used
 * on the Account dock page — no second switch implementation.
 *
 * Toggle semantics (genuine, via LiveSelection):
 * - OFF: excluded from the GO LIVE output plan.
 * - ON + connected + valid profile: eligible.
 * - ON + disconnected: settings retained, but NOT ready (chip says so).
 */
@Composable
fun OutputLayoutPage(
    destinations: List<OutputLayoutDestination>,
    onBack: () -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onSaveProfile: (String, DestinationProfile) -> Unit,
    streamingMode: StreamingMode = StreamingMode.AUTO,
    onSelectMode: (StreamingMode) -> Unit = {}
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
            eyebrow = "Settings · Output Layout",
            title = "Each platform, its own output",
            subtitle = "Resolution, frame rate, orientation and bitrate are saved per destination. Changing one never touches another."
        )
        ClayOptionGroup(
            title = "Streaming mode",
            options = StreamingMode.entries.map { it.label },
            selected = streamingMode.label,
            onSelect = { label ->
                StreamingMode.entries.firstOrNull { it.label == label }?.let(onSelectMode)
            }
        )
        Text(
            text = modeDescription(streamingMode),
            color = p.muted,
            fontSize = 11.sp,
            lineHeight = 15.sp
        )
        destinations.forEach { dest ->
            OutputLayoutCard(
                dest = dest,
                onToggle = { on -> onToggle(dest.id, on) },
                onSaveProfile = { profile -> onSaveProfile(dest.id, profile) }
            )
        }
        Text(
            text = "OFF excludes a destination from GO LIVE. ON but disconnected keeps saved settings but cannot stream. Audio settings live in the Audio tab.",
            color = p.muted,
            fontSize = 10.sp,
            lineHeight = 14.sp
        )
    }
}

/** One destination as the Output Layout screen sees it. */
data class OutputLayoutDestination(
    val id: String,
    val name: String,
    val initial: String,
    val detail: String,
    val chip: String,
    val chipTone: ClayTone,
    val enabled: Boolean,
    val selectable: Boolean,
    val profile: DestinationProfile,
    /** What the current mode would run for this destination. Null when not computed. */
    val selection: StreamingSelection? = null
)

/** Plain-language description of each mode. Describes behaviour, never codec internals. */
private fun modeDescription(mode: StreamingMode): String = when (mode) {
    StreamingMode.AUTO ->
        "Recommended. Uses the best setting this device advertises, up to each destination's saved values. " +
            "Keeps your frame rate first. Any step-down is shown on the destination card before you go live."
    StreamingMode.HIGH_QUALITY ->
        "Keeps the highest resolution this device advertises, up to your saved values, with the top bitrate " +
            "for that setting. 2K60 is used only when this device advertises it."
    StreamingMode.PERFORMANCE ->
        "Steady pacing: 30 fps and up to 1080p, with a sustainable bitrate. Frame pacing on your device is not measured here."
    StreamingMode.CUSTOM ->
        "Uses exactly the values you saved for each destination. Anything this device cannot run is rejected " +
            "before start, with the closest compatible setting. Your saved values are never rewritten."
}

@Composable
private fun OutputLayoutCard(
    dest: OutputLayoutDestination,
    onToggle: (Boolean) -> Unit,
    onSaveProfile: (DestinationProfile) -> Unit
) {
    val p = LocalMgsPalette.current
    var expanded by remember(dest.id) { mutableStateOf(false) }
    var videoExpanded by remember(dest.id) { mutableStateOf(true) }
    var qualityExpanded by remember(dest.id) { mutableStateOf(false) }
    ClaySurface(shape = RoundedCornerShape(28.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = dest.name,
                        color = p.text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(text = dest.detail, color = p.muted, fontSize = 11.sp)
                    Text(
                        text = dest.profile.label(),
                        color = p.primaryInk,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    dest.selection?.let { sel ->
                        Text(
                            text = sel.summaryLine(),
                            color = p.primaryInk,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 14.sp
                        )
                        Text(text = sel.reason, color = p.muted, fontSize = 10.sp, lineHeight = 14.sp)
                    }
                }
                ClayStatusPill(label = dest.chip, tone = dest.chipTone)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                MgsPillToggle(
                    checked = dest.enabled,
                    onCheckedChange = onToggle,
                    label = dest.name,
                    enabled = dest.selectable
                )
                Column(modifier = Modifier.weight(1f)) {}
                ClayButton(
                    label = if (expanded) "COLLAPSE" else "CONFIGURE",
                    onClick = { expanded = !expanded },
                    style = ClayButtonStyle.Inset,
                    icon = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore
                )
            }
            if (expanded) {
                // Video settings (independent per destination).
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ClaySectionLabel("Video settings")
                    Column(modifier = Modifier.weight(1f)) {}
                    ClayButton(
                        label = if (videoExpanded) "HIDE" else "SHOW",
                        onClick = { videoExpanded = !videoExpanded },
                        style = ClayButtonStyle.Inset
                    )
                }
                if (videoExpanded) {
                    val profile = dest.profile
                    ClayOptionGroup(
                        "Resolution",
                        DestinationProfileRules.QUALITIES,
                        profile.quality,
                        { q -> onSaveProfile(profile.copy(quality = q)) }
                    )
                    ClayOptionGroup(
                        "Frame rate",
                        listOf("30", "60"),
                        profile.fps.toString(),
                        { f -> onSaveProfile(profile.copy(fps = f.toIntOrNull() ?: 30)) },
                        suffix = " FPS"
                    )
                    ClayOptionGroup(
                        "Orientation",
                        listOf("LANDSCAPE", "PORTRAIT"),
                        profile.orientation.name,
                        { o ->
                            onSaveProfile(
                                profile.copy(
                                    orientation = if (o == "PORTRAIT") {
                                        OutputOrientation.PORTRAIT
                                    } else {
                                        OutputOrientation.LANDSCAPE
                                    }
                                )
                            )
                        }
                    )
                    val bitrateKbps = profile.effectiveVideoBitrateKbps()
                    ClayOptionGroup(
                        "Bitrate",
                        listOf("4000", "6000", "8000", "12000", "16000", "20000"),
                        bitrateKbps.toString(),
                        { b -> onSaveProfile(profile.copy(videoBitrateKbps = b.toIntOrNull() ?: 0)) },
                        suffix = " kbps"
                    )
                    ClayOptionGroup(
                        "Scaling",
                        listOf("FIT", "FILL", "CROP"),
                        profile.scaling.name,
                        { s ->
                            onSaveProfile(
                                profile.copy(
                                    scaling = when (s) {
                                        "FILL" -> ScalingMode.FILL
                                        "CROP" -> ScalingMode.CROP
                                        else -> ScalingMode.FIT
                                    }
                                )
                            )
                        }
                    )
                    val dims = profile.dimensions()
                    Text(
                        text = "Output canvas: ${dims.first}×${dims.second} · ${profile.label()}",
                        color = p.muted,
                        fontSize = 10.sp
                    )
                }
                // Picture quality (only encoder-supported fields).
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ClaySectionLabel("Picture quality")
                    Column(modifier = Modifier.weight(1f)) {}
                    ClayButton(
                        label = if (qualityExpanded) "HIDE" else "SHOW",
                        onClick = { qualityExpanded = !qualityExpanded },
                        style = ClayButtonStyle.Inset
                    )
                }
                if (qualityExpanded) {
                    val profile = dest.profile
                    // Encoder name: empty = auto (capability probe). Only
                    // offer auto + the AVC default the engine supports.
                    ClayOptionGroup(
                        "Encoder",
                        listOf("AUTO", "avc"),
                        if (profile.encoderName.isBlank()) "AUTO" else profile.encoderName,
                        { e ->
                            onSaveProfile(
                                profile.copy(
                                    encoderName = if (e == "AUTO") "" else e
                                )
                            )
                        }
                    )
                    Text(
                        text = "AUTO lets the device pick a hardware H.264 encoder. " +
                            "Only H.264/AVC is supported by this engine.",
                        color = p.muted,
                        fontSize = 10.sp,
                        lineHeight = 14.sp
                    )
                }
            }
        }
    }
}
