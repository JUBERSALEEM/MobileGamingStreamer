package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.*
import org.junit.Test

class BroadcastConsentTextTest {
    @Test fun publicBroadcastAndMicrophoneAreExplicit() {
        val text = BroadcastConsentText.build(listOf("YouTube"), "BALANCED", "public", false)
        assertTrue(text.contains("Anyone may watch"))
        assertTrue(text.contains("nearby sounds"))
        assertTrue(text.contains("does not grant Android permissions"))
    }
    @Test fun gameOnlyDoesNotClaimMicrophoneCapture() {
        val text = BroadcastConsentText.build(listOf("Custom"), "GAME", null, false)
        assertTrue(text.contains("Microphone is not requested by this mode"))
        assertFalse(text.contains("YouTube visibility"))
    }
    @Test fun unencryptedDestinationRemainsAvailableWithWarning() {
        val text = BroadcastConsentText.build(listOf("Backup"), "MIC", null, true)
        assertTrue(text.contains("Unencrypted connection selected"))
        assertTrue(text.contains("Use RTMPS if the provider supports it"))
    }
    @Test fun encryptedDestinationDoesNotGetFalseWarning() {
        assertFalse(BroadcastConsentText.build(listOf("YouTube"), "MIC", "private", false)
            .contains("Unencrypted connection selected"))
    }
    @Test fun unlistedIsNotDescribedAsPrivate() {
        assertTrue(BroadcastConsentText.build(listOf("YouTube"), "GAME", "unlisted", false)
            .contains("Anyone with the link may watch"))
    }
}
