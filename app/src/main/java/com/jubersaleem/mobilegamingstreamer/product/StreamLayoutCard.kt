package com.jubersaleem.mobilegamingstreamer.product

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import com.jubersaleem.mobilegamingstreamer.ClayStatusPill
import com.jubersaleem.mobilegamingstreamer.ClaySurface
import com.jubersaleem.mobilegamingstreamer.ClayTone
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette

/**
 * The simple stream-layout choice for the Control Centre (device ask):
 * one wide stream, one vertical stream, or both at once — plain words,
 * no resolution/fps/bitrate decisions. Everything technical stays in
 * Auto quality and the advanced workspace.
 *
 * [current] is DERIVED from the real saved profiles (null = mixed or
 * nothing selected — no row is highlighted, nothing is invented). The
 * choice persists through the same per-destination profile save the
 * orientation lanes use, so what is shown is what will be encoded.
 */
enum class StreamLayout { LANDSCAPE, PORTRAIT, DUAL }

@Composable
fun StreamLayoutCard(
    current: StreamLayout?,
    verticalReady: Boolean,
    onSelect: (StreamLayout) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalMgsPalette.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Stream layout",
            color = p.text,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "Pick how the stream should be shaped. Auto handles the " +
                "resolution, frame rate and bitrate for you.",
            color = p.muted,
            fontSize = 11.sp
        )

        LayoutRow(
            title = "Landscape",
            description = "One wide stream — the classic gameplay view.",
            active = current == StreamLayout.LANDSCAPE,
            onClick = { onSelect(StreamLayout.LANDSCAPE) },
            icon = { landscapeIcon() }
        )
        LayoutRow(
            title = "Portrait",
            description = "One vertical stream — fills a phone screen.",
            active = current == StreamLayout.PORTRAIT,
            onClick = { onSelect(StreamLayout.PORTRAIT) },
            icon = { portraitIcon() }
        )
        LayoutRow(
            title = "Dual — wide + vertical",
            description = if (verticalReady) {
                "Two streams at once: wide on YouTube, vertical for phones."
            } else {
                "Two streams at once. Needs the vertical feed key — open the " +
                    "YouTube card to add it."
            },
            active = current == StreamLayout.DUAL,
            onClick = { onSelect(StreamLayout.DUAL) },
            icon = {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    landscapeIcon(small = true)
                    portraitIcon(small = true)
                }
            },
            trailing = if (current == StreamLayout.DUAL && !verticalReady) {
                "KEY NEEDED"
            } else {
                null
            }
        )

        Text(
            text = when (current) {
                StreamLayout.DUAL ->
                    "Both outputs run at once — each gets its own encoder."
                StreamLayout.PORTRAIT ->
                    "One vertical output, so one encoder carries the stream."
                StreamLayout.LANDSCAPE ->
                    "One wide output, so one encoder carries the stream."
                null ->
                    "Destinations currently use mixed settings — pick a layout " +
                        "above to align them, or fine-tune each one in Stream " +
                        "quality (advanced)."
            },
            color = p.muted,
            fontSize = 10.sp
        )
        Text(
            text = "Applies to your next GO LIVE.",
            color = p.muted,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun LayoutRow(
    title: String,
    description: String,
    active: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    trailing: String? = null
) {
    val p = LocalMgsPalette.current
    ClaySurface(shape = RoundedCornerShape(22.dp), depth = ClayDepth.Medium) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(if (active) p.primarySoft else androidx.compose.ui.graphics.Color.Transparent)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(if (title.startsWith("Dual")) 34.dp else 20.dp)
                    .height(14.dp),
                contentAlignment = Alignment.Center
            ) {
                icon()
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = p.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = description,
                    color = p.muted,
                    fontSize = 11.sp,
                    lineHeight = 14.sp
                )
            }
            when {
                trailing != null -> ClayStatusPill(label = trailing, tone = ClayTone.Warning)
                active -> ClayStatusPill(label = "ACTIVE", tone = ClayTone.Active)
            }
        }
    }
}

@Composable
private fun landscapeIcon(small: Boolean = false) {
    val p = LocalMgsPalette.current
    Box(
        modifier = Modifier
            .width(if (small) 12.dp else 20.dp)
            .height(if (small) 8.dp else 12.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(p.primary)
    )
}

@Composable
private fun portraitIcon(small: Boolean = false) {
    val p = LocalMgsPalette.current
    Box(
        modifier = Modifier
            .width(if (small) 8.dp else 12.dp)
            .height(if (small) 10.dp else 14.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(p.primary)
    )
}
