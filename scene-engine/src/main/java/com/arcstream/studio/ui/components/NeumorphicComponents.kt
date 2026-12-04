package com.arcstream.studio.ui.components

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.arcstream.studio.ui.motion.ArcAnimatedVisibility
import com.arcstream.studio.ui.motion.LocalArcMotion
import com.arcstream.studio.ui.motion.ArcMotionDefaults
import com.arcstream.studio.ui.motion.arcTween
import com.arcstream.studio.ui.motion.rememberPillSwitchMotion
import com.arcstream.studio.ui.theme.ArcColorPlate
import com.arcstream.studio.ui.theme.ClayTint
import com.arcstream.studio.ui.theme.ColorFinish
import com.arcstream.studio.ui.theme.TintHue
import com.arcstream.studio.ui.theme.familyHue
import com.arcstream.studio.ui.theme.onGround
import com.arcstream.studio.ui.theme.pale
import com.jubersaleem.mobilegamingstreamer.sceneengine.LocalSceneSurfaceSkin
import com.arcstream.studio.ui.theme.LocalArcPlate
import com.arcstream.studio.ui.theme.tinted

/* ------------------------------------------------------------------------------------------------
 * Surface engine spec
 *
 * Both engines are painted with the first-party Compose 1.9 shadow pipeline:
 *
 *   raised  : Modifier.dropShadow(...) . background(...)
 *   recessed: Modifier.background(...) . innerShadow(...)
 *
 * `dropShadow()` paints behind `drawContent()` and therefore must be applied *before* the fill;
 * `innerShadow()` paints on top of everything drawn before it and therefore must be applied
 * *after* the fill. Both receive the exact same [Shape] as `background()` so the Gaussian blur
 * follows the real outline instead of a stepped approximation.
 * ---------------------------------------------------------------------------------------------- */

/**
 * Immutable, pre-computed shadow recipe for one surface state.
 *
 * Keeping this as a small [Immutable] value lets `shadow == other.shadow` short-circuit inside
 * Compose's modifier-node diffing, so scrolling does not rebuild shadow bitmaps.
 */
@Immutable
private data class SurfaceShadowSpec(
    val shape: Shape,
    val casts: List<Shadow>,
    val inners: List<Shadow>
)

/**
 * A cast shadow with its own fade factor.
 *
 * The [Shadow] type carries an alpha, but animating that alpha would rebuild a new `Shadow` every
 * frame and invalidate the cached blur bitmap. Keeping the geometry fixed and fading the whole layer
 * instead lets a press *dissolve* one cast into another without breaking bitmap caching.
 */
@Immutable
private data class CastLayer(val shadow: Shadow, val fade: Float)

/** Same idea for inner shadows. */
@Immutable
private data class InnerLayer(val shadow: Shadow, val fade: Float)

/** Dual opposing cast shadows: bright from the light source, dark away from it. */
private fun neumorphicRaised(plate: ArcColorPlate, shape: Shape, elevation: Dp): SurfaceShadowSpec {
    val blur = (elevation * 1.7f).coerceIn(7.dp, 20.dp)
    val cast = (elevation * 0.55f).coerceIn(2.dp, 9.dp)
    return SurfaceShadowSpec(
        shape = shape,
        casts = listOf(
            Shadow(
                radius = blur,
                // Neumorphism on black: the lit side is a *lift*, so it needs enough alpha to be a
                // visible edge. At 0.34 the raised body and the canvas behind it were the same tone with
                // no edge at all — the "cards have no boundary" look in dark mode.
                color = plate.shadowLight,
                offset = DpOffset(-cast, -cast),
                alpha = if (plate.isDark) 0.55f else 0.95f
            ),
            Shadow(
                radius = blur,
                color = plate.shadowDark,
                offset = DpOffset(cast, cast),
                alpha = if (plate.isDark) 0.80f else 0.62f
            )
        ),
        inners = emptyList()
    )
}

/** Carved state: the same dual light, but wrapped inside the outline. */
private fun neumorphicInset(plate: ArcColorPlate, shape: Shape, depth: Dp): SurfaceShadowSpec {
    val blur = (depth * 1.35f).coerceIn(6.dp, 16.dp)
    val cast = (depth * 0.5f).coerceIn(2.dp, 8.dp)
    return SurfaceShadowSpec(
        shape = shape,
        casts = emptyList(),
        inners = listOf(
            // Offset down-right -> the recess is shaded along its top/left inner wall.
            Shadow(
                radius = blur,
                color = plate.shadowDark,
                offset = DpOffset(cast, cast),
                alpha = if (plate.isDark) 0.85f else 0.58f
            ),
            // Offset up-left -> the recess catches light along its bottom/right inner wall.
            Shadow(
                radius = blur,
                color = plate.shadowLight,
                offset = DpOffset(-cast, -cast),
                alpha = if (plate.isDark) 0.40f else 0.90f
            )
        )
    )
}

/**
 * Clay: one floating, hue-matched cast shadow + a specular highlight wrapped around the top-left
 * inner edge + a self-shadow wrapped around the bottom-right inner edge. The two inner shadows use
 * a positive `spread` so they hug the curved rim the way a soft, inflated body would.
 */
