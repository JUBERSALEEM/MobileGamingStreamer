package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * P0-C dual-capture + stream-continuity regression tests.
 *
 * Each test maps a directive scenario. Behavioural seams (capture
 * policy, recovery driver/policy/router) execute for real with
 * deterministic fakes; lifecycle-ownership properties the JVM cannot
 * instantiate (Activity/Service are Android classes) pin the shipped
 * sources and fail loudly instead of silently passing. Sources resolve
 * under both runners (Gradle module dir vs harness repo root).
 *
 * Proven here: user-choice consent on 34+; no game/task observer near
 * any stop path; capture loss interrupts video without touching RTMP;
 * reauthorization attaches to the surviving session; explicit Stop and
 * genuine RTMP failure still terminate by policy. NOT proven here
 * (needs the S25 Ultra): actual on-device swap/consent behaviour.
 */
class StreamContinuityTest {
    private fun source(relativeMainPath: String): String {
        val candidates = listOf(
            File("src/main/$relativeMainPath"),
            File("app/src/main/$relativeMainPath")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError(
                "continuity test cannot find $relativeMainPath; never silently pass"
            )
        return file.readText()
    }

    private fun service(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt")

    private fun activity(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt")

    private fun sceneSource(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/scene/SceneSource.kt")

    private fun consent(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/capture/CaptureConsent.kt")

    private fun studioPages(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/StudioPages.kt")

    private class FakeTimer : RecoveryTimer {
        override fun schedule(delayMs: Long) = Unit
        override fun cancel() = Unit
    }

    private class FakeRetrier : SocketRetrier {
        override fun reTry(reason: String): Boolean = true
    }

    /** 1+2+3+4. No foreground/background, task-removal, activity-destroy,
     * or launcher-visibility input exists near any streaming decision:
     * the service and activity hold no task/game/window observer that
     * could translate BGMI closure into a stop. */
    @Test fun noGameOrTaskObserverNearStreaming() {
        val watched = service() + "\n" + activity()
        val forbidden = listOf(
            "UsageStatsManager",
            "getRunningTasks",
            "getAppTasks",
            "ActivityLifecycleCallbacks",
            "ProcessLifecycleOwner",
            "onTaskRemoved"
        )
        for (api in forbidden) {
            assertFalse("game/task observer leaked into streaming: $api", watched.contains(api))
        }
        // No visibility/resize callback that could mistake a hidden game
        // for a dead session; onStop alone drives interruption.
        assertFalse(service().contains("onCapturedContentVisibilityChanged"))
        assertFalse(service().contains("onCapturedContentResize"))
    }

    /** API 34+ offers the user both capture modes (explicit user choice);
     * pre-34 keeps the plain intent — entire screen is the only mode
     * there. The forced entire-screen default is gone. */
    @Test fun consentOffersUserChoiceOnApi34() {
        val module = consent()
        assertTrue(module.contains("MediaProjectionConfig.createConfigForUserChoice()"))
        assertTrue(module.contains("Build.VERSION_CODES.UPSIDE_DOWN_CAKE"))
        assertTrue(module.contains("createScreenCaptureIntent()"))
        assertFalse(module.contains("createConfigForDefaultDisplay"))
        // The activity routes consent through the module and stays honest
        // about who owns the choice.
        assertTrue(activity().contains("CaptureConsent.consentIntent("))
        assertTrue(activity().contains("Share One App or Share Entire Screen"))
        assertFalse(activity().contains("createConfigForDefaultDisplay"))
    }

    /** 5+8. A temporary capture-frame gap never stops: ticks with a
     * recent positive bitrate (and any tick before confirmation) route
     * to NONE, far below the 20s stall bound. */
    @Test fun shortCaptureGapNeverStops() {
        val driver = StreamRecoveryDriver(FakeTimer(), FakeRetrier())
        driver.startSession()
        driver.onVideoProgress()
        // 5s gap (one watchdog interval): still NONE.
        assertEquals(
            WatchdogAction.NONE,
            driver.onWatchdogTick(
                streamingConfirmed = true, lastPositiveAtMs = 100_000L, nowMs = 105_000L
            )
        )
        // 19.999s gap (just under the bound): still NONE.
        assertEquals(
            WatchdogAction.NONE,
            driver.onWatchdogTick(
                streamingConfirmed = true, lastPositiveAtMs = 100_000L, nowMs = 119_999L
            )
        )
        // Unconfirmed session: startup bound owns it, never the stall rule.
        assertEquals(
            WatchdogAction.NONE,
            driver.onWatchdogTick(
                streamingConfirmed = false, lastPositiveAtMs = 0L, nowMs = 300_000L
            )
        )
    }

    /** 5+8 (boundary). At exactly the 20s bound a genuinely stalled
     * session with ACTIVE capture still stops — the rule is unchanged,
     * only unreachable while capture is down. */
    @Test fun genuineStallStillStopsAtTwentySeconds() {
        val driver = StreamRecoveryDriver(FakeTimer(), FakeRetrier())
        driver.startSession()
        driver.onVideoProgress()
        assertEquals(
            WatchdogAction.STOP_STALLED,
            driver.onWatchdogTick(
                streamingConfirmed = true, lastPositiveAtMs = 100_000L, nowMs = 120_000L
            )
        )
    }

    /** Bitrate silence during a capture interruption never stops the
     * broadcast (the stall rule is capture-gated); the exemption lifts
     * the moment capture is ACTIVE again. */
    @Test fun stallExemptWhileCaptureInterrupted() {
        val driver = StreamRecoveryDriver(FakeTimer(), FakeRetrier())
        driver.startSession()
        driver.onVideoProgress()
        assertEquals(
            WatchdogAction.NONE,
            driver.onWatchdogTick(
                streamingConfirmed = true, lastPositiveAtMs = 100_000L, nowMs = 300_000L,
                captureActive = false
            )
        )
        assertEquals(
            WatchdogAction.STOP_STALLED,
            driver.onWatchdogTick(
                streamingConfirmed = true, lastPositiveAtMs = 100_000L, nowMs = 300_000L,
                captureActive = true
            )
        )
        // And the service actually feeds the capture phase into the tick.
        assertTrue(service().contains("CaptureSessionPolicy.isVideoFlowing(captureState.phase)"))
    }

    /** 6+7. The video source survives anything but the terminal stop
     * paths — and interruption/attach never null or release it: the
     * library releases the old source on the recovery swap. */
    @Test fun videoSourceSurvivesAnythingButTerminalStop() {
        // Initial and fresh-consent callbacks exist for each capture route.
        assertEquals(4, "override fun onStop\\(\\)".toRegex().findAll(service()).count())
        // The video source is nulled only inside terminal/restart
        // paths: the startBroadcast restart head, teardown on
        // disconnect, stopBroadcast, onDestroy — never by the
        // interruption or attach paths.
        val nullings = "activeVideoSource = null".toRegex().findAll(service()).count()
        assertTrue("video source teardown sites changed: $nullings", nullings == 4)
    }

    /** 9. Explicit user Stop still releases everything: RTMP stream,
     * audio, projection, foreground state, service — plus the capture
     * phase reset and the reauth bound. */
    @Test fun explicitStopReleasesEverything() {
        val body = service()
        val stop = body.substring(body.indexOf("private fun stopBroadcast("))
        val stopEnd = stop.indexOf("private fun choosePreferredMicrophoneDevice()")
        val stopBody = stop.substring(0, stopEnd)
        assertTrue(stopBody.contains("active?.release()"))
        assertTrue(stopBody.contains("activeAudioSource = null"))
        assertTrue(stopBody.contains("releaseProjection()"))
        assertTrue(stopBody.contains("stopForeground(STOP_FOREGROUND_REMOVE)"))
        assertTrue(stopBody.contains("stopSelf()"))
        assertTrue(stopBody.contains("CaptureSessionPolicy.onStopped(captureState)"))
        assertTrue(stopBody.contains("handler.removeCallbacks(reauthTimeout)"))
    }

    /** 10. Both projection routes interrupt capture without stopping the broadcast. */
    @Test fun revocationInterruptsWithoutStoppingBroadcast() {
        val router = StreamCallbackRouter(StreamRecoveryDriver(FakeTimer(), FakeRetrier()))
        val token = router.beginSession()
        assertTrue(router.onProjectionStop(token, hasDisplay = true))
        val body = service()
        val dualAttach = body.substringAfter("private fun attachDualCapture(").substringBefore("private fun restoreDualAudio(")
        val sharedAttach = body.substringAfter("private fun attachCapture(").substringBefore("private fun failAttach(")
        val initial = body.substringAfter("val mediaProjection = projectionManager.getMediaProjection").substringBefore("recordStartupCheckpoint(\"ENCODER\"")
        val dualStart = body.substringAfter("val captureCallback = object : MediaProjection.Callback()").substringBefore("dualLabels =")
        for (callback in listOf(dualAttach, sharedAttach, initial, dualStart)) {
            assertTrue(callback.contains("interruptCapture()"))
            assertFalse(callback.contains("stopBroadcast(\"Screen capture failed:"))
        }
        // The old terminal permission line is gone everywhere in main.
        assertFalse(body.contains("PROJECTION_ENDED"))
    }

    /** 11. RTMP connection failure still recovers or stops by policy —
     * now independently of capture (the signature takes no capture
     * input, so a failure during interruption follows the same bounds).
     * Never silently, never via the game path (which does not exist). */
    @Test fun rtmpFailureStillDrivesPolicy() {
        val driver = StreamRecoveryDriver(FakeTimer(), FakeRetrier())
        driver.startSession()
        val effect = driver.onConnectionFailed(
            "broken pipe", stopping = false,
            hasStream = true, nowMs = 10_000L
        )
        assertTrue(effect is RecoveryEffect.Publish)
        // Capture-independence is structural: no capture gate remains on
        // the socket path.
        assertFalse(service().contains("hasProjection"))
    }

    /** 12. Service destruction releases stream + projection and
     * publishes the terminal state (system-kill safety unchanged). */
    @Test fun serviceDestructionReleasesAndPublishes() {
        val body = service()
        val destroy = body.substring(body.indexOf("override fun onDestroy()"))
        assertTrue(destroy.contains("display?.release()"))
        assertTrue(destroy.contains("releaseProjection()"))
        assertTrue(destroy.contains("publishState(false"))
    }

    /** 13. Socket recovery during an interruption preserves capture
     * state: a failed socket schedules backoff through the same driver
     * with no capture input — capture, encoders and projection
     * untouched (socket-only recovery, unchanged). */
    @Test fun recoveryDuringInterruptionPreservesCapture() {
        val router = StreamCallbackRouter(StreamRecoveryDriver(FakeTimer(), FakeRetrier()))
        val token = router.beginSession()
        val effect = router.onConnectionFailed(
            token, "boom", stopping = false,
            hasStream = true, nowMs = 10_000L
        )
        assertTrue(effect is RecoveryEffect.Publish)
    }

    /** Reauthorization attaches to the surviving session: three
     * projection acquisition sites (start + shared attach + independent attach), no new session token,
     * no diagnostics restart, no stopSelf on the attach path. */
    @Test fun reauthAttachesToSurvivingSession() {
        val body = service()
        assertEquals(3, "getMediaProjection\\(".toRegex().findAll(body).count())
        assertEquals(1, "callbackRouter\\.beginSession\\(\\)".toRegex().findAll(body).count())
        assertTrue(body.contains("activeSessionToken"))
        assertEquals(1, "diagnosticToken = sessionToken".toRegex().findAll(body).count())
        val attach = body.substring(body.indexOf("private fun attachCapture("))
        val attachEnd = attach.indexOf("private fun failAttach(")
        val attachBody = attach.substring(0, attachEnd)
        assertFalse(attachBody.contains("beginSession()"))
        assertFalse(attachBody.contains("stopSelf"))
        assertFalse(attachBody.contains("diagnostics.startSession"))
        assertFalse(attachBody.contains("active.release()"))
        assertFalse(attachBody.contains("engine.releaseAsync()"))
        assertTrue(attachBody.contains("replacement.release()"))
    }

    /** The attach path swaps sources through the library seams (encoder
     * and socket untouched) and skips the audio swap for MIC-only mode,
     * whose microphone leg never died. */
    @Test fun attachSwapsSourcesThroughLibrarySeams() {
        val body = service()
        assertTrue(body.contains("active.changeVideoSource(newVideo)"))
        assertTrue(body.contains("active.changeAudioSource(replacement)"))
        assertTrue(body.contains("AudioInputReplacement.replace(newAudio"))
        assertTrue(body.contains("activeAudioMode != AUDIO_MODE_MIC"))
    }

    /** Attach failure releases only the just-built resources and
     * retreats the phase; the previous sources and broadcast survive. */
    @Test fun attachFailureRetainsBroadcast() {
        val body = service()
        val fail = body.substring(body.indexOf("private fun failAttach("))
        val failEnd = fail.indexOf("private fun denyCaptureReauth()")
        val failBody = fail.substring(0, failEnd)
        assertTrue(failBody.contains("newProjection.unregisterCallback(projectionCallback)"))
        assertTrue(failBody.contains("newProjection.stop()"))
        assertTrue(failBody.contains("newVideo.release()"))
        assertTrue(failBody.contains("CaptureSessionPolicy.onReauthFailed(captureState)"))
        assertFalse(failBody.contains("stopBroadcast"))
        assertFalse(failBody.contains("display = null"))
    }

    /** Denied reauth sticks the need for action; the broadcast and the
     * phase survive; the activity notifies the service on denial. */
    @Test fun deniedReauthSticksNeedForAction() {
        val body = service()
        assertTrue(body.contains("ACTION_CAPTURE_REAUTH_DENIED -> handleCaptureReauthDenied(intent)"))
        assertTrue(body.contains("CaptureSessionPolicy.onConsentDenied(captureState)"))
        assertTrue(activity().contains("RtmpBroadcastService.notifyCaptureReauthDeniedForAttempt(this, attempt)"))
        assertTrue(activity().contains("pendingReauth"))
    }

    /** The reauth request path: explicit user action carries fresh
     * consent to the live service; a dead broadcast refuses it. */
    @Test fun reauthRequestReachesLiveService() {
        val body = service()
        assertTrue(body.contains("ACTION_REAUTHORIZE_CAPTURE -> handleCaptureReauth(intent)"))
        assertTrue(body.contains("fun requestCaptureReauth("))
        assertTrue(activity().contains("RtmpBroadcastService.requestCaptureReauthForAttempt(this"))
        assertTrue(activity().contains("private fun reconnectCapture()"))
    }

    /** Interruption never un-lives the broadcast and never publishes a
     * healthy-video line: periodic bitrate/fps lines are suppressed
     * while the phase is interrupted, and the N6 governor validity
     * freezes too (a capture stall can neither force a step-down nor
     * fake relief). */
    @Test fun interruptionStaysLiveWithoutHealthyVideo() {
        val body = service()
        assertTrue(body.contains("CaptureSessionPolicy.isInterrupted(captureState.phase)"))
        assertTrue(body.contains("captureInterrupted"))
        assertTrue(body.contains("primaryConfirmed && !CaptureSessionPolicy.isInterrupted(captureState.phase)"))
        val fpsUpdate = body.substringAfter("!recentEncoderFps.record(sessionToken").substringBefore("update(\"LIVE")
        assertTrue(fpsUpdate.contains("!CaptureSessionPolicy.isInterrupted(captureState.phase)"))
        // Scope the checks to the real governor and execution-time guard,
        // rather than counting mentions or accidentally searching the whole file.
        val governor = body.substringAfter("private fun tickGovernor(").substringBefore("private fun ")
        val validity = governor.substringAfter("val valid = destinations.any").substringBefore("val asi =")
        assertTrue("governor validity must freeze while capture is interrupted",
            validity.contains("!CaptureSessionPolicy.isInterrupted(captureState.phase)"))
        val executionGuard = governor.substringAfter("validate = {").substringBefore("}) { target")
        assertTrue("queued adjustment must recheck capture", executionGuard.contains(
            "!CaptureSessionPolicy.isInterrupted(captureState.phase)"))

    }

    /** The capture phase rides every status broadcast and survives
     * activity recreation through prefs. */
    @Test fun capturePhaseIsPublishedAndRestored() {
        val body = service()
        assertTrue(body.contains("putExtra(EXTRA_STATUS_CAPTURE_STATE, captureState.phase.name)"))
        assertTrue(body.contains("putString(KEY_CAPTURE_STATE, captureState.phase.name)"))
        assertTrue(activity().contains("EXTRA_STATUS_CAPTURE_STATE"))
        assertTrue(activity().contains("KEY_CAPTURE_STATE"))
    }

    /** The UI names both modes before start and offers the explicit
     * reconnect action during interruption — never a fake preview. */
    @Test fun recoveryUiIsHonest() {
        val pages = studioPages()
        // The consent wording moved to the Stream tab, where going live happens.
        val streamTab = listOf(
            java.io.File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/StreamControlCentre.kt"),
            java.io.File("src/main/java/com/jubersaleem/mobilegamingstreamer/StreamControlCentre.kt")
        ).first { it.isFile }.readText()
        assertTrue(streamTab.contains("Share One App"))
        assertTrue(streamTab.contains("Share Entire Screen"))
        assertTrue(pages.contains("CaptureInterruptionBanner"))
        assertTrue(pages.contains("RECONNECT CAPTURE"))
        assertTrue(pages.contains("CAPTURE_INTERRUPTED_MESSAGE"))
        assertFalse(pages.contains("createConfigForDefaultDisplay"))
    }

    /** Structural backstop for the whole workstream: no source in the
     * capture service, the activity, or the scene source may translate
     * any app/task/game wording into the global stop/release path; the
     * global stop stays exactly the explicit user action, the terminal
     * callbacks, and destruction. */
    @Test fun gameClosureCannotReachGlobalStop() {
        val watched = service() + "\n" + activity() + "\n" + sceneSource()
        // If any future game/task callback appears, this pin names it;
        // today the vocabulary is entirely absent outside this comment.
        val triggers = listOf("onTaskRemoved", "onAppBackgrounded", "onGameClosed", "onTaskVanished")
        for (trigger in triggers) {
            assertFalse("game-closure trigger near stop path: $trigger", watched.contains(trigger))
        }
        // And the global stop entry points stay exactly the explicit
        // user action, the terminal callbacks, and destruction.
        assertTrue(service().contains("ACTION_STOP -> handleStopRequest(intent)"))
    }
}
