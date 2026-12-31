package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.sceneengine.CompactUiMetrics
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.TextField
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Visual weight of a clay button. */
enum class ClayButtonStyle { Filled, Raised, Inset }

/**
 * Semantic tones for clay pills and badges.
 *
 * Live is teal (an active broadcast is a live/technical state), Active is
 * green (a healthy ready state), Idle is graphite (a truthful standby, never
 * a lit-up false positive), Accent is violet (informational highlights),
 * Warning is amber (degraded or action-needed states that are not errors)
 * and Alert is red, reserved for errors and destructive states.
 */
enum class ClayTone { Live, Active, Idle, Accent, Info, Warning, Alert }

/** One destination of the clay navigation dock. */
data class ClayNavItem(
    val route: String,
    val label: String,
    val icon: ImageVector
)

/**
 * Primary clay control, following the ProGlass button template (Control rank).
 * Filled buttons are the primary-colour block for the single most important
 * action on a card. Raised buttons are soft surface slabs for secondary actions.
 * Inset buttons are recessed wells for tertiary actions. Each button presses
 * into a concave bevel, as in ProGlass. Every button meets the 48dp minimum
 * touch target and exposes its label to accessibility services.
 */
@Composable
fun ClayButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: ClayButtonStyle = ClayButtonStyle.Filled,
    icon: ImageVector? = null,
    leadingContent: (@Composable () -> Unit)? = null
) {
    val haptics = rememberStudioHaptics()
    val p = LocalMgsPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = tween(durationMillis = CompactUiMetrics.PRESS_MS),
        label = "clayButtonScale"
    )
    val pressFraction by animateFloatAsState(
        targetValue = if (pressed && enabled) 1f else 0f,
        animationSpec = tween(durationMillis = CompactUiMetrics.PRESS_MS),
        label = "clayButtonPress"
    )
    val glass = p.material == MgsMaterial.GLASS || p.material == MgsMaterial.HYBRID
    val shape = if (glass) RoundedCornerShape(50) else RoundedCornerShape(26.compactCorner)
    val contentColor = when {
        !enabled -> p.disabled
        style == ClayButtonStyle.Filled -> p.onPrimary
        else -> p.text
    }
    // ProGlass button template: Control rank, concave while pressed (press inverts the bevel).
    // Clay inverts the bevel on press. Glass and Neumorphism use [pressFraction] instead.
    val isClay = p.material == MgsMaterial.CLAY
    val relief = if (style == ClayButtonStyle.Inset || (isClay && pressed && enabled)) {
        ClayRelief.Concave
    } else {
        ClayRelief.Convex
    }
    val fillColor = if (!enabled) p.surfaceDeep else when (style) {
        ClayButtonStyle.Filled -> p.primary
        ClayButtonStyle.Raised -> p.surface
        ClayButtonStyle.Inset -> p.inset
    }
    Box(
        modifier = modifier
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClickLabel = label,
                role = Role.Button,
                onClick = { haptics.click(); onClick() }
            )
            .minimumInteractiveComponentSize() // Click/semantics encloses the full 48dp layout.
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clayMaterial(
                palette = p,
                shape = shape,
                fill = fillColor,
                relief = relief,
                rank = if (glass && style != ClayButtonStyle.Filled) ClayRank.Chip else ClayRank.Control,
                drop = style != ClayButtonStyle.Inset,
                state = MgsSurfaceState(pressed = pressFraction)
            )
            .clip(shape)
            .heightIn(min = if (glass) 40.dp else 48.dp)
            .padding(horizontal = 12.compactSpace, vertical = if (glass) 6.dp else 10.compactSpace),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.compactSpace)
        ) {
            when {
                leadingContent != null -> leadingContent()
                icon != null -> Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = contentColor
                )
            }
            Text(
                text = label,
                color = contentColor,
                fontSize = 12.compactSp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.weight(1f, fill = false),
                lineHeight = 16.compactLineSp,
                letterSpacing = 0.2.sp,
                maxLines = 2,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}

