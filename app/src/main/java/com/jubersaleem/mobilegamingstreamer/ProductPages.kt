package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Real identity and legal routes, arranged as a colourful grouped clay sheet.
 * Every surface, orb and pill is drawn from [LocalMgsPalette] — no image assets.
 */
@Composable
fun AboutPage(onTerms: () -> Unit, onPrivacy: () -> Unit, onBack: (() -> Unit)? = null) {
    val p = LocalMgsPalette.current
    val engine = when (p.material) {
        MgsMaterial.CLAY -> "Claymorphism"
        MgsMaterial.NEUMORPHISM -> "Neumorphism"
        else -> "Liquid Glass"
    }
    val colour = "#%06X".format(p.primary.toArgb() and 0xFFFFFF)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ClayPageHeader("About", "Built for mobile gamers who stream",
            "An independent mobile broadcast studio. Real controls, clear session status.",
            accent = ClayAccent.Primary)
        ClaySurface(depth = ClayDepth.Deep, pigment = ClayPigment.Coral) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ClayIconBadge(Icons.Rounded.PlayArrow,
                        ClayPigment.Coral.badgeFill(p), ClayPigment.Coral.badgeInk(p), Modifier.size(60.dp))
                    Column(Modifier.weight(1f)) {
                        Text("MGS STUDIO", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Mobile broadcast studio", color = p.muted, fontSize = 12.sp)
                    }
                }
                Text("Share gameplay with your community. Arrange scenes, balance audio and choose your streaming destinations — with explicit Android capture consent.",
                    color = p.text, fontSize = 13.sp, lineHeight = 19.sp)
                val details = listOf("VERSION" to BuildConfig.VERSION_NAME,
                    "BUILD" to BuildConfig.VERSION_CODE.toString(), "ENGINE" to engine,
                    "ACCENT" to colour, "APPEARANCE" to if (p.isDark) "Dark" else "Light",
                    "SETTINGS" to "On device")
                val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val columns = if (maxWidth < 280.dp || fontScale >= 1.5f) 1
                        else if (maxWidth >= 340.dp && fontScale < 1.2f) 3 else 2
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        var tileIndex = 0
                        details.chunked(columns).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { (label, value) ->
                                    AboutInfoTile(label, value, ClayPigment.forCard(tileIndex), Modifier.weight(1f))
                                    tileIndex++
                                }
                                if (row.size < columns) Spacer(Modifier.weight((columns - row.size).toFloat()))
                            }
                        }
                    }
                }
            }
        }
        ClaySectionLabel("Our approach", tone = ClayTone.Accent)
        AboutApproachRow(Icons.Rounded.PlayArrow, "Broadcast first",
            "Choose real outputs and review the plan before publishing. Configuration is not proof that a broadcast is live.",
            ClayPigment.Sky)
        AboutApproachRow(Icons.Rounded.Info, "Nothing simulated",
            "Unavailable measurements stay visibly unavailable. Android, your game and the receiving platform determine compatibility.",
            ClayPigment.Lavender)
        AboutApproachRow(Icons.Rounded.VerifiedUser, "Local control",
            "Settings and layouts are saved on this device. Account connections, capture and sharing use explicit actions and platform permissions.",
            ClayPigment.Blush)
        Text("Mobile Gaming Streamer is an independent product. It is not affiliated with, endorsed by or sponsored by any game publisher or streaming platform. Third-party names and marks belong to their respective owners.",
            color = p.muted, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(horizontal = 6.dp))
        ClaySectionLabel("Documents", tone = ClayTone.Info)
        ClayMenuRow(Icons.Rounded.Lock, "Privacy Policy", "What the app captures, stores and shares.",
            onPrivacy, pigment = ClayPigment.Lavender)
        ClayMenuRow(Icons.Rounded.VerifiedUser, "Terms & Conditions", "The rules that apply when you broadcast.",
            onTerms, pigment = ClayPigment.Sky)
        ClaySectionLabel("Developed by", tone = ClayTone.Active)
        ClaySurface(pigment = ClayPigment.Mint) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ClayIconBadge(Icons.Rounded.Person,
                        ClayPigment.Mint.badgeFill(p), ClayPigment.Mint.badgeInk(p), Modifier.size(48.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Juber Saleem", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text("Independent Android app developer • BGMI / PUBG Mobile streamer",
                            color = p.muted, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                }
            }
        }
        if (onBack != null) ClayButton("DONE", onBack, Modifier.fillMaxWidth(), style = ClayButtonStyle.Filled)
    }
}