private fun clayInflated(
    tint: ClayTint,
    shape: Shape,
    elevation: Dp,
    isDark: Boolean,
    press: Float
): SurfaceShadowSpec {
    val p = press.coerceIn(0f, 1f)
    val lift = (elevation * 0.85f).coerceIn(3.dp, 12.dp)
    val blur = (elevation * 2.1f).coerceIn(10.dp, 26.dp)
    val rim = (elevation * 0.9f).coerceIn(4.dp, 13.dp)

    // Squash, described in light instead of geometry.
    //
    // Pressing clay flattens it against the surface: the gap closes, so the cast gets shorter and
    // softer, and because the body has less depth its specular rim tightens. An earlier revision
    // scaled the whole surface with a graphicsLayer instead — that scales a blurred cast, four
    // inner rims and a clip together at a fractional factor, so every corner edge is re-sampled
    // each frame and the anti-aliasing crawls. That is the corner shimmer on the account card.
    // Keeping the outline fixed and moving only the light removes the cause: the shape is rasterised
    // once, and only shadow alphas and offsets change.
    val castLift = lift * (1f - 0.62f * p)
    val castBlur = blur * (1f - 0.28f * p)
    // On a black page a black cast is invisible, so dark clay has to be lifted by its **rim**, not by
    // the shadow under it. The cast stays (it grounds the card against the page), but the specular
    // highlight carries the volume — which is also what gives dark cards their "curved 3D edge"
    // instead of a flat dark rectangle.
    // The cast itself.
    //
    // This is the "white glow on the corner" that the reference has and this engine did not. In light
    // mode a clay surface does **not** throw a coloured shadow onto the page — the page is already the
    // pale field, and a hue-matched shadow under a pale card is what made every card look dented and
    // dirty instead of lit and lifted. What it throws is **light**: a soft, wide, almost-white halo,
    // brightest at the top-left corner where the key light is, falling to nothing around the silhouette.
    //
    // On the dark ground that is inverted back: there is no white to spill, so the cast is black and the
    // volume is carried by the rim (see `highlightAlpha` above).
    val castAlpha = (if (isDark) 0.90f else 0.72f) * (1f - 0.35f * p)
    val rimOffset = 1f - 0.35f * p
    // The inner rim, in the reference's proportions: a **pure white** specular edge at the top-left
    // (alpha ~0.94 in a 1.5dp stroke) and a soft tone-matched shade at the bottom-right, so the sheet
    // looks like a rounded slab of clay with the light coming over its top-left shoulder.
    //
    // The shade is deliberately much weaker in light mode than it was (0.55 → 0.18) and sits in the
    // card's own bottom tone rather than a hue-matched dark. That heavy inner shade is what made the last
    // build's cards look *dark*: a near-black band along the bottom and right of every card, on a page
    // that was supposed to be pale.
    val highlightAlpha = (if (isDark) 0.55f else 0.94f) * (1f - 0.30f * p)
    val shadeAlpha = (if (isDark) 0.95f else 0.18f) * (1f + 0.45f * p)

    return SurfaceShadowSpec(
        shape = shape,
        casts = listOf(
            Shadow(
                // Light: a wide, soft halo, offset up and left towards the light rather than down and
                // right, so the glow gathers at the lit corner of the card the way it does in the
                // reference. Dark: the shadow falls the way a shadow must.
                radius = if (isDark) castBlur else castBlur * 1.40f,
                color = if (isDark) tint.outerShadow else Color.White,
                offset = if (isDark) DpOffset(0.dp, castLift) else DpOffset(-castLift * 0.35f, -castLift * 0.45f),
                spread = if (isDark) 0.dp else 1.5.dp,
                alpha = castAlpha
            )
        ),
        inners = listOf(
            Shadow(
                // Dark bodies get a tighter, brighter rim: a wide soft lift on black reads as a haze
                // around the edge rather than as a rounded edge catching the light.
                radius = if (isDark) (rim * 0.8f) else rim * 0.55f,
                spread = if (isDark) 2.dp else 1.5.dp,
                // Light mode: pure white, as the reference's 0.94-alpha white stroke. A tinted
                // "highlight" on a pastel body is invisible; the specular edge has to be white to read
                // as a lit edge at all.
                color = if (isDark) tint.innerHighlight else Color.White,
                offset = DpOffset(rim * 0.45f * rimOffset, rim * 0.55f * rimOffset),
                alpha = highlightAlpha
            ),
            Shadow(
                radius = (rim * 1.15f),
                spread = 1.dp,
                color = tint.innerShade,
                offset = DpOffset(-rim * 0.4f * rimOffset, -rim * 0.6f * rimOffset),
                alpha = shadeAlpha.coerceAtMost(1f)
            )
        )
    )
}

/**
 * The two recipes a raised surface can be in, plus its body fill.
 *
 * Neumorphism: body painted in the canvas tone, volume from the dual opposing casts.
 * Claymorphism: saturated pastel body, volume from one floating cast plus a wrapped specular rim.
 */
private fun raisedSpec(
    plate: ArcColorPlate,
    shape: Shape,
    elevation: Dp,
    tint: ClayTint?,
    press: Float = 0f
): SurfaceShadowSpec =
    if (plate.isClay) {
        clayInflated(tint ?: plate.cardClayTint, shape, elevation, plate.isDark, press)
    } else {
        neumorphicRaised(plate, shape, elevation)
    }

private fun raisedFill(plate: ArcColorPlate, tint: ClayTint?): Brush =
    if (plate.isClay) (tint ?: plate.cardClayTint).bodyBrush else plate.raisedBrush

private fun castLayers(spec: SurfaceShadowSpec, fade: Float): List<CastLayer> =
    if (fade <= 0.004f) emptyList() else spec.casts.take(CAST_SLOTS).map { CastLayer(it, fade) }

private fun innerLayers(spec: SurfaceShadowSpec, fade: Float): List<InnerLayer> =
    if (fade <= 0.004f) emptyList() else spec.inners.take(INNER_SLOTS).map { InnerLayer(it, fade) }

/**
 * Applies the shadow layers with the mandatory Compose 1.9 modifier ordering:
 * `dropShadow()` before the fill, `innerShadow()` after it.
 *
 * Each layer keeps a **stable identity** (its slot index in either the cast or the inner list), so a
 * layer that is fading out is still replaced by a new shadow at the same position rather than being
 * removed from the chain. Removing a `dropShadow`/`innerShadow` node mid-animation is what produced
 * the hard "edge panel" flip where a blurred rim strobe-swapped with a carved one.
 */
