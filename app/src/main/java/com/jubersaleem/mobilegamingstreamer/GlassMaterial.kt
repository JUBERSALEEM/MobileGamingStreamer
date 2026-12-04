package com.jubersaleem.mobilegamingstreamer

import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.max

/** Dedicated Glass renderer. The platform-neutral GlassEngineSpec supplies the
 * optical recipe. Ambient sampling, translucent colour transmission, sheen and
 * rim are drawn behind sharp content. No Clay dome or Neu ring shadows are used.
 * API 31+ blurs only the app's ambient field, never game pixels/scrolling content.
 * Older Android uses the same unblurred field, tint and highlights as a fallback.
 */
@Composable
internal fun Modifier.glassMaterial(
    palette: MgsPalette,
    shape: Shape,
    fill: Color,
    relief: ClayRelief,
    rank: ClayRank,
    rim: Boolean,
    state: MgsSurfaceState,
    neutralFill: Boolean? = null
): Modifier {
    val isDark = palette.isDark
    val style = LocalMgsStyle.current
    val frostDp = style.frostBlurDp
    val windowSize = LocalWindowInfo.current.containerSize
    // Window position of this surface, read at draw time so a scroll or move redraws the blur.
    val origin = remember { mutableStateOf(Offset.Zero) }
    val blurLayer = rememberGraphicsLayer()
    val insetWell = relief == ClayRelief.Concave
    val pressed = state.pressed.coerceIn(0f, 1f)
    val selected = state.selected
    return this
        .onGloballyPositioned { coords -> origin.value = coords.positionInWindow() }
        .drawWithCache {
            val path = outlinePath(shape.createOutline(size, layoutDirection, this))
            // Frost 0 turns the backdrop blur off; the surface is then clear with its sheen and rim.
            val blur: RenderEffect? = if (Build.VERSION.SDK_INT >= 31 && frostDp > 0f) {
                createGlassBlur(frostDp.dp.toPx())
            } else {
                null
            }
            val action = fill == palette.primary || fill == palette.primaryDeep
            val semantic = fill == palette.success || fill == palette.successDeep ||
                fill == palette.danger || fill == palette.dangerDeep || fill == Color.White
            val neutral = neutralFill ?: (fill == palette.surface || fill == palette.elevated ||
                fill == palette.inset || fill == palette.surfaceDeep)
            val level = when (rank) { ClayRank.Chip -> 0; ClayRank.Control -> 1; ClayRank.Card -> 2 }
            val optics = GlassEngineSpec.resolve(isDark, action || semantic, insetWell, pressed,
                palette.material == MgsMaterial.HYBRID, level)
            val fillAlpha = if (selected && neutral && !isDark) .18f else optics.fillAlpha
            // Neutral plates are luminous rather than grey slabs. Semantic fills retain colour.
            val fillColor = (if (neutral && !isDark) mixColor(Color.White, fill, .64f) else fill).copy(alpha = fillAlpha)
            // Neutral liquid glass takes colour from the aligned ambient field,
            // not a repeated per-control rainbow. Only the primary action is tinted.
            val plateBrush = Brush.verticalGradient(listOf(
                palette.highlight.copy(alpha = optics.plateAlpha),
                palette.highlight.copy(alpha = optics.plateAlpha * .22f)))
            val actionBrush = Brush.verticalGradient(listOf(
                palette.primary.copy(alpha = optics.fillAlpha),
                palette.primaryDeep.copy(alpha = optics.fillAlpha)))
            val softDrop = (4 downTo 1).map { step ->
                Color.Black.copy(alpha = if (isDark) .018f else .005f) to
                    Stroke(width = (step * 2.4f).dp.toPx())
            }
            val sheen = optics.sheenAlpha
            val rimWidth = GlassEngineSpec.RIM_DP.dp.toPx()
            val transmittedColour = Brush.verticalGradient(listOf(
                palette.highlight.copy(alpha = optics.colourTransmission * .35f),
                palette.primarySoft.copy(alpha = optics.colourTransmission * .12f)))
            val rimBrush = Brush.linearGradient(
                colors = listOf(
                    palette.highlight.copy(alpha = minOf(1f, optics.rimAlpha + 0.1f * pressed)),
                    palette.highlight.copy(alpha = .12f),
                    palette.edge.copy(alpha = .24f),
                    palette.highlight.copy(alpha = if (isDark) .28f else .62f)
                ),
                start = Offset.Zero,
                end = Offset(size.width * 0.7f, size.height * 0.7f)
            )
            val selectedRim = palette.highlight.copy(alpha = if (isDark) .65f else .92f)
            val sheenBrush = Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = sheen), Color.Transparent),
                startY = 0f,
                endY = size.height * GlassEngineSpec.SHEEN_EXTENT
            )
            val specularBrush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = sheen * 0.8f), Color.Transparent),
                center = Offset(size.width * GlassEngineSpec.SPECULAR_X, 0f),
                radius = max(size.width, size.height) * GlassEngineSpec.SPECULAR_RADIUS
            )
            val tint = palette.primary.copy(alpha = if (selected && neutral && !isDark) .025f else optics.selectionAlpha)
            val edgeWidth = minOf(GlassEngineSpec.edgeBandDp(level).dp.toPx(), size.minDimension * .18f)
            val innerSize = Size((size.width - edgeWidth * 2).coerceAtLeast(1f),
                (size.height - edgeWidth * 2).coerceAtLeast(1f))
            val innerPath = Path().apply {
                addPath(outlinePath(shape.createOutline(innerSize, layoutDirection, this@drawWithCache)),
                    Offset(edgeWidth, edgeWidth))
            }
            // A narrow iridescent reflection belongs to the curved edge, never the text/body.
            val paneCenter = Offset(size.width / 2f, size.height / 2f)
            val edgeReflection = Brush.sweepGradient(listOf(
                palette.highlight.copy(alpha = .65f),
                Color(0xFF87DCEB).copy(alpha = .18f),
                Color.Transparent,
                Color(0xFFE7A0EA).copy(alpha = .24f),
                palette.highlight.copy(alpha = .65f)), center = paneCenter)
            val canvasSize = Size(windowSize.width.toFloat(), windowSize.height.toFloat())
            onDrawBehind {
                val pos = origin.value
                val w = size.width
                val h = size.height
                if (!insetWell && rank != ClayRank.Chip) {
                    clipPath(path, clipOp = ClipOp.Difference) {
                        translate(top = 5.dp.toPx()) {
                            softDrop.forEach { (colour, stroke) -> drawPath(path, colour, style = stroke) }
                        }
                    }
                }
                if (w >= 1f && h >= 1f) {
                    blurLayer.renderEffect = blur
                    blurLayer.record(this, layoutDirection, IntSize(w.toInt(), h.toInt())) {
                        translate(left = -pos.x, top = -pos.y) {
                            drawMgsRootBackground(palette, canvasSize, style)
                        }
                    }
                    clipPath(path) {
                        drawLayer(blurLayer)
                        if (neutral && !insetWell) {
                            // Magnify only the edge band of the same ambient sample.
                            // Central content and labels are never distorted or blurred.
                            clipPath(innerPath, clipOp = ClipOp.Difference) {
                                scale(GlassEngineSpec.EDGE_REFRACTION_SCALE,
                                    GlassEngineSpec.EDGE_REFRACTION_SCALE, pivot = paneCenter) { drawLayer(blurLayer) }
                            }
                        }
                    }
                }
                if (action) drawPath(path, brush = actionBrush)
                else {
                    if (fillAlpha > 0f) drawPath(path, color = fillColor)
                    if (neutral && optics.plateAlpha > 0f) drawPath(path, brush = plateBrush)
                }
                if (optics.colourTransmission > 0f) drawPath(path, brush = transmittedColour)
                if (selected && tint.alpha > 0f) {
                    drawPath(path, color = tint)
                }
                if (sheen > 0f) {
                    clipPath(path) {
                        drawRect(brush = sheenBrush, size = size)
                        drawRect(brush = specularBrush, size = size)
                    }
                }
                if (neutral && !insetWell) {
                    clipPath(path) {
                        drawPath(innerPath, brush = edgeReflection, style = Stroke(width = .75.dp.toPx()))
                    }
                }
                if (rim) {
                    if (selected) {
                        drawPath(path, color = selectedRim, style = Stroke(width = GlassEngineSpec.SELECTED_RIM_DP.dp.toPx()))
                    } else {
                        drawPath(path, brush = rimBrush, style = Stroke(width = rimWidth))
                    }
                }
            }
        }
}