@Composable
private fun AboutInfoTile(label: String, value: String, pigment: ClayPigment, modifier: Modifier) {
    val p = LocalMgsPalette.current
    val tilePalette = p.forPigment(pigment)
    androidx.compose.runtime.CompositionLocalProvider(LocalMgsPalette provides tilePalette) {
        Column(
            modifier.clayMaterial(
                p, RoundedCornerShape(24.dp), pigment.stops(p)[1],
                rank = ClayRank.Control, drop = false, pigment = pigment
            ).padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(Modifier.size(6.dp).clip(androidx.compose.foundation.shape.CircleShape)
                .background(pigment.dot(p)))
            Text(label, color = tilePalette.muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = .7.sp)
            Text(value, color = tilePalette.text, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
private fun AboutApproachRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    detail: String,
    pigment: ClayPigment = ClayPigment.Lavender
) {
    val p = LocalMgsPalette.current
    val rowPalette = p.forPigment(pigment)
    androidx.compose.runtime.CompositionLocalProvider(LocalMgsPalette provides rowPalette) {
        Row(Modifier.fillMaxWidth().clayMaterial(
            p, RoundedCornerShape(32.dp), pigment.stops(p)[1], rank = ClayRank.Card, pigment = pigment
        ).padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ClayIconBadge(icon, pigment.badgeFill(p), pigment.badgeInk(p), Modifier.size(44.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = rowPalette.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(detail, color = rowPalette.muted, fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
    }
}

/** Legal document page: privacy policy or terms and conditions. */
@Composable
fun LegalPage(
    title: String,
    body: String,
    onBack: () -> Unit,
    onClearLocalCrashHistory: () -> Boolean = { false }
) {
    var confirmClear by remember { mutableStateOf(false) }
    var clearResult by remember { mutableStateOf<String?>(null) }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear local crash history?") },
            text = { Text("Deletes saved crash reports and breadcrumbs on this device. Does not change accounts, stream keys, scenes or an active broadcast. New diagnostic events may be recorded as you keep using the app. Copies already shared and Android system logs are not deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    clearResult = if (onClearLocalCrashHistory())
                        "Saved crash history cleared." else "Could not clear crash history. Try again."
                    confirmClear = false
                }) { Text("CLEAR") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("CANCEL") } }
        )
    }
    val p = LocalMgsPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(12.compactSpace)) {
        ClayButton(
            label = "BACK TO SETTINGS",
            onClick = onBack,
            style = ClayButtonStyle.Raised,
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            modifier = Modifier.fillMaxWidth()
        )
        if (body == PrivacyText) {
            ClayButton(
                label = "CLEAR LOCAL CRASH HISTORY",
                onClick = { confirmClear = true },
                style = ClayButtonStyle.Raised,
                modifier = Modifier.fillMaxWidth()
            )
            clearResult?.let { Text(it, color = p.muted, fontSize = 12.compactSp) }
        }
        ClayPageHeader(
            eyebrow = "Legal",
            title = title,
            subtitle = "Mobile Gaming Streamer • Version $MgsVersionName",
            accent = ClayAccent.Info
        )
        ClaySurface(shape = RoundedCornerShape(28.compactCorner), pigment = ClayPigment.Sky) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.compactSpace),
                verticalArrangement = Arrangement.spacedBy(12.compactSpace)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.compactSpace)
                ) {
                    ClayIconBadge(Icons.Rounded.Lock, p.accentSoft, p.accentDeep, Modifier.size(34.dp))
                    Text(
                        text = "READ ON THIS DEVICE",
                        color = p.muted,
                        fontSize = 9.compactSp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.2.sp
                    )
                }
                Text(
                    text = body,
                    color = p.text,
                    fontSize = 12.compactSp,
                    lineHeight = 19.compactLineSp
                )
            }
        }
    }
}

const val TermsText = """
Last updated: 20 November 2026

1. About the app
Mobile Gaming Streamer is an independent Android application developed by Juber Saleem. It provides tools to capture a user-selected screen or app and send a live audiovisual stream to an RTMP destination chosen by the user.

2. Your responsibility
You are responsible for the stream URL, stream key, content, gameplay, audio, chat and destination account that you use. Keep your stream key private. Do not stream content unless you have the rights and permissions required to do so. Obtain appropriate consent before broadcasting another person's voice or other personal information.

3. Platform and game rules
You must follow the terms, community rules, copyright requirements and applicable laws of the game, streaming service and any other service you use. This app does not grant rights to game content, music, chat, logos or other third-party material.

4. Permissions and user control
Screen capture starts only after Android's system confirmation. Microphone access requires Android permission. The optional floating control requires Display over other apps permission. The Accessibility service is used for microphone concurrency during gameplay; it is not intended to inspect screen content or automate gameplay. You can disable permissions or stop a stream at any time in Android settings or in the app.

5. Availability and limitations
The app is provided on an evolving development basis. Compatibility, video quality, audio capture, network delivery and uptime are not guaranteed. Android, device manufacturers, games and streaming platforms may restrict capture or change their behaviour.

6. Acceptable use
Do not use the app for unlawful streaming, harassment, privacy violations, copyright infringement, cheating, circumvention of platform restrictions or any activity that harms others.

7. Third-party services
RTMP destinations, YouTube chat and other third-party services are governed by their own terms and privacy policies. We do not control their availability, moderation, retention or processing.

8. Disclaimer and liability
To the maximum extent permitted by applicable law, the app is provided “as is” and “as available”, without warranties of uninterrupted service or fitness for a particular purpose. Nothing in these terms excludes liability that cannot legally be excluded.

9. Changes
These terms may be updated as the app develops. The latest version will be shown in the app and on the project's published policy page.

10. Contact
For app support or policy questions, use the support contact shown on the app's store listing.
"""

