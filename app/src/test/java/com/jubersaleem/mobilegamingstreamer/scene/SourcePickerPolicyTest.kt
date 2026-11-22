package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** R7 picker core: order, gates, vocabulary, delete refusal. */
class SourcePickerPolicyTest {
    private fun source(id: String, implicit: Boolean = false) =
        StreamSceneSource(id = id, name = id, kind = SceneLayerKind.TEXT, implicit = implicit)

    @Test fun pickerOrderPutsLibraryFirst() {
        val sources = listOf(
            source("auto-1", implicit = true),
            source("lib-1"),
            source("auto-2", implicit = true),
            source("lib-2")
        )
        assertEquals(
            listOf("lib-1", "lib-2", "auto-1", "auto-2"),
            SourcePickerPolicy.pickerOrder(sources).map { it.id }
        )
    }

    @Test fun pickerOrderIsStableAndTotal() {
        assertEquals(emptyList<StreamSceneSource>(), SourcePickerPolicy.pickerOrder(emptyList()))
        val libs = listOf(source("b"), source("a"))
        assertEquals(listOf("b", "a"), SourcePickerPolicy.pickerOrder(libs).map { it.id })
        val autos = listOf(source("b", implicit = true), source("a", implicit = true))
        assertEquals(listOf("b", "a"), SourcePickerPolicy.pickerOrder(autos).map { it.id })
    }

    @Test fun placeGateFollowsTargetLayerCap() {
        assertTrue(SourcePickerPolicy.canPlace(0))
        assertTrue(SourcePickerPolicy.canPlace(MAX_STATIC_OVERLAY_LAYERS - 1))
        assertFalse(SourcePickerPolicy.canPlace(MAX_STATIC_OVERLAY_LAYERS))
        assertFalse(SourcePickerPolicy.canPlace(MAX_STATIC_OVERLAY_LAYERS + 5))
    }

    @Test fun createGateFollowsSourceCap() {
        assertTrue(SourcePickerPolicy.canCreate(0))
        assertTrue(SourcePickerPolicy.canCreate(MAX_STORED_SOURCES - 1))
        assertFalse(SourcePickerPolicy.canCreate(MAX_STORED_SOURCES))
    }

    @Test fun kindLabelsCoverAllKinds() {
        assertEquals("Text", SourcePickerPolicy.kindLabel(SceneLayerKind.TEXT))
        assertEquals("Image", SourcePickerPolicy.kindLabel(SceneLayerKind.IMAGE))
        assertEquals("Video", SourcePickerPolicy.kindLabel(SceneLayerKind.VIDEO))
        assertEquals("Clock", SourcePickerPolicy.kindLabel(SceneLayerKind.CLOCK))
        assertEquals("Timer", SourcePickerPolicy.kindLabel(SceneLayerKind.TIMER))
    }

    @Test fun rowSubtitleSingularExplicit() {
        assertEquals(
            "Text • used by 1 placement",
            SourcePickerPolicy.rowSubtitle(SceneLayerKind.TEXT, 1, false)
        )
    }

    @Test fun rowSubtitlePluralImplicit() {
        assertEquals(
            "Image • used by 3 placements • auto",
            SourcePickerPolicy.rowSubtitle(SceneLayerKind.IMAGE, 3, true)
        )
    }

    @Test fun rowSubtitleZeroIsPlural() {
        assertEquals(
            "Video • used by 0 placements",
            SourcePickerPolicy.rowSubtitle(SceneLayerKind.VIDEO, 0, false)
        )
    }

    @Test fun deleteArmsWhenUnreferenced() {
        assertNull(SourcePickerPolicy.deleteRefusalReason("Logo", 0))
        assertNull(SourcePickerPolicy.deleteRefusalReason("Logo", -1))
    }

    @Test fun deleteRefusesSingular() {
        assertEquals(
            "\"Logo\" is used by 1 placement. Unlink or remove them first.",
            SourcePickerPolicy.deleteRefusalReason("Logo", 1)
        )
    }

    @Test fun deleteRefusesPlural() {
        assertEquals(
            "\"Lower third\" is used by 4 placements. Unlink or remove them first.",
            SourcePickerPolicy.deleteRefusalReason("Lower third", 4)
        )
    }

    @Test fun placeTargetNoteNamesScene() {
        assertEquals(
            "Places into \"Intro\" (the scene being edited).",
            SourcePickerPolicy.placeTargetNote("Intro")
        )
    }

    @Test fun layerCapNoteMentionsCap() {
        val note = SourcePickerPolicy.layerCapNote()
        assertTrue(note.contains(MAX_STATIC_OVERLAY_LAYERS.toString()))
        assertTrue(note.contains("Remove a layer to place another."))
    }

    @Test fun sourceCapNoteMentionsCap() {
        val note = SourcePickerPolicy.sourceCapNote()
        assertTrue(note.contains(MAX_STORED_SOURCES.toString()))
        assertTrue(note.contains("Delete a source to add another."))
    }
}
