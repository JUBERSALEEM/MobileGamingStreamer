package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.arcstream.studio.ui.model.*
import com.jubersaleem.mobilegamingstreamer.NeuNavDock
import com.jubersaleem.mobilegamingstreamer.clayNavItems
import com.jubersaleem.mobilegamingstreamer.MgsMaterial
import com.jubersaleem.mobilegamingstreamer.MgsTheme
import com.jubersaleem.mobilegamingstreamer.studio.ReferenceSceneStudio
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Real replacement UI and model. Fixtures contain text, not fabricated captured video. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h1000dp", sdk = [34])
class SceneStudioScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private fun show(name: String, aspect: SceneAspect, edit: Boolean, layers: Boolean, count: Int = 1,
        material: MgsMaterial = MgsMaterial.CLAY) {
        val library = SceneStudioState().apply {
            restore(SceneStore.Snapshot((1..count).map { index -> SceneState("s$index", "Fixture $index", aspect,
                sources = if (!layers) emptyList() else listOf(
                    SceneLayer("title", "Gameplay", SceneSourceKind.TEXT, .08f, .12f, .84f, .16f),
                    SceneLayer("caption", "Local scene draft", SceneSourceKind.TEXT, .12f, .72f, .76f, .12f))) }, "s1", count, 2))
        }
        compose.setContent { MgsTheme(material = material) {
            ReferenceSceneStudio(false, {}, {}, onMaterial = {}, libraryOverride = library, saveOverride = { true },
                initialEditorId = if (edit) "s1" else null,
                bottomNavigation = { NeuNavDock(clayNavItems, "SCENES", {}, softSelected = true) })
        } }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithTag(if (edit) "reference_scene_editor" else "reference_scenes_home").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/reference_scene_$name.png")
    }
    @Test fun scenesHomeMulti() = show("home_multi", SceneAspect.VERTICAL, false, true, 3)
    @Test fun scenesHomeEmptyCanvas() = show("home_blank", SceneAspect.VERTICAL, false, false)
    @Test fun sceneEditorEmpty() = show("editor_blank", SceneAspect.VERTICAL, true, false)
    @Test fun sceneEditorPortraitLayers() = show("editor_portrait", SceneAspect.VERTICAL, true, true)
    @Test fun sceneEditorLandscapeLayers() = show("editor_wide", SceneAspect.HORIZONTAL, true, true)
    @Test fun sceneEditorNeuPortrait() = show("editor_neu_portrait", SceneAspect.VERTICAL, true, true, material = MgsMaterial.NEUMORPHISM)
    @Test @Config(qualifiers = "w1000dp-h411dp", sdk = [34])
    fun sceneEditorNeuLandscape() = show("editor_neu_wide", SceneAspect.HORIZONTAL, true, true, material = MgsMaterial.NEUMORPHISM)
    @Test @Config(qualifiers = "w411dp-h880dp", sdk = [34])
    fun sceneHomeReferenceClay() = show("home_reference_clay", SceneAspect.VERTICAL, false, true)
    @Test @Config(qualifiers = "w411dp-h880dp", sdk = [34])
    fun sceneHomeReferenceNeu() = show("home_reference_neu", SceneAspect.VERTICAL, false, false, material = MgsMaterial.NEUMORPHISM)
    @Test @Config(qualifiers = "w880dp-h411dp", sdk = [34])
    fun sceneHomeReferenceWide() = show("home_reference_wide", SceneAspect.HORIZONTAL, false, true)

    @Test fun sceneEditorGlassPortrait() = show("editor_glass_portrait", SceneAspect.VERTICAL, true, true, material = MgsMaterial.GLASS)
    @Test @Config(qualifiers = "w411dp-h880dp", sdk = [34])
    fun sceneHomeReferenceGlass() = show("home_reference_glass", SceneAspect.VERTICAL, false, true, 4, material = MgsMaterial.GLASS)

}