/**
 * Recessed clay text field. Colours come from the clay [MaterialTheme]
 * scheme. Technical values such as URLs and keys use [mono] so every
 * character stays distinguishable.
 */
@Composable
fun ClayTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    password: Boolean = false,
    singleLine: Boolean = true,
    mono: Boolean = false,
    leadingIcon: ImageVector? = null
) {
    val p = LocalMgsPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val glass = p.material == MgsMaterial.GLASS || p.material == MgsMaterial.HYBRID
    val fieldShape = if (glass && singleLine) RoundedCornerShape(50) else RoundedCornerShape(24.dp)
    // One surface owner: Material supplies editing/selection/IME, never a second border or fill.
    val fieldSurface = if (p.material == MgsMaterial.CLAY) Modifier.clayMaterial(
        p, fieldShape, p.elevated, rank = ClayRank.Control,
        state = MgsSurfaceState(focused = focused)
    ) else clayInsetModifier(fieldShape, rim = false, state = MgsSurfaceState(focused = focused))
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.then(fieldSurface),
        interactionSource = interactionSource,
        singleLine = singleLine,
        textStyle = TextStyle(fontFamily = if (mono) StudioMono else MaterialTheme.typography.bodyLarge.fontFamily),
        label = { Text(label, fontSize = 12.compactSp) },
        leadingIcon = if (leadingIcon != null) {
            {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = p.muted
                )
            }
        } else {
            null
        },
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        shape = fieldShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
            errorContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            errorIndicatorColor = Color.Transparent,
            focusedTextColor = p.text, unfocusedTextColor = p.text,
            cursorColor = p.primaryInk,
            focusedLabelColor = p.primaryInk, unfocusedLabelColor = p.muted
        )
    )
}

/**
 * Segmented clay selector carved into a recessed well. Options behave as a
 * radio group for accessibility services, with the chosen tile raised and
 * inked in deep violet.
 */