/**
 * Root background for the active material.
 *
 * Clay and Glass use the vertical wash of the clay theme. Neumorphism is one flat
 * tone, so the shadows define every surface. Glass adds the ambient spots that
 * glass surfaces blur, drawn in the same window coordinates as the blur sample.
 */
fun DrawScope.drawMgsRootBackground(
    palette: MgsPalette,
    canvasSize: Size = size,
    style: MgsStyleSettings = MgsStyleSettings()
) {
    drawStudioBackdrop(palette, canvasSize, style)

    if (style.wallpaper.grid) drawWallpaperGrid(palette, canvasSize)
}

/** Faint line grid for [MgsWallpaper.TACTICAL_GRID]. Decorative, so it is not text ink. */
private fun DrawScope.drawWallpaperGrid(palette: MgsPalette, canvasSize: Size) {
    val step = 48.dp.toPx()
    val line = palette.text.copy(alpha = if (palette.isDark) 0.07f else 0.06f)
    var x = 0f
    while (x <= canvasSize.width) {
        drawLine(color = line, start = Offset(x, 0f), end = Offset(x, canvasSize.height), strokeWidth = 1f)
        x += step
    }
    var y = 0f
    while (y <= canvasSize.height) {
        drawLine(color = line, start = Offset(0f, y), end = Offset(canvasSize.width, y), strokeWidth = 1f)
        y += step
    }
}

@RequiresApi(31)
private fun createGlassBlur(radiusPx: Float): RenderEffect =
    android.graphics.RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP)
        .asComposeRenderEffect()
