package com.jubersaleem.mobilegamingstreamer.capture

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N8 Phase N structural pins: the dual-output, dashboard, governor,
 * Direct-control-plane, and telemetry wiring the JVM cannot execute
 * is pinned by source-tree contract — output independence, the
 * keyframe-on-attach fix, failover that never stops silently, the
 * full extras chain, mic-mute genuineness, the notification
 * chronometer, best-effort transitions, and the compact dashboard's
 * dismiss-safe session ownership.
 */
class PhaseNStructureTest {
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
    fun secondaryOutputIsFullyIndependent() {
        val service = src("capture/RtmpBroadcastService.kt")
        // Own router, driver, budget seam, health, and token.
        assertTrue(service.contains("private val secondaryCallbackRouter = StreamCallbackRouter(secondaryRecoveryDriver)"))
        assertTrue(service.contains("display?.getSecondaryStreamClient()"))
        assertTrue(service.contains("secondaryHealthMonitor.onSample(sample)"))
        assertTrue(service.contains("secondarySessionToken = secondaryCallbackRouter.beginSession()"))
        // A secondary Stop fails the OUTPUT — the handler that maps
        // secondary effects must never stop the session.
        val handler = service.substringAfter("fun handleSecondaryRecoveryEffect(")
            .substringBefore("fun secondaryKeepsSession(")
        assertTrue(handler.contains("failSecondaryOutput("))
        assertFalse("secondary effects must never stop the session", handler.contains("stopBroadcast("))
        // The secondary retry runnable fails over, never stops.
        val retry = service.substringAfter("secondaryReconnectRunnable: Runnable")
            .substringBefore("private val secondaryRecoveryTimer")
        assertTrue(retry.contains("failSecondaryOutput("))
        assertFalse(retry.contains("stopBroadcast("))
    }

    @Test
    fun secondaryAttachRequestsAKeyframe() {
        // N4 audit fix: the library requests no keyframe on an
        // initial connect, so the service hurries the first picture.
        val service = src("capture/RtmpBroadcastService.kt")
        val checker = service.substringAfter("private fun secondaryChecker(): ConnectChecker")
            .substringBefore("fun handleSecondaryRecoveryEffect(")
        assertTrue(checker.contains("display?.requestKeyframe()"))
    }

    @Test
    fun primaryFailoverNeverStopsSilently() {
        val service = src("capture/RtmpBroadcastService.kt")
        // Every primary-terminal site consults the surviving outputs
        // first (Part E: secondary + extras; the secondary check feeds
        // the combined gate, so dual behavior is unchanged).
        assertTrue(service.contains("if (anyOutputKeepsSession()) {"))
        assertTrue(service.contains("secondaryKeepsSession() || extrasKeepSession()"))
        assertTrue(service.contains("failPrimaryOutput("))
        // The EXPIRED-dual zombie socket closes output-scoped.
        assertTrue(service.contains("display?.stopPrimaryStream()"))
        val engine = src("capture/MultiRtmpStream.kt")
        assertTrue(engine.contains("fun stopPrimaryStream()"))
        // ...and its async close is observational while live.
        assertTrue(service.contains("if (primaryFailed && anyOutputKeepsSession()) {"))
        // The live bit is per-output; the aggregate needs either.
        assertTrue(service.contains("streamingConfirmed = primaryConfirmed || secondaryConfirmed ||"))
        assertTrue(service.contains("bitrateBps = if (secondaryConfirmed) secondaryBitrate else 0L"))
    }

