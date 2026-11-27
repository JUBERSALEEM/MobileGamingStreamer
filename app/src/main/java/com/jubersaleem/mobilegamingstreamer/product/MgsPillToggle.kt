package com.jubersaleem.mobilegamingstreamer.product

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

@Composable
fun ArcstreamPillToggle(checked: Boolean, enabled: Boolean, label: String, onCheckedChange: (Boolean) -> Unit) {
    ArcstreamSwitch(checked, enabled, label) { onCheckedChange(!checked) }
}
