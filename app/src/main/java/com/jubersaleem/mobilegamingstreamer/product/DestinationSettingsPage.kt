package com.jubersaleem.mobilegamingstreamer.product

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayDepth
import com.jubersaleem.mobilegamingstreamer.ClayPigment
import com.jubersaleem.mobilegamingstreamer.ClaySectionLabel
import com.jubersaleem.mobilegamingstreamer.ClaySurface
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationReadiness.Connection
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationReadiness.EndpointState
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationReadiness.Platform
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationReadiness.Readiness
import com.jubersaleem.mobilegamingstreamer.destinations.RtmpProviderIdentity

/**
 * Phase 4: the streaming-destination section of Settings.
 *
 * It presents platforms, never selection: connecting a YouTube account and
 * switching a platform on happen **here**, while choosing what a given
 * broadcast uses happens on the stream page. Keeping those apart is what
 * stops a Settings change from silently altering the next session.
 *
 * ## What this screen guarantees
 *
 * - YouTube shows its real connection state. It offers "Connect" only when
 *   the account is genuinely not connected, and "Disconnect" only when it
 *   genuinely is; a state that has not been confirmed says so instead of
 *   guessing in either direction.
 * - A custom RTMP platform shows URL/key validity and can be validated
 *   before it is ever used. The stream key is written but **never
 *   re-displayed**: the field reports whether one is stored, not what it
 *   is.
 * - Facebook and Twitch are visible, named, and explained as upcoming,
 *   with their toggles disabled and OFF. They cannot be switched on, so
 *   they cannot reach a selection.
 */
@Composable
fun DestinationSettingsSection(
    youTubeConnection: Connection,
    youTubeHasChannel: Boolean,
    youTubeChannelTitle: String?,
    youTubeEnabled: Boolean,
    onYouTubeToggle: (Boolean) -> Unit,
    onYouTubeConnect: () -> Unit,
    onYouTubeDisconnect: () -> Unit,
    rtmpEndpointState: EndpointState,
    rtmpName: String?,
    rtmpEnabled: Boolean,
    onRtmpToggle: (Boolean) -> Unit,
    onRtmpEdit: () -> Unit,
    onRtmpValidate: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalMgsPalette.current

    val yt = com.jubersaleem.mobilegamingstreamer.destinations.DestinationReadiness.youTube(
        connection = youTubeConnection,
        hasChannel = youTubeHasChannel,
        enabled = youTubeEnabled
    )
    val rtmp = com.jubersaleem.mobilegamingstreamer.destinations.DestinationReadiness.rtmp(
        endpoint = rtmpEndpointState,
        enabled = rtmpEnabled
    )

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.compactSpace)) {
        ClaySectionLabel("Streaming destinations")

        ClaySurface(shape = RoundedCornerShape(30.compactCorner), depth = ClayDepth.Deep, pigment = ClayPigment.forCard(0)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.compactSpace),
                verticalArrangement = Arrangement.spacedBy(4.compactSpace)
            ) {
                // ---- YouTube ----
                MgsPlatformRow(
                    initial = "YT",
                    accent = { com.jubersaleem.mobilegamingstreamer.ProviderMark(RtmpProviderIdentity.YOUTUBE, size = 24.dp) },
                    name = "YouTube",
                    detail = youTubeDetail(
                        connection = youTubeConnection,
                        hasChannel = youTubeHasChannel,
                        channelTitle = youTubeChannelTitle
                    ),
                    chipText = youTubeChip(yt),
                    chipTone = toneOf(yt),
                    toggleChecked = youTubeEnabled && yt.isSelectable(),
                    toggleEnabled = yt.isSelectable(),
                    onToggle = onYouTubeToggle
                )

                // Connection management, shown only when it applies.
                when {
                    youTubeConnection == Connection.CONNECTED -> {
                        InlineAction(
                            text = "Disconnect YouTube account",
                            onClick = onYouTubeDisconnect
                        )
                    }
                    youTubeConnection == Connection.DISCONNECTED ||
                        youTubeConnection == Connection.UNVERIFIED -> {
                        InlineAction(
                            text = if (youTubeConnection == Connection.UNVERIFIED) {
                                "Reconnect YouTube account"
                            } else {
                                "Connect YouTube account"
                            },
                            onClick = onYouTubeConnect
                        )
                    }
                    else -> Unit // CHECKING: offer nothing, promise nothing.
                }

                Rule()

                // ---- Custom RTMP ----
                MgsPlatformRow(
                    initial = "R",
                    accent = { com.jubersaleem.mobilegamingstreamer.ProviderMark(RtmpProviderIdentity.GENERIC_RTMP, size = 24.dp) },
                    name = rtmpDisplayName(rtmpName),
                    detail = rtmpDetail(rtmpEndpointState),
                    chipText = rtmpChip(rtmp),
                    chipTone = toneOf(rtmp),
                    toggleChecked = rtmpEnabled && rtmp.isSelectable(),
                    toggleEnabled = rtmp.isSelectable(),
                    onToggle = onRtmpToggle
                )
                Row {
                    InlineAction(
                        text = if (rtmpEndpointState == EndpointState.VALID) {
                            "Change server and key"
                        } else {
                            "Add server and key"
                        },
                        onClick = onRtmpEdit
                    )
                    Spacer(Modifier.width(16.dp))
                    InlineAction(text = "Test connection", onClick = onRtmpValidate)
                }

                Rule()

                // ---- Coming soon: visible, explained, inert ----
                MgsPlatformRow(
                    initial = "FB",
                    accent = { com.jubersaleem.mobilegamingstreamer.ProviderMark(RtmpProviderIdentity.FACEBOOK, size = 24.dp) },
                    name = Platform.FACEBOOK.displayName,
                    detail = "Coming soon",
                    chipText = "Coming soon",
                    chipTone = StatusTone.DISABLED,
                    toggleChecked = false,
                    toggleEnabled = false,
                    onToggle = { }
                )
                Rule()
                MgsPlatformRow(
                    initial = "TW",
                    accent = { com.jubersaleem.mobilegamingstreamer.ProviderMark(RtmpProviderIdentity.TWITCH, size = 24.dp) },
                    name = Platform.TWITCH.displayName,
                    detail = "Coming soon",
                    chipText = "Coming soon",
                    chipTone = StatusTone.DISABLED,
                    toggleChecked = false,
                    toggleEnabled = false,
                    onToggle = { }
                )
            }
        }

        // Explain the difference the user is managing, so the three states
        // are not conflated in their head either.
        Text(
            text = "Connecting or enabling a platform here only makes it " +
                "available. Choose which platforms each stream uses on the " +
                "stream page.",
            color = p.muted,
            fontSize = 10.compactSp
        )
    }
}

