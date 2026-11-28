package com.jubersaleem.mobilegamingstreamer

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Structure rules for the Clay engine. A Compose dropShadow or innerShadow in a
 * Clay surface casts its shadow from the whole layer, text included. The ProGlass
 * rule is that text is never inside a shadow, so the Clay sources must not use them.
 */
class ClayEngineStructureTest {

    private val pkgPath = "com/jubersaleem/mobilegamingstreamer"

    private fun text(name: String): String {
        val candidates = listOf(File("app/src/main/java/$pkgPath/$name"), File("src/main/java/$pkgPath/$name"))
        return candidates.firstOrNull { it.exists() }?.readText()
            ?: error("missing $name (cwd=${File(".").absolutePath})")
    }

    @Test
    fun noClaySourceUsesAComposeShadowEffect() {
        listOf(
            "AppTheme.kt", "ClayComponents.kt", "ClayMaterial.kt", "ClayLighting.kt",
            "GlassMaterial.kt", "NeuMaterial.kt", "MgsMaterialTokens.kt", "MgsStyleEngine.kt"
        ).forEach { name ->
            val source = text(name)
            assertFalse("$name must not call dropShadow", source.contains("dropShadow("))
            assertFalse("$name must not call innerShadow", source.contains("innerShadow("))
            assertFalse("$name must not use graphics.shadow.Shadow", source.contains("graphics.shadow.Shadow"))
        }
    }

    @Test
    fun theRaisedAndInsetHelpersUseTheProglassEngine() {
        val theme = text("AppTheme.kt")
        assertTrue(theme.contains("fun clayRaisedModifier("))
        assertTrue(theme.contains("fun clayInsetModifier("))
        assertTrue(theme.contains("relief = ClayRelief.Concave"))
        assertTrue(theme.contains("clay = ClayLightTokens"))
        assertTrue(theme.contains("clay = ClayDarkTokens"))
    }

    @Test
    fun theMaterialIsDrawnBehindContentNotAroundIt() {
        // Drawn in onDrawBehind: the content is a sibling, so text is not shadowed.
        val material = text("ClayMaterial.kt")
        assertTrue(material.contains("onDrawBehind"))
        assertFalse(material.contains("onDrawWithContent"))
    }

    @Test
    fun theMaterialDispatchReadsThePaletteAndKeepsClayAsTheDefault() {
        val material = text("ClayMaterial.kt")
        assertTrue(material.contains("when (palette.material)"))
        assertTrue(material.contains("MgsMaterial.GLASS -> glassMaterial("))
        assertTrue(material.contains("MgsMaterial.NEUMORPHISM -> neumorphicMaterial("))
        assertTrue(text("AppTheme.kt").contains("val material: MgsMaterial = MgsMaterial.CLAY"))
    }

    @Test
    fun glassBlurIsGatedToApi31AndSampledFromTheBackdropNotTheContent() {
        val glass = text("GlassMaterial.kt")
        assertTrue(glass.contains("Build.VERSION.SDK_INT >= 31"))
        assertTrue(glass.contains("@RequiresApi(31)"))
        assertTrue(glass.contains("blurLayer.record("))
        assertTrue(glass.contains("drawMgsRootBackground"))
    }

    @Test
    fun interactiveComponentsRenderTheirRealStates() {
        // Every interactive clay component hands its live state to the engine, so
        // press, selection and focus reach glass and neumorphism, not just clay.
        val components = text("ClayComponents.kt")
        assertTrue(components.contains("MgsSurfaceState(pressed = pressFraction)"))
        assertTrue(components.contains("MgsSurfaceState(selected = true)"))
        assertTrue(components.contains("MgsSurfaceState(selected = checked)"))
        assertTrue(components.contains("MgsSurfaceState(focused = focused)"))
        assertTrue(components.contains("collectIsFocusedAsState()"))
    }

    @Test
    fun theFocusRingIsDrawnAboveTheMaterialForEveryStyle() {
        val material = text("ClayMaterial.kt")
        assertTrue(material.contains("surface.mgsFocusRing(palette, shape, state)"))
        assertTrue(text("MgsStyleEngine.kt").contains("drawWithContent"))
    }
}
