package com.jubersaleem.mobilegamingstreamer.studio.home

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayDialog
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.scene.SceneExchange

/**
 * K10 import confirmation: what the file holds, what was repaired in
 * flight, and what the store caps will refuse. Nothing merges until
 * IMPORT is tapped — CANCEL (or back) drops the preview untouched.
 */
@Composable
fun ImportPreviewDialog(
    preview: SceneExchange.ImportPreview,
    roomScenes: Int,
    roomSources: Int,
    roomCollections: Int,
    roomThemes: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val p = LocalMgsPalette.current
    val lines = mutableListOf(
        "Scenes: ${preview.scenes.size} • Sources: ${preview.sources.size} • " +
            "Collections: ${preview.collections.size} • Themes: ${preview.themes.size}"
    )
    val overflow = mutableListOf<String>()
    if (preview.scenes.size > roomScenes) {
        overflow.add("${preview.scenes.size - roomScenes} scene(s) won't fit (store full)")
    }
    if (preview.sources.size > roomSources) {
        overflow.add("${preview.sources.size - roomSources} source(s) won't fit (store full)")
    }
    if (preview.collections.size > roomCollections) {
        overflow.add("${preview.collections.size - roomCollections} collection(s) won't fit")
    }
    if (preview.themes.size > roomThemes) {
        overflow.add("${preview.themes.size - roomThemes} theme(s) won't fit")
    }
    if (preview.droppedBlocks > 0) {
        lines.add("${preview.droppedBlocks} corrupt scene block(s) were skipped.")
    }
    if (preview.strippedUris > 0) {
        lines.add("${preview.strippedUris} unsafe media link(s) were removed.")
    }
    if (preview.unknownSections.isNotEmpty()) {
        lines.add("Newer-app sections ignored: ${preview.unknownSections.joinToString()}.")
    }
    lines.add("Imported items get fresh names when yours collide — nothing is overwritten.")
    ClayDialog(
        title = "Import studio file",
        onDismiss = onDismiss,
        confirmLabel = "IMPORT",
        onConfirm = onConfirm
    ) {
        Text(text = lines.joinToString("\n"), color = p.muted, fontSize = 12.compactSp, lineHeight = 18.compactLineSp)
        if (overflow.isNotEmpty()) {
            Text(
                text = overflow.joinToString("\n"),
                color = p.accent,
                fontSize = 12.compactSp,
                lineHeight = 18.compactLineSp
            )
        }
        if (preview.scenes.isNotEmpty()) {
            Text(
                text = "Scenes: " + preview.scenes.take(5).joinToString { it.name } +
                    (if (preview.scenes.size > 5) "…" else ""),
                color = p.muted,
                fontSize = 12.compactSp,
                lineHeight = 18.compactLineSp
            )
        }
    }
}
