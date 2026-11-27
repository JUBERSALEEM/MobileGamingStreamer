package com.jubersaleem.mobilegamingstreamer.studio.canvas

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

/** Canvas host owns presentation only; gestures/rendering are supplied by the editor bridge. */
@Composable
fun ArcstreamSceneCanvas(aspectRatio: Float, modifier: Modifier = Modifier, renderer: @Composable BoxScope.() -> Unit) {
    require(aspectRatio.isFinite() && aspectRatio > 0f)
    Box(modifier.fillMaxWidth().aspectRatio(aspectRatio).arcstreamSurface(16.dp, 3.dp), content = renderer)
}
