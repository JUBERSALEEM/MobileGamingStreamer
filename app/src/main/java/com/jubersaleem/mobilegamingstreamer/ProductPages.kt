package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * ARCSTREAM-style About and Legal bottom sheets.
 *
 * Every surface, badge and pill resolves from [LocalMgsPalette] and
 * [ClayPigment] — no image assets, no fabricated metrics. Legal copy in
 * [TermsText] and [PrivacyText] is unchanged; only presentation is redesigned
 * as switchable accordion section cards and a paged section reader.
 */

/** Pure legal document parser: preamble plus numbered sections. */
data class LegalSection(val number: Int, val title: String, val body: String)
data class LegalDocument(val lastUpdated: String?, val preamble: String, val sections: List<LegalSection>)

fun parseLegalDocument(body: String): LegalDocument {
    val lines = body.lineSequence().map { it.trimEnd() }.toList()
    val lastUpdated = lines.firstOrNull { it.startsWith("Last updated:") }
        ?.removePrefix("Last updated:")?.trim()
    val heading = Regex("^(\\d+)\\.\\s+(.+)$")
    val firstSection = lines.indexOfFirst { heading.matches(it) }
    if (firstSection < 0) {
        return LegalDocument(lastUpdated, body.trim(), emptyList())
    }
    val preamble = lines.take(firstSection)
        .filter { it.isNotBlank() && !it.startsWith("Last updated:") }
        .joinToString("\n")
    val sections = mutableListOf<LegalSection>()
    var currentNumber = 0
    var currentTitle = ""
    val currentBody = mutableListOf<String>()
    fun flush() {
        if (currentNumber > 0) {
            sections += LegalSection(currentNumber, currentTitle, currentBody.joinToString("\n").trim())
        }
        currentBody.clear()
    }
    for (line in lines.drop(firstSection)) {
        val match = heading.matchEntire(line)
        if (match != null) {
            flush()
            currentNumber = match.groupValues[1].toIntOrNull() ?: 0
            currentTitle = match.groupValues[2].trim()
        } else if (currentNumber > 0) {
            currentBody += line
        }
    }
    flush()
    return LegalDocument(lastUpdated, preamble, sections)
}

