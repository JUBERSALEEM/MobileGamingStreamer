package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.jubersaleem.mobilegamingstreamer.*
import com.jubersaleem.mobilegamingstreamer.capture.*
import com.jubersaleem.mobilegamingstreamer.destinations.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Real production popup: no simulated Android permission or encoder success. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StartupGuideInteractionTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()

    @Test fun backAndNextUseTheGuideActionsWithoutPublishing() {
        var back=0
        var next=0
        compose.setContent {
            MgsTheme {
                StartupPipelineDialog(StudioUiState(startupStage="RESOLUTION"),
                    StudioActions(onBackStartupGuide={back++},onContinueStartupGuide={next++}))
            }
        }
        compose.onNodeWithText("BACK").performClick()
        compose.onNodeWithText("DONE · NEXT").performClick()
        assertEquals(1,back)
        assertEquals(1,next)
    }

    @Test fun perPlatformFpsChoiceSavesOnlyThatDestinationsProfile() {
        val profile=DestinationProfile(fps=30)
        val selection=StreamingProfileSelector.selectOne("output-1","Custom RTMP · Gaming",profile,
            StreamingMode.CUSTOM,DeviceEncoderEvidence(false,emptyList()))
        val row=StartupGuideOutput("output-1","Custom RTMP · Gaming",profile,profile,selection,"shared encoder")
        var savedId:String?=null
        var savedProfile:DestinationProfile?=null
        compose.setContent {
            MgsTheme {
                StartupPipelineDialog(StudioUiState(startupStage="FRAMERATE",startupReview=StartupGuideReview(listOf(row))),
                    StudioActions(onSaveDestinationProfile={id,p -> savedId=id; savedProfile=p}))
            }
        }
        compose.onNodeWithText("60 FPS").performScrollTo().performClick()
        assertEquals("output-1",savedId)
        assertEquals(profile.copy(fps=60),savedProfile)
    }
    @Test fun sceneStepKeepsLandscapeAndPortraitAssignmentsSeparate() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val library = com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.library(context)
        val original = library.snapshot()
        try {
            library.restore(com.arcstream.studio.ui.model.SceneStore.Snapshot(listOf(
                com.arcstream.studio.ui.model.SceneState("guide-wide", "Wide gameplay", com.arcstream.studio.ui.model.SceneAspect.HORIZONTAL),
                com.arcstream.studio.ui.model.SceneState("guide-tall", "Portrait gameplay", com.arcstream.studio.ui.model.SceneAspect.VERTICAL)), "guide-wide", 2, 0))
            fun row(id: String, portrait: Boolean): StartupGuideOutput {
                val profile = DestinationProfile(orientation = if (portrait) OutputOrientation.PORTRAIT else OutputOrientation.LANDSCAPE)
                return StartupGuideOutput(id, id, profile, profile,
                    StreamingProfileSelector.selectOne(id, id, profile, StreamingMode.CUSTOM, DeviceEncoderEvidence(false, emptyList())), "independent encoder")
            }
            val saved = mutableMapOf<String, DestinationProfile>()
            compose.setContent { MgsTheme {
                StartupPipelineDialog(StudioUiState(startupStage = "SCENES", startupReview = StartupGuideReview(listOf(row("YouTube", false), row("RTMP", true)))),
                    StudioActions(onSaveDestinationProfile = { id, profile -> saved[id] = profile }))
            } }
            compose.onNodeWithText("USE · Wide gameplay").performScrollTo().performClick()
            compose.onNodeWithText("USE · Portrait gameplay").performScrollTo().performClick()
            assertEquals("guide-wide", saved.getValue("YouTube").sceneId)
            assertEquals("guide-tall", saved.getValue("RTMP").sceneId)
            assertEquals(OutputOrientation.LANDSCAPE, saved.getValue("YouTube").orientation)
            assertEquals(OutputOrientation.PORTRAIT, saved.getValue("RTMP").orientation)
        } finally { library.restore(original) }
    }

}
