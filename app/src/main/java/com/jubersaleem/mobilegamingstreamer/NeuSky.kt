package com.jubersaleem.mobilegamingstreamer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

/** Shared reference easing only. All surface/ink roles come from the active palette. */
object NeuSky {
    val sheetEasing = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
}

/** The duotone shadows paint a Path, so resolve the shape's outline to one. */
private fun DrawScope.outlinePath(shape: Shape): Path =
    when (val outline = shape.createOutline(size, layoutDirection, this)) {
        is Outline.Generic -> outline.path
        is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
        is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
    }

/**
 * Soft duotone outer shadow, rendered with the render system's real
 * elevation shadow: a dark spot shadow toward the bottom-right plus a
 * light ambient wash (the mockup's lit-from-top-left plate). HW-safe
 * on every supported device — no custom blur is involved.
 */
fun Modifier.neuRaised(shape: Shape, blur: Dp = 11.dp, distance: Dp = 5.dp): Modifier = composed {
    val rank = if (blur.value >= 11f) ClayRank.Card else if (blur.value >= 8f) ClayRank.Control else ClayRank.Chip
    this.then(Modifier.clayMaterial(LocalMgsPalette.current, shape, LocalMgsPalette.current.surface, rank = rank))
}

/** Shared pressed/well material for Settings fields, icons and off toggles. */
fun Modifier.neuInset(shape: Shape, blur: Dp = 9.dp, distance: Dp = 3.dp): Modifier = composed {
    this.then(Modifier.clayMaterial(LocalMgsPalette.current, shape,
        LocalMgsPalette.current.inset, relief = ClayRelief.Concave, rank = ClayRank.Control, drop = false))
}

/**
 * Tactile press: scales the plate down while pressed (the mockup's
 * :active). Supply the SAME interaction source the clickable uses.
 */
fun Modifier.neuScaleOnPress(
    interactions: MutableInteractionSource,
    scaleDown: Float = 0.96f
): Modifier = composed {
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) scaleDown else 1f, label = "neuPress")
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Only Neu retains its legacy same-tone wash; Clay/Glass have one renderer-owned finish. */
@Composable
private fun Modifier.legacyNeuWash(shape: Shape): Modifier =
    if (LocalMgsPalette.current.material == MgsMaterial.NEUMORPHISM)
        background(SettingsThemeTokens.raisedBrush, shape) else this

/** The raised gradient plate (duotone shadow + gradient). */
@Composable
fun NeuRaisedPlate(
    shape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier
            .neuRaised(shape)
            .clip(shape)
            .legacyNeuWash(shape)
    ) { content() }
}

/** The carved inset well. */
@Composable
fun NeuInsetWell(
    shape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val material = if (LocalMgsPalette.current.material == MgsMaterial.CLAY)
        modifier.neuRaised(shape) else modifier.neuInset(shape)
    Box(material, contentAlignment = Alignment.Center) { content() }
}

/** iOS-style pill switch with the deep dug-out track (56x32, lg 64x36). */
@Composable
fun NeuPillToggle(
    checked: Boolean,
    onCheckedChange: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    large: Boolean = false,
    contentDescription: String = "Toggle"
) {
    val haptics = rememberStudioHaptics()
    val trackWidth = if (large) 64.dp else 56.dp
    val trackHeight = if (large) 36.dp else 32.dp
    val thumbSize = if (large) 25.dp else 21.dp
    val travel = if (large) 29.dp else 25.dp
    val track = RoundedCornerShape(50)
    val x by animateDpAsState(
        if (checked) travel else 0.dp,
        spring(dampingRatio = 0.55f, stiffness = 380f),
        label = "neuToggleX"
    )
    Box(
        modifier = modifier
            .size(trackWidth, trackHeight)
            .alpha(if (enabled) 1f else 0.55f)
            .clip(track)
            .then(
                if (checked) {
                    Modifier.background(SettingsThemeTokens.toggleOnBrush, track)
                } else {
                    Modifier.neuInset(track)
                }
            )
            .clickable(enabled = enabled) { haptics.selection(); onCheckedChange() }
            .padding(4.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            Modifier
                .offset(x = x)
                .size(thumbSize)
                .clip(CircleShape)
                .background(
                    if (checked) {
                        SettingsThemeTokens.thumbBrush
                    } else {
                        SettingsThemeTokens.thumbBrush
                    }
                )
        )
    }
}

