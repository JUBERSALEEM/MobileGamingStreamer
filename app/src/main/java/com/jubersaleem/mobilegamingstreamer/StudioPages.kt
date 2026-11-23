package com.jubersaleem.mobilegamingstreamer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.capture.BitratePolicy
import com.jubersaleem.mobilegamingstreamer.capture.CapturePhase
import com.jubersaleem.mobilegamingstreamer.capture.CaptureSessionPolicy
import com.jubersaleem.mobilegamingstreamer.capture.StreamHealth
import com.jubersaleem.mobilegamingstreamer.capture.StreamTelemetry
import com.jubersaleem.mobilegamingstreamer.capture.SurfaceRecoveryPolicy
import com.jubersaleem.mobilegamingstreamer.capture.VideoCapabilityGate

private fun audioModeLabel(mode: String): String = when (mode) {
    "MIC" -> "Microphone only"
    "GAME" -> "Game audio only"
    "NORMAL" -> "Game + mic, equal level"
    else -> "Balanced mix, mic boosted"
}

private fun audioModeDetail(mode: String): String = when (mode) {
    "MIC" -> "Microphone only"
    "GAME" -> "Internal game/device playback only"
    "NORMAL" -> "Game playback + microphone at equal level"
    else -> "Balanced mix: game playback + microphone, with microphone level boosted"
}

/** True while the service reports a live broadcast with down/unconfirmed video. */
private fun isCaptureInterruptedPhase(name: String): Boolean =
    runCatching { CaptureSessionPolicy.isInterrupted(CapturePhase.valueOf(name)) }
        .getOrDefault(false)

/**
 * P0-C honest interruption banner: the broadcast is alive (RTMP + audio)
 * but no video frames are arriving. Never a fake preview — fixed copy
 * plus the explicit reconnect action. While RECOVERING the action
 * disables (an attach is already in flight).
 */
