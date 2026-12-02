package com.arcstream.studio.ui.components

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arcstream.studio.ui.theme.LocalArcPlate
import com.arcstream.studio.ui.theme.pale
import com.arcstream.studio.ui.theme.tinted
import com.arcstream.studio.ui.theme.TintHue
import com.arcstream.studio.ui.model.BackgroundMode
import com.arcstream.studio.ui.model.GradientDirection
import com.arcstream.studio.ui.model.LayerFit
import com.arcstream.studio.ui.model.SceneBackground

/**
 * The background editor.
 *
 * ## What it edits, and what it does not
 *
 * A background is a **layer of the composition**, not a source on it: it cannot be dragged, resized, reordered or
 * deleted, so it does not appear in the source inspector. It gets its own sheet, opened from the editor's toolbar,
 * and that sheet edits exactly the [SceneBackground] fields the compositor draws — mode, colour, second stop,
 * direction, picture, fit, dim, blur, tint and the transparent fallback.
 *
 * ## Presets before pickers
 *
 * The presets are first because most broadcasts want a ground, not a design session: a row of eight swatches
 * answers the question in one tap. Everything below is for the person who wants a specific colour, and it is
 * ordered the way the decision is made — the mode, then what that mode needs, then the finishing (dim, blur, tint).
 */
