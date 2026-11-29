package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.jubersaleem.mobilegamingstreamer.*
import com.jubersaleem.mobilegamingstreamer.destinations.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** A save rejected by the controller must not leave a decorative orientation change. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OrientationPersistenceInteractionTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()
    @Test fun rejectedLaneSaveStillDisplaysPersistedOrientation() {
        var requested:DestinationProfile?=null
        compose.setContent {
            MgsTheme {
                StudioShell(StudioUiState(
                    page=SettingsRoutes.ADVANCED,
                    liveSelection=LiveSelection(youtube=true),
                    destinationProfiles=mapOf(CustomDestinationPolicy.YOUTUBE_ID to DestinationProfile(orientation=OutputOrientation.PORTRAIT))
                ), StudioActions(onSaveDestinationProfile={_,profile -> requested=profile}))
            }
        }
        compose.onNodeWithText("YouTube · Move to Landscape").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(OutputOrientation.LANDSCAPE,requested?.orientation)
        // The test controller deliberately rejects the save by retaining its state.
        compose.onNodeWithText("YouTube · Move to Landscape").assertExists()
        compose.onNodeWithText("YouTube · Move to Portrait").assertDoesNotExist()
    }
}