private fun Modifier.engineSurface(
    shape: Shape,
    layers: List<CastLayer>,
    inners: List<InnerLayer>,
    fill: Brush
): Modifier {
    // Blended recipes concatenate two lists; the budget is enforced here, once.
    val innerSlots = inners.take(INNER_SLOTS)
    var chain = this
    // Always two cast slots and two inner slots: a layer that is fading out is replaced by one at
    // the same position instead of being removed, so the chain never changes length mid-press.
    repeat(CAST_SLOTS) { index ->
        val layer = layers.getOrNull(index)
        chain = chain.dropShadow(shape = shape, shadow = (layer?.shadow ?: TRANSPARENT_SHADOW).faded(layer?.fade ?: 0f))
    }
    chain = chain.background(fill, shape)
    repeat(INNER_SLOTS) { index ->
        val layer = innerSlots.getOrNull(index)
        chain = chain.innerShadow(shape = shape, shadow = (layer?.shadow ?: TRANSPARENT_SHADOW).faded(layer?.fade ?: 0f))
    }
    return chain
}

/**
 * Slot budget. Casts peak at two (dual opposing shadows). Inners peak at four, because clay's
 * resting rim (two) and the carved rim (two) are blended rather than swapped. The counts are
 * constant by design: a shadow node must never be added to or removed from the chain mid-press,
 * which is what caused the edge panel flip.
 */
private const val CAST_SLOTS = 2
private const val INNER_SLOTS = 4

/**
 * Fades a shadow by scaling its own alpha.
 *
 * The Compose 1.9 shadow modifiers take `(shape, shadow)` only — there is no modifier-level alpha —
 * so the blend factor travels inside the [Shadow] value itself.
 */
private fun Shadow.faded(fade: Float): Shadow =
    if (fade >= 0.999f) {
        this
    } else {
        Shadow(
            radius = radius,
            color = color,
            spread = spread,
            offset = offset,
            alpha = alpha * fade.coerceIn(0f, 1f)
        )
    }

private val TRANSPARENT_SHADOW = Shadow(
    radius = 0.dp,
    color = Color.Transparent,
    offset = DpOffset(0.dp, 0.dp),
    alpha = 0f
)

/**
 * Primary surface primitive.
 *
 * **Neumorphism** — extruded soft UI. The body is painted in the *canvas* colour, so the element is
 * defined only by its two opposing blurred casts; pressing swaps those casts for opposing inner
 * shadows, which reads as the same material being pushed into the surface.
 *
 * **Claymorphism** — inflated 3D clay. The body is a single saturated pastel, lifted off the canvas
 * by a floating tinted cast shadow and rounded by a specular highlight plus a self-shadow that both
 * follow the corner curvature. Pressing squashes it elastically.
 */
