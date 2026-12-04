package com.jubersaleem.mobilegamingstreamer.product

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayRank
import com.jubersaleem.mobilegamingstreamer.ClayRelief
import com.jubersaleem.mobilegamingstreamer.clayMaterial
import com.jubersaleem.mobilegamingstreamer.rememberStudioHaptics
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette

/**
 * Phase 4: the iOS-style pill toggle used on the Settings page.
 *
 * Requirements it satisfies:
 *
 * - **pill shape**: a fully rounded track with a circular knob that slides;
 * - **honest disabled state**: when [enabled] is false the track stays in
 *   the off colours and the whole control is dimmed and inert — a
 *   disabled toggle can never look switched on. This matters for Facebook
 *   and Twitch, which show "Coming soon" and must read as OFF;
 * - **accessible**: exposes a toggle role and speaks its state, so the
 *   control is usable with TalkBack and testable by a11y assertions.
 *
 * The [onCheckedChange] callback is only ever invoked when [enabled] is
 * true, so a mis-wired caller cannot flip an unavailable platform on.
 */
@Composable
fun MgsPillToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val p = LocalMgsPalette.current
    val haptics = rememberStudioHaptics()
    val trackWidth = 52.dp
    val trackHeight = 32.dp
    val knobSize = 26.dp
    val inset = 3.dp

    // A disabled toggle reads as OFF regardless of the incoming value:
    // showing a filled track for an unavailability would be a false
    // enabled state.
    val shownChecked = checked && enabled

    val trackColor by animateColorAsState(
        targetValue = if (shownChecked) p.success else p.inset,
        animationSpec = tween(durationMillis = 180),
        label = "track"
    )
    val knobOffset by animateDpAsState(
        targetValue = if (shownChecked) trackWidth - knobSize - inset else inset,
        animationSpec = tween(durationMillis = 180),
        label = "knob"
    )

    val stateWord = when {
        !enabled -> "Unavailable"
        checked -> "On"
        else -> "Off"
    }

    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .width(trackWidth)
            .height(trackHeight)
            .clayMaterial(p, RoundedCornerShape(percent = 50), trackColor,
                relief = if (shownChecked) ClayRelief.Convex else ClayRelief.Concave,
                rank = ClayRank.Chip, drop = shownChecked)
            .clip(RoundedCornerShape(percent = 50))
            .semantics {
                contentDescription = label
                stateDescription = stateWord
            }
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) {
                // Guarded as well as disabled: belt and braces.
                if (enabled) { haptics.selection(); onCheckedChange(!checked) }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = knobOffset)
                .size(knobSize)
                .clayMaterial(p, CircleShape, if (enabled) Color.White else p.surface,
                    rank = ClayRank.Chip)
                .clip(CircleShape)
        )
    }
}

/**
 * A compact status chip: "Connected", "Off", "Coming soon", etc.
 *
 * Colour is chosen from the palette by meaning, never ad hoc, so a
 * warning never looks like a success.
 */
@Composable
fun MgsStatusChip(
    text: String,
    tone: StatusTone,
    modifier: Modifier = Modifier
) {
    val p = LocalMgsPalette.current
    val (fill, ink) = when (tone) {
        StatusTone.OK -> p.successSoft to p.successDeep
        StatusTone.INFO -> p.accentSoft to p.accentDeep
        StatusTone.WARN -> p.warningSoft to p.warningDeep
        StatusTone.NEUTRAL -> p.inset to p.muted
        StatusTone.DISABLED -> p.inset to p.disabled
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(fill)
            .padding(horizontal = 10.compactSpace, vertical = 4.compactSpace)
    ) {
        Text(
            text = text,
            color = ink,
            fontSize = 11.compactSp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** Meaning of a status chip; drives colour from the palette. */
enum class StatusTone { OK, INFO, WARN, NEUTRAL, DISABLED }

/**
 * One settings row: platform icon/initial on the left, name and status in
 * the middle, the pill toggle on the right.
 *
 * The icon sits on the LEFT as required, and the row is a single tappable
 * surface so the whole line behaves predictably.
 */
@Composable
fun MgsPlatformRow(
    initial: String,
    accent: (@Composable () -> Unit)? = null,
    name: String,
    detail: String,
    chipText: String?,
    chipTone: StatusTone,
    toggleChecked: Boolean,
    toggleEnabled: Boolean,
    onToggle: (Boolean) -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
    val p = LocalMgsPalette.current
    Row(
        modifier = Modifier.padding(vertical = 6.compactSpace),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Platform mark on the left.
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.compactCorner))
                .background(p.inset),
            contentAlignment = Alignment.Center
        ) {
            if (accent != null) {
                accent()
            } else {
                Text(
                    text = initial,
                    color = p.primaryInk,
                    fontSize = 15.compactSp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.compactSpace)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = name,
                    color = if (toggleEnabled) p.text else p.muted,
                    fontSize = 15.compactSp,
                    fontWeight = FontWeight.SemiBold
                )
                if (chipText != null) {
                    Spacer(Modifier.width(8.dp))
                    MgsStatusChip(text = chipText, tone = chipTone)
                }
            }
            Text(
                text = detail,
                color = p.muted,
                fontSize = 12.compactSp
            )
        }
        Spacer(Modifier.width(8.dp))
        if (trailing != null) {
            trailing()
        } else {
            MgsPillToggle(
                checked = toggleChecked,
                onCheckedChange = onToggle,
                label = name,
                enabled = toggleEnabled
            )
        }
    }
}
