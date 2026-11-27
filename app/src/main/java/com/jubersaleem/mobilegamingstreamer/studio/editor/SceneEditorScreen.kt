package com.jubersaleem.mobilegamingstreamer.studio.editor

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

/** Slot-based editor keeps the GL compositor and scene selection outside presentation. */
@Composable
fun ArcstreamSceneEditorScreen(topBar: @Composable () -> Unit, canvas: @Composable () -> Unit, toolbar: @Composable () -> Unit, inspector: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        topBar()
        Box(Modifier.weight(1f).fillMaxWidth()) { canvas() }
        toolbar()
        inspector()
    }
}
