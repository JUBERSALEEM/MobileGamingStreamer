package com.jubersaleem.mobilegamingstreamer.product

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayDepth
import com.jubersaleem.mobilegamingstreamer.ClayPigment
import com.jubersaleem.mobilegamingstreamer.ClaySurface
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.forPigment
import com.jubersaleem.mobilegamingstreamer.destinations.OrientationAssignment
import com.jubersaleem.mobilegamingstreamer.clayMaterial
import com.jubersaleem.mobilegamingstreamer.ClayRank

/**
 * Phase 4: the two orientation patterns, as two lanes.
 *
 * Each lane shows the platforms currently assigned to it and the output it
 * will produce. Tapping a platform cycles it between the lanes, so either
 * platform can take either orientation — nothing here assumes YouTube is
 * landscape or that RTMP is portrait.
 *
 * The card renders the *same* [OrientationAssignment] objects the GO LIVE
 * path converts into [DestinationProfile]s, so what is shown is what will
 * be encoded. A refused combination is displayed as an explicit reason
 * above the lanes rather than being silently corrected.
 */
@Composable
fun OrientationLanesCard(
    assignments: List<OrientationAssignment.Assignment>,
    conflict: String?,
    usesBothOrientations: Boolean,
    onMove: (destinationId: String, lane: OrientationAssignment.Lane) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalMgsPalette.current
    val landscape = assignments.filter { it.lane == OrientationAssignment.Lane.LANDSCAPE }
    val portrait = assignments.filter { it.lane == OrientationAssignment.Lane.PORTRAIT }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.compactSpace)) {
        Text(
            text = "Orientation groups",
            color = p.text,
            fontSize = 15.compactSp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "Each card is an orientation group. Tap a platform’s Move button to change its output orientation. " +
                "Landscape and portrait can both use 720p/30; they are different pixel canvases.",
            color = p.muted,
            fontSize = 11.compactSp
        )

        if (conflict != null) {
            val warningPigment = ClayPigment.forCard(5)
            val warningPalette = p.forPigment(warningPigment)
            ClaySurface(shape = RoundedCornerShape(20.compactCorner), depth = ClayDepth.Medium, pigment = ClayPigment.forCard(0)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clayMaterial(
                            palette = p,
                            shape = RoundedCornerShape(20.compactCorner),
                            fill = warningPigment.stops(p)[1],
                            rank = ClayRank.Control,
                            drop = false,
                            pigment = warningPigment
                        )
                        .clip(RoundedCornerShape(20.compactCorner))
                        .padding(12.compactSpace)
                ) {
                    Text(
                        text = "Cannot start like this",
                        color = warningPalette.dangerDeep,
                        fontSize = 12.compactSp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = conflict,
                        color = warningPalette.warningDeep,
                        fontSize = 11.compactSp
                    )
                }
            }
        }

        LaneBlock(
            title = "Landscape",
            subtitle = if (landscape.isEmpty()) {
                "Nothing here yet"
            } else {
                outputLine(landscape) + " · " + dimensionsLine(landscape)
            },
            assignments = landscape,
            other = OrientationAssignment.Lane.PORTRAIT,
            onMove = onMove
        )
        LaneBlock(
            title = "Portrait",
            subtitle = if (portrait.isEmpty()) {
                "Nothing here yet"
            } else {
                outputLine(portrait) + " · " + dimensionsLine(portrait)
            },
            assignments = portrait,
            other = OrientationAssignment.Lane.LANDSCAPE,
            onMove = onMove
        )

        Text(
            text = when {
                conflict != null -> "Resolve the settings warning above. No encoder plan is confirmed yet."
                assignments.isEmpty() -> "Select platforms on Stream first."
                !usesBothOrientations ->
                    "One group is in use, so one encoder carries the stream."
                else ->
                    "Both groups are in use, so each gets its own encoder and " +
                        "its own orientation."
            },
            color = p.muted,
            fontSize = 10.compactSp
        )
    }
}

@Composable
private fun LaneBlock(
    title: String,
    subtitle: String,
    assignments: List<OrientationAssignment.Assignment>,
    other: OrientationAssignment.Lane,
    onMove: (String, OrientationAssignment.Lane) -> Unit
) {
    val p = LocalMgsPalette.current
    ClaySurface(shape = RoundedCornerShape(22.compactCorner), depth = ClayDepth.Medium, pigment = ClayPigment.forCard(1)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.compactSpace),
            verticalArrangement = Arrangement.spacedBy(6.compactSpace)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(width = if (title == "Portrait") 12.dp else 20.dp, height = 12.dp)
                        .clip(RoundedCornerShape(2.compactCorner))
                        .background(p.primary)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title,
                    color = p.text,
                    fontSize = 13.compactSp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(text = subtitle, color = p.muted, fontSize = 11.compactSp)
            if (assignments.isNotEmpty()) {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    assignments.forEach { assignment ->
                        PlatformPill(
                            label = assignment.label + " · Move to " + other.displayName,
                            onClick = { onMove(assignment.destinationId, other) }
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                }
                Text(
                    text = "Tap a platform to move it to the other group.",
                    color = p.muted,
                    fontSize = 10.compactSp
                )
            }
        }
    }
}

@Composable
private fun PlatformPill(label: String, onClick: () -> Unit) {
    val p = LocalMgsPalette.current
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(p.primarySoft)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 10.compactSpace, vertical = 5.compactSpace),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = p.primaryInk,
            fontSize = 11.compactSp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** `1440p60` style summary for a lane. */
private fun outputLine(assignments: List<OrientationAssignment.Assignment>): String {
    val first = assignments.firstOrNull() ?: return "—"
    return first.quality + "@" + first.fps
}

/** Real pixel dimensions, so the user sees what is actually sent. */
private fun dimensionsLine(assignments: List<OrientationAssignment.Assignment>): String {
    val first = assignments.firstOrNull() ?: return "—"
    val profile = first.toProfile()
    val (w, h) = profile.dimensions()
    return "${w}x$h"
}
