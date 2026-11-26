package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The color-plate registry contract: curated, complete, contrast-safe,
 * persistence-safe. These tests enforce the plate documentation's
 * contrast rules (ink on soft ≥ 4.5, label on primary ≥ 3.0, white on
 * the HUD badge ≥ 2.5) so a future plate can never ship unreadable.
 */
class ColorPlateSpecTest {

    private val plates = ColorPlateRegistry.ALL

    @Test
    fun theRegistryIsCuratedAndOrdered() {
        assertTrue("at least six plates", plates.size >= 6)
        assertEquals("the shipped look is first", "CLAY", plates.first().id)
        assertEquals(
            "ids unique",
            plates.size,
            plates.map { it.id }.toSet().size
        )
        assertEquals(
            "labels unique",
            plates.size,
            plates.map { it.label }.toSet().size
        )
        assertTrue(
            "every plate has a hint",
            plates.all { it.hint.isNotBlank() && it.label.isNotBlank() }
        )
        assertEquals("CLAY is the default", "CLAY", ColorPlateRegistry.DEFAULT_ID)
        assertTrue("only the shipped look is default", plates.count { it.isDefault } == 1)
    }

    @Test
    fun everyColorIsOpaqueArgb() {
        for (plate in plates) {
            val fields = listOf(
                plate.lightPrimary, plate.lightPrimaryDeep, plate.lightPrimaryInk,
                plate.lightPrimarySoft, plate.lightOnPrimary, plate.lightSecondary,
                plate.lightSecondaryDeep, plate.lightSecondaryInk, plate.lightAccent,
                plate.lightAccentDeep, plate.lightAccentSoft,
                plate.darkPrimary, plate.darkPrimaryDeep, plate.darkPrimaryInk,
                plate.darkPrimarySoft, plate.darkOnPrimary, plate.darkSecondary,
                plate.darkSecondaryDeep, plate.darkSecondaryInk, plate.darkAccent,
                plate.darkAccentDeep, plate.darkAccentSoft,
                plate.hudTop, plate.hudMid, plate.hudBottom
            )
            for (c in fields) {
                assertEquals(
                    "${plate.id}: every accent is fully opaque",
                    0xFF, (c ushr 24) and 0xFF
                )
            }
        }
    }

    @Test
    fun accentInkIsReadableOnItsSoftSurfaceInBothModes() {
        for (plate in plates) {
            val lightRatio = ColorPlateRegistry.contrastRatio(
                plate.lightPrimaryInk, plate.lightPrimarySoft
            )
            assertTrue(
                "${plate.id}: light ink on soft must be >= 4.5, was $lightRatio",
                lightRatio >= 4.5
            )
            val darkRatio = ColorPlateRegistry.contrastRatio(
                plate.darkPrimaryInk, plate.darkPrimarySoft
            )
            assertTrue(
                "${plate.id}: dark ink on soft must be >= 4.5, was $darkRatio",
                darkRatio >= 4.5
            )
        }
    }

    @Test
    fun buttonLabelsAreReadableOnPrimaryInBothModes() {
        for (plate in plates) {
            val lightRatio = ColorPlateRegistry.contrastRatio(
                plate.lightOnPrimary, plate.lightPrimary
            )
            assertTrue(
                "${plate.id}: light label on primary must be >= 3.0, was $lightRatio",
                lightRatio >= 3.0
            )
            val darkRatio = ColorPlateRegistry.contrastRatio(
                plate.darkOnPrimary, plate.darkPrimary
            )
            assertTrue(
                "${plate.id}: dark label on primary must be >= 3.0, was $darkRatio",
                darkRatio >= 3.0
            )
        }
    }

    @Test
    fun whiteIconIsVisibleOnTheHudBadge() {
        for (plate in plates) {
            val ratio = ColorPlateRegistry.contrastRatio(0xFFFFFFFF.toInt(), plate.hudMid)
            assertTrue(
                "${plate.id}: white on the badge must be >= 2.5, was $ratio",
                ratio >= 2.5
            )
        }
    }

    @Test
    fun platesDifferMeaningfullyFromEachOtherAndAcrossModes() {
        for (plate in plates) {
            assertNotEquals(
                "${plate.id}: primary and secondary must differ in light",
                plate.lightPrimary, plate.lightSecondary
            )
            assertNotEquals(
                "${plate.id}: primary and secondary must differ in dark",
                plate.darkPrimary, plate.darkSecondary
            )
        }
        // At least the non-default plates must change the light primary
        // relative to the shipped look.
        val clay = plates.first()
        val others = plates.drop(1)
        assertTrue(
            "every non-default plate changes the light primary",
            others.all { it.lightPrimary != clay.lightPrimary }
        )
    }

    @Test
    fun persistenceVocabularyIsForgiving() {
        assertEquals("CLAY", ColorPlateRegistry.decode(null))
        assertEquals("CLAY", ColorPlateRegistry.decode(""))
        assertEquals("CLAY", ColorPlateRegistry.decode("NONSENSE"))
        assertEquals("VIOLET", ColorPlateRegistry.decode("violet"))
        assertEquals("VIOLET", ColorPlateRegistry.decode(" violet "))
        assertEquals("CLAY", ColorPlateRegistry.decode("clay"))
        assertEquals("OCEAN", ColorPlateRegistry.encode("ocean"))
        // byId: unknown yields null (callers decide), known yields the spec.
        assertNull(ColorPlateRegistry.byId("nope"))
        assertEquals("EMERALD", ColorPlateRegistry.byId("emerald")?.id)
    }

    @Test
    fun contrastHelpersAreSane() {
        assertEquals(1.0, ColorPlateRegistry.relativeLuminance(0xFFFFFFFF.toInt()), 1e-9)
        assertEquals(0.0, ColorPlateRegistry.relativeLuminance(0xFF000000.toInt()), 1e-9)
        assertEquals(21.0, ColorPlateRegistry.contrastRatio(0xFFFFFFFF.toInt(), 0xFF000000.toInt()), 0.1)
        assertTrue(ColorPlateRegistry.contrastRatio(0xFF888888.toInt(), 0xFF888888.toInt()) == 1.0)
    }
}