const val PrivacyText = """
Last updated: 15 December 2026

Developer: Juber Saleem
App: Mobile Gaming Streamer

This policy describes the current development build. It must be reviewed and kept accurate whenever app code, SDKs, destinations or data practices change.

1. Information handled by the app
• Screen video: Android MediaProjection captures the screen or app window you explicitly select after Android displays its system consent prompt.
• Optional scene camera and media: camera layers use Android CAMERA permission. Images and videos you select are read through their selected document access. These sources can appear in local scene previews and in composed output sent to your chosen streaming destination. Scene layouts and selected media references are saved locally.
• Microphone audio: if you choose a microphone or mixed audio mode, the app uses the microphone after Android permission is granted. Audio may include your voice and nearby sounds.
• Internal playback audio: if you choose game or mixed audio, the app requests Android playback capture. Android and the game can restrict which audio is capturable; teammate voice chat is not guaranteed to be included.
• Stream destination and key: the RTMP/RTMPS server address and stream key you enter are used to establish the stream. If “Remember key securely on this device” is enabled, the key is encrypted with an Android Keystore AES-GCM key and its ciphertext is stored only in app-private local storage. If disabled, the key remains in memory for the current app process and is not saved. The key is sent only to the RTMP/RTMPS destination you configure.
• Smart Auto upload preflight: after you select destinations and proceed through the GO LIVE startup guide, the app may send at most two 128 KiB blocks of generated test bytes (256 KiB total per check) to Cloudflare’s public speed-test upload endpoint on a validated default network, including metered mobile data. Your carrier or network provider may count these bytes toward a data allowance or charge for them. The app does not send a stream key, selected streaming destination URL, account identifier, screen image or audio. Cloudflare receives the network connection, including its IP address, under its own policies. The result is kept in memory for at most 30 seconds and is used only as a short path estimate; your selected RTMP destination may perform differently, sustained capacity is not measured, and receiver playback is not checked. A skipped, failed, timed-out, unavailable, unvalidated, or network-changed check leaves capacity UNKNOWN. Each later check—for example, after the network changes or the previous sample expires—may send another bounded sample of up to 256 KiB.
• Optional overlay: if enabled, the floating control displays stream status and controls over other apps.
• Accessibility service: the service supports microphone capture while a game uses voice chat. It does not retrieve window content, read text on screen, inspect UI nodes, click controls or automate gameplay. It subscribes to window-state events, but its event handler ignores them. It remains enabled until you turn it off in Android Settings; it does not itself start a broadcast. Compatibility is subject to Android, device and game audio-sharing restrictions. When you accept its in-app disclosure, the disclosure version and acceptance time are saved locally; this does not grant Android permissions.
• Optional YouTube integration: if you link YouTube in Settings → Accounts & Integrations, the app requests youtube.readonly and youtube authorization. It uses YouTube APIs to identify your channel, create or reuse and bind broadcasts/ingestion streams, request LIVE and COMPLETE transitions for your streaming session, read viewer/view/like counts and live timing, and read or send live-chat messages when enabled. Broadcast title, visibility, messages you send and selected broadcast settings are submitted to YouTube. A Public broadcast can be watched by other people. Google stores the authorization grant; the app holds access tokens in on-device memory and does not persist them in app preferences or on a developer server. Google/YouTube processes data under its terms and privacy policy.
• Optional Twitch chat: if you link Twitch, the app uses the Twitch device-code flow with the chat:read and chat:edit scopes to read and send chat and to show viewer counts. Tokens are encrypted with an Android Keystore key and stored only in app-private local storage. Twitch may process information under its own terms and privacy policy.
• Optional pipeline diagnostic recording: disabled by default. If you tap START DIAGNOSTIC RECORDING on the diagnostics page, the app records numeric stage windows for up to one hour (including while that page is closed), plus app version, package name, device model, Android API level and a SHA-256 hash of the installed APK. It does not record stream keys, destination URLs, chat messages, screen images or audio. SAVE JSON REPORT or SHARE JSON REPORT creates a JSON file in app-private cache and shares it only when you choose through Android's share sheet; the app does not automatically upload diagnostic reports to the developer. Clearing app storage or uninstalling removes the cached file; copies you already save or share are outside the app's control.

2. How streaming works
When you start a broadcast, the composed scene (including selected screen, camera or media layers) and selected audio are sent over your network to the RTMP/RTMPS endpoint you entered. That endpoint and the streaming platform may process, relay, record or make the stream public according to their own settings and policies. Use RTMPS where your provider supports it. Plain RTMP does not encrypt the stream in transit.

3. Local processing and developer collection
The current development build does not require an account and does not include developer-operated analytics, advertising or a developer cloud account service. Temporary interface state is stored locally on the device. An optional stream key is stored locally only when the user enables secure key remembering; the encrypted value is protected by Android Keystore. The developer does not receive a copy of your stream through a separate Mobile Gaming Streamer server. Your chosen streaming provider receives the stream.

4. Permissions
• CAMERA: optional camera layers in the scene preview and broadcast composition.
• RECORD_AUDIO: microphone audio and Android playback-capture eligibility for the selected audio mode.
• MediaProjection consent: screen/app video and eligible internal playback audio for a broadcast you initiate.
• Accessibility service (optional, off until you enable it in Android Settings): microphone concurrency support during gameplay as described above.
• SYSTEM_ALERT_WINDOW (Display over other apps): optional floating controls; the app requests this special access through Android Settings and works without it.
• POST_NOTIFICATIONS: ongoing broadcast/capture status notification and its Stop control where Android requires notification permission.
• Foreground service permissions and types (FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PROJECTION, FOREGROUND_SERVICE_MICROPHONE, FOREGROUND_SERVICE_CAMERA): keep an explicitly started broadcast or capture running with a user-visible notification; the camera and microphone types are used only for the corresponding selected inputs.
• INTERNET and ACCESS_NETWORK_STATE: connect to your selected RTMP/RTMPS destination, reach the YouTube/Twitch chat APIs when linked, and optionally run the disclosed Smart Auto upload preflight against Cloudflare on a validated default network; metered mobile data may count toward your carrier allowance or incur charges.
• MODIFY_AUDIO_SETTINGS: local speaker-volume control for the stream audio monitor.

5. Sharing and retention
Audiovisual content is sent to the destination you choose. The destination provider's collection, retention, access and deletion practices are controlled by that provider. The app does not operate a separate stream archive or developer-operated analytics backend in this build. Android may retain system diagnostics according to device settings.
Local crash reports, critical stream reports, diagnostic breadcrumbs and optional pipeline diagnostic recordings may include app/device/build information, errors, timestamps, numeric performance details and session-operation details. They are kept in app-private storage or app-private cache; saving or sharing a report is a user action, not automatic upload to the developer. Review any report before sharing it, and never post stream keys or access tokens in a public issue. Use Settings → Privacy Policy → Clear local crash history to delete saved app crash reports, critical stream reports and breadcrumbs without changing stream settings or accounts. New diagnostic events may be recorded as you continue using the app; this does not erase Android system logs or copies you already shared. Local preferences, saved encrypted credentials and other diagnostics can be removed by clearing app storage or uninstalling. Removing app data does not delete a broadcast or recording already held by YouTube, Twitch or your chosen destination.


6. Security
Keep your stream key confidential and use a secure RTMPS endpoint where available. Anyone with access to your stream key may be able to broadcast to your channel. Do not share sensitive information on screen or in voice chat.

7. Children
This app is not designed specifically for children. Parents and guardians should supervise minors' streaming, microphone use and sharing of personal information.

8. Your choices
You can stop capture from the app, floating control or Android notification. You can revoke microphone, notification, overlay or Accessibility permissions in Android settings. You can unlink YouTube or Twitch in Settings → Accounts & Integrations; unlinking clears the authorization on this device and stops the chat connection. You can also revoke access on the provider side (your Google Account security settings or Twitch Settings → Connections). Uninstalling the app removes its local app data, subject to Android behaviour.

Provider information: Google Privacy Policy https://policies.google.com/privacy ; YouTube Terms https://www.youtube.com/t/terms ; Google Account third-party access https://myaccount.google.com/permissions . Provider-side removal and deletion are separate from clearing local app data.

9. Changes to this policy
This policy will be updated if app functionality, SDKs or data practices change. The Play Store Data safety form must describe the exact release build and every included SDK.

10. Contact
For privacy questions or support, use the support contact shown on the app's store listing.
"""
