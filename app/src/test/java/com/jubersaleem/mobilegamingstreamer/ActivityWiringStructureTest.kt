package com.jubersaleem.mobilegamingstreamer

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Batch 2c structural pins: P1 STOP-before-service, conservative quota
 * reservation, and the Part E multi-output handoff — all activity-side
 * and device-gated, so the source-tree contract pins them.
 */
class ActivityWiringStructureTest {
    private fun src(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $path")
        return file.readText()
    }

    private fun manifest(): String {
        val candidates = listOf(
            File("app/src/main/AndroidManifest.xml"),
            File("src/main/AndroidManifest.xml")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing manifest")
        return file.readText()
    }

    @Test fun goLiveMintsAStartupGeneration() {
        val activity = src("MainActivity.kt")
        assertTrue(activity.contains("private val startupGate = StartupSessionGate()"))
        assertTrue(activity.contains("startupToken = startupGate.begin()"))
        // Every async continuation re-checks the generation.
        assertTrue(activity.contains("!startupGate.isCurrent(generation)"))
        assertTrue(activity.contains("!startupGate.isCurrent(startupToken)"))
    }

    @Test fun stopCancelsStartupBeforeStoppingTheSession() {
        val activity = src("MainActivity.kt")
        // STOP cancels the generation FIRST, sinks the startup state,
        // then stops any live session; the UI STOP uses this path.
        assertTrue(activity.contains("private fun onStopLive()"))
        assertTrue(activity.contains("startupGate.cancel()"))
        assertTrue(activity.contains("onStopLive = { onStopLive() }"))
    }

    @Test fun provisioningReservesQuotaBeforeAttemptsWithoutRefundHooks() {
        val activity = src("MainActivity.kt")
        assertTrue(activity.contains("spend = ::directSpend"))
        assertFalse(activity.contains("refund ="))
        assertFalse(activity.contains("directRefund"))
        assertFalse(activity.contains("DirectQuota.refund("))
    }

    @Test fun handoffResolvesOrderedOutputs() {
        val activity = src("MainActivity.kt")
        assertTrue(activity.contains("LiveSelectionPolicy.orderedOutputs(selection, liveCustomRecords())"))
        assertTrue(activity.contains("private fun customOutputUrl(output: OutputRef): String?"))
        assertTrue(activity.contains("EXTRA_EXTRA_STREAM_URLS"))
        assertTrue(activity.contains("EXTRA_EXTRA_LABELS"))
        // The provisioned video id still travels explicitly (PhaseN
        // pins the exact shape; this asserts the same call survives).
        assertTrue(activity.contains("EXTRA_DIRECT_VIDEO_ID, direct.videoId"))
    }

    @Test fun sceneSourceExtraMeansExplicitOnly() {
        val activity = src("MainActivity.kt")
        // The handoff must pass ONLY the ADB override. The old
        // `|| sceneConfig != null` conflation forced SceneSource on
        // every GO LIVE (the policy's explicit branch always fired)
        // and bypassed the P3 pristine-default short-circuit.
        assertTrue(
            activity.contains(
                "RtmpBroadcastService.EXTRA_SCENE_SOURCE,\n" +
                    "                    adbSceneSource\n"
            )
        )
        assertFalse(
            "scene delivery must never imply an explicit compositor request",
            activity.contains("adbSceneSource || sceneConfig")
        )
    }

@Test fun handoffDoesNotAttachTheRetiredPixelSceneFormat() {
        val activity = src("MainActivity.kt")
        assertTrue(activity.contains("val sceneConfig: String? = null"))
        val service = src("capture/RtmpBroadcastService.kt")
        assertTrue(service.contains("ReferenceScenes.beginProgramme(this, sharedCaptureProfile.sceneId)"))
        assertTrue(service.contains("Reference broadcast startup failed"))
    }

    @Test fun handoffFlagsThePristineDefaultScene() {
        val activity = src("MainActivity.kt")
        assertTrue(activity.contains("EXTRA_SCENE_PRISTINE_DEFAULT"))
        assertTrue(activity.contains("VideoSourcePolicy.isPristineDefaultEncoding(sceneConfig, defaultSceneEncoding)"))
        assertTrue(activity.contains("SceneConfigCodec.defaultScene()"))
    }

    @Test fun crashReporterIsInstalledAndSurfaced() {
        // No-PC debugging: the Application installs the capture, the
        // manifest registers it, and the activity surfaces the pending
        // report with copy + dismiss.
        assertTrue(manifest().contains("android:name=\".MgsApplication\""))
        assertTrue(src("MgsApplication.kt").contains("CrashCapture.install(this)"))
        val activity = src("MainActivity.kt")
        assertTrue(activity.contains("pendingCrashReport = CrashCapture.pendingReport(this)"))
        assertTrue(activity.contains("crashReport = pendingCrashReport,"))
        assertTrue(activity.contains("onCopyCrashReport = { copyCrashReport() }"))
        assertTrue(activity.contains("CrashCapture.clearReport(this@MainActivity)"))
        val shell = src("AppShell.kt")
        assertTrue(shell.contains("val crashReport: String? = null"))
        assertTrue(shell.contains("COPY LOGS"))
        assertTrue(shell.contains("A stream issue was detected"))
        assertTrue(src("diagnostics/CrashCapture.kt").contains("fun streamIncident("))
    }

    @Test fun goLiveBreadcrumbsMarkEveryStage() {
        val activity = src("MainActivity.kt")
        assertTrue(activity.contains("\"go-live tapped dest=\" + destination.name"))
        assertTrue(activity.contains("\"provisioning started\""))
        assertTrue(activity.contains("\"provisioning failed kind=\""))
        assertTrue(activity.contains("\"consent granted\""))
        assertTrue(activity.contains("\"consent denied\""))
        assertTrue(activity.contains("\"handoff built outputs=\""))
        // Breadcrumb calls never carry key material (URLs/keys/tokens).
        assertFalse(activity.contains("crumb(this, \"handoff built outputs=\" + primaryUrl"))
    }

    @Test fun goLiveSignInProvidesItsOwnContinuation() {
        val activity = src("MainActivity.kt")
        // A GO LIVE that hit a missing grant enables the provider
        // (a recorded token with a disabled provider never starts a
        // worker) and arms a one-shot continuation.
        val branch = activity.substring(
            activity.indexOf("is SilentAuth.NeedsInteraction ->"),
            activity.indexOf("is SilentAuth.Failed ->")
        )
        assertTrue(
            "GO LIVE must enable YouTube before asking for the grant",
            branch.contains("setEnabled(ChatProviderId.YOUTUBE, true)")
        )
        assertTrue(
            "GO LIVE must arm the resume",
            branch.contains("awaitingYouTubeGrant = true")
        )
        // The continuation is driven from onResume and waits for the
        // executor-delivered grant instead of reading once.
        assertTrue(activity.contains("resumeProvisioningIfGrantArrived()"))
        assertTrue(activity.contains("GRANT_RESUME_WAIT_MS"))
        val resume = activity.substring(
            activity.indexOf("private fun resumeProvisioningIfGrantArrived()"),
            activity.indexOf("private fun startProvisioning(")
        )
        assertTrue(
            "a delivered grant resumes the normal GO LIVE flow",
            resume.contains("startBroadcastFlow()")
        )
        assertTrue(
            "a denial surfaces the recorded reason",
            resume.contains("Google sign-in was cancelled")
        )
        // A manual GO LIVE supersedes a pending wait.
        assertTrue(activity.contains("awaitingYouTubeGrant = false\n        CrashCapture.crumb(this, \"go-live tapped dest=\""))
    }

    @Test fun destinationStoreMigratesLegacyOnce() {
        val activity = src("MainActivity.kt")
        assertTrue(activity.contains("private fun loadCustomDestinations()"))
        assertTrue(activity.contains("CustomDestinationPolicy.migrateLegacy(server.trim())"))
        assertTrue(activity.contains("LiveSelectionPolicy.fromLegacy(destination, legacyId)"))
    }
}