@Composable
private fun CaptureInterruptionBanner(
    capturePhase: String,
    onReconnectCapture: () -> Unit
) {
    val p = LocalMgsPalette.current
    val recovering = capturePhase == CapturePhase.RECOVERING.name
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ClaySectionLabel("Screen capture ended")
        Text(
            text = CaptureSessionPolicy.CAPTURE_INTERRUPTED_MESSAGE,
            color = p.text,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold
        )
        ClayButton(
            label = if (recovering) "RECONNECTING…" else "RECONNECT CAPTURE",
            onClick = onReconnectCapture,
            enabled = !recovering,
            icon = Icons.Rounded.Refresh,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Studio landing page: hero control centre, live session and quick actions. */
@Composable
fun StudioHomePage(
    status: String,
    captureActive: Boolean,
    broadcastActive: Boolean,
    broadcastStarting: Boolean,
    liveBitrate: Long,
    notificationsAllowed: Boolean,
    onAllowNotifications: () -> Unit,
    onGoLive: () -> Unit,
    onStopLive: () -> Unit,
    onReconnectCapture: () -> Unit,
    capturePhase: String,
    onOpenStream: () -> Unit
) {
    val p = LocalMgsPalette.current
    val kind = classifyBroadcastStatus(status, broadcastActive, broadcastStarting)
    val active = broadcastActive || broadcastStarting || captureActive
    val tone = when {
        broadcastActive -> ClayTone.Live
        broadcastStarting || captureActive -> ClayTone.Active
        kind == BroadcastStatusKind.ERROR -> ClayTone.Alert
        else -> ClayTone.Idle
    }
    val stateLabel = when {
        broadcastActive -> "ON AIR"
        broadcastStarting -> "CONNECTING"
        captureActive -> "CAPTURING"
        kind == BroadcastStatusKind.ERROR -> "ERROR"
        else -> "STANDBY"
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ClaySurface(shape = RoundedCornerShape(34.dp), depth = ClayDepth.Deep) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            listOf(p.elevated, p.primarySoft, p.accentSoft)
                        )
                    )
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "STREAMING CONTROL CENTRE",
                            color = p.muted,
                            fontSize = 9.sp,
                            letterSpacing = 1.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Your game. Your stage.",
                            color = p.text,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    ClayStatusPill(stateLabel, tone)
                }
                Text(
                    text = when {
                        broadcastActive -> "YOU'RE LIVE"
                        broadcastStarting -> "GETTING YOU ON AIR"
                        captureActive -> "CAPTURE SESSION ACTIVE"
                        kind == BroadcastStatusKind.ERROR -> "SOMETHING NEEDS ATTENTION"
                        else -> "READY WHEN YOU ARE"
                    },
                    color = when {
                        broadcastActive -> p.accentDeep
                        kind == BroadcastStatusKind.ERROR -> p.dangerDeep
                        else -> p.text
                    },
                    fontSize = 29.sp,
                    lineHeight = 33.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.5).sp
                )
                AnimatedContent(targetState = status, label = "broadcast-status") { animatedStatus ->
                    Text(
                        text = animatedStatus,
                        color = p.muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ClayStat("Screen", "Capture", active, Modifier.weight(1f))
                    ClayStat("Video", "H.264", active, Modifier.weight(1f))
                    ClayStat("Output", "RTMP", broadcastActive || broadcastStarting, Modifier.weight(1f))
                }
            }
        }

        ClaySurface(shape = RoundedCornerShape(30.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ClaySectionLabel("Live session")
                        Text(
                            text = if (broadcastActive || broadcastStarting) status else "No active broadcast",
                            color = if (broadcastActive) p.accentDeep else p.muted,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = when {
                            broadcastActive && liveBitrate > 0 -> "${liveBitrate / 1000} kbps"
                            broadcastActive -> "Waiting…"
                            else -> "0 kbps"
                        },
                        color = p.text,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                }
                ClayGroove()
                if (isCaptureInterruptedPhase(capturePhase)) {
                    CaptureInterruptionBanner(
                        capturePhase = capturePhase,
                        onReconnectCapture = onReconnectCapture
                    )
                    ClayGroove()
                }
                ClayButton(
                    label = "OPEN STREAM SETTINGS",
                    onClick = onOpenStream,
                    style = ClayButtonStyle.Raised,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClayButton(
                        label = "GO LIVE",
                        onClick = onGoLive,
                        enabled = !broadcastActive && !broadcastStarting,
                        icon = Icons.Rounded.PlayArrow,
                        modifier = Modifier.weight(1f)
                    )
                    ClayButton(
                        label = "STOP LIVE",
                        onClick = onStopLive,
                        enabled = broadcastActive || broadcastStarting,
                        style = ClayButtonStyle.Raised,
                        icon = Icons.Rounded.PowerSettingsNew,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (!notificationsAllowed) {
            ClaySurface(shape = RoundedCornerShape(26.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ClaySectionLabel("Enable notifications")
                    Text(
                        text = "Android notifications show capture and live-stream status, with a stop control.",
                        color = p.muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                    ClayButton(
                        label = "ALLOW NOTIFICATIONS",
                        onClick = onAllowNotifications,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Text(
            text = "Made for mobile gameplay • Screen video • Microphone / game audio",
            color = p.muted,
            fontSize = 10.sp
        )
    }
}

/**
 * M7 Phase M state for the broadcast workspace, assembled by the
 * activity: pre-flight encoder support, manual bitrate / I-frame
 * selections, and live measured telemetry. Defaults render the
 * pre-stream idle card (everything enabled, telemetry unknown).
 */
data class StreamQualityUiState(
    val profileSupport: Map<String, Boolean> = emptyMap(),
    val bitrateMbps: String = "8",
    val iframeSeconds: String = "2",
    val health: String = StreamHealth.UNKNOWN.name,
    val encoderOk: Boolean = false,
    val senderOk: Boolean = false,
    val networkOk: Boolean = false,
    val droppedVideo: Long = 0L,
    val droppedAudio: Long = 0L,
    val surfaceHint: Boolean = false
)

/** Broadcast workspace: destination, video profile and transport controls. */
@Composable
fun StreamWorkspacePage(
    server: String,
    onServer: (String) -> Unit,
    key: String,
    onKey: (String) -> Unit,
    rememberStreamKey: Boolean,
    onRememberStreamKey: (Boolean) -> Unit,
    quality: String,
    onQuality: (String) -> Unit,
    fps: String,
    onFps: (String) -> Unit,
    orientation: String,
    onOrientation: (String) -> Unit,
    audioMode: String,
    broadcastActive: Boolean,
    broadcastStarting: Boolean,
    capturePhase: String,
    onGoLive: () -> Unit,
    onStopLive: () -> Unit,
    onReconnectCapture: () -> Unit,
    qualityUi: StreamQualityUiState = StreamQualityUiState(),
    onBitrate: (String) -> Unit = {},
    onIframe: (String) -> Unit = {}
) {
    val p = LocalMgsPalette.current
    val fpsInt = fps.toIntOrNull() ?: 30
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ClayPageHeader(
            eyebrow = "Broadcast workspace",
            title = "Configure your stream",
            subtitle = "Set the destination, pick a video profile and go live."
        )

        ClaySurface(shape = RoundedCornerShape(30.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        ClaySectionLabel("Destination")
                        Text(
                            text = "Where the stream goes",
                            color = p.text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    ClayStatusPill(
                        label = if (rememberStreamKey) "KEY SAVED" else "KEY IN MEMORY",
                        tone = if (rememberStreamKey) ClayTone.Active else ClayTone.Accent
                    )
                }
                ClayTextField(
                    value = server,
                    onValueChange = onServer,
                    label = "RTMP server URL",
                    mono = true,
                    leadingIcon = Icons.Rounded.Videocam
                )
                ClayTextField(
                    value = key,
                    onValueChange = onKey,
                    label = "Private stream key",
                    password = true,
                    mono = true,
                    leadingIcon = Icons.Rounded.Lock
                )
                ClayToggleRow(
                    title = "Remember key securely on this device",
                    description = if (rememberStreamKey) {
                        "Encrypted with Android Keystore. Never stored as plain text."
                    } else {
                        "Key stays in memory only and is cleared when the app process ends."
                    },
                    checked = rememberStreamKey,
                    onCheckedChange = onRememberStreamKey
                )
            }
        }

        ClaySurface(shape = RoundedCornerShape(30.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        ClaySectionLabel("Video profile")
                        Text(
                            text = "Resolution, frame rate and rotation",
                            color = p.text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    ClayIconBadge(
                        icon = Icons.Rounded.Speed,
                        containerColor = p.accentSoft,
                        contentColor = p.accentDeep
                    )
                }
                val support = qualityUi.profileSupport
                val comboOk = VideoCapabilityGate.isSupported(support, quality, fpsInt)
                ClayOptionGroup(
                    "Resolution",
                    listOf("720p", "1080p", "1440p"),
                    quality,
                    onQuality,
                    enabledOptions = VideoCapabilityGate.enabledResolutions(fpsInt, support)
                )
                ClayOptionGroup(
                    "Frame rate",
                    listOf("30", "60"),
                    fps,
                    onFps,
                    suffix = " FPS",
                    enabledOptions = VideoCapabilityGate.enabledFps(quality, support)
                )
                ClayOptionGroup("Orientation", listOf("AUTO", "LANDSCAPE", "PORTRAIT"), orientation, onOrientation)
                if (!comboOk) {
                    Text(
                        text = "$quality @ ${fpsInt}fps failed this device's encoder pre-check — " +
                            "pick a lit option, or start anyway and the encoder falls back automatically.",
                        color = p.warning,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
                val bitrateOptions = BitratePolicy.PRESETS_MBPS.map { it.toString() }
                val inRange = BitratePolicy.presetsFor(quality, fpsInt).map { it.toString() }.toSet()
                ClayOptionGroup(
                    "Bitrate (manual)",
                    bitrateOptions,
                    qualityUi.bitrateMbps,
                    onBitrate,
                    suffix = " Mbps",
                    enabledOptions = inRange
                )
                Text(
                    text = BitratePolicy.guidance(quality, fpsInt),
                    color = p.muted,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
                ClayOptionGroup(
                    "I-frame interval",
                    listOf("1", "2", "3", "4"),
                    qualityUi.iframeSeconds,
                    onIframe,
                    suffix = " s"
                )
                Text(
                    text = "Higher resolutions and 60 FPS depend on encoder support, game orientation, network and device temperature. " +
                        "Dimmed options failed the pre-check; lit options can still fall back automatically at start if the encoder rejects them.",
                    color = p.muted,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
            }
        }

        val telemetry = StreamTelemetry(
            health = try {
                StreamHealth.valueOf(qualityUi.health)
            } catch (_: Exception) {
                StreamHealth.UNKNOWN
            },
            encoderOk = qualityUi.encoderOk,
            senderOk = qualityUi.senderOk,
            networkOk = qualityUi.networkOk,
            droppedVideo = qualityUi.droppedVideo,
            droppedAudio = qualityUi.droppedAudio,
            surfaceHint = qualityUi.surfaceHint
        )
        if (broadcastActive || broadcastStarting) {
            ClaySurface(shape = RoundedCornerShape(30.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            ClaySectionLabel("Stream health")
                            Text(
                                text = telemetry.healthLabel(),
                                color = p.text,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                        ClayIconBadge(
                            icon = Icons.Rounded.Speed,
                            containerColor = p.accentSoft,
                            contentColor = p.accentDeep
                        )
                    }
                    telemetry.summaryLines().forEach { line ->
                        Text(
                            text = line,
                            color = p.muted,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                    }
                    if (telemetry.surfaceHint) {
                        Text(
                            text = SurfaceRecoveryPolicy.GUIDANCE,
                            color = p.warning,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                    }
                    val suggestion = BitratePolicy.stepDownSuggestion(
                        quality, fpsInt, ((qualityUi.bitrateMbps.toIntOrNull() ?: 8) * 1_000_000),
                        broadcastActive && telemetry.hasPressure()
                    )
                    suggestion?.let {
                        Text(
                            text = it,
                            color = p.warning,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            }
        }

        ClaySurface(shape = RoundedCornerShape(30.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ClaySectionLabel("Audio source")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(clayInsetModifier(RoundedCornerShape(20.dp)))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ClayIconBadge(
                        icon = Icons.Rounded.Mic,
                        containerColor = p.accentSoft,
                        contentColor = p.accentDeep
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = audioModeLabel(audioMode),
                            color = p.text,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = audioModeDetail(audioMode),
                            color = p.muted,
                            fontSize = 10.sp,
                            lineHeight = 14.sp
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ScreenRotation,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = p.muted
                    )
                }
                Text(
                    text = "Change the mix in the Audio tab.",
                    color = p.muted,
                    fontSize = 10.sp
                )
            }
        }

        ClaySurface(shape = RoundedCornerShape(30.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ClaySectionLabel("Transport")
                Text(
                    text = if (broadcastActive) {
                        "The broadcast is running. Stop it before starting a new session."
                    } else {
                        "Going live asks Android for capture consent — you pick Share One App or " +
                        "Share Entire Screen in the system picker. If capture ends mid-stream, the " +
                        "broadcast stays live until you reconnect capture or stop."
                    },
                    color = p.muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
                if (broadcastActive && isCaptureInterruptedPhase(capturePhase)) {
                    CaptureInterruptionBanner(
                        capturePhase = capturePhase,
                        onReconnectCapture = onReconnectCapture
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClayButton(
                        label = "GO LIVE",
                        onClick = onGoLive,
                        enabled = !broadcastActive && !broadcastStarting,
                        icon = Icons.Rounded.PlayArrow,
                        modifier = Modifier.weight(1f)
                    )
                    ClayButton(
                        label = "STOP LIVE",
                        onClick = onStopLive,
                        enabled = broadcastActive || broadcastStarting,
                        style = ClayButtonStyle.Raised,
                        icon = Icons.Rounded.PowerSettingsNew,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/** Audio mixer page: source selection and the microphone compatibility bridge. */
@Composable
fun AudioMixerPage(
    audioMode: String,
    onAudioMode: (String) -> Unit,
    accessibilityMicEnabled: Boolean,
    aecActive: Boolean,
    nsActive: Boolean,
    voiceOptimizationActive: Boolean,
    micSource: Int,
    headsetConnected: Boolean,
    streamAudioMuted: Boolean,
    audioCaptureActive: Boolean,
    onEnableAccessibility: () -> Unit
) {
    val p = LocalMgsPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ClayPageHeader(
            eyebrow = "Audio mixer",
            title = "Choose what your stream hears",
            subtitle = "Balance game playback and your microphone before you go live."
        )

        ClaySurface(shape = RoundedCornerShape(30.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ClayOptionGroup(
                    title = "Audio source",
                    options = listOf("MIC", "GAME", "NORMAL", "BALANCED"),
                    selected = audioMode,
                    onSelect = onAudioMode
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(clayInsetModifier(RoundedCornerShape(20.dp)))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = audioModeLabel(audioMode),
                        color = p.text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = audioModeDetail(audioMode),
                        color = p.muted,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
                Text(
                    text = "Actual playback capture depends on Android, the game and device support.",
                    color = p.muted,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
            }
        }

        ClaySurface(shape = RoundedCornerShape(30.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        ClaySectionLabel("Voice optimization")
                        Text(
                            text = "Studio voice chain",
                            color = p.text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    ClayStatusPill(
                        label = if (voiceOptimizationActive) "ACTIVE" else "STANDBY",
                        tone = if (voiceOptimizationActive) ClayTone.Active else ClayTone.Idle
                    )
                }
                Text(
                    text = "Your microphone is shaped like a broadcast voice: background hum is gated out, quiet commentary is lifted to a steady level, shouts are evened out and speech clarity is lifted over game audio.",
                    color = p.muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ClayStatusPill(
                        label = if (aecActive) "ECHO CANCELLED" else "ECHO: DEVICE",
                        tone = if (aecActive) {
                            ClayTone.Active
                        } else if (audioCaptureActive) {
                            ClayTone.Warning
                        } else {
                            ClayTone.Idle
                        },
                        modifier = Modifier.weight(1f)
                    )
                    ClayStatusPill(
                        label = if (nsActive) "NOISE CUT" else "NOISE: BASIC",
                        tone = if (nsActive) {
                            ClayTone.Active
                        } else if (audioCaptureActive) {
                            ClayTone.Warning
                        } else {
                            ClayTone.Idle
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(
                    text = "Echo cancellation and noise suppression attach automatically when Android exposes them on the microphone. Live status appears here while broadcasting with a microphone mode.",
                    color = p.muted,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
                ClayGroove()
                ClaySectionLabel("Capture diagnostics")
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(clayInsetModifier(RoundedCornerShape(20.dp)))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    ClayKeyValueRow("Microphone source", AudioRouteLabels.micSourceLabel(micSource), audioCaptureActive && micSource != AudioRouteLabels.SOURCE_NONE)
                    ClayKeyValueRow("External input", if (headsetConnected) "DETECTED" else "NONE", headsetConnected)
                    ClayKeyValueRow("Stream audio", if (streamAudioMuted) "MUTED" else "LIVE", !streamAudioMuted && audioCaptureActive)
                    ClayKeyValueRow("Audio capture", if (audioCaptureActive) "ACTIVE" else "IDLE", audioCaptureActive)
                }
                Text(
                    text = "Values report the running broadcast session. The stream-audio mute silences microphone and game together; the local speaker button on the floating panel never affects the stream.",
                    color = p.muted,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
            }
        }

        ClaySurface(shape = RoundedCornerShape(30.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        ClaySectionLabel("BGMI voice chat compatibility")
                        Text(
                            text = "Microphone bridge",
                            color = p.text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    ClayStatusPill(
                        label = if (accessibilityMicEnabled) "ENABLED" else "OFF",
                        tone = if (accessibilityMicEnabled) ClayTone.Active else ClayTone.Idle
                    )
                }
                Text(
                    text = if (accessibilityMicEnabled) {
                        "ACCESSIBILITY MICROPHONE BRIDGE ENABLED • Android microphone compatibility is available."
                    } else {
                        "Enable this Android service to let the stream capture your microphone while BGMI is using voice chat. It does not read screen content or perform gestures."
                    },
                    color = if (accessibilityMicEnabled) p.primary else p.muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
                ClayButton(
                    label = if (accessibilityMicEnabled) {
                        "OPEN ACCESSIBILITY SETTINGS"
                    } else {
                        "ENABLE MICROPHONE COMPATIBILITY"
                    },
                    onClick = onEnableAccessibility,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** Tools page: overlay controls, encoder test and system status. */
@Composable
fun ToolsPage(
    captureActive: Boolean,
    broadcastActive: Boolean,
    broadcastStarting: Boolean,
    floatingControlsAvailable: Boolean,
    onEnableFloatingControls: () -> Unit,
    onStartCaptureTest: () -> Unit,
    onStopCaptureTest: () -> Unit
) {
    val p = LocalMgsPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ClayPageHeader(
            eyebrow = "Tools",
            title = "Studio utilities",
            subtitle = "Overlay controls, encoder testing and live system status."
        )

        ClaySurface(shape = RoundedCornerShape(30.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        ClaySectionLabel("Floating controls")
                        Text(
                            text = "Broadcast overlay",
                            color = p.text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    ClayStatusPill(
                        label = if (floatingControlsAvailable) "READY" else "PERMISSION NEEDED",
                        tone = if (floatingControlsAvailable) ClayTone.Active else ClayTone.Warning
                    )
                }
                Text(
                    text = "Optional: allow Display over other apps. Streaming does not depend on this permission; the small control bubble appears after video is actually being sent.",
                    color = p.muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
                ClayButton(
                    label = if (floatingControlsAvailable) {
                        "SHOW FLOATING CONTROLS"
                    } else {
                        "ENABLE FLOATING CONTROLS"
                    },
                    onClick = onEnableFloatingControls,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        ClaySurface(shape = RoundedCornerShape(30.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        ClaySectionLabel("Capture test")
                        Text(
                            text = "H.264 encoder only",
                            color = p.text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    ClayIconBadge(
                        icon = Icons.Rounded.Refresh,
                        containerColor = p.accentSoft,
                        contentColor = p.accentDeep
                    )
                }
                Text(
                    text = "Test the H.264 encoder without connecting to a streaming platform.",
                    color = p.muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClayButton(
                        label = "START TEST",
                        onClick = onStartCaptureTest,
                        enabled = !captureActive && !broadcastActive,
                        icon = Icons.Rounded.PlayArrow,
                        modifier = Modifier.weight(1f)
                    )
                    ClayButton(
                        label = "STOP TEST",
                        onClick = onStopCaptureTest,
                        enabled = captureActive,
                        style = ClayButtonStyle.Raised,
                        icon = Icons.Rounded.PowerSettingsNew,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        ClaySurface(shape = RoundedCornerShape(30.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ClaySectionLabel("System status")
                Spacer(Modifier.height(2.dp))
                ClayKeyValueRow("Screen capture", if (captureActive || broadcastActive) "ACTIVE" else "READY", captureActive || broadcastActive)
                ClayKeyValueRow("H.264 encoder", if (captureActive || broadcastActive) "SESSION STARTED" else "READY", captureActive || broadcastActive)
                ClayKeyValueRow(
                    "RTMP transport",
                    when {
                        broadcastActive -> "STREAMING"
                        broadcastStarting -> "CONNECTING"
                        else -> "READY TO CONNECT"
                    },
                    broadcastActive || broadcastStarting
                )
                ClayKeyValueRow("Microphone / game audio", "DEVICE DEPENDENT")
            }
        }
    }
}
