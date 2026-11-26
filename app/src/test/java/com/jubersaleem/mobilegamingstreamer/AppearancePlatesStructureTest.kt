package com.jubersaleem.mobilegamingstreamer

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Source-level pins for the color-plate system (redesign follow-up):
 * one plate choice re-skins the accents system-wide — in-app Compose
 * UI, the floating dashboard, and the chat glass edges — while the
 * readability surfaces (glass, text, slate stat pills, semantic
 * statuses) are never traded for style.
 */
class AppearancePlatesStructureTest {

    private fun src(path: String): String {
        // AGP runs unit tests with CWD = module dir; the kotlinc harness
        // runs from the repo root. Accept both layouts like the other
        // structure tests do.
        val file = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        ).firstOrNull { it.isFile }
        assertTrue("missing source: $path", file != null)
        return file!!.readText()
    }

    @Test
    fun theThemeAppliesTheChosenPlate() {
        val theme = src("AppTheme.kt")
        assertTrue(
            "MgsTheme must take the plate id and resolve the palette through the adapter",
            theme.contains("colorPlateId: String = ColorPlateRegistry.DEFAULT_ID") &&
                theme.contains("ColorPlateTheme.paletteFor(colorPlateId, darkTheme)")
        )
        val adapter = src("ColorPlateTheme.kt")
        assertTrue(
            "the adapter must keep the default identity and override only accents",
            adapter.contains("if (spec.isDefault) return base") &&
                adapter.contains("primary = Color(spec.lightPrimary)") &&
                adapter.contains("primary = Color(spec.darkPrimary)")
        )
        assertFalse(
            "a plate must never touch the surfaces",
            adapter.contains("background = Color(spec")
        )
    }

    @Test
    fun theChoicePersistsAndReachesEverySurface() {
        val activity = src("MainActivity.kt")
        assertTrue(
            "the activity must load, pass and persist the plate",
            activity.contains("colorPlateId = ColorPlateRegistry.decode(") &&
                activity.contains("ColorPlateRegistry.KEY_COLOR_PLATE") &&
                activity.contains("colorPlateId = colorPlateId") &&
                activity.contains("onColorPlateChange = { plateId ->")
        )
        val shell = src("AppShell.kt")
        assertTrue(
            "the shell must carry the state + action and wire the picker",
            shell.contains("val colorPlateId: String = ColorPlateRegistry.DEFAULT_ID") &&
                shell.contains("val onColorPlateChange: (String) -> Unit") &&
                shell.contains("colorPlateId = state.colorPlateId")
        )
    }

    @Test
    fun theAppearancePageRendersThePlatePicker() {
        val page = src("AppearancePage.kt")
        assertTrue(
            "the picker iterates the registry with swatches + an ACTIVE pill",
            page.contains("ColorPlateRegistry.ALL.forEach { spec ->") &&
                page.contains("ClayStatusPill(label = \"ACTIVE\", tone = ClayTone.Active)") &&
                page.contains("fun ColorPlateCard(")
        )
    }

    @Test
    fun theFloatingDashboardFollowsThePlate() {
        val service = src("overlay/FloatingControlService.kt")
        assertTrue(
            "the service reads the plate from the same prefs file",
            service.contains("internal fun currentPlateId(): String") &&
                service.contains("ColorPlateRegistry.KEY_COLOR_PLATE")
        )
        assertTrue(
            "the dashboard colours are built plate-aware",
            service.contains("DashboardColors.forTheme(isDark, currentPlateSpec())")
        )
        assertTrue(
            "the snapshot carries the plate so a change rebuilds the bar",
            service.contains("val plateId: String = ColorPlateRegistry.DEFAULT_ID") &&
                service.contains("DashSnapshot(density, screenW, screenH, isDark, currentPlateId(), usedDense)")
        )
        assertTrue(
            "the expanded panel resolves its palette through the plate",
            service.contains("get() = ColorPlateTheme.paletteFor(currentPlateId(), dashboardIsDark())")
        )
        val metrics = src("overlay/LiveDashboardMetrics.kt")
        assertTrue(
            "the plate overrides the badge gradient and the LIVE disc",
            metrics.contains("iconPillTop = plate.hudTop") &&
                metrics.contains("live = primaryInk")
        )
        // Pill staging keys on isDark, not palette identity (a plate copy
        // must not flip dark mode to light pills), and the plate overload
        // never touches the slate pills.
        assertTrue(
            "pill staging must key on isDark, not palette identity",
            metrics.contains("statPillTop = if (p.isDark) 0xFF252B3D.toInt()")
        )
        val forThemeBlock = metrics
            .substringAfter("fun forTheme(isDark: Boolean, plate: ColorPlateSpec?)")
            .substringBefore("}")
        assertFalse(
            "a plate must never re-skin the readability stat pills",
            forThemeBlock.contains("statPillTop")
        )
    }

    @Test
    fun theChatGlassWearsThePlateEdge() {
        val log = src("overlay/OverlayChatLogController.kt")
        assertTrue(
            "the chat log edge follows the plate",
            log.contains("setStroke(dp(1), service.plateAccentColor())")
        )
        val cards = src("overlay/OverlayChatCardsController.kt")
        assertTrue(
            "the glancing cards' edge follows the plate",
            cards.contains("setStroke(dp(1), service.plateAccentColor())")
        )
    }
}
