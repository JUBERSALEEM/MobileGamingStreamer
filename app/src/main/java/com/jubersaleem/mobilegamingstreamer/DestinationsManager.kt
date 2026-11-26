package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ManualRtmpStatus
import com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy
import com.jubersaleem.mobilegamingstreamer.destinations.CustomRtmpDestination
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI

/**
 * The full interactive destination manager for the Settings page
 * (device ask: "Streaming Destination … behaves like an unclickable
 * reference rather than a complete destination-management interface").
 *
 * Everything here is REAL state and REAL persistence: the list reads
 * the same [CustomRtmpDestination] records and vault-backed key map the
 * Live page reads, and every edit goes through the same shell actions
 * the destination sheets use, so Settings and Live cannot disagree.
 * Credentials are never logged: the key field is masked with an
 * explicit reveal toggle and the reachability test sends nothing but a
 * TCP handshake to the server host.
 */
enum class RtmpTestState { IDLE, TESTING, REACHABLE, UNREACHABLE }

@Composable
fun DestinationsManagerCard(
    destinations: List<CustomRtmpDestination>,
    selectedIds: Set<String>,
    youtubeSelected: Boolean,
    keys: Map<String, Boolean>,
    maxDestinations: Int,
    onAdd: (name: String, server: String, key: String) -> Unit,
    onUpdate: (id: String, name: String, server: String, key: String?) -> Unit,
    onDelete: (id: String) -> Unit,
    onToggleSelected: (id: String, selected: Boolean) -> Unit,
    onToggleYoutubeSelected: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalMgsPalette.current
    var editingId by remember { mutableStateOf<String?>(null) } // null = list, "" = new
    var deleteConfirmId by remember { mutableStateOf<String?>(null) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Streaming destinations",
                    color = p.text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = "Add, edit, delete, select and verify every place " +
                        "this stream can go. Saved keys stay encrypted on this device.",
                    color = p.muted,
                    fontSize = 11.sp
                )
            }
            ClayStatusPill(
                label = "${selectedIds.count() + if (youtubeSelected) 1 else 0} SELECTED",
                tone = ClayTone.Accent
            )
        }

        // YouTube row: the Direct destination, managed from the Accounts
        // hub (its OAuth flow lives there); here it is selectable.
        DestinationRow(
            name = "YouTube (Direct)",
            detail = if (youtubeSelected) "Selected for GO LIVE" else "Not selected",
            stateLabel = if (youtubeSelected) "ON" else "OFF",
            stateTone = if (youtubeSelected) ClayTone.Active else ClayTone.Idle,
            onEdit = null,
            onDelete = null,
            selected = youtubeSelected,
            onSelectionToggle = { onToggleYoutubeSelected(!youtubeSelected) }
        )

        for (destination in destinations) {
            val selected = destination.id in selectedIds
            val status = CustomDestinationPolicy.statusOf(destination, keys[destination.id] == true)
            val (stateLabel, stateTone) = when (status) {
                ManualRtmpStatus.CONFIGURED ->
                    (if (selected) "READY" else "CONFIGURED") to ClayTone.Active
                ManualRtmpStatus.MISSING_KEY -> "KEY MISSING" to ClayTone.Warning
                ManualRtmpStatus.MISSING_SERVER -> "NO SERVER" to ClayTone.Warning
                ManualRtmpStatus.INVALID_SERVER -> "BAD URL" to ClayTone.Alert
            }
            DestinationRow(
                name = destination.displayName(),
                detail = destination.serverUrl.ifBlank { "—" },
                stateLabel = stateLabel,
                stateTone = stateTone,
                onEdit = { editingId = destination.id },
                onDelete = { deleteConfirmId = destination.id },
                selected = selected,
                onSelectionToggle = { on -> onToggleSelected(destination.id, on) }
            )
            // Reachability probe: a TCP handshake to the server, with the
            // result stated in plain words under the row.
            // Reachability test (per configured destination row).
            ReachabilityTester(serverUrl = destination.serverUrl)
        }

        if (destinations.size >= maxDestinations) {
            Text(
                text = "Destination limit reached ($maxDestinations). Delete one to add another.",
                color = p.warningDeep,
                fontSize = 11.sp
            )
        } else {
            ClayButton(
                label = "ADD DESTINATION",
                onClick = { editingId = "" },
                icon = Icons.Rounded.Add,
                style = ClayButtonStyle.Raised
            )
        }

        Text(
            text = "Selections apply to your next GO LIVE. A Custom-RTMP-only " +
                "stream never needs YouTube — it starts without any YouTube " +
                "sign-in or quota.",
            color = p.muted,
            fontSize = 10.sp
        )
    }

    // The editor: full configuration for a new or existing destination.
    val editing = when (editingId) {
        null -> null
        "" -> CustomRtmpDestination(id = "", name = "", serverUrl = "")
        else -> destinations.firstOrNull { it.id == editingId }
    }
    if (editing != null) {
        DestinationEditorDialog(
            initial = editing,
            isNew = editingId == "",
            hasSavedKey = keys[editing.id] == true,
            onDismiss = { editingId = null },
            onSave = { id, name, server, key ->
                if (id.isBlank()) onAdd(name, server, key ?: "")
                else onUpdate(id, name, server, key)
                editingId = null
            }
        )
    }

    // Delete with confirmation (never a single-tap destroy).
    val deleting = destinations.firstOrNull { it.id == deleteConfirmId }
    if (deleting != null) {
        ConfirmDialog(
            title = "Delete “${deleting.displayName()}”?",
            body = "The saved stream key is erased from this device. This cannot be undone.",
            confirmLabel = "DELETE",
            onConfirm = {
                onDelete(deleting.id)
                deleteConfirmId = null
            },
            onDismiss = { deleteConfirmId = null }
        )
    }
}

