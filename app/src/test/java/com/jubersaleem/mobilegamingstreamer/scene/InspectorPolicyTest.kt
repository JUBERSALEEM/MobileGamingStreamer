package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** R8 inspector core: candidates, visibility, clamps, vocabulary. */
class InspectorPolicyTest {
    private fun layer(kind: SceneLayerKind = SceneLayerKind.TEXT) =
        StreamSceneLayer(
            id = "l", text = "t", anchor = SceneOverlayAnchor.CENTER,
            zOrder = 1, marginPx = 0, maxWidthPx = 1920, alpha = 1f, kind = kind
        )

    private fun source(id: String, kind: SceneLayerKind) =
        StreamSceneSource(id = id, name = id, kind = kind)

    @Test fun linkCandidatesAreSameKindExcludingCurrent() {
        val sources = listOf(
            source("t1", SceneLayerKind.TEXT),
            source("img", SceneLayerKind.IMAGE),
            source("t2", SceneLayerKind.TEXT)
        )
        assertEquals(
            listOf("t2"),
            InspectorPolicy.linkCandidates(sources, SceneLayerKind.TEXT, "t1").map { it.id }
        )
    }

    @Test fun linkCandidatesKeepAllWhenUnlinked() {
        val sources = listOf(
            source("t1", SceneLayerKind.TEXT),
            source("img", SceneLayerKind.IMAGE),
            source("t2", SceneLayerKind.TEXT)
        )
        assertEquals(
            listOf("t1", "t2"),
            InspectorPolicy.linkCandidates(sources, SceneLayerKind.TEXT, "").map { it.id }
        )
        assertEquals(
            emptyList<StreamSceneSource>(),
            InspectorPolicy.linkCandidates(sources, SceneLayerKind.CLOCK, "")
        )
    }

    @Test fun staticNotesCoverClockAndTimerOnly() {
        assertEquals("Shows the current time (HH:MM).", InspectorPolicy.staticNote(SceneLayerKind.CLOCK))
        assertEquals(
            "Counts up from stream start (HH:MM:SS).",
            InspectorPolicy.staticNote(SceneLayerKind.TIMER)
        )
        assertNull(InspectorPolicy.staticNote(SceneLayerKind.TEXT))
        assertNull(InspectorPolicy.staticNote(SceneLayerKind.IMAGE))
        assertNull(InspectorPolicy.staticNote(SceneLayerKind.VIDEO))
    }

    @Test fun textColorHiddenForImageAndVideo() {
        assertTrue(InspectorPolicy.showsTextColor(SceneLayerKind.TEXT))
        assertTrue(InspectorPolicy.showsTextColor(SceneLayerKind.CLOCK))
        assertTrue(InspectorPolicy.showsTextColor(SceneLayerKind.TIMER))
        assertFalse(InspectorPolicy.showsTextColor(SceneLayerKind.IMAGE))
        assertFalse(InspectorPolicy.showsTextColor(SceneLayerKind.VIDEO))
    }

    @Test fun displayMarginClampsToUiRange() {
        assertEquals(0f, InspectorPolicy.displayMargin(-40))
        assertEquals(32f, InspectorPolicy.displayMargin(32))
        assertEquals(256f, InspectorPolicy.displayMargin(9999))
    }

    @Test fun displayMaxWidthClampsToUiRange() {
        assertEquals(320f, InspectorPolicy.displayMaxWidth(100))
        assertEquals(640f, InspectorPolicy.displayMaxWidth(640))
        assertEquals(1920f, InspectorPolicy.displayMaxWidth(9999))
    }

    @Test fun displayAlphaClampsToUnit() {
        assertEquals(0f, InspectorPolicy.displayAlpha(-0.5f))
        assertEquals(0.5f, InspectorPolicy.displayAlpha(0.5f))
        assertEquals(1f, InspectorPolicy.displayAlpha(7f))
    }

    @Test fun displayStyleWidthsClampToUiRanges() {
        assertEquals(0f, InspectorPolicy.displayBorder(-2))
        assertEquals(64f, InspectorPolicy.displayBorder(500))
        assertEquals(0f, InspectorPolicy.displayRadius(-2))
        assertEquals(64f, InspectorPolicy.displayRadius(500))
        assertEquals(0f, InspectorPolicy.displayShadow(-2))
        assertEquals(32f, InspectorPolicy.displayShadow(500))
        assertEquals(8f, InspectorPolicy.displayBorder(8))
        assertEquals(8f, InspectorPolicy.displayRadius(8))
        assertEquals(8f, InspectorPolicy.displayShadow(8))
    }

    @Test fun rangeConstantsMatchUiContract() {
        assertEquals(256, InspectorPolicy.MARGIN_MAX_PX)
        assertEquals(320, InspectorPolicy.MAX_WIDTH_MIN_PX)
        assertEquals(1920, InspectorPolicy.MAX_WIDTH_MAX_PX)
        assertEquals(64, InspectorPolicy.BORDER_MAX_PX)
        assertEquals(64, InspectorPolicy.RADIUS_MAX_PX)
        assertEquals(32, InspectorPolicy.SHADOW_MAX_PX)
    }

    @Test fun sourceLineAutoVsShared() {
        assertEquals(
            "SOURCE: Lower third (auto — private to this layer)",
            InspectorPolicy.sourceLine("Lower third", true, 1)
        )
        assertEquals(
            "SOURCE: Logo (shared ×3)",
            InspectorPolicy.sourceLine("Logo", false, 3)
        )
    }

    @Test fun sourceVocabularyIsPinned() {
        assertEquals(
            "Source missing — showing embedded content. Unlink to repair.",
            InspectorPolicy.missingSourceLine()
        )
        assertEquals(
            "Shared source — edits override for this scene only.",
            InspectorPolicy.sharedSourceNote()
        )
        assertEquals(
            "Override active for this scene only.",
            InspectorPolicy.overrideNote()
        )
    }

    @Test fun hasOverrideMatrix() {
        assertFalse(InspectorPolicy.hasOverride(layer()))
        assertTrue(InspectorPolicy.hasOverride(layer().copy(overrideText = "x")))
        assertTrue(InspectorPolicy.hasOverride(layer().copy(overrideUri = "u")))
        assertTrue(
            InspectorPolicy.hasOverride(layer().copy(overrideText = "x", overrideUri = "u"))
        )
    }

    @Test fun linkCandidatesIgnoreDanglingCurrentId() {
        // A current id that matches nothing excludes nothing.
        val sources = listOf(source("t1", SceneLayerKind.TEXT))
        assertEquals(
            listOf("t1"),
            InspectorPolicy.linkCandidates(sources, SceneLayerKind.TEXT, "ghost").map { it.id }
        )
    }
}
