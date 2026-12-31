package com.jubersaleem.mobilegamingstreamer.destinations

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the YouTube Dual-stream wiring in the GO LIVE path. Source-level, so a
 * refactor that silently drops the preflight, the vertical fallback guard, or
 * the key-logging rule fails the build.
 */
class YouTubeDualWiringStructureTest {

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
    fun goLiveUsesVerticalAwarePlanning() {
        val activity = src("MainActivity.kt")
        assertTrue(activity.contains("val outputs = planOutputs(selection)"))
        assertTrue(activity.contains("private fun planOutputs(selection: LiveSelection)"))
        assertTrue(activity.contains("YouTubeDualVerticalSettings.isEnabled(this)"))
    }

    @Test
    fun reviewRouteIsFrozenAndIngestPreflightStillPrecedesFinalHandoff() {
        val activity = src("MainActivity.kt")
        val route = activity.indexOf("private fun routeStartupReview(")
        val transactionStart = activity.indexOf("private fun buildStartupReviewTransaction()")
        val transactionEnd = activity.indexOf("private fun currentStartupReviewInputs()", transactionStart)
        assertTrue("review route missing", route > 0)
        assertTrue("startup transaction builder missing", transactionStart > 0 && transactionEnd > transactionStart)
        val transaction = activity.substring(transactionStart, transactionEnd)
        val report = transaction.indexOf("val report = selectStartupProfiles(environment.requests, environment.conditions)")
        val routed = transaction.indexOf("val routed = routeStartupReview(report)")
        val frozen = transaction.indexOf("StartupReviewTransactionPolicy.create(")
        assertTrue("selection report must precede routing", report >= 0)
        assertTrue("route must be frozen from that report", routed > report)
        assertTrue("transaction must retain the routed report", frozen > routed && transaction.contains("environment.inputs, report, routed"))

        val handoffStart = activity.indexOf("private fun resolveReviewedDestinationPlan(")
        val handoffEnd = activity.indexOf("private fun liveCapabilityProbe(", handoffStart)
        assertTrue("reviewed-plan resolver missing", handoffStart > 0 && handoffEnd > handoffStart)
        val reviewedPlan = activity.substring(handoffStart, handoffEnd)
        val preflight = reviewedPlan.indexOf("YouTubeDualStreamPolicy.preflight(planned)")
        val handoff = reviewedPlan.indexOf("StartupSelectionPipeline.handoff(")
        assertTrue("ingest preflight missing", preflight > 0)
        assertTrue("ingest preflight must precede final wire handoff", handoff > preflight)
        assertTrue("final handoff must use the transaction's frozen route", reviewedPlan.contains("transaction.routed"))
        assertFalse("final handoff must not re-route after review", reviewedPlan.contains("StartupSelectionPipeline.route("))
        assertTrue(reviewedPlan.contains("DestinationRouting.Refusal.IngestConflict(reason)"))
    }

    @Test
    fun verticalNeverFallsBackToManualUrl() {
        val activity = src("MainActivity.kt")
        val start = activity.indexOf("private fun resolveReviewedDestinationPlan(")
        assertTrue(start > 0)
        val body = activity.substring(start, activity.indexOf("private fun liveCapabilityProbe", start))
        val verticalBranch = body.indexOf("output.id == YouTubeDualVerticalSettings.OUTPUT_ID ->")
        val customBranch = body.indexOf("else -> customOutputUrl(output).orEmpty()")
        assertTrue("vertical URL branch missing", verticalBranch > 0)
        assertTrue("custom endpoint resolution missing", customBranch > verticalBranch)
        assertFalse("No custom destination may use another destination's legacy URL",
            body.contains("customOutputUrl(output) ?: manualUrl"))
    }

    @Test
    fun verticalUrlComesOnlyFromTheVault() {
        val settings = src("destinations/YouTubeDualVerticalSettings.kt")
        assertTrue(settings.contains("StreamKeyVault.saveSecret("))
        assertTrue(settings.contains("StreamKeyVault.loadSecret("))
        // The second key is never written to preferences.
        assertFalse(settings.contains("putString(SLOT_KEY"))
        assertFalse(settings.contains("putString(KEY_KEY"))
    }

