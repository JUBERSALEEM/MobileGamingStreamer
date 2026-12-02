package com.jubersaleem.mobilegamingstreamer.studio.components

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.scene.InspectorPolicy

/**
 * R6 survivors of the old layers panels: the shared slider plus
 * the layer geometry ranges the activity clamps against.
 *
 * R8: the ranges are aliases — the single truth lives in
 * [InspectorPolicy], which also owns the display-side clamps and
 * pins every bound with JVM tests. These names stay so older
 * import sites (activity funnel, sheet slider ranges) compile
 * unchanged; the row detail controls themselves moved into the
 * R8 inspector sheet, and the transition demo vocabulary moved
 * next to its only consumer in `studio.live`.
 */
internal const val SCENE_IMAGE_DEFAULT_MAX_WIDTH_PX = 640
internal const val SCENE_LAYER_MAX_MARGIN_UI_PX = InspectorPolicy.MARGIN_MAX_PX
internal const val SCENE_LAYER_MIN_MAX_WIDTH_UI_PX = InspectorPolicy.MAX_WIDTH_MIN_PX
internal const val SCENE_LAYER_MAX_MAX_WIDTH_UI_PX = InspectorPolicy.MAX_WIDTH_MAX_PX

@Composable
internal fun LayerSlider(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit
) {
    val p = LocalMgsPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(2.compactSpace)) {
        Row {
            Text(
                text = label.uppercase(),
                color = p.muted,
                fontSize = 9.compactSp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.1.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueLabel,
                color = p.text,
                fontSize = 11.compactSp,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            steps = steps
        )
    }
}
