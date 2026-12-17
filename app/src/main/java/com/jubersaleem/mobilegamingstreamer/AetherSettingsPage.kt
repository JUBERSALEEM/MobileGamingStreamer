package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy
import com.jubersaleem.mobilegamingstreamer.destinations.CustomRtmpDestination
import com.jubersaleem.mobilegamingstreamer.destinations.NeuSettingsPresenter
import com.jubersaleem.mobilegamingstreamer.destinations.NeuSettingsPresenter.Dot
import com.jubersaleem.mobilegamingstreamer.destinations.NeuSettingsPresenter.Plate
import com.jubersaleem.mobilegamingstreamer.destinations.NeuSettingsPresenter.Toggle
import com.jubersaleem.mobilegamingstreamer.destinations.RtmpProviderIdentity
import com.jubersaleem.mobilegamingstreamer.destinations.RtmpProviderResolver

private val YT_RED = Color(0xFFFF0033)
private val TWITCH_PURPLE = Color(0xFF9146FF)
private val TIKTOK_CYAN = Color(0xFF25F4EE)
private val KICK_GREEN = Color(0xFF53FC18)
private val FB_BLUE = Color(0xFF1877F2)
private val IG_PINK = Color(0xFFF472B6)
private val CUSTOM_SKY = Color(0xFF0284C7)

/** Dot color for the studio-palette swatches (each palette's accent). */
private fun paletteDot(palette: StudioPalette): Color = when (palette) {
    StudioPalette.MATTE_BLACK -> Color(0xFF33353B)
    StudioPalette.DEFAULT -> Color(0xFFC7A8F5)
    StudioPalette.SLATE -> Color(0xFFBCEAF5)
    StudioPalette.PASTEL -> Color(0xFFCDC8FF)
    StudioPalette.EMERALD -> Color(0xFFBEECDD)
    StudioPalette.CORAL -> Color(0xFFFFD3C5)
    StudioPalette.OBSIDIAN -> Color(0xFFF5CAE4)
    StudioPalette.AMBER -> Color(0xFFFFD9A0)
    StudioPalette.IRIS -> Color(0xFFD9C2FF)
}

/** Platform accent + monogram derived from the endpoint host, not its editable label. */
private fun platformLook(identity: RtmpProviderIdentity): Pair<Color, String> = when (identity) {
    RtmpProviderIdentity.YOUTUBE -> YT_RED to identity.badge
    RtmpProviderIdentity.TWITCH -> TWITCH_PURPLE to identity.badge
    RtmpProviderIdentity.TIKTOK -> TIKTOK_CYAN to identity.badge
    RtmpProviderIdentity.KICK -> KICK_GREEN to identity.badge
    RtmpProviderIdentity.FACEBOOK -> FB_BLUE to identity.badge
    RtmpProviderIdentity.INSTAGRAM -> IG_PINK to identity.badge
    RtmpProviderIdentity.GENERIC_RTMP -> CUSTOM_SKY to identity.badge
}

private sealed interface AetherSheet {
    data object None : AetherSheet
    data object AddRtmp : AetherSheet
    data class EditRtmp(val record: CustomRtmpDestination) : AetherSheet
    data class YouTube(val dest: OutputLayoutDestination) : AetherSheet
}

/**
 * The AetherCast Streaming Settings page — the approved sky-neumorphic
 * redesign, implemented 1:1 from the design spec while wired to the
 * app's REAL state and actions: the destination rows are the live
 * GO LIVE selection, the toggles arm real outputs, stream keys go
 * into the Keystore vault through the existing handlers, YouTube
 * sign-in is the real Google OAuth flow (never an email/password
 * form), and the appearance swatches select the real studio palettes.
 */