@Composable
private fun DestinationRow(
    name: String,
    detail: String,
    stateLabel: String,
    stateTone: ClayTone,
    selected: Boolean,
    onSelectionToggle: (Boolean) -> Unit,
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?
) {
    val p = LocalMgsPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) p.primarySoft else p.inset)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    color = p.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = detail,
                    color = p.muted,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
            ClayStatusPill(label = stateLabel, tone = stateTone)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = if (selected) "Tap to deselect" else "Tap to select for GO LIVE",
                color = p.muted,
                fontSize = 10.sp,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelectionToggle(!selected) }
                    .padding(vertical = 6.dp)
            )
            if (onEdit != null) {
                Text(
                    text = "EDIT",
                    color = p.primaryInk,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onEdit)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
            if (onDelete != null) {
                Text(
                    text = "DELETE",
                    color = p.dangerDeep,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onDelete)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
        }
    }
}

/** Bounded TCP reachability probe: a handshake only — no key, no publish. */
@Composable
private fun ReachabilityTester(serverUrl: String) {
    val p = LocalMgsPalette.current
    var state by remember(serverUrl) { mutableStateOf(RtmpTestState.IDLE) }
    var detail by remember(serverUrl) { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = when (state) {
                RtmpTestState.IDLE -> "TEST CONNECTION"
                RtmpTestState.TESTING -> "TESTING…"
                RtmpTestState.REACHABLE -> "REACHABLE ✓"
                RtmpTestState.UNREACHABLE -> detail.ifBlank { "UNREACHABLE" }
            },
            color = when (state) {
                RtmpTestState.REACHABLE -> p.successDeep
                RtmpTestState.UNREACHABLE -> p.dangerDeep
                else -> p.primaryInk
            },
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .then(
                    if (state == RtmpTestState.TESTING) Modifier
                    else Modifier.clickable {
                        state = RtmpTestState.TESTING
                        detail = ""
                        val parsed = runCatching {
                            val uri = URI(serverUrl.trim())
                            Triple(
                                uri.host ?: "",
                                if (uri.port != -1) uri.port else if (serverUrl.trim().startsWith("rtmps")) 443 else 1935,
                                serverUrl.trim().startsWith("rtmps")
                            )
                        }.getOrNull()
                        if (parsed == null || parsed.first.isBlank()) {
                            state = RtmpTestState.UNREACHABLE
                            detail = "INVALID URL"
                        } else {
                            val (host, port, tls) = parsed
                            Thread {
                                val result = try {
                                    Socket().use { socket ->
                                        socket.connect(InetSocketAddress(host, port), 4_000)
                                        true
                                    }
                                } catch (_: Exception) {
                                    false
                                }
                                state = if (result) RtmpTestState.REACHABLE else RtmpTestState.UNREACHABLE
                                if (!result) {
                                    detail = "NO RESPONSE $host:$port" + if (tls) " (TLS)" else ""
                                }
                            }.start()
                        }
                    }
                )
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
        Text(
            text = "checks the server answers on its RTMP port — your key is never sent",
            color = p.disabled,
            fontSize = 9.sp
        )
    }
}