@Composable
fun NeuRaisedSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.compactCorner),
    cornerRadius: Dp = 28.dp,
    elevation: Dp = 8.dp,
    pressed: Boolean = false,
    clayTint: ClayTint? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    // The palette follows the theme. There is deliberately no per-surface snapshot here: while the
    // theme itself cross-fades, a snapshot would freeze one card at the old palette while its
    // neighbours kept moving, which reads as that card flickering.
    val plate = LocalArcPlate.current
    val interactionSource = remember { MutableInteractionSource() }
    val motion = LocalArcMotion.current
    val isTouched by interactionSource.collectIsPressedAsState()

    // Engine switches are eased on the global clock: instant when motion is off, scaled otherwise.
    val animationMillis = motion.scaled(ArcMotionDefaults.STATE)

    // ONE press signal drives the whole surface.
    //
    // This used to be two independent animations: a float for the shadow cross-fade and a separate
    // scale (spring pop, or clay squash) for the body. They start together but settle on different
    // curves, so for the last few frames the body is still scaling while the rim has already
    // finished — at fractional scales that shows up as the card's corners crawling and blinking.
    // Everything now derives from this single progress value, so the body and the light are
    // always in the same place.
    val pressProgress by animateFloatAsState(
        targetValue = if (pressed || isTouched) 1f else 0f,
        animationSpec = if (motion.enabled) {
            spring(dampingRatio = motion.pressDamping, stiffness = Spring.StiffnessMedium)
        } else {
            tween(durationMillis = 0)
        },
        label = "raisedPressProgress"
    )

    // Clay reads fatter when corners are rounder than the neumorphic spec asks for. The radius is
    // animated rather than switched: swapping engine rebuilds every shape at once, and a dozen
    // surfaces re-tessellating in the same frame is the stutter felt when changing the theme. Easing
    // it makes that one small movement instead.
    val clayRadiusTarget = if (shape is RoundedCornerShape && cornerRadius < 999.dp) {
        (cornerRadius.value * 1.10f).coerceAtLeast(20f).dp
    } else {
        cornerRadius
    }
    val targetRadius = if (plate.isClay) clayRadiusTarget else cornerRadius
    val animatedRadiusDp by animateFloatAsState(
        targetValue = targetRadius.value,
        animationSpec = tween(animationMillis),
        label = "surfaceCornerRadius"
    )
    // Rounded to 1/20 dp before it reaches the Shape. `animateFloatAsState` produces a new value
    // every frame; handing each one to `RoundedCornerShape` re-creates the shape (and re-tessellates
    // the rounded corner path) on every frame, and the sub-pixel differences rasterise into edges
    // that visibly shimmer. Quantising caps it at a couple of dozen distinct shapes.
    val shapeRadius = (animatedRadiusDp * 20f).roundToInt() / 20f
    val effectiveShape: Shape = remember(shape, shapeRadius) {
        when {
            shape is RoundedCornerShape && cornerRadius >= 999.dp -> shape
            shape is RoundedCornerShape -> RoundedCornerShape(shapeRadius.dp)
            else -> shape
        }
    }

    // Pressing exchanges cast shadows for inner shadows: the element is pushed into the surface
    // instead of floating above it, in both engines. Clay keeps its own body colour while it is
    // being squashed, so it still reads as clay rather than as a hole in the sheet.
    //
    // Both recipes are blended instead of swapped. A straight swap removes the blurred cast stroke
    // and adds a hard inner one in the same frame, which reads as a one-pixel edge panel flashing
    // around the card — the artefact reported on Account. Fading one out and the other in keeps the
    // silhouette continuous.
    // Elevation is the third discontinuity. Clay floats higher than neumorphism, so a direct switch
    // redraws every cast with a different offset and blur in the same frame. Animated, the surfaces
    // simply settle into their new depth.
    val targetElevation = if (plate.isClay) (elevation.value * 1.10f).coerceAtMost(24f).dp else elevation
    val animatedElevationDp by animateFloatAsState(
        targetValue = targetElevation.value,
        animationSpec = tween(animationMillis),
        label = "surfaceElevation"
    )
    val shapeElevation = animatedElevationDp.dp

    // The single tint this surface is made of, already safe for the ground it is drawn on. Everything
    // below reads from this one value — the body, the rim, and the ink the caller puts inside it — so a
    // dark theme cannot end up with a pastel body and a near-black label on it.
    val tint = plate.onGround(clayTint ?: plate.cardClayTint)
    val raised = raisedSpec(plate, effectiveShape, shapeElevation, tint, pressProgress)
    val carved = neumorphicInset(plate, effectiveShape, depth = shapeElevation * 0.85f)

    // A clay body already carries a wrapped specular rim and a self-shadow. Blending the carved
    // neumorphic pair on top makes four inner shadows fight over the same edge, which is the
    // shimmering "double rim" that shows up mid-press on clay plates. Clay therefore keeps its own
    // rim and only sinks (cast fade); neumorphism swaps one rim for the other.
    val castFade = 1f - pressProgress
    val layers = castLayers(raised, castFade)
    val inners = if (plate.isClay) {
        // Clay keeps its own rim for the whole press; the squash lives in the recipe above.
        innerLayers(raised, 1f)
    } else {
        innerLayers(raised, 1f - pressProgress * 0.7f) + innerLayers(carved, pressProgress)
    }

    // Neumorphic bodies are painted in the canvas tone and clay bodies keep their own tint, so in
    // both engines the press is described by the shadows alone — the fill never changes mid-press.
    //
    // Across an engine switch the body colour is cross-faded instead of snapped. Both recipes are
    // solid single-colour brushes, so blending the two colours is exact, and the card keeps one
    // stable fill for the whole transition instead of flipping to the other palette in one frame —
    // the remaining half of the "theme flick" on Account.
    // Clay bodies are painted in their own tint; neumorphic bodies are painted in the canvas tone, as
    // the engine requires. A **gradient finish** then replaces that flat fill with a wash built from
    // the same body, so the ink, the rim and the cast are unaffected: the gradient is light falling
    // across the material, not a second colour. A button keeps its own accent gradient; a plain card
    // takes the plate's own.
    // A **gradient finish** is an extra layer on top of the two-tone body, never a replacement for it:
    // the body's own light-to-shade wash is the material, and the finish only says how the light falls
    // across it. This used to fall through to `SolidColor(tint.fill)`, which is the single line that
    // made every card in the app flat — no engine, plate or finish could put a gradient on a card
    // because the last step always discarded the brush and painted one colour.
    val sheen = plate.sheenOf(tint)
    val fill: Brush = remember(tint, sheen, plate.plateMid) {
        when {
            sheen != null -> sheen
            plate.isClay -> tint.bodyBrush
            else -> SolidColor(plate.plateMid)
        }
    }

    val hostSkin = LocalSceneSurfaceSkin.current
    val surfaceSkin = hostSkin?.invoke(effectiveShape, false, pressProgress)
        ?: Modifier.engineSurface(shape = effectiveShape, layers = layers, inners = inners, fill = fill)
    Box(
        modifier = modifier
            // No graphicsLayer scale. Any scale here multiplies four blurred inner shadows and a
            // clip at once, and a fractional scale re-samples every corner edge each frame.
            // Press is expressed by the recipe; the outline never moves.
            .then(surfaceSkin)
            .clip(effectiveShape)
            // The crisp white edge line the reference draws over the body and under the rim
            // (`BorderStroke(1.5.dp, Color.White.copy(alpha = 0.95f))`). It is what separates a pale sheet
            // from a pale page: without it the card's silhouette dissolves into the wash at the top-left,
            // which is precisely where the light is. Faded with the press so a pressed card does not keep a
            // bright outline it no longer earns.
            .then(if (hostSkin == null) Modifier.border(
                width = if (plate.isClay) 1.4.dp else 1.dp,
                color = if (plate.isDark) plate.grooveHighlight else Color.White.copy(alpha = 0.95f),
                shape = effectiveShape
            ) else Modifier)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            ),
        content = content
    )
}

/**
 * Recessed well. Always carved: fill first, then two opposing inner shadows, so it reads as a
 * channel milled into the same material rather than a floating card.
 */
@Composable
fun NeuInsetWell(
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val plate = LocalArcPlate.current
    val interactionSource = remember { MutableInteractionSource() }

    // A well is pressed by sinking a little deeper, not by scaling: scaling a carved well scales its
    // inner rims, which is the same corner-shimmer problem as the raised surfaces. The outline stays
    // put and only the carve changes.
    val isWellPressed by interactionSource.collectIsPressedAsState()
    val wellPress by animateFloatAsState(
        targetValue = if (isWellPressed) 1f else 0f,
        animationSpec = arcTween(ArcMotionDefaults.PRESS),
        label = "wellPressDepth"
    )

    // Wells are always carved, but their body colour differs per engine (clay wells sit inside a
    // coloured room). Easing it keeps a well from flashing when the theme changes under the finger.
    val wellMillis = LocalArcMotion.current.scaled(ArcMotionDefaults.STATE)
    val wellColor by animateColorAsState(
        targetValue = plate.insetMid,
        animationSpec = tween(wellMillis),
        label = "wellBodyColor"
    )
    val wellFill: Brush = remember(wellColor) { SolidColor(wellColor) }

    val spec = neumorphicInset(plate, shape, depth = 8.dp + 3.dp * wellPress)
    val hostSkin = LocalSceneSurfaceSkin.current
    val surfaceSkin = hostSkin?.invoke(shape, true, wellPress)
        ?: Modifier.engineSurface(shape = shape, layers = emptyList(),
            inners = innerLayers(spec, 1f), fill = wellFill)

    Box(
        modifier = modifier
            .then(surfaceSkin)
            .clip(shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            ),
        content = content
    )
}

/**
 * Tactile pill row used for destinations, settings rows and actions.
 * Enabled rows are extruded clay / neumorphic pills; disabled rows are carved and dimmed.
 */