    @Test
    fun dashboardExtrasFlowEndToEnd() {
        val service = src("capture/RtmpBroadcastService.kt")
        for (extra in listOf(
            "EXTRA_STATUS_OUTPUTS_LINE",
            "EXTRA_STATUS_SECONDARY_BITRATE",
            "EXTRA_STATUS_SECONDARY_HEALTH",
            "EXTRA_STATUS_SECONDARY_DROPPED_VIDEO",
            "EXTRA_STATUS_SECONDARY_DROPPED_AUDIO",
            "EXTRA_STATUS_RECONNECTS_PRIMARY",
            "EXTRA_STATUS_RECONNECTS_SECONDARY",
            "EXTRA_STATUS_REQUESTED_BITRATE",
            "EXTRA_STATUS_APPLIED_BITRATE",
            "EXTRA_STATUS_MEASURED_BITRATE",
            "EXTRA_STATUS_ABR_ENABLED",
            "EXTRA_STATUS_ABR_PROOF",
            "EXTRA_STATUS_MIC_MUTED",
            "EXTRA_STATUS_FPS",
            "EXTRA_STATUS_STATS_CONCURRENT",
            "EXTRA_STATUS_STATS_TOTAL",
            "EXTRA_STATUS_STATS_AT"
        )) {
            assertTrue("service must publish $extra", service.contains("putExtra($extra,"))
        }
        val activity = src("MainActivity.kt")
        for (extra in listOf(
            "EXTRA_STATUS_OUTPUTS_LINE", "EXTRA_STATUS_APPLIED_BITRATE",
            "EXTRA_STATUS_MEASURED_BITRATE", "EXTRA_STATUS_ABR_PROOF",
            "EXTRA_STATUS_MIC_MUTED", "EXTRA_STATUS_STATS_CONCURRENT"
        )) {
            assertTrue("activity must read $extra", activity.contains(extra))
        }
        val overlay = src("overlay/FloatingControlService.kt")
        for (extra in listOf(
            "EXTRA_STATUS_OUTPUTS_LINE", "EXTRA_STATUS_APPLIED_BITRATE",
            "EXTRA_STATUS_MEASURED_BITRATE", "EXTRA_STATUS_MIC_MUTED",
            "EXTRA_STATUS_FPS", "EXTRA_STATUS_STATS_CONCURRENT"
        )) {
            assertTrue("overlay must read $extra", overlay.contains(extra))
        }
    }

    @Test
    fun micMuteIsGenuinelyIndependent() {
        val source = src("capture/ProcessedMixAudioSource.kt")
        // The mic leg zeroes; the game leg keeps its own gain — both
        // output paths (mic-only direct + mixer loop) honor it.
        assertTrue(source.contains("fun setMicMuted("))
        val legs = "effectiveMicGain\\(\\)".toRegex().findAll(source).count()
        assertTrue("both mix paths must use the mic gate (found $legs)", legs == 3)
        // Each reservoir yields a full-duration block (silence when absent),
        // while the independent mic gate is applied only to the microphone.
        assertTrue(source.contains("micPcm.takeInto(tickFrames,micScratch)"))
        assertTrue(source.contains("gamePcm.takeInto(tickFrames,gameScratch)"))
        assertTrue(source.contains("micScratch,gameScratch,effectiveMicGain(),gameGain * AudioStudioStore.settings.gameGain"))
        val service = src("capture/RtmpBroadcastService.kt")
        assertTrue(service.contains("ACTION_SET_MIC_MUTED"))
        assertTrue(service.contains("fun requestMicMuted("))
        assertTrue(service.contains("setAudioSourceMicMuted(activeAudioSource, muted)"))
        // GAME mode (no mic leg) is refused honestly, not faked.
        assertTrue(service.contains("Mic mute needs a mic in the mix"))
    }

    @Test
    fun notificationCarriesElapsedTimeAndDestinations() {
        val service = src("capture/RtmpBroadcastService.kt")
        val note = service.substringAfter("private fun notification(")
            .substringBefore("private fun ensureChannel()")
        assertTrue(note.contains("setUsesChronometer("))
        assertTrue(note.contains("setWhen("))
        assertTrue(note.contains("BigTextStyle"))
        assertTrue(note.contains("Destinations: "))
        assertTrue(note.contains("\"Stop broadcast\""))
        // The epoch sets once per session (reconnect-preserved).
        assertTrue(service.contains("sessionWallStartMs = System.currentTimeMillis()"))
    }

