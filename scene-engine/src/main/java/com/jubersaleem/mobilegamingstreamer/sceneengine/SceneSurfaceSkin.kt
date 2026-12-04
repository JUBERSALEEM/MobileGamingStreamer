package com.jubersaleem.mobilegamingstreamer.sceneengine

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape

/** Optional host skin, presentation only. Standalone editor keeps its original engine.
 * The host cannot intercept model changes, gestures, media or programme rendering.
 * Arguments: outline, recessed well, animated press progress.
 */
typealias SceneSurfaceSkin = @Composable (Shape, Boolean, Float) -> Modifier
val LocalSceneSurfaceSkin = staticCompositionLocalOf<SceneSurfaceSkin?> { null }
