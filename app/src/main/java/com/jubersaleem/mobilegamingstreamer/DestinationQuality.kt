package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.capture.StreamingSelection
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation
import com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode

/**
 * One destination's quality profile editor (redesign phase 3): the video
 * settings + picture-quality groups that used to live only on the Output
 * Layout page, now embedded in each destination's setup sheet. Saving
 * writes that destination's own profile — changing one destination never
 * touches another.
 */
@Composable
fun DestinationQualityEditor(
    dest: OutputLayoutDestination,
    onSaveProfile: (DestinationProfile) -> Unit
) {
    val p = LocalMgsPalette.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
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
        // Encoder name: empty = auto (capability probe). Only offer auto +
        // the AVC default the engine supports.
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
        val dims = profile.dimensions()
        Text(
            text = "Output canvas: ${dims.first}×${dims.second} · ${profile.label()}",
            color = p.muted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Normal
        )
    }
}

/** One destination as the quality editors see it (page retired in phase 4). */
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
