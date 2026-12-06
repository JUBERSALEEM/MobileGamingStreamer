package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StopConfirmationTest {

    @Test
    fun firstTapArmsAndDoesNotStop() {
        val c = StopConfirmation()
        assertFalse(c.onTap(1_000L))
        assertTrue(c.isArmed(1_500L))
    }

    @Test
    fun secondTapInsideTheWindowConfirms() {
        val c = StopConfirmation()
        c.onTap(1_000L)
        assertTrue(c.onTap(2_000L))
        assertFalse(c.isArmed(2_100L))
    }

    @Test
    fun aTapAfterTheWindowRearmsInsteadOfStopping() {
        val c = StopConfirmation()
        c.onTap(0L)
        assertFalse(c.onTap(StopConfirmation.WINDOW_MS + 1))
        assertTrue(c.isArmed(StopConfirmation.WINDOW_MS + 2))
    }

    @Test
    fun armingExpiresAfterTheWindow() {
        val c = StopConfirmation()
        c.onTap(0L)
        assertTrue(c.isArmed(StopConfirmation.WINDOW_MS))
        assertFalse(c.isArmed(StopConfirmation.WINDOW_MS + 1))
    }

    @Test
    fun sessionReplacementRequiresFreshConfirmation() {
        val c = StopConfirmation()
        assertFalse(c.onTap(1_000L, "old"))
        assertFalse(c.isArmed(1_001L, "new"))
        assertFalse(c.onTap(1_001L, "new"))
        assertTrue(c.onTap(1_002L, "new"))
        assertFalse(c.onTap(1_003L, "old"))
    }

    @Test
    fun missingIdentityCannotArmOrConfirm() {
        val c = StopConfirmation()
        c.onTap(1L, "old")
        assertFalse(c.onTap(2L, null))
        assertFalse(c.onTap(3L, ""))
        assertFalse(c.onTap(4L, "old"))
    }

    @Test
    fun resetDisarms() {
        val c = StopConfirmation()
        c.onTap(0L)
        c.reset()
        assertFalse(c.isArmed(10L))
        assertFalse(c.onTap(20L))
    }
}
