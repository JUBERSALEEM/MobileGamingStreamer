package com.jubersaleem.mobilegamingstreamer.sceneengine

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Int.compactSpace get() = CompactUiMetrics.space(toFloat()).dp
val Double.compactSpace get() = CompactUiMetrics.space(toFloat()).dp
val Int.compactCorner get() = CompactUiMetrics.corner(toFloat()).dp
val Double.compactCorner get() = CompactUiMetrics.corner(toFloat()).dp
val Int.compactSp get() = CompactUiMetrics.text(toFloat()).sp
val Double.compactSp get() = CompactUiMetrics.text(toFloat()).sp
val Int.compactLineSp get() = CompactUiMetrics.line(toFloat()).sp
val Double.compactLineSp get() = CompactUiMetrics.line(toFloat()).sp
