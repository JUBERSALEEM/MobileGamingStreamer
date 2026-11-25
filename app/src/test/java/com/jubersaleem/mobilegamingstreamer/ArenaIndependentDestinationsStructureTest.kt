package com.jubersaleem.mobilegamingstreamer

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Structural pins for the independent-destination work (Part B/E).
 *
 * These read the real sources, following the existing structure-test
 * convention: the per-destination profile must genuinely reach the
 * encoder intent, and the YouTube CDN declaration must come from the
 * SAME profile the encoder is prepared with. A behavioural test can't
 * see that wiring because it runs across a Service boundary.
 */
class ArenaIndependentDestinationsStructureTest {

    private fun src(relative: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$relative"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$relative")
        )
        for (file in candidates) {
            if (file.exists()) return file.readText()
        }
        throw AssertionError("source not found: $relative")
    }

    @Test
    fun goLiveDrivesTheEncoderFromTheResolvedPlan() {
        val activity = src("MainActivity.kt")
        assertTrue(
            "GO LIVE must resolve a per-destination plan",
            activity.contains("val plan = resolveOutputPlan(outputs)")
        )
        // The encoder intent must come from the PLAN, not the old
        // global pickers. Leaving the globals here would silently
        // ignore the per-destination settings.
        assertTrue(
            activity.contains("EXTRA_QUALITY, plan.qualityIntent()")
        )
        assertTrue(
            activity.contains("EXTRA_FPS, plan.fpsIntent()")
        )
        assertTrue(
            activity.contains("EXTRA_ORIENTATION, plan.orientationIntent()")
        )
        assertFalse(
            "the global quality picker must no longer drive the encoder",
            activity.contains("EXTRA_QUALITY, quality")
        )
        assertFalse(
            "the global orientation picker must no longer drive the encoder",
            activity.contains("EXTRA_ORIENTATION, orientation")
        )
    }

    @Test
    fun theDirectDeclarationComesFromTheYouTubeProfileNotAGlobal() {
        val activity = src("MainActivity.kt")
        // The CDN declaration and the encoder must agree, and for a
        // YouTube session the YouTube destination profile is the source.
        assertTrue(
            activity.contains("destinationProfiles()[CustomDestinationPolicy.YOUTUBE_ID]")
        )
        assertTrue(
            activity.contains("CdnProfile.of(it.quality, DestinationProfileRules.snapFps(it.fps))")
        )
    }

    @Test
    fun anImpossibleCombinationStopsGoLiveWithAStatus() {
        val activity = src("MainActivity.kt")
        assertTrue(activity.contains("val built = LiveOutputPlan.build(pairs)"))
        assertTrue(
            "a refused plan must clear the starting flag",
            activity.contains("broadcastStarting = false")
        )
        // The rejected path must invalidate the startup token, or a
        // stale token would let a later consent completion start a
        // session the user was just told could not run.
        assertTrue(activity.contains("startupGate.cancel()"))
    }

    @Test
    fun profilesAreReadThroughTheVersionedCodec() {
        val activity = src("MainActivity.kt")
        assertTrue(activity.contains("DestinationProfileCodec.decode("))
        assertTrue(activity.contains("DestinationProfileCodec.migrateLegacySession("))
    }

    @Test
    fun theServiceConsumesTheValidatedPlanInsteadOfADeadExtra() {
        val service = src("capture/RtmpBroadcastService.kt")
        val activity = src("MainActivity.kt")
        // Stage 0: the extra must be encoded from the real plan…
        assertTrue(service.contains("const val EXTRA_OUTPUT_PLAN"))
        assertTrue(
            "the activity must send the encoded plan",
            activity.contains("LiveOutputPlanCodec.encode(plan)")
        )
        // …and the service must actually READ it. The old build wrote a
        // prose string that nothing consumed: that is the dead path this
        // pin exists to keep dead.
        assertTrue(
            "the service must decode the plan it receives",
            service.contains("LiveOutputPlanCodec.decode(")
        )
        assertTrue(
            "the plan must drive the encoder input",
            service.contains("planEntry?.quality")
        )
        assertFalse(
            "a human-readable summary is not a plan",
            activity.contains("EXTRA_OUTPUT_PLAN, plan.describe()")
        )
    }

    @Test
    fun theServiceKeepsAScalarFallbackForCallersWithoutAPlan() {
        val service = src("capture/RtmpBroadcastService.kt")
        // The capture-test / adb paths send no plan; they must still work.
        assertTrue(service.contains("intent.getStringExtra(EXTRA_QUALITY)"))
        assertTrue(service.contains("intent.getStringExtra(EXTRA_ORIENTATION)"))
        assertTrue(service.contains("intent.getIntExtra(EXTRA_FPS, 30)"))
    }

    @Test
    fun profilesAreWrittenThroughTheVersionedCodecByTheEditor() {
        val activity = src("MainActivity.kt")
        // Stage 0 finding: nothing ever called encode(). The editor must.
        assertTrue(
            "the editor must persist through the versioned codec",
            activity.contains("DestinationProfileCodec.encode(profiles)")
        )
        assertTrue(activity.contains("DestinationProfileCodec.put("))
        assertTrue(activity.contains("DestinationProfileCodec.retainOnly("))
        // And it must refuse an invalid profile rather than store it.
        assertTrue(activity.contains("DestinationProfileRules.validate(profile)"))
    }

    @Test
    fun theEditorIsReachableFromTheStreamPage() {
        val pages = src("StudioPages.kt")
        val shell = src("AppShell.kt")
        assertTrue(pages.contains("DestinationProfileEditorCard("))
        assertTrue(pages.contains("onSaveDestinationProfile"))
        assertTrue(shell.contains("onSaveDestinationProfile = actions.onSaveDestinationProfile"))
        assertTrue(shell.contains("destinationProfiles = state.destinationProfiles"))
    }

    // ---- dashboard wiring ---------------------------------------------

    @Test
    fun theDashboardReadsOnlyGenuineSources() {
        val overlay = src("overlay/FloatingControlService.kt")
        // LIVE claim comes from the service's authoritative flag.
        assertTrue(overlay.contains("live = directLiveConfirmed"))
        // Viewers/views come from the polled Direct stats.
        assertTrue(overlay.contains("statsConcurrent"))
        assertTrue(overlay.contains("statsTotal"))
        // Duration comes from YouTube's actualStartTime, never the
        // local session start.
        assertTrue(overlay.contains("EXTRA_STATUS_LIVE_START"))
        assertTrue(overlay.contains("liveStartMs"))
        // Message count comes from the provider counter, not the ring.
        assertTrue(overlay.contains("chat.totalReceived()"))
        assertFalse(
            "the bounded message ring must never be used as a count",
            overlay.contains("messages.size")
        )
    }

    @Test
    fun theDurationIsNotMeasuredFromTheLocalSessionStart() {
        val overlay = src("overlay/FloatingControlService.kt")
        // `sessionWallStart` is the local start; it may feed the
        // "started" line but MUST NOT be the live clock.
        assertTrue(overlay.contains("startedAtMs = sessionWallStart"))
        assertFalse(
            "duration must not be derived from the local session start",
            overlay.contains("liveSinceMs = sessionWallStart")
        )
    }

    @Test
    fun theCompactDashboardIsTheSingleRowView() {
        val overlay = src("overlay/FloatingControlService.kt")
        assertTrue(overlay.contains("LiveDashboardView("))
        assertTrue(overlay.contains("LiveDashboardMetrics.forDensity(density, expanded = false"))
        // The old stacked text rows must be gone, not merely hidden.
        assertFalse(overlay.contains("compactStatusLabel"))
        assertFalse(overlay.contains("compactOutputsLabel"))
        assertFalse(overlay.contains("compactBitrateLabel"))
    }
}
