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
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.max

/**
 * Glass surface: a blurred copy of the ambient backdrop, with light on the edges.
 * The surface is fully clear (GlassTokens.fillAlpha is 0), like iOS Liquid Glass.
 *
 * Layers, back to front:
 *  1. backdrop blur (API 31+): a RenderEffect layer that redraws the root backdrop
 *     at this surface's window position, so the blur samples the same field the
 *     root shows, not the card's own content. Below API 31 this layer is skipped,
 *     and the surface is clear with only the sheen and rim.
 *  2. fill: zero by default. The fill is drawn only if a token sets it above zero.
 *  3. selected: accent tint (light mode only, see GlassTokens).
 *  4. sheen and specular highlight, light mode only, dimmed while pressed.
 *  5. rim: a gradient edge that catches light top-left and fades bottom-right.
 *     Selected surfaces get a solid accent rim instead.
 *
 * Limits, recorded in docs/THEME_ENGINE.md: the blur samples the static ambient
 * field, not content that scrolls behind the card. A surface inside a separate
 * window (dialog, sheet) samples that window's ambient field.
 *
 * Drawn in drawWithCache, behind the content, so text is never inside the effect.
 */
@Composable
internal fun Modifier.glassMaterial(
    palette: MgsPalette,
    shape: Shape,
    fill: Color,
    relief: ClayRelief,
    rank: ClayRank,
    rim: Boolean,
    state: MgsSurfaceState
): Modifier {
    val isDark = palette.isDark
    val recipe = MgsStyleEngine.recipe(palette)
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
            val fillAlpha = when {
                palette.material == MgsMaterial.HYBRID -> GlassTokens.HYBRID_FILL_ALPHA
                insetWell -> GlassTokens.WELL_ALPHA
                else -> GlassTokens.fillAlpha(rank, isDark)
            }
            val fillColor = fill.copy(alpha = fillAlpha)
            val sheen = recipe.glassSheenAlpha * GlassTokens.pressedSheenScale(pressed)
            val rimWidth = 1.dp.toPx()
            val rimBrush = Brush.linearGradient(
                colors = listOf(
                    palette.highlight.copy(alpha = minOf(1f, GlassTokens.rimAlpha(isDark) + 0.1f * pressed)),
                    palette.edge.copy(alpha = 0.12f)
                ),
                start = Offset.Zero,
                end = Offset(size.width * 0.7f, size.height * 0.7f)
            )
            val selectedRim = recipe.accent.copy(alpha = 0.9f)
            val sheenBrush = Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = sheen), Color.Transparent),
                startY = 0f,
                endY = size.height * 0.55f
            )
            val specularBrush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = sheen * 0.8f), Color.Transparent),
                center = Offset(size.width * 0.2f, 0f),
                radius = max(size.width, size.height) * 0.6f
            )
            val tint = recipe.glassSelectedTint
            val canvasSize = Size(windowSize.width.toFloat(), windowSize.height.toFloat())
            onDrawBehind {
                val pos = origin.value
                val w = size.width
                val h = size.height
                if (blur != null && w >= 1f && h >= 1f) {
                    blurLayer.renderEffect = blur
                    blurLayer.record(this, layoutDirection, IntSize(w.toInt(), h.toInt())) {
                        // Re-draw the root backdrop shifted so this surface's window area lines up.
                        translate(left = -pos.x, top = -pos.y) {
                            drawMgsRootBackground(palette, canvasSize, style)
                        }
                    }
                    clipPath(path) { drawLayer(blurLayer) }
                }
                if (fillAlpha > 0f) drawPath(path, color = fillColor)
                if (selected && tint.alpha > 0f) {
                    drawPath(path, color = tint)
                }
                if (sheen > 0f) {
                    clipPath(path) {
                        drawRect(brush = sheenBrush, size = size)
                        drawRect(brush = specularBrush, size = size)
                    }
                }
                if (rim) {
                    if (selected) {
                        drawPath(path, color = selectedRim, style = Stroke(width = MgsStyleEngine.SELECTED_BORDER_DP.dp.toPx()))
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
    when (palette.material) {
        MgsMaterial.NEUMORPHISM -> drawRect(color = palette.background, size = canvasSize)
        MgsMaterial.CLAY -> drawRect(
            brush = Brush.verticalGradient(listOf(palette.background, palette.surfaceDeep)),
            size = canvasSize
        )
        MgsMaterial.GLASS, MgsMaterial.HYBRID -> {
            drawRect(
                brush = Brush.verticalGradient(listOf(palette.background, palette.surfaceDeep)),
                size = canvasSize
            )
            val alpha = GlassTokens.spotAlpha(palette.isDark)
            val wallpaper = style.wallpaper
            val spots = if (wallpaper.spots) GlassTokens.SPOTS else emptyList()
            for (spot in spots) {
                val tint = when (spot.role) {
                    GlassSpotRole.PRIMARY -> palette.primary
                    GlassSpotRole.ACCENT -> palette.accent
                    GlassSpotRole.SECONDARY -> palette.secondary
                }
                val center = Offset(canvasSize.width * spot.fx, canvasSize.height * spot.fy)
                val radius = max(canvasSize.width, canvasSize.height) * spot.radiusFrac * wallpaper.spotRadiusScale
                // Fade the tint to its own colour at zero alpha, not to black, so no dark fringe.
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(tint.copy(alpha = alpha), tint.copy(alpha = 0f)),
                        center = center,
                        radius = radius
                    ),
                    radius = radius,
                    center = center
                )
            }
        }
    }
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
