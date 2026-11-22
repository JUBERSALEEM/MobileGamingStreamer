package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** K7 themes: capture, CRUD, application, persistence codec. */
class SceneThemesTest {
    private fun layer(
        id: String = "l",
        kind: SceneLayerKind = SceneLayerKind.TEXT,
        textColor: Int = 0xFF112233.toInt(),
        backgroundColor: Int? = 0xCC445566.toInt(),
        borderColor: Int = 0xFF778899.toInt(),
        shadowColor: Int = 0x99AABBCC.toInt()
    ) = StreamSceneLayer(
        id = id, text = id, anchor = SceneOverlayAnchor.CENTER,
        zOrder = 1, marginPx = 24, maxWidthPx = 1920, alpha = 1f, kind = kind,
        textColor = textColor, backgroundColor = backgroundColor,
        borderColor = borderColor, shadowColor = shadowColor
    )

    @Test fun createThemeAppendsWithFreshId() {
        val created = SceneThemes.createTheme(
            emptyList(), "Brand", textColor = 0xFFFF0000.toInt()
        )!!
        assertEquals(1, created.size)
        assertEquals("theme-1", created.single().id)
        assertEquals("Brand", created.single().name)
        assertEquals(0xFFFF0000.toInt(), created.single().textColor)
        assertEquals(null, created.single().backgroundColor)
        val again = SceneThemes.createTheme(created, "Brand 2")!!
        assertEquals("theme-2", again.last().id)
    }

    @Test fun createThemeRefusesAtCap() {
        val full = (1..MAX_STORED_THEMES).map {
            StreamSceneTheme(id = "theme-$it", name = "T$it")
        }
        assertNull(SceneThemes.createTheme(full, "Overflow"))
        assertNull(SceneThemes.captureTheme(full, "Overflow", listOf(layer())))
    }

    @Test fun captureThemeCopiesFirstTextLayer() {
        val layers = listOf(
            layer("img", SceneLayerKind.IMAGE, textColor = 0xFF000000.toInt()),
            layer("txt", SceneLayerKind.TEXT)
        )
        val captured = SceneThemes.captureTheme(emptyList(), "From scene", layers)!!
        val theme = captured.single()
        assertEquals("theme-1", theme.id)
        assertEquals("From scene", theme.name)
        // The IMAGE donor is skipped (it shows no text color).
        assertEquals(0xFF112233.toInt(), theme.textColor)
        assertEquals(0xCC445566.toInt(), theme.backgroundColor)
        assertEquals(0xFF778899.toInt(), theme.borderColor)
        assertEquals(0x99AABBCC.toInt(), theme.shadowColor)
        // Capture copies — the donor keeps its style.
        assertEquals(0xFF112233.toInt(), layers[1].textColor)
    }

    @Test fun captureThemeDefaultsWithoutTextLayer() {
        val captured = SceneThemes.captureTheme(
            emptyList(), "  ", listOf(layer("img", SceneLayerKind.IMAGE))
        )!!
        val theme = captured.single()
        assertEquals(REPAIRED_THEME_NAME, theme.name)
        assertEquals(TEXT_COLOR_DEFAULT, theme.textColor)
        assertEquals(null, theme.backgroundColor)
        assertEquals(BORDER_COLOR_DEFAULT, theme.borderColor)
        assertEquals(SHADOW_COLOR_DEFAULT, theme.shadowColor)
    }

    @Test fun renameThemeRepairsAndIgnoresUnknown() {
        val themes = listOf(StreamSceneTheme(id = "theme-1", name = "Old"))
        assertEquals("New", SceneThemes.renameTheme(themes, "theme-1", "New").single().name)
        assertEquals(
            REPAIRED_THEME_NAME,
            SceneThemes.renameTheme(themes, "theme-1", "   ").single().name
        )
        assertEquals(themes, SceneThemes.renameTheme(themes, "ghost", "X"))
    }

    @Test fun deleteThemeIgnoresUnknown() {
        val themes = listOf(StreamSceneTheme(id = "theme-1", name = "Old"))
        assertEquals(emptyList<StreamSceneTheme>(), SceneThemes.deleteTheme(themes, "theme-1"))
        assertEquals(themes, SceneThemes.deleteTheme(themes, "ghost"))
    }

