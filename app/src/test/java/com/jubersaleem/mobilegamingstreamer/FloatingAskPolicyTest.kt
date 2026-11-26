package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Urgent YouTube regression, overlay half: the floating ask must NEVER
 * redirect or overwrite the primary streaming startup. TEST TYPE: UNIT —
 * pure decision policy, executed for every scenario the master prompt lists.
 */
class FloatingAskPolicyTest {

    // ---- At GO LIVE ----

    @Test
    fun aGrantedOverlayArmsSilentlyAndNeverTouchesTheStatus() {
        val decision = FloatingAskPolicy.decideAtGoLive(true, startupPending = false)
        assertEquals(FloatingAskPolicy.Action.ARM, decision.action)
        assertFalse(decision.mayWriteStatus)
        assertTrue(decision.crumb!!.contains("armed"))

        val during = FloatingAskPolicy.decideAtGoLive(true, startupPending = true)
        assertEquals(FloatingAskPolicy.Action.ARM, during.action)
        assertFalse(during.mayWriteStatus)
    }

    @Test
    fun aMissingOverlayNeverInterruptsAPendingStartup() {
        val decision = FloatingAskPolicy.decideAtGoLive(false, startupPending = true)
        assertEquals(FloatingAskPolicy.Action.DEFER, decision.action)
        assertFalse("no status write during startup", decision.mayWriteStatus)
        assertTrue(decision.crumb!!.contains("deferred"))
    }

    @Test
    fun aMissingOverlayAsksOnlyWhenIdle() {
        val decision = FloatingAskPolicy.decideAtGoLive(false, startupPending = false)
        assertEquals(FloatingAskPolicy.Action.ASK, decision.action)
        assertTrue(decision.mayWriteStatus)
    }

    // ---- Returning from the overlay settings screen ----

    @Test
    fun theReturnWhileProvisioningIsActiveNeverWritesStatus() {
        // Grant arrived while YouTube provisioning is active: arm silently.
        val granted = FloatingAskPolicy.decideOnResume(true, startupPending = true)
        assertEquals(FloatingAskPolicy.Action.ARM, granted.action)
        assertFalse("the provisioning status must survive the return", granted.mayWriteStatus)

        // Denied while active: defer silently — no status overwrite either.
        val denied = FloatingAskPolicy.decideOnResume(false, startupPending = true)
        assertEquals(FloatingAskPolicy.Action.DEFER, denied.action)
        assertFalse(denied.mayWriteStatus)
    }

    @Test
    fun theReturnWhenIdleMayReportTheOverlayOutcome() {
        val granted = FloatingAskPolicy.decideOnResume(true, startupPending = false)
        assertEquals(FloatingAskPolicy.Action.ARM, granted.action)
        assertTrue(granted.mayWriteStatus)

        val denied = FloatingAskPolicy.decideOnResume(false, startupPending = false)
        assertEquals(FloatingAskPolicy.Action.DEFER, denied.action)
        assertTrue(denied.mayWriteStatus)
    }

    @Test
    fun noDecisionPathLaunchesAnythingDuringStartup() {
        // Exhaustive: while startupPending, NO action may carry a status
        // write — the overlay is optional and can never own the UI.
        for (granted in listOf(true, false)) {
            val atGoLive = FloatingAskPolicy.decideAtGoLive(granted, startupPending = true)
            assertFalse(atGoLive.mayWriteStatus)
            if (atGoLive.action == FloatingAskPolicy.Action.DEFER) {
                assertNull(atGoLive.crumb?.let { if (it.contains("deferred")) null else it })
            }
            val onResume = FloatingAskPolicy.decideOnResume(granted, startupPending = true)
            assertFalse(onResume.mayWriteStatus)
        }
    }
}
