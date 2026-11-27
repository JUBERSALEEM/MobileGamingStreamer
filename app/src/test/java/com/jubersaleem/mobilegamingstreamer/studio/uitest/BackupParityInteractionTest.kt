package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.jubersaleem.mobilegamingstreamer.*
import com.jubersaleem.mobilegamingstreamer.scene.*
import com.jubersaleem.mobilegamingstreamer.studio.editor.*
import com.jubersaleem.mobilegamingstreamer.studio.canvas.ArcstreamLayerFrame
import com.jubersaleem.mobilegamingstreamer.studio.home.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w320dp-h800dp")
class BackupParityInteractionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun allNavigationTabsFitAt320dpAndLargeFont() {
        val selected = mutableListOf<ArcstreamRoute>()
        compose.setContent { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
            ArcstreamAppShell(ArcstreamRoute.STREAM, { selected.add(it) }, {}, {}, {}, {}, {})
        } }
        listOf("• Stream", "Scenes", "Audio", "Settings").forEach { label ->
            val node = compose.onNodeWithText(label).assertIsDisplayed()
            val bounds = node.fetchSemanticsNode().boundsInRoot
            val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
            assertTrue("$label clipped: $bounds / $root", bounds.left >= root.left && bounds.right <= root.right && bounds.width > 0)
            node.performClick()
        }
        assertEquals(ArcstreamRoute.entries.toList(), selected)
    }

    @Test fun grantedOverlayPermissionDoesNotDisableShowControls() {
        var shown = false
        compose.setContent { StudioShell(StudioUiState(floatingControlsAvailable = true), StudioActions(onEnableFloatingControls = { shown = true }), SceneEditorState()) }
        compose.onNodeWithText("Show floating controls").performScrollTo().assertIsEnabled().performClick()
        assertTrue(shown)
    }

    @Test fun homeRenameAndDeleteAreActualOperableControls() {
        var renamed = ""; var deleted = ""
        val item = ArcstreamSceneCardUi("s", "Original", 0, false)
        compose.setContent { ArcstreamTheme { ArcstreamScenesHomeScreen(listOf(item), SceneHomeActions(onRenameScene = { _, name -> renamed = name }, onDeleteScene = { deleted = it }), {}) } }
        compose.onNodeWithText("Rename").performScrollTo().performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("New name")
        compose.onNode(hasText("Rename") and hasAnyAncestor(isDialog())).performClick()
        assertEquals("New name", renamed)
        compose.onNodeWithText("Delete").performScrollTo().performClick()
        assertEquals("s", deleted)
    }

    @Test fun layerManagerInspectOpensNumericInspector() {
        val scene = testScene("s")
        compose.setContent { ArcstreamTheme { ArcstreamEditorWorkspace(StudioUiState(scenes = listOf(scene)), StudioActions(), scene, SceneEditorState()) } }
        compose.onNodeWithText("Layers (1)").performScrollTo().performClick()
        compose.onNodeWithText("Inspect l1").performScrollTo().performClick()
        compose.onNodeWithText("Layer inspector · TEXT").assertIsDisplayed()
        compose.onNodeWithText("X (CENTER PX)").performScrollTo().assertIsDisplayed()
    }

    @Test fun numericCenterWriteUsesMeasuredAnchorNotOffsetGuess() {
        var changed: SceneLayerTransform? = null
        compose.setContent { ArcstreamTheme { ArcstreamPage("Geometry", {}) {
            ArcstreamNumericGeometry("s", testLayer("l"), ArcstreamLayerFrame(100, 100, 300, 200, 1920, 1080), StudioActions(onUpdateLayerTransform = { _, _, value -> changed = value }))
        } } }
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("300")
        compose.onNodeWithText("Apply geometry").performScrollTo().performClick()
        assertEquals(100, changed!!.dxPx)
        assertEquals(0, changed!!.dyPx)
        compose.onNodeWithText("FULL").performScrollTo().performClick()
        assertEquals(0, changed!!.rotDeg)
    }

    @Test fun invalidStagedSceneCannotPush() {
        val scene = testScene("s")
        var sent = false
        compose.setContent { ArcstreamTheme { ArcstreamEditorWorkspace(StudioUiState(broadcastActive = true, activeSceneId = "s", liveApplyStatus = LiveApplyStatus.STAGED_INVALID), StudioActions(onPushLive = { sent = true }), scene, SceneEditorState()) } }
        compose.onNodeWithText("Live delivery: INVALID").assertExists()
        compose.onNodeWithText("Push scene live").performScrollTo().assertIsNotEnabled()
        assertFalse(sent)
    }

    @Test fun multilineInputKeepsLineBreaks() {
        var value by mutableStateOf("")
        compose.setContent { ArcstreamTheme { ArcstreamField("Description", value, { value = it }, singleLine = false) } }
        compose.onNode(hasSetTextAction()).performTextInput("first\nsecond")
        assertEquals("first\nsecond", value)
    }

    @Test fun diagnosticCopyContainsEveryVisibleMetricButNoCredentials() {
        val state = StudioUiState(key = "SECRET_KEY_DO_NOT_COPY", audioCaptureActive = false)
        val report = arcstreamDiagnosticReport(state)
        arcstreamDiagnosticMetrics(state).forEach { assertTrue(report.contains("${it.label}: ${it.value ?: "Not measured"}")) }
        assertFalse(report.contains(state.key))
        assertTrue(report.contains("Microphone: Inactive"))
    }
    @Test fun configuredDestinationConfigureDoesNotToggleAndReachesEditor() {
        val endpoint = com.jubersaleem.mobilegamingstreamer.destinations.CustomRtmpDestination("rtmp1", "My RTMP", "rtmps://example.com/live")
        val output = OutputLayoutDestination("rtmp1", "My RTMP", "R", "Configured", "READY", ArcstreamTone.Active, false, true, com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile())
        var savedId = ""; var toggled = false
        compose.setContent { StudioShell(StudioUiState(page = "SETTINGS", customDestinations = listOf(endpoint), outputDestinations = listOf(output)),
            StudioActions(onToggleCustomDestination = { _, _ -> toggled = true }, onUpdateCustomDestination = { id, _, _, key -> savedId = id; assertNull(key) }), SceneEditorState()) }
        compose.onNodeWithText("Configure My RTMP").performScrollTo().performClick()
        compose.onNodeWithText("RTMP destination").assertIsDisplayed()
        compose.onNodeWithText("Save destination").performScrollTo().performClick()
        assertEquals("rtmp1", savedId)
        assertFalse(toggled)
    }

    @Test fun sharedSourceDeletionIsDisabledWithPlacementExplanation() {
        val source = StreamSceneSource("shared", "Title", SceneLayerKind.TEXT, text = "Title")
        val scene = testScene("s", layers = listOf(testLayer("l").copy(sourceId = source.id)))
        compose.setContent { ArcstreamTheme { ArcstreamPage("Sources", {}) {
            ArcstreamSourceLibrary(StudioUiState(scenes = listOf(scene), sceneSources = listOf(source)), StudioActions(), false)
        } } }
        compose.onNodeWithText("Delete source Title").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Remove or unlink its placements before deleting this shared source.").assertExists()
    }

    @Test fun authorizedYouTubeWithIdleChatStillShowsConnectedAccount() {
        val auth = com.jubersaleem.mobilegamingstreamer.chat.ChatDeviceAuth.State.Authorized(
            com.jubersaleem.mobilegamingstreamer.chat.ChatDeviceAuth.Tokens("test-grant-never-displayed", null, 0))
        compose.setContent { ArcstreamTheme { ArcstreamProviderStatus(
            com.jubersaleem.mobilegamingstreamer.chat.ChatProviderId.YOUTUBE, true, false, auth,
            com.jubersaleem.mobilegamingstreamer.chat.ChatBus.Snapshot()) } }
        compose.onNodeWithText("Account: CONNECTED").assertIsDisplayed()
        compose.onNodeWithText("test-grant-never-displayed").assertDoesNotExist()
    }

    @Test fun canvasTapPicksMeasuredLayer() {
        val scene = testScene("tap")
        var frames: Map<String, ArcstreamLayerFrame> = emptyMap()
        var picked: String? = null
        compose.setContent { ArcstreamTheme { Column {
            com.jubersaleem.mobilegamingstreamer.studio.canvas.ArcstreamSceneOverlayPreview(scene, 0,
                onTransform = { _, _ -> }, onFrames = { frames = it }, onSelect = { picked = it })
        } } }
        val frame = frames.getValue("l1")
        val canvas = compose.onNodeWithTag("scene_overlay_canvas")
        val bounds = canvas.fetchSemanticsNode().boundsInRoot
        canvas.performTouchInput { click(Offset(
            (frame.left + frame.right) / 2f / frame.canvasWidth * bounds.width,
            (frame.top + frame.bottom) / 2f / frame.canvasHeight * bounds.height)) }
        assertEquals("l1", picked)
    }

    @Test fun dragHandleDispatchesFrontFirstDisplayIndex() {
        var target = -1
        compose.setContent { ArcstreamTheme { Column(Modifier.fillMaxSize()) {
            com.jubersaleem.mobilegamingstreamer.studio.layers.ArcstreamLayerReorderHandle("l", 0, 100, 3, false) { target = it }
        } } }
        compose.onNodeWithContentDescription("Reorder layer l").performTouchInput {
            swipe(center, center + Offset(0f, 220f), durationMillis = 500)
        }
        assertEquals(2, target)
    }

    @Test fun portraitEditorToolbarIsVisibleBeforeScrolling() {
        val scene = portraitShowcaseScene()
        compose.setContent { ArcstreamTheme { ArcstreamEditorWorkspace(StudioUiState(scenes = listOf(scene)), StudioActions(), scene, SceneEditorState()) } }
        compose.onNodeWithText("Layers (4)").assertIsDisplayed()
        compose.onNodeWithText("Add source").assertIsDisplayed()
    }

}
