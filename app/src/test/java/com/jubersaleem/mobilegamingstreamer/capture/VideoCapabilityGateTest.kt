package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** M2: pre-flight gate mapping, fail-open behavior, per-axis gating. */
class VideoCapabilityGateTest {
    @Test
    fun probesAllSixCombos() {
        val seen = mutableListOf<String>()
        val result = VideoCapabilityGate.probeAll(portrait = false) { width, height, fps ->
            seen += "${width}x${height}@$fps"
            true
        }
        assertEquals(6, result.size)
        assertTrue(result.values.all { it })
        assertTrue(seen.contains("1280x720@30"))
        assertTrue(seen.contains("2560x1440@60"))
    }

    @Test
    fun portraitProbesVerticalDimensions() {
        val seen = mutableListOf<String>()
        VideoCapabilityGate.probeAll(portrait = true) { width, height, fps ->
            seen += "${width}x${height}@$fps"
            true
        }
        assertTrue(seen.contains("720x1280@30"))
        assertTrue(seen.contains("1440x2560@60"))
    }

    @Test
    fun neverOffersAbove1440p() {
        var maxEdge = 0
        VideoCapabilityGate.probeAll(portrait = false) { width, height, _ ->
            maxEdge = maxOf(maxEdge, maxOf(width, height))
            true
        }
        assertEquals(2560, maxEdge)
    }

    @Test
    fun predicateThrowReadsAsUnsupported() {
        val result = VideoCapabilityGate.probeAll(portrait = false) { _, _, _ ->
            throw RuntimeException("codec query blew up")
        }
        assertTrue(result.values.all { !it })
    }

    @Test
    fun unknownCombosFailOpen() {
        assertTrue(VideoCapabilityGate.isSupported(emptyMap(), "1440p", 60))
    }

    @Test
    fun perAxisGatingDerivesFromCombos() {
        val support = mapOf(
            "720p@30" to true, "720p@60" to true,
            "1080p@30" to true, "1080p@60" to true,
            "1440p@30" to true, "1440p@60" to false
        )
        assertEquals(
            setOf("720p", "1080p"),
            VideoCapabilityGate.enabledResolutions(60, support)
        )
        assertEquals(
            setOf("720p", "1080p", "1440p"),
            VideoCapabilityGate.enabledResolutions(30, support)
        )
        assertEquals(setOf("30"), VideoCapabilityGate.enabledFps("1440p", support))
        assertEquals(setOf("30", "60"), VideoCapabilityGate.enabledFps("1080p", support))
    }

    @Test
    fun preProbeDefaultEnablesEverything() {
        val all = VideoCapabilityGate.allSupported()
        assertEquals(6, all.size)
        assertTrue(all.values.all { it })
    }

    @Test
    fun gateDimensionsMatchSelectorLadder() {
        // The gate and the fallback ladder must probe/prepare the same
        // pixels: every selector candidate's dimensions equal the gate's.
        for (portrait in listOf(false, true)) {
            for (quality in listOf("720p", "1080p", "1440p")) {
                for (fps in listOf(30, 60)) {
                    val candidates = VideoProfileSelector.build(quality, fps, portrait)
                    for (candidate in candidates) {
                        val (w, h) = profileDimensions(candidate.quality, portrait)
                        assertEquals("width for ${candidate.label}", w, candidate.width)
                        assertEquals("height for ${candidate.label}", h, candidate.height)
                    }
                }
            }
        }
    }

    @Test
    fun selectorKeepsFpsFirstLadderOrder() {
        // pins the backstop the gate explicitly does not replace.
        val labels = VideoProfileSelector.build("1440p", 60, false).map { it.label }
        assertEquals(
            listOf(
                "1440p @ 60fps", "1080p @ 60fps", "720p @ 60fps",
                "1440p @ 30fps", "1080p @ 30fps", "720p @ 30fps"
            ),
            labels
        )
    }
}