@Composable
fun AetherSettingsPage(
    versionLabel: String,
    destinations: List<OutputLayoutDestination>,
    customRecords: List<CustomRtmpDestination>,
    customDestinationKeys: Map<String, Boolean>,
    studioPalette: StudioPalette,
    broadcastActive: Boolean,
    broadcastStarting: Boolean,
    onToggleDestination: (String, Boolean) -> Unit,
    onYouTubeSignIn: () -> Unit,
    onManageAccounts: () -> Unit,
    onAddCustomDestination: (String, String, String) -> Unit,
    onUpdateCustomDestination: (String, String, String, String?) -> Unit,
    onDeleteCustomDestination: (String) -> Unit,
    onStudioPaletteChange: (StudioPalette) -> Unit,
    onBroadcastManager: () -> Unit,
    onAppearance: () -> Unit,
    onAdvanced: () -> Unit,
    onDiagnostics: () -> Unit,
    onAbout: () -> Unit,
    onTerms: () -> Unit,
    onPrivacy: () -> Unit,
    showBrandHeader: Boolean = true
) {
    var section by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("Routing") }
    val eventPalette = LocalMgsPalette.current
    var sheet by remember { mutableStateOf<AetherSheet>(AetherSheet.None) }
    var toast by remember { mutableStateOf<Pair<String, Color>?>(null) }

    fun showToast(message: String, tone: Color) {
        toast = message to tone
    }

    Box(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(16.compactSpace)) {
            // Standalone previews may show identity; the app shell supplies the shared header.
            if (showBrandHeader) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.compactSpace),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val plateShape = RoundedCornerShape(26.compactCorner)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(plateShape)
                        .settingsMaterial(plateShape)
                        .background(SettingsThemeTokens.raisedBrush, plateShape)
                        .padding(horizontal = 14.compactSpace, vertical = 10.compactSpace),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.compactSpace)
                ) {
                    NeuBrandEmblem(tile = 44.dp)
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Mobile Gaming Streamer",
                                color = SettingsThemeTokens.ink,
                                fontSize = 14.compactSp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(Modifier.width(6.dp))
                            // The dot is the live session truth, not decoration.
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            broadcastActive -> SettingsThemeTokens.emeraldDot
                                            broadcastStarting -> SettingsThemeTokens.amber
                                            else -> SettingsThemeTokens.slateDot
                                        }
                                    )
                            )
                        }
                        Text(
                            "Your mobile studio • v$versionLabel",
                            color = SettingsThemeTokens.inkSecondary,
                            fontSize = 10.compactSp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
                val clusterShape = RoundedCornerShape(26.compactCorner)
                Row(
                    modifier = Modifier
                        .clip(clusterShape)
                        .settingsMaterial(clusterShape)
                        .background(SettingsThemeTokens.raisedBrush, clusterShape)
                        .padding(8.compactSpace),
                    horizontalArrangement = Arrangement.spacedBy(6.compactSpace),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NeuIconWellButton(icon = Icons.Rounded.Add, tint = SettingsThemeTokens.skyEyebrow) {
                        sheet = AetherSheet.AddRtmp
                    }
                    NeuIconWellButton(icon = Icons.Rounded.Tune, tint = SettingsThemeTokens.ink) {
                        onAppearance()
                    }
                }
            }

            }
            ClayOptionGroup("Settings section", listOf("Routing", "Studio", "App"), section, { section = it })
            // ---- Heading block ----
            Column(Modifier.padding(horizontal = 4.compactSpace)) {
                Text(
                    "SETTINGS",
                    color = SettingsThemeTokens.skyEyebrow,
                    fontSize = 11.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.7.sp
                )
                Text(
                    "Studio controls",
                    color = SettingsThemeTokens.ink,
                    fontSize = 26.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 30.compactLineSp
                )
                Text(
                    "Routing, studio tools and app preferences — without leaving Settings.",
                    color = SettingsThemeTokens.inkSecondary,
                    fontSize = 13.compactSp,
                    lineHeight = 18.compactLineSp
                )
            }

            if (section == "Routing") {
            // ---- Streaming destinations ----
            Column(verticalArrangement = Arrangement.spacedBy(14.compactSpace)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.compactSpace),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Streaming destinations",
                            color = SettingsThemeTokens.ink,
                            fontSize = 17.5.compactSp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            "Tap any pill plate to configure or toggle GO LIVE.",
                            color = SettingsThemeTokens.inkSecondary,
                            fontSize = 12.compactSp,
                            lineHeight = 16.compactLineSp
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    val count = destinations.count { it.enabled }
                    val pillShape = RoundedCornerShape(50)
                    Row(
                        modifier = Modifier
                            .clip(pillShape)
                            .settingsMaterial(pillShape, blur = 7.dp, distance = 2.dp)
                            .background(SettingsThemeTokens.raisedBrush, pillShape)
                            .padding(horizontal = 14.compactSpace, vertical = 6.compactSpace),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.compactSpace)
                    ) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (NeuSettingsPresenter.selectedCountIsHot(count)) {
                                        SettingsThemeTokens.rose
                                    } else {
                                        SettingsThemeTokens.slateDot
                                    }
                                )
                        )
                        Text(
                            NeuSettingsPresenter.selectedCountText(count),
                            color = if (NeuSettingsPresenter.selectedCountIsHot(count)) {
                                SettingsThemeTokens.rose
                            } else {
                                SettingsThemeTokens.inkMuted
                            },
                            fontSize = 11.compactSp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.sp
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(14.compactSpace)) {
                    destinations.forEach { dest ->
                        val isYouTube = dest.id == CustomDestinationPolicy.YOUTUBE_ID
                        val record = customRecords.firstOrNull { it.id == dest.id }
                        val (badgeTint, badge) = platformLook(
                            RtmpProviderResolver.forDestination(dest.id, record?.serverUrl)
                        )
                        val meta = NeuSettingsPresenter.present(
                            isYouTube = isYouTube,
                            linked = dest.selectable,
                            selected = dest.enabled,
                            urlValid = record?.let {
                                com.jubersaleem.mobilegamingstreamer.StreamUrlValidator
                                    .isValidRtmpServerUrl(it.serverUrl)
                            } ?: (dest.detail != "Invalid server URL"),
                            hasKey = customDestinationKeys[dest.id] == true
                        )
                        AetherDestCard(
                            dest = dest,
                            meta = meta,
                            badge = badge,
                            badgeTint = badgeTint,
                            onCardClick = {
                                when {
                                    isYouTube -> sheet = AetherSheet.YouTube(dest)
                                    record != null -> sheet = AetherSheet.EditRtmp(record)
                                }
                            },
                            onToggle = {
                                when {
                                    isYouTube && !dest.selectable -> {
                                        showToast("Sign in to YouTube first", eventPalette.warning)
                                        sheet = AetherSheet.YouTube(dest)
                                    }
                                    !isYouTube && !meta.toggleDirect -> {
                                        showToast("Add server URL & stream key first", eventPalette.warning)
                                        record?.let { sheet = AetherSheet.EditRtmp(it) }
                                    }
                                    else -> {
                                        onToggleDestination(dest.id, !dest.enabled)
                                        showToast(
                                            if (!dest.enabled) "${dest.name} enabled for GO LIVE"
                                            else "${dest.name} turned OFF",
                                            if (!dest.enabled) eventPalette.success else eventPalette.muted
                                        )
                                    }
                                }
                            }
                        )
                    }
                }

                // Add Destination pill + the encryption truth.
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.compactSpace),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val addShape = RoundedCornerShape(50)
                    val addInteractions = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .clip(addShape)
                            .settingsMaterial(addShape, blur = 9.dp, distance = 3.dp)
                            .background(SettingsThemeTokens.raisedBrush, addShape)
                            .neuScaleOnPress(addInteractions)
                            .clickable(
                                interactionSource = addInteractions, indication = null
                            ) { sheet = AetherSheet.AddRtmp }
                            .padding(horizontal = 16.compactSpace, vertical = 12.compactSpace),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.compactSpace)
                    ) {
                        Box(
                            Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(SettingsThemeTokens.sky.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Add,
                                contentDescription = null,
                                tint = SettingsThemeTokens.skyEyebrow,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            "Add Destination",
                            color = SettingsThemeTokens.ink,
                            fontSize = 12.5.compactSp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        "Keys stay encrypted locally on this device",
                        color = SettingsThemeTokens.inkFaint,
                        fontSize = 11.compactSp,
                        lineHeight = 14.compactLineSp,
                        modifier = Modifier.width(165.dp)
                    )
                }

                Text(
                    "Selections apply to your next GO LIVE. Custom RTMP streams start directly without YouTube sign-in or quota limits.",
                    color = SettingsThemeTokens.inkSecondary,
                    fontSize = 12.compactSp,
                    lineHeight = 17.compactLineSp,
                    modifier = Modifier.padding(horizontal = 4.compactSpace)
                )
                Text(
                    "Connecting or enabling a platform here only makes it available. Choose which platforms each stream uses on the stream page.",
                    color = SettingsThemeTokens.inkFaint,
                    fontSize = 11.5.compactSp,
                    lineHeight = 16.compactLineSp,
                    modifier = Modifier.padding(horizontal = 4.compactSpace)
                )
            }

            // ---- Accounts (moved into Settings; real link state) ----
            val youtubeRow = destinations.firstOrNull { it.id == CustomDestinationPolicy.YOUTUBE_ID }
            val youtubeLinked = youtubeRow?.selectable ?: false
            Column(verticalArrangement = Arrangement.spacedBy(12.compactSpace)) {
                NeuSectionEyebrow("ACCOUNTS")
                NeuRowCard(
                    icon = Icons.Rounded.Person,
                    iconTint = YT_RED,
                    title = "YouTube account",
                    subtitle = if (youtubeLinked) {
                        youtubeRow?.detail ?: "Connected"
                    } else {
                        "Not linked — tap to sign in with Google"
                    },
                    onClick = { if (youtubeLinked) onManageAccounts() else onYouTubeSignIn() }
                )
                NeuRowCard(
                    icon = Icons.Rounded.Group,
                    iconTint = SettingsThemeTokens.skyEyebrow,
                    title = "Manage accounts",
                    subtitle = "Grants, linked providers and privacy controls.",
                    onClick = onManageAccounts
                )
            }

            }
            if (section == "Studio") {
            // ---- Appearance / studio card ----
            val cardShape = RoundedCornerShape(28.compactCorner)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .settingsMaterial(cardShape)
                    .background(SettingsThemeTokens.raisedBrush, cardShape)
                    .padding(16.compactSpace),
                verticalArrangement = Arrangement.spacedBy(12.compactSpace)
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "APPEARANCE",
                            color = SettingsThemeTokens.skyEyebrow,
                            fontSize = 10.5.compactSp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.7.sp
                        )
                        Text(
                            "Theme studio",
                            color = SettingsThemeTokens.ink,
                            fontSize = 19.compactSp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    val badgeShape = RoundedCornerShape(50)
                    Row(
                        modifier = Modifier
                            .clip(badgeShape)
                            .neuInset(badgeShape, blur = 6.dp, distance = 2.dp)
                            .padding(horizontal = 14.compactSpace, vertical = 6.compactSpace),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.compactSpace)
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(SettingsThemeTokens.emerald))
                        Text(
                            "${studioPalette.label.uppercase()} ACTIVE",
                            color = SettingsThemeTokens.emeraldBadge,
                            fontSize = 10.5.compactSp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.sp
                        )
                    }
                }
                Text(
                    "Every screen, menu and dialog is sculpted from the same surfaces: raised plates lit from top-left, carved inset wells and tactile pill states.",
                    color = SettingsThemeTokens.inkSecondary,
                    fontSize = 12.5.compactSp,
                    lineHeight = 17.compactLineSp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.compactSpace)
                ) {
                    StudioPalette.values().forEach { palette ->
                        Box(Modifier.weight(1f)) {
                            NeuSwatchPill(
                                selected = palette == studioPalette,
                                dotColor = paletteDot(palette),
                                contentDescription = palette.label
                            ) {
                                onStudioPaletteChange(palette)
                            }
                        }
                    }
                }
                Text(
                    "Swatches switch the studio palette for every themed screen. No account, no cloud theme and no extra downloads.",
                    color = SettingsThemeTokens.inkFaint,
                    fontSize = 11.5.compactSp,
                    lineHeight = 15.compactLineSp
                )
            }

            // ---- APP SETTINGS ----
            Column(verticalArrangement = Arrangement.spacedBy(12.compactSpace)) {
                NeuSectionEyebrow("APP SETTINGS")
                NeuRowCard(
                    icon = Icons.Rounded.WbSunny,
                    iconTint = SettingsThemeTokens.skyEyebrow,
                    title = "Appearance",
                    subtitle = "Palettes, surface style, wallpapers and frost.",
                    onClick = onAppearance
                )
                NeuRowCard(
                    icon = Icons.Rounded.Cast,
                    iconTint = SettingsThemeTokens.emeraldBadge,
                    title = "Broadcast Manager",
                    subtitle = "Stream presets, metadata and destination profiles.",
                    onClick = onBroadcastManager
                )
                NeuRowCard(
                    icon = Icons.Rounded.Tune,
                    iconTint = Color(0xFF4F46E5),
                    title = "Advanced Settings",
                    subtitle = "Bitrate governor, keyframes and encoder options.",
                    onClick = onAdvanced
                )
                NeuRowCard(
                    icon = Icons.Rounded.MonitorHeart,
                    iconTint = SettingsThemeTokens.emeraldBadge,
                    title = "Stream Diagnostics",
                    subtitle = "Measured session telemetry. No secrets shown.",
                    onClick = onDiagnostics
                )
            }

            }
            if (section == "App") {
            // ---- LEGAL & PRIVACY ----
            Column(verticalArrangement = Arrangement.spacedBy(12.compactSpace)) {
                NeuSectionEyebrow("LEGAL & PRIVACY")
                NeuRowCard(
                    icon = Icons.Rounded.Info,
                    iconTint = SettingsThemeTokens.skyEyebrow,
                    title = "About Mobile Gaming Streamer",
                    subtitle = "The relay engine, build info and studio architecture.",
                    onClick = onAbout
                )
                NeuRowCard(
                    icon = Icons.Rounded.Lock,
                    iconTint = SettingsThemeTokens.rose,
                    title = "Privacy Policy",
                    subtitle = "What the app captures, stores and shares.",
                    onClick = onPrivacy
                )
                NeuRowCard(
                    icon = Icons.Rounded.VerifiedUser,
                    iconTint = SettingsThemeTokens.amber,
                    title = "Terms & Conditions",
                    subtitle = "The rules that apply when you broadcast.",
                    onClick = onTerms
                )
            }

            }
            Text(
                "Preferences are saved on this device. No account is required.",
                color = SettingsThemeTokens.inkFaint,
                fontSize = 11.5.compactSp,
                modifier = Modifier.fillMaxWidth().padding(top = 4.compactSpace, bottom = 8.compactSpace),
                textAlign = TextAlign.Center
            )
        }

        // Toast (top-center over the page content).
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            NeuToastHost(
                message = toast?.first,
                tone = toast?.second ?: SettingsThemeTokens.emeraldDot,
                onShown = { toast = null }
            )
        }
    }

    // ---- Sheets ----
    when (val open = sheet) {
        is AetherSheet.AddRtmp -> NeuBottomSheet(
            visible = true,
            onDismiss = { sheet = AetherSheet.None }
        ) {
            AddRtmpSheetContent(
                onAdd = { name, url, key ->
                    onAddCustomDestination(name, url, key)
                    sheet = AetherSheet.None
                    showToast("Destination submitted — check Stream status and selection", eventPalette.primaryInk)
                }
            )
        }
        is AetherSheet.EditRtmp -> NeuBottomSheet(
            visible = true,
            onDismiss = { sheet = AetherSheet.None }
        ) {
            EditRtmpSheetContent(
                record = open.record,
                hasKey = customDestinationKeys[open.record.id] == true,
                enabled = destinations.firstOrNull { it.id == open.record.id }?.enabled ?: false,
                onToggle = {
                    onToggleDestination(open.record.id, !(destinations.firstOrNull { it.id == open.record.id }?.enabled ?: false))
                },
                onSave = { id, name, url, key ->
                    onUpdateCustomDestination(id, name, url, key)
                    sheet = AetherSheet.None
                    showToast("$name saved", eventPalette.success)
                },
                onRemove = { id, name ->
                    onDeleteCustomDestination(id)
                    sheet = AetherSheet.None
                    showToast("$name removed", eventPalette.muted)
                }
            )
        }
        is AetherSheet.YouTube -> NeuBottomSheet(
            visible = true,
            onDismiss = { sheet = AetherSheet.None }
        ) {
            YouTubeSheetContent(
                dest = open.dest,
                onToggle = {
                    onToggleDestination(open.dest.id, !open.dest.enabled)
                    showToast(
                        if (!open.dest.enabled) "YouTube enabled for GO LIVE" else "YouTube turned OFF",
                        if (!open.dest.enabled) eventPalette.success else eventPalette.muted
                    )
                },
                onSignIn = {
                    sheet = AetherSheet.None
                    onYouTubeSignIn()
                }
            )
        }
        AetherSheet.None -> Unit
    }
}

