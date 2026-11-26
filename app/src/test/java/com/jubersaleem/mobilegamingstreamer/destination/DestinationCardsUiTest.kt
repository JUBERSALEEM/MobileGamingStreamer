package com.jubersaleem.mobilegamingstreamer.destination

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Live page's destination-card caption and per-card LIVE parsing. */
class DestinationCardsUiTest {

    // ---- caption ------------------------------------------------------------

    @Test
    fun captionCountsSpeakPlainly() {
        assertEquals(
            "Turn a destination ON, then GO LIVE.",
            DestinationCardsUi.caption(0)
        )
        assertEquals("1 destination ON — single stream.", DestinationCardsUi.caption(1))
        assertEquals(
            "2 destinations ON — both get the same stream (dual).",
            DestinationCardsUi.caption(2)
        )
        assertEquals(
            "3 destinations ON — every one gets the stream (multi).",
            DestinationCardsUi.caption(3)
        )
    }

    // ---- per-card LIVE ------------------------------------------------------

    @Test
    fun dualLineLightsEachCardSeparately() {
        val line = "YouTube live • YouTube vertical live"
        assertTrue(DestinationCardsUi.isLive(line, "YouTube"))
        assertTrue(DestinationCardsUi.isLive(line, "YouTube vertical"))
        assertFalse(DestinationCardsUi.isLive(line, "Custom RTMP"))
    }

    @Test
    fun aVerticalSegmentNeverLightsTheHorizontalCard() {
        // "YouTube" is a prefix of "YouTube vertical": segment-label
        // matching must not confuse them.
        val line = "YouTube vertical live"
        assertTrue(DestinationCardsUi.isLive(line, "YouTube vertical"))
        assertFalse(DestinationCardsUi.isLive(line, "YouTube"))
    }

    @Test
    fun stateWordsAreStrippedFromSegmentLabels() {
        val line = "YouTube live 4500 kbps • YouTube vertical connecting… • Custom failed (auth)"
        assertTrue(DestinationCardsUi.isLive(line, "YouTube"))
        assertFalse(DestinationCardsUi.isLive(line, "YouTube vertical"))
        assertFalse(DestinationCardsUi.isLive(line, "Custom RTMP"))
    }

    @Test
    fun nonLiveStatesNeverLightACard() {
        assertFalse(DestinationCardsUi.isLive("YouTube connecting…", "YouTube"))
        assertFalse(DestinationCardsUi.isLive("YouTube retrying (2/5)", "YouTube"))
        assertFalse(DestinationCardsUi.isLive("YouTube failed (auth)", "YouTube"))
        assertFalse(DestinationCardsUi.isLive("", "YouTube"))
        assertFalse(DestinationCardsUi.isLive("YouTube live", ""))
    }

    @Test
    fun matchingIgnoresCase() {
        assertTrue(DestinationCardsUi.isLive("youtube LIVE", "YouTube"))
    }
}
