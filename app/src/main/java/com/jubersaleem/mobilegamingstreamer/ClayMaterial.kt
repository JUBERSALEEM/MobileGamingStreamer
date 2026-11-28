package com.jubersaleem.mobilegamingstreamer

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Convex: a raised, inflated lump. Concave: a pressed well (ProGlass Relief.Inset). */
enum class ClayRelief { Convex, Concave }

/**
 * ProGlass ClayRank. Chip and Control use the control shadows and a compact bevel.
 * Card uses the card shadows and the full bevel.
 */
enum class ClayRank { Chip, Control, Card }

/**
 * Native Clay material for Compose, from ProGlassAutomation 3.0 ClaySurface and
 * ClayChrome. Pure maths is in ClayLighting.kt.
 *
 * Drawn in `onDrawBehind`, so it sits behind the content as a sibling layer:
 * text is never inside the shadow. Layers, back to front:
 *  1. ambient lift (no offset) and the rank's drop shadow, from the ProGlass
 *     DropShadowEffect tokens. Blur is approximated with Paint shadow layers.
 *  2. the flat fill.
 *  3. the nine-slice bevel (light top-left, shade bottom-right, or inverted for
 *     Concave), clipped to the rounded outline.
 *  4. the rim, at the token rim opacity, clipped inside the outline.
 *
 * Fill must be opaque, as in ProGlass (the bevel is only drawn for opaque fills).
 * [drop] = false gives a flat well or an unshadowed surface. [lift] uses the
 * lifted drop shadow (ProGlass ClayLiftShadow).
 */
@Composable
fun Modifier.clayMaterial(
    palette: MgsPalette,
    shape: Shape,
    fill: Color,
    relief: ClayRelief = ClayRelief.Convex,
    rank: ClayRank = ClayRank.Card,
    lift: Boolean = false,
    drop: Boolean = true,
    rim: Boolean = true,
    state: MgsSurfaceState = MgsSurfaceState.REST
): Modifier {
    val style = LocalMgsStyle.current
    val surface = when (palette.material) {
        MgsMaterial.CLAY -> clayMaterialDrawn(palette, shape, fill, relief, rank, lift, drop, rim)
        MgsMaterial.GLASS -> glassMaterial(palette, shape, fill, relief, rank, rim, state)
        MgsMaterial.HYBRID -> glassMaterial(palette, shape, fill, relief, rank, rim, state)
        MgsMaterial.NEUMORPHISM -> neumorphicMaterial(
            palette, shape, fill, relief, rank, lift, drop, rim, state, style.neuExtrude
        )
    }
    return surface.mgsFocusRing(palette, shape, state)
}