/** Short status chip for YouTube. */
private fun youTubeChip(readiness: Readiness): String? = when {
    readiness is Readiness.ComingSoon -> "Coming soon"
    readiness is Readiness.Ready -> if (readiness.enabled) "On" else "Off"
    readiness is Readiness.NeedsAttention -> "Action needed"
    else -> null
}

/** Short status chip for RTMP. */
private fun rtmpChip(readiness: Readiness): String? = when {
    readiness is Readiness.Ready -> if (readiness.enabled) "On" else "Off"
    readiness is Readiness.NeedsAttention -> "Action needed"
    else -> null
}

/** Map readiness onto the palette tone the chip should use. */
private fun toneOf(readiness: Readiness): StatusTone = when {
    readiness is Readiness.ComingSoon -> StatusTone.DISABLED
    readiness is Readiness.Ready && readiness.enabled -> StatusTone.OK
    readiness is Readiness.Ready -> StatusTone.NEUTRAL
    readiness is Readiness.NeedsAttention -> StatusTone.WARN
    readiness is Readiness.Blocked -> StatusTone.WARN
    else -> StatusTone.NEUTRAL
}

/** Subtitle under the YouTube row: the real state, in plain words. */
private fun youTubeDetail(
    connection: Connection,
    hasChannel: Boolean,
    channelTitle: String?
): String = when (connection) {
    Connection.CHECKING -> "Checking account…"
    Connection.UNVERIFIED -> "Connection needs confirming"
    Connection.DISCONNECTED -> "Not connected"
    Connection.CONNECTED -> when {
        !hasChannel -> "No channel on this account"
        !channelTitle.isNullOrBlank() -> "Connected · $channelTitle"
        else -> "Connected"
    }
}

/** Subtitle under the RTMP row. Never prints the URL or the key. */
private fun rtmpDetail(endpoint: EndpointState): String = when (endpoint) {
    EndpointState.VALID -> "Server and key saved securely"
    EndpointState.MISSING -> "No server configured"
    EndpointState.INVALID -> "Server URL is not valid"
    EndpointState.NO_KEY -> "Stream key missing"
}

private fun rtmpDisplayName(name: String?): String =
    name?.trim()?.takeIf { it.isNotEmpty() } ?: "Custom RTMP"

/** A small text button used for secondary actions inside a card. */
@Composable
private fun InlineAction(text: String, onClick: () -> Unit) {
    val p = LocalMgsPalette.current
    Text(
        text = text,
        color = p.primaryInk,
        fontSize = 12.compactSp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .padding(vertical = 6.compactSpace)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
    )
}

/** Thin separator between platform rows inside one card. */
@Composable
private fun Rule() {
    val p = LocalMgsPalette.current
    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .padding(vertical = 6.compactSpace)
            .background(p.inset)
    )
}