@Composable
fun ClayOptionGroup(
    title: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    suffix: String = "",
    /**
     * M2/M3 subset of [options] the user may pick (null = all).
     * Disabled options use muted semantic ink and no click target; the
     * pre-flight encoder probe and the bitrate policy supply these.
     */
    enabledOptions: Set<String>? = null
) {
    val haptics = rememberStudioHaptics()
    val p = LocalMgsPalette.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.compactSpace)) {
        Text(
            text = title.uppercase(),
            color = p.muted,
            fontSize = 9.compactSp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.1.sp
        )
        val rows = if (options.size > 4) options.chunked(2) else listOf(options)
        Column(Modifier.fillMaxWidth().then(clayInsetModifier(RoundedCornerShape(28.dp)))
            .selectableGroup().padding(5.compactSpace), verticalArrangement = Arrangement.spacedBy(4.compactSpace)) {
            rows.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.compactSpace)) {
                    row.forEach { option ->
                val chosen = option == selected
                val enabled = enabledOptions?.contains(option) ?: true
                val itemPigment = ClayPigment.forCard(options.indexOf(option).coerceAtLeast(0))
                val itemPalette = if (p.material == MgsMaterial.CLAY) p.forPigment(itemPigment) else p
                val itemShape = RoundedCornerShape(50)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .then(
                            if (p.material == MgsMaterial.CLAY) Modifier.clayMaterial(
                                palette = p,
                                shape = itemShape,
                                fill = if (chosen) itemPigment.stops(p)[1]
                                else mixColor(p.surface, itemPigment.stops(p)[1], .42f),
                                rank = if (chosen) ClayRank.Control else ClayRank.Chip,
                                drop = chosen,
                                state = MgsSurfaceState(selected = chosen),
                                pigment = itemPigment
                            ) else if (chosen) Modifier.clayMaterial(
                                palette = p,
                                shape = itemShape,
                                fill = p.elevated,
                                rank = ClayRank.Control,
                                state = MgsSurfaceState(selected = true)
                            ) else Modifier
                        )
                        .clip(itemShape)
                        .selectable(
                            selected = chosen,
                            enabled = enabled,
                            role = Role.RadioButton
                        ) {
                            if (StudioMotionPolicy.selectionFeedback(enabled, chosen)) {
                                haptics.selection(); onSelect(option)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = (if (option == "NEUMORPHISM") "NEU" else option) + suffix,
                        color = when {
                            !enabled -> p.disabled
                            chosen -> itemPalette.primaryInk
                            else -> itemPalette.muted
                        },
                        fontSize = 11.compactSp,
                        fontWeight = if (chosen) FontWeight.ExtraBold else FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        lineHeight = 15.compactLineSp,
                        maxLines = 2
                    )
                }

                    }
                    if (row.size < rows.first().size) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * Sculpted clay switch with explicit enabled / disabled / selected states.
 *
 * Unlike the plain Material3 Switch, the track is a clay pill: the thumb rides a convex
 * raised rail when ON (primary fill, ink thumb) and sinks into a concave recessed well when
 * OFF (surface-deep fill, highlight thumb). Disabled dims the whole control and removes the
 * touch target without changing the sculpted geometry. The 48dp slab meets the minimum
 * touch target and the whole control is a single toggleable node for accessibility.
 */
@Composable
fun ClaySwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val haptics = rememberStudioHaptics()
    val p = LocalMgsPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = tween(durationMillis = CompactUiMetrics.PRESS_MS),
        label = "claySwitchScale"
    )
    val trackW = 54.dp
    val trackH = 30.dp
    val thumb = 24.dp
    val padding = (trackH - thumb) / 2
    val motion = LocalMgsMotion.current
    val thumbX by animateDpAsState(
        targetValue = if (checked) (trackW - thumb - padding) else padding,
        animationSpec = tween(motion.duration(180), easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "claySwitchThumb"
    )
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .size(width = trackW, height = trackH)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.72f
            }
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Switch,
                enabled = enabled,
                onValueChange = { haptics.selection(); onCheckedChange(it) }
            )
            .then(
                if (checked) {
                    Modifier.clayMaterial(
                        palette = p, shape = shape, fill = p.primary,
                        relief = ClayRelief.Convex, rank = ClayRank.Control,
                        state = MgsSurfaceState(selected = checked, pressed = if (pressed) 1f else 0f)
                    )
                } else {
                    Modifier.clayMaterial(
                        palette = p, shape = shape, fill = p.surfaceDeep,
                        relief = ClayRelief.Concave, rank = ClayRank.Control,
                        drop = false, state = MgsSurfaceState(selected = checked)
                    )
                }
            )
            .clip(shape)
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbX)
                .size(thumb)
                .then(
                    if (checked) {
                        Modifier.clayMaterial(
                            palette = p, shape = CircleShape, fill = p.onPrimary,
                            relief = ClayRelief.Convex, rank = ClayRank.Chip,
                            state = MgsSurfaceState(selected = true)
                        )
                    } else {
                        Modifier.clayMaterial(
                            palette = p, shape = CircleShape, fill = p.highlight,
                            relief = ClayRelief.Convex, rank = ClayRank.Chip,
                            state = MgsSurfaceState.REST
                        )
                    }
                )
                .clip(CircleShape)
        )
    }
}

/**
 * Recessed clay switch row with an explanatory caption. The whole row is a
 * single switch control for accessibility services, so TalkBack announces
 * the title together with the on/off state.
 */
