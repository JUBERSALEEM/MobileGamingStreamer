package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * P0-D reauthorization isolation regression tests: the exact
 * capture-interruption / restart failure path.
 *
 * Proven here: the attach sequence is Throwable-total (any throw
 * retreats through failAttach, which touches only just-built
 * resources — the live RTMP session can never die from a reauth);
 * both projection onStop callbacks are crash-isolated; status
 * publishing survives notification faults; the timeout retreats
 * without stopping; multi-episode walks (fail, deny, re-interrupt,
 * retry) stay coherent; both capture modes share one consent site
 * whose result is never read back for scope. Sources resolve under
 * both runners (Gradle module dir vs harness repo root).
 *
 * NOT proven here (needs a device): actual on-device swap/consent
 * behaviour and system-kill survival — see docs/P0_REAUTH_ISOLATION.md.
 */
class StreamReauthIsolationTest {
    private fun source(relativeMainPath: String): String {
        val candidates = listOf(
            File("src/main/$relativeMainPath"),
            File("app/src/main/$relativeMainPath")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError(
                "reauth isolation test cannot find $relativeMainPath; never silently pass"
            )
        return file.readText()
    }

    private fun service(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt")

    private fun activity(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt")

    private fun consent(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/capture/CaptureConsent.kt")

    /** Source segment between two anchors; fails loudly when unresolvable. */
    private fun segment(body: String, from: String, to: String): String {
        val start = body.indexOf(from)
        assertTrue("segment anchor missing: $from", start >= 0)
        val end = body.indexOf(to, start + from.length)
        assertTrue("segment anchor missing: $to", end >= 0)
        return body.substring(start, end)
    }

    private class FakeTimer : RecoveryTimer {
        override fun schedule(delayMs: Long) = Unit
        override fun cancel() = Unit
    }

    private class FakeRetrier : SocketRetrier {
        override fun reTry(reason: String): Boolean = true
    }

    /** Mixed torture walk: fail, deny, re-interrupt mid-recovery, retry —
     * every step lands on the honest phase and the walk ends ACTIVE. */
    @Test fun tortureWalkAcrossEpisodesStaysCoherent() {
        var state = CaptureSessionState(CapturePhase.ACTIVE)
        // Episode 1: interrupt, attach throws, timeout-class retreat.
        state = CaptureSessionPolicy.onProjectionStopped(state)
        assertEquals(CapturePhase.TEMPORARILY_UNAVAILABLE, state.phase)
        state = CaptureSessionPolicy.onReauthStarted(state)
        assertEquals(CapturePhase.RECOVERING, state.phase)
        state = CaptureSessionPolicy.onReauthFailed(state)
        assertEquals(CapturePhase.REAUTHORIZATION_REQUIRED, state.phase)
        // Episode 2: user retries, denies the consent activity.
        state = CaptureSessionPolicy.onReauthRequested(state)
        assertEquals(CapturePhase.REQUESTING_PERMISSION, state.phase)
        state = CaptureSessionPolicy.onConsentDenied(state)
        assertEquals(CapturePhase.REAUTHORIZATION_REQUIRED, state.phase)
        // Episode 3: grant races a second interruption mid-recovery.
        state = CaptureSessionPolicy.onReauthStarted(state)
        assertEquals(CapturePhase.RECOVERING, state.phase)
        state = CaptureSessionPolicy.onProjectionStopped(state)
        assertEquals(CapturePhase.TEMPORARILY_UNAVAILABLE, state.phase)
        state = CaptureSessionPolicy.onReauthStarted(state)
        state = CaptureSessionPolicy.onFramesResumed(state)
        assertEquals(CapturePhase.ACTIVE, state.phase)
    }

    /** Start and attach projection callbacks share the retained session
     * token (no beginSession between): both route to interrupt, and a
     * stale token from a dead session routes nowhere. */
    @Test fun routerRoutesBothProjectionCallbacksOnRetainedToken() {
        val router = StreamCallbackRouter(StreamRecoveryDriver(FakeTimer(), FakeRetrier()))
        val token = router.beginSession()
        assertTrue(router.onProjectionStop(token, hasDisplay = true))
        assertTrue(router.onProjectionStop(token, hasDisplay = true))
        assertFalse(router.onProjectionStop(token - 1, hasDisplay = true))
        assertFalse(router.onProjectionStop(token, hasDisplay = false))
    }

    /** The attach sequence funnels EVERY throw (even an Error) to
     * failAttach: the outer Throwable boundary is present and loud. */
    @Test fun attachSequenceIsThrowableTotal() {
        val attach = segment(service(), "private fun attachCapture(", "private fun failAttach(")
        assertTrue(attach.contains("catch (error: Throwable)"))
        assertTrue(attach.contains("capture attach failed unexpectedly; broadcast retained"))
        assertTrue(attach.contains("failAttach("))
        assertTrue(attach.contains("capture attach cleanup failed"))
    }

    /** The outer boundary cleans up exactly the just-built resources:
     * each is tracked at the commit point that creates it. */
    @Test fun attachTracksJustBuiltResourcesForCleanup() {
        val attach = segment(service(), "private fun attachCapture(", "private fun failAttach(")
        assertTrue(attach.contains("builtProjection = newProjection"))
        assertTrue(attach.contains("builtVideo = newVideo"))
        assertTrue(attach.contains("builtCallback = projectionCallback"))
        assertTrue(attach.contains("builtProjection, builtVideo, builtCallback"))
    }

    /** failAttach touches only just-built resources: no stop, no
     * session teardown, no display release, no new session. */
    @Test fun failAttachReleasesOnlyJustBuiltResourcesTotal() {
        val fail = segment(service(), "private fun failAttach(", "private fun denyCaptureReauth()")
        assertTrue(fail.contains("unregisterCallback"))
        assertTrue(fail.contains("newProjection.stop()"))
        assertTrue(fail.contains("newVideo.release()"))
        assertTrue(fail.contains("CaptureSessionPolicy.onReauthFailed(captureState)"))
        assertFalse(fail.contains("stopBroadcast"))
        assertFalse(fail.contains("stopSelf"))
        assertFalse(fail.contains("beginSession"))
        assertFalse(fail.contains("display = null"))
        assertFalse(fail.contains("stopForeground"))
    }

    /** Both projection onStop callbacks (start + attach) isolate
     * capture-death handling: four crash-isolation sites across initial and reauthorized routes. */
    @Test fun projectionStopCallbacksAreCrashIsolated() {
        val body = service()
        val count = "capture stop handling failed; broadcast retained".toRegex().findAll(body).count()
        assertEquals(4, count)
    }

    /** Status publishing survives notification Binder faults: the
     * notify call is isolated, so every interruption/attach/denial/
     * timeout line publishes (or degrades) without throwing. */
    @Test fun statusPublishIsolatesNotificationFaults() {
        val update = segment(service(), "private fun update(", "private fun publishState")
        assertTrue(update.contains("notifications.notify"))
        assertTrue(update.contains("status notification update failed"))
    }

    /** interruptCapture releases capture resources only: no stop, no
     * session teardown, no source release (the library swaps it). */
    @Test fun interruptReleasesCaptureOnlyTotal() {
        val interrupt = segment(service(), "private fun interruptCapture()", "private fun attachDualCapture(")
        assertTrue(interrupt.contains("releaseProjection()"))
        assertTrue(interrupt.contains("CaptureSessionPolicy.onProjectionStopped(captureState)"))
        assertFalse(interrupt.contains("stopBroadcast"))
        assertFalse(interrupt.contains("stopSelf"))
        assertFalse(interrupt.contains("beginSession("))
        assertFalse(interrupt.contains(".release()"))
    }

    /** The 25 s reauth bound retreats the phase; it never stops the
     * broadcast, the service, or the session. */
    @Test fun reauthTimeoutRetreatsNeverStops() {
        val body = service()
        val start = body.indexOf("private val reauthTimeout")
        assertTrue(start >= 0)
        val endMark = "update(CaptureSessionPolicy.CAPTURE_REAUTH_FAILED_MESSAGE)"
        val end = body.indexOf(endMark, start)
        assertTrue(end >= 0)
        val timeout = body.substring(start, end + endMark.length)
        assertTrue(timeout.contains("CaptureSessionPolicy.onReauthFailed(captureState)"))
        assertTrue(timeout.contains("CapturePhase.RECOVERING"))
        assertFalse(timeout.contains("stopBroadcast"))
        assertFalse(timeout.contains("stopSelf"))
        assertFalse(timeout.contains("display = null"))
    }

    /** The consent result is passed through, never inspected for scope:
     * Android exposes no mode-query API, so no read-back exists. */
    @Test fun consentResultModeIsNeverReadBack() {
        val handler = segment(activity(), "private val projectionPermission", "override fun onCreate")
        assertTrue(handler.contains("requestCaptureReauthForAttempt(this, result.resultCode, data, attempt)"))
        assertFalse(handler.contains("data.get"))
        assertFalse(handler.contains("resultData mode"))
    }

    /** Share One App and Share Entire Screen share one consent site
     * (initial start and every reauthorization alike). */
    @Test fun bothModesShareOneConsentSite() {
        val consentBody = consent()
        assertTrue(consentBody.contains("createConfigForUserChoice()"))
        assertTrue(consentBody.contains("createScreenCaptureIntent()"))
        val sites = "CaptureConsent\\.consentIntent\\(".toRegex().findAll(activity()).count()
        assertEquals(1, sites)
    }

    /** Service destruction during an interruption still resets the
     * capture phase, releases the session, and publishes terminally —
     * no stuck RECOVERING, no orphaned projection. */
    @Test fun serviceDestructionDuringInterruptionResetsCapture() {
        val destroy = segment(service(), "override fun onDestroy()", "private fun recordDiagnostic")
        assertTrue(destroy.contains("callbackRouter.invalidate()"))
        assertTrue(destroy.contains("CaptureSessionPolicy.onStopped(captureState)"))
        assertTrue(destroy.contains("display?.release()"))
        assertTrue(destroy.contains("releaseProjection()"))
        assertTrue(destroy.contains("publishState(false, destroyMessage, 0L)"))
        assertTrue("destruction must preserve startup failure evidence", destroy.contains("\"ERROR\" -> currentMessage"))
    }
}
