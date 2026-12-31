package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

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
import com.jubersaleem.mobilegamingstreamer.capture.StreamingMode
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
internal fun isCaptureInterruptedPhase(name: String): Boolean =
    runCatching { CaptureSessionPolicy.isInterrupted(CapturePhase.valueOf(name)) }
        .getOrDefault(false)

/**
 * P0-C honest interruption banner: the broadcast is alive (RTMP + audio)
 * but no video frames are arriving. Never a fake preview — fixed copy
 * plus the explicit reconnect action. While RECOVERING the action
 * disables (an attach is already in flight).
 */
@Composable
internal fun CaptureInterruptionBanner(
    capturePhase: String,
    onReconnectCapture: () -> Unit
) {
    val p = LocalMgsPalette.current
    val recovering = capturePhase == CapturePhase.RECOVERING.name
    Column(verticalArrangement = Arrangement.spacedBy(10.compactSpace)) {
        ClaySectionLabel("Screen capture ended")
        Text(
            text = CaptureSessionPolicy.CAPTURE_INTERRUPTED_MESSAGE,
            color = p.text,
            fontSize = 13.compactSp,
            lineHeight = 18.compactLineSp,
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
        kind == BroadcastStatusKind.DEGRADED -> ClayTone.Warning
        broadcastActive -> ClayTone.Live
        kind == BroadcastStatusKind.PARTIAL || kind == BroadcastStatusKind.RECONNECTING -> ClayTone.Warning
        broadcastStarting || captureActive -> ClayTone.Active
        kind == BroadcastStatusKind.ERROR -> ClayTone.Alert
        else -> ClayTone.Idle
    }
    val stateLabel = when {
        kind == BroadcastStatusKind.DEGRADED -> "DEGRADED"
        broadcastActive -> "ON AIR"
        kind == BroadcastStatusKind.PARTIAL -> "PARTLY LIVE"
        kind == BroadcastStatusKind.RECONNECTING -> "RECONNECTING"
        broadcastStarting -> "CONNECTING"
        captureActive -> "CAPTURING"
        kind == BroadcastStatusKind.ERROR -> "ERROR"
        else -> "STANDBY"
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.compactSpace)) {
        ClaySurface(shape = RoundedCornerShape(28.compactCorner), depth = ClayDepth.Deep, pigment = ClayPigment.forCard(0)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            listOf(p.elevated, p.primarySoft, p.accentSoft)
                        )
                    )
                    .padding(16.compactSpace),
                verticalArrangement = Arrangement.spacedBy(14.compactSpace)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.compactSpace)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.compactSpace)
                    ) {
                        Text(
                            text = "STREAMING CONTROL CENTRE",
                            color = p.muted,
                            fontSize = 9.compactSp,
                            letterSpacing = 1.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Your game. Your stage.",
                            color = p.text,
                            fontSize = 21.compactSp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    ClayStatusPill(stateLabel, tone)
                }
                Text(
                    text = when {
                        kind == BroadcastStatusKind.DEGRADED -> "VIDEO DELIVERY DEGRADED"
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
                    fontSize = 29.compactSp,
                    lineHeight = 33.compactLineSp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.5).sp
                )
                AnimatedContent(targetState = status, label = "broadcast-status") { animatedStatus ->
                    Text(
                        text = animatedStatus,
                        color = p.muted,
                        fontSize = 12.compactSp,
                        lineHeight = 17.compactLineSp
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.compactSpace)
                ) {
                    ClayStat("Screen", "Capture", active, Modifier.weight(1f),
                        pigment = ClayPigment.forCard(2))
                    ClayStat("Video", "H.264", active, Modifier.weight(1f),
                        pigment = ClayPigment.forCard(3))
                    ClayStat("Output", "RTMP", broadcastActive || broadcastStarting, Modifier.weight(1f),
                        pigment = ClayPigment.forCard(4))
                }
            }
        }

        ClaySurface(shape = RoundedCornerShape(30.compactCorner), pigment = ClayPigment.forCard(1)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize()
                    .padding(14.compactSpace),
                verticalArrangement = Arrangement.spacedBy(12.compactSpace)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.compactSpace)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.compactSpace)
                    ) {
                        ClaySectionLabel("Live session")
                        Text(
                            text = if (broadcastActive || broadcastStarting) status else "No active broadcast",
                            color = if (broadcastActive) p.accentDeep else p.muted,
                            fontSize = 13.compactSp,
                            lineHeight = 18.compactLineSp,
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
                        fontSize = 24.compactSp,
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
                Row(horizontalArrangement = Arrangement.spacedBy(10.compactSpace)) {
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
            ClaySurface(shape = RoundedCornerShape(26.compactCorner), pigment = ClayPigment.forCard(2)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.compactSpace),
                    verticalArrangement = Arrangement.spacedBy(10.compactSpace)
                ) {
                    ClaySectionLabel("Enable notifications")
                    Text(
                        text = "Android notifications show capture and live-stream status, with a stop control.",
                        color = p.muted,
                        fontSize = 12.compactSp,
                        lineHeight = 17.compactLineSp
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
            fontSize = 10.compactSp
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
    quality: String,
    onQuality: (String) -> Unit,
    fps: String,
    onFps: (String) -> Unit,
    orientation: String,
    onOrientation: (String) -> Unit,
    broadcastActive: Boolean,
    broadcastStarting: Boolean,
    qualityUi: StreamQualityUiState = StreamQualityUiState(),
    onIframe: (String) -> Unit = {},
    /** Streaming mode (moved here from the removed Output Layout page). */
    streamingMode: StreamingMode = StreamingMode.AUTO,
    onSelectStreamingMode: (StreamingMode) -> Unit = {},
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
    visualMode: VisualQualityMode = VisualQualityMode.STANDARD,
    visualCustom: VisualQualitySettings = VisualQualitySettings(),
    onVisualMode: (VisualQualityMode) -> Unit = {},
    onVisualCustom: (VisualQualitySettings) -> Unit = {},
    onVisualReset: () -> Unit = {},
    onAbr: (Boolean) -> Unit = {},
    onMicMuted: (Boolean) -> Unit = {},
    /**
     * Phase 4: the two orientation groups.
     *
     * A slot so the page does not need to know how assignment state is
     * stored, and so a caller that passes nothing renders exactly as
     * before. The shell owns the assignment and hands down the already
     * derived conflict text, so the page cannot invent a startable plan.
     */
    orientationLanes: (@Composable () -> Unit)? = null,
    /** The simple page (Stream > Video quality): basics only. */
    showSimple: Boolean = true,
    /** The detailed section (Settings > Advanced): everything else. */
    showAdvanced: Boolean = true,
    /** Opens Settings > Advanced from the simple page. */
    onOpenAdvanced: () -> Unit = {},
    /** Current audio mode, shown read-only in the detailed section. */
    audioMode: String = "BALANCED"
) {
    val p = LocalMgsPalette.current
    val fpsInt = fps.toIntOrNull() ?: 30
    Column(verticalArrangement = Arrangement.spacedBy(14.compactSpace)) {
        if (showSimple) {
            ClayPageHeader(
                eyebrow = "Stream quality",
                title = "Video quality",
                subtitle = "Pick what suits your connection. Auto works for most phones.",
                accent = ClayAccent.Primary
            )
        }

        if (showSimple) {
        ClayOptionGroup(
            title = "Streaming mode",
            options = StreamingMode.entries.map { it.label },
            selected = streamingMode.label,
            onSelect = { label ->
                StreamingMode.entries.firstOrNull { it.label == label }?.let(onSelectStreamingMode)
            }
        )
        Text(
            text = modeDescription(streamingMode),
            color = p.muted,
            fontSize = 11.compactSp,
            lineHeight = 15.compactLineSp
        )
        }

        if (showAdvanced) {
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

        }

        if (showSimple) {
            ClaySurface(shape = RoundedCornerShape(30.compactCorner), pigment = ClayPigment.forCard(3)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.compactSpace),
                    verticalArrangement = Arrangement.spacedBy(14.compactSpace)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.compactSpace)
                        ) {
                            ClaySectionLabel("Video profile", tone = ClayTone.Info)
                            Text(
                                text = "Resolution and frame rate",
                                color = p.text,
                                fontSize = 18.compactSp,
                                fontWeight = FontWeight.Black
                            )
                        }
                        ClayIconBadge(
                            icon = Icons.Rounded.Speed,
                            containerColor = p.accentSoft,
                            contentColor = p.accentDeep
                        )
                    }
                    Text(
                        "Applies to selected destinations for the next stream and selects Custom (exact) mode. " +
                            "Use per-destination profiles for different output settings.",
                        color = p.muted, fontSize = 11.compactSp
                    )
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
                    if (comboState != CapabilityState.SUPPORTED) {
                        Text(
                            text = if (comboState == CapabilityState.UNSUPPORTED) {
                                "$quality @ ${fpsInt}fps failed this device's encoder pre-check. " +
                                    "Pick another option."
                            } else {
                                "$quality @ ${fpsInt}fps is not verified on this device. " +
                                    "Start is allowed; an unsupported planned output fails explicitly instead of lowering quality."
                            },
                            color = p.warning,
                            fontSize = 11.compactSp,
                            lineHeight = 16.compactLineSp
                        )
                    }
                    ClayToggleRow(
                        title = "Adjust quality automatically",
                        description = if (qualityUi.abrEnabled) {
                            "May adjust bitrate after sustained queue pressure and slow sending. Isolated destination pressure does not lower its shared encoder; when all destinations on that encoder are pressured, a common adjustment may affect them all. Targets are not receiver verification."
                        } else {
                            "Automatic network bitrate adjustment is off. Device safety may still limit rendering or frame rate."
                        },
                        checked = qualityUi.abrEnabled,
                        onCheckedChange = onAbr,
                        pigment = ClayPigment.forCard(2)
                    )
                    ClayButton(
                        label = "ADVANCED SETTINGS",
                        onClick = onOpenAdvanced,
                        style = ClayButtonStyle.Inset,
                        icon = Icons.Rounded.Speed,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (showAdvanced) {
            // Restored from the earlier duplicate removal: read-only here. The
            // mix itself is changed in the Audio tab.
            ClaySurface(shape = RoundedCornerShape(30.compactCorner), pigment = ClayPigment.forCard(4)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.compactSpace),
                    verticalArrangement = Arrangement.spacedBy(8.compactSpace)
                ) {
                    ClaySectionLabel("Audio source", tone = ClayTone.Active)
                    Text(
                        text = audioModeLabel(audioMode),
                        color = p.text,
                        fontSize = 13.compactSp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = audioModeDetail(audioMode),
                        color = p.muted,
                        fontSize = 10.compactSp,
                        lineHeight = 14.compactLineSp
                    )
                    Text(
                        text = "Change the mix in the Audio tab.",
                        color = p.muted,
                        fontSize = 10.compactSp
                    )
                }
            }
        }

        if (showAdvanced) {
            ClaySurface(shape = RoundedCornerShape(30.compactCorner), pigment = ClayPigment.forCard(5)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.compactSpace),
                    verticalArrangement = Arrangement.spacedBy(14.compactSpace)
                ) {
                    ClaySectionLabel("Detailed video", tone = ClayTone.Warning)
                    ClayOptionGroup("Orientation", listOf("AUTO", "LANDSCAPE", "PORTRAIT"), orientation, onOrientation)
                    ClayOptionGroup(
                        "I-frame interval",
                        listOf("1", "2", "3", "4"),
                        qualityUi.iframeSeconds,
                        onIframe,
                        suffix = " s"
                    )
                    Text(
                        text = "Automatic quality steps down after about 15 s of pressure and back up after " +
                            "about 60 s of stability. Every change is shown with its reason.",
                        color = p.muted,
                        fontSize = 10.compactSp,
                        lineHeight = 14.compactLineSp
                    )
                    Text(
                        text = "Bitrate is set per output in the destination profile editor above. " +
                            BitratePolicy.guidance(quality, fpsInt),
                        color = p.muted,
                        fontSize = 10.compactSp,
                        lineHeight = 14.compactLineSp
                    )
                    if (broadcastActive || broadcastStarting) {
                        Text(
                            text = "Requested ${mbps1(qualityUi.requestedBitrate)} Mbps ceiling • " +
                                "applied ${mbps1(qualityUi.appliedBitrate)} • " +
                                "measured ${mbps1(qualityUi.measuredBitrate)} Mbps out" +
                                (if (qualityUi.abrProof.isNotBlank()) "\nLast change: ${qualityUi.abrProof}" else ""),
                            color = p.muted,
                            fontSize = 10.compactSp,
                            lineHeight = 14.compactLineSp
                        )
                    }
                    Text(
                        text = if (streamingMode == StreamingMode.AUTO) {
                            "The starting profile uses available encoder evidence, explicit bitrate budgets, and Android safety limits. Network reachability is not upload capacity, and a pre-check is not proof of successful preparation. " +
                                "If the reviewed encoder configuration fails, startup reports the failure instead of silently lowering the selected profile."
                        } else {
                            "These are saved output settings. Encoder pre-checks are not proof of successful preparation, and network reachability is not upload capacity. " +
                                "A reviewed encoder configuration failure is reported instead of silently lowering the selected profile."
                        },
                        color = p.muted,
                        fontSize = 10.compactSp,
                        lineHeight = 14.compactLineSp
                    )
                }
            }
        }

        if (showAdvanced) {
            VisualQualityCard(
                mode = visualMode,
                custom = visualCustom,
                onMode = onVisualMode,
                onCustom = onVisualCustom,
                onReset = onVisualReset
            )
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
        if (showSimple && (broadcastActive || broadcastStarting)) {
            Text(
                text = "Stream health: ${telemetry.healthLabel()}",
                color = p.muted,
                fontSize = 11.compactSp
            )
        }
        if (showAdvanced && (broadcastActive || broadcastStarting)) {
            ClaySurface(shape = RoundedCornerShape(30.compactCorner), pigment = ClayPigment.forCard(6)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.compactSpace),
                    verticalArrangement = Arrangement.spacedBy(8.compactSpace)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.compactSpace)
                        ) {
                            ClaySectionLabel("Stream health", tone = ClayTone.Live)
                            Text(
                                text = telemetry.healthLabel(),
                                color = p.text,
                                fontSize = 18.compactSp,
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
                            fontSize = 11.compactSp,
                            lineHeight = 16.compactLineSp
                        )
                    }
                    // N4/N6 session dashboard (measured per-output truth).
                    if (qualityUi.outputsLine.isNotBlank()) {
                        Text(
                            text = "Outputs: ${qualityUi.outputsLine}",
                            color = p.muted,
                            fontSize = 11.compactSp,
                            lineHeight = 16.compactLineSp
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
                        fontSize = 11.compactSp,
                        lineHeight = 16.compactLineSp
                    )
                    Text(
                        text = statsDashboardLine(
                            qualityUi.statsConcurrent, qualityUi.statsTotal, qualityUi.statsAt
                        ),
                        color = p.muted,
                        fontSize = 11.compactSp,
                        lineHeight = 16.compactLineSp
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
                        fontSize = 11.compactSp,
                        lineHeight = 16.compactLineSp
                    )
                    Text(
                        text = sessionChatLine(qualityUi.sessionChatYt, qualityUi.sessionChatTw),
                        color = p.muted,
                        fontSize = 11.compactSp,
                        lineHeight = 16.compactLineSp
                    )
                    Text(
                        text = "YouTube ingest and viewer-side health aren't visible to the app — " +
                            "confirm them in YouTube Studio. Watching your own stream from the " +
                            "same account doesn't reliably count as a viewer.",
                        color = p.muted,
                        fontSize = 10.compactSp,
                        lineHeight = 14.compactLineSp
                    )
                    if (telemetry.surfaceHint) {
                        Text(
                            text = SurfaceRecoveryPolicy.GUIDANCE,
                            color = p.warning,
                            fontSize = 11.compactSp,
                            lineHeight = 16.compactLineSp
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
                            fontSize = 11.compactSp,
                            lineHeight = 16.compactLineSp
                        )
                    }
                }
            }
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