@Composable
fun ClayToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** Distinct pigment for this nested toggle row (CLAY material only). */
    pigment: ClayPigment? = null
) {
    val haptics = rememberStudioHaptics()
    val p = LocalMgsPalette.current
    val usePigment = pigment != null && p.material == MgsMaterial.CLAY
    val rowPalette = if (usePigment) p.forPigment(pigment!!) else p
    CompositionLocalProvider(LocalMgsPalette provides rowPalette) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .then(
                    if (usePigment) Modifier.clayMaterial(
                        p, RoundedCornerShape(28.dp), pigment!!.stops(p)[1],
                        rank = ClayRank.Control, pigment = pigment
                    )
                    else if (p.material == MgsMaterial.NEUMORPHISM)
                        Modifier.clayMaterial(p, RoundedCornerShape(24.compactCorner), p.elevated, rank = ClayRank.Control)
                    else clayInsetModifier(RoundedCornerShape(28.dp), state = MgsSurfaceState(selected = checked))
                )
                .toggleable(value = checked, role = Role.Switch, onValueChange = { haptics.selection(); onCheckedChange(it) })
                .padding(horizontal = 14.compactSpace, vertical = 12.compactSpace),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.compactSpace)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.compactSpace)
            ) {
                Text(title, color = rowPalette.text, fontSize = 12.compactSp, fontWeight = FontWeight.SemiBold)
                Text(description, color = rowPalette.muted, fontSize = 10.compactSp, lineHeight = 14.compactLineSp)
            }
            ClaySwitch(checked = checked, onCheckedChange = { _ -> }, modifier = Modifier)
        }
    }
}

/**
 * Bottom clay navigation dock. Destinations behave as tabs for accessibility
 * services; the icon is decorative because the visible label already names
 * each destination.
 */
@Composable
fun ClayNavDock(
    items: List<ClayNavItem>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    NeuNavDock(items = items, selected = selected, onSelect = onSelect, modifier = modifier,
        selectedState = MgsSurfaceState(selected = true))
}

/** Sculpted clay dialog used for every modal prompt. */
@Composable
fun ClayDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    confirmEnabled: Boolean = true,
    dismissLabel: String = "CANCEL",
    body: @Composable ColumnScope.() -> Unit
) {
    val p = LocalMgsPalette.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = modifier
                .studioPopupEntrance()
                .dismissOnLongDownSwipe(onDismiss)
                .padding(horizontal = 22.compactSpace)
                .widthIn(max = 460.dp)
                .then(clayRaisedModifier(RoundedCornerShape(32.compactCorner), ClayDepth.Deep))
                .padding(22.compactSpace),
            verticalArrangement = Arrangement.spacedBy(14.compactSpace)
        ) {
            Text(title, color = p.text, fontSize = 17.compactSp, fontWeight = FontWeight.Black)
            Column(verticalArrangement = Arrangement.spacedBy(12.compactSpace)) { body() }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.compactSpace)
            ) {
                ClayButton(
                    label = dismissLabel,
                    onClick = onDismiss,
                    style = ClayButtonStyle.Raised,
                    modifier = Modifier.weight(1f)
                )
                ClayButton(
                    label = confirmLabel,
                    onClick = onConfirm,
                    enabled = confirmEnabled,
                    style = ClayButtonStyle.Filled,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * Recessed clay pill used for status and metadata. The well stays neutral
 * clay and the tone shows only in the dot and the label ink, from the shared
 * palette — teal for live, green for healthy, graphite for standby, violet
 * for information, amber for degraded states and red for errors.
 */
@Composable
fun ClayStatusPill(
    label: String,
    tone: ClayTone,
    modifier: Modifier = Modifier
) {
    val p = LocalMgsPalette.current
    val accent = tone.accent()
    val ink = when (tone) {
        ClayTone.Live -> p.accentDeep
        ClayTone.Active -> p.successDeep
        ClayTone.Idle -> p.muted
        ClayTone.Accent -> p.primaryInk
        ClayTone.Info -> p.accentDeep
        ClayTone.Warning -> p.warningDeep
        ClayTone.Alert -> p.dangerDeep
    }
    val fill = if (tone == ClayTone.Idle) p.inset else accent.container(p)
    Row(
        modifier = modifier
            .clayMaterial(p, RoundedCornerShape(50), fill,
                relief = ClayRelief.Concave, rank = ClayRank.Chip, drop = false)
            .padding(horizontal = 12.compactSpace, vertical = 8.compactSpace),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.compactSpace)
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(accent.solid(p)))
        Text(
            text = label,
            color = ink,
            fontSize = 10.compactSp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp
        )
    }
}

