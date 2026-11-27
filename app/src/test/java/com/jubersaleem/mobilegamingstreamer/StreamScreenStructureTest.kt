package com.jubersaleem.mobilegamingstreamer

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** New presentation locations, same real dispatch/validation boundaries. */
class StreamScreenStructureTest {
    private fun src(name: String): String = listOf(File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$name"), File("src/main/java/com/jubersaleem/mobilegamingstreamer/$name")).first { it.isFile }.readText()
    @Test fun goLiveUsesActivityReadinessAndStop() {
        val s = src("ArcstreamActivityBridge.kt")
        assertTrue(s.contains("state.canGoLive")); assertTrue(s.contains("actions.onGoLive, actions.onStopLive"))
        assertTrue(src("StreamControlCentre.kt").contains("!state.busy && (state.live || state.ready)"))
    }
    @Test fun destinationChangesUsePersistentCallbacks() {
        val s = src("ArcstreamActivityBridge.kt")
        assertTrue(s.contains("actions.onToggleYouTubeSelection(enabled)"))
        assertTrue(s.contains("actions.onToggleCustomDestination(id, enabled)"))
        assertTrue(s.contains("actions.onAddCustomDestination(name, server, key)"))
        assertTrue(s.contains("actions.onUpdateCustomDestination(item.id, name, server, key.ifBlank { null })"))
    }
    @Test fun advancedControlsUseEncoderActions() {
        val s = src("ArcstreamActivityBridge.kt")
        assertTrue(s.contains("actions.onIframeChange")); assertTrue(s.contains("actions.onAbrChange(!state.streamQuality.abrEnabled)"))
        assertTrue(s.contains("actions.onAudioModeChange(mode)"))
    }
    @Test fun accountUiNeverCollectsGooglePassword() {
        val s = src("studio/accounts/AccountsPage.kt")
        assertTrue(s.contains("onSignIn(account.id)")); assertFalse(s.contains("PasswordVisualTransformation"))
    }
    @Test fun perOutputProfilesRemainEditable() {
        val s = src("ArcstreamProfileEditor.kt")
        assertTrue(s.contains("destination.profile")); assertTrue(s.contains("DestinationProfileRules.QUALITIES"))
        assertTrue(s.contains("OutputOrientation.entries")); assertTrue(s.contains("onSave(destination.id, candidate)"))
    }
    @Test fun captureTestRemainsAvailableButNotDuringBroadcast() {
        val s = src("ArcstreamActivityBridge.kt")
        assertTrue(s.contains("enabled = !state.broadcastActive"))
        assertTrue(s.contains("actions.onStopCaptureTest() else actions.onStartCaptureTest()"))
    }
    @Test fun noDemoDestinationsOrFakePortResult() {
        val s = src("AetherSettingsPage.kt")
        assertFalse(s.contains("defaultDestinations()")); assertFalse(s.contains("test passed"))
        assertTrue(s.contains("items(destinations, key = { it.id })"))
    }
}
