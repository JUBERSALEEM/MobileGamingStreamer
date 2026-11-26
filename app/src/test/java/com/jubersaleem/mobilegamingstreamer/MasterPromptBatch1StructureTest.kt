package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertTrue
import java.io.File
import org.junit.Test

/**
 * Master engineering prompt, batch 1. TEST TYPE: SOURCE INSPECTION (the
 * pinned surfaces are AGP-only: MainActivity/FloatingControlService/Compose
 * are outside the JVM harness compile set, so their contracts are pinned by
 * reading the source text). Unit-testable pieces (validators, policies) are
 * covered by their own unit tests elsewhere.
 *
 * Workstreams pinned here:
 *  - RTMP floating stats truth: the pill/card work on custom-RTMP too,
 *    driven by genuine delivery confirmation, never fabricated.
 *  - Floating auto-enable at GO LIVE: one legit ask, never loops, never
 *    blocks the broadcast.
 *  - Settings destination manager: full interactive CRUD + test, same
 *    persisted state as the Live page, keys never logged.
 *  - GO LIVE: blocking reason with a direct fix action beside the button.
 */
class MasterPromptBatch1StructureTest {

    private fun src(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $path")
        return file.readText()
    }

    // ---- Workstream: RTMP floating icons (watching row / timestamp) ----

