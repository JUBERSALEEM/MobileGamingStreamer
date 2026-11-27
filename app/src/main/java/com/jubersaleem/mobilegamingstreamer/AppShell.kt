package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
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
                        ArcstreamAction((if (route == selected) "• " else "") + route.title,
                            onClick = { onNavigate(route) })
                    }
                }
            }
            notification()
        }
    }
}
