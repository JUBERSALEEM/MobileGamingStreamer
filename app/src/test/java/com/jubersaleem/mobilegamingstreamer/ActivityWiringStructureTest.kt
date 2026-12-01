package com.jubersaleem.mobilegamingstreamer

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Batch 2c structural pins: P1 STOP-before-service, P4 provisioning
 * settlement, and the Part E multi-output handoff — all activity-side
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

    @Test fun provisioningSettlesQuota() {
        val activity = src("MainActivity.kt")
        assertTrue(activity.contains("refund = ::directRefund, spend = ::directSpend"))
        assertTrue(activity.contains("private fun directRefund(cost: Int)"))
        assertTrue(activity.contains("DirectQuota.refund("))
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
        assertTrue(service.contains("ReferenceScenes.beginProgramme(this)"))
        assertTrue(service.contains("Reference broadcast startup failed"))
    }
