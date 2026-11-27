package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp

/** The replacement shell does not own broadcast, account, editor or navigation state. */
enum class ArcstreamRoute(val title: String) {
    STREAM("Stream"), SCENES("Scenes"), AUDIO("Audio"), SETTINGS("Settings")
}

@Composable
fun ArcstreamAppShell(
    selected: ArcstreamRoute,
    onNavigate: (ArcstreamRoute) -> Unit,
    notification: @Composable () -> Unit,
    stream: @Composable () -> Unit,
    scenes: @Composable () -> Unit,
    audio: @Composable () -> Unit,
    settings: @Composable () -> Unit
) {
    ArcstreamTheme {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(ArcstreamDesign.background))) {
            Column(Modifier.fillMaxSize().navigationBarsPadding()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (selected) {
                        ArcstreamRoute.STREAM -> stream()
                        ArcstreamRoute.SCENES -> scenes()
                        ArcstreamRoute.AUDIO -> audio()
                        ArcstreamRoute.SETTINGS -> settings()
                    }
                }
                Row(Modifier.fillMaxWidth().padding(10.dp).arcstreamSurface(28.dp).padding(8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly) {
                    ArcstreamRoute.entries.forEach { route ->
                        Box(Modifier.weight(1f).heightIn(min = 52.dp)
                            .selectable(route == selected, role = Role.Tab, onClick = { onNavigate(route) }),
                            contentAlignment = androidx.compose.ui.Alignment.Center) {
                            Text((if (route == selected) "• " else "") + route.title,
                                color = if (route == selected) ArcstreamDesign.blue else ArcstreamDesign.text,
                                textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            notification()
        }
    }
}