@Composable
fun AboutPage(onTerms: () -> Unit, onPrivacy: () -> Unit, onBack: (() -> Unit)? = null) {
    val p = LocalMgsPalette.current
    val engine = when (p.material) {
        MgsMaterial.CLAY -> "Claymorphism"
        MgsMaterial.NEUMORPHISM -> "Neumorphism"
        else -> "Liquid Glass"
    }
    val colour = "#%06X".format(p.primary.toArgb() and 0xFFFFFF)
    val dismiss: () -> Unit = onBack ?: {}
    MgsSheet(
        onDismiss = dismiss,
        eyebrow = "ABOUT",
        title = "Built for mobile gamers who stream",
        subtitle = "An independent studio app, designed for Android.",
        versionBadge = "v${BuildConfig.VERSION_NAME}",
        pigment = ClayPigment.Lavender,
        doneLabel = "Done · or swipe down"
    ) {
        // Pink clay hero card with app mark, version pill and six info tiles.
        ClaySurface(
            depth = ClayDepth.Deep,
            pigment = ClayPigment.Blush,
            shape = RoundedCornerShape(28.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        Modifier.size(56.dp).clip(RoundedCornerShape(20.dp))
                            .background(if (p.isDark) p.elevated else Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(30.dp),
                            tint = p.primary
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text("MGS STUDIO", color = p.text, fontSize = 21.sp, fontWeight = FontWeight.Black)
                        Text("Mobile broadcast studio", color = p.muted, fontSize = 12.sp)
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (p.isDark) p.elevated else Color.White.copy(alpha = .92f))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(p.success))
                        Text(
                            "v${BuildConfig.VERSION_NAME}",
                            color = p.text,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
                Text(
                    "A mobile-first RTMP studio for sharing gameplay with your community. One destination pipeline, one surface engine, and a scene canvas you can arrange while the stream is running.",
                    color = p.text,
                    fontSize = 12.5.sp,
                    lineHeight = 18.compactLineSp
                )
                val details = listOf(
                    "BUILD" to "${BuildConfig.VERSION_NAME}\nb${BuildConfig.VERSION_CODE}",
                    "ENGINE" to engine,
                    "COLOUR" to colour,
                    "APPEARANCE" to if (p.isDark) "Dark" else "Light",
                    "SETTINGS" to "On device",
                    "CAPTURE" to "Android consent"
                )
                val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val columns = if (maxWidth < 280.dp || fontScale >= 1.5f) 1
                        else if (maxWidth >= 340.dp && fontScale < 1.2f) 3 else 2
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        var tileIndex = 0
                        details.chunked(columns).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { (label, value) ->
                                    MgsInsetInfoRow(
                                        label,
                                        value,
                                        modifier = Modifier.weight(1f),
                                        pigment = ClayPigment.forCard(tileIndex)
                                    )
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
        Text(
            "Simple controls, explicit capture consent and transparent streaming status. The app is under active development: compatibility and audio capture depend on Android, the device, the game and the platform you stream to.",
            color = p.text,
            fontSize = 12.compactSp,
            lineHeight = 17.compactLineSp
        )
        AboutApproachRow(
            Icons.Rounded.PlayArrow,
            "Broadcast first",
            "Every screen exists to get one honest answer: can this device send a clean stream right now, and to which outputs.",
            ClayPigment.Lavender
        )
        AboutApproachRow(
            Icons.Rounded.Info,
            "Nothing simulated",
            "Metrics that have not been measured show a dash. Toggles that need a missing engine stay visibly off instead of pretending to work.",
            ClayPigment.Sky
        )
        AboutApproachRow(
            Icons.Rounded.VerifiedUser,
            "Local by design",
            "No account, no analytics SDK, no developer cloud. Keys and layouts stay on the device unless you send them to a destination.",
            ClayPigment.Mint
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(if (p.isDark) p.elevated else Color.White.copy(alpha = .94f))
                .padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Rounded.Info, null, tint = p.primaryInk, modifier = Modifier.size(18.dp))
            Text(
                "Mobile Gaming Streamer is an independent product. It is not affiliated with, endorsed by or sponsored by any game publisher or streaming platform. Third-party names and marks belong to their respective owners.",
                color = p.muted,
                fontSize = 11.5.compactSp,
                lineHeight = 16.compactLineSp,
                modifier = Modifier.weight(1f)
            )
        }
        ClaySectionLabel("Documents", tone = ClayTone.Info)
        ClayMenuRow(
            Icons.Rounded.Lock,
            "Privacy Policy",
            "What the app captures, stores and shares.",
            onPrivacy,
            pigment = ClayPigment.Blush,
            badge = "10 SECTIONS"
        )
        ClayMenuRow(
            Icons.Rounded.VerifiedUser,
            "Terms & Conditions",
            "The rules that apply when you broadcast.",
            onTerms,
            pigment = ClayPigment.Blush,
            badge = "10 SECTIONS"
        )
        ClaySectionLabel("Developed by", tone = ClayTone.Active)
        ClaySurface(pigment = ClayPigment.Lavender, shape = RoundedCornerShape(28.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        Modifier.size(46.dp).clip(CircleShape)
                            .background(if (p.isDark) p.elevated else Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("JS", color = p.primaryInk, fontSize = 15.sp, fontWeight = FontWeight.Black)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Juber Saleem", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Independent Android app developer · BGMI / PUBG Mobile streamer",
                            color = p.muted,
                            fontSize = 11.sp,
                            lineHeight = 15.compactLineSp
                        )
                    }
                }
                MgsInsetInfoRow(
                    "INSTALLED BUILD",
                    "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    pigment = ClayPigment.Lavender
                )
                MgsInsetInfoRow(
                    "POLICY UPDATED",
                    "15 December 2026",
                    caption = "build ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    pigment = ClayPigment.Lavender
                )
            }
        }
    }
}

