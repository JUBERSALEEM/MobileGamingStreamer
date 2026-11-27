package com.jubersaleem.mobilegamingstreamer.studio.home

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

data class ArcstreamCollectionUi(val id: String, val name: String)

@Composable
fun ArcstreamCollectionSelector(collections: List<ArcstreamCollectionUi>, selectedId: String?, onSelect: (String) -> Unit, onCreate: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        collections.forEach { collection ->
            ArcstreamAction((if (collection.id == selectedId) "✓ " else "") + collection.name, onClick = { onSelect(collection.id) })
        }
        ArcstreamAction("New collection", onClick = onCreate)
    }
}