private fun Modifier.clayMaterialDrawn(
    palette: MgsPalette,
    shape: Shape,
    fill: Color,
    relief: ClayRelief,
    rank: ClayRank,
    lift: Boolean,
    drop: Boolean,
    rim: Boolean
): Modifier {
    val tokens = palette.clay
    val fillArgb = fill.toArgb()
    return this.drawWithCache {
        val density = this.density.toDouble()
        val width = size.width.toDouble()
        val height = size.height.toDouble()
        val radiiDp = outlineRadiiPx(shape.createOutline(size, layoutDirection, this))
        val radii = ClayMath.normalizeRadii(width, height, radiiDp, ClayGeometryLimitDp * density)

        val insetDp = when (rank) {
            ClayRank.Chip -> tokens.insetChip
            ClayRank.Control -> tokens.insetControl
            ClayRank.Card -> tokens.insetCard
        }
        val material = ClayMaterialSettings(
            fill = fillArgb,
            shadow = tokens.shadeColor,
            bevelWidth = min(insetDp, ClayBevelCapDp) * density,
            lightAngle = tokens.lightAngle,
            lightElevation = tokens.lightElevation,
            highlight = tokens.highlight,
            shade = tokens.shade,
            gloss = tokens.gloss,
            glossFocus = tokens.glossFocus,
            curvature = tokens.curvature,
            balanced = false,
            recessed = relief == ClayRelief.Concave
        )
        val patches = ClayBevel.patches(width, height, radii, material, ClayGeometryLimitDp * density)
        val bitmaps = patches.map { patch ->
            BevelBitmap(
                rect = RectF(
                    patch.left.toFloat(),
                    patch.top.toFloat(),
                    (patch.left + patch.width).toFloat(),
                    (patch.top + patch.height).toFloat()
                ),
                bitmap = Bitmap.createBitmap(
                    patch.pixels, patch.pixelWidth, patch.pixelHeight, Bitmap.Config.ARGB_8888
                )
            )
        }

        val path = Path().apply {
            addRoundRect(
                RectF(0f, 0f, size.width, size.height),
                floatArrayOf(
                    radii[0].toFloat(), radii[0].toFloat(),
                    radii[1].toFloat(), radii[1].toFloat(),
                    radii[2].toFloat(), radii[2].toFloat(),
                    radii[3].toFloat(), radii[3].toFloat()
                ),
                Path.Direction.CW
            )
        }

        val shadowPaints: List<Paint> = if (!drop) emptyList() else {
            val ambient = if (rank == ClayRank.Card) tokens.cardAmbient else tokens.controlAmbient
            val dropLayer = when {
                lift -> tokens.liftShadow
                rank == ClayRank.Card -> tokens.cardShadow
                else -> tokens.controlShadow
            }
            listOf(ambient, dropLayer).map { layer -> shadowPaint(layer, tokens.shadowColor, fillArgb, density) }
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = fillArgb
        }
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            // ProGlass draws the rim at LineWidth * 2 and clips it, so one px shows inside.
            strokeWidth = (tokens.lineWidth * 2 * density).toFloat()
            val alpha = (tokens.rimOpacity * 255).toInt().coerceIn(0, 255)
            color = (alpha shl 24) or (tokens.edgeColor and 0xFFFFFF)
        }

        onDrawBehind {
            val canvas = drawContext.canvas.nativeCanvas
            for (paint in shadowPaints) canvas.drawPath(path, paint)
            canvas.drawPath(path, fillPaint)
            canvas.save()
            canvas.clipPath(path)
            for (bevel in bitmaps) canvas.drawBitmap(bevel.bitmap, null, bevel.rect, null)
            if (rim && tokens.rimOpacity > 0.0) canvas.drawPath(path, rimPaint)
            canvas.restore()
        }
    }
}

/** ProGlass ClayGeometry.Normalize caps every radius at 40 DIP. */
private const val ClayGeometryLimitDp = 40.0

/** ProGlass ClayBevelRenderer clamps the bevel width to 24 DIP. */
private const val ClayBevelCapDp = 24.0

private class BevelBitmap(val rect: RectF, val bitmap: Bitmap)

/** Reads per-corner radii in px from a shape's outline. Non-rounded outlines get square corners. */
private fun outlineRadiiPx(outline: Outline): DoubleArray = when (outline) {
    is Outline.Rounded -> {
        val rr = outline.roundRect
        doubleArrayOf(
            rr.topLeftCornerRadius.x.toDouble(),
            rr.topRightCornerRadius.x.toDouble(),
            rr.bottomRightCornerRadius.x.toDouble(),
            rr.bottomLeftCornerRadius.x.toDouble()
        )
    }
    else -> DoubleArray(4)
}

/**
 * One drop or ambient layer. The offset follows the WPF DropShadowEffect
 * direction convention: 315 degrees is down and to the right, which matches the
 * ProGlass margins. The blur is an approximation of WPF's BlurRadius.
 */
private fun shadowPaint(layer: ClayShadowLayer, shadowRgb: Int, fillArgb: Int, density: Double): Paint {
    val radians = layer.directionDeg * PI / 180
    val dx = layer.depthDp * density * cos(radians)
    val dy = -layer.depthDp * density * sin(radians)
    val alpha = (layer.opacity * 255).toInt().coerceIn(0, 255)
    val shadowColor = (alpha shl 24) or (shadowRgb and 0xFFFFFF)
    return Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fillArgb
        setShadowLayer(
            (layer.blurDp * density).toFloat().coerceAtLeast(0.1f),
            dx.toFloat(),
            dy.toFloat(),
            shadowColor
        )
    }
}