@Composable
fun NeuPillCard(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    clayTint: ClayTint? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit
) {
    val pillShape = RoundedCornerShape(999.compactCorner)
    if (enabled) {
        NeuRaisedSurface(
            modifier = modifier.fillMaxWidth(),
            shape = pillShape,
            cornerRadius = 999.dp,
            elevation = 7.dp,
            clayTint = clayTint,
            onClick = onClick
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 13.compactSpace, vertical = 10.compactSpace),
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    } else {
        // A disabled row is a carved well, which on a black page is *black on black*: the well fill is
        // the same pixel value as the page, so the row disappears entirely and its label floats in
        // space. A hairline of the plate's own lit edge keeps the outline, in both themes.
        val plate = LocalArcPlate.current
        NeuInsetWell(
            modifier = modifier
                .fillMaxWidth()
                .border(1.dp, plate.grooveHighlight.copy(alpha = 0.55f), pillShape),
            shape = pillShape,
            onClick = onClick
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = 0.72f }
                    .padding(horizontal = 13.compactSpace, vertical = 10.compactSpace),
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}

/**
 * Pill toggle switch: carved track with a raised spherical thumb that casts its own shadow.
 */
@Composable
fun NeuPillSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val plate = LocalArcPlate.current
    val interactionSource = remember { MutableInteractionSource() }
    val (thumbOffset, _) = rememberPillSwitchMotion(checked = checked, travelDistance = 22.dp)

    // The fill itself is cross-faded rather than swapped, so a toggle reads as one material
    // changing state instead of two different controls blinking at each other.
    val onProgress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = arcTween(ArcMotionDefaults.STATE),
        label = "switchProgress"
    )

    // Both track recipes are kept and blended, so the carved-off and raised-on states dissolve into
    // each other instead of one hard edge replacing another.
    // Track materials from the theme, made safe for the ground: off is the cool hue, on is the signal
    // hue, both in the app's own palette rather than two fixed pastels.
    val offTint = plate.onGround(plate.tinted(TintHue.SKY))
    val onTint = plate.onGround(plate.tinted(TintHue.MINT))
    val offTrack = when {
        plate.isClay -> clayInflated(offTint, CircleShape, elevation = 5.dp, isDark = plate.isDark, press = 0f)
        else -> neumorphicInset(plate, CircleShape, depth = 5.dp)
    }
    val onTrack = when {
        plate.isClay -> clayInflated(onTint, CircleShape, elevation = 5.dp, isDark = plate.isDark, press = 0f)
        else -> neumorphicRaised(plate, CircleShape, elevation = 4.dp)
    }
    val trackLayers = castLayers(offTrack, 1f - onProgress) + castLayers(onTrack, onProgress)
    val trackInners = innerLayers(offTrack, 1f - onProgress) + innerLayers(onTrack, onProgress)
    val trackFill: Brush = when {
        // Clay: the off and on materials cross-fade as **materials**, so the track keeps its two shades
        // through the whole travel instead of flattening to one colour and then re-forming a gradient
        // when the animation stops.
        plate.isClay -> {
            val top = lerp(offTint.fillTop, onTint.fillTop, onProgress)
            val bottom = lerp(offTint.fillBottom, onTint.fillBottom, onProgress)
            if (top == bottom) {
                SolidColor(top)
            } else {
                Brush.linearGradient(
                    listOf(top, lerp(top, bottom, 0.55f), bottom),
                    start = Offset.Zero,
                    end = Offset.Infinite
                )
            }
        }
        // Neumorphism keeps its carved track on the light theme, but on black an inset that equals the
        // page is an invisible track — so the "on" state is a lifted dark body there.
        plate.isDark -> SolidColor(lerp(plate.insetMid, plate.onGround(onTint).fill, onProgress))
        else -> SolidColor(lerp(plate.insetMid, plate.statusGreenBright, onProgress))
    }

    val thumbSpec = SurfaceShadowSpec(
        shape = CircleShape,
        casts = listOf(
            Shadow(
                radius = 5.dp,
                color = plate.shadowDark,
                offset = DpOffset(0.dp, 2.dp),
                alpha = if (plate.isDark) 0.55f else 0.30f
            )
        ),
        inners = listOf(
            Shadow(
                radius = 4.dp,
                color = Color.White,
                offset = DpOffset(1.5.dp, 2.dp),
                // A pure-white rim at 0.85 is a neon outline on a black track; it drops to a soft
                // specular there.
                alpha = if (plate.isDark) 0.35f else 0.85f
            )
        )
    )

    Box(
        modifier = modifier
            .width(52.dp)
            .height(30.dp)
            // Alpha only: a toggle is 52×30 dp with a 4 dp carved rim, and scaling that to 0.94 makes
            // the rim crawl. The thumb travel already carries the feedback.
            .graphicsLayer {
                alpha = if (enabled) 1f else 0.55f
            }
            .engineSurface(
                shape = CircleShape,
                layers = trackLayers,
                inners = trackInners,
                fill = trackFill
            )
            .clip(CircleShape)
            .then(
                if (enabled) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Switch,
                        onClick = { onCheckedChange(!checked) }
                    )
                } else {
                    Modifier
                }
            )
            .padding(3.compactSpace),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(24.dp)
                .engineSurface(
                    shape = CircleShape,
                    layers = castLayers(thumbSpec, 1f),
                    inners = innerLayers(thumbSpec, 1f),
                    fill = SolidColor(Color.White)
                )
                .clip(CircleShape)
        )
    }
}

/**
 * Capsule status chip ("ACTIVE", "OFF", "SOON", "SIGN IN").
 */
