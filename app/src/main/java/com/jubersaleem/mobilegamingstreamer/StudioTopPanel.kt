package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One compact, theme-responsive identity/action panel for every app page. */
@Composable
internal fun StudioTopPanel(page: String, status: String, onBack: () -> Unit,
    onToggleMode: () -> Unit, onSettings: () -> Unit) {
    val p = LocalMgsPalette.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        ClayIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
        Column(Modifier.weight(1f).then(clayRaisedModifier(RoundedCornerShape(28.dp)))
            .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Image(painterResource(R.drawable.ic_mgs_clay_mark), null, Modifier.size(28.dp))
                Text("Mobile Gaming Streamer", color = p.text, fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            }
            Text("${page.replace('_', ' ')} · $status · $MgsVersionName", color = p.muted,
                fontSize = 9.sp)
        }
        ClayIconButton(if (p.isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
            if (p.isDark) "Switch to light mode" else "Switch to dark mode", onToggleMode)
        ClayIconButton(Icons.Rounded.Settings, "Open settings", onSettings)
    }
}
