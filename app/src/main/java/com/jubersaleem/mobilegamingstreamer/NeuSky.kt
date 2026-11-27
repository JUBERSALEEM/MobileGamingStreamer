package com.jubersaleem.mobilegamingstreamer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Messages and expiry are owned by the caller so rotation cannot restart a queue. */
data class ArcstreamPillMessage(val id: Long, val text: String, val tone: ArcstreamMessageTone)
enum class ArcstreamMessageTone(val color: Color) {
    SUCCESS(Color(0xFF16A34A)), WARNING(Color(0xFFF59E0B)), ERROR(Color(0xFFEF4444)),
    INFO(Color(0xFF2563EB)), MUTED(Color(0xFF64748B))
}

@Composable
fun ArcstreamNotificationPills(messages: List<ArcstreamPillMessage>, onDismiss: (Long) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        messages.takeLast(3).forEach { message ->
            androidx.compose.runtime.key(message.id) {
                AnimatedVisibility(visible = true, enter = slideInVertically { -it } + fadeIn()) {
                    Row(Modifier.arcstreamSurface(50.dp, 12.dp).clickable { onDismiss(message.id) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(9.dp).background(message.tone.color, CircleShape))
                        Text(message.text, color = ArcstreamDesign.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
