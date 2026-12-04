package com.arcstream.studio.ui.components

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arcstream.studio.ui.model.SceneSourceKind
import com.arcstream.studio.ui.model.SceneZone
import com.arcstream.studio.ui.theme.ClayTint
import com.arcstream.studio.ui.theme.TintHue
import com.arcstream.studio.ui.theme.LocalArcPlate
import com.arcstream.studio.ui.theme.pale
import com.arcstream.studio.ui.theme.tinted

/*
 * Adding a source is orientation-aware:
 *
 *   1. what it is        — `SceneSourcePickerSheet`, the eight kinds and nothing else;
 *   2. portrait only     — `SceneZonePickerSheet`, choose a third; landscape adds the source immediately using the
 *      scene model's automatic placement.
 *
 * The previous version was a single sheet with a numbered chain (source → placement → apply) and an
 * Apply button that only woke up once both answers existed. That is a form: three states of one
 * dialogue, two of which are not decisions the user is making yet, and a final confirm for a choice
 * that had already been made twice. The user has to work out that the flow is a flow.
 *
 * In portrait, each popup asks exactly one question and choosing a third applies it immediately. In landscape, the
 * source picker is the only question; the scene engine places the chosen source automatically. Nothing waits behind
 * an Apply button or an irrelevant placement question.
 */

/**
 * Step 1 — **what to add**.
 *
 * Only the source cards. No steps, no placement, no apply button, no explanation of what will happen
 * next: tapping a card answers the question the popup asked.
 */
@Composable
fun SceneSourcePickerSheet(
    onPick: (SceneSourceKind) -> Unit,
    onClose: () -> Unit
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
            // The same grip every other sheet carries: it is the visual statement that this card can
            // be pulled down, and these two popups were the only ones in the app without it — the
            // gesture worked (the overlay owns it) but nothing said so, which is why they felt like
            // they could not be dismissed.
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(plate.grooveShadow.copy(alpha = 0.6f))
            )
            Spacer(modifier = Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                PillIconBadge(icon = Icons.Outlined.Add, clayTint = plate.tinted(TintHue.MINT))
                PillGap()
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Add a source",
                        fontSize = 15.compactSp,
                        fontWeight = FontWeight.ExtraBold,
                        color = plate.textPrimary
                    )
                    Text(
                        text = "What are you adding?",
                        fontSize = 11.compactSp,
                        lineHeight = 15.compactLineSp,
                        color = plate.textSecondary
                    )
                }
                Text(
                    text = "CLOSE",
                    fontSize = 9.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                    color = plate.textSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.compactCorner))
                        .clickable(onClick = onClose)
                        .padding(horizontal = 10.compactSpace, vertical = 6.compactSpace)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            SceneSourceKindGrid(onPick = onPick)
        }
    }
}

/**
 * Step 2 — **where it goes**, as one dropdown.
 *
 * A dropdown rather than three flat buttons because the question has one answer and the sheet should
 * show that answer before it is changed: the field states the band the source is in (or would land
 * in), and opening it is the deliberate act. Picking a band applies it immediately — there is no
 * confirm step to forget, and no way to leave the sheet with an answer that was never written.
 */
