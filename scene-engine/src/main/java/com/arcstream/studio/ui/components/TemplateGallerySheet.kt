package com.arcstream.studio.ui.components

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.arcstream.studio.ui.motion.arcSheetOffset
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arcstream.studio.ui.model.SceneAspect
import com.arcstream.studio.ui.model.SceneSourceKind
import com.arcstream.studio.ui.model.SceneTemplate
import com.arcstream.studio.ui.theme.LocalArcPlate
import com.arcstream.studio.ui.theme.TintHue
import com.arcstream.studio.ui.theme.pale
import com.arcstream.studio.ui.theme.tinted

/**
 * The template gallery.
 *
 * Each card shows a **real preview of the layout** — the same slot geometry the template will apply,
 * drawn to scale in the card. A picture of the layout is the only honest way to offer a layout: a
 * description cannot tell you whether the stage is big enough, and a thumbnail of an unrelated scene
 * tells you nothing at all.
 *
 * Templates create a new scene rather than overwriting the one being worked on, so trying all five is
 * free. The card says what the layout is *for*, because "Split stage" means nothing to someone deciding
 * between five options at 1am before a stream.
 */
@Composable
fun TemplateGallerySheet(
    onApply: (SceneTemplate) -> Unit,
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
        // Named so the presenting overlay can be told where this body is: a sheet taller
        // than the card then scrolls *and* closes, instead of the card eating the drag.
        val bodyScroll = rememberScrollState()
        Column(
            modifier = Modifier
                .sheetHeightCap()
                .verticalScroll(bodyScroll).arcSheetOffset(bodyScroll)
                .padding(16.compactSpace)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PillIconBadge(icon = Icons.Outlined.Dashboard, clayTint = plate.tinted(TintHue.SKY))
                PillGap()
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Scene templates",
                        fontSize = 15.compactSp,
                        fontWeight = FontWeight.ExtraBold,
                        color = plate.textPrimary
                    )
                    Text(
                        text = "A professional starting layout, as a new scene. Nothing you have is " +
                            "overwritten, and every source stays fully editable.",
                        fontSize = 11.compactSp,
                        lineHeight = 15.compactLineSp,
                        color = plate.textSecondary
                    )
                }
                NeuIconButton(
                    onClick = onClose,
                    icon = Icons.Outlined.Close,
                    contentDescription = "Close templates",
                    tint = plate.textSecondary
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            SceneTemplate.entries.forEach { template ->
                TemplateCard(template = template, onApply = { onApply(template) })
                Spacer(modifier = Modifier.height(9.dp))
            }
        }
    }
}

/** A card with the layout drawn to scale beside its explanation. */
@Composable
private fun TemplateCard(template: SceneTemplate, onApply: () -> Unit) {
    val plate = LocalArcPlate.current
    NeuRaisedSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.compactCorner),
        cornerRadius = 18.dp,
        elevation = 4.dp,
        clayTint = plate.tinted(TintHue.LAVENDER).pale(0.42f, plate.isDark),
        onClick = onApply
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.compactSpace),
            horizontalArrangement = Arrangement.spacedBy(11.compactSpace)
        ) {
            TemplatePreview(template = template, height = 116.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = template.title,
                    fontSize = 13.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    color = plate.textPrimary
                )
                Text(
                    text = template.tagline,
                    fontSize = 10.compactSp,
                    fontWeight = FontWeight.Bold,
                    color = plate.tinted(TintHue.SKY).contentColor
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = template.detail,
                    fontSize = 10.compactSp,
                    lineHeight = 13.compactLineSp,
                    color = plate.textSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "TAP TO CREATE",
                    fontSize = 8.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.5.sp,
                    color = plate.textSecondary
                )
            }
        }
    }
}

/**
 * The layout as a miniature of the real frame.
 *
 * It is the actual slot list rendered at 1:1 relative scale, so the preview cannot drift from what the
 * template produces — there is no second definition to keep in sync.
 */
@Composable
private fun TemplatePreview(template: SceneTemplate, height: androidx.compose.ui.unit.Dp) {
    val plate = LocalArcPlate.current
    val frameShape = RoundedCornerShape(9.compactCorner)
    val aspect = SceneAspect.VERTICAL
    Box(
        modifier = Modifier
            .width(height * aspect.ratio)
            .height(height)
            .clip(frameShape)
            .background(if (plate.isDark) Color(0xFF0B1018) else Color(0xFF141B28))
    ) {
        // Canvas-based drawing, in pixels. The offset/size modifiers work in density-independent
        // units, so drawing rects directly is the only way a mini preview is guaranteed to be
        // pixel-accurate — a dp conversion inside a small box rounds every slot to the same place,
        // which is why the template previews looked half-empty.
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            template.slots(aspect).forEach { slot ->
                drawRoundRect(
                    color = slotColor(slot.kind),
                    topLeft = Offset(slot.x * w, slot.y * h),
                    size = Size(slot.w * w, slot.h * h),
                    cornerRadius = CornerRadius(1.5.dp.toPx())
                )
            }
        }
        // A hairline frame so the preview reads as a picture of a screen.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(1.dp, Color.White.copy(alpha = 0.10f), frameShape)
        )
    }
}

/** A colour per source kind, so a preview reads as a layout instead of a grey mosaic. */
private fun slotColor(kind: SceneSourceKind): Color = when (kind) {
    SceneSourceKind.SCREEN -> Color(0xFF7C8797)
    SceneSourceKind.CAMERA -> Color(0xFF3E7D6E)
    SceneSourceKind.CHAT -> Color(0xFF5B6EA8)
    SceneSourceKind.ALERT -> Color(0xFFC97A4A)
    SceneSourceKind.TEXT -> Color(0xFF6A5B8C)
    SceneSourceKind.TIMER -> Color(0xFF8A7BB0)
    SceneSourceKind.IMAGE -> Color(0xFF2A2230)
    SceneSourceKind.VIDEO -> Color(0xFF232C3C)
}


/** Caps the sheet so it never grows past the screen; it scrolls instead. */
@Composable
private fun Modifier.sheetHeightCap(): Modifier = this.heightIn(
    // The same rule the other sheets follow: what fits on *this* screen, never a constant that is
    // taller than a short phone and hides the card's own actions below the window edge.
    max = (LocalConfiguration.current.screenHeightDp.dp - 150.dp).coerceAtLeast(260.dp)
)
