package com.jubersaleem.mobilegamingstreamer.studio.layers

import android.graphics.Paint
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayButton
import com.jubersaleem.mobilegamingstreamer.ClayButtonStyle
import com.jubersaleem.mobilegamingstreamer.ClayOptionGroup
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.scene.SceneAnimEasing
import com.jubersaleem.mobilegamingstreamer.scene.SceneAnimPreset
import com.jubersaleem.mobilegamingstreamer.scene.SceneAnimRepeat
import com.jubersaleem.mobilegamingstreamer.scene.SceneImageLoader
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerAnimation
import com.jubersaleem.mobilegamingstreamer.scene.SceneOverlayAnchor
import com.jubersaleem.mobilegamingstreamer.scene.ScenePreviewBoxes
import com.jubersaleem.mobilegamingstreamer.scene.SceneScaleMode
import com.jubersaleem.mobilegamingstreamer.scene.SceneTransitionType
import com.jubersaleem.mobilegamingstreamer.scene.SceneVideoProbe
import com.jubersaleem.mobilegamingstreamer.studio.live.animEasingLabels
import com.jubersaleem.mobilegamingstreamer.studio.live.animPresetLabels
import kotlin.math.roundToInt
internal const val SCENE_IMAGE_DEFAULT_MAX_WIDTH_PX = 640
internal const val SCENE_BORDER_MAX_UI_PX = 64
internal const val SCENE_RADIUS_MAX_UI_PX = 64
internal const val SCENE_SHADOW_MAX_UI_PX = 32
internal const val SCENE_LAYER_MAX_MARGIN_UI_PX = 256
internal const val SCENE_LAYER_MIN_MAX_WIDTH_UI_PX = 320
internal const val SCENE_LAYER_MAX_MAX_WIDTH_UI_PX = 1920

internal val textColorSwatches = listOf(
    0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFFF5252.toInt(), 0xFFFF9800.toInt(),
    0xFFFFEB3B.toInt(), 0xFF4CAF50.toInt(), 0xFF00BCD4.toInt(), 0xFF448AFF.toInt()
)

internal val backgroundSwatches: List<Int?> = listOf(
    null, 0xCC000000.toInt(), 0xB3FFFFFF.toInt(), 0xCCFF5252.toInt(),
    0xCC448AFF.toInt(), 0xCC4CAF50.toInt()
)

internal val borderColorSwatches = listOf(
    0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFFF5252.toInt(), 0xFFFF9800.toInt(),
    0xFFFFEB3B.toInt(), 0xFF4CAF50.toInt(), 0xFF00BCD4.toInt(), 0xFF448AFF.toInt()
)

internal val shadowColorSwatches = listOf(
    0x99000000.toInt(), 0x66000000.toInt(), 0x66FFFFFF.toInt(), 0x99FF5252.toInt()
)

internal val anchorLabels = mapOf(
    SceneOverlayAnchor.TOP_LEFT to "Top left",
    SceneOverlayAnchor.TOP_RIGHT to "Top right",
    SceneOverlayAnchor.BOTTOM_LEFT to "Bottom left",
    SceneOverlayAnchor.BOTTOM_RIGHT to "Bottom right",
    SceneOverlayAnchor.CENTER to "Center"
)