@Composable
fun SceneZonePickerSheet(
    label: String,
    current: SceneZone,
    onPick: (SceneZone) -> Unit,
    onKeep: () -> Unit
) {
    val plate = LocalArcPlate.current
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var open by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf(current) }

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
            // The same grip every other sheet carries: it is the visual statement that this card can
            // be pulled down, and these two popups were the only ones in the app without it — the
            // gesture worked (the overlay owns it) but nothing said so, which is why they felt like
            // they could not be dismissed.
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(plate.grooveShadow.copy(alpha = 0.6f))
            )
            Spacer(modifier = Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                PillIconBadge(icon = Icons.Outlined.Place, clayTint = plate.tinted(TintHue.SKY))
                PillGap()
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Where does it go?",
                        fontSize = 15.compactSp,
                        fontWeight = FontWeight.ExtraBold,
                        color = plate.textPrimary
                    )
                    Text(
                        text = "$label · spans the full width of the band",
                        fontSize = 11.compactSp,
                        lineHeight = 15.compactLineSp,
                        color = plate.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "CANCEL",
                    fontSize = 9.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                    color = plate.textSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.compactCorner))
                        .clickable(onClick = onKeep)
                        .padding(horizontal = 10.compactSpace, vertical = 6.compactSpace)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // ---------------------------------------------------------------- the field
            val fieldShape = RoundedCornerShape(18.compactCorner)
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "PLACEMENT",
                    fontSize = 8.5.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                    color = plate.textSecondary,
                    modifier = Modifier.padding(start = 4.compactSpace, bottom = 5.compactSpace)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(fieldShape)
                        .background(plate.insetMid)
                        .clickable { open = !open }
                        .padding(horizontal = 14.compactSpace, vertical = 13.compactSpace),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(RoundedCornerShape(999.compactCorner))
                            .background(chosen.tint().fill)
                    )
                    Spacer(modifier = Modifier.width(9.dp))
                    Text(
                        text = chosen.optionTitle(),
                        fontSize = 12.5.compactSp,
                        fontWeight = FontWeight.ExtraBold,
                        color = plate.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Outlined.ExpandMore,
                        contentDescription = if (open) "Close the list" else "Open the list",
                        tint = plate.textSecondary,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer { rotationZ = if (open) 180f else 0f }
                    )
                }

                AnimatedVisibility(
                    visible = open,
                    enter = fadeIn(tween(120)) + expandVertically(tween(160)),
                    exit = fadeOut(tween(100)) + shrinkVertically(tween(140))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.compactSpace)
                            .clip(fieldShape)
                            .background(plate.insetLight.copy(alpha = 0.55f))
                            .padding(6.compactSpace),
                        verticalArrangement = Arrangement.spacedBy(4.compactSpace)
                    ) {
                        SceneZone.entries.forEach { zone ->
                            val active = zone == chosen
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(13.compactCorner))
                                    .background(if (active) plate.insetMid else plate.insetLight.copy(alpha = 0.01f))
                                    .clickable {
                                        // The answer is applied by the tap that states it.
                                        chosen = zone
                                        open = false
                                        onPick(zone)
                                    }
                                    .padding(horizontal = 10.compactSpace, vertical = 10.compactSpace),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PillIconBadge(icon = zone.icon(), clayTint = zone.tint(), size = 26.dp)
                                Spacer(modifier = Modifier.width(9.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = zone.optionTitle(),
                                        fontSize = 11.5.compactSp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = plate.textPrimary
                                    )
                                    Text(
                                        text = zone.optionDetail(),
                                        fontSize = 9.compactSp,
                                        lineHeight = 12.compactLineSp,
                                        color = plate.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (active) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = plate.statusGreen,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The eight kinds, as a 2-up grid of cards — the only content of the first popup.
 *
 * Each card is a tappable answer, not a step: it states what the source is in a word, and the tap is
 * what moves the flow to the placement question.
 */
@Composable
private fun SceneSourceKindGrid(onPick: (SceneSourceKind) -> Unit) {
    val plate = LocalArcPlate.current
    Column(verticalArrangement = Arrangement.spacedBy(7.compactSpace)) {
        SceneSourceKind.entries.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.compactSpace)
            ) {
                row.forEach { kind ->
                    val tint = kind.clayTint()
                    NeuRaisedSurface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(15.compactCorner),
                        cornerRadius = 15.dp,
                        elevation = 3.dp,
                        clayTint = tint.pale(0.3f),
                        onClick = { onPick(kind) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.compactSpace, vertical = 10.compactSpace),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PillIconBadge(icon = kind.icon(), clayTint = tint, size = 26.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = kind.label,
                                    fontSize = 10.5.compactSp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = plate.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = when (kind) {
                                        SceneSourceKind.SCREEN -> "Share this screen, live"
                                        SceneSourceKind.CAMERA -> "Live face cam"
                                        SceneSourceKind.IMAGE -> "A picture file"
                                        SceneSourceKind.VIDEO -> "A looping clip"
                                        SceneSourceKind.TEXT -> "A line of copy"
                                        SceneSourceKind.CHAT -> "Messages on screen"
                                        SceneSourceKind.ALERT -> "New follower, sub"
                                        SceneSourceKind.TIMER -> "Countdown, clock"
                                    },
                                    fontSize = 8.5.compactSp,
                                    color = plate.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

/** "Top third" is the model's name; the dropdown reads as a plain answer. */
private fun SceneZone.optionTitle(): String = when (this) {
    SceneZone.TOP -> "Top"
    SceneZone.CENTRE -> "Middle"
    SceneZone.BOTTOM -> "Bottom"
}

private fun SceneZone.optionDetail(): String = when (this) {
    SceneZone.TOP -> "Banner, alert, chat"
    SceneZone.CENTRE -> "The stage — screen share, camera, video"
    SceneZone.BOTTOM -> "Camera strip, timer, credits"
}

private fun SceneZone.icon() = when (this) {
    SceneZone.TOP -> Icons.Outlined.KeyboardArrowUp
    SceneZone.CENTRE -> Icons.Outlined.CenterFocusStrong
    SceneZone.BOTTOM -> Icons.Outlined.KeyboardArrowDown
}

/**
 * Each band keeps the hue its row will carry on the canvas, so the dropdown previews the result.
 *
 * The hue comes from the theme rather than a fixed pastel, and is made safe for the ground: as a
 * `@Composable` it resolves against whatever theme is live, so the preview matches the canvas in both
 * light and dark.
 */
@Composable
private fun SceneZone.tint(): ClayTint = LocalArcPlate.current.tinted(
    when (this) {
        SceneZone.TOP -> TintHue.SKY
        SceneZone.CENTRE -> TintHue.MINT
        SceneZone.BOTTOM -> TintHue.LAVENDER
    }
)
