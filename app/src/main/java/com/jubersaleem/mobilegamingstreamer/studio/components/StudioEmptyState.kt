package com.jubersaleem.mobilegamingstreamer.studio.components

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayButton
import com.jubersaleem.mobilegamingstreamer.ClayPigment
import com.jubersaleem.mobilegamingstreamer.ClaySurface
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette

/**
 * Neutral empty state: title, one honest line, one obvious action.
 * Never renders fake content or sample art.
 */
@Composable
fun StudioEmptyState(
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    val p = LocalMgsPalette.current
    ClaySurface(shape = RoundedCornerShape(30.compactCorner), pigment = ClayPigment.forCard(0)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.compactSpace),
            verticalArrangement = Arrangement.spacedBy(10.compactSpace),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                color = p.text,
                fontSize = 16.compactSp,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                color = p.muted,
                fontSize = 12.compactSp,
                lineHeight = 18.compactLineSp,
                textAlign = TextAlign.Center
            )
            ClayButton(label = actionLabel, onClick = onAction)
        }
    }
}
