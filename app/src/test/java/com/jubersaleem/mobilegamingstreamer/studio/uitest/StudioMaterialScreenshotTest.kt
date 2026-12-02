package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.jubersaleem.mobilegamingstreamer.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Actual production material/control rendering, not generated design imagery. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h900dp", sdk = [34])
class StudioMaterialScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun render(material: MgsMaterial, dark: Boolean) {
        compose.setContent {
            MgsTheme(darkTheme = dark, material = material) {
                val p = LocalMgsPalette.current
                Column(Modifier.fillMaxSize().drawBehind { drawMgsRootBackground(p) }.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp)) {
                    ClayPageHeader("Theme studio", "${material.name} material", "Native rendering · sample controls")
                    ClaySurface {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text("Stream details", color = p.text)
                            Text("Your game. Your stage.", color = p.muted)
                            ClayButton("Edit details", {}, style = ClayButtonStyle.Raised)
                        }
                    }
                    ClayTextField("Evening gameplay", {}, "Broadcast title")
                    ClayButton("GO LIVE", {})
                    ClayButton("Secondary action", {}, style = ClayButtonStyle.Raised)
                    ClayButton("Inset control", {}, style = ClayButtonStyle.Inset)
                }
            }
        }
        compose.onNodeWithText("GO LIVE").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/renewal_${material.name.lowercase()}_${if (dark) "dark" else "light"}.png")
    }
    @Test fun clayLight() = render(MgsMaterial.CLAY, false)
    @Test fun clayDark() = render(MgsMaterial.CLAY, true)
    @Test fun glassLight() = render(MgsMaterial.GLASS, false)
    @Test fun glassDark() = render(MgsMaterial.GLASS, true)
    @Test fun neuLight() = render(MgsMaterial.NEUMORPHISM, false)
    @Test fun neuDark() = render(MgsMaterial.NEUMORPHISM, true)
}