/** Shared recessed instrument bay for grouped live controls and setup readouts. */
@Composable
fun ClayInstrumentBay(
    modifier: Modifier = Modifier,
    /** Distinct pigment for this nested bay; null keeps the neutral recessed well. */
    pigment: ClayPigment? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalMgsPalette.current
    val usePigment = pigment != null && p.material == MgsMaterial.CLAY
    val bayPalette = if (usePigment) p.forPigment(pigment!!) else p
    val bayFill = if (usePigment) pigment!!.stops(p)[1] else p.inset
    CompositionLocalProvider(LocalMgsPalette provides bayPalette) {
        Column(modifier.fillMaxWidth().clayMaterial(p, RoundedCornerShape(24.dp), bayFill,
            relief = ClayRelief.Concave, rank = ClayRank.Control, drop = false,
            pigment = if (usePigment) pigment else null)
            .padding(10.compactSpace), verticalArrangement = Arrangement.spacedBy(8.compactSpace),
            content = content)
    }
}

/**
 * Recessed clay statistic tile. Values are technical readouts, so they use
 * the monospace face and turn teal while the measured path is active.
 */
@Composable
fun ClayStat(
    label: String,
    value: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    pigment: ClayPigment? = null
) {
    val p = LocalMgsPalette.current
    val usePigment = pigment != null && p.material == MgsMaterial.CLAY
    val tilePalette = if (usePigment) p.forPigment(pigment!!) else p
    CompositionLocalProvider(LocalMgsPalette provides tilePalette) {
    Column(
        modifier = modifier
            .clayMaterial(
                p, RoundedCornerShape(18.compactCorner),
                if (usePigment) pigment!!.stops(p)[1]
                else if (active) mixColor(p.inset, ClayAccent.Info.container(p), 0.55f) else p.inset,
                relief = ClayRelief.Concave, rank = ClayRank.Control, drop = false,
                pigment = pigment
            )
            .padding(horizontal = 12.compactSpace, vertical = 10.compactSpace),
        verticalArrangement = Arrangement.spacedBy(5.compactSpace)
    ) {
        Text(
            text = label.uppercase(),
            color = tilePalette.muted,
            fontSize = 8.compactSp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.9.sp
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.compactSpace)
        ) {
            Box(
                Modifier
                    .size(7.dp)
                    .background(if (active) tilePalette.accent else tilePalette.muted.copy(alpha = 0.5f), CircleShape)
            )
            Text(
                text = value,
                color = if (active) tilePalette.accentDeep else tilePalette.text,
                fontSize = 11.compactSp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = StudioMono,
                maxLines = 1
            )
        }
    }
    }
}

/** Clay menu row used by the settings and about menus. */
@Composable
fun ClayMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: ClayAccent = ClayAccent.Primary,
    /** Optional multi-colour pastel clay pigment for this individual menu card. */
    pigment: ClayPigment? = null,
    /** Optional trailing count/state badge, e.g. "10 SECTIONS". */
    badge: String? = null,
    /** Optional top-right vertical three-dot list popup entries. */
    overflowEntries: List<MgsMenuEntry> = emptyList()
) {
    val haptics = rememberStudioHaptics()
    val p = LocalMgsPalette.current
    val usePigment = pigment != null && p.material == MgsMaterial.CLAY
    val rowPalette = if (usePigment) p.forPigment(pigment!!) else p
    val shape = RoundedCornerShape(50)
    val source = remember { MutableInteractionSource() }
    val rowPressed by source.collectIsPressedAsState()
    val pressFraction by animateFloatAsState(
        targetValue = if (rowPressed) 1f else 0f,
        animationSpec = tween(durationMillis = CompactUiMetrics.PRESS_MS),
        label = "clayMenuPress"
    )
    CompositionLocalProvider(LocalMgsPalette provides rowPalette) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clayMaterial(
                    palette = p, shape = shape,
                    fill = if (usePigment) pigment!!.stops(p)[1] else p.surface,
                    rank = ClayRank.Control, drop = true,
                    state = MgsSurfaceState(pressed = pressFraction),
                    neutralFill = !usePigment, pigment = pigment
                )
                .clip(shape)
                .clickable(
                    interactionSource = source,
                    indication = null,
                    onClickLabel = title,
                    role = Role.Button,
                    onClick = { haptics.click(); onClick() }
                )
                .heightIn(min = 48.dp)
                .padding(horizontal = 14.compactSpace, vertical = 13.compactSpace),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.compactSpace)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clayMaterial(
                        p, CircleShape,
                        if (usePigment) pigment!!.badgeFill(p) else accent.container(p),
                        rank = ClayRank.Control, drop = false
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp),
                    tint = if (usePigment) pigment!!.badgeInk(p) else accent.ink(p)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.compactSpace)
            ) {
                Text(title, color = rowPalette.text, fontSize = 13.compactSp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = rowPalette.muted, fontSize = 10.compactSp, lineHeight = 14.compactLineSp)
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
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = rowPalette.muted
                )
            }
        }
    }
}