    @Test
    fun provisioningRunsOffMainAndClearsKeys() {
        val activity = src("MainActivity.kt")
        assertTrue(activity.contains("DirectProvisioning.provision("))
        assertTrue(activity.contains("provisionCancelled = true"))
        assertTrue(activity.contains("Thread({"))
        // Pin the actual required exits, not an exact global assignment count:
        // additional failure cleanup sites must not make this regression fail.
        val exits = listOf(
            activity.substringAfter("private fun onStopLive()").substringBefore("override fun onResume()"),
            activity.substringAfter("private val microphonePermission =").substringBefore("private val projectionPermission ="),
            activity.substringAfter("Screen sharing permission was not granted").substringBefore("return@registerForActivityResult"),
            activity.substringAfter("if (!startupGate.isCurrent(startupToken))").substringBefore("return@registerForActivityResult"),
            activity.substringAfter("// The provisioned key material leaves memory").substringBefore("startForegroundService(liveIntent)"),
            activity.substringAfter("if (handoffBlock != null)").substringBefore("return@registerForActivityResult"),
            activity.substringAfter("routed.refusal?.let").substringBefore("return@registerForActivityResult"),
            activity.substringAfter("if (!independent && plan == null)").substringBefore("return@registerForActivityResult"),
            activity.substringAfter("private fun requestProjection()").substringBefore("override fun onPostResume()")
        )
        exits.forEachIndexed { index, block ->
            assertTrue("startup exit $index must discard provisioned key material",
                block.contains("provisioned = null"))
        }
        assertFalse("never log the provisioned endpoint", activity.contains("provisioned.toString()"))
        // The gate consults linkage now (default preserves old calls).
        assertTrue(activity.contains("isYouTubeLinked()"))
    }

    @Test
    fun transitionsAndStatsAreBestEffort() {
        val service = src("capture/RtmpBroadcastService.kt")
        assertTrue(service.contains("val result = startup.poll("))
        assertTrue(service.contains("fun pollDirectStatsOnce("))
        // The segment excludes handleDirectExternalCompletion: stopping
        // on a CONFIRMED external end is legitimate (pinned here) — the
        // rule is that transitions and stats polling never stop on their
        // own errors.
        val transitions = service.substringAfter("private fun startDirectLiveVerification(")
            .substringBefore("private fun requestDirectCompleteAsync(")
        assertFalse("transitions must never stop the session", transitions.contains("stopBroadcast("))
        assertTrue(service.contains("recordDiagnostic(DiagnosticEventId.DIRECT_TRANSITION"))
        assertFalse(service.contains("fun fireDirectTransition("))
        // External-end detection rides the SAME combined videos.list
        // response (actualEndTime — quota-optimization task); the
        // dedicated per-cycle lifecycle poll is retired, and the
        // end/missing decision still runs through the policy.
        assertTrue(service.contains("DirectExternalEndPolicy.decide("))
        assertTrue(service.contains("outcome.stats.actualEndMs != null"))
        val stats = service.substringAfter("fun pollDirectStatsOnce(")
            .substringBefore("fun directSpend(")
        assertFalse("stats must never stop the session", stats.contains("stopBroadcast("))
        // Quota guardrail gates every control-plane call.
        assertTrue(service.contains("directSpend(YouTubeDirectApi.COST_TRANSITION)"))
        // Stats spend through the stats-partition guard (captured in
        // the reservation lambda), never the control path. A request keeps
        // its session ledger and unit counter across later session replacement.
        assertTrue(stats.contains("val ownsCurrentSession = directStatsGate.accepts(workerToken)"))
        assertTrue(stats.contains("val sessionLedger = ytLedger"))
        assertTrue(stats.contains("val sessionUnits = directSessionUnits"))
        assertTrue(stats.contains("directStatsSpend(cost, sessionUnits, workerToken)"))
        assertTrue(stats.contains("localReservationRefused"))
        assertTrue(stats.contains("local stats reservation refused"))
        assertFalse("worker teardown is not a quota refusal", stats.contains("local stats quota refusal"))
        assertTrue(service.contains("snapshotDirectSessionUnits()"))
        assertTrue(service.contains("directSessionUnits = java.util.concurrent.atomic.AtomicInteger(0)"))
        val sessionInit = service.substringAfter("recentEncoderFps.begin(sessionToken)")
            .substringBefore("ChatManagerHolder.resetChatCountsIfPresent()")
        val stopOldStatsWorker = sessionInit.indexOf("stopDirectWorker()")
        val replaceStatsUnits = sessionInit.indexOf("directSessionUnits = java.util.concurrent.atomic.AtomicInteger(0)")
        assertTrue("invalidate the previous stats worker before installing a new session counter",
            stopOldStatsWorker >= 0 && replaceStatsUnits > stopOldStatsWorker)
        assertFalse(stats.contains("::directSpend"))
    }