    @Test
    fun noLoggingOfKeysOrUrlsInDualCode() {
        for (file in listOf(
            "destinations/YouTubeDualStream.kt",
            "destinations/YouTubeDualVerticalSettings.kt",
            "studio/accounts/AccountsPage.kt"
        )) {
            val text = src(file)
            assertFalse("$file logs", Regex("""\b(Log|println|Timber)\.""").containsMatchIn(text))
        }
    }

    @Test
    fun endpointDescriptionRedactsUrl() {
        val endpoint = PlannedEndpoint("Label", PlannedEndpoint.Role.CUSTOM, "rtmp://x/live/secret")
        assertFalse(endpoint.toString().contains("secret"))
    }

    @Test
    fun accountsPageHasDualStreamSection() {
        val page = src("studio/accounts/AccountsPage.kt")
        assertTrue(page.contains("YouTubeDualVerticalSection("))
        assertTrue(page.contains("YouTubeDualStreamPolicy\n                .STUDIO_SETUP_STEPS") ||
            page.contains("YouTubeDualStreamPolicy.STUDIO_SETUP_STEPS"))
    }


    // Single and dual sessions use the same app-managed lifecycle authority.
    // API/provisioning helper defaults stay compatible; production opts out of auto-start.
    @Test
    fun productionSingleAndDualBroadcastsUseManagedStartup() {
        val api = src("direct/YouTubeDirectApi.kt")
        assertTrue(api.contains("enableAutoStart: Boolean = true"))
        assertTrue(api.contains("\$enableAutoStart,"))
        val provisioning = src("direct/DirectProvisioning.kt")
        assertTrue(provisioning.contains("enableAutoStart: Boolean = true"))
        assertTrue(provisioning.contains("privacy, scheduledStartIso, enableAutoStart"))
        val activity = src("MainActivity.kt")
        assertTrue(activity.contains("enableAutoStart = false"))
        assertTrue(activity.contains("it.id == YouTubeDualVerticalSettings.OUTPUT_ID"))
    }

    @Test
    fun bothSelectedFeedsGateLiveTransitionOnce() {
        val service = src("capture/RtmpBroadcastService.kt")
        val callbacks = service.indexOf("override fun onPipelineLive(id: String)")
        assertTrue("dual onPipelineLive missing", callbacks > 0)
        val body = service.substring(callbacks, service.indexOf("override fun onPipelineReconnecting", callbacks))
        assertTrue(body.contains("readyForLiveTransition(connectedYouTubeFeeds, verticalSelected)"))
        assertTrue(body.contains("!liveTransitionFired"))
        assertTrue(body.contains("startDirectLiveVerification(broadcastId)"))
        assertTrue(body.contains("YouTubeDualVerticalSettings.OUTPUT_ID"))
    }

    @Test
    fun customRtmpDefaultServerIsNotYouTubePrimary() {
        val activity = src("MainActivity.kt")
        assertFalse(activity.contains("private var server by mutableStateOf(\"rtmp://a.rtmp.youtube.com"))
        assertTrue(activity.contains("private var server by mutableStateOf(\"\")"))
    }


    // Custom RTMP regression: GO LIVE must resolve the Manual RTMP leg from the
    // live server field even before it is saved. The old stored-only lookup
    // dropped the leg silently.
    @Test
    fun goLiveResolvesManualRtmpFromTheLiveServer() {
        val activity = src("MainActivity.kt")
        assertTrue(activity.contains("private fun liveCustomRecords()"))
        assertTrue(activity.contains("CustomDestinationPolicy.withLiveManual(customDestinations, live)"))
        assertTrue(activity.contains("LiveSelectionPolicy.orderedOutputs(selection, liveCustomRecords())"))
        assertTrue(activity.contains("val records = liveCustomRecords()"))
        assertFalse(activity.contains("LiveSelectionPolicy.orderedOutputs(selection, customDestinations)"))
    }
}
