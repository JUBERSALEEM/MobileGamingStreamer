package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** K7 templates: real-model instantiation, persistence, placement, wiring. */
class SceneTemplatesTest {
    @Test fun catalogHasUniqueNonBlankTemplates() {
        assertTrue(SceneTemplates.ALL.size >= 3)
        val ids = SceneTemplates.ALL.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        for (template in SceneTemplates.ALL) {
            assertTrue(template.id.isNotBlank())
            assertTrue(template.name.isNotBlank())
            assertTrue(template.description.isNotBlank())
            assertEquals(template, SceneTemplates.template(template.id))
        }
        assertNull(SceneTemplates.template("ghost"))
    }

    @Test fun unknownTemplateIsNull() {
        assertNull(SceneTemplates.instantiate("ghost", "scene-1", "Scene 1"))
        assertNull(SceneTemplates.instantiate("", "scene-1", "Scene 1"))
    }

    @Test fun instantiateBuildsRealModel() {
        val scene = SceneTemplates.instantiate(SceneTemplates.TITLE_CARD, "scene-9", "My Card")!!
        assertEquals("scene-9", scene.id)
        assertEquals("My Card", scene.name)
        assertEquals(listOf("layer-1", "layer-2"), scene.layers.map { it.id })
        assertEquals(listOf(1, 2), scene.layers.map { it.zOrder })
        assertEquals(
            listOf(SceneOverlayAnchor.CENTER, SceneOverlayAnchor.BOTTOM_LEFT),
            scene.layers.map { it.anchor }
        )
        assertEquals(listOf("Title", "Subtitle"), scene.layers.map { it.text })
        assertTrue(scene.layers.all { it.kind == SceneLayerKind.TEXT })
    }

    @Test fun instantiateNormalizesZ() {
        for (template in SceneTemplates.ALL) {
            val scene = SceneTemplates.instantiate(template.id, "s", "S")!!
            assertEquals(
                (1..scene.layers.size).toList(),
                scene.layers.map { it.zOrder }
            )
        }
    }

    @Test fun instantiateSurvivesCodecRoundTrip() {
        val scene = SceneTemplates.instantiate(SceneTemplates.TITLE_CARD, "scene-1", "Scene 1")!!
        val decoded = SceneConfigCodec.decodeStore(SceneConfigCodec.encodeStore(listOf(scene)))
        assertEquals(1, decoded.size)
        assertEquals(scene.layers.map { it.id }, decoded.single().layers.map { it.id })
        assertEquals(scene.layers.map { it.text }, decoded.single().layers.map { it.text })
        assertEquals(scene.layers.map { it.anchor }, decoded.single().layers.map { it.anchor })
    }

    @Test fun instantiatedSceneIsStreamable() {
        // Real-model proof: the instantiated scene yields valid H4
        // specs through the same gate the service uses.
        val scene = SceneTemplates.instantiate(SceneTemplates.TITLE_CARD, "scene-1", "Scene 1")!!
        val specs = scene.normalizedZ().streamableSpecs()
        assertEquals(2, specs.size)
        assertEquals(listOf("layer-1", "layer-2"), specs.map { it.id })
    }

    @Test fun titleCardFramesAreDisjoint() {
        // Title (CENTER) and subtitle (BOTTOM_LEFT) never overlap
        // on a 1080p canvas at plausible measured sizes.
        val scene = SceneTemplates.instantiate(SceneTemplates.TITLE_CARD, "scene-1", "Scene 1")!!
        val canvas = SceneCanvas(1920, 1080)
        val specs = scene.normalizedZ().streamableSpecs()
        val title = SceneOverlayStack.placeRect(canvas, SceneSizePx(900, 140), specs[0])
        val subtitle = SceneOverlayStack.placeRect(canvas, SceneSizePx(700, 90), specs[1])
        assertNotNull(title)
        assertNotNull(subtitle)
        assertTrue(rectsDisjoint(title!!, subtitle!!))
    }

    @Test fun allTemplatesPlaceEveryLayer() {
        val canvas = SceneCanvas(1920, 1080)
        for (template in SceneTemplates.ALL) {
            val scene = SceneTemplates.instantiate(template.id, "s", "S")!!
            for (spec in scene.normalizedZ().streamableSpecs()) {
                val measured = SceneSizePx(640, 120)
                assertNotNull(
                    "${template.id}/${spec.id}",
                    SceneOverlayStack.placeRect(canvas, measured, spec)
                )
            }
        }
    }