@Composable
internal fun VideoLayerCard(
    videoUri: String?,
    scaleMode: SceneScaleMode,
    onScale: (SceneScaleMode) -> Unit,
    onReplace: () -> Unit,
    sceneLive: Boolean,
    videoPaused: Boolean
) {
    val p = LocalMgsPalette.current
    val context = LocalContext.current
    val poster = remember(videoUri) {
        if (videoUri == null) null
        else SceneVideoProbe.posterBitmap(context, videoUri, 256)?.asImageBitmap()
    }
    val assetLine = remember(videoUri) {
        if (videoUri == null) "No video selected"
        else videoAssetLineFor(context, videoUri)
    }
    val probeOk = remember(videoUri) {
        videoUri != null && SceneVideoProbe.probeSize(context, videoUri) != null
    }
    // Real derived signals only: probe truth + live/paused service
    // state. No live decode happens in the editor, so PLAYING means
    // "the live stream is showing this scene" — labeled as such.
    val badge = when {
        videoUri == null -> "NOT LOADED"
        !probeOk -> "FAILED"
        videoPaused && sceneLive -> "PAUSED"
        sceneLive -> "PLAYING IN LIVE STREAM"
        else -> "READY — PLAYS WHEN THE SCENE IS LIVE"
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = badge, color = p.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Text(text = assetLine, color = p.muted, fontSize = 11.sp)
        Text(
            text = "Poster preview — motion plays in the live stream.",
            color = p.muted,
            fontSize = 11.sp
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (poster != null) {
                Image(
                    bitmap = poster,
                    contentDescription = "Video poster frame",
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, p.clayEdge.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.warning.copy(alpha = 0.14f))
                        .border(1.dp, p.warning.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (videoUri == null) "No video" else "Video unavailable",
                        color = p.text,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            ClayButton(
                label = "REPLACE",
                onClick = onReplace,
                style = ClayButtonStyle.Raised,
                icon = Icons.Rounded.Edit
            )
        }
        ScaleModeRow(selected = scaleMode, onSelect = onScale)
    }
}

/**
 * J2 video asset line: "<W> x <H> px - <M:SS> - <size>" from probe +
 * duration + document bytes. Each piece falls back independently; a
 * fully unprobable asset reports the reason. Never throws.
 */
private fun videoAssetLineFor(context: android.content.Context, videoUri: String): String {
    val dims = try {
        SceneVideoProbe.probeSize(context, videoUri)
    } catch (_: Exception) {
        null
    } ?: return "Video unavailable (moved, renamed, or permission revoked)"
    val duration = try {
        SceneVideoProbe.probeDurationMs(context, videoUri)
    } catch (_: Exception) {
        null
    }
    val durationText = if (duration == null) "length unknown" else formatDuration(duration)
    val bytes = try {
        val uri = android.net.Uri.parse(videoUri)
        if (uri == null) null
        else context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
    } catch (_: Exception) {
        null
    }
    val sizeText = if (bytes == null) "size unknown" else formatBytes(bytes)
    return "${dims.widthPx} x ${dims.heightPx} px - $durationText - $sizeText"
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return if (seconds < 10) "$minutes:0$seconds" else "$minutes:$seconds"
}

internal val transTypeLabels = mapOf(
    SceneTransitionType.CUT to "Cut",
    SceneTransitionType.CROSSFADE to "Crossfade",
    SceneTransitionType.FADE_THROUGH_BLACK to "Fade to black",
    SceneTransitionType.SLIDE_LEFT to "Slide left",
    SceneTransitionType.SLIDE_RIGHT to "Slide right",
    SceneTransitionType.SLIDE_UP to "Slide up",
    SceneTransitionType.SLIDE_DOWN to "Slide down",
    SceneTransitionType.WIPE_LEFT to "Wipe left",
    SceneTransitionType.WIPE_RIGHT to "Wipe right",
    SceneTransitionType.WIPE_UP to "Wipe up",
    SceneTransitionType.WIPE_DOWN to "Wipe down",
    SceneTransitionType.ZOOM_IN to "Zoom in",
    SceneTransitionType.ZOOM_OUT to "Zoom out"
)

/** Simplified demo box: anchor-grid fractions + short label. */
internal data class DemoBox(val x: Float, val y: Float, val w: Float, val h: Float, val label: String)

@Composable
internal fun AnimationSection(
    animation: SceneLayerAnimation?,
    onChange: (SceneLayerAnimation?) -> Unit
) {
    val p = LocalMgsPalette.current
    val current = animation
    fun update(
        preset: SceneAnimPreset = current?.preset ?: SceneAnimPreset.FADE_IN,
        durationMs: Int = current?.durationMs ?: 1000,
        delayMs: Int = current?.delayMs ?: 0,
        repeat: SceneAnimRepeat = current?.repeat ?: SceneAnimRepeat.ONCE,
        easing: SceneAnimEasing = current?.easing ?: SceneAnimEasing.EASE_OUT
    ) {
        onChange(if (preset == SceneAnimPreset.NONE) null
            else SceneLayerAnimation.of(preset, durationMs, delayMs, repeat, easing))
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // 20 presets never fit the single-row ClayOptionGroup: a
        // wrapping row of clay buttons instead (selected = Filled).
        Text(
            text = "ANIMATION",
            color = p.muted,
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.1.sp
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val selectedPreset = current?.preset ?: SceneAnimPreset.NONE
            animPresetLabels.forEach { (preset, label) ->
                ClayButton(
                    label = label,
                    onClick = { update(preset = preset) },
                    style = if (preset == selectedPreset) ClayButtonStyle.Filled
                        else ClayButtonStyle.Raised
                )
            }
        }
        if (current != null) {
            LayerSlider(
                label = "Duration",
                valueLabel = "%.1f s".format(java.util.Locale.US, current.durationMs / 1000f),
                value = (current.durationMs / 1000f).coerceIn(0.1f, 10f),
                range = 0.1f..10f,
                steps = 98,
                onChange = { update(durationMs = (it * 1000f).roundToInt().coerceIn(100, 10000)) }
            )
            LayerSlider(
                label = "Delay",
                valueLabel = "%.1f s".format(java.util.Locale.US, current.delayMs / 1000f),
                value = (current.delayMs / 1000f).coerceIn(0f, 10f),
                range = 0f..10f,
                steps = 99,
                onChange = { update(delayMs = (it * 1000f).roundToInt().coerceIn(0, 10000)) }
            )
            ClayOptionGroup(
                title = "Repeat",
                options = listOf("Once", "Loop"),
                selected = if (current.repeat == SceneAnimRepeat.ONCE) "Once" else "Loop",
                onSelect = { label ->
                    update(repeat = if (label == "Loop") SceneAnimRepeat.LOOP else SceneAnimRepeat.ONCE)
                }
            )
            ClayOptionGroup(
                title = "Easing",
                options = animEasingLabels.values.toList(),
                selected = animEasingLabels.getValue(current.easing),
                onSelect = { label ->
                    update(easing = animEasingLabels.entries.first { it.value == label }.key)
                }
            )
        }
    }
}

/**
 * J1 FIT/FILL selector. FIT is the default (H6 aspect-fit);
 * FILL cover-crops to the full max-width frame. Surfaced only
 * for IMAGE layers, only where the renderer honors it.
 */
@Composable
internal fun ScaleModeRow(selected: SceneScaleMode, onSelect: (SceneScaleMode) -> Unit) {
    val p = LocalMgsPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(text = "Scale", color = p.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        SceneScaleMode.entries.forEach { mode ->
            ClayButton(
                label = mode.name,
                onClick = { onSelect(mode) },
                style = if (mode == selected) ClayButtonStyle.Inset else ClayButtonStyle.Raised
            )
        }
    }
}

@Composable
internal fun ImageLayerThumbnail(imageUri: String?, onReplace: () -> Unit) {
    val p = LocalMgsPalette.current
    val context = LocalContext.current
    val thumb = remember(imageUri) {
        if (imageUri == null) null
        else SceneImageLoader.loadThumbnailBitmap(context.contentResolver, imageUri, 256)?.asImageBitmap()
    }
    // J1 honest asset line: real dimensions + byte size, or the
    // reason when the asset cannot be inspected. Reads are
    // guarded — a revoked/renamed document reports, never throws.
    val assetLine = remember(imageUri) {
        if (imageUri == null) "No image selected"
        else assetLineFor(context, imageUri)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = assetLine, color = p.muted, fontSize = 11.sp)
        Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (thumb != null) {
            Image(
                bitmap = thumb,
                contentDescription = "Image layer thumbnail",
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, p.clayEdge.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            )
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.warning.copy(alpha = 0.14f))
                    .border(1.dp, p.warning.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Image unavailable",
                    color = p.text,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        ClayButton(
            label = "REPLACE",
            onClick = onReplace,
            style = ClayButtonStyle.Raised,
            icon = Icons.Rounded.Edit
        )
        }
    }
}

/**
 * J1 asset inspection line: "<W> x <H> - <size>" from a
 * bounds-only decode plus the document byte size. Every failure
 * mode returns a plain-English reason instead of throwing.
 */
private fun assetLineFor(context: android.content.Context, imageUri: String): String {
    val resolver = context.contentResolver
    val uri = try {
        android.net.Uri.parse(imageUri)
    } catch (_: Exception) {
        return "Unreadable image URI"
    } ?: return "Unreadable image URI"
    val dims = try {
        SceneImageLoader.decodeBounds(resolver, imageUri)
    } catch (_: Exception) {
        null
    } ?: return "Image unavailable (moved, renamed, or permission revoked)"
    val bytes = try {
        resolver.openFileDescriptor(uri, "r")?.use { it.statSize }
    } catch (_: Exception) {
        null
    } ?: return "${dims.widthPx} x ${dims.heightPx} px - size unknown"
    return "${dims.widthPx} x ${dims.heightPx} px - ${formatBytes(bytes)}"
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "%.1f KB".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024) return "%.1f MB".format(mb)
    return "%.2f GB".format(mb / 1024.0)
}