/** Compact inset-well icon button for the top action cluster. */
@Composable
private fun NeuIconWellButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    contentDescription: String? = null,
    onClick: () -> Unit
) {
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(16.compactCorner))
            .neuInset(RoundedCornerShape(16.compactCorner))
            .neuScaleOnPress(interactions)
            .clickable(interactionSource = interactions, indication = null) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun Dot.color(): Color = when (this) {
    Dot.EMERALD -> SettingsThemeTokens.emeraldDot
    Dot.AMBER -> SettingsThemeTokens.amber
    Dot.SLATE -> SettingsThemeTokens.slateDot
    Dot.ROSE -> SettingsThemeTokens.rose
    Dot.SKY -> SettingsThemeTokens.sky
}

/** One destination card (the mockup's pill plate, real state). */
@Composable
private fun AetherDestCard(
    dest: OutputLayoutDestination,
    meta: NeuSettingsPresenter.Meta,
    badge: String,
    badgeTint: Color,
    onCardClick: () -> Unit,
    onToggle: () -> Unit
) {
    val shape = RoundedCornerShape(50)
    val interactions = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .then(
                if (meta.plate == Plate.DISABLED) {
                    Modifier.neuInset(shape)
                } else {
                    Modifier.settingsMaterial(shape).background(SettingsThemeTokens.raisedBrush, shape)
                }
            )
            .neuScaleOnPress(interactions, 0.97f)
            .clickable(interactionSource = interactions, indication = null) { onCardClick() }
            .padding(start = 10.compactSpace, end = 14.compactSpace, top = 10.compactSpace, bottom = 10.compactSpace),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.compactSpace)
        ) {
            NeuPlatformMark(badge, badgeTint)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        dest.name,
                        color = SettingsThemeTokens.ink,
                        fontSize = 14.5.compactSp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(meta.dot.color())
                    )
                }
                Text(
                    meta.subtitle,
                    color = SettingsThemeTokens.inkSecondary,
                    fontSize = 11.5.compactSp,
                    maxLines = 1
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            NeuStateLabel(
                meta.stateText,
                when (meta.dot) {
                    Dot.EMERALD -> SettingsThemeTokens.emeraldBadge
                    Dot.AMBER -> SettingsThemeTokens.amberText
                    Dot.SLATE -> SettingsThemeTokens.inkMuted
                    Dot.ROSE -> SettingsThemeTokens.rose
                    Dot.SKY -> SettingsThemeTokens.skyEyebrow
                }
            )
            Spacer(Modifier.width(8.dp))
            NeuPillToggle(
                checked = meta.toggle == Toggle.ON,
                enabled = meta.toggle != Toggle.LOCKED,
                onCheckedChange = onToggle,
                contentDescription = "Toggle ${dest.name}"
            )
        }
    }
}