@Composable
private fun DestinationEditorDialog(
    initial: CustomRtmpDestination,
    isNew: Boolean,
    hasSavedKey: Boolean,
    onDismiss: () -> Unit,
    onSave: (id: String, name: String, server: String, key: String?) -> Unit
) {
    val p = LocalMgsPalette.current
    var name by remember { mutableStateOf(if (isNew) "" else initial.name) }
    var server by remember { mutableStateOf(initial.serverUrl) }
    var key by remember { mutableStateOf("") }
    var keyVisible by remember { mutableStateOf(false) }
    val serverOk = StreamUrlValidator.isValidRtmpServerUrl(server.trim())
    val nameOk = name.trim().isNotBlank()
    // A new destination always needs a key; editing needs one only when
    // the destination has no saved key yet (blank = keep the saved one).
    val keyNeeded = isNew || !hasSavedKey
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surface,
        title = {
            Text(
                text = if (isNew) "New destination" else "Edit destination",
                color = p.text,
                fontWeight = FontWeight.Black
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ClayTextField(value = name, onValueChange = { name = it }, label = "Name")
                ClayTextField(
                    value = server,
                    onValueChange = { server = it },
                    label = "RTMP / RTMPS server URL",
                    mono = true
                )
                if (!serverOk && server.isNotBlank()) {
                    Text(
                        text = "Use rtmp://host/app or rtmps://host/app",
                        color = p.dangerDeep,
                        fontSize = 11.sp
                    )
                }
                ClayTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = if (keyNeeded) "Stream key (required)" else "Stream key (leave blank to keep the saved one)",
                    password = !keyVisible,
                    mono = true
                )
                Text(
                    text = if (keyVisible) "Key visible — hide it before sharing your screen" else "Tap REVEAL to check the key",
                    color = p.muted,
                    fontSize = 10.sp,
                    modifier = Modifier.clickable { keyVisible = !keyVisible }
                )
            }
        },
        confirmButton = {
            ClayButton(
                label = "SAVE",
                enabled = nameOk && serverOk && (key.isNotBlank() || !keyNeeded),
                onClick = { onSave(initial.id, name.trim(), server.trim(), key.trim().ifBlank { null }) }
            )
        },
        dismissButton = {
            ClayButton(label = "CANCEL", onClick = onDismiss, style = ClayButtonStyle.Inset)
        }
    )
}

/** Simple two-button confirm dialog in the app's clay language. */
@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalMgsPalette.current
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surface,
        title = { Text(text = title, color = p.text, fontWeight = FontWeight.Black) },
        text = { Text(text = body, color = p.muted, fontSize = 12.sp) },
        confirmButton = {
            ClayButton(label = confirmLabel, onClick = onConfirm, style = ClayButtonStyle.Raised)
        },
        dismissButton = {
            ClayButton(label = "CANCEL", onClick = onDismiss, style = ClayButtonStyle.Inset)
        }
    )
}
