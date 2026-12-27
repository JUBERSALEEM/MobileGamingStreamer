package com.jubersaleem.mobilegamingstreamer

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp

/**
 * Global motion settings: one switch plus pattern and speed, applied to every
 * sheet, popup, card switch, accordion, switch thumb and page transition.
 * No capture, encoder, audio or network behaviour is affected.
 */
@Composable
fun MotionSettingsPage(onBack: () -> Unit) {
    val p = LocalMgsPalette.current
    val config = LocalMgsMotion.current
    val update = rememberMgsMotionUpdater()
    val speedOptions = listOf(0.75f, 1f, 1.25f, 1.5f)

    Column(verticalArrangement = Arrangement.spacedBy(14.compactSpace)) {
        ClayPageHeader(
            eyebrow = "SETTINGS · STUDIO FEEL",
            title = "Motion",
            subtitle = "One switch for every transition",
            trailing = {
                MgsOverflowMenu(
                    entries = listOf(
                        MgsMenuEntry(
                            id = "toggle",
                            title = if (config.enabled) "Pause animations" else "Resume animations",
                            subtitle = "Global switch · applied everywhere",
                            icon = Icons.Rounded.AutoAwesome,
                            pigment = ClayPigment.Mint,
                            onClick = { update(config.copy(enabled = !config.enabled)) }
                        ),
                        MgsMenuEntry(
                            id = "reset",
                            title = "Reset to Calm · 1x",
                            subtitle = "Restore the default studio feel",
                            icon = Icons.Rounded.Refresh,
                            pigment = ClayPigment.Sky,
                            onClick = { update(MgsMotionConfig()) }
                        )
                    ),
                    contentDescription = "Motion actions"
                )
            }
        )

        ClaySurface(pigment = ClayPigment.Lavender, shape = RoundedCornerShape(28.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.compactSpace),
                verticalArrangement = Arrangement.spacedBy(12.compactSpace)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Motion & privacy", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Black)
                        Text("One switch each, applied everywhere", color = p.muted, fontSize = 11.5.compactSp)
                    }
                    MgsOverflowMenu(
                        entries = listOf(
                            MgsMenuEntry(
                                id = "pause",
                                title = if (config.enabled) "Pause animations" else "Resume animations",
                                subtitle = "Android animator scale is also respected",
                                icon = Icons.Rounded.AutoAwesome,
                                pigment = ClayPigment.Mint,
                                onClick = { update(config.copy(enabled = !config.enabled)) }
                            ),
                            MgsMenuEntry(
                                id = "reset",
                                title = "Reset to Calm · 1x",
                                subtitle = "Restore default pattern and speed",
                                icon = Icons.Rounded.Refresh,
                                pigment = ClayPigment.Sky,
                                onClick = { update(MgsMotionConfig()) }
                            )
                        ),
                        contentDescription = "Motion & privacy actions"
                    )
                }
                MgsSwitchPillRow(
                    title = "Animations",
                    subtitle = if (config.enabled) "Every transition is live" else "Static · motion is paused",
                    checked = config.enabled,
                    onCheckedChange = { update(config.copy(enabled = it)) },
                    icon = Icons.Rounded.AutoAwesome,
                    pigment = ClayPigment.Mint
                )
            }
        }

        Text(
            "PATTERN · LEFT RIGHT UP DOWN",
            color = p.accentDeep,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.4.sp,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
        MgsMotionPattern.entries.forEachIndexed { index, pattern ->
            val selected = config.pattern == pattern
            val activeColor by animateFloatAsState(
                targetValue = if (selected) 1f else 0f,
                animationSpec = tween(config.duration(200)),
                label = "motionPatternActive"
            )
            val pigment = ClayPigment.forCard(index)
            val shape = RoundedCornerShape(28.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .clayMaterial(
                        p, shape, if (selected) pigment.stops(p)[1] else p.surface,
                        rank = ClayRank.Control,
                        state = MgsSurfaceState(selected = selected),
                        neutralFill = !selected,
                        pigment = pigment
                    )
                    .border(
                        1.dp,
                        if (selected) Color.White.copy(alpha = .9f) else p.clayEdge.copy(alpha = .35f),
                        shape
                    )
                    .selectable(
                        selected = selected,
                        role = Role.RadioButton,
                        onClick = { update(config.copy(pattern = pattern)) }
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(
                            pattern.label,
                            color = p.text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (selected) {
                            Text(
                                "ACTIVE",
                                color = p.successDeep,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = .8.sp
                            )
                        }
                    }
                    Text(pattern.detail, color = p.muted, fontSize = 10.5.compactSp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        repeat(3) { bar ->
                            Box(
                                Modifier
                                    .size(width = 60.dp, height = 6.dp)
                                    .graphicsLayer {
                                        translationX = when (pattern) {
                                            MgsMotionPattern.SLIDE -> (1f - activeColor) * (if (bar == 1) 14f else -14f)
                                            MgsMotionPattern.CALM -> (1f - activeColor) * 5f
                                            else -> 0f
                                        }
                                        translationY = when (pattern) {
                                            MgsMotionPattern.RISE, MgsMotionPattern.DEPTH -> (1f - activeColor) * 8f
                                            else -> 0f
                                        }
                                        scaleX = when (pattern) {
                                            MgsMotionPattern.SPRING, MgsMotionPattern.DEPTH -> .85f + .15f * activeColor
                                            else -> 1f
                                        }
                                        alpha = if (pattern == MgsMotionPattern.FADE) .35f + .65f * activeColor else 1f
                                    }
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (selected) pigment.dot(p).copy(alpha = .55f)
                                        else p.inset
                                    )
                            )
                        }
                    }
                }
            }
        }

        Text(
            "SPEED",
            color = p.accentDeep,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.4.sp,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(50))
                .background(if (p.isDark) p.inset else Color.White.copy(alpha = .92f))
                .selectableGroup()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            speedOptions.forEach { speed ->
                val selected = (config.speed - speed) < 0.01f
                Box(
                    Modifier.weight(1f).heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) p.primary else Color.Transparent)
                        .selectable(
                            selected = selected,
                            role = Role.RadioButton,
                            onClick = { update(config.copy(speed = speed)) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "${speed}x",
                        color = if (selected) p.onPrimary else p.text,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        Text(
            "Pattern and speed are global: every press spring, row reveal, tab swap, page change and sheet reads them. Direction is not a setting — forward and back always animate the same way.",
            color = p.muted,
            fontSize = 11.compactSp,
            lineHeight = 15.compactLineSp,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
        ClayButton(
            label = "DONE",
            onClick = onBack,
            modifier = Modifier.fillMaxWidth(),
            style = ClayButtonStyle.Filled,
            icon = Icons.Rounded.Tune
        )
    }
}