@Composable
internal fun SceneBackgroundSheet(
    background: SceneBackground,
    onChange: ((SceneBackground) -> SceneBackground) -> Unit,
    onPickImage: () -> Unit,
    onOpenScreenShare: () -> Unit,
    hasScreenShare: Boolean
) {
    val plate = LocalArcPlate.current

    Column(verticalArrangement = Arrangement.spacedBy(14.compactSpace)) {

        // ---------------------------------------------------------------- presets
        SectionLabel("PRESETS")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.compactSpace)) {
            items(SceneBackground.PRESETS) { preset ->
                val active = background.mode == BackgroundMode.SOLID && background.color == preset.second
                PresetSwatch(
                    label = preset.first,
                    color = Color(preset.second),
                    active = active,
                    onClick = {
                        onChange { it.copy(mode = BackgroundMode.SOLID, color = preset.second) }
                    }
                )
            }
        }

        // ---------------------------------------------------------------- mode
        SectionLabel("MODE")
        Row(horizontalArrangement = Arrangement.spacedBy(6.compactSpace)) {
            BackgroundMode.entries.forEach { mode ->
                ModeChip(
                    label = mode.label,
                    active = background.mode == mode,
                    modifier = Modifier.weight(1f),
                    onClick = { onChange { it.copy(mode = mode) } }
                )
            }
        }
        Text(
            text = background.mode.detail + ".",
            fontSize = 11.compactSp,
            lineHeight = 15.compactLineSp,
            color = plate.textSecondary,
            modifier = Modifier.padding(horizontal = 2.compactSpace)
        )

        when (background.mode) {
            BackgroundMode.SOLID -> {
                SectionLabel("COLOUR")
                ColourRow(
                    current = background.color,
                    onPick = { colour -> onChange { it.copy(color = colour) } }
                )
            }

            BackgroundMode.GRADIENT -> {
                SectionLabel("FIRST STOP")
                ColourRow(current = background.color, onPick = { colour -> onChange { it.copy(color = colour) } })
                SectionLabel("SECOND STOP")
                ColourRow(current = background.color2, onPick = { colour -> onChange { it.copy(color2 = colour) } })
                SectionLabel("DIRECTION")
                Row(horizontalArrangement = Arrangement.spacedBy(6.compactSpace)) {
                    // The three linear directions a broadcast actually uses, plus the diagonal and the radial. The
                    // preview inside each chip is the gradient itself, so the choice is made by looking at it.
                    GradientDirection.entries.take(4).forEach { direction ->
                        DirectionChip(
                            direction = direction,
                            from = Color(background.color),
                            to = Color(background.color2),
                            active = background.direction == direction,
                            modifier = Modifier.weight(1f),
                            onClick = { onChange { it.copy(direction = direction) } }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.compactSpace)) {
                    GradientDirection.entries.drop(4).forEach { direction ->
                        DirectionChip(
                            direction = direction,
                            from = Color(background.color),
                            to = Color(background.color2),
                            active = background.direction == direction,
                            modifier = Modifier.weight(1f),
                            onClick = { onChange { it.copy(direction = direction) } }
                        )
                    }
                    // Keeps the second row the same weight as the first instead of stretching four chips.
                    Spacer(modifier = Modifier.weight(1f))
                }
            }

            BackgroundMode.IMAGE -> {
                SectionLabel("PICTURE")
                ActionRow(
                    title = if (background.imageUri == null) "Choose a picture" else "Replace picture",
                    subtitle = if (background.imageUri == null) {
                        "Stored in the scene, so it is still there next launch."
                    } else {
                        "A picture is set. Its position follows the fit below."
                    },
                    onClick = onPickImage
                )
                SectionLabel("FIT")
                FitChips(current = background.imageFit, onPick = { fit -> onChange { it.copy(imageFit = fit) } })
                if (background.imageUri != null) {
                    ActionRow(
                        title = "Remove picture",
                        subtitle = "The background falls back to its colour.",
                        onClick = { onChange { it.copy(imageUri = null) } }
                    )
                }
                SectionLabel("DIM")
                DimSlider(
                    value = background.dim,
                    onChange = { value -> onChange { it.copy(dim = value) } }
                )
                SectionLabel("BLUR")
                BlurSlider(
                    value = background.blur,
                    onChange = { value -> onChange { it.copy(blur = value) } }
                )
            }

            BackgroundMode.BLUR -> {
                SectionLabel("SOURCE")
                ActionRow(
                    title = if (hasScreenShare) "Screen share is live" else "Start screen sharing",
                    subtitle = if (hasScreenShare) {
                        "The capture fills the frame softly, under a sharp foreground copy."
                    } else {
                        "This mode reads the screen, so it needs an active share."
                    },
                    onClick = onOpenScreenShare
                )
                SectionLabel("BLUR")
                BlurSlider(
                    value = background.blur,
                    onChange = { value -> onChange { it.copy(blur = value) } }
                )
                SectionLabel("DIM")
                DimSlider(
                    value = background.dim,
                    onChange = { value -> onChange { it.copy(dim = value) } }
                )
                SectionLabel("TINT")
                Row(horizontalArrangement = Arrangement.spacedBy(8.compactSpace)) {
                    listOf(
                        "None" to null,
                        "Mint" to 0xFF7BE0C8,
                        "Coral" to 0xFFFF8A7A,
                        "Indigo" to 0xFF6C7BFF,
                        "Butter" to 0xFFFFD98A
                    ).forEach { (label, colour) ->
                        TintChip(
                            label = label,
                            color = colour?.let { Color(it) },
                            active = background.tint == colour,
                            modifier = Modifier.weight(1f),
                            onClick = { onChange { it.copy(tint = colour) } }
                        )
                    }
                }
                if (background.tint != null) {
                    SectionLabel("TINT STRENGTH")
                    SliderRow(
                        value = background.tintAmount,
                        onChange = { value -> onChange { it.copy(tintAmount = value) } },
                        valueLabel = "${(background.tintAmount * 100).toInt()}%"
                    )
                }
            }

            BackgroundMode.TRANSPARENT -> {
                SectionLabel("FALLBACK COLOUR")
                Text(
                    text = "H.264 carries no transparency. The encoder resolves the transparent area to this " +
                        "colour before the frame is published; the preview shows the canvas instead.",
                    fontSize = 11.compactSp,
                    lineHeight = 15.compactLineSp,
                    color = plate.textSecondary,
                    modifier = Modifier.padding(horizontal = 2.compactSpace)
                )
                ColourRow(
                    current = background.fallback,
                    onPick = { colour -> onChange { it.copy(fallback = colour) } }
                )
            }
        }

        // ---------------------------------------------------------------- reset
        ActionRow(
            title = "Reset background",
            subtitle = "Back to the studio dark every scene starts with.",
            onClick = { onChange { SceneBackground() } }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    val plate = LocalArcPlate.current
    Text(
        text = text,
        fontSize = 8.5.compactSp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.6.sp,
        color = plate.textSecondary,
        modifier = Modifier.padding(horizontal = 2.compactSpace)
    )
}

@Composable
private fun PresetSwatch(
    label: String,
    color: Color,
    active: Boolean,
    onClick: () -> Unit
) {
    val plate = LocalArcPlate.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.compactSpace)) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(color)
                .border(
                    width = if (active) 2.dp else 1.dp,
                    color = if (active) plate.tinted(TintHue.MINT).contentColor else plate.insetDark,
                    shape = CircleShape
                )
                .clickable(onClick = onClick)
        )
        Text(
            text = label,
            fontSize = 8.5.compactSp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) plate.tinted(TintHue.MINT).contentColor else plate.textSecondary
        )
    }
}

@Composable
private fun ModeChip(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val plate = LocalArcPlate.current
    val tint = plate.tinted(if (active) TintHue.MINT else TintHue.LAVENDER)
    NeuRaisedSurface(
        modifier = modifier,
        shape = RoundedCornerShape(12.compactCorner),
        cornerRadius = 12.dp,
        elevation = if (active) 5.dp else 2.dp,
        clayTint = if (active) tint else tint.pale(0.55f, plate.isDark),
        onClick = onClick
    ) {
        Text(
            text = label.uppercase(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 7.compactSpace, horizontal = 2.compactSpace),
            fontSize = 7.5.compactSp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.3.sp,
            textAlign = TextAlign.Center,
            color = tint.contentColor
        )
    }
}

