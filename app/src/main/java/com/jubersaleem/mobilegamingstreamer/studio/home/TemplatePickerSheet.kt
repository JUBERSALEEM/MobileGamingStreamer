package com.jubersaleem.mobilegamingstreamer.studio.home

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

data class ArcstreamTemplateUi(val id: String, val name: String, val description: String)

@Composable
fun ArcstreamTemplatePicker(templates: List<ArcstreamTemplateUi>, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    ArcstreamDialog("Scene templates", onDismiss) {
        templates.forEach { template ->
            Text(template.description, color = ArcstreamDesign.muted)
            ArcstreamAction(template.name, onClick = { onSelect(template.id) })
        }
        ArcstreamAction("Cancel", onClick = onDismiss)
    }
}
