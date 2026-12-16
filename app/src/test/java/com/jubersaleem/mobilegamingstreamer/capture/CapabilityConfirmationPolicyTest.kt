package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 07 production integration: the honest pre-flight confirmation gate.
 * Only UNSUPPORTED stops a selection; everything else keeps its honest label.
 */
class CapabilityConfirmationPolicyTest {

    private fun supporting(): AvcEncoderFacts =
        AvcEncoderFacts("hw.encoder", SizeRateQuery { w, h, f -> w * h <= 2560 * 1440 && f <= 60 }, 2)

    private fun evidence(initResults: Map<String, CapabilityState> = emptyMap()): DeviceEncoderEvidence =
        DeviceEncoderEvidence(true, listOf(supporting()), false, emptyList(), initResults)

    private fun profile(quality: String = "1080p", fps: Int = 30) =
        com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile(quality = quality, fps = fps)

    private fun selection(quality: String = "1080p", fps: Int = 30): StreamingSelection {
        val requested = profile(quality, fps)
        return StreamingSelection(
            destinationId = "dest1",
            label = "Dest 1",
            mode = StreamingMode.AUTO,
            requested = requested,
            selected = requested,
            requestedText = "1080p30",
            selectedText = "1080p30",
            state = CapabilityState.SUPPORTED,
            reason = "Selected"
        )
    }

    private fun report(vararg selections: StreamingSelection) =
        StreamingSelectionReport(selections.toList(), null, null)

    @Test
    fun unsupportedThroughRealFailedInitIsBlockedWithHonestReason() {
        val key = "1920x1080@30"
        val ev = DeviceEncoderEvidence(true, listOf(supporting()), false, emptyList(), mapOf(key to CapabilityState.UNSUPPORTED))
        val sel = selection("1080p", 30)
        val gated = CapabilityConfirmationPolicy.confirm(report(sel), ev)
        assertNull(gated.selections.first().selected)
        assertTrue(gated.selections.first().reason.contains("init failed", ignoreCase = true)
            || gated.selections.first().reason.contains("init", ignoreCase = true)
            || gated.selections.first().reason.contains("advertisement", ignoreCase = true))
    }

    @Test
    fun advertisedSelectionUnchanged() {
        val sel = selection()
        val gated = CapabilityConfirmationPolicy.confirm(report(sel), evidence())
        assertEquals(sel.selected, gated.selections.first().selected)
        assertEquals(sel.reason, gated.selections.first().reason)
    }

    @Test
    fun initVerifiedSelectionUnchangedAtSelectionTime() {
        val key = "1920x1080@30"
        val ev = DeviceEncoderEvidence(true, listOf(supporting()), false, emptyList(), mapOf(key to CapabilityState.SUPPORTED))
        val sel = selection("1080p", 30)
        val gated = CapabilityConfirmationPolicy.confirm(report(sel), ev)
        assertEquals(sel.selected, gated.selections.first().selected)
    }

    @Test
    fun unreadableEvidenceDoesNotBlock() {
        val sel = selection()
        val gated = CapabilityConfirmationPolicy.confirm(report(sel), DeviceEncoderEvidence(false, emptyList()))
        assertEquals(sel.selected, gated.selections.first().selected)
    }

    @Test
    fun unselectedRowIsNotTouched() {
        val sel = selection().copy(selected = null, selectedText = "", state = CapabilityState.UNSUPPORTED, reason = "Not startable")
        val gated = CapabilityConfirmationPolicy.confirm(report(sel), evidence())
        assertNull(gated.selections.first().selected)
    }

    @Test
    fun everySelectionIsConfirmed() {
        val key = "1920x1080@30"
        val ev = DeviceEncoderEvidence(true, listOf(supporting()), false, emptyList(), mapOf(key to CapabilityState.UNSUPPORTED))
        val a = selection("1080p", 30)
        val b = selection("720p", 30).copy(destinationId = "dest2", label = "Dest 2")
        val gated = CapabilityConfirmationPolicy.confirm(report(a, b), ev)
        assertNull(gated.selections[0].selected)
        assertNotNull(gated.selections[1].selected)
    }
}
