package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/** Keep Material's range semantics, keyboard and drag handling; skin only the
 * Glass thumb as a circular lens. Existing gain/inspector callbacks are untouched.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StudioMaterialSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    colors: SliderColors,
    modifier: Modifier = Modifier
) {
    val p = LocalMgsPalette.current
    if (p.material == MgsMaterial.GLASS || p.material == MgsMaterial.HYBRID) {
        Slider(value = value, onValueChange = onValueChange, valueRange = valueRange,
            modifier = modifier, colors = colors,
            thumb = {
                Box(Modifier.size(26.dp).clayMaterial(p, CircleShape, p.elevated,
                    rank = ClayRank.Control).clip(CircleShape))
            })
    } else {
        Slider(value = value, onValueChange = onValueChange, valueRange = valueRange,
            modifier = modifier, colors = colors)
    }
}
