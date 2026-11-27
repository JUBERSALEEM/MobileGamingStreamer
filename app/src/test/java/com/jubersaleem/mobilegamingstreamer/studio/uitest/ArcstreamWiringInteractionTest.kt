package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.jubersaleem.mobilegamingstreamer.*
import com.jubersaleem.mobilegamingstreamer.capture.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h1200dp")
class ArcstreamWiringInteractionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun allFourAudioModesCallTheirActualContractValues() {
        val selected = mutableListOf<String>()
        compose.setContent { ArcstreamTheme { ArcstreamAudioMixer(StudioUiState(), StudioActions(onAudioModeChange = { selected.add(it) })) } }
        listOf("Microphone only", "Game audio only", "Game + microphone, equal level", "✓ Balanced mix, microphone boosted").forEach { compose.onNodeWithText(it).performScrollTo().performClick() }
        assertEquals(listOf("MIC", "GAME", "NORMAL", "BALANCED"), selected)
    }

    @Test fun microphoneSwitchUsesMicMuteTruthNotWholeStreamMute() {
        var muted: Boolean? = null
        compose.setContent { ArcstreamTheme { ArcstreamAudioMixer(StudioUiState(streamAudioMuted = true, streamQuality = StreamQualityUiState(micMuted = false)), StudioActions(onMicMuteChange = { muted = it })) } }
        compose.onNodeWithContentDescription("Mute microphone").performScrollTo().performClick()
        assertEquals(true, muted)
    }

    @Test fun visualModeSelectionCallsPreservedHandler() {
        var mode: VisualQualityMode? = null
        compose.setContent { ArcstreamTheme { ArcstreamPage("Test", {}) { ArcstreamVisualControls(StudioUiState(), StudioActions(onVisualModeChange = { mode = it })) } } }
        compose.onNodeWithText("CUSTOM").performScrollTo().performClick()
        assertEquals(VisualQualityMode.CUSTOM, mode)
    }

    @Test fun metadataSaveRequiresNameAndForwardsTrimmedName() {
        var saved: String? = null
        compose.setContent { ArcstreamTheme { ArcstreamPage("Test", {}) { ArcstreamMetadataPresets(StudioUiState(), StudioActions(onSaveMetadataPreset = { saved = it })) } } }
        compose.onNodeWithText("Save current metadata as preset").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("  Match night  ")
        compose.onNodeWithText("Save current metadata as preset").performClick()
        assertEquals("Match night", saved)
    }
    @Test fun collectionCreationIsReachableBehindLibraryDisclosure() {
        var created = false
        compose.setContent { ArcstreamTheme { ArcstreamPage("Test", {}) { ArcstreamSceneLibrary(StudioUiState(), StudioActions(onCreateCollection = { created = true })) } } }
        compose.onNodeWithText("Collections, sources & transitions").performClick()
        compose.onNodeWithText("Create collection").performScrollTo().performClick()
        assertTrue(created)
    }

    @Test fun sourceCreationForwardsTheChosenKind() {
        var kind: com.jubersaleem.mobilegamingstreamer.scene.SceneLayerKind? = null
        compose.setContent { ArcstreamTheme { ArcstreamPage("Test", {}) { ArcstreamSourceLibrary(StudioUiState(), StudioActions(onCreateSource = { kind = it }), true) } } }
        compose.onNodeWithText("Create VIDEO source").performScrollTo().performClick()
        assertEquals(com.jubersaleem.mobilegamingstreamer.scene.SceneLayerKind.VIDEO, kind)
    }

    @Test fun invalidArgbCannotBeApplied() {
        var color: Int? = null
        compose.setContent { ArcstreamTheme { ArcstreamPage("Test", {}) { ArcstreamColorField("Text ARGB", -1) { color = it } } } }
        compose.onNode(hasSetTextAction()).performTextReplacement("not hex")
        compose.onNodeWithText("Apply Text ARGB").assertIsNotEnabled()
        assertNull(color)
        compose.onNode(hasSetTextAction()).performTextReplacement("FF123456")
        compose.onNodeWithText("Apply Text ARGB").performClick()
        assertEquals(0xFF123456.toInt(), color)
    }

}