/** Small uppercase state label (SIGN IN / ON / OFF / SOON) on a soft clay pill. */
@Composable
fun NeuStateLabel(text: String, color: Color, pigment: ClayPigment? = null) {
    val p = LocalMgsPalette.current
    val fill = if (pigment != null && p.material == MgsMaterial.CLAY)
        pigment.stops(p).first() else p.primarySoft
    Text(
        text = text,
        color = color,
        fontSize = 10.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.8.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(fill)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

/** Eyebrow section header. */
@Composable
fun NeuSectionEyebrow(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.padding(start = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(SettingsThemeTokens.sky)
        )
        Text(
            text = text,
            color = SettingsThemeTokens.skyEyebrow,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.7.sp
        )
    }
}

/** A settings row card (icon well + title/subtitle + chevron). */
@Composable
fun NeuRowCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    pigment: ClayPigment? = null,
    /** Compact trailing badge, e.g. "10 SECTIONS" or "120 HZ". */
    badge: String? = null,
    /** Optional top-right vertical three-dot list popup entries. */
    overflowEntries: List<MgsMenuEntry> = emptyList()
) {
    val p = LocalMgsPalette.current
    val usePigment = pigment != null && p.material == MgsMaterial.CLAY
    val rowPalette = if (usePigment) p.forPigment(pigment!!) else p
    val shape = RoundedCornerShape(50)
    val interactions = remember { MutableInteractionSource() }
    CompositionLocalProvider(LocalMgsPalette provides rowPalette) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clayMaterial(
                    p, shape,
                    if (usePigment) pigment!!.stops(p)[1] else p.surface,
                    rank = ClayRank.Control, drop = true,
                    neutralFill = !usePigment, pigment = pigment
                )
                .clip(shape)
                .neuScaleOnPress(interactions, 0.98f)
                .clickable(interactionSource = interactions, indication = null) { onClick() }
                .padding(start = 12.dp, end = 16.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clayMaterial(
                        p, CircleShape,
                        if (usePigment) pigment!!.badgeFill(p)
                        else mixColor(p.inset, p.surface, 0.18f),
                        rank = ClayRank.Control, drop = false
                    )
                    .border(
                        1.dp,
                        if (usePigment) pigment!!.badgeInk(p).copy(alpha = 0.35f)
                        else iconTint.copy(alpha = 0.45f),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon, contentDescription = null,
                    tint = if (usePigment) pigment!!.badgeInk(p) else iconTint,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    color = rowPalette.text,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
                Text(subtitle, color = rowPalette.muted, fontSize = 11.5.sp, maxLines = 1)
            }
            if (badge != null) MgsBadge(badge, pigment = pigment ?: ClayPigment.Lavender)
            if (overflowEntries.isNotEmpty()) {
                MgsOverflowMenu(
                    entries = overflowEntries,
                    title = "ACTIONS",
                    contentDescription = "$title actions"
                )
            } else {
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = rowPalette.muted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/** One accent swatch pill of the Appearance card. */
@Composable
fun NeuSwatchPill(
    selected: Boolean,
    dotColor: Color,
    contentDescription: String,
    onClick: () -> Unit,
    pigment: ClayPigment? = null
) {
    val p = LocalMgsPalette.current
    val usePigment = pigment != null && p.material == MgsMaterial.CLAY
    val shape = RoundedCornerShape(16.dp)
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .height(46.dp)
            .fillMaxWidth()
            .clip(shape)
            .then(
                if (usePigment) Modifier.clayMaterial(
                    p, shape, pigment!!.stops(p)[1], rank = ClayRank.Control, pigment = pigment
                )
                else if (selected) {
                    Modifier.neuInset(shape)
                } else {
                    Modifier.neuRaised(shape, blur = 6.dp, distance = 2.dp)
                        .legacyNeuWash(shape)
                }
            )
            .border(
                1.5.dp,
                if (selected) SettingsThemeTokens.sky.copy(alpha = 0.65f) else LocalMgsPalette.current.edge,
                shape
            )
            .neuScaleOnPress(interactions, if (selected) 0.96f else 0.94f)
            .clickable(interactionSource = interactions, indication = null) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(16.dp).clip(CircleShape).background(dotColor))
    }
}

/** Pill input with the deep dug-out groove. */
@Composable
fun NeuPillInput(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    trailing: (@Composable () -> Unit)? = null
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier.neuInset(shape),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                color = SettingsThemeTokens.ink,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium
            ),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            visualTransformation = if (password) {
                PasswordVisualTransformation()
            } else {
                VisualTransformation.None
            },
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 18.dp, vertical = 13.dp),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(
                            hint,
                            color = SettingsThemeTokens.inkFaint,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                    inner()
                }
            }
        )
        if (trailing != null) {
            trailing()
            Spacer(Modifier.width(8.dp))
        }
    }
}

/** Raised pill button (secondary). */
@Composable
fun NeuRaisedButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    labelColor: Color = SettingsThemeTokens.ink
) {
    val haptics = rememberStudioHaptics()
    val shape = RoundedCornerShape(50)
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier
            .neuRaised(shape, blur = 9.dp, distance = 3.dp)
            .clip(shape)
            .legacyNeuWash(shape)
            .neuScaleOnPress(interactions)
            .clickable(interactionSource = interactions, indication = null) { haptics.click(); onClick() }
            .padding(horizontal = 16.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = labelColor, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
    }
}

