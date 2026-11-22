package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * P0 BGMI stream-continuity regression tests (directive Part A §7).
 *
 * Each numbered test maps one directive scenario. Behavioural seams
 * (recovery driver/policy/router) execute for real with deterministic
 * fakes; lifecycle-ownership properties the JVM cannot instantiate
 * (Activity/Service are Android classes) pin the shipped sources and
 * fail loudly instead of silently passing. Sources resolve under both
 * runners (Gradle module dir vs harness repo root).
 *
 * Proven here: no game/task/app-visibility input exists anywhere near
 * any stop path; short capture gaps never stop; genuine revocation and
 * explicit Stop still terminate everything. NOT proven here (needs the
 * S25 Ultra): actual Android single-app session behaviour on-device.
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
        // The only MediaProjection callbacks in the service are the
        // revocation handler (terminal, honest) — no visibility/resize
        // callback that could mistake a hidden game for a dead session.
        assertFalse(service().contains("onCapturedContentVisibilityChanged"))
        assertFalse(service().contains("onCapturedContentResize"))
    }

    /** Consent is constrained to entire-screen capture on API 34+, where
     * the single-app choice (the stop trigger) exists. Pre-34 keeps the
     * plain intent — entire screen is the only mode there. */
    @Test fun consentConstrainedToEntireScreenOnApi34() {
        val consent = activity()
        assertTrue(consent.contains("MediaProjectionConfig.createConfigForDefaultDisplay()"))
        assertTrue(consent.contains("Build.VERSION_CODES.UPSIDE_DOWN_CAKE"))
        assertTrue(consent.contains("createScreenCaptureIntent()"))
        // The pre-consent copy must stay honest about entire-screen scope.
        assertTrue(consent.contains("entire-screen capture"))
    }

    /** 5+8. A temporary capture-frame gap never stops: ticks with a
     * recent positive bitrate (and any tick before confirmation) route
     * to NONE, far below the 20s stall bound. */
    @Test fun shortCaptureGapNeverStops() {
        val driver = StreamRecoveryDriver(FakeTimer(), FakeRetrier())
        driver.startSession()
        driver.onPositiveBitrate()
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
     * session still stops with the actionable message — the rule is
     * unchanged, only unreachable by a quick game restart. */
    @Test fun genuineStallStillStopsAtTwentySeconds() {
        val driver = StreamRecoveryDriver(FakeTimer(), FakeRetrier())
        driver.startSession()
        driver.onPositiveBitrate()
        assertEquals(
            WatchdogAction.STOP_STALLED,
            driver.onWatchdogTick(
                streamingConfirmed = true, lastPositiveAtMs = 100_000L, nowMs = 120_000L
            )
        )
    }

    /** 6+7. Relaunch/resume needs no app-side recovery: with the
     * projection held by the service (never by the game), frames resume
     * on the existing virtual display. Pins that the service registers
     * exactly the revocation callback and never tears down the video
     * source on anything but the terminal stop paths. */
    @Test fun videoSourceSurvivesAnythingButTerminalStop() {
        // Projection callback registration exists (revocation honored).
        assertTrue(service().contains("mediaProjection.registerCallback(projectionCallback, handler)"))
        // The video source is nulled only inside terminal/restart
        // paths: the startBroadcast restart head, teardown on
        // disconnect, stopBroadcast, onDestroy — never on a frame gap
        // or app-visibility event (no such handler exists, see test 1).
        val nullings = "activeVideoSource = null".toRegex().findAll(service()).count()
        assertTrue("video source teardown sites changed: $nullings", nullings == 4)
    }

    /** 9. Explicit user Stop still releases everything: RTMP stream,
     * audio, projection, foreground state, service. */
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
    }

    /** 10. Genuine MediaProjection revocation still stops safely: the
     * current-session onStop with a live display routes to stop with
     * the honest ended-permission message. */
    @Test fun genuineRevocationStillStops() {
        val router = StreamCallbackRouter(StreamRecoveryDriver(FakeTimer(), FakeRetrier()))
        val token = router.beginSession()
        assertTrue(router.onProjectionStop(token, hasDisplay = true))
        assertTrue(service().contains("stopBroadcast(StreamConnectionPolicy.PROJECTION_ENDED_MESSAGE)"))
    }

    /** 11. RTMP connection failure still recovers or stops by policy —
     * never silently, never via the game path (which does not exist). */
    @Test fun rtmpFailureStillDrivesPolicy() {
        val driver = StreamRecoveryDriver(FakeTimer(), FakeRetrier())
        driver.startSession()
        val effect = driver.onConnectionFailed(
            "broken pipe", stopping = false,
            hasStream = true, hasProjection = true, nowMs = 10_000L
        )
        assertTrue(effect is RecoveryEffect.Publish)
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

    /** 13. Recovery after a temporary interruption still works: a failed
     * socket while capture is held schedules backoff (capture, encoders
     * and projection untouched — socket-only recovery). */
    @Test fun recoveryAfterInterruptionPreservesCapture() {
        val router = StreamCallbackRouter(StreamRecoveryDriver(FakeTimer(), FakeRetrier()))
        val token = router.beginSession()
        // The router passes stopping through; with a live stream and
        // projection the driver must schedule (Publish), not stop.
        val effect = router.onConnectionFailed(
            token, "boom", stopping = false,
            hasStream = true, hasProjection = true, nowMs = 10_000L
        )
        assertTrue(effect is RecoveryEffect.Publish)
    }

    /** Structural backstop for the whole workstream: no source in the
     * capture service, the activity, or the scene source may translate
     * any app/task/game wording into the global stop/release path. */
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
        assertTrue(service().contains("ACTION_STOP -> stopBroadcast()"))
    }
}
