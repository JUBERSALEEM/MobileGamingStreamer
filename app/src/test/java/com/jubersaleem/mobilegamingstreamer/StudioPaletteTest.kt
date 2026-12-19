package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Studio colour themes: every ink and label reaches WCAG 4.5:1 on every backdrop,
 * every colour family follows the Dark / Light setting, and DEFAULT remains compatible.
 */
class StudioPaletteTest {

    private fun ratio(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    /** Every surface a studio ink can sit on, including the soft status fills. */
    private fun backdrops(p: MgsPalette): List<Pair<String, Color>> = listOf(
        "background" to p.background,
        "surface" to p.surface,
        "surfaceDeep" to p.surfaceDeep,
        "elevated" to p.elevated,
        "inset" to p.inset,
        "primarySoft" to p.primarySoft,
        "accentSoft" to p.accentSoft,
        "successSoft" to p.successSoft,
        "warningSoft" to p.warningSoft,
        "dangerSoft" to p.dangerSoft
    )

    private fun inks(p: MgsPalette): List<Pair<String, Color>> = listOf(
        "text" to p.text,
        "muted" to p.muted,
        "disabled" to p.disabled,
        "primaryInk" to p.primaryInk,
        "secondaryInk" to p.secondaryInk,
        "accent" to p.accent,
        "success" to p.success,
        "warning" to p.warning,
        "danger" to p.danger
    )

    /** Configurable families with a StudioSpec; DEFAULT and MATTE_BLACK have dedicated contracts below. */
    private fun specBackedPalettes(): List<StudioPalette> = StudioPalette.values().filter { it.spec != null }

    private fun allStudioPalettes(): List<StudioPalette> = StudioPalette.values().toList()

    @Test
    fun everySpecBackedStudioInkReachesAaOnEveryBackdrop() {
        val failures = mutableListOf<String>()
        for (choice in specBackedPalettes()) {
            val p = choice.palette(darkTheme = true)
            for ((inkName, ink) in inks(p)) {
                for ((backName, back) in backdrops(p)) {
                    val r = ratio(ink, back)
                    if (r < 4.5) failures += "${choice.name} $inkName on $backName = ${"%.2f".format(r)}"
                }
            }
        }
        assertTrue("Studio ink below 4.5:1: $failures", failures.isEmpty())
    }

    @Test
    fun accentButtonLabelReachesAaOnTheAccentFill() {
        for (choice in allStudioPalettes()) {
            val p = choice.palette(darkTheme = false)
            val r = ratio(p.onPrimary, p.primary)
            assertTrue("${choice.name} label on accent = ${"%.2f".format(r)}", r >= 4.5)
        }
    }

    @Test
    fun balancedPrimaryActionStopsKeepTheirLabelAtAaAcrossMaterialsAndModes() {
        for (family in StudioPalette.values()) {
            for (dark in listOf(false, true)) {
                for (material in MgsMaterial.values()) {
                    val palette = resolveStudioPalette(family, dark, material)
                    assertTrue("${family.name} $material primary label", ratio(palette.onPrimary, palette.primary) >= 4.5)
                    assertTrue("${family.name} $material gradient end",
                        ratio(palette.onPrimary, palette.safePrimaryGradientEnd()) >= 4.5)
                }
            }
        }
    }

    @Test
    fun everyColourFamilyFollowsTheModeSetting() {
        for (choice in allStudioPalettes()) {
            assertTrue(choice.name, choice.palette(true).isDark)
            assertTrue(choice.name, !choice.palette(false).isDark)
        }
    }

    @Test
    fun allColourFamiliesHaveLightSurfaces() {
        for (choice in allStudioPalettes()) {
            assertTrue(choice.name, choice.palette(darkTheme = false).surface.luminance() > .45f)
        }
    }

    @Test
    fun freshInstallGraphiteUsesBlueIndigoActionsAndContrastSafeCyanInformation() {
        for (dark in listOf(false, true)) {
            val palette = resolveStudioPalette(StudioPalette.MATTE_BLACK, dark, MgsMaterial.CLAY)
            assertEquals(dark, palette.isDark)
            assertEquals(Color(0xFF2563EB), palette.primary)
            assertEquals(Color(0xFF5143B9), palette.primaryDeep)
            assertEquals(if (dark) Color(0xFF46C8D8) else Color(0xFF095A74), palette.accent)
            assertEquals(Color.White, palette.onPrimary)
            assertTrue("blue action label", ratio(palette.onPrimary, palette.primary) >= 4.5)
            assertTrue("indigo gradient label", ratio(palette.onPrimary, palette.safePrimaryGradientEnd()) >= 4.5)
            for ((inkName, ink) in inks(palette)) {
                for ((backName, back) in backdrops(palette)) {
                    assertTrue("MATTE_BLACK dark=$dark $inkName on $backName = ${ratio(ink, back)}",
                        ratio(ink, back) >= 4.5)
                }
            }
            val semanticBase = if (dark) ClayDarkPalette else ClayPalette
            assertEquals("live status remains semantic green", semanticBase.secondary, palette.secondary)
            assertTrue("success remains green", palette.success.green > palette.success.red && palette.success.green > palette.success.blue)
            assertTrue("warning remains amber", palette.warning.red > palette.warning.green && palette.warning.green > palette.warning.blue)
            assertTrue("warning deep remains amber", palette.warningDeep.red > palette.warningDeep.green && palette.warningDeep.green > palette.warningDeep.blue)
            assertTrue("danger remains red", palette.danger.red > palette.danger.green && palette.danger.red > palette.danger.blue)
            assertTrue("danger deep remains red", palette.dangerDeep.red > palette.dangerDeep.green && palette.dangerDeep.red > palette.dangerDeep.blue)
        }
    }

    @Test
    fun defaultFollowsTheModeAndKeepsTheShippedPalettes() {
        assertEquals(ClayPalette, StudioPalette.DEFAULT.palette(darkTheme = false))
        assertEquals(ClayDarkPalette, StudioPalette.DEFAULT.palette(darkTheme = true))
    }

    @Test
    fun studioPalettesAreDistinctFromEachOther() {
        val texts = allStudioPalettes().map { it.palette(darkTheme = true).primary }
        assertEquals(texts.size, texts.toSet().size)
        assertNotEquals(ClayPalette.primary, ClayDarkPalette.primary)
    }

    @Test
    fun skyBlueClayRemainsSelectableAndReadableInBothModes() {
        for (dark in listOf(false, true)) {
            val p = resolveStudioPalette(StudioPalette.SLATE, dark, MgsMaterial.CLAY)
            assertEquals(dark, p.isDark)
            for (background in listOf(p.background, p.surface, p.elevated, p.inset)) {
                assertTrue("sky text contrast dark=$dark", ratio(p.text, background) >= 4.5)
                assertTrue("sky muted contrast dark=$dark", ratio(p.muted, background) >= 4.5)
            }
            assertTrue(ratio(p.onPrimary, p.primary) >= 4.5)
        }
    }

    @Test
    fun decodeFallsBackToDefaultAndAcceptsEachName() {
        assertEquals(StudioPalette.MATTE_BLACK, ThemePrefs.decodePalette(null))
        assertEquals(StudioPalette.DEFAULT, ThemePrefs.decodePalette("nonsense"))
        assertEquals(StudioPalette.SLATE, ThemePrefs.decodePalette(" slate "))
        for (choice in StudioPalette.values()) {
            assertEquals(choice, ThemePrefs.decodePalette(ThemePrefs.encodePalette(choice)))
        }
    }
}
