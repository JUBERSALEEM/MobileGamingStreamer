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
}
