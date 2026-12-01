package com.jubersaleem.mobilegamingstreamer.destinations

import com.jubersaleem.mobilegamingstreamer.StreamUrlValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the AetherCast settings presenter. Pins the exact
 * visual contract of the redesign's destination cards: which state a
 * row reports, when its toggle is locked, and that the "Test Port"
 * affordance NEVER fabricates latency numbers. Real validator, no
 * demo data.
 */
class NeuSettingsPresenterTest {

    // ---------- YouTube rows ----------

    @Test
    fun youtubeUnlinkedIsASignInActionWithLockedToggle() {
        val meta = NeuSettingsPresenter.present(
            isYouTube = true, linked = false, selected = false, urlValid = false, hasKey = false
        )
        assertEquals("SIGN IN", meta.stateText)
        assertEquals("Sign in required", meta.subtitle)
        assertEquals(NeuSettingsPresenter.Dot.AMBER, meta.dot)
        assertEquals(NeuSettingsPresenter.Plate.ACTION, meta.plate)
        assertEquals(NeuSettingsPresenter.Toggle.LOCKED, meta.toggle)
        assertFalse(meta.toggleDirect)
    }

    @Test
    fun youtubeLinkedAndSelectedIsLiveOnThePlan() {
        val meta = NeuSettingsPresenter.present(
            isYouTube = true, linked = true, selected = true, urlValid = false, hasKey = false
        )
        assertEquals("ON", meta.stateText)
        assertEquals("Connected", meta.subtitle)
        assertEquals(NeuSettingsPresenter.Dot.EMERALD, meta.dot)
        assertEquals(NeuSettingsPresenter.Plate.ACTIVE, meta.plate)
        assertEquals(NeuSettingsPresenter.Toggle.ON, meta.toggle)
        assertTrue(meta.toggleDirect)
    }

    @Test
    fun youtubeLinkedButUnselectedReadsConnectedOff() {
        val meta = NeuSettingsPresenter.present(
            isYouTube = true, linked = true, selected = false, urlValid = false, hasKey = false
        )
        assertEquals("OFF", meta.stateText)
        assertEquals("Connected • off", meta.subtitle)
        assertEquals(NeuSettingsPresenter.Plate.READY, meta.plate)
        assertEquals(NeuSettingsPresenter.Toggle.OFF, meta.toggle)
        assertTrue(meta.toggleDirect)
    }

    // ---------- Custom RTMP rows ----------

    @Test
    fun customWithInvalidUrlReportsItAndLocksDirectToggle() {
        val meta = NeuSettingsPresenter.present(
            isYouTube = false, linked = false, selected = false, urlValid = false, hasKey = true
        )
        assertEquals("Invalid server URL", meta.subtitle)
        assertEquals(NeuSettingsPresenter.Dot.AMBER, meta.dot)
        assertEquals(NeuSettingsPresenter.Plate.ACTION, meta.plate)
        assertFalse(meta.toggleDirect)
    }

    @Test
    fun customMissingKeySaysSo() {
        val meta = NeuSettingsPresenter.present(
            isYouTube = false, linked = false, selected = false, urlValid = true, hasKey = false
        )
        assertEquals("Server & key needed", meta.subtitle)
        assertEquals(NeuSettingsPresenter.Plate.ACTION, meta.plate)
        assertFalse(meta.toggleDirect)
    }

    @Test
    fun customConfiguredAndSelectedIsOn() {
        val meta = NeuSettingsPresenter.present(
            isYouTube = false, linked = false, selected = true, urlValid = true, hasKey = true
        )
        assertEquals("ON", meta.stateText)
        assertEquals("RTMP configured", meta.subtitle)
        assertEquals(NeuSettingsPresenter.Plate.ACTIVE, meta.plate)
        assertEquals(NeuSettingsPresenter.Toggle.ON, meta.toggle)
        assertTrue(meta.toggleDirect)
    }

    @Test
    fun customConfiguredButUnselectedReadsConfiguredOff() {
        val meta = NeuSettingsPresenter.present(
            isYouTube = false, linked = false, selected = false, urlValid = true, hasKey = true
        )
        assertEquals("Configured • off", meta.subtitle)
        assertEquals(NeuSettingsPresenter.Plate.READY, meta.plate)
        assertEquals(NeuSettingsPresenter.Toggle.OFF, meta.toggle)
        assertTrue(meta.toggleDirect)
    }

