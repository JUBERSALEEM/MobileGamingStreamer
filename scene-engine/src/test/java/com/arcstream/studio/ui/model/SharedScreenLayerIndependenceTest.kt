package com.arcstream.studio.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedScreenLayerIndependenceTest {
    @Test fun sceneSelectionVisibilityAndGeometryDoNotMutateSiblingScreenLayer() {
        val landscape = SceneState("wide", "Wide", SceneAspect.HORIZONTAL, sources = listOf(
            SceneLayer("wide-screen", "Shared screen", SceneSourceKind.SCREEN, 0f, 0f, 1f, 1f)))
        val portrait = SceneState("tall", "Tall", SceneAspect.VERTICAL, sources = listOf(
            SceneLayer("tall-screen", "Shared screen", SceneSourceKind.SCREEN, 0f, .3f, 1f, .4f)))
        val library = SceneStudioState().apply {
            restore(SceneStore.Snapshot(listOf(landscape, portrait), "wide", 2, 2))
        }
        library.select("tall")
        library.setLayerSize("tall", "tall-screen", .8f, .5f)
        library.setVisible("tall", "tall-screen", false)
        library.select("wide")
        assertEquals(landscape, library.active)
        assertTrue(library.active.sources.single().visible)
        val edited = library.scenes.first { it.id == "tall" }.sources.single()
        assertFalse(edited.visible)
        assertEquals(.8f, edited.w, .001f)
        assertEquals(.5f, edited.h, .001f)
        // A permission result for the first scene must not adopt dimensions into the selected one.
        library.adoptDisplayShape("tall", "tall-screen", 1920f / 1080f)
        assertEquals(landscape, library.active)
        assertEquals(SceneAspect.VERTICAL, library.scenes.first { it.id == "tall" }.aspect)
    }
}