@Composable
fun NeuStatusChip(
    text: String,
    textColor: Color,
    dotColor: Color? = null,
    clayTint: ClayTint? = null,
    modifier: Modifier = Modifier
) {
    val plate = LocalArcPlate.current
    // The chip's material follows the theme rather than the two fixed pastels: on a black page those
    // were bright pills whose ink was near-black, i.e. the "text hides in the chip" report.
    val resolvedTint = plate.onGround(
        clayTint ?: if (dotColor == plate.statusGreen) {
            plate.tinted(TintHue.MINT)
        } else {
            plate.tinted(TintHue.BUTTER)
        }
    )

    val spec = if (plate.isClay) {
        clayInflated(resolvedTint, CircleShape, elevation = 4.dp, isDark = plate.isDark, press = 0f)
    } else {
        neumorphicRaised(plate, CircleShape, elevation = 3.dp)
    }
    // A chip takes the same finish as the cards, at reduced strength: it is a small surface, and the
    // full wash on a 20dp pill reads as a smudge rather than as material.
    val fill: Brush = when {
        plate.finish != ColorFinish.SOLID && plate.isClay ->
            plate.sheenOf(resolvedTint, strength = 0.7f) ?: resolvedTint.bodyBrush
        plate.isClay -> resolvedTint.bodyBrush
        else -> SolidColor(plate.plateLight)
    }

    Row(
        modifier = modifier
            .engineSurface(
                shape = CircleShape,
                layers = castLayers(spec, 1f),
                inners = innerLayers(spec, 1f),
                fill = fill
            )
            .padding(horizontal = 9.compactSpace, vertical = 4.compactSpace),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(5.dp))
        }
        Text(
            text = text,
            fontSize = 10.compactSp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.6.sp,
            color = if (plate.isClay) resolvedTint.contentColor else textColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Carved text field (RTMP URLs, stream keys, sign-in).
 */
@Composable
fun NeuInsetTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isPassword: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val plate = LocalArcPlate.current
    NeuInsetWell(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
            // A carved well on the black ground is the page's own pixel value, so the field had no
            // outline at all in dark mode. The hairline is the lit edge of the material, not decoration.
            .border(
                1.dp,
                if (plate.isDark) plate.grooveHighlight.copy(alpha = 0.5f) else Color.Transparent,
                RoundedCornerShape(999.compactCorner)
            ),
        shape = RoundedCornerShape(999.compactCorner)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.compactSpace),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        fontSize = 13.compactSp,
                        color = plate.textSecondary.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 13.compactSp,
                        fontWeight = FontWeight.Medium,
                        color = plate.textPrimary
                    ),
                    cursorBrush = SolidColor(plate.accent),
                    visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (trailing != null) {
                Spacer(modifier = Modifier.width(8.dp))
                trailing()
            }
        }
    }
}

@Composable
fun SectionEyebrow(
    title: String,
    modifier: Modifier = Modifier
) {
    val plate = LocalArcPlate.current
    Text(
        text = title.uppercase(),
        fontSize = 10.5.compactSp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 1.5.sp,
        color = plate.accent,
        modifier = modifier.padding(start = 4.compactSpace, bottom = 2.compactSpace)
    )
}

/**
 * Grouped section container: one extruded sheet holding a stack of pills.
 */
@Composable
fun SectionGroupCard(
    eyebrow: String,
    title: String? = null,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val plate = LocalArcPlate.current
    NeuRaisedSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.compactCorner),
        cornerRadius = 28.dp,
        elevation = 9.dp,
        // A big sheet gets a paler clay than the pills it holds, otherwise the two pieces of
        // material merge into one silhouette.
        clayTint = if (plate.isClay) plate.cardClayTint.pale(0.42f) else null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.compactSpace, vertical = 16.compactSpace),
            verticalArrangement = Arrangement.spacedBy(10.compactSpace)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.compactSpace),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    SectionEyebrow(eyebrow)
                    if (title != null) {
                        Text(
                            text = title,
                            fontSize = 16.compactSp,
                            fontWeight = FontWeight.ExtraBold,
                            color = plate.textPrimary
                        )
                    }
                    if (subtitle != null) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            fontSize = 11.5.compactSp,
                            color = plate.textSecondary
                        )
                    }
                }
                if (trailing != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    trailing()
                }
            }
            content()
        }
    }
}

/**
 * Small avatar/eyebrow badge. Clay renders it as a raised pastel sphere with a real highlight;
 * Neumorphism renders it as a carved well so it stays recessed in the sheet.
 */