    @Test fun applyToLayersThemesTextKindsFully() {
        val theme = StreamSceneTheme(
            id = "theme-1", name = "Brand",
            textColor = 0xFFFF0000.toInt(), backgroundColor = 0xCC00FF00.toInt(),
            borderColor = 0xFF0000FF.toInt(), shadowColor = 0x99000000.toInt()
        )
        val styled = SceneThemes.applyToLayers(listOf(layer("t")), theme).single()
        assertEquals(0xFFFF0000.toInt(), styled.textColor)
        assertEquals(0xCC00FF00.toInt(), styled.backgroundColor)
        assertEquals(0xFF0000FF.toInt(), styled.borderColor)
        assertEquals(0x99000000.toInt(), styled.shadowColor)
        // Clock/timer show text too.
        val clocked = SceneThemes.applyToLayers(
            listOf(layer("c", SceneLayerKind.CLOCK)), theme
        ).single()
        assertEquals(0xFFFF0000.toInt(), clocked.textColor)
    }

    @Test fun applyToLayersKeepsImageTextColor() {
        val theme = StreamSceneTheme(
            id = "theme-1", name = "Brand", textColor = 0xFFFF0000.toInt()
        )
        val styled = SceneThemes.applyToLayers(
            listOf(layer("img", SceneLayerKind.IMAGE, textColor = 0xFF123456.toInt())), theme
        ).single()
        // Shared chrome lands; image text color is untouched.
        assertEquals(0xFF123456.toInt(), styled.textColor)
        assertEquals(null, styled.backgroundColor)
        assertEquals(BORDER_COLOR_DEFAULT, styled.borderColor)
    }

    @Test fun applyToLayersPreservesIdentityAndGeometry() {
        val theme = StreamSceneTheme(id = "theme-1", name = "Brand")
        val before = layer("l1").copy(sourceId = "source-9")
        val after = SceneThemes.applyToLayers(listOf(before), theme).single()
        assertEquals(before.id, after.id)
        assertEquals(before.text, after.text)
        assertEquals(before.anchor, after.anchor)
        assertEquals(before.zOrder, after.zOrder)
        assertEquals(before.marginPx, after.marginPx)
        assertEquals(before.transform, after.transform)
        assertEquals("source-9", after.sourceId)
    }

    @Test fun codecRoundTrip() {
        val themes = listOf(
            StreamSceneTheme(
                id = "theme-1", name = "Brand",
                textColor = 0xFFFF0000.toInt(), backgroundColor = 0xCC00FF00.toInt(),
                borderColor = 0xFF0000FF.toInt(), shadowColor = 0x99000000.toInt()
            ),
            StreamSceneTheme(id = "theme-2", name = "Plain")
        )
        val decoded = SceneThemes.decodeThemes(SceneThemes.encodeThemes(themes))
        assertEquals(themes, decoded)
    }

    @Test fun decodeIsCorruptTolerant() {
        assertEquals(emptyList<StreamSceneTheme>(), SceneThemes.decodeThemes(null))
        assertEquals(emptyList<StreamSceneTheme>(), SceneThemes.decodeThemes("garbage"))
        assertEquals(
            emptyList<StreamSceneTheme>(),
            SceneThemes.decodeThemes("themes:v0\ntheme:theme-1\tT\t1\t\t2\t3")
        )
        val mixed = "themes:v1\n" +
            "theme:theme-1\tGood\t-1\t\t-2\t-3\n" +
            "not-a-theme-row\n" +
            "theme:theme-1\tDupe\t-1\t\t-2\t-3\n" +
            "theme:theme-2\tBadColor\tnotacolor\t\t-2\t-3\n" +
            "theme:theme-3\tBadBg\t-1\tnotacolor\t-2\t-3\n" +
            "theme:theme-4\tShort\t-1\t-2\n" +
            "theme:theme-5\tGood2\t-1\t\t-2\t-3"
        val decoded = SceneThemes.decodeThemes(mixed)
        assertEquals(listOf("theme-1", "theme-5"), decoded.map { it.id })
        assertEquals("Good", decoded.first().name)
    }

    @Test fun freshThemeNameSkipsUsed() {
        assertEquals("Theme 1", SceneThemes.freshThemeName(emptyList()))
        val themes = listOf(
            StreamSceneTheme(id = "theme-1", name = "Theme 1"),
            StreamSceneTheme(id = "theme-2", name = "Theme 2")
        )
        assertEquals("Theme 3", SceneThemes.freshThemeName(themes))
        assertEquals(REPAIRED_THEME_NAME, SceneThemes.repairedName(""))
        assertEquals("A".repeat(MAX_THEME_NAME_CHARS), SceneThemes.repairedName("A".repeat(99)))
    }
}
