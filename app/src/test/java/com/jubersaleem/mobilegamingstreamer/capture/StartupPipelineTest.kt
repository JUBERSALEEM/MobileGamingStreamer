package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

class StartupPipelineTest {
    @Test fun serviceDispatchHasBoundedAcknowledgement() {
        assertNull(StartupPipeline.timeoutMessage("DISPATCHED", 19_999))
        assertTrue(StartupPipeline.timeoutMessage("DISPATCHED", 20_000)!!.contains("acknowledge"))
    }
    @Test fun preparationAndEngineStagesHaveDifferentBounds() {
        assertNull(StartupPipeline.timeoutMessage("PREPARING", 119_999))
        assertNotNull(StartupPipeline.timeoutMessage("PREPARING", 120_000))
        for (stage in listOf("SERVICE_RECEIVED", "VALIDATING", "CAPTURE", "ENCODER", "CONNECTING")) {
            assertNull(StartupPipeline.timeoutMessage(stage, 44_999))
            assertTrue(StartupPipeline.timeoutMessage(stage, 45_000)!!.contains(stage))
        }
    }
    @Test fun permissionDialogsAndTerminalStatesNeverAutoTimeout() {
        for (stage in listOf("AUDIO_PERMISSION", "CAPTURE_PERMISSION", "REVIEW", "OUTPUT", "DESTINATIONS", "LIVE", "PARTIAL", "ERROR", "STOPPED")) {
            assertNull(StartupPipeline.timeoutMessage(stage, 999_999))
        }
    }
    @Test fun staleAndUnownedAcknowledgementsAreIgnored() {
        assertFalse(StartupPipeline.acceptsAttempt("", ""))
        assertFalse(StartupPipeline.acceptsAttempt("new", "old"))
        assertFalse(StartupPipeline.acceptsAttempt("new", null))
        assertTrue(StartupPipeline.acceptsAttempt("new", "new"))
    }
    @Test fun terminalResultsDoNotInventSuccess() {
        assertEquals("ERROR", StartupPipeline.terminalStage(false, "Unable to start encoder", false))
        assertEquals("CONNECTING", StartupPipeline.terminalStage(false, "Connecting", true))
        assertEquals("PARTIAL", StartupPipeline.terminalStage(false, "Partly live (1 of 2)", false))
        assertEquals("LIVE", StartupPipeline.terminalStage(true, "Streaming", false))
        assertEquals("STOPPED", StartupPipeline.terminalStage(false, "Broadcast stopped", false))
    }
    @Test fun previouslyLiveAttemptNeverUsesTheStartupWatchdogDuringReconnect() {
        for (stage in listOf("DISPATCHED", "SERVICE_RECEIVED", "VALIDATING", "CAPTURE", "ENCODER", "CONNECTING")) {
            assertNull(StartupPipeline.timeoutMessage(stage, 1_000_000, reachedLive = true))
            assertNotNull(StartupPipeline.timeoutMessage(stage, 1_000_000, reachedLive = false))
        }
        assertFalse(StartupPipeline.acceptsAttempt("new", "old"))
        assertFalse(StartupPipeline.acceptsAttempt("", ""))
        assertTrue(StartupPipeline.acceptsAttempt("same", "same"))
    }
    @Test fun clockAnomalyDoesNotCancelStartup() {
        assertNull(StartupPipeline.timeoutMessage("ENCODER", -1))
    }
}