/** Platform quick-preset chip row inside the Add sheet. */
@Composable
private fun PresetChips(onPick: (NeuSettingsPresenter.RtmpPreset) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.compactSpace)
    ) {
        NeuSettingsPresenter.PRESETS.forEach { preset ->
            val shape = RoundedCornerShape(50)
            val interactions = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .clip(shape)
                    .then(
                        if (preset.available) {
                            Modifier.settingsMaterial(shape, blur = 6.dp, distance = 2.dp)
                                .background(SettingsThemeTokens.raisedBrush, shape)
                        } else {
                            Modifier.neuInset(shape)
                        }
                    )
                    .neuScaleOnPress(interactions, 0.95f)
                    .clickable(interactionSource = interactions, indication = null) {
                        if (preset.available) onPick(preset)
                    }
                    .padding(horizontal = 12.compactSpace, vertical = 8.compactSpace),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.compactSpace)
            ) {
                val (tint, _) = platformLook(
                    RtmpProviderResolver.forPreset(preset.id, preset.serverUrl)
                )
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (preset.available) tint else SettingsThemeTokens.soonDot)
                )
                Text(
                    preset.label,
                    color = if (preset.available) SettingsThemeTokens.ink else SettingsThemeTokens.inkMuted,
                    fontSize = 11.5.compactSp,
                    fontWeight = FontWeight.Bold
                )
                if (!preset.available) {
                    NeuStateLabel("SOON", SettingsThemeTokens.inkMuted)
                }
            }
        }
    }
}

