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

/** Legacy reference swatches and easing. Production Settings components below
 * resolve colour/material roles from the active composition instead of these
 * fixed demo swatches. No account or streaming behavior lives in this skin.
 */
object NeuSky {
    // ---- Ink ----
    val ink = Color(0xFF0F2942)
    val inkDeep = Color(0xFF1B3650)
    val inkSecondary = Color(0xFF486885)
    val inkMuted = Color(0xFF53718E)
    val inkFaint = Color(0xFF5B7B98)

    // ---- Accent hues ----
    val rose = Color(0xFFE11D48)
    val emerald = Color(0xFF059669)
    val emeraldDot = Color(0xFF16A34A)
    val emeraldBadge = Color(0xFF047857)
    val amber = Color(0xFFD97706)
    val amberText = Color(0xFFB45309)
    val sky = Color(0xFF0284C7)
    val skyEyebrow = Color(0xFF0369A1)
    val slateDot = Color(0xFF64748B)
    val soonDot = Color(0xFF94A3B8)

    // ---- Surfaces (145–155° gradients, exactly as specified) ----
    val raisedBrush = Brush.linearGradient(
        listOf(Color(0xFFFAFDFF), Color(0xFFD6E8F7)),
        start = Offset.Zero, end = Offset.Infinite
    )
    val insetBrush = Brush.linearGradient(
        listOf(Color(0xFFC7DDF0), Color(0xFFEFF8FF)),
        start = Offset.Zero, end = Offset.Infinite
    )
    val pageBrush = Brush.linearGradient(
        listOf(Color(0xFFF1F8FF), Color(0xFFE7F2FC), Color(0xFFDCECF9))
    )
    val sheetBrush = Brush.verticalGradient(listOf(Color(0xFFF7FBFF), Color(0xFFDCECF9)))
    val toggleOnBrush = Brush.linearGradient(listOf(Color(0xFF22C55E), Color(0xFF15803D)))
    val brandBrush = Brush.linearGradient(listOf(Color(0xFF0EA5E9), Color(0xFF2563EB), Color(0xFF4338CA)))
    val signInBrush = Brush.linearGradient(listOf(Color(0xFF0EA5E9), Color(0xFF2563EB)))
    val saveBrush = Brush.linearGradient(listOf(Color(0xFF10B981), Color(0xFF059669)))

    // ---- Shadows (rgba from the spec) ----
    val shadowDark = Color(0xB08AB1D3)   // rgba(138,177,211,0.68)
    val shadowLight = Color(0xFAFFFFFF)  // rgba(255,255,255,0.98)
    val insetDark = Color(0xD1729CC1)    // rgba(114,156,193,0.82)
    val insetLight = Color(0xFCFFFFFF)
    val scrim = Color(0x470F2942)        // rgba(15,41,66,0.28)

    /** The mockup's sheet easing: cubic-bezier(0.22, 1, 0.36, 1). */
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
            .background(SettingsThemeTokens.raisedBrush, shape)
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
            .clickable(enabled = enabled) { onCheckedChange() }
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

/** Circular raised platform badge with the colored monogram. */
@Composable
fun NeuPlatformMark(badge: String, tint: Color, modifier: Modifier = Modifier) {
    val shape = CircleShape
    Box(
        modifier
            .size(46.dp)
            .neuRaised(shape, blur = 7.dp, distance = 3.dp)
            .clip(shape)
            .background(SettingsThemeTokens.sheetBrush, shape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = badge,
            color = tint,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

/** Small uppercase state label (SIGN IN / ON / OFF / SOON). */
@Composable
fun NeuStateLabel(text: String, color: Color) {
    Text(
        text = text,
        color = color,
        fontSize = 10.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.8.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(LocalMgsPalette.current.primarySoft)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

/** Eyebrow section header. */
@Composable
fun NeuSectionEyebrow(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = SettingsThemeTokens.skyEyebrow,
        fontSize = 11.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 1.7.sp,
        modifier = modifier.padding(start = 6.dp)
    )
}

/** A settings row card (icon well + title/subtitle + chevron). */
@Composable
fun NeuRowCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(50)
    val interactions = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .neuRaised(shape, blur = 10.dp, distance = 4.dp)
            .clip(shape)
            .background(SettingsThemeTokens.raisedBrush, shape)
            .neuScaleOnPress(interactions, 0.98f)
            .clickable(interactionSource = interactions, indication = null) { onClick() }
            .padding(start = 12.dp, end = 16.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        NeuInsetWell(RoundedCornerShape(16.dp), modifier = Modifier.size(42.dp)) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(17.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = SettingsThemeTokens.ink,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
            Text(subtitle, color = SettingsThemeTokens.inkSecondary, fontSize = 11.5.sp, maxLines = 1)
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = SettingsThemeTokens.inkMuted,
            modifier = Modifier.size(16.dp)
        )
    }
}

/** One accent swatch pill of the Appearance card. */
@Composable
fun NeuSwatchPill(
    selected: Boolean,
    dotColor: Color,
    contentDescription: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .height(46.dp)
            .fillMaxWidth()
            .clip(shape)
            .then(
                if (selected) {
                    Modifier.neuInset(shape)
                } else {
                    Modifier.neuRaised(shape, blur = 6.dp, distance = 2.dp)
                        .background(SettingsThemeTokens.raisedBrush, shape)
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
    val shape = RoundedCornerShape(50)
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier
            .neuRaised(shape, blur = 9.dp, distance = 3.dp)
            .clip(shape)
            .background(SettingsThemeTokens.raisedBrush, shape)
            .neuScaleOnPress(interactions)
            .clickable(interactionSource = interactions, indication = null) { onClick() }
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
    val shape = RoundedCornerShape(50)
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier
            .then(Modifier.clayMaterial(LocalMgsPalette.current, shape, LocalMgsPalette.current.primary, rank = ClayRank.Control))
            .clip(shape)
            .neuScaleOnPress(interactions)
            .clickable(interactionSource = interactions, indication = null) { onClick() }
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

/** Shared Mobile Gaming Streamer controller/broadcast mark. */
@Composable
fun NeuBrandEmblem(modifier: Modifier = Modifier, tile: Dp = 44.dp) {
    androidx.compose.foundation.Image(
        painter = androidx.compose.ui.res.painterResource(R.drawable.ic_mgs_clay_mark),
        contentDescription = null,
        modifier = modifier.size(tile)
    )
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
    modifier: Modifier = Modifier
) {
    val p = LocalMgsPalette.current
    val dockShape = RoundedCornerShape(34.dp)
    val itemShape = RoundedCornerShape(26.dp)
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
                                else -> p.surface
                            },
                            relief = if (p.material == MgsMaterial.NEUMORPHISM) ClayRelief.Concave else ClayRelief.Convex,
                            drop = p.material != MgsMaterial.NEUMORPHISM,
                            rank = ClayRank.Control, state = MgsSurfaceState(selected = true)) else Modifier)
                        .clip(itemShape)
                        .selectable(selected = chosen, role = Role.Tab) { onSelect(item.route) }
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
                        fontSize = 10.5.sp,
                        fontWeight = if (chosen) FontWeight.ExtraBold else FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