    @Test
    fun compactDashboardIsDismissSafeAndServiceOwned() {
        val overlay = src("overlay/FloatingControlService.kt")
        // One creation site per surface; visibility toggles only.
        assertTrue(overlay.contains("fun createCompact("))
        assertTrue(overlay.contains("fun showCompact()"))
        assertTrue(overlay.contains("fun showPanel()"))
        assertTrue(overlay.contains("fun showBubble()"))
        val creates = "if \\(compact == null\\) createCompact".toRegex().findAll(overlay).count()
        assertTrue("compact created exactly once (found $creates)", creates == 1)
        // Auto-open is once-per-session and respects user hides.
        assertTrue(overlay.contains("fun maybeAutoShowDash()"))
        assertTrue(overlay.contains("dashUserHidden = true"))
        // Hiding/dismissing never stops the stream.
        val dismiss = overlay.substringAfter("fun dismissBubbleByDrag()")
            .substringBefore("fun removeOverlayViews()")
        assertFalse("dismiss must never stop the stream", dismiss.contains("requestStop("))
        // The bubble still reopens something (compact live, panel idle).
        assertTrue(overlay.contains("if (broadcastActive || broadcastStarting) showCompact() else showPanel()"))
    }

    @Test
    fun governorTicksOnTheWatchdogAndNothingElse() {
        val service = src("capture/RtmpBroadcastService.kt")
        val ticks = "tickGovernor\\(".toRegex().findAll(service).count()
        // One definition + one watchdog call site.
        assertTrue("governor ticks only on the watchdog (found $ticks)", ticks == 2)
        assertTrue(service.contains("checkSecondaryStartupBound(SystemClock.elapsedRealtime())"))
        // Proof travels via extras + diagnostics.
        assertTrue(service.contains("if (submitted) \"shared encoder auto "))
        assertTrue(service.contains("if (submitted) recordDiagnostic(DiagnosticEventId.ABR_ADJUSTED"))
        assertTrue(service.contains("asi.evaluateNetwork("))
        assertTrue(service.contains("asi.executeBitrate(SystemClock.elapsedRealtime(), \"shared\", id, clock = { SystemClock.elapsedRealtime() },"))
        assertFalse("the service must not own a second bitrate governor", service.contains("SustainableAbrPolicy()"))
        val coordinator = src("capture/AsiCoordinator.kt")
        val evaluation = coordinator.substringAfter("fun evaluateNetwork(").substringBefore("fun updateNetwork(")
        assertTrue(evaluation.contains("bitratePolicy.update(sample, quality, fps)"))
        assertTrue(evaluation.contains("updateNetwork(now, NetworkInput("))
        val execution = coordinator.substringAfter("fun executeBitrate(").substringBefore("private var previewPolicy")
        assertTrue(execution.contains("command.id != id"))
        assertTrue(execution.contains("recordBitrateResult(completedAt, command.target, succeeded"))
        val acknowledgement = coordinator.substringAfter("fun recordBitrateResult(").substringBefore("fun nextSession(")
        assertTrue(acknowledgement.contains("if (succeeded) bitratePolicy.onCommandSubmitted(now, commanded)"))
    }

