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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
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

/**
 * AetherCast sky-neumorphic design system (the Streaming Settings
 * redesign). This is a FIXED light sky-blue surface language, ported
 * 1:1 from the approved design spec: raised plates lit from the
 * top-left, carved inset wells, tactile pill states, iOS-style pill
 * toggles, bottom sheets and top toasts. The existing clay theme
 * engine is untouched — other pages keep their look.
 *
 * The soft duotone shadows use BlurMaskFilter (renders under hardware
 * acceleration); Paint.setShadowLayer is never used (it is ignored
 * for shapes under HW rendering).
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

/**
/** The duotone shadows paint a Path, so resolve the shape's outline to one. */
private fun DrawScope.outlinePath(shape: Shape): Path =
    when (val outline = shape.createOutline(size, layoutDirection, this)) {
        is Outline.Generic -> outline.path
        is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
        is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
    }

/**
 * Soft duotone outer shadow: a dark blurred silhouette offset to the
 * bottom-right plus a light blurred silhouette offset to the
 * top-left, both drawn behind the plate's own gradient.
 */
fun Modifier.neuRaised(shape: Shape, blur: Dp = 11.dp, distance: Dp = 5.dp): Modifier =
    drawBehind {
        val path = outlinePath(shape)
        val blurPx = blur.toPx()
        val distPx = distance.toPx()
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            val darkPaint = android.graphics.Paint().apply {
                isAntiAlias = true
                color = NeuSky.shadowDark.toArgb()
                maskFilter = android.graphics.BlurMaskFilter(
                    blurPx, android.graphics.BlurMaskFilter.Blur.NORMAL
                )
            }
            val lightPaint = android.graphics.Paint().apply {
                isAntiAlias = true
                color = NeuSky.shadowLight.toArgb()
                maskFilter = android.graphics.BlurMaskFilter(
                    blurPx, android.graphics.BlurMaskFilter.Blur.NORMAL
                )
            }
            val save = native.save()
            native.translate(distPx, distPx)
            native.drawPath(path.asAndroidPath(), darkPaint)
            native.translate(-2f * distPx, -2f * distPx)
            native.drawPath(path.asAndroidPath(), lightPaint)
            native.restoreToCount(save)
        }
    }

/**
 * Carved inset well: the inset gradient plus blurred inner shadows
 * clipped to the shape (dark from the top-left, light from the
 * bottom-right).
 */
fun Modifier.neuInset(shape: Shape, blur: Dp = 9.dp, distance: Dp = 3.dp): Modifier =
    this
        .clip(shape)
        .background(NeuSky.insetBrush, shape)
        .drawWithContent {
            drawContent()
            val path = outlinePath(shape)
            val blurPx = blur.toPx()
            val distPx = distance.toPx()
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                val darkPaint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    color = NeuSky.insetDark.toArgb()
                    maskFilter = android.graphics.BlurMaskFilter(
                        blurPx, android.graphics.BlurMaskFilter.Blur.NORMAL
                    )
                }
                val lightPaint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    color = NeuSky.insetLight.toArgb()
                    maskFilter = android.graphics.BlurMaskFilter(
                        blurPx, android.graphics.BlurMaskFilter.Blur.NORMAL
                    )
                }
                native.save()
                native.clipPath(path.asAndroidPath())
                native.translate(distPx, distPx)
                native.drawPath(path.asAndroidPath(), darkPaint)
                native.translate(-2f * distPx, -2f * distPx)
                native.drawPath(path.asAndroidPath(), lightPaint)
                native.restore()
            }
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
            .clip(shape)
            .neuRaised(shape)
            .background(NeuSky.raisedBrush, shape)
    ) { content() }
}

/** The carved inset well. */
@Composable
fun NeuInsetWell(
    shape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(modifier.neuInset(shape)) { content() }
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
                    Modifier.background(NeuSky.toggleOnBrush, track)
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
                        Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF0FDF4)))
                    } else {
                        Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFE1EFFA)))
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
            .clip(shape)
            .neuRaised(shape, blur = 7.dp, distance = 3.dp)
            .background(Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFDCECF9))), shape),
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
            .background(Color.White.copy(alpha = 0.52f))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