@Composable
fun PillIconBadge(
    badgeText: String? = null,
    icon: ImageVector? = null,
    tint: Color? = null,
    clayTint: ClayTint? = null,
    size: Dp = 38.dp
) {
    val plate = LocalArcPlate.current
    if (plate.isClay) {
        NeuRaisedSurface(
            modifier = Modifier.size(size),
            shape = CircleShape,
            cornerRadius = size / 2,
            elevation = 5.dp,
            clayTint = clayTint ?: plate.primaryClayTint
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                // The badge's ink comes from the badge's own body, not from the page behind it: a
                // page-coloured icon on a saturated dot is the other half of the "invisible label"
                // reports, and on a black page it is white-on-pastel.
                val badgeInk = plate.onGround(clayTint ?: plate.primaryClayTint).contentColor
                when {
                    icon != null -> Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tint ?: badgeInk,
                        modifier = Modifier.size(18.dp)
                    )
                    badgeText != null -> Text(
                        text = badgeText,
                        fontSize = 12.compactSp,
                        fontWeight = FontWeight.ExtraBold,
                        color = tint ?: badgeInk,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    } else {
        NeuInsetWell(
            modifier = Modifier.size(size),
            shape = CircleShape
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when {
                    icon != null -> Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tint ?: plate.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    badgeText != null -> Text(
                        text = badgeText,
                        fontSize = 12.compactSp,
                        fontWeight = FontWeight.ExtraBold,
                        color = tint ?: plate.accent,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
fun ColumnScope.PillSpacer(height: Dp = 8.dp) {
    Spacer(modifier = Modifier.height(height))
}

@Composable
fun RowScope.PillGap(width: Dp = 10.dp) {
    Spacer(modifier = Modifier.width(width))
}

@Composable
fun PillTitleSubtitle(
    title: String,
    subtitle: String,
    statusDotColor: Color? = null,
    modifier: Modifier = Modifier
) {
    val plate = LocalArcPlate.current
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                fontSize = 14.compactSp,
                fontWeight = FontWeight.Bold,
                color = plate.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (statusDotColor != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(statusDotColor)
                )
            }
        }
        Text(
            text = subtitle,
            fontSize = 11.5.compactSp,
            color = plate.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Carved fader with a raised spherical thumb — the audio-mixer control.
 *
 * Both the groove and the thumb are rendered by the same engine primitives, so a fader obeys
 * whichever engine is active: an extruded neumorphic track with a dual-shadow thumb, or an inflated
 * clay track with a specular-highlighted thumb.
 */
@Composable
fun NeuMixerSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
    clayTint: ClayTint? = null
) {
    val plate = LocalArcPlate.current
    val tint = clayTint ?: plate.primaryClayTint
    val fraction = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start))
        .coerceIn(0f, 1f)
    val trackHeight = 14.dp
    val thumbSize = 26.dp

    val grooveSpec = neumorphicInset(plate, CircleShape, depth = 5.dp)
    val grooveFill = if (plate.isClay) SolidColor(plate.insetMid) else plate.insetBrush

    val thumbSpec = if (plate.isClay) {
        clayInflated(tint, CircleShape, elevation = 4.dp, isDark = plate.isDark, press = 0f)
    } else {
        neumorphicRaised(plate, CircleShape, elevation = 4.dp)
    }
    val thumbFill = if (plate.isClay) tint.bodyBrush else SolidColor(plate.plateLight)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(thumbSize)
            .pointerInput(valueRange, enabled) {
                if (enabled) {
                    detectHorizontalDragGestures { change, _ ->
                        val usable = size.width.toFloat() - thumbSize.toPx()
                        val x = (change.position.x - thumbSize.toPx() / 2f).coerceIn(0f, usable)
                        val raw = if (usable <= 0f) 0f else x / usable
                        onValueChange(
                            valueRange.start + raw * (valueRange.endInclusive - valueRange.start)
                        )
                    }
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .engineSurface(
                    shape = CircleShape,
                    layers = emptyList(),
                    inners = innerLayers(grooveSpec, 1f),
                    fill = grooveFill
                )
                .clip(CircleShape),
            contentAlignment = Alignment.CenterStart
        ) {
            if (fraction > 0.02f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(trackHeight)
                        .clip(CircleShape)
                        .background(
                            if (plate.isClay) tint.fill.copy(alpha = 0.60f)
                            else plate.accent.copy(alpha = 0.34f)
                        )
                )
            }
        }

        val travel = (maxWidth - thumbSize) * fraction
        Box(
            modifier = Modifier
                .padding(start = travel)
                .size(thumbSize)
                .graphicsLayer { alpha = if (enabled) 1f else 0.55f }
                .engineSurface(
                    shape = CircleShape,
                    layers = castLayers(thumbSpec, 1f),
                    inners = innerLayers(thumbSpec, 1f),
                    fill = thumbFill
                )
                .clip(CircleShape)
        )
    }
}

/**
 * Circular three-dot trigger.
 *
 * Every card in the app gets its **own** menu button, so this is the single affordance used for
 * "things I can do to this card". It is a carved well, not a raised button, so a row of controls
 * does not sprout a second competing shadow.
 */
@Composable
fun NeuIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.MoreHoriz,
    contentDescription: String? = "Card actions",
    size: Dp = 34.dp,
    tint: Color? = null
) {
    val plate = LocalArcPlate.current
    NeuInsetWell(
        modifier = modifier.size(size),
        shape = CircleShape,
        onClick = onClick
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint ?: plate.textSecondary,
                modifier = Modifier.size(size * 0.52f)
            )
        }
    }
}

/** One row inside [NeuActionMenu]. */
data class ArcMenuAction(
    val label: String,
    val subtitle: String? = null,
    val icon: ImageVector? = null,
    val tint: Color? = null,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val onClick: () -> Unit
)

/**
 * Per-card action menu.
 *
 * Presented in the same sheet overlay as everything else so it cannot drift into a different visual
 * language. Items are stacked pills; a disabled item is carved and dimmed instead of vanishing, so
 * the menu keeps a stable size between cards.
 */
@Composable
fun NeuActionMenu(
    title: String,
    subtitle: String? = null,
    actions: List<ArcMenuAction>,
    onDismiss: () -> Unit
) {
    val plate = LocalArcPlate.current
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    NeuRaisedSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.compactSpace)
            .padding(bottom = 12.compactSpace + bottomInset),
        shape = RoundedCornerShape(30.compactCorner),
        cornerRadius = 30.dp,
        elevation = 12.dp
    ) {
        Column(modifier = Modifier.padding(16.compactSpace)) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(plate.grooveShadow.copy(alpha = 0.6f))
            )
            PillSpacer(14.dp)

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    SectionEyebrow(title)
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            fontSize = 12.5.compactSp,
                            color = plate.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                NeuIconButton(
                    onClick = onDismiss,
                    icon = Icons.Outlined.Close,
                    contentDescription = "Close menu"
                )
            }

            PillSpacer(12.dp)

            Column(verticalArrangement = Arrangement.spacedBy(8.compactSpace)) {
                actions.forEach { action ->
                    NeuPillCard(
                        enabled = action.enabled,
                        onClick = {
                            onDismiss()
                            action.onClick()
                        }
                    ) {
                        PillIconBadge(
                            icon = action.icon ?: Icons.Outlined.Tune,
                            tint = if (action.destructive) plate.statusRed else action.tint,
                            clayTint = if (action.destructive) {
                                plate.tinted(TintHue.CORAL)
                            } else {
                                plate.tinted(TintHue.LAVENDER)
                            }
                        )
                        PillGap()
                        // Label block is centred inside the row so a menu of rows reads as one
                        // column of centred cards instead of left-aligned text with a chevron.
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = action.label,
                                fontSize = 13.5.compactSp,
                                fontWeight = FontWeight.Bold,
                                color = if (action.destructive) plate.statusRed else plate.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            if (action.subtitle != null) {
                                Text(
                                    text = action.subtitle,
                                    fontSize = 11.compactSp,
                                    color = plate.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            tint = plate.textSecondary
                        )
                    }
                }
            }
        }
    }
}