@Composable
internal fun StyleSwatchRow(
    title: String,
    options: List<Int?>,
    selected: Int?,
    onSelect: (Int?) -> Unit
) {
    val p = LocalMgsPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title.uppercase(),
            color = p.muted,
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.1.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { color ->
                val isSelected = color == selected
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .then(
                            if (color == null) Modifier.background(p.warning.copy(alpha = 0.14f))
                            else Modifier.background(Color(color))
                        )
                        .border(
                            if (isSelected) 2.dp else 1.dp,
                            if (isSelected) p.text else p.clayEdge.copy(alpha = 0.6f),
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelect(color) },
                    contentAlignment = Alignment.Center
                ) {
                    if (color == null) {
                        Text(
                            text = "None",
                            color = p.muted,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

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
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row {
            Text(
                text = label.uppercase(),
                color = p.muted,
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.1.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueLabel,
                color = p.text,
                fontSize = 11.sp,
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

/**
 * Local 16:9 composition preview. Measures each layer's text with the
 * same `Paint` settings the renderer uses, places boxes with the real
 * H4 [ScenePreviewBoxes] math on a 1080p reference, and draws real
 * glyphs back-to-front with per-layer alpha. Disabled layers render as
 * ghost outlines (never streamed). Always labeled PREVIEW — NOT LIVE.
 */
/**
 * K3 canvas gestures (editor-only): tap selects (pure front-first
 * hit-test over the resolved quads), single-finger drag moves the
 * hit layer or pans the viewport when it starts on empty canvas,
 * two-finger pinch zooms about its centroid (centroid travel pans).
 * K4: drags starting on the SELECTED layer's handles resize (corners)
 * or rotate (top handle) through the same absolute-write funnel.
 * Layer writes are ABSOLUTE transforms from the gesture-start
 * snapshot (no drift); the activity clamps per field. The loop keys
 * on scene id only and reads boxes/layers via updated-state, so
 * animation recomputes never break a drag mid-stroke.
 */

