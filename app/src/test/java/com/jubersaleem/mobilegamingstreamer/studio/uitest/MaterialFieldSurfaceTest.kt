package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.jubersaleem.mobilegamingstreamer.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Actual shared controls, with synthetic non-private text, not a replacement application screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp", sdk = [34])
class MaterialFieldSurfaceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun fields(material: MgsMaterial, dark: Boolean = false) {
        var edited = "Fixture title"
        var secret = ""
        var clicks = 0
        compose.setContent { MgsTheme(darkTheme = dark, material = material) {
            val p = LocalMgsPalette.current
            var title by remember { mutableStateOf(edited) }
            var description by remember { mutableStateOf("") }
            var password by remember { mutableStateOf("") }
            Column(Modifier.fillMaxSize().drawBehind { drawMgsRootBackground(p) }.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)) {
                ClayTextField(title, { title = it; edited = it }, "Broadcast title", Modifier.fillMaxWidth().testTag("title"))
                ClayTextField(description, { description = it }, "Description", singleLine = false)
                ClayTextField(password, { password = it; secret = it }, "Private key", Modifier.fillMaxWidth().testTag("key"), password = true)
                ClayButton("Advanced settings", { clicks++ }, Modifier.fillMaxWidth().testTag("action"))
                ClayButton("Edit", {}, style = ClayButtonStyle.Raised)
            }
        } }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/reference_${material.name.lowercase()}_field_surfaces${if (dark) "_dark" else ""}.png")
        compose.onNodeWithTag("title").performTextReplacement("Updated fixture")
        compose.onNodeWithTag("title").assertIsFocused()
        assertEquals("Updated fixture", edited)
        compose.onNodeWithTag("key").performTextReplacement("fixture-only")
        assertEquals("fixture-only", secret)
        compose.onNodeWithTag("action").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, clicks)
    }

    @Test fun clayFieldsRenderAndEdit() = fields(MgsMaterial.CLAY)
    @Test fun darkLiquidGlassFieldsRenderAndEdit() = fields(MgsMaterial.GLASS, dark = true)
    @Test fun glassFieldsRenderAndEdit() = fields(MgsMaterial.GLASS)
    @Test fun neuFieldsRenderAndEdit() = fields(MgsMaterial.NEUMORPHISM)
}
