package com.jubersaleem.mobilegamingstreamer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.capture.BitratePolicy
import com.jubersaleem.mobilegamingstreamer.capture.CapabilityState
import com.jubersaleem.mobilegamingstreamer.capture.CapturePhase
import com.jubersaleem.mobilegamingstreamer.capture.CaptureSessionPolicy
import com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy
import com.jubersaleem.mobilegamingstreamer.destinations.CustomRtmpDestination
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation
import com.jubersaleem.mobilegamingstreamer.chat.ChatBus
import com.jubersaleem.mobilegamingstreamer.chat.ChatConnectionState
import com.jubersaleem.mobilegamingstreamer.chat.ChatDeviceAuth
import com.jubersaleem.mobilegamingstreamer.chat.ChatManagerHolder
import com.jubersaleem.mobilegamingstreamer.chat.ChatProviderId
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeAuthActivity
import com.jubersaleem.mobilegamingstreamer.studio.accounts.AccountAction
import com.jubersaleem.mobilegamingstreamer.studio.accounts.AccountLinkStatus
import com.jubersaleem.mobilegamingstreamer.studio.accounts.accountLinkStatus
import com.jubersaleem.mobilegamingstreamer.studio.accounts.primaryAccountAction
import com.jubersaleem.mobilegamingstreamer.studio.accounts.statusLabel
import com.jubersaleem.mobilegamingstreamer.studio.accounts.statusTone
import kotlinx.coroutines.delay
import com.jubersaleem.mobilegamingstreamer.capture.StreamHealth
import com.jubersaleem.mobilegamingstreamer.capture.StreamTelemetry
import com.jubersaleem.mobilegamingstreamer.capture.SurfaceRecoveryPolicy
import com.jubersaleem.mobilegamingstreamer.capture.VisualQualityMode
import com.jubersaleem.mobilegamingstreamer.capture.VisualQualityPolicy
import com.jubersaleem.mobilegamingstreamer.capture.VisualQualitySettings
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
        kind == BroadcastStatusKind.PARTIAL || kind == BroadcastStatusKind.RECONNECTING -> ClayTone.Warning
        broadcastStarting || captureActive -> ClayTone.Active
        kind == BroadcastStatusKind.ERROR -> ClayTone.Alert
        else -> ClayTone.Idle
    }
    val stateLabel = when {
        broadcastActive -> "ON AIR"
        kind == BroadcastStatusKind.PARTIAL -> "PARTLY LIVE"
        kind == BroadcastStatusKind.RECONNECTING -> "RECONNECTING"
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
                        kind == BroadcastStatusKind.PARTIAL -> "PARTLY LIVE"
                        kind == BroadcastStatusKind.RECONNECTING -> "RECONNECTING"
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
    /** Honest per-combo states for labels. Empty means not probed yet (UNKNOWN). */
    val profileStates: Map<String, CapabilityState> = emptyMap(),
    val bitrateMbps: String = "8",
    val iframeSeconds: String = "2",
    val health: String = StreamHealth.UNKNOWN.name,
    val encoderOk: Boolean = false,
    val senderOk: Boolean = false,
    val networkOk: Boolean = false,
    val droppedVideo: Long = 0L,
    val droppedAudio: Long = 0L,
    val surfaceHint: Boolean = false,
    // N4/N6 dashboard truth (defaults = idle card).
    val outputsLine: String = "",
    val primaryState: String = "IDLE",
    val secondaryState: String = "IDLE",
    val secondaryBitrate: Long = 0L,
    val secondaryHealth: String = StreamHealth.UNKNOWN.name,
    val secondaryDroppedVideo: Long = 0L,
    val secondaryDroppedAudio: Long = 0L,
    val reconnectsPrimary: Int = 0,
    val reconnectsSecondary: Int = 0,
    val requestedBitrate: Int = 0,
    val appliedBitrate: Int = 0,
    val measuredBitrate: Long = 0L,
    val abrEnabled: Boolean = true,
    val abrProof: String = "",
    val micMuted: Boolean = false,
    val outputFps: Int = 0,
    val statsConcurrent: Long = -1L,
    val statsTotal: Long = -1L,
    val statsAt: Long = 0L,
    // Session clock + chat counters (independent lines below).
    val sessionWallStart: Long = 0L,
    val sessionChatYt: Long = 0L,
    val sessionChatTw: Long = 0L,
    val provisioning: Boolean = false,
    val directTitle: String = "Mobile Gaming Streamer",
    val directPrivacy: String = "unlisted"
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
    onIframe: (String) -> Unit = {},
    destination: StreamDestination = StreamDestination.NONE,
    onDestination: (StreamDestination) -> Unit = {},
    onSaveDestination: () -> Unit = {},
    /** Stage 0: the user's custom destinations (names for the editor). */
    customDestinations: List<CustomRtmpDestination> = emptyList(),
    /** Stage 0: destination id → its own saved output profile. */
    destinationProfiles: Map<String, DestinationProfile> = emptyMap(),
    /** Stage 0: persist one destination's profile. */
    onSaveDestinationProfile: (String, DestinationProfile) -> Unit = { _, _ -> },
    /**
     * GO LIVE compatibility line from the real plan (null = can start).
     * Shown BEFORE the tap so a refused pairing is never a surprise.
     */
    outputPlanLine: String? = null,
    canGoLive: Boolean = false,
    goLiveBlockReason: String? = null,
    visualMode: VisualQualityMode = VisualQualityMode.STANDARD,
    visualCustom: VisualQualitySettings = VisualQualitySettings(),
    onVisualMode: (VisualQualityMode) -> Unit = {},
    onVisualCustom: (VisualQualitySettings) -> Unit = {},
    onVisualReset: () -> Unit = {},
    onAbr: (Boolean) -> Unit = {},
    onDirectTitle: (String) -> Unit = {},
    onDirectPrivacy: (String) -> Unit = {},
    onMicMuted: (Boolean) -> Unit = {},
    /**
     * Phase 4: the two orientation groups.
     *
     * A slot so the page does not need to know how assignment state is
     * stored, and so a caller that passes nothing renders exactly as
     * before. The shell owns the assignment and hands down the already
     * derived conflict text, so the page cannot invent a startable plan.
     */
    orientationLanes: (@Composable () -> Unit)? = null
) {
    val p = LocalMgsPalette.current
    val fpsInt = fps.toIntOrNull() ?: 30
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ClayPageHeader(
            eyebrow = "Broadcast workspace",
            title = "Configure your stream",
            subtitle = "Set the destination, pick a video profile and go live."
        )

        val manualStatus = StreamDestinationPolicy.manualStatus(server, key.isNotBlank())
        StreamDestinationSection(
            destination = destination,
            onDestination = onDestination,
            manualStatus = manualStatus,
            provisioning = qualityUi.provisioning,
            directTitle = qualityUi.directTitle,
            onDirectTitle = onDirectTitle,
            directPrivacy = qualityUi.directPrivacy,
            onDirectPrivacy = onDirectPrivacy
        )

        // Stage 0: per-destination output settings. Each destination
        // owns orientation/resolution/fps/bitrate independently; saving
        // one never touches another.
        // Two independent orientation groups. Placed before the
        // per-destination editor because it is the choice that decides
        // whether the session needs one encoder or two.
        orientationLanes?.invoke()

        if (destinationProfiles.isNotEmpty()) {
            DestinationProfileEditorCard(
                profiles = destinationProfiles,
                customNames = customDestinations,
                planLine = outputPlanLine,
                onSave = onSaveDestinationProfile
            )
        }

        var keyVisible by remember { mutableStateOf(false) }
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
                        ClaySectionLabel("Manual RTMP setup")
                        Text(
                            text = "Your server URL and stream key",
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
                    password = !keyVisible,
                    mono = true,
                    leadingIcon = Icons.Rounded.Lock
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClayButton(
                        label = if (keyVisible) "HIDE KEY" else "SHOW KEY",
                        onClick = { keyVisible = !keyVisible },
                        style = ClayButtonStyle.Raised,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("destination_show_key")
                    )
                    ClayButton(
                        label = "SAVE DESTINATION",
                        onClick = onSaveDestination,
                        style = ClayButtonStyle.Raised,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("destination_save")
                    )
                }
                ManualStatusLine(status = manualStatus)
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
                val comboState = VideoCapabilityGate.stateOf(qualityUi.profileStates, quality, fpsInt)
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
                if (comboState != CapabilityState.SUPPORTED) {
                    Text(
                        text = if (comboState == CapabilityState.UNSUPPORTED) {
                            "$quality @ ${fpsInt}fps failed this device's encoder pre-check — " +
                                "pick a lit option, or start anyway and the encoder falls back automatically."
                        } else {
                            "$quality @ ${fpsInt}fps is not verified on this device (the encoder " +
                                "pre-check could not read its capabilities). Start is allowed, and the " +
                                "encoder falls back automatically."
                        },
                        color = p.warning,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
                // One bitrate authority: the selected output's profile (Output Layout).
                // The former global manual field never reached the shared encoder.
                Text(
                    text = "Bitrate is set per output in Output Layout. Each output's encoder uses that bitrate.",
                    color = p.muted,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
                Text(
                    text = BitratePolicy.guidance(quality, fpsInt),
                    color = p.muted,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
                // N6: the manual bitrate is the governor ceiling; the
                // toggle locks it (governor off) or lets measured
                // throughput hunt below it (governor on).
                ClayToggleRow(
                    title = "Auto-adjust bitrate to the network",
                    description = if (qualityUi.abrEnabled) {
                        "Follows measured throughput below your setting: steps down " +
                            "after ~15s of pressure, back up after ~60s of stability. " +
                            "Every change is shown below with its reason."
                    } else {
                        "Locked: the encoder keeps your manual bitrate whatever " +
                            "the network does."
                    },
                    checked = qualityUi.abrEnabled,
                    onCheckedChange = onAbr
                )
                if (broadcastActive || broadcastStarting) {
                    Text(
                        text = "Requested ${mbps1(qualityUi.requestedBitrate)} Mbps ceiling • " +
                            "applied ${mbps1(qualityUi.appliedBitrate)} • " +
                            "measured ${mbps1(qualityUi.measuredBitrate)} Mbps out" +
                            (if (qualityUi.abrProof.isNotBlank()) "\nLast change: ${qualityUi.abrProof}" else ""),
                        color = p.muted,
                        fontSize = 10.sp,
                        lineHeight = 14.sp
                    )
                }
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

        VisualQualityCard(
            mode = visualMode,
            custom = visualCustom,
            onMode = onVisualMode,
            onCustom = onVisualCustom,
            onReset = onVisualReset
        )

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
                    // N4/N6 session dashboard (measured per-output truth).
                    if (qualityUi.outputsLine.isNotBlank()) {
                        Text(
                            text = "Outputs: ${qualityUi.outputsLine}",
                            color = p.muted,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                    }
                    Text(
                        text = "Reconnects: primary ${qualityUi.reconnectsPrimary} • " +
                            "secondary ${qualityUi.reconnectsSecondary}" +
                            (if (qualityUi.outputFps > 0) " • ${qualityUi.outputFps} fps out" else "") +
                            (if (qualityUi.secondaryState != "IDLE") {
                                "\nSecond output (${qualityUi.secondaryHealth.lowercase()}): " +
                                    "drops ${qualityUi.secondaryDroppedVideo}V/" +
                                    "${qualityUi.secondaryDroppedAudio}A"
                            } else {
                                ""
                            }),
                        color = p.muted,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                    Text(
                        text = statsDashboardLine(
                            qualityUi.statsConcurrent, qualityUi.statsTotal, qualityUi.statsAt
                        ),
                        color = p.muted,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                    // Session clock (ticks locally) + chat counters
                    // (exact per-provider session counts) — each
                    // independent of the viewer stats above.
                    var dashNow by remember { mutableStateOf(System.currentTimeMillis()) }
                    LaunchedEffect(Unit) {
                        while (true) {
                            delay(1_000L)
                            dashNow = System.currentTimeMillis()
                        }
                    }
                    Text(
                        text = "Live for " + formatSessionElapsed(qualityUi.sessionWallStart, dashNow),
                        color = p.muted,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                    Text(
                        text = sessionChatLine(qualityUi.sessionChatYt, qualityUi.sessionChatTw),
                        color = p.muted,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                    Text(
                        text = "YouTube ingest and viewer-side health aren't visible to the app — " +
                            "confirm them in YouTube Studio. Watching your own stream from the " +
                            "same account doesn't reliably count as a viewer.",
                        color = p.muted,
                        fontSize = 10.sp,
                        lineHeight = 14.sp
                    )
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
                DestinationGateLine(
                    reason = goLiveBlockReason?.takeIf { !canGoLive && !broadcastActive && !broadcastStarting }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClayButton(
                        label = "GO LIVE",
                        onClick = onGoLive,
                        enabled = !broadcastActive && !broadcastStarting && canGoLive,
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

/**
 * Streaming Destination: a YouTube account card (chat + broadcast
 * provisioning share the same auth flow — [ChatManagerHolder] +
 * [YouTubeAuthActivity.open]) plus the Manual RTMP and dual
 * selectors, on the [StreamDestination] model shared with Settings.
 * N3/N4: a linked YouTube account provisions a bound broadcast +
 * stream at GO LIVE (no backend); DUAL multistreams to YouTube
 * (primary) and Manual RTMP (secondary) from one encoder.
 */
@Composable
private fun StreamDestinationSection(
    destination: StreamDestination,
    onDestination: (StreamDestination) -> Unit,
    manualStatus: ManualRtmpStatus,
    provisioning: Boolean = false,
    directTitle: String = "Mobile Gaming Streamer",
    onDirectTitle: (String) -> Unit = {},
    directPrivacy: String = "unlisted",
    onDirectPrivacy: (String) -> Unit = {}
) {
    val p = LocalMgsPalette.current
    val context = LocalContext.current
    val manager = remember { ChatManagerHolder.get(context) }
    var snap by remember { mutableStateOf(ChatBus.current) }
    var ytAuth by remember { mutableStateOf(manager.authState(ChatProviderId.YOUTUBE)) }
    var ytEnabled by remember { mutableStateOf(manager.isEnabled(ChatProviderId.YOUTUBE)) }
    var ytError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        // Parity with Settings/Scenes: starting here (idempotent)
        // heals a stale bus state (e.g. a grant that raced a stop)
        // instead of rendering it forever.
        try {
            manager.startAll()
        } catch (_: Exception) {
        }
        while (true) {
            delay(2_000L)
            try {
                snap = ChatBus.current
                ytAuth = manager.authState(ChatProviderId.YOUTUBE)
                ytEnabled = manager.isEnabled(ChatProviderId.YOUTUBE)
            } catch (_: Exception) {
            }
        }
    }
    val youTubeConn = snap.providers[ChatProviderId.YOUTUBE]?.state
        ?: ChatConnectionState.DISCONNECTED
    val youTubeStatus = accountLinkStatus(
        id = ChatProviderId.YOUTUBE,
        enabled = ytEnabled,
        clientIdBlank = false,
        auth = ytAuth,
        conn = youTubeConn,
        channelMissing = snap.notes["YOUTUBE:channel_missing"] == "1"
    )
    // Precise status text (parity with Settings): the bus reason
    // under the pill — hidden once connected, like the hub.
    val youTubeReason = if (youTubeStatus == AccountLinkStatus.NO_CHANNEL) {
        "Sign-in worked, but this account has no YouTube channel. " +
            "Create one at youtube.com/create_channel, then retry."
    } else {
        snap.providers[ChatProviderId.YOUTUBE]?.reason
            ?.takeUnless { youTubeStatus == AccountLinkStatus.CONNECTED }
    }
    // Identity only on a genuine grant: the bus note is memory-only
    // and can linger past an unlink, so the auth state — not the
    // note — decides whether the channel name may be shown.
    val authed = ytAuth is ChatDeviceAuth.State.Authorized
    val channelTitle = snap.notes["YOUTUBE:channel_title"]
        ?.takeUnless { it.isBlank() }
        ?.takeIf { authed }

    ClaySurface(shape = RoundedCornerShape(30.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ClaySectionLabel("Streaming destination")
            DestinationAccountRow(
                title = "YouTube",
                detail = "Link YouTube for live chat and direct broadcasts: GO LIVE " +
                    "provisions a broadcast on your channel over the YouTube API " +
                    "(no backend). Manual RTMP below always works without Google.",
                identity = channelTitle?.let { "Chat identity: $it" },
                pillLabel = statusLabel(youTubeStatus),
                pillTone = statusTone(youTubeStatus),
                reason = youTubeReason,
                actionLabel = when {
                    primaryAccountAction(youTubeStatus) == AccountAction.DISCONNECT -> "DISCONNECT"
                    youTubeStatus == AccountLinkStatus.CONNECTION_ERROR -> "TRY AGAIN"
                    else -> "CONNECT"
                },
                actionTag = if (primaryAccountAction(youTubeStatus) == AccountAction.DISCONNECT) {
                    "destination_youtube_disconnect"
                } else {
                    "destination_youtube_connect"
                },
                onAction = {
                    ytError = null
                    if (primaryAccountAction(youTubeStatus) == AccountAction.DISCONNECT) {
                        try {
                            manager.unlink(ChatProviderId.YOUTUBE)
                            manager.setEnabled(ChatProviderId.YOUTUBE, false)
                            ytEnabled = false
                        } catch (_: Exception) {
                        }
                    } else {
                        try {
                            manager.setEnabled(ChatProviderId.YOUTUBE, true)
                            ytEnabled = true
                            manager.beginLink(ChatProviderId.YOUTUBE)
                            if (!YouTubeAuthActivity.open(context)) {
                                // No sign-in UI, no pending attempt:
                                // disarm (parity with Settings).
                                manager.unlink(ChatProviderId.YOUTUBE)
                                ytError = "Couldn't open Google sign-in — try again."
                            }
                        } catch (_: Exception) {
                            ytError = "Couldn't start Google sign-in — try again."
                        }
                    }
                },
                error = ytError
            )
            DestinationSelectRow(
                title = "YouTube",
                detail = if (youTubeStatus == AccountLinkStatus.CONNECTED) {
                    "Stream to your channel (broadcast auto-provisioned)."
                } else {
                    "Link the account above, then stream to your channel."
                },
                selected = destination == StreamDestination.YOUTUBE,
                selectLabel = "SELECT YOUTUBE",
                selectTag = "destination_youtube_select",
                onSelect = { onDestination(StreamDestination.YOUTUBE) }
            )
            DestinationSelectRow(
                title = "Manual RTMP",
                detail = when (manualStatus) {
                    ManualRtmpStatus.CONFIGURED ->
                        "Your RTMP destination is configured below."
                    else -> "Add an RTMP server URL and stream key below."
                },
                selected = destination == StreamDestination.MANUAL_RTMP,
                selectLabel = "SELECT MANUAL RTMP",
                selectTag = "destination_manual_select",
                onSelect = { onDestination(StreamDestination.MANUAL_RTMP) }
            )
            DestinationSelectRow(
                title = "YouTube + Manual (dual)",
                detail = "One Start, one encoder, two independent RTMP outputs.",
                selected = destination == StreamDestination.DUAL,
                selectLabel = "SELECT DUAL",
                selectTag = "destination_dual_select",
                onSelect = { onDestination(StreamDestination.DUAL) }
            )
            if (StreamDestinationPolicy.usesYouTube(destination)) {
                ClayTextField(
                    value = directTitle,
                    onValueChange = onDirectTitle,
                    label = "YouTube broadcast title",
                    mono = false
                )
                ClayOptionGroup(
                    "Broadcast privacy",
                    listOf("private", "unlisted", "public"),
                    directPrivacy,
                    onDirectPrivacy
                )
                if (provisioning) {
                    Text(
                        text = "Preparing your YouTube broadcast…",
                        color = p.accentDeep,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
            }
            Text(
                text = StreamDestinationPolicy.describeSelection(
                    destination,
                    manualStatus,
                    youTubeStatus == AccountLinkStatus.CONNECTED
                ),
                color = p.muted,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
        }
    }
}

/** One-decimal Mbps for bits/sec values (0 when unknown). */
private fun mbps1(bps: Long): String {
    if (bps <= 0L) return "—"
    return String.format(java.util.Locale.US, "%.1f", bps / 1_000_000.0)
}

private fun mbps1(bps: Int): String = mbps1(bps.toLong())

/**
 * N6 honest stats line: concurrent (delayed, null-safe) vs
 * cumulative views, with the poll age. Absent stats read as
 * unavailable — never zero.
 */
private fun statsDashboardLine(concurrent: Long, total: Long, polledAt: Long): String {
    if (concurrent >= 0L) {
        val views = if (total >= 0L) " • $total views total" else ""
        val age = if (polledAt > 0L) {
            val secs = ((System.currentTimeMillis() - polledAt) / 1000L).coerceAtLeast(0L)
            " (delayed ~${secs}s)"
        } else ""
        return "Watching now: $concurrent$views$age"
    }
    if (polledAt > 0L) return "Watching now: Unavailable"
    return "Watching now: Loading"
}

/** YouTube chat-link card inside [StreamDestinationSection]. */
@Composable
private fun DestinationAccountRow(
    title: String,
    detail: String,
    identity: String?,
    pillLabel: String,
    pillTone: ClayTone,
    reason: String?,
    actionLabel: String,
    actionTag: String,
    onAction: () -> Unit,
    error: String?
) {
    val p = LocalMgsPalette.current
    ClaySurface(shape = RoundedCornerShape(24.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    color = p.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.weight(1f)
                )
                ClayStatusPill(label = pillLabel, tone = pillTone)
            }
            Text(
                text = detail,
                color = p.muted,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
            identity?.let {
                Text(
                    text = it,
                    color = p.text,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            reason?.let {
                Text(
                    text = it,
                    color = p.muted,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
            error?.let {
                Text(
                    text = it,
                    color = p.danger,
                    fontSize = 12.sp
                )
            }
            ClayButton(
                label = actionLabel,
                onClick = onAction,
                style = ClayButtonStyle.Raised,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(actionTag)
            )
        }
    }
}

/** Destination selector card inside [StreamDestinationSection]. */
@Composable
private fun DestinationSelectRow(
    title: String,
    detail: String,
    selected: Boolean,
    selectLabel: String = "SELECT",
    selectTag: String = "destination_select",
    onSelect: () -> Unit
) {
    val p = LocalMgsPalette.current
    ClaySurface(shape = RoundedCornerShape(24.dp), depth = if (selected) ClayDepth.Medium else ClayDepth.Subtle) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    color = p.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.weight(1f)
                )
                ClayStatusPill(
                    label = if (selected) "SELECTED" else "NOT SELECTED",
                    tone = if (selected) ClayTone.Active else ClayTone.Idle
                )
            }
            Text(
                text = detail,
                color = p.muted,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
            if (!selected) {
                ClayButton(
                    label = selectLabel,
                    onClick = onSelect,
                    style = ClayButtonStyle.Raised,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(selectTag)
                )
            } else {
                Text(
                    text = "This destination will be used for GO LIVE.",
                    color = p.accentDeep,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/** Honest Manual RTMP validation feedback under the URL/key inputs. */
@Composable
private fun ManualStatusLine(status: ManualRtmpStatus) {
    val text = when (status) {
        ManualRtmpStatus.CONFIGURED -> "Manual RTMP is configured and ready."
        ManualRtmpStatus.MISSING_SERVER -> "Enter an RTMP server URL before going live."
        ManualRtmpStatus.INVALID_SERVER ->
            "That server URL is not a valid RTMP URL. It must start with rtmp:// or rtmps://."
        ManualRtmpStatus.MISSING_KEY -> "Add your private stream key before going live."
    }
    val p = LocalMgsPalette.current
    Text(
        text = text,
        color = if (status == ManualRtmpStatus.CONFIGURED) p.text else p.muted,
        fontSize = 11.sp,
        lineHeight = 15.sp
    )
}

/** Honest gate line above GO LIVE: why the selection cannot start yet. */
@Composable
private fun DestinationGateLine(reason: String?) {
    if (reason == null) return
    val p = LocalMgsPalette.current
    Text(
        text = reason,
        color = p.muted,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Bold
    )
}

/**
 * Picture quality: Standard / Enhanced / Custom SDR grade selector.
 * Standard installs no filter (legacy path); Enhanced and Custom
 * drive the single GPU grade pass. Plain words only — no shader
 * parameters are exposed.
 */
@Composable
private fun VisualQualityCard(
    mode: VisualQualityMode,
    custom: VisualQualitySettings,
    onMode: (VisualQualityMode) -> Unit,
    onCustom: (VisualQualitySettings) -> Unit,
    onReset: () -> Unit
) {
    val p = LocalMgsPalette.current
    ClaySurface(shape = RoundedCornerShape(30.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ClaySectionLabel("Picture quality")
            Text(
                text = "How the game image is graded",
                color = p.text,
                fontSize = 18.sp,
                fontWeight = FontWeight.Black
            )
            ClayOptionGroup(
                "Mode",
                VisualQualityMode.values().map { it.name },
                mode.name,
                { onMode(VisualQualityPolicy.parseMode(it) ?: VisualQualityMode.STANDARD) },
                modifier = Modifier.testTag("visual_mode")
            )
            Text(
                text = VisualQualityPolicy.describe(mode),
                color = p.muted,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            if (mode == VisualQualityMode.CUSTOM) {
                GradeSliderRow(
                    label = "Brightness",
                    value = custom.brightness,
                    range = VisualQualityPolicy.BRIGHTNESS_MIN..VisualQualityPolicy.BRIGHTNESS_MAX,
                    tag = "visual_slider_brightness",
                    onChange = { onCustom(custom.copy(brightness = it)) }
                )
                GradeSliderRow(
                    label = "Contrast",
                    value = custom.contrast,
                    range = VisualQualityPolicy.CONTRAST_MIN..VisualQualityPolicy.CONTRAST_MAX,
                    tag = "visual_slider_contrast",
                    onChange = { onCustom(custom.copy(contrast = it)) }
                )
                GradeSliderRow(
                    label = "Saturation",
                    value = custom.saturation,
                    range = VisualQualityPolicy.SATURATION_MIN..VisualQualityPolicy.SATURATION_MAX,
                    tag = "visual_slider_saturation",
                    onChange = { onCustom(custom.copy(saturation = it)) }
                )
                GradeSliderRow(
                    label = "Vibrance",
                    value = custom.vibrance,
                    range = VisualQualityPolicy.VIBRANCE_MIN..VisualQualityPolicy.VIBRANCE_MAX,
                    tag = "visual_slider_vibrance",
                    onChange = { onCustom(custom.copy(vibrance = it)) }
                )
                GradeSliderRow(
                    label = "Gamma",
                    value = custom.gamma,
                    range = VisualQualityPolicy.GAMMA_MIN..VisualQualityPolicy.GAMMA_MAX,
                    tag = "visual_slider_gamma",
                    onChange = { onCustom(custom.copy(gamma = it)) }
                )
                GradeSliderRow(
                    label = "Sharpness",
                    value = custom.sharpness,
                    range = VisualQualityPolicy.SHARPNESS_MIN..VisualQualityPolicy.SHARPNESS_MAX,
                    tag = "visual_slider_sharpness",
                    onChange = { onCustom(custom.copy(sharpness = it)) }
                )
                ClayButton(
                    label = "RESET TO DEFAULTS",
                    onClick = onReset,
                    style = ClayButtonStyle.Raised,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("visual_reset")
                )
            }
        }
    }
}

/** One labeled grade slider inside [VisualQualityCard]. */
@Composable
private fun GradeSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    tag: String,
    onChange: (Float) -> Unit
) {
    val p = LocalMgsPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                color = p.text,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = String.format(java.util.Locale.US, "%.2f", value),
                color = p.muted,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag),
            colors = SliderDefaults.colors(
                thumbColor = p.primary,
                activeTrackColor = p.primary,
                inactiveTrackColor = p.primarySoft
            )
        )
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
    onEnableAccessibility: () -> Unit,
    micMuted: Boolean = false,
    onMicMuted: (Boolean) -> Unit = {}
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
                    ClayKeyValueRow("Microphone", if (micMuted) "MUTED" else "LIVE", !micMuted && audioCaptureActive)
                    ClayKeyValueRow("Audio capture", if (audioCaptureActive) "ACTIVE" else "IDLE", audioCaptureActive)
                }
                // N6 independent mic mute: the mic leg only — game
                // audio keeps streaming. GAME mode carries no mic, so
                // the service honestly refuses the toggle there.
                ClayToggleRow(
                    title = "Mute microphone only",
                    description = "Game audio keeps streaming. Unavailable in GAME mode (no mic in that mix).",
                    checked = micMuted,
                    onCheckedChange = onMicMuted
                )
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

/**
 * Stage 0: per-destination output editor.
 *
 * Every destination owns its own orientation, resolution, frame rate
 * and bitrate, saved independently through the versioned
 * [DestinationProfileCodec]. Selecting a row edits THAT destination;
 * saving persists only that destination.
 *
 * Two honesty rules are enforced here rather than in prose:
 *
 * 1. A profile the encoder gate would reject cannot be saved — the row
 *    shows why, and the button refuses.
 * 2. Saving profiles is configuration. It does not by itself create two
 *    simultaneous outputs: the plan line under the card states what the
 *    current selection can actually run, and it is the same line GO
 *    LIVE enforces.
 */
@Composable
private fun DestinationProfileEditorCard(
    profiles: Map<String, DestinationProfile>,
    customNames: List<CustomRtmpDestination>,
    planLine: String?,
    onSave: (String, DestinationProfile) -> Unit
) {
    val p = LocalMgsPalette.current
    // The selected row must survive the editor's own saves (the keys
    // are stable ids), so this is NOT keyed on the map: a save would
    // otherwise reset the user's selection. It is modelled as "the user
    // picked this row, or nothing yet", and the effective row is
    // DERIVED — never assigned during composition, which would risk a
    // recomposition loop when a row disappears.
    var pickedId by remember { mutableStateOf<String?>(null) }
    val editingId: String = pickedId?.takeIf { it in profiles }
        ?: profiles.keys.firstOrNull()
        ?: CustomDestinationPolicy.YOUTUBE_ID
    val current = profiles[editingId] ?: DestinationProfile()
    // Draft reset contract: switching rows OR saving (which changes the
    // SAVED profile) re-seeds the draft. Keying only on editingId would
    // leave the form dirty after a successful save, so the button would
    // never return to "SAVED".
    var orientation by remember(editingId, current) { mutableStateOf(current.orientation) }
    var quality by remember(editingId, current) { mutableStateOf(current.quality) }
    var fps by remember(editingId, current) { mutableStateOf(current.fps) }
    var bitrateKbps by remember(editingId, current) { mutableStateOf(current.videoBitrateKbps) }

    val draft = current.copy(
        orientation = orientation,
        quality = quality,
        fps = fps,
        videoBitrateKbps = bitrateKbps
    )
    val (draftW, draftH) = draft.dimensions()
    val problem = DestinationProfileRules.validate(draft)
    val dirty = draft != current

    fun displayName(id: String): String =
        if (id == CustomDestinationPolicy.YOUTUBE_ID) {
            CustomDestinationPolicy.YOUTUBE_LABEL
        } else {
            customNames.firstOrNull { it.id == id }?.displayName() ?: id
        }

    ClaySurface(shape = RoundedCornerShape(30.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ClaySectionLabel("Output per destination")
            Text(
                text = "Each destination keeps its own orientation, resolution, " +
                    "frame rate and bitrate. Saving one never changes another.",
                color = p.muted,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )

            for (id in profiles.keys) {
                val profile = profiles.getValue(id)
                val (w, h) = profile.dimensions()
                val selected = id == editingId
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("destination_profile_row_$id")
                        .clickable { pickedId = id }
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayName(id),
                            color = if (selected) p.accentDeep else p.text,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Black
                        )
                        Text(
                            text = "${profile.label()} • ${w}x$h" +
                                if (profile.videoBitrateKbps > 0) {
                                    " • ${profile.videoBitrateKbps} kbps"
                                } else {
                                    " • ${profile.effectiveVideoBitrateKbps()} kbps (auto)"
                                },
                            color = p.muted,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                    ClayStatusPill(
                        label = if (selected) "EDITING" else "EDIT",
                        tone = if (selected) ClayTone.Active else ClayTone.Idle
                    )
                }
            }

            ClayGroove()

            Text(
                text = "Editing " + displayName(editingId),
                color = p.text,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            ClayOptionGroup(
                "Orientation",
                listOf("LANDSCAPE", "PORTRAIT"),
                orientation.name,
                { orientation = OutputOrientation.valueOf(it) }
            )
            ClayOptionGroup(
                "Resolution",
                DestinationProfileRules.QUALITIES.toList(),
                quality,
                { quality = it }
            )
            ClayOptionGroup(
                "Frame rate",
                listOf("30", "60"),
                fps.toString(),
                { fps = it.toIntOrNull() ?: 30 },
                suffix = " fps"
            )
            ClayOptionGroup(
                "Video bitrate",
                listOf("0", "3500", "6000", "9000", "12000", "18000"),
                bitrateKbps.toString(),
                { bitrateKbps = it.toIntOrNull() ?: 0 },
                suffix = " kbps"
            )
            Text(
                text = "This destination will encode ${draftW}x$draftH " +
                    "(${draft.label()}).",
                color = p.text,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
            problem?.let {
                Text(text = it, color = p.danger, fontSize = 11.sp, lineHeight = 15.sp)
            }
            ClayButton(
                label = if (dirty) "SAVE THIS DESTINATION" else "SAVED",
                enabled = dirty && problem == null,
                style = ClayButtonStyle.Raised,
                onClick = { onSave(editingId, draft) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("destination_profile_save")
            )

            ClayGroove()

            // What the SELECTED DESTINATIONS can do right now. This is a
            // statement about configuration, not a promise of two
            // simultaneous encoders.
            Text(
                text = planLine ?: "Selected outputs can share one encoder.",
                color = p.muted,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
    }
}