@Composable
private fun AboutApproachRow(
    icon: ImageVector,
    title: String,
    detail: String,
    pigment: ClayPigment
) {
    val p = LocalMgsPalette.current
    val rowPalette = p.forPigment(pigment)
    val shape = RoundedCornerShape(28.dp)
    CompositionLocalProvider(LocalMgsPalette provides rowPalette) {
        Row(
            Modifier.fillMaxWidth()
                .clip(shape)
                .clayMaterial(p, shape, pigment.stops(p)[1], rank = ClayRank.Card, pigment = pigment)
                .border(1.dp, if (p.isDark) p.clayEdge else Color.White.copy(alpha = .9f), shape)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                Modifier.size(44.dp).clip(CircleShape)
                    .background(pigment.badgeFill(p)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = pigment.badgeInk(p), modifier = Modifier.size(21.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = rowPalette.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(detail, color = rowPalette.muted, fontSize = 11.5.compactSp, lineHeight = 16.compactLineSp)
            }
        }
    }
}

/** Legal document page: switchable numbered section cards and paged reader. */
@Composable
fun LegalPage(
    title: String,
    body: String,
    onBack: () -> Unit,
    onClearLocalCrashHistory: () -> Boolean = { false }
) {
    val doc = remember(body) { parseLegalDocument(body) }
    var expanded by remember(title) { mutableStateOf(setOf<Int>()) }
    var readerIndex by remember(title) { mutableStateOf<Int?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var clearResult by remember { mutableStateOf<String?>(null) }
    val date = doc.lastUpdated ?: "Last updated on this device"
    val subtitle = if (body == PrivacyText)
        "What the app captures, stores and shares."
    else "The agreement that applies when you install this build and broadcast with it."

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

    val reader = readerIndex?.let { doc.sections.firstOrNull { section -> section.number == it } }
    if (reader != null) {
        LegalReaderSheet(
            title = title,
            section = reader,
            position = doc.sections.indexOf(reader) + 1,
            total = doc.sections.size,
            onDismiss = { readerIndex = null },
            onPrevious = { readerIndex = doc.sections.getOrNull(doc.sections.indexOf(reader) - 1)?.number },
            onNext = { readerIndex = doc.sections.getOrNull(doc.sections.indexOf(reader) + 1)?.number }
        )
        return
    }

    MgsSheet(
        onDismiss = onBack,
        eyebrow = "LEGAL · ${date.uppercase()}",
        title = title,
        subtitle = subtitle,
        versionBadge = "v${BuildConfig.VERSION_NAME}",
        pigment = ClayPigment.Lavender,
        doneLabel = "Done · or swipe down"
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.compactSpace)) {
            MgsInsetInfoRow("APP", "Mobile Gaming Streamer", Modifier.weight(1.15f), pigment = ClayPigment.Lavender)
            MgsInsetInfoRow("VERSION", BuildConfig.VERSION_NAME, Modifier.weight(.85f), pigment = ClayPigment.Sky)
            MgsInsetInfoRow("SECTIONS", doc.sections.size.toString(), Modifier.weight(.8f), pigment = ClayPigment.Mint)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(if (LocalMgsPalette.current.isDark) LocalMgsPalette.current.elevated else Color.White.copy(alpha = .94f))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Rounded.Lock, null, tint = LocalMgsPalette.current.primaryInk, modifier = Modifier.size(17.dp))
            Text(
                "Read on this device · last updated $date",
                color = LocalMgsPalette.current.muted,
                fontSize = 11.5.compactSp
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(26.dp))
                .clayMaterial(
                    LocalMgsPalette.current,
                    RoundedCornerShape(26.dp),
                    ClayPigment.Lavender.stops(LocalMgsPalette.current)[1],
                    rank = ClayRank.Control,
                    pigment = ClayPigment.Lavender
                )
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Toggle contents",
                    role = Role.Button
                ) {
                    expanded = if (expanded.size == doc.sections.size) emptySet()
                    else doc.sections.map { it.number }.toSet()
                }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .background(ClayPigment.Lavender.badgeFill(LocalMgsPalette.current)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Info, null,
                    tint = ClayPigment.Lavender.badgeInk(LocalMgsPalette.current),
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(Modifier.weight(1f)) {
                Text("Contents", color = LocalMgsPalette.current.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (expanded.size == doc.sections.size) "Collapse all ${doc.sections.size} sections"
                    else "All ${doc.sections.size} sections at a glance",
                    color = LocalMgsPalette.current.muted,
                    fontSize = 10.5.sp
                )
            }
            MgsOnPill(expanded.size == doc.sections.size)
            Icon(
                Icons.Rounded.ChevronRight, null,
                tint = LocalMgsPalette.current.muted,
                modifier = Modifier.size(18.dp)
            )
        }
        if (doc.preamble.isNotBlank()) {
            Text(
                doc.preamble,
                color = LocalMgsPalette.current.text,
                fontSize = 12.compactSp,
                lineHeight = 17.compactLineSp
            )
        }
        doc.sections.forEach { section ->
            MgsAccordionCard(
                number = section.number,
                title = section.title,
                body = section.body,
                expanded = section.number in expanded,
                onExpandChange = { open ->
                    expanded = if (open) expanded + section.number else expanded - section.number
                },
                onRead = { readerIndex = section.number },
                pigment = ClayPigment.forCard(section.number - 1),
                bulletLines = section.body.lines().any { it.trim().startsWith("•") }
            )
        }
        if (body == PrivacyText) {
            ClayButton(
                label = "CLEAR LOCAL CRASH HISTORY",
                onClick = { confirmClear = true },
                style = ClayButtonStyle.Raised,
                modifier = Modifier.fillMaxWidth()
            )
            clearResult?.let { Text(it, color = LocalMgsPalette.current.muted, fontSize = 12.compactSp) }
        }
        Text(
            "Last updated: $date · ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            color = LocalMgsPalette.current.muted,
            fontSize = 10.compactSp,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center
        )
    }
}