    // ---------- Selection counter pill ----------

    @Test
    fun selectedCountTextCountsThePlan() {
        assertEquals("0 SELECTED", NeuSettingsPresenter.selectedCountText(0))
        assertEquals("3 SELECTED", NeuSettingsPresenter.selectedCountText(3))
    }

    @Test
    fun counterIsHotOnlyWhenSomethingIsSelected() {
        assertFalse(NeuSettingsPresenter.selectedCountIsHot(0))
        assertTrue(NeuSettingsPresenter.selectedCountIsHot(1))
    }

    // ---------- Test Port: honest by contract ----------

    @Test
    fun testPortOnBlankUrlAsksForOne() {
        assertEquals(
            "Enter an RTMP server URL first.",
            NeuSettingsPresenter.testPortMessage("  ", valid = false)
        )
    }

    @Test
    fun testPortOnGarbageUrlSaysInvalid() {
        assertEquals(
            "That is not a valid rtmp:// or rtmps:// server URL.",
            NeuSettingsPresenter.testPortMessage("https://example.com/live", valid = false)
        )
    }

    @Test
    fun testPortNeverFabricatesLatency() {
        val message = NeuSettingsPresenter.testPortMessage(
            "rtmp://a.rtmp.youtube.com/live2", valid = true
        )
        // The endpoint is NOT probed from the settings page: the message
        // must not invent a reachable host or a latency figure.
        assertTrue(message.contains("GO LIVE"))
        assertFalse(Regex("\\b\\d+\\s*ms\\b").containsMatchIn(message))
    }

    // ---------- Presets: only real, shapely endpoints ----------

    @Test
    fun presetsAllUseRtmpShapedServers() {
        assertTrue(NeuSettingsPresenter.PRESETS.isNotEmpty())
        NeuSettingsPresenter.PRESETS.filter { it.serverUrl.isNotBlank() }.forEach { preset ->
            assertTrue(
                "${preset.label} server must pass the real validator",
                StreamUrlValidator.isValidRtmpServerUrl(preset.serverUrl)
            )
        }
    }

    @Test
    fun accountIssuedHostsAreNeverInvented() {
        val ig = NeuSettingsPresenter.PRESETS.first { it.label.contains("Instagram", ignoreCase = true) }
        assertTrue(ig.available) // The generic form supports user-issued RTMP credentials.
        for (id in listOf("instagram", "tiktok", "kick", "custom")) {
            val preset = NeuSettingsPresenter.PRESETS.first { it.id == id }
            assertTrue(preset.serverUrl.isBlank())
            assertTrue(preset.guidance.isNotBlank())
        }
        assertFalse(StreamUrlValidator.isValidRtmpServerUrl(ig.serverUrl))
    }

    // ---------- Add / Save pre-flight (same rules as the activity) ----------

    @Test
    fun addRequiresNameThenValidUrlThenKey() {
        assertEquals(
            "Enter a destination label first.",
            NeuSettingsPresenter.addError("  ", "rtmp://a.rtmp.youtube.com/live2", "key")
        )
        assertEquals(
            "Enter a valid rtmp:// or rtmps:// server URL.",
            NeuSettingsPresenter.addError("Backup", "http://nope", "key")
        )
        assertEquals(
            "Please enter a Stream Key to add this destination.",
            NeuSettingsPresenter.addError("Backup", "rtmp://a.rtmp.youtube.com/live2", " ")
        )
        assertNull(
            NeuSettingsPresenter.addError("Backup", "rtmp://a.rtmp.youtube.com/live2", "key")
        )
    }

    @Test
    fun saveRequiresNameAndValidUrlButKeyIsOptional() {
        assertEquals(
            "Enter a destination name first.",
            NeuSettingsPresenter.saveError("", "rtmp://a.rtmp.youtube.com/live2")
        )
        assertEquals(
            "Enter a valid rtmp:// or rtmps:// server URL.",
            NeuSettingsPresenter.saveError("Backup", "not a url")
        )
        assertNull(NeuSettingsPresenter.saveError("Backup", "rtmps://live-api-s.facebook.com:443/rtmp"))
    }
}
