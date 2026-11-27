package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.scene.*

/** Simplified transition diagram. Uses live transition timing/math; never claims a live capture. */
@Composable
fun ArcstreamTransitionDemo(config: SceneTransition) {
    var playing by remember(config) { mutableStateOf(false) }
    var elapsed by remember(config) { mutableStateOf(config.durationMs.toLong()) }
    LaunchedEffect(playing, config) {
        if(playing) {
            val start = withFrameNanos { it }
            do { withFrameNanos { elapsed = (it - start) / 1_000_000 } } while(!SceneTransitions.isDoneAt(config, elapsed))
            playing = false
        }
    }
    Text("Transition preview · simplified diagram, not game capture", color = ArcstreamDesign.muted)
    ArcstreamAction(if(playing) "Playing transition…" else "Preview transition", enabled = !playing, onClick = { elapsed = 0; playing = true })
    Canvas(Modifier.fillMaxWidth().height(130.dp)) {
        val p = SceneTransitions.easedProgress(config, elapsed)
        fun androidx.compose.ui.graphics.drawscope.DrawScope.sheet(color: Color, alpha: Float = 1f) {
            drawRect(color, alpha = alpha)
            drawRect(Color.White, Offset(size.width * .1f, size.height * .15f), Size(size.width * .4f, size.height * .2f), alpha = alpha * .8f)
            drawRect(Color.White, Offset(size.width * .1f, size.height * .65f), Size(size.width * .7f, size.height * .15f), alpha = alpha * .6f)
        }
        clipRect {
            val outgoing = Color(0xFF1E3A5F); val incoming = Color(0xFF2563EB)
            when(config.type) {
                SceneTransitionType.CUT -> sheet(incoming)
                SceneTransitionType.CROSSFADE -> { sheet(outgoing); sheet(incoming, SceneTransitions.crossfadeAlpha(p)) }
                SceneTransitionType.FADE_THROUGH_BLACK -> {
                    drawRect(Color.Black)
                    val fade = SceneTransitions.fadeThroughBlack(p)
                    sheet(if(fade.outgoingPhase) outgoing else incoming, fade.topAlpha)
                }
                else -> {
                    val wipe = SceneTransitions.wipeScissorTopDown(config.type, p, size.width.toInt(), size.height.toInt())
                    val zoom = SceneTransitions.zoomFor(config.type, p)
                    val slide = SceneTransitions.slideTransform(config.type, p, size.width.toInt(), size.height.toInt())
                    when {
                        wipe != null -> { sheet(outgoing); clipRect(wipe.x.toFloat(), wipe.y.toFloat(), (wipe.x + wipe.w).toFloat(), (wipe.y + wipe.h).toFloat()) { sheet(incoming) } }
                        zoom != null -> { sheet(incoming); scale(zoom.scale) { sheet(outgoing, zoom.alpha) } }
                        slide != null -> { sheet(incoming); translate(slide.dxPx, slide.dyPx) { sheet(outgoing) } }
                        else -> sheet(incoming)
                    }
                }
            }
        }
    }
}
