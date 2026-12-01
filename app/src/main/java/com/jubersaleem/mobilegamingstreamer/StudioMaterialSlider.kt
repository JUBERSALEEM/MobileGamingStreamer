package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp

/** Native Slider owns touch, range, keyboard and accessibility. Only its visual parts are replaced. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StudioMaterialSlider(
    value: Float, onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>, colors: SliderColors,
    modifier: Modifier = Modifier
) {
    val p = LocalMgsPalette.current
    val fraction = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start).coerceAtLeast(.0001f))
        .coerceIn(0f, 1f)
    Slider(value = value, onValueChange = onValueChange, valueRange = valueRange,
        modifier = modifier, colors = colors,
        thumb = {
            Box(Modifier.size(24.dp).clayMaterial(p, CircleShape,
                if (p.material == MgsMaterial.GLASS || p.material == MgsMaterial.HYBRID) p.elevated else p.primary,
                rank = ClayRank.Chip).clip(CircleShape))
        },
        track = {
            Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                val radius = CornerRadius(size.height / 2f)
                drawRoundRect(p.primary.copy(alpha = .16f), cornerRadius = radius)
                drawRoundRect(p.primary.copy(alpha = .58f), size = Size(size.width * fraction, size.height), cornerRadius = radius)
            }
        })
}