@Composable
private fun ColourRow(current: Long, onPick: (Long) -> Unit) {
    val plate = LocalArcPlate.current
    // A broadcast palette rather than a colour picker: every swatch here reads at broadcast scale, and a full spec
    // editor would be a paint app inside a streaming app.
    val swatches = listOf(
        0xFF11161F, 0xFF1E2A3A, 0xFF000000, 0xFFFFFFFF,
        0xFF1B1B3A, 0xFF0E2A2A, 0xFF2A1030, 0xFF2E3440,
        0xFF7BE0C8, 0xFFFF8A7A, 0xFFFFD98A, 0xFF6C7BFF
    )
    Row(horizontalArrangement = Arrangement.spacedBy(7.compactSpace)) {
        swatches.forEach { colour ->
            val active = colour == current
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color(colour))
                    .border(
                        width = if (active) 2.dp else 1.dp,
                        color = if (active) plate.tinted(TintHue.MINT).contentColor else plate.insetDark,
                        shape = CircleShape
                    )
                    .clickable { onPick(colour) }
            )
        }
    }
}

@Composable
private fun DirectionChip(
    direction: GradientDirection,
    from: Color,
    to: Color,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val plate = LocalArcPlate.current
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(11.compactCorner))
            .background(
                if (direction == GradientDirection.RADIAL) {
                    Brush.radialGradient(listOf(from, to))
                } else {
                    Brush.linearGradient(
                        colors = listOf(from, to),
                        start = androidx.compose.ui.geometry.Offset(
                            direction.startX * 100f,
                            direction.startY * 100f
                        ),
                        end = androidx.compose.ui.geometry.Offset(
                            direction.endX * 100f,
                            direction.endY * 100f
                        )
                    )
                }
            )
            .border(
                width = if (active) 2.dp else 1.dp,
                color = if (active) plate.tinted(TintHue.MINT).contentColor else plate.insetDark,
                shape = RoundedCornerShape(11.compactCorner)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.BottomCenter
    ) {
        Text(
            text = direction.label,
            fontSize = 7.compactSp,
            fontWeight = FontWeight.Bold,
            color = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.padding(bottom = 3.compactSpace),
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun FitChips(current: LayerFit, onPick: (LayerFit) -> Unit) {
    val plate = LocalArcPlate.current
    Row(horizontalArrangement = Arrangement.spacedBy(6.compactSpace)) {
        LayerFit.entries.forEach { fit ->
            val active = fit == current
            val tint = plate.tinted(if (active) TintHue.MINT else TintHue.LAVENDER)
            NeuRaisedSurface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.compactCorner),
                cornerRadius = 12.dp,
                elevation = if (active) 5.dp else 2.dp,
                clayTint = if (active) tint else tint.pale(0.55f, plate.isDark),
                onClick = { onPick(fit) }
            ) {
                Text(
                    text = fit.label.uppercase(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 7.compactSpace),
                    fontSize = 8.5.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.4.sp,
                    textAlign = TextAlign.Center,
                    color = tint.contentColor
                )
            }
        }
    }
}

@Composable
private fun TintChip(
    label: String,
    color: Color?,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val plate = LocalArcPlate.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(11.compactCorner))
            .background(plate.insetMid)
            .border(
                width = if (active) 2.dp else 1.dp,
                color = if (active) plate.tinted(TintHue.MINT).contentColor else plate.insetDark,
                shape = RoundedCornerShape(11.compactCorner)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 7.compactSpace),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.compactSpace)
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(color ?: plate.insetDark)
        )
        Text(text = label, fontSize = 7.5.compactSp, fontWeight = FontWeight.Bold, color = plate.textSecondary)
    }
}

@Composable
private fun DimSlider(value: Float, onChange: (Float) -> Unit) {
    SliderRow(
        value = value,
        onChange = onChange,
        valueLabel = "${(value * 100).toInt()}%"
    )
}

@Composable
private fun BlurSlider(value: Float, onChange: (Float) -> Unit) {
    SliderRow(
        value = value,
        onChange = onChange,
        valueLabel = "${(value * 100).toInt()}%"
    )
}

@Composable
private fun SliderRow(value: Float, onChange: (Float) -> Unit, valueLabel: String) {
    val plate = LocalArcPlate.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onChange,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = plate.tinted(TintHue.MINT).contentColor,
                activeTrackColor = plate.tinted(TintHue.MINT).contentColor,
                inactiveTrackColor = plate.insetDark
            )
        )
        Text(
            text = valueLabel,
            fontSize = 10.compactSp,
            fontWeight = FontWeight.Bold,
            color = plate.textSecondary,
            modifier = Modifier.padding(start = 10.compactSpace)
        )
    }
}

@Composable
private fun ActionRow(title: String, subtitle: String, onClick: () -> Unit) {
    val plate = LocalArcPlate.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.compactCorner))
            .background(plate.insetMid)
            .border(1.dp, plate.insetDark, RoundedCornerShape(14.compactCorner))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.compactSpace, vertical = 10.compactSpace),
        verticalArrangement = Arrangement.spacedBy(2.compactSpace)
    ) {
        Text(text = title, fontSize = 12.compactSp, fontWeight = FontWeight.Bold, color = plate.textPrimary)
        Text(text = subtitle, fontSize = 10.compactSp, lineHeight = 13.compactLineSp, color = plate.textSecondary)
    }
}