/** Shared stream-key field with the raised show/hide well. */
@Composable
private fun KeyField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String
) {
    var showKey by remember { mutableStateOf(false) }
    NeuPillInput(
        value = value,
        onValueChange = onValueChange,
        hint = hint,
        password = !showKey,
        trailing = {
            val t = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .settingsMaterial(CircleShape, blur = 4.dp, distance = 1.dp)
                    .background(SettingsThemeTokens.raisedBrush, CircleShape)
                    .clickable(interactionSource = t, indication = null) { showKey = !showKey },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Lock,
                    contentDescription = if (showKey) "Hide stream key" else "Show stream key",
                    tint = SettingsThemeTokens.inkMuted,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    )
}

@Composable
private fun SheetLabel(text: String) {
    Text(
        text,
        color = SettingsThemeTokens.inkSecondary,
        fontSize = 11.compactSp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 1.sp
    )
}

@Composable
private fun AddRtmpSheetContent(onAdd: (String, String, String) -> Unit) {
    val defaultPreset = NeuSettingsPresenter.PRESETS.first()
    var name by remember { mutableStateOf(defaultPreset.label) }
    var url by remember { mutableStateOf(defaultPreset.serverUrl) }
    var guidance by remember { mutableStateOf(defaultPreset.guidance) }
    var key by remember { mutableStateOf("") }
    val incidentPalette = LocalMgsPalette.current
    var banner by remember { mutableStateOf<Pair<String, Color>?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.compactSpace)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.compactSpace)
        ) {
            NeuPlatformMark("+", SettingsThemeTokens.skyEyebrow)
            Column {
                Text(
                    "Add RTMP Destination",
                    color = SettingsThemeTokens.ink,
                    fontSize = 18.compactSp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    "Connect any custom or platform RTMP endpoint",
                    color = SettingsThemeTokens.inkSecondary,
                    fontSize = 12.compactSp
                )
            }
        }

        PresetChips(onPick = { preset ->
            name = preset.label; url = preset.serverUrl; key = ""; guidance = preset.guidance
        })
        Text(guidance, color = SettingsThemeTokens.inkSecondary, fontSize = 12.compactSp)

        Column(verticalArrangement = Arrangement.spacedBy(6.compactSpace)) {
            SheetLabel("DESTINATION LABEL")
            NeuPillInput(value = name, onValueChange = { name = it }, hint = "e.g., Kick, Trovo, Backup RTMP")
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.compactSpace)) {
            SheetLabel("RTMP SERVER URL")
            NeuPillInput(value = url, onValueChange = { url = it }, hint = "Server URL supplied by your platform")
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.compactSpace)) {
            SheetLabel("STREAM KEY")
            KeyField(value = key, onValueChange = { key = it }, hint = "Enter stream key (required)")
        }

        banner?.let { (message, tone) ->
            Text(message, color = tone, fontSize = 12.compactSp, fontWeight = FontWeight.SemiBold)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.compactSpace), modifier = Modifier.fillMaxWidth()) {
            NeuRaisedButton(
                label = "Check URL Format",
                modifier = Modifier.weight(1f),
                onClick = {
                    val valid = com.jubersaleem.mobilegamingstreamer.StreamUrlValidator
                        .isValidRtmpServerUrl(url)
                    banner = NeuSettingsPresenter.testPortMessage(url, valid) to
                        if (valid) incidentPalette.primary else incidentPalette.danger
                }
            )
            NeuAccentButton(
                label = "Add & Enable",
                brush = SettingsThemeTokens.saveBrush,
                modifier = Modifier.weight(1f),
                onClick = {
                    val error = NeuSettingsPresenter.addError(name, url, key)
                    if (error == null) onAdd(name.trim(), url.trim(), key.trim()) else banner = error to incidentPalette.danger
                }
            )
        }
    }
}

