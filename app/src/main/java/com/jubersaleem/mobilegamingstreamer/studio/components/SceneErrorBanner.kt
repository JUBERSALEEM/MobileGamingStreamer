package com.jubersaleem.mobilegamingstreamer.studio.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayIconButton
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.clayMaterial
import com.jubersaleem.mobilegamingstreamer.ClayRank

/**
 * Shared dismissible scene-error banner (moved verbatim from the
 * old page): home and editor render the same activity-owned
 * `sceneError`, so a message is never lost to navigation.
 */
@Composable
fun SceneErrorBanner(sceneError: String?, onDismiss: () -> Unit) {
    if (sceneError == null) return
    val p = LocalMgsPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clayMaterial(
                palette = p,
                shape = RoundedCornerShape(18.dp),
                fill = p.warningSoft,
                rank = ClayRank.Control,
                drop = false
            )
            .clip(RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = sceneError,
            color = p.text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        ClayIconButton(
            icon = Icons.Rounded.Close,
            contentDescription = "Dismiss message",
            onClick = onDismiss
        )
    }
}
