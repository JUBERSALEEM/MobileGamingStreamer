package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** K8 push-live policy: status, guard, vocabulary, sole sender. */
class SceneLiveApplyTest {
    @Test fun statusNotLiveWhenNotBroadcasting() {
        assertEquals(
            LiveApplyStatus.NOT_LIVE,
            SceneLiveApply.statusFor(false, true, "staged", "live")
        )
        assertEquals(
            LiveApplyStatus.NOT_LIVE,
            SceneLiveApply.statusFor(false, false, "staged", "live")
        )
        assertNull(SceneLiveApply.pillLabel(LiveApplyStatus.NOT_LIVE))
        assertFalse(SceneLiveApply.canPush(LiveApplyStatus.NOT_LIVE))
    }

    @Test fun statusNotLiveWhenSceneInactive() {
        assertEquals(
            LiveApplyStatus.NOT_LIVE,
            SceneLiveApply.statusFor(true, false, "staged", "live")
        )
    }

    @Test fun statusInSyncWhenEncodingsMatch() {
        assertEquals(
            LiveApplyStatus.IN_SYNC,
            SceneLiveApply.statusFor(true, true, "same", "same")
        )
        // Nothing streamable on either side: nothing pending.
        assertEquals(
            LiveApplyStatus.IN_SYNC,
            SceneLiveApply.statusFor(true, true, null, null)
        )
        assertEquals("LIVE", SceneLiveApply.pillLabel(LiveApplyStatus.IN_SYNC))
        assertFalse(SceneLiveApply.canPush(LiveApplyStatus.IN_SYNC))
    }

    @Test fun statusStagedWhenStagedDiffers() {
        assertEquals(
            LiveApplyStatus.STAGED,
            SceneLiveApply.statusFor(true, true, "staged-v2", "live-v1")
        )
        assertEquals(
            LiveApplyStatus.STAGED,
            SceneLiveApply.statusFor(true, true, "staged", null)
        )
        assertEquals("STAGED", SceneLiveApply.pillLabel(LiveApplyStatus.STAGED))
        assertTrue(SceneLiveApply.canPush(LiveApplyStatus.STAGED))
    }

    @Test fun statusStagedInvalidKeepsLastGood() {
        // Staged edits with zero streamable layers: the push must
        // stay disarmed so the last-good stream keeps rendering.
        assertEquals(
            LiveApplyStatus.STAGED_INVALID,
            SceneLiveApply.statusFor(true, true, null, "live-v1")
        )
        assertEquals("INVALID", SceneLiveApply.pillLabel(LiveApplyStatus.STAGED_INVALID))
        assertFalse(SceneLiveApply.canPush(LiveApplyStatus.STAGED_INVALID))
        assertNull(SceneLiveApply.pushEncoding(null, LiveApplyStatus.STAGED_INVALID))
    }

    @Test fun pushGuardAdmitsOnlyStaged() {
        assertEquals("v2", SceneLiveApply.pushEncoding("v2", LiveApplyStatus.STAGED))
        assertNull(SceneLiveApply.pushEncoding("v2", LiveApplyStatus.IN_SYNC))
        assertNull(SceneLiveApply.pushEncoding("v2", LiveApplyStatus.NOT_LIVE))
        assertNull(SceneLiveApply.pushEncoding(null, LiveApplyStatus.STAGED))
    }

    @Test fun statusAppliedWhilePushedBytesStillStaged() {
        // R9: the ack names the cause — your push is what's live.
        // Sticky until the next edit, then plain STAGED again.
        assertEquals(
            LiveApplyStatus.APPLIED,
            SceneLiveApply.statusFor(true, true, "v2", "v2", DeliveryOutcome.APPLIED, "v2")
        )
        assertEquals("APPLIED", SceneLiveApply.pillLabel(LiveApplyStatus.APPLIED))
        assertFalse(SceneLiveApply.canPush(LiveApplyStatus.APPLIED))
        assertNull(SceneLiveApply.pushEncoding("v2", LiveApplyStatus.APPLIED))
        assertEquals(
            LiveApplyStatus.STAGED,
            SceneLiveApply.statusFor(true, true, "v3", "v2", DeliveryOutcome.APPLIED, "v2")
        )
    }

    @Test fun statusFailedKeepsLastGoodAndRearms() {
        // R9: the confirmed encoding is untouched (live-v1 still the
        // truth) and the same bytes can retry.
        assertEquals(
            LiveApplyStatus.FAILED,
            SceneLiveApply.statusFor(true, true, "v2", "v1", DeliveryOutcome.FAILED, "v2")
        )
        assertEquals("FAILED", SceneLiveApply.pillLabel(LiveApplyStatus.FAILED))
        assertTrue(SceneLiveApply.canPush(LiveApplyStatus.FAILED))
        assertEquals("v2", SceneLiveApply.pushEncoding("v2", LiveApplyStatus.FAILED))
        // Editing after a failure forgets the outcome (fresh STAGED).
        assertEquals(
            LiveApplyStatus.STAGED,
            SceneLiveApply.statusFor(true, true, "v3", "v1", DeliveryOutcome.FAILED, "v2")
        )
        // A stale failure scoped to bytes that are live anyway is not FAILED.
        assertEquals(
            LiveApplyStatus.IN_SYNC,
            SceneLiveApply.statusFor(true, true, "v1", "v1", DeliveryOutcome.FAILED, "v1")
        )
    }

    @Test fun pushDisarmsWhileInFlight() {
        assertFalse(SceneLiveApply.canPush(LiveApplyStatus.STAGED, pushInFlight = true))
        assertFalse(SceneLiveApply.canPush(LiveApplyStatus.FAILED, pushInFlight = true))
        assertTrue(SceneLiveApply.canPush(LiveApplyStatus.STAGED, pushInFlight = false))
    }

    @Test fun stagedPushHasASoleSender() {
        // K8: staged edits reach the service only through
        // applyStagedSceneToLive (the H8 switch path is the only
        // other sender); the push transmits the baked delivery
        // encoding and nothing else — controls never in output.
        val activity = activitySource()
        assertTrue(activity.contains("private fun applyStagedSceneToLive("))
        assertEquals(2, Regex("requestSceneUpdate\\(").findAll(activity).count())
        val start = activity.indexOf("private fun applyStagedSceneToLive(")
        val end = activity.indexOf("\n    private fun ", start + 1)
        val fn = if (end < 0) activity.substring(start) else activity.substring(start, end)
        assertTrue(fn.contains("activeSceneEncoding("))
        assertTrue(fn.contains("SceneLiveApply.statusFor("))
        assertTrue(fn.contains("requestSceneUpdate("))
    }

    private fun activitySource(): String {
        val candidates = listOf(
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt"),
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("live-apply structure test cannot find MainActivity.kt")
        return file.readText()
    }
}