/**
 * Small raised clay icon button. The 48dp slab meets the minimum touch
 * target and the icon description becomes the button's click label.
 */
@Composable
fun ClayIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberStudioHaptics()
    val p = LocalMgsPalette.current
    val shape = CircleShape
    val source = remember { MutableInteractionSource() }
    val buttonPressed by source.collectIsPressedAsState()
    val pressFraction by animateFloatAsState(
        targetValue = if (buttonPressed) 1f else 0f,
        animationSpec = tween(durationMillis = CompactUiMetrics.PRESS_MS),
        label = "clayIconPress"
    )
    Box(
        modifier = modifier
            .size(48.dp)
            .then(clayRaisedModifier(shape, ClayDepth.Subtle, MgsSurfaceState(pressed = pressFraction)))
            .clickable(
                interactionSource = source,
                indication = null,
                onClickLabel = contentDescription,
                role = Role.Button,
                onClick = { haptics.click(); onClick() }
            ),
        contentAlignment = Alignment.Center
    ) {
        // R2: the description is a real content description (screen
        // readers and UI tests find the button by it), not just a
        // click label.
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(19.dp),
            tint = p.primaryInk
        )
    }
}

/**
 * Circular tinted clay orb that seats a section icon on the shared clay.
 * Raised, so it can sit on flat card surfaces and inside recessed wells alike.
 * A luminous rim matches the icon ink and gives every badge a sculpted,
 * colourful edge without an image asset.
 */
@Composable
fun ClayIconBadge(
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    val p = LocalMgsPalette.current
    Box(
        modifier = modifier
            .size(36.dp)
            .clayMaterial(palette = p, shape = CircleShape, fill = containerColor, rank = ClayRank.Control)
            .border(1.dp, contentColor.copy(alpha = if (p.isDark) 0.36f else 0.24f), CircleShape)
            .clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = contentColor
        )
    }
}

/** Sculpted circular clay colour orb used by the appearance palette preview. */
@Composable
fun ClaySwatch(color: Color, modifier: Modifier = Modifier) {
    val p = LocalMgsPalette.current
    Box(modifier.height(44.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(34.dp)
                .clayMaterial(p, CircleShape, color, rank = ClayRank.Chip, drop = true)
                .border(1.dp, p.edge.copy(alpha = 0.65f), CircleShape)
                .clip(CircleShape)
        )
    }
}

/** Page title block with a colour-coded clay eyebrow pip. */
@Composable
fun ClayPageHeader(
    eyebrow: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    accent: ClayAccent = ClayAccent.Primary,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    val p = LocalMgsPalette.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.compactSpace)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.compactSpace)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.compactSpace)
            ) {
                Box(
                    Modifier
                        .size(9.dp)
                        .clayMaterial(p, CircleShape, accent.solid(p), rank = ClayRank.Chip, drop = false)
                        .clip(CircleShape)
                )
                Text(
                    text = eyebrow.uppercase(),
                    color = accent.ink(p),
                    fontSize = 10.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.6.sp
                )
            }
            Text(
                text = title,
                modifier = Modifier.semantics { heading() },
                color = p.text,
                fontSize = 23.compactSp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.3).sp
            )
            Text(
                text = subtitle,
                color = p.muted,
                fontSize = 12.compactSp,
                lineHeight = 17.compactLineSp
            )
        }
        if (trailing != null) trailing()
    }
}