@Composable
private fun EditRtmpSheetContent(
    record: CustomRtmpDestination,
    hasKey: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onSave: (String, String, String, String?) -> Unit,
    onRemove: (String, String) -> Unit
) {
    var name by remember { mutableStateOf(record.displayName()) }
    var url by remember { mutableStateOf(record.serverUrl) }
    var key by remember { mutableStateOf("") }
    val incidentPalette = LocalMgsPalette.current
    var banner by remember { mutableStateOf<Pair<String, Color>?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.compactSpace)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.compactSpace)
            ) {
                val (tint, badge) = platformLook(
                    RtmpProviderResolver.forDestination(record.id, record.serverUrl)
                )
                NeuPlatformMark(badge, tint)
                Column {
                    Text(
                        record.displayName(),
                        color = SettingsThemeTokens.ink,
                        fontSize = 18.compactSp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                    Text("RTMP Server & Stream Key", color = SettingsThemeTokens.inkSecondary, fontSize = 12.compactSp)
                }
            }
            NeuPillToggle(
                checked = enabled,
                enabled = record.let {
                    com.jubersaleem.mobilegamingstreamer.StreamUrlValidator
                        .isValidRtmpServerUrl(it.serverUrl)
                } && hasKey,
                large = true,
                onCheckedChange = onToggle
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.compactSpace)) {
            SheetLabel("DESTINATION NAME")
            NeuPillInput(value = name, onValueChange = { name = it }, hint = "e.g., Twitch, Kick, Custom RTMP")
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.compactSpace)) {
            SheetLabel("RTMP SERVER URL")
            NeuPillInput(value = url, onValueChange = { url = it }, hint = "rtmp://a.rtmp.youtube.com/live2")
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.compactSpace)) {
            SheetLabel("STREAM KEY")
            KeyField(value = key, onValueChange = { key = it }, hint = if (hasKey) "Saved • leave blank to keep it" else "Paste stream key")
        }

        banner?.let { (message, tone) ->
            Text(message, color = tone, fontSize = 12.compactSp, fontWeight = FontWeight.SemiBold)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.compactSpace), modifier = Modifier.fillMaxWidth()) {
            NeuRaisedButton(
                label = "Test Connection",
                modifier = Modifier.weight(1f),
                onClick = {
                    val valid = com.jubersaleem.mobilegamingstreamer.StreamUrlValidator
                        .isValidRtmpServerUrl(url)
                    banner = NeuSettingsPresenter.testPortMessage(url, valid) to
                        if (valid) incidentPalette.primary else incidentPalette.danger
                }
            )
            NeuAccentButton(
                label = "Save Changes",
                brush = SettingsThemeTokens.saveBrush,
                modifier = Modifier.weight(1f),
                onClick = {
                    val error = NeuSettingsPresenter.saveError(name, url)
                    if (error == null) {
                        // Blank key = keep the saved one (null passes through).
                        onSave(record.id, name.trim(), url.trim(), key.trim().ifEmpty { null })
                    } else {
                        banner = error to incidentPalette.danger
                    }
                }
            )
        }

        val removeInteractions = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .neuInset(RoundedCornerShape(50))
                .neuScaleOnPress(removeInteractions)
                .clickable(interactionSource = removeInteractions, indication = null) {
                    onRemove(record.id, record.displayName())
                }
                .padding(vertical = 10.compactSpace),
            contentAlignment = Alignment.Center
        ) {
            Text("Remove Destination", color = SettingsThemeTokens.rose, fontSize = 12.compactSp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun YouTubeSheetContent(
    dest: OutputLayoutDestination,
    onToggle: () -> Unit,
    onSignIn: () -> Unit
) {
    val linked = dest.selectable
    Column(verticalArrangement = Arrangement.spacedBy(12.compactSpace)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.compactSpace)
            ) {
                NeuPlatformMark("YT", YT_RED)
                Column {
                    Text(
                        "YouTube Live",
                        color = SettingsThemeTokens.ink,
                        fontSize = 18.compactSp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        if (linked) dest.detail else "Creator account sign-in",
                        color = SettingsThemeTokens.inkSecondary,
                        fontSize = 12.compactSp
                    )
                }
            }
            if (linked) {
                NeuPillToggle(checked = dest.enabled, large = true, onCheckedChange = onToggle)
            }
        }

        val wellShape = RoundedCornerShape(16.compactCorner)
        if (linked) {
            Column(
                modifier = Modifier.neuInset(wellShape).padding(16.compactSpace),
                verticalArrangement = Arrangement.spacedBy(8.compactSpace)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Channel", color = SettingsThemeTokens.inkSecondary, fontSize = 12.compactSp, fontWeight = FontWeight.Medium)
                    Text(dest.detail, color = SettingsThemeTokens.ink, fontSize = 12.compactSp, fontWeight = FontWeight.ExtraBold)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("GO LIVE Routing", color = SettingsThemeTokens.inkSecondary, fontSize = 12.compactSp, fontWeight = FontWeight.Medium)
                    Text(
                        if (dest.enabled) "Enabled" else "Paused",
                        color = if (dest.enabled) SettingsThemeTokens.emeraldBadge else SettingsThemeTokens.inkSecondary,
                        fontSize = 12.compactSp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
            NeuRaisedButton(
                label = "Manage in Accounts",
                modifier = Modifier.fillMaxWidth(),
                onClick = onSignIn
            )
        } else {
            Column(
                modifier = Modifier.neuInset(wellShape).padding(16.compactSpace),
                verticalArrangement = Arrangement.spacedBy(6.compactSpace)
            ) {
                Text(
                    "Sign-in is Google OAuth",
                    color = SettingsThemeTokens.ink,
                    fontSize = 12.5.compactSp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    "The app never collects your Google email or password. Continue to the secure Google account chooser to link your YouTube channel.",
                    color = SettingsThemeTokens.inkSecondary,
                    fontSize = 12.compactSp,
                    lineHeight = 16.compactLineSp
                )
            }
            NeuAccentButton(
                label = "Sign In to YouTube",
                brush = SettingsThemeTokens.signInBrush,
                modifier = Modifier.fillMaxWidth(),
                onClick = onSignIn
            )
        }
    }
}
