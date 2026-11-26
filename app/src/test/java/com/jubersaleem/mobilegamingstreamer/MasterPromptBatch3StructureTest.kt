package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import java.io.File
import org.junit.Test

/**
 * Master engineering prompt, batch 3. TEST TYPE: SOURCE INSPECTION — the
 * pinned surfaces (MainActivity, RtmpBroadcastService dispatch, the overlay
 * service) are AGP-only and outside the JVM harness compile set; their
 * contracts are pinned by source text. The bitrate policy itself has real
 * unit tests elsewhere (BitratePolicy/SustainableAbrPolicy suites).
 *
 * Workstreams pinned here:
 *  - Auto-bitrate: the mode survives recreation (write-through pref → load
 *    → start intent), manual and automatic bitrates stay distinct, and a
 *    MID-SESSION toggle now reaches the RUNNING service (root cause found
 *    this batch: the governor previously kept the stale mode until the
 *    next session).
 *  - Floating overlay: defensive structure (guarded window ops, full
 *    teardown, immediate STOP feedback, no start action → the overlay can
 *    never spawn a second stream). NOTE: no crash artifacts exist in the
 *    repository, so no crash cause is claimed as "fixed" — the defensive
 *    audit is source-level only and marked as such.
 */
class MasterPromptBatch3StructureTest {

    private fun src(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $path")
        return file.readText()
    }

    @Test
    fun abrModeSurvivesRecreationAndMidSessionSwitchesReachTheService() {
        val activity = src("MainActivity.kt")
        // Persistence chain: load at start...
        assertTrue(
            "the mode is loaded from prefs",
            activity.contains("abrEnabled = appPreferences.getBoolean(\"abr_enabled\", true)")
        )
        // ...persisted write-through on change...
        assertTrue(
            "the mode is persisted on change",
            activity.contains("appPreferences.edit().putBoolean(\"abr_enabled\", it).apply()")
        )
        // ...and the RUNNING service is taught immediately (batch 3 root
        // cause: the governor used to keep the stale mode all session).
        assertTrue(
            "a mid-session switch reaches the running service",
            activity.contains("if (broadcastActive || broadcastStarting)") &&
                activity.contains("RtmpBroadcastService.requestAbrEnabled(this@MainActivity, it)")
        )
        val service = src("capture/RtmpBroadcastService.kt")
        // All three dispatch points handle the new action (command receiver,
        // onStartCommand, intent filter) so it works during any phase.
        assertTrue(
            "the service handles the mid-session ABR action",
            Regex("ACTION_SET_ABR_ENABLED").findAll(service).count() >= 4 &&
                service.contains("fun setAbrEnabled(enabled: Boolean)")
        )
        // The switch is honest on the dashboard proof line and diagnosed.
        assertTrue(
            "the proof line reports the switch",
            service.contains("\"governor resumed\"") && service.contains("\"governor paused\"")
        )
        // The start intent still carries the mode (service recreation).
        assertTrue(
            "the start intent carries the mode",
            service.contains("abrEnabled = intent.getBooleanExtra(EXTRA_ABR_ENABLED, true)")
        )
    }

    @Test
    fun manualAndAutomaticBitratesStayDistinct() {
        val service = src("capture/RtmpBroadcastService.kt")
        // Three distinct truths: what the user/routing requested, what the
        // encoder actually applies, and what is measured on the wire.
        assertTrue(
            "requested/applied/measured stay separate fields",
            service.contains("private var requestedBitrateBps = 0") &&
                service.contains("private var appliedBitrateBps = 0")
        )
        // A manual tap is stamped as manual — never presented as a
        // governor move.
        assertTrue(
            "manual taps stamp the proof line",
            service.contains("abrLastProof = \"manual \${bps / 1000} kbps\"")
        )
        // The manual choice is also the governor ceiling (auto never
        // overrides the user's explicit rate upward).
        assertTrue(
            "the manual choice clamps through the policy",
            service.contains("BitratePolicy.clampBitrate(activeProfileQuality, activeProfileFps, raw)")
        )
        // Exactly one on-the-fly encoder call site (pinned by the N audit;
        // re-pinned here so a reconnect can never re-prepare the encoder).
        assertTrue(
            "one setVideoBitrateOnFly call site",
            service.split("setVideoBitrateOnFly(").size - 1 == 1
        )
    }

    @Test
    fun overlayIsDefensiveAndCannotStartASecondStream() {
        val overlay = src("overlay/FloatingControlService.kt")
        // The overlay dispatches STOP (idempotent, service-owned) but has
        // NO start action: it can never spawn a second stream.
        assertTrue(
            "the overlay stops via the shared entry point",
            overlay.contains("RtmpBroadcastService.requestStop(this@FloatingControlService)")
        )
        assertFalse(
            "the overlay never starts a broadcast",
            overlay.contains("startBroadcast(")
        )
        // STOP gives immediate visible feedback and disables the button
        // (no duplicate dispatches).
        assertTrue(
            "STOP feedback is immediate",
            overlay.contains("text = \"STOPPING…\"") &&
                overlay.contains("isEnabled = false") &&
                overlay.contains("stopRequested = true")
        )
        // Every window view removal is guarded (a revoked overlay or a
        // racing teardown must not crash the streaming process).
        assertTrue(
            "window removals are guarded",
            overlay.contains("try { wm.removeView(it) } catch (_: Exception) { }")
        )
        // Full teardown: receiver, handler callbacks, chat workers, views.
        assertTrue(
            "teardown is complete",
            overlay.contains("handler.removeCallbacksAndMessages(null)") &&
                overlay.contains("unregisterReceiver(broadcastReceiver)")
        )
    }

    @Test
    fun serviceSurvivalDoesNotDependOnTheOverlay() {
        val overlay = src("overlay/FloatingControlService.kt")
        val service = src("capture/RtmpBroadcastService.kt")
        // The overlay only ever OBSERVES the broadcast service's status
        // broadcast; nothing in the streaming service depends on the
        // overlay existing (optional UI, not a session owner).
        assertTrue(
            "the overlay observes, never owns",
            overlay.contains("IntentFilter(RtmpBroadcastService.ACTION_STATUS)")
        )
        // The one reference is the confirm-time overlay push: optional,
        // permission-checked and fully guarded — an overlay failure can
        // never abort or end the stream.
        assertTrue(
            "the overlay push is permission-checked and guarded",
            service.contains("private fun maybeRestoreOverlayOnConfirm()") &&
                service.contains("if (!Settings.canDrawOverlays(this)) return")
        )
    }
}
