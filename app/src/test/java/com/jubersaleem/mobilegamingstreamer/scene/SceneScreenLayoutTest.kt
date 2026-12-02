package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SceneScreenLayoutTest {
    @Test fun portraitThirdsAreEqualAndCoverCanvasWithoutGaps() {
        val slots = listOf(SceneScreenSlot.TOP, SceneScreenSlot.MIDDLE, SceneScreenSlot.BOTTOM)
        val regions = slots.map { SceneScreenLayoutResolver.slotBounds(SceneScreenLayout(it), 1080, 1920) }
        assertEquals(listOf(640, 640, 640), regions.map { it.height })
        assertEquals(0, regions.first().top)
        assertEquals(1920, regions.last().bottom)
        assertEquals(regions[0].bottom, regions[1].top)
        assertEquals(regions[1].bottom, regions[2].top)
        assertTrue(regions.all { it.width == 1080 })
    }

    @Test fun oddCanvasThirdsHaveNoLostRows() {
        val regions = listOf(SceneScreenSlot.TOP, SceneScreenSlot.MIDDLE, SceneScreenSlot.BOTTOM)
            .map { SceneScreenLayoutResolver.slotBounds(SceneScreenLayout(it), 720, 1280) }
        assertEquals(1280, regions.sumOf { it.height })
        assertEquals(regions[0].bottom, regions[1].top)
        assertEquals(regions[1].bottom, regions[2].top)
    }

    @Test fun everySizingModeStaysInsideItsRegionAcrossOrientation() {
        for ((sw, sh) in listOf(2400 to 1080, 1080 to 2400)) {
            for ((w, h) in listOf(1080 to 1920, 1920 to 1080)) {
                for (slot in SceneScreenSlot.values()) for (sizing in SceneScreenSizing.values()) {
                    val layout = SceneScreenLayout(slot, sizing)
                    val plan = requireNotNull(SceneScreenLayoutResolver.resolve(layout, sw, sh, w, h))
                    val bounds = SceneScreenLayoutResolver.slotBounds(layout, w, h)
                    assertTrue(plan.viewport.left >= bounds.left && plan.viewport.top >= bounds.top)
                    assertTrue(plan.viewport.right <= bounds.right && plan.viewport.bottom <= bounds.bottom)
                    assertTrue(plan.window.left >= 0 && plan.window.right <= 1)
                }
            }
        }
    }

    @Test fun fitWidthHeightCompactAndCoverHaveDistinctMeaning() {
        fun plan(sizing: SceneScreenSizing) = requireNotNull(SceneScreenLayoutResolver.resolve(
            SceneScreenLayout(SceneScreenSlot.FULL, sizing), 1920, 1080, 1080, 1920))
        assertEquals(1080, plan(SceneScreenSizing.WIDTH).viewport.width)
        assertEquals(1920, plan(SceneScreenSizing.HEIGHT).viewport.height)
        assertEquals(1920, plan(SceneScreenSizing.COVER).viewport.height)
        assertTrue(plan(SceneScreenSizing.COMPACT).viewport.width < plan(SceneScreenSizing.FIT).viewport.width)
        assertEquals(SceneSourceWindow(), plan(SceneScreenSizing.FIT).window)
        assertTrue(plan(SceneScreenSizing.COVER).window.width < 1.0)
    }

    @Test fun screenOnlySceneSurvivesStoreDeliveryAndSwitchGates() {
        val scene = StreamScene("only-screen", "Gameplay", emptyList(), SceneDesignOrientation.PORTRAIT,
            SceneScreenLayout(SceneScreenSlot.MIDDLE, SceneScreenSizing.WIDTH))
        val encoded = SceneConfigCodec.encodeScene(scene)
        assertTrue(encoded.startsWith("v11\n"))
        assertEquals(scene, SceneConfigCodec.decodeScene(encoded))
        assertTrue(SceneConfigCodec.hasRenderableScene(encoded))
        assertTrue(com.jubersaleem.mobilegamingstreamer.capture.VideoSourcePolicy.shouldUseSceneSource(
            explicitSceneExtra = false, streamableSpecCount = 0, pristineDefaultScene = false,
            screenLayoutPresent = true))
        assertEquals(encoded, SceneConfigCodec.activeSceneEncoding(listOf(scene), scene.id))
        assertEquals(SwitchAction.SWAP_TO_SCENE, SceneSwitchPlanner.resolve(SwitchCurrent.Screen, encoded))
        assertEquals(SwitchAction.IN_PLACE, SceneSwitchPlanner.resolve(SwitchCurrent.SceneConfig(encoded),
            SceneConfigCodec.encodeScene(scene.copy(screenLayout = SceneScreenLayout(sizing = SceneScreenSizing.COVER)))))
    }

    @Test fun legacyScenesRetainOldEncodingAndDamagedLayoutNeverClaimsSuccess() {
        val legacy = SceneConfigCodec.defaultScene()
        assertTrue(SceneConfigCodec.encodeScene(legacy).startsWith("v10\n"))
        assertTrue(requireNotNull(SceneConfigCodec.decodeScene(SceneConfigCodec.encodeScene(legacy))).screenLayout.isLegacy)
        assertFalse(SceneConfigCodec.hasRenderableScene("v11\nscene:x\tX\tPORTRAIT\ncapture:bad"))
        assertNull(SceneScreenLayout.parse("TOP,unknown"))
        assertNotNull(SceneScreenLayout.parse("TOP,FIT"))
    }
    @Test fun portraitAndLandscapeKeepIndependentScreenLayouts() {
        val portrait = StreamScene("s", "S", emptyList(), SceneDesignOrientation.PORTRAIT,
            SceneScreenLayout(SceneScreenSlot.TOP, SceneScreenSizing.FIT))
        val landscape = portrait.switchDesignOrientation(SceneDesignOrientation.LANDSCAPE)
            .copy(screenLayout = SceneScreenLayout(sizing = SceneScreenSizing.COVER))
        val restored = landscape.switchDesignOrientation(SceneDesignOrientation.PORTRAIT)
        assertEquals(portrait.screenLayout, restored.screenLayout)
        assertEquals(landscape.screenLayout, restored.forOutputOrientation(SceneDesignOrientation.LANDSCAPE).screenLayout)
        assertEquals(restored, SceneConfigCodec.decodeScene(SceneConfigCodec.encodeScene(restored)))
    }

}