    @Test
    fun directReusesTransportAndAuth() {
        val service = src("capture/RtmpBroadcastService.kt")
        val activity = src("MainActivity.kt")
        // No new HTTP stack for the control plane.
        assertTrue(service.contains("UrlConnectionTransport()"))
        assertTrue(activity.contains("UrlConnectionTransport()"))
        assertFalse(service.contains("OkHttpClient"))
        assertFalse(activity.contains("OkHttpClient"))
        // One token source (the shared Play-services supplier).
        assertTrue(service.contains("ChatManagerHolder.directTokens(this).authorizeSilently()"))
        assertTrue(activity.contains("ChatManagerHolder.directTokens(this).authorizeSilently()"))
    }

    @Test
    fun statsVideoIdTravelsFromProvisioningToThePoll() {
        // The explicit video source: provisioned with the endpoint,
        // handed to the service, preferred by the stats poll (the
        // broadcast id stays as the documented shared-ID fallback).
        val provisioning = src("direct/DirectProvisioning.kt")
        assertTrue(provisioning.contains("videoId = broadcast.id"))
        val activity = src("MainActivity.kt")
        assertTrue(
            activity.contains("EXTRA_DIRECT_VIDEO_ID, direct.videoId")
        )
        val service = src("capture/RtmpBroadcastService.kt")
        assertTrue(
            service.contains("directVideoId = intent.getStringExtra(EXTRA_DIRECT_VIDEO_ID)")
        )
        assertTrue(
            service.contains("val videoId = directVideoId?.ifBlank { null } ?: broadcastId")
        )
    }

    @Test
    fun layer2ChatCardsAreWiredBesideStreamControls() {
        // Layer 2 lives next to (never inside) the MGS Stream
        // Controls: own window, policy-driven queue, persisted
        // position, panel handoff on tap, service-owned lifecycle.
        val overlay = src("overlay/FloatingControlService.kt")
        assertTrue(overlay.contains("OverlayChatCardsController(this, wm, type, overlayFlags, clayPalette)"))
        assertTrue(overlay.contains("chatCards?.start()"))
        assertTrue(overlay.contains("chatCards?.destroy()"))
        assertTrue(overlay.contains("fun isPanelVisible()"))
        assertTrue(overlay.contains("fun openPanelFromCards()"))
        val cards = src("overlay/OverlayChatCardsController.kt")
        assertTrue(cards.contains("ChatCardPolicy.visible(cards)"))
        assertTrue(cards.contains("ChatCardPolicy.prune(cards"))
        assertTrue(cards.contains("KEY_X") && cards.contains("KEY_Y"))
        assertTrue(cards.contains("service.openPanelFromCards()"))
    }

    @Test
    fun dashboardCarriesElapsedAndChatBesideStats() {
        // Independent clock + chat lines next to the viewer stats on
        // both dashboard surfaces (Stream page, overlay compact).
        val pages = src("StudioPages.kt")
        assertTrue(pages.contains("formatSessionElapsed(qualityUi.sessionWallStart"))
        assertTrue(
            pages.contains("sessionChatLine(qualityUi.sessionChatYt, qualityUi.sessionChatTw)")
        )
        val overlay = src("overlay/FloatingControlService.kt")
        // The overlay dashboard was redesigned (Part D) from a stacked
        // text panel into ONE horizontal pill. The intent of this pin is
        // unchanged — elapsed time, chat and viewer stats must all be
        // present on the overlay surface — but it now asserts the
        // single-row dashboard's real bindings.
        assertTrue(
            "the overlay must render the single-row dashboard",
            overlay.contains("LiveDashboardView(")
        )
        assertTrue(
            "elapsed/duration must come from the confirmed live start",
            overlay.contains("liveSinceMs")
        )
        assertTrue(
            "chat count must come from the genuine provider counter",
            overlay.contains("totalReceived()")
        )
        assertTrue(
            "viewer stats must be bound from the polled Direct stats",
            overlay.contains("statsConcurrent")
        )
        // The full panel (which owns chat text and the session metrics)
        // must still exist: the redesign replaced the compact surface,
        // not the controls. The session line is now the card's viewer tile
        // (FloatingControlService.createPanel); the dead sessionMiniLine helper
        // was removed with the card redesign.
        assertTrue(overlay.contains("metricWatching = addMetricTile("))
    }
}
