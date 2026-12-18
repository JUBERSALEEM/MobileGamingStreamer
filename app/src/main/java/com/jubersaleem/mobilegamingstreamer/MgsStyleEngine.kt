package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp

/**
 * Interaction state a surface renders with.
 *
 * [pressed] is an animated fraction in 0..1, so a neumorphic surface can cross-fade
 * from raised to pressed in step with the finger. [selected] puts a neumorphic
 * surface into its well and gives glass an accent rim. [focused] draws the
 * keyboard-visible focus ring for every style.
 *
 * Clay components keep their own press handling; selected neutral surfaces add a
 * restrained accent wash and edge so the selected state is as clear as Glass and Neu.
 */
data class MgsSurfaceState(
    val pressed: Float = 0f,
    val selected: Boolean = false,
    val focused: Boolean = false
) {
    /**
     * Neumorphic depth: 0 raised, 1 pressed-in. A selected surface is held in its
     * well, as in the switch and segmented-control pattern.
     */
    val depth: Float
        get() = if (selected) 1f else pressed.coerceIn(0f, 1f)

    companion object {
        val REST = MgsSurfaceState()
    }
}

/**
 * Semantic layer of the theme engine. A recipe is the set of colours and widths a
 * material draws with, derived from the active palette. Components and materials
 * read recipes, never raw palette fields, so a change to the palette or to a
 * token flows through every surface.
 *
 * Layers: primitives (MgsPalette and the *Tokens objects) feed this recipe, and
 * the recipe feeds the material drawing code.
 */
data class MgsRecipe(
    val accent: Color,
    val focusRing: Color,
    val focusWidthDp: Float,
    val hybridBorder: Color,
    val glassSheenAlpha: Float,
    val glassSelectedTint: Color
)

object MgsStyleEngine {
    /** Keyboard focus ring width. Visible at 2dp on every material. */
    const val FOCUS_WIDTH_DP = 2f

    /** Border width for a neumorphic surface, and for the selected accent border. */
    const val HYBRID_BORDER_DP = 1f
    const val SELECTED_BORDER_DP = 1.5f

    fun recipe(palette: MgsPalette): MgsRecipe = MgsRecipe(
        accent = palette.primary,
        focusRing = palette.primary,
        focusWidthDp = FOCUS_WIDTH_DP,
        hybridBorder = palette.clayShadow.copy(alpha = NeuTokens.hybridBorderAlpha(palette.isDark)),
        glassSheenAlpha = GlassTokens.sheenAlpha(palette.isDark),
        glassSelectedTint = palette.primary.copy(alpha = GlassTokens.selectedTintAlpha(palette.isDark))
    )
}

/** Outline of a shape as a Compose path, shared by every material. */
internal fun outlinePath(outline: Outline): Path = Path().apply {
    when (outline) {
        is Outline.Rounded -> addRoundRect(outline.roundRect)
        is Outline.Rectangle -> addRect(outline.rect)
        is Outline.Generic -> addPath(outline.path)
    }
}

/**
 * Keyboard focus ring, drawn above the material and content for every style.
 * It is inset by half its width, so the stroke is not clipped by the surface's
 * own clip. Only applied when [MgsSurfaceState.focused] is true.
 */
fun Modifier.mgsFocusRing(palette: MgsPalette, shape: Shape, state: MgsSurfaceState): Modifier {
    if (!state.focused) return this
    val recipe = MgsStyleEngine.recipe(palette)
    return this.drawWithContent {
        drawContent()
        val widthPx = recipe.focusWidthDp.dp.toPx()
        val half = widthPx / 2f
        val inner = Size(
            width = (size.width - widthPx).coerceAtLeast(0f),
            height = (size.height - widthPx).coerceAtLeast(0f)
        )
        val path = outlinePath(shape.createOutline(inner, layoutDirection, this))
        translate(left = half, top = half) {
            drawPath(path, color = recipe.focusRing, style = Stroke(width = widthPx))
        }
    }
}