/**
 * Picture quality: Standard / Enhanced / Custom SDR grade selector.
 * Standard installs no extra color-grade filter (the compositor's
 * single-pass PixelClarity kernel handles crispness); Enhanced and
 * Custom drive the single GPU grade pass. Plain words only — no shader
 * parameters are exposed.
 */
@Composable
internal fun VisualQualityCard(
    mode: VisualQualityMode,
    custom: VisualQualitySettings,
    onMode: (VisualQualityMode) -> Unit,
    onCustom: (VisualQualitySettings) -> Unit,
    onReset: () -> Unit
) {
    val p = LocalMgsPalette.current
    ClaySurface(shape = RoundedCornerShape(30.compactCorner), pigment = ClayPigment.forCard(7)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.compactSpace),
            verticalArrangement = Arrangement.spacedBy(12.compactSpace)
        ) {
            ClaySectionLabel("Picture quality", tone = ClayTone.Accent)
            Text(
                text = "How the game image is graded",
                color = p.text,
                fontSize = 18.compactSp,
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
                fontSize = 11.compactSp,
                lineHeight = 16.compactLineSp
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
    Column(verticalArrangement = Arrangement.spacedBy(2.compactSpace)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                color = p.text,
                fontSize = 12.compactSp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = String.format(java.util.Locale.US, "%.2f", value),
                color = p.muted,
                fontSize = 12.compactSp,
                fontFamily = FontFamily.Monospace
            )
        }
        StudioMaterialSlider(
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
    var audioSection by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val p = LocalMgsPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(14.compactSpace)) {
        ClayPageHeader(
            eyebrow = "Audio mixer",
            title = "Choose what your stream hears",
            subtitle = "Balance game playback and your microphone before you go live.",
            accent = ClayAccent.Success
        )

        // The primary mix stays visible. Processing/compatibility are secondary disclosures.
        ClaySurface(shape = RoundedCornerShape(30.compactCorner), pigment = ClayPigment.forCard(8)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.compactSpace),
                verticalArrangement = Arrangement.spacedBy(14.compactSpace)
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
                        .padding(top = 2.compactSpace),
                    verticalArrangement = Arrangement.spacedBy(4.compactSpace)
                ) {
                    Text(
                        text = audioModeLabel(audioMode),
                        color = p.text,
                        fontSize = 13.compactSp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = audioModeDetail(audioMode),
                        color = p.muted,
                        fontSize = 11.compactSp,
                        lineHeight = 16.compactLineSp
                    )
                }
                Text(
                    text = "Actual playback capture depends on Android, the game and device support.",
                    color = p.muted,
                    fontSize = 10.compactSp,
                    lineHeight = 14.compactLineSp
                )
            }
        }
        SourceMixControls()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.compactSpace)) {
            ClayButton(if (audioSection == "Voice") "HIDE VOICE" else "VOICE PROCESSING",
                { audioSection = if (audioSection == "Voice") "" else "Voice" },
                modifier = Modifier.weight(1f), style = ClayButtonStyle.Raised)
            ClayButton(if (audioSection == "Compatibility") "HIDE OPTIONS" else "COMPATIBILITY",
                { audioSection = if (audioSection == "Compatibility") "" else "Compatibility" },
                modifier = Modifier.weight(1f), style = ClayButtonStyle.Raised)
        }
        if (audioSection == "Voice") {
        ClaySurface(shape = RoundedCornerShape(30.compactCorner), pigment = ClayPigment.forCard(9)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.compactSpace),
                verticalArrangement = Arrangement.spacedBy(12.compactSpace)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.compactSpace)
                    ) {
                        ClaySectionLabel("Voice optimization", tone = ClayTone.Active)
                        Text(
                            text = "Studio voice chain",
                            color = p.text,
                            fontSize = 18.compactSp,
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
                    fontSize = 11.compactSp,
                    lineHeight = 16.compactLineSp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.compactSpace)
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
                    fontSize = 10.compactSp,
                    lineHeight = 14.compactLineSp
                )
                ClayGroove()
                ClaySectionLabel("Capture diagnostics")
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.compactSpace)
                ) {
                    ClayKeyValueRow("Microphone source", AudioRouteLabels.micSourceLabel(micSource), audioCaptureActive && micSource != AudioRouteLabels.SOURCE_NONE, pigment = ClayPigment.forCard(0))
                    ClayKeyValueRow("External input", if (headsetConnected) "DETECTED" else "NONE", headsetConnected, pigment = ClayPigment.forCard(1))
                    ClayKeyValueRow("Stream audio", if (streamAudioMuted) "MUTED" else if (audioCaptureActive) "LIVE" else "UNMUTED", !streamAudioMuted && audioCaptureActive, pigment = ClayPigment.forCard(2))
                    ClayKeyValueRow("Microphone", if (micMuted) "MUTED" else if (audioCaptureActive) "LIVE" else "UNMUTED", !micMuted && audioCaptureActive, pigment = ClayPigment.forCard(3))
                    ClayKeyValueRow("Audio capture", if (audioCaptureActive) "ACTIVE" else "IDLE", audioCaptureActive, pigment = ClayPigment.forCard(4))
                }
                // N6 independent mic mute: the mic leg only — game
                // audio keeps streaming. GAME mode carries no mic, so
                // the service honestly refuses the toggle there.
                ClayToggleRow(
                    title = "Mute microphone only",
                    description = "Game audio keeps streaming. Unavailable in GAME mode (no mic in that mix).",
                    checked = micMuted,
                    onCheckedChange = onMicMuted,
                    pigment = ClayPigment.forCard(4)
                )
                Text(
                    text = "Values report the running broadcast session. The stream-audio mute silences microphone and game together; the local speaker button on the floating panel never affects the stream.",
                    color = p.muted,
                    fontSize = 10.compactSp,
                    lineHeight = 14.compactLineSp
                )
            }
        }

        }
        if (audioSection == "Compatibility") {
        ClaySurface(shape = RoundedCornerShape(30.compactCorner), pigment = ClayPigment.forCard(10)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.compactSpace),
                verticalArrangement = Arrangement.spacedBy(12.compactSpace)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.compactSpace)
                    ) {
                        ClaySectionLabel("BGMI voice chat compatibility")
                        Text(
                            text = "Microphone bridge",
                            color = p.text,
                            fontSize = 18.compactSp,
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
                    fontSize = 11.compactSp,
                    lineHeight = 16.compactLineSp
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
}


/** The same source-owned gain snapshots consumed by ProcessedMixAudioSource; no fake alert channel. */
@Composable
internal fun SourceMixControls() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val p = LocalMgsPalette.current
    var mix by remember { mutableStateOf(com.jubersaleem.mobilegamingstreamer.capture.AudioStudioStore.settings) }
    androidx.compose.runtime.LaunchedEffect(context) {
        com.jubersaleem.mobilegamingstreamer.capture.AudioStudioStore.load(context)
        mix = com.jubersaleem.mobilegamingstreamer.capture.AudioStudioStore.settings
    }
    fun save(value: com.jubersaleem.mobilegamingstreamer.capture.AudioStudioSettings) {
        com.jubersaleem.mobilegamingstreamer.capture.AudioStudioStore.save(context, value)
        mix = com.jubersaleem.mobilegamingstreamer.capture.AudioStudioStore.settings
    }
    ClaySurface {
        Column(Modifier.fillMaxWidth().padding(14.compactSpace), verticalArrangement = Arrangement.spacedBy(16.compactSpace)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    ClaySectionLabel("Audio mixer")
                    Text("Sound channels", color = p.text, fontSize = 20.compactSp, fontWeight = FontWeight.ExtraBold)
                }
                ClayButton("Reset mix", { save(mix.copy(micGain = 1f, gameGain = 1f, masterGain = 1f)) }, style = ClayButtonStyle.Raised)
            }
            @Composable fun Gain(label: String, value: Float, maximum: Float,
                                 pigment: ClayPigment, change: (Float) -> Unit) {
                val channelShape = RoundedCornerShape(28.compactCorner)
                val channelPalette = p.forPigment(pigment)
                val channelSurface = if (p.material == MgsMaterial.NEUMORPHISM)
                    clayInsetModifier(channelShape) else Modifier.clayMaterial(
                        p, channelShape, pigment.stops(p)[1], rank = ClayRank.Control, pigment = pigment)
                Column(Modifier.fillMaxWidth().then(channelSurface).padding(horizontal = 16.compactSpace, vertical = 8.compactSpace),
                    verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(label, modifier = Modifier.weight(1f), color = channelPalette.text, fontSize = 13.compactSp, fontWeight = FontWeight.Bold)
                        Text("${(value * 100).toInt()}%", color = channelPalette.primaryInk, fontSize = 13.compactSp, fontWeight = FontWeight.Bold)
                    }
                    StudioMaterialSlider(value, change, 0f..maximum, androidx.compose.material3.SliderDefaults.colors(), Modifier.fillMaxWidth())
                }
            }
            Gain("Microphone", mix.micGain, 2f, ClayPigment.forCard(0)) { save(mix.copy(micGain = it)) }
            Gain("Game audio", mix.gameGain, 2f, ClayPigment.forCard(1)) { save(mix.copy(gameGain = it)) }
            Gain("Stream master", mix.masterGain, 1.5f, ClayPigment.forCard(2)) { save(mix.copy(masterGain = it)) }
            Text("Saved source levels apply to the processed stream mix. Capture mode and mute controls remain independent; local speaker volume is unchanged.",
                color = p.muted, fontSize = 10.compactSp, lineHeight = 14.compactLineSp)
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
internal fun DestinationProfileEditorCard(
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
        } else if (id == "youtube_vertical") {
            "YouTube vertical"
        } else {
            customNames.firstOrNull { it.id == id }?.displayName() ?: id
        }

    ClaySurface(shape = RoundedCornerShape(30.compactCorner), pigment = ClayPigment.forCard(11)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.compactSpace),
            verticalArrangement = Arrangement.spacedBy(12.compactSpace)
        ) {
            ClaySectionLabel("Output per destination")
            Text(
                text = "Each destination keeps its own orientation, resolution, " +
                    "frame rate and bitrate. Saving one never changes another.",
                color = p.muted,
                fontSize = 11.compactSp,
                lineHeight = 15.compactLineSp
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
                            fontSize = 13.compactSp,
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
                            fontSize = 11.compactSp,
                            lineHeight = 15.compactLineSp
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
                fontSize = 12.compactSp,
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
                fontSize = 11.compactSp,
                lineHeight = 15.compactLineSp
            )
            problem?.let {
                Text(text = it, color = p.danger, fontSize = 11.compactSp, lineHeight = 15.compactLineSp)
            }
            ClayButton(
                label = if (dirty) "DONE · SAVE THIS DESTINATION" else "SAVED · NOT ENCODER-VERIFIED",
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
                fontSize = 11.compactSp,
                lineHeight = 15.compactLineSp
            )
        }
    }
}
