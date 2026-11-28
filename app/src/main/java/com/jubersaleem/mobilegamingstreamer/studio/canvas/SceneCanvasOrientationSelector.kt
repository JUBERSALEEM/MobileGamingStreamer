package com.jubersaleem.mobilegamingstreamer.studio.canvas

import androidx.compose.runtime.Composable
import com.jubersaleem.mobilegamingstreamer.ClayOptionGroup
import com.jubersaleem.mobilegamingstreamer.scene.SceneDesignOrientation

/**
 * R3 explicit Portrait/Landscape selector, rendered directly above
 * the canvas. R1–R3 flips the existing single-layout design flag
 * (the same flag the old page toggled); R4/K6 makes each
 * orientation carry its own independent layout.
 */
@Composable
fun SceneCanvasOrientationSelector(
    selected: SceneDesignOrientation,
    onSelect: (SceneDesignOrientation) -> Unit
) {
    ClayOptionGroup(
        title = "Orientation",
        options = listOf("Portrait", "Landscape"),
        selected = if (selected == SceneDesignOrientation.PORTRAIT) "Portrait" else "Landscape",
        onSelect = { label ->
            onSelect(
                if (label == "Portrait") SceneDesignOrientation.PORTRAIT
                else SceneDesignOrientation.LANDSCAPE
            )
        }
    )
}