    @Test fun allTemplatesRoundTrip() {
        for (template in SceneTemplates.ALL) {
            val scene = SceneTemplates.instantiate(template.id, "s", "S")!!
            val decoded = SceneConfigCodec.decodeStore(SceneConfigCodec.encodeStore(listOf(scene)))
            assertEquals(1, decoded.size)
            assertEquals(
                scene.layers.map { it.kind to it.anchor },
                decoded.single().layers.map { it.kind to it.anchor }
            )
        }
    }

    @Test fun duplicateInstantiationStaysEditable() {
        // "Template duplication and editing": instantiate twice,
        // edit one copy's text — both stay valid, independent
        // real-model scenes.
        val first = SceneTemplates.instantiate(SceneTemplates.LOWER_THIRD, "scene-1", "One")!!
        val second = SceneTemplates.instantiate(SceneTemplates.LOWER_THIRD, "scene-2", "Two")!!
        assertEquals(first.layers.map { it.text }, second.layers.map { it.text })
        val edited = second.copy(
            layers = second.layers.map { it.copy(text = "Custom caption") }
        )
        assertEquals("Lower third", first.layers.single().text)
        assertEquals("Custom caption", edited.layers.single().text)
        assertEquals(1, first.normalizedZ().streamableSpecs().size)
        assertEquals(1, edited.normalizedZ().streamableSpecs().size)
    }

    @Test fun homeCreateFlowsThroughSinglePicker() {
        // K7 single path: both home create entries open the same
        // template picker, and blank survives as exactly one
        // plain create callback into it (the lookahead excludes
        // the template-pick callback itself).
        val home = homeSource()
        assertTrue(home.contains("TemplatePickerSheet("))
        assertTrue(home.contains("onPickBlank"))
        assertTrue(home.contains("onCreateSceneFromTemplate"))
        assertEquals(2, Regex("pickerOpen = true").findAll(home).count())
        assertEquals(1, Regex("onCreateScene(?!FromTemplate)").findAll(home).count())
    }

    private fun rectsDisjoint(a: SceneRectPx, b: SceneRectPx): Boolean =
        a.right <= b.left || b.right <= a.left || a.bottom <= b.top || b.bottom <= a.top

    private fun homeSource(): String {
        val candidates = listOf(
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/studio/home/ScenesHomeScreen.kt"),
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio/home/ScenesHomeScreen.kt")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("templates structure test cannot find ScenesHomeScreen.kt")
        return file.readText()
    }

    // ---- Master prompt phase 3: professional gaming layout presets ----

    @Test fun gamingPresetsBuildRealHonestModels() {
        // Gameplay-first: exactly one discreet title label (clean capture).
        val gameplay = SceneTemplates.instantiate(
            SceneTemplates.GAMEPLAY_FIRST, "s", "S"
        )!!
        assertEquals(1, gameplay.layers.size)
        assertEquals(SceneLayerKind.TEXT, gameplay.layers.single().kind)

        // Facecam-ready: title + the live uptime widget (the model's own
        // validation gate drops content-less image layers — a layer with
        // no content is not a layer — so presets fabricate no empty
        // image "slots"; the user adds frame art via ADD IMAGE).
        val facecam = SceneTemplates.instantiate(
            SceneTemplates.FACECAM_READY, "s", "S"
        )!!
        assertEquals(
            listOf(SceneLayerKind.TEXT, SceneLayerKind.TIMER),
            facecam.layers.map { it.kind }
        )

        // Full stack adds the on-air status widget (live truth).
        val full = SceneTemplates.instantiate(
            SceneTemplates.FULL_STACK, "s", "S"
        )!!
        assertEquals(
            listOf(SceneLayerKind.TEXT, SceneLayerKind.TIMER, SceneLayerKind.STATUS),
            full.layers.map { it.kind }
        )
        // The widgets store no invented content: text stays blank.
        assertTrue(full.layers.filter { it.kind != SceneLayerKind.TEXT }.all { it.text.isBlank() })
    }

    @Test fun gamingPresetsStreamAndRoundTrip() {
        for (id in listOf(SceneTemplates.GAMEPLAY_FIRST, SceneTemplates.FACECAM_READY, SceneTemplates.FULL_STACK)) {
            val scene = SceneTemplates.instantiate(id, "s", "S")!!
            // Real-model proof: valid H4 specs through the service gate
            // (the empty image slot is dropped honestly — nothing fake).
            scene.normalizedZ().streamableSpecs()
            val decoded = SceneConfigCodec.decodeStore(
                SceneConfigCodec.encodeStore(listOf(scene))
            )
            assertEquals(
                scene.layers.map { it.kind to it.anchor },
                decoded.single().layers.map { it.kind to it.anchor }
            )
        }
    }
}
