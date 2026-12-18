package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.destinations.NeuSettingsPresenter
import com.jubersaleem.mobilegamingstreamer.destinations.RtmpProviderResolver

/** Configuration shortcuts only: never creates an account or invents a stream key. */
@Composable
internal fun RtmpPlatformPicker(onPick: (NeuSettingsPresenter.RtmpPreset) -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.compactSpace)
    ) {
        NeuSettingsPresenter.PRESETS.filter { it.available }.forEach { preset ->
            ClayButton(
                label = preset.label,
                onClick = { onPick(preset) },
                style = ClayButtonStyle.Raised,
                leadingContent = {
                    ProviderMark(
                        RtmpProviderResolver.forPreset(preset.id, preset.serverUrl),
                        size = 20.dp
                    )
                }
            )
        }
    }
}