/**
 * A block card whose header is already spoken for.
 *
 * `NeuBlockCard` takes either a `trailing` slot or a `menu` slot but only *renders* `trailing`, so a
 * card can silently lose its header action — which is how a Remove button once ended up living in the
 * middle of a row instead of in its header. These two pass-throughs exist so there is exactly one
 * place that knows how to put a control in a card header, and it cannot be skipped by accident.
 */
@Composable
fun NeuBlockCardTrailing(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    clayTint: ClayTint? = null,
    expanded: Boolean = true,
    onHeaderClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) = NeuBlockCard(
    title = title,
    subtitle = subtitle,
    icon = icon,
    clayTint = clayTint,
    expanded = expanded,
    onHeaderClick = onHeaderClick,
    trailing = trailing,
    modifier = modifier,
    content = content
)

/**
 * One card = one menu = one owner.
 *
 * A [NeuBlockCard] is a single raised block whose header always shows, while its *body* grows open
 * and collapses shut in place. This is what makes "each menu item should have its own card" and
 * "toggle animates smoothly" the same mechanism instead of two: nothing is duplicated elsewhere on
 * screen, it just unfolds where it lives.
 */
@Composable
fun NeuBlockCard(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    clayTint: ClayTint? = null,
    expanded: Boolean,
    onHeaderClick: (() -> Unit)? = null,
    menu: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val plate = LocalArcPlate.current

    // A card with no colour of its own **gets** one, derived from its own title.
    //
    // Every block card used to fall back to the plate's single card colour, so a page of three cards was
    // three identical pastels — which is what "all cards are the same colour" described. The hue here is
    // generated from the live plate at a hue picked by the title, so the page becomes a set of different
    // pastels that still belong to one theme, and it stays stable across visits and reorders.
    val resolvedTint = clayTint ?: plate.tinted(plate.familyHue(title))
    // The body of the block is one step **lighter** than the card it sits in, so a card full of controls
    // reads as a lit sheet with an inner surface rather than as one flat slab. This is the "light with
    // glow" of the reference: the card is the object, the body is the light falling into it.
    val bodyTint = resolvedTint.pale(if (plate.isDark) 0.35f else 0.55f, plate.isDark)

    NeuRaisedSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.compactCorner),
        cornerRadius = 26.dp,
        elevation = 8.dp,
        clayTint = resolvedTint
    ) {
        Column(modifier = Modifier.padding(14.compactSpace)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (onHeaderClick != null) {
                            Modifier
                                .clip(RoundedCornerShape(999.compactCorner))
                                .clickable(onClick = onHeaderClick)
                        } else {
                            Modifier
                        }
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (icon != null) {
                    PillIconBadge(icon = icon, clayTint = resolvedTint, size = 34.dp)
                    PillGap(10.dp)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 14.compactSp,
                        fontWeight = FontWeight.ExtraBold,
                        color = plate.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            fontSize = 11.5.compactSp,
                            color = plate.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (trailing != null) {
                    trailing()
                }
                if (menu != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    menu()
                }
            }

            ArcAnimatedVisibility(visible = expanded) {
                // The body sits on its own **lighter sheet** inside the card: a soft rounded panel one step
                // paler than the card, with the same white rim over it. That nesting is what the reference
                // does on every page — an object, then a lit surface inside it — and it is what stops a
                // card full of controls from reading as one flat pastel slab.
                NeuInsetWell(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.compactSpace),
                    shape = RoundedCornerShape(20.compactCorner)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(bodyTint.bodyBrush, RoundedCornerShape(20.compactCorner))
                            .border(1.dp, Color.White.copy(alpha = if (plate.isDark) 0.10f else 0.70f), RoundedCornerShape(20.compactCorner))
                            .padding(12.compactSpace),
                        verticalArrangement = Arrangement.spacedBy(10.compactSpace)
                    ) {
                        content()
                    }
                }
            }
        }
    }
}

/**
 * Segmented picker that divides the row **equally** between its options.
 *
 * Each segment takes an identical share of the width, so the control reads as one deliberate strip
 * rather than a cluster of chips collapsed against the start edge. The active segment is a raised
 * capsule in both engines; the inactive ones are hit targets inside the carved groove.
 */
@Composable
fun NeuSegmentedRow(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    clayTint: ClayTint? = null
) {
    val plate = LocalArcPlate.current
    val stripShape = RoundedCornerShape(999.compactCorner)

    NeuInsetWell(
        modifier = modifier.fillMaxWidth(),
        shape = stripShape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.compactSpace),
            horizontalArrangement = Arrangement.spacedBy(4.compactSpace),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { index, label ->
                val active = index == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (active) Modifier else Modifier
                                .clip(stripShape)
                                .clickable { onSelect(index) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (active) {
                        NeuRaisedSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = stripShape,
                            cornerRadius = 999.dp,
                            elevation = 5.dp,
                            clayTint = clayTint
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.compactSpace, vertical = 8.compactSpace),
                                contentAlignment = Alignment.Center
                            ) {
                                SegmentLabel(label = label, active = true, clayTint = clayTint)
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.compactSpace, vertical = 8.compactSpace),
                            contentAlignment = Alignment.Center
                        ) {
                            SegmentLabel(label = label, active = false, clayTint = clayTint)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Ink for one segment.
 *
 * The selected segment is a raised surface, so its label belongs to that surface, not to the global
 * accent: in clay it is the tint's own content colour, in neumorphism the plate's primary text. Using
 * the accent here is what made a coral-tinted control look orange end to end — the card *and* its
 * label — rather than one coherent piece of material.
 */
@Composable
private fun SegmentLabel(label: String, active: Boolean, clayTint: ClayTint?) {
    val plate = LocalArcPlate.current
    val ink = when {
        !active -> plate.textSecondary
        plate.isClay -> (clayTint ?: plate.cardClayTint).contentColor
        else -> plate.textPrimary
    }
    Text(
        text = label,
        fontSize = 11.compactSp,
        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
        letterSpacing = if (active) 0.2.sp else 0.sp,
        color = ink,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis
    )
}