/** Gradient accent button (primary). */
@Composable
fun NeuAccentButton(
    label: String,
    brush: Brush,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberStudioHaptics()
    val shape = RoundedCornerShape(50)
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier
            .then(Modifier.clayMaterial(LocalMgsPalette.current, shape, LocalMgsPalette.current.primary, rank = ClayRank.Control))
            .clip(shape)
            .neuScaleOnPress(interactions)
            .clickable(interactionSource = interactions, indication = null) { haptics.click(); onClick() }
            .padding(horizontal = 16.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = LocalMgsPalette.current.onPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
    }
}

/** Top toast pill (real outcomes only; auto-hides). */
@Composable
fun NeuToastHost(message: String?, tone: Color, onShown: () -> Unit) {
    LaunchedEffect(message) {
        if (message != null) {
            delay(2200)
            onShown()
        }
    }
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(tween(200)) +
            slideInVertically(tween(260, easing = NeuSky.sheetEasing)) { -80 },
        exit = fadeOut(tween(200)) + slideOutVertically(tween(220)) { -80 }
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .neuRaised(RoundedCornerShape(50), blur = 9.dp, distance = 3.dp)
                .background(SettingsThemeTokens.sheetBrush)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(tone))
            Text(message.orEmpty(), color = SettingsThemeTokens.ink, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * The mockup's bottom sheet: full-screen scrim (tap to dismiss) plus
 * the sheet sliding from the bottom with the spec's easing, drag
 * handle, and top-corner rounding.
 */
@Composable
fun NeuBottomSheet(visible: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    if (!visible) return
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val progress by animateFloatAsState(
        if (shown) 1f else 0f,
        tween(280, easing = NeuSky.sheetEasing),
        label = "neuSheetSlide"
    )
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val scrimInteractions = remember { MutableInteractionSource() }
        val sheetInteractions = remember { MutableInteractionSource() }
        Box(
            Modifier
                .fillMaxSize()
                .background(SettingsThemeTokens.scrim)
                .clickable(
                    interactionSource = scrimInteractions, indication = null
                ) { onDismiss() },
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .dismissOnLongDownSwipe(onDismiss)
                    .graphicsLayer {
                        translationY = (1f - progress) * size.height
                        alpha = 0.4f + 0.6f * progress
                    }
                    .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                    .background(SettingsThemeTokens.sheetBrush)
                    .border(
                        1.5.dp,
                        LocalMgsPalette.current.edge,
                        RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
                    )
                    .clickable(
                        interactionSource = sheetInteractions, indication = null
                    ) { }
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(44.dp)
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(LocalMgsPalette.current.muted)
                )
                Spacer(Modifier.height(14.dp))
                content()
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}

/** Shared Mobile Gaming Streamer controller/broadcast mark in a circular clay orb. */
@Composable
fun NeuBrandEmblem(modifier: Modifier = Modifier, tile: Dp = 44.dp) {
    val p = LocalMgsPalette.current
    Box(
        modifier = modifier
            .size(tile)
            .clayMaterial(p, CircleShape, p.primary, rank = ClayRank.Control)
            .clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(R.drawable.ic_mgs_clay_mark),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(0.76f)
        )
    }
}

/**
 * The bottom dock restyled into the sky-neumorphic language: one
 * raised 34dp plate, the selected tab carved as an inset pill. The
 * tab SET stays the app's real navigation (Stream/Scenes/Audio/
 * Settings) — only the visual language changes.
 */
@Composable
fun NeuNavDock(
    items: List<ClayNavItem>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    softSelected: Boolean = false,
    selectedState: MgsSurfaceState = MgsSurfaceState(selected = true)
) {
    val haptics = rememberStudioHaptics()
    val p = LocalMgsPalette.current
    val dockShape = RoundedCornerShape(34.dp)
    val itemShape = if (p.material == MgsMaterial.GLASS || p.material == MgsMaterial.HYBRID)
        RoundedCornerShape(50) else RoundedCornerShape(26.dp)
    NeuRaisedPlate(dockShape, modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(6.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items.forEach { item ->
                val chosen = item.route == selected
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .then(if (chosen) Modifier.clayMaterial(p, itemShape,
                            when (p.material) {
                                MgsMaterial.CLAY -> p.primary
                                MgsMaterial.NEUMORPHISM -> p.primarySoft
                                else -> p.elevated
                            },
                            relief = ClayRelief.Convex,
                            drop = true,
                            rank = ClayRank.Control, rim = false, state = selectedState) else Modifier)
                        .clip(itemShape)
                        .selectable(selected = chosen, role = Role.Tab) {
                            if (!chosen) { haptics.selection(); onSelect(item.route) }
                        }
                        .padding(vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        item.icon,
                        contentDescription = null,
                        tint = if (chosen && p.material == MgsMaterial.CLAY) p.onPrimary else if (chosen) p.primaryInk else p.muted,
                        modifier = Modifier.size(21.dp)
                    )
                    Text(
                        text = item.label,
                        color = if (chosen && p.material == MgsMaterial.CLAY) p.onPrimary else if (chosen) p.primaryInk else p.muted,
                        fontSize = 11.sp,
                        fontWeight = if (chosen) FontWeight.ExtraBold else FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