/** Section caption used inside clay cards, led by a semantic colour pip. */
@Composable
fun ClaySectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    tone: ClayTone = ClayTone.Accent,
    pigment: ClayPigment? = null
) {
    val p = LocalMgsPalette.current
    val accent = tone.accent()
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.compactSpace)
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(pigment?.dot(p) ?: accent.solid(p)))
        Text(
            text = text.uppercase(),
            color = accent.ink(p),
            fontSize = 10.compactSp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.4.sp
        )
    }
}

/**
 * Key/value line used by the system status card. Values are technical
 * readouts in the monospace face; a live value turns teal and its dot fades
 * in instead of snapping, so state changes read as a gentle transition.
 */
@Composable
fun ClayKeyValueRow(
    label: String,
    value: String,
    accent: Boolean = false,
    modifier: Modifier = Modifier,
    /** Distinct pigment for this nested readout pill (CLAY material only). */
    pigment: ClayPigment? = null
) {
    val p = LocalMgsPalette.current
    val glass = p.material == MgsMaterial.GLASS || p.material == MgsMaterial.HYBRID
    val usePigment = pigment != null && p.material == MgsMaterial.CLAY
    val rowPalette = if (usePigment) p.forPigment(pigment!!) else p
    val dotAlpha by animateFloatAsState(
        targetValue = if (accent) 1f else 0.55f,
        animationSpec = tween(durationMillis = 350),
        label = "keyValueDot"
    )
    CompositionLocalProvider(LocalMgsPalette provides rowPalette) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .then(
                    if (usePigment) Modifier.clayMaterial(
                        p, RoundedCornerShape(50), pigment!!.stops(p)[1],
                        rank = ClayRank.Control, drop = false, pigment = pigment
                    )
                    else if (p.material == MgsMaterial.NEUMORPHISM)
                        clayInsetModifier(RoundedCornerShape(20.compactCorner))
                    else Modifier.clayMaterial(p, RoundedCornerShape(50), p.elevated, rank = ClayRank.Control, drop = false)
                )
                .padding(horizontal = 12.compactSpace, vertical = 10.compactSpace),
            horizontalArrangement = Arrangement.spacedBy(12.compactSpace),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = if (p.material == MgsMaterial.NEUMORPHISM) p.text else rowPalette.muted,
                fontSize = 12.compactSp, lineHeight = 18.compactLineSp,
                modifier = Modifier.weight(1f))
            Row(
                modifier = (if (glass) Modifier.widthIn(max = 180.dp) else Modifier.weight(1f, fill = false))
                    .then(if (glass)
                        Modifier.clayMaterial(p, RoundedCornerShape(50), p.inset,
                            relief = ClayRelief.Concave, rank = ClayRank.Chip, drop = false)
                        else Modifier)
                    .padding(horizontal = 8.compactSpace, vertical = 3.compactSpace),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.compactSpace, Alignment.End)
            ) {
                Box(
                    Modifier
                        .size(7.dp)
                        .graphicsLayer { alpha = dotAlpha }
                        .background(
                            if (usePigment) pigment!!.dot(p)
                            else if (accent) p.accent else p.clayEdge,
                            CircleShape
                        )
                )
                Text(
                    text = value,
                    modifier = if (glass) Modifier.widthIn(max = 150.dp) else Modifier.weight(1f, fill = false),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    color = if (accent) rowPalette.accentDeep else rowPalette.text,
                    fontSize = 12.sp,
                    lineHeight = 18.compactLineSp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = StudioMono,
                    letterSpacing = 0.sp
                )
            }
        }
    }
}

/** Grooved divider used between clay rows. */
@Composable
fun ClayGroove(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .then(clayInsetModifier(RoundedCornerShape(3.compactCorner)))
    )
}

/** Row of small clay buttons that share the available width. */
@Composable
fun ClayButtonRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.compactSpace),
        content = content
    )
}
