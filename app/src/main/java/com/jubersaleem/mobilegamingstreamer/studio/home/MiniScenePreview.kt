package com.jubersaleem.mobilegamingstreamer.studio.home

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

/** Actual scene renderer is passed in by the compositor bridge; never sample artwork. */
@Composable
fun ArcstreamMiniScenePreview(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).arcstreamSurface(16.dp, 3.dp)) { content() }
}