/** Paged section reader sheet: number badge, N / 10 pill, prev/Done/next. */
@Composable
private fun LegalReaderSheet(
    title: String,
    section: LegalSection,
    position: Int,
    total: Int,
    onDismiss: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    val pigment = ClayPigment.forCard(section.number - 1)
    MgsSheet(
        onDismiss = onDismiss,
        eyebrow = title.uppercase(),
        title = "${section.number}. ${section.title}",
        versionBadge = "$position / $total",
        doneLabel = "Done",
        pigment = pigment
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MgsCircleArrow(
                icon = Icons.Rounded.ChevronLeft,
                label = "Previous section",
                enabled = position > 1,
                pigment = pigment,
                onClick = onPrevious
            )
            Text(
                "$title · $position of $total",
                color = LocalMgsPalette.current.muted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center
            )
            MgsCircleArrow(
                icon = Icons.Rounded.ChevronRight,
                label = "Next section",
                enabled = position < total,
                pigment = pigment,
                onClick = onNext
            )
        }
        val lines = section.body.lineSequence()
            .map { it.trim().removePrefix("•").trim() }
            .filter { it.isNotBlank() }.toList()
        val bulleted = section.body.lines().any { it.trim().startsWith("•") }
        lines.forEach { line ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.Top
            ) {
                if (bulleted) {
                    Box(
                        Modifier.padding(top = 8.dp).size(5.dp).clip(CircleShape)
                            .background(pigment.dot(LocalMgsPalette.current))
                    )
                }
                Text(
                    line,
                    color = LocalMgsPalette.current.text,
                    fontSize = 13.sp,
                    lineHeight = 19.compactLineSp,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun MgsCircleArrow(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    pigment: ClayPigment,
    onClick: () -> Unit
) {
    val p = LocalMgsPalette.current
    Box(
        Modifier.size(44.dp)
            .clip(CircleShape)
            .background(if (p.isDark) p.elevated else Color.White.copy(alpha = if (enabled) .92f else .45f))
            .border(1.dp, p.clayEdge.copy(alpha = .5f), CircleShape)
            .clickable(enabled = enabled, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null, onClickLabel = label, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, label, tint = if (enabled) p.primaryInk else p.disabled, modifier = Modifier.size(20.dp))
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
