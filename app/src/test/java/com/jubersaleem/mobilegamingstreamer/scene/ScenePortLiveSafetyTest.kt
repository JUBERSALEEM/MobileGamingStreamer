package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Port guardrails around the EXISTING apply/switch authority, not a new one. */
class ScenePortLiveSafetyTest {
    @Test fun stagedEditFailureRetryAndConfirmationKeepExplicitTakeSemantics() {
        val scene = SceneConfigCodec.defaultScene()
        val live = SceneConfigCodec.encodeScene(scene)
        val staged = SceneConfigCodec.encodeScene(scene.copy(name = "Edited draft"))
        val initial = SceneLiveApply.statusFor(true, true, staged, live)
        assertEquals(LiveApplyStatus.STAGED, initial)
        assertTrue(SceneLiveApply.canPush(initial))
        assertFalse(SceneLiveApply.canPush(initial, pushInFlight = true))
        assertEquals(SwitchAction.IN_PLACE,
            SceneSwitchPlanner.resolve(SwitchCurrent.SceneConfig(live), staged))
        val failed = SceneLiveApply.statusFor(true, true, staged, live, DeliveryOutcome.FAILED, staged)
        assertEquals(LiveApplyStatus.FAILED, failed)
        assertTrue(SceneLiveApply.canPush(failed))
        assertEquals(staged, SceneLiveApply.pushEncoding(staged, failed))
        val confirmed = SceneLiveApply.statusFor(true, true, staged, staged, DeliveryOutcome.APPLIED, staged)
        assertEquals(LiveApplyStatus.APPLIED, confirmed)
        assertFalse(SceneLiveApply.canPush(confirmed))
        assertEquals(SwitchAction.NOOP,
            SceneSwitchPlanner.resolve(SwitchCurrent.SceneConfig(staged), staged))
    }

    @Test fun invalidDraftAndInactiveEditorCannotPushOverProgramme() {
        val live = SceneConfigCodec.encodeScene(SceneConfigCodec.defaultScene())
        val invalid = SceneLiveApply.statusFor(true, true, null, live)
        assertEquals(LiveApplyStatus.STAGED_INVALID, invalid)
        assertFalse(SceneLiveApply.canPush(invalid))
        assertNull(SceneLiveApply.pushEncoding(null, invalid))
        assertFalse(SceneLiveApply.canPush(SceneLiveApply.statusFor(true, false, "draft", live)))
    }

    @Test fun readOnlyGeometryAdaptationDoesNotRewriteSceneBytesOrWidgets() {
        val original = SceneConfigCodec.defaultScene()
        val before = SceneConfigCodec.encodeScene(original)
        val quad = floatArrayOf(10f, 100f, 210f, 100f, 10f, 20f, 210f, 20f)
        assertNotNull(LegacyScenePlanAdapter.fromRestingQuad("fixture", NormalizedSceneKind.TEXT,
            quad, 1920, 1080))
        assertEquals(before, SceneConfigCodec.encodeScene(original))
        assertEquals(setOf("TEXT", "IMAGE", "CLOCK", "TIMER", "VIDEO", "VIEWERS", "STATUS"),
            SceneLayerKind.values().map { it.name }.toSet())
    }

    @Test fun releasedControllerCannotBeRestartedByLateWork() {
        val controller = SceneCompositorController()
        assertTrue(controller.requestStart())
        assertTrue(controller.isAcceptingFrames)
        assertTrue(controller.requestRelease())
        assertFalse(controller.isAcceptingFrames)
        assertFalse(controller.requestStart())
        assertEquals(SceneSourceState.RELEASED, controller.state)
    }
}