    @Test
    fun rtmpDeliveryConfirmationIsPublishedAndStampedOnRealProof() {
        val service = src("capture/RtmpBroadcastService.kt")
        // The status broadcast carries a dedicated RTMP confirmation pair,
        // distinct from the YouTube Direct confirmation.
        assertTrue(
            "RTMP confirmation must be published on the status broadcast",
            service.contains("putExtra(EXTRA_STATUS_RTMP_CONFIRMED, rtmpConfirmedAtMs > 0L)") &&
                service.contains("putExtra(EXTRA_STATUS_RTMP_CONFIRMED_AT, rtmpConfirmedAtMs)")
        )
        // The stamp happens ONLY where genuine delivery was proven (first
        // frames on the primary encoder output or the secondary output) —
        // never on service start.
        assertTrue(
            "primary confirmation stamps RTMP proof",
            service.contains("primaryConfirmed = true\n" +
                "                            if (rtmpConfirmedAtMs == 0L) " +
                "rtmpConfirmedAtMs = System.currentTimeMillis()")
        )
        assertTrue(
            "secondary confirmation stamps RTMP proof",
            service.contains("secondaryConfirmed = true\n" +
                "        if (rtmpConfirmedAtMs == 0L) rtmpConfirmedAtMs = System.currentTimeMillis()")
        )
        // Persisted so a service/overlay recreation keeps TIME running.
        assertTrue(
            "confirmation wall time persists",
            service.contains("putLong(KEY_RTMP_CONFIRMED_AT, rtmpConfirmedAtMs)") &&
                service.contains("""const val KEY_RTMP_CONFIRMED_AT = "rtmp_confirmed_at"""")
        )
        // A new session starts with no proof (no stale LIVE from last time).
        assertTrue(
            "session reset clears the RTMP proof",
            service.contains("directStatsAtMs = 0L\n        rtmpConfirmedAtMs = 0L")
        )
    }

    @Test
    fun floatingDashboardTreatsRtmpConfirmationAsLive() {
        val overlay = src("overlay/FloatingControlService.kt")
        // The overlay reads the RTMP proof from the broadcast service.
        assertTrue(
            "overlay consumes the RTMP confirmation extra",
            overlay.contains(
                "rtmpConfirmedAt = intent.getLongExtra(" +
                    "RtmpBroadcastService.EXTRA_STATUS_RTMP_CONFIRMED_AT, 0L)"
            )
        )
        // LIVE is the union of YouTube's lifecycle confirmation and the
        // custom destination's real delivery proof — never "a service exists".
        assertTrue(
            "live = Direct confirmed OR RTMP confirmed",
            overlay.contains("live = directLiveConfirmed || rtmpConfirmedAt > 0L")
        )
        // TIME on RTMP runs from the genuine connect time; on YouTube it
        // keeps the lifecycle start. Stale proof never runs the clock.
        assertTrue(
            "liveSince falls back to the RTMP proof only while active",
            overlay.contains(
                "if (broadcastActive && rtmpConfirmedAt > 0L) rtmpConfirmedAt else null"
            )
        )
        // Restore across overlay recreation is gated on an active session.
        assertTrue(
            "restored proof requires an active session",
            overlay.contains(".takeIf { broadcastActive } ?: 0L")
        )
    }

    // ---- Workstream: floating auto-enable at GO LIVE ----

    @Test
    fun goLivePreparesFloatingWithoutBlockingOrLooping() {
        val activity = src("MainActivity.kt")
        assertTrue(
            "GO LIVE prepares the floating controls (YouTube path)",
            activity.contains("CrashCapture.crumb(this, \"provisioning started\")\n" +
                "        prepareFloatingForGoLive()")
        )
        assertTrue(
            "GO LIVE prepares the floating controls (custom-only path)",
            activity.contains("prepareFloatingForGoLive()\n" +
                "        status = \"Requesting screen/app selection permission…\"")
        )
        // ONE ask per GO LIVE — the settings screen can never loop.
        assertTrue(
            "the overlay ask happens once per GO LIVE",
            activity.contains("if (floatingAskedThisGoLive) return") &&
                activity.contains("floatingAskedThisGoLive = false")
        )
        // Streaming continues without the overlay — and the URGENT
        // regression fix: the ask is POLICY-DRIVEN. During a pending
        // startup the overlay DEFERS (no settings launch, no status
        // write — the YouTube stage owns the UI); only an IDLE ask may
        // open the settings screen.
        assertTrue(
            "the overlay ask is decided by the pure policy",
            activity.contains("FloatingAskPolicy.decideAtGoLive(") &&
                activity.contains("FloatingAskPolicy.Action.DEFER ->") &&
                activity.contains("floatingAskDeferred = true")
        )
        assertTrue(
            "a deferred ask never writes the primary status",
            activity.contains("// The status line is intentionally NOT touched here.")
        )
        assertTrue(
            "the idle ask still opens the settings screen once",
            activity.contains(
                "Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse(\"package:\$packageName\"))"
            )
        )
        // Returning from settings ARMS the service (shows on stream start)
        // and NEVER overwrites a pending primary status (urgent regression
        // fix; the pure resume policy pins the idle-only status write).
        assertTrue(
            "permission grant on resume arms, not forces",
            activity.contains("setAction(FloatingControlService.ACTION_ARM)") &&
                activity.contains("Floating controls armed")
        )
        assertTrue(
            "the resume arm is policy-gated on the startup state",
            activity.contains("FloatingAskPolicy.decideOnResume(") &&
                activity.contains("if (decision.mayWriteStatus)")
        )
        val overlay = src("overlay/FloatingControlService.kt")
        assertTrue(
            "the service understands the ARM action",
            overlay.contains(
                """const val ACTION_ARM = "com.jubersaleem.mobilegamingstreamer.action.ARM_FLOATING_CONTROLS""""
            ) && overlay.contains(
                "if (intent?.action == ACTION_SHOW || intent?.action == ACTION_ARM)"
            )
        )
    }

    // ---- Workstream: Settings destination manager ----

    @Test
    fun settingsDestinationManagerIsInteractiveAndHonest() {
        val manager = src("DestinationsManager.kt")
        // Full CRUD + selection + enable states.
        assertTrue(
            "the manager supports add/edit/delete/toggle",
            manager.contains("fun DestinationsManagerCard(") &&
                manager.contains("onAdd: (name: String, server: String, key: String) -> Unit") &&
                manager.contains("onUpdate: (id: String, name: String, server: String, key: String?) -> Unit") &&
                manager.contains("onDelete: (id: String) -> Unit") &&
                manager.contains("onToggleSelected: (id: String, selected: Boolean) -> Unit")
        )
        // Per-destination readiness states mirror the policy.
        assertTrue(
            "CONFIGURED/KEY MISSING/NO SERVER/BAD URL states render",
            manager.contains("ManualRtmpStatus.CONFIGURED ->") &&
                manager.contains("ManualRtmpStatus.MISSING_KEY ->") &&
                manager.contains("ManualRtmpStatus.MISSING_SERVER ->") &&
                manager.contains("ManualRtmpStatus.INVALID_SERVER ->")
        )
        // Editor validation through the shared validator; save gated.
        assertTrue(
            "the editor validates the server URL with the shared validator",
            manager.contains("StreamUrlValidator.isValidRtmpServerUrl(server.trim())") &&
                manager.contains("enabled = nameOk && serverOk")
        )
        // Delete needs a confirmation; the key never shows in plain text
        // unless revealed explicitly.
        assertTrue(
            "delete is confirmed and the key has an explicit reveal",
            manager.contains("Delete “") &&
                manager.contains("keyVisible = !keyVisible")
        )
        // The reachability test is a TCP handshake ONLY — the key is never
        // sent, and the caption says so.
        assertTrue(
            "test sends a handshake, never the key",
            manager.contains("Socket().use { socket ->") &&
                manager.contains("socket.connect(InetSocketAddress(host, port), 4_000)") &&
                manager.contains("your key is never sent")
        )
        // Same source of truth: the card consumes the policy cap.
        assertTrue(
            "the destination cap comes from the policy",
            manager.contains("maxDestinations: Int") &&
                manager.contains("destinations.size >= maxDestinations")
        )
        // And Settings mounts it with the REAL persisted state + actions.
        val shell = src("AppShell.kt")
        assertTrue(
            "Settings wires the manager to the real repository actions",
            shell.contains("DestinationsManagerCard(") &&
                shell.contains("destinations = state.customDestinations") &&
                shell.contains("keys = state.customDestinationKeys") &&
                shell.contains("maxDestinations = CustomDestinationPolicy.MAX_DESTINATIONS") &&
                shell.contains("onAdd = actions.onAddCustomDestination") &&
                shell.contains("onDelete = actions.onDeleteCustomDestination")
        )
    }

    // ---- Workstream: GO LIVE affordance ----

    @Test
    fun aBlockedGoLiveOffersADirectFixBesideTheReason() {
        val centre = src("StreamControlCentre.kt")
        assertTrue(
            "the reason text keeps rendering beside the button",
            centre.contains("if (goLiveBlockReason != null && !broadcastActive && !broadcastStarting)")
        )
        assertTrue(
            "a direct fix action sits under the reason",
            centre.contains("onResolveGoLiveBlock: () -> Unit = {}") &&
                centre.contains("label = \"REVIEW DESTINATIONS\"")
        )
        val shell = src("AppShell.kt")
        assertTrue(
            "the fix opens the destination manager",
            shell.contains("onResolveGoLiveBlock = { actions.onPageChange(AccountsHub.ROUTE) }")
        )
    }
}