/** Eyebrow section header. */
@Composable
fun NeuSectionEyebrow(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = NeuSky.skyEyebrow,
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
            .clip(shape)
            .neuRaised(shape, blur = 10.dp, distance = 4.dp)
            .background(NeuSky.raisedBrush, shape)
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
                color = NeuSky.ink,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
            Text(subtitle, color = NeuSky.inkSecondary, fontSize = 11.5.sp, maxLines = 1)
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = NeuSky.inkMuted,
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
                        .background(NeuSky.raisedBrush, shape)
                }
            )
            .border(
                1.5.dp,
                if (selected) Color(0xFF0284C7).copy(alpha = 0.65f) else Color.White.copy(alpha = 0.95f),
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
                color = NeuSky.ink,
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
                            color = NeuSky.inkFaint,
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
    labelColor: Color = NeuSky.ink
) {
    val shape = RoundedCornerShape(50)
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier
            .clip(shape)
            .neuRaised(shape, blur = 9.dp, distance = 3.dp)
            .background(NeuSky.raisedBrush, shape)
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
            .clip(shape)
            .background(brush, shape)
            .neuScaleOnPress(interactions)
            .clickable(interactionSource = interactions, indication = null) { onClick() }
            .padding(horizontal = 16.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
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
                .background(Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFDCECF9))))
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(tone))
            Text(message.orEmpty(), color = NeuSky.ink, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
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
                .background(NeuSky.scrim)
                .clickable(
                    interactionSource = scrimInteractions, indication = null
                ) { onDismiss() },
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        translationY = (1f - progress) * size.height
                        alpha = 0.4f + 0.6f * progress
                    }
                    .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                    .background(NeuSky.sheetBrush)
                    .border(
                        1.5.dp,
                        Color.White.copy(alpha = 0.96f),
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
                        .background(Color(0xFF9BB9D4))
                )
                Spacer(Modifier.height(14.dp))
                content()
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}

/** The AetherCast emblem: hexagon ring + play + signal dot on the brand gradient tile. */
@Composable
fun NeuBrandEmblem(modifier: Modifier = Modifier, tile: Dp = 44.dp) {
    Box(
        modifier
            .size(tile)
            .clip(RoundedCornerShape(16.dp))
            .background(NeuSky.brandBrush)
            .border(1.5.dp, Color.White.copy(alpha = 0.95f), RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(tile * 0.62f)) {
            val stroke = 1.9f * (size.minDimension / 28f)
            val r = size.minDimension / 2f - stroke * 1.2f
            val cx = size.width / 2f
            val cy = size.height / 2f
            val hexPath = Path().apply {
                for (i in 0 until 6) {
                    val angle = Math.toRadians((90 + 60 * i).toDouble())
                    val px = cx + (r * Math.cos(angle)).toFloat()
                    val py = cy - (r * Math.sin(angle)).toFloat()
                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            drawPath(hexPath, Color.White.copy(alpha = 0.78f), style = Stroke(width = stroke))
            val play = Path().apply {
                moveTo(cx - r * 0.32f, cy - r * 0.42f)
                lineTo(cx + r * 0.42f, cy)
                lineTo(cx - r * 0.32f, cy + r * 0.42f)
                close()
            }
            drawPath(play, Color.White)
            drawCircle(
                Color(0xFF6EE7B7),
                radius = r * 0.16f,
                center = Offset(cx + r * 0.92f, cy - r * 0.92f)
            )
        }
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
    modifier: Modifier = Modifier
) {
    val dockShape = RoundedCornerShape(34.dp)
    val itemShape = RoundedCornerShape(26.dp)
    NeuRaisedPlate(dockShape, modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items.forEach { item ->
                val chosen = item.route == selected
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(itemShape)
                        .then(if (chosen) Modifier.neuInset(itemShape) else Modifier)
                        .clickable { onSelect(item.route) }
                        .padding(vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        item.icon,
                        contentDescription = null,
                        tint = if (chosen) Color(0xFF075985) else NeuSky.inkSecondary,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = item.label,
                        color = if (chosen) Color(0xFF075985) else NeuSky.inkSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = if (chosen) FontWeight.ExtraBold else FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
