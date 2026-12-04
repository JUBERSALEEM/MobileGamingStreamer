package com.arcstream.studio.ui.components

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import com.arcstream.studio.ui.model.showsPicture
import com.arcstream.studio.ui.model.LayerFit
import com.arcstream.studio.ui.model.BackgroundMode
import androidx.compose.material.icons.outlined.ScreenShare
import androidx.compose.material.icons.outlined.StopScreenShare
import androidx.compose.material.icons.outlined.Videocam
import com.arcstream.studio.capture.ScreenCapture
import com.arcstream.studio.engine.VideoFrameProvider
import com.arcstream.studio.capture.CameraCaptureProvider
import com.arcstream.studio.ui.model.CameraFacing
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.RotateLeft
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arcstream.studio.ui.model.SceneAspect
import com.arcstream.studio.ui.model.SceneBackground
import com.arcstream.studio.ui.model.SceneLayer
import com.arcstream.studio.ui.model.SceneGeometry
import com.arcstream.studio.ui.model.SceneSourceKind
import com.arcstream.studio.ui.model.SceneState
import com.arcstream.studio.ui.model.SourceFraming
import com.arcstream.studio.ui.model.croppedAspect
import com.arcstream.studio.ui.model.SceneZone
import com.arcstream.studio.ui.model.zoneOf
import com.arcstream.studio.ui.theme.TintHue
import com.arcstream.studio.ui.theme.LocalArcPlate
import com.arcstream.studio.ui.theme.pale
import com.arcstream.studio.ui.theme.tinted
import kotlin.math.roundToInt
import com.arcstream.studio.ui.model.SceneTransition
import androidx.compose.material.icons.outlined.VerticalAlignTop
import androidx.compose.material.icons.outlined.VerticalAlignBottom
import androidx.compose.material.icons.outlined.FitScreen

/**
 * The scene editor, as a full page.
 *
 * A composition needs the whole screen: a vertical canvas inside a bottom sheet is a thumbnail, and
 * you cannot place a source on a thumbnail. The page is deliberately linear — canvas, then the one
 * selected source, then the list — because that is the order a broadcast scene is built in: add,
 * place, size, repeat.
 *
 * There is no top band, bottom band or safe-area overlay here. Those were an invention; a broadcast
 * canvas has no reserved regions, and the default scene is empty so the user decides everything.
 */
@Composable
internal fun SceneEditorScreen(
    sceneName: String,
    aspect: SceneAspect,
    sources: List<SceneLayer>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onMove: (String, Float, Float) -> Unit,
    onResize: (String, Float, Float, Float, Float) -> Unit,
    onRotate: (String, Float) -> Unit,
    /** Opens popup 1 of the add flow (the source cards), owned by the shell's overlay. */
    onOpenAddChain: () -> Unit,
    onToggleLoop: (String) -> Unit,
    onFillFrame: (String) -> Unit,
    onFillWidth: (String) -> Unit = {},
    onFitNative: (String) -> Unit,
    onCentre: (String) -> Unit,
    onRemoveLayer: (String) -> Unit,
    onToggleLock: (String) -> Unit = {},
    /** Compositing controls: a layer is drawn or not, moved up or down the stack, or copied. */
    onToggleVisible: (String) -> Unit = {},
    onRaiseLayer: (String) -> Unit = {},
    onLowerLayer: (String) -> Unit = {},
    onDuplicateLayer: (String) -> Unit = {},
    /** Move all the way to the front or the back, so a stack of ten is two taps, not nineteen. */
    onBringToFront: (String) -> Unit = {},
    onSendToBack: (String) -> Unit = {},
    onPickMedia: ((SceneSourceKind) -> Unit)? = null,
    /**
     * The screen-share state of the page, for the Share row in the inspector.
     *
     * Passed as a value plus two actions rather than as a handle, so this screen stays a description of
     * what is on it and the consent flow keeps living at the editor's scope (where the activity result is
     * delivered). Defaults describe "not sharing", so a caller that has no capture at all still compiles.
     */
    nativePreview: (@Composable () -> Unit)? = null,
    screenShare: ScreenCapture.Session = ScreenCapture.Session(),
    onRequestScreenShare: () -> Unit = {},
    onStopScreenShare: () -> Unit = {},
    /**
     * True when a share is live but the system will not show its notification.
     *
     * A projection with no notification is a projection with no control in the shade, so the row says it
     * and offers the only fix a runtime request cannot: this app's notification settings.
     */
    shareNotificationBlocked: Boolean = false,
    onOpenNotificationSettings: () -> Unit = {},
    /** How the selected source's picture sits in its box — see [LayerFit]. */
    onSetFit: (String, LayerFit) -> Unit = { _, _ -> },
    onSetCameraFacing: (String, CameraFacing) -> Unit = { _, _ -> },
    onSetCameraZoom: (String, Float) -> Unit = { _, _ -> },
    onRequestCameraPermission: () -> Unit = {},
    onRenameLayer: (String, String) -> Unit = { _, _ -> },
    /** Opens the framing screen for a source: which part of its own picture is shown. */
    onOpenFraming: (String) -> Unit = {},
    /** Exact geometry, for the users who need it — the canvas handles are for the ones who do not. */
    onSetPosition: (String, Float, Float) -> Unit = { _, _, _ -> },
    onSetSize: (String, Float?, Float?) -> Unit = { _, _, _ -> },
    onResetFraming: (String) -> Unit = {},
    /** Frames the source to the canvas's shape in one tap — see `matchFramingToCanvas`. */
    onMatchFraming: (String) -> Unit = {},
    onFitToThird: (String, SceneZone) -> Unit,
    onClearCanvas: () -> Unit,
    onAspectChange: (SceneAspect) -> Unit,
    /** How this scene arrives on air. Shown here because it is a property of the scene being composed. */
    transition: SceneTransition = SceneTransition.DEFAULT,
    onSetTransition: (SceneTransition) -> Unit = {},
    /**
     * The scene's background, and the one action that edits it.
     *
     * Passed as a value plus an action because the background is not a source: it has no id, no box and no
     * selection, so it cannot go through the inspector that every other edit goes through. Its own sheet is opened
     * by the toolbar button below.
     */
    background: SceneBackground = SceneBackground(),
    onOpenBackground: () -> Unit = {},
    /**
     * Leaving the editor. One callback, not two: this used to be `onBack` *and* `onClose`, wired to
     * the identical save-and-close, which is how a header ends up with two exits. Close is the exit.
     */
    onClose: () -> Unit,
    onSave: () -> Unit = {},
    savedPulse: Int = 0,
    canvasMaxHeight: Dp = 420.dp
) {
    val plate = LocalArcPlate.current
    // Keep the preview unobstructed by default. Guides are editor-only overlays, never part of the scene or the
    // broadcast; users can opt into the thirds grid when arranging layers.
    var showGuides by remember { mutableStateOf(false) }

    // The header's save button confirms itself. The global toast lives under this overlay, so a
    // "saved" pill that the user cannot see would be a lie dressed as feedback.
    var savedFlash by remember { mutableStateOf(false) }
    LaunchedEffect(savedPulse) {
        if (savedPulse == 0) return@LaunchedEffect
        savedFlash = true
        delay(1400)
        savedFlash = false
    }

    // Keyed on what it is built from rather than allocated per recomposition: editing recomposes this
    // page on every drag frame, and a fresh state object each time re-runs every `remember` that reads
    // it — including the media decode keys inside the canvas.
    val scene = remember(sceneName, aspect, sources, background) {
        SceneState(id = "editor", name = sceneName, aspect = aspect, sources = sources, background = background)
    }
    val selected = sources.firstOrNull { it.id == selectedId }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // ---------------------------------------------------------------- Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.compactSpace, end = 12.compactSpace, top = 6.compactSpace, bottom = 4.compactSpace),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // No icon at the head of this header.
            //
            // There used to be an ← arrow here, copied from the desktop capture app this canvas is
            // modelled on. It had no job of its own: leaving the editor is the ✕ on the right, which
            // sits under the thumb and says what it does in one word. Two exits six pixels apart, one
            // drawn as an arrow and one as a cross, is the header asking the eye to choose between
            // two names for the same action — and the arrow read as part of the canvas it sat above.
            // The title now starts the header, which is where a page title belongs.
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = sceneName,
                    fontSize = 16.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    color = plate.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Scene editor · ${aspect.label} · ${aspect.pixels}",
                    fontSize = 10.5.compactSp,
                    color = plate.textSecondary
                )
            }
            if (savedFlash) {
                Text(
                    text = "SAVED",
                    fontSize = 8.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                    color = plate.tinted(TintHue.MINT).contentColor,
                    modifier = Modifier
                        .background(plate.tinted(TintHue.MINT).fill, RoundedCornerShape(999.compactCorner))
                        .padding(horizontal = 8.compactSpace, vertical = 4.compactSpace)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            NeuIconButton(
                onClick = onSave,
                icon = Icons.Outlined.Save,
                contentDescription = "Save scenes"
            )
            Spacer(modifier = Modifier.width(6.dp))
            NeuIconButton(
                onClick = onClose,
                icon = Icons.Outlined.Close,
                contentDescription = "Close editor"
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            // The canvas takes the larger share of the page and the inspector scrolls under it. This
            // is the one number that decides whether placing a source feels like editing a picture or
            // like filling in a form, and it was pinned to 420dp regardless of the screen.
            // `coerceIn` throws when its bounds cross, and on a short landscape window
            // `maxHeight - 120.dp` is under 240dp — so the bounds are computed, not assumed.
            val frameFloor = minOf(160.dp, maxHeight)
            val frameCeiling = maxOf(maxHeight - 120.dp, frameFloor)
            val frameHeight = (maxHeight * 0.52f).coerceIn(frameFloor, frameCeiling)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.compactSpace),
            verticalArrangement = Arrangement.spacedBy(10.compactSpace)
        ) {
            // ------------------------------------------------------------ Canvas
            // Canvas first, then its controls, then the inspector: the picture is the subject and
            // the controls sit where the thumb already is after looking at it.
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                SceneCanvas(
                    scene = scene,
                    selectedId = selectedId,
                    onSelect = onSelect,
                    onMove = onMove,
                    onResize = onResize,
                    onAddSource = onOpenAddChain,
                    showGuides = showGuides,
                    onRotate = onRotate,
                    maxHeight = frameHeight,
                    nativePreview = nativePreview
                )
            }



            // ------------------------------------------------------------ Selected source
            //
            // Layout rules for this card, learned from how a desktop canvas inspector is arranged:
            //  - one row of three transform actions (fill / native / centre) — the row is about size
            //    and position only;
            //  - one row of two: rotation on the left with its readout, and the *media* toggle on the
            //    right;
            //  - **Remove lives in the card header**, where a destructive action belongs and where it
            //    cannot be hit while reaching for a transform. It is deliberately not in the rows.
            if (selected != null) {
                NeuBlockCardTrailing(
                    title = selected.label,
                    subtitle = fullSourceLine(selected),
                    icon = selected.kind.icon(),
                    clayTint = selected.kind.clayTint(),
                    expanded = true,
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // Compositing first: whether the layer is in the shot, and where it sits in the
                            // stack. Both are things a broadcaster reaches for mid-composition, so they sit
                            // with the source they affect rather than in a menu away from it.
                            NeuIconButton(
                                onClick = { onToggleVisible(selected.id) },
                                icon = if (selected.visible) {
                                    Icons.Outlined.Visibility
                                } else {
                                    Icons.Outlined.VisibilityOff
                                },
                                size = 30.dp,
                                contentDescription = if (selected.visible) {
                                    "Hide ${selected.label}"
                                } else {
                                    "Show ${selected.label}"
                                },
                                tint = if (selected.visible) null else plate.textSecondary
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            NeuIconButton(
                                onClick = { onRaiseLayer(selected.id) },
                                icon = Icons.Outlined.ArrowUpward,
                                size = 30.dp,
                                contentDescription = "Bring ${selected.label} forward"
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            NeuIconButton(
                                onClick = { onLowerLayer(selected.id) },
                                icon = Icons.Outlined.ArrowDownward,
                                size = 30.dp,
                                contentDescription = "Send ${selected.label} backward"
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            NeuIconButton(
                                onClick = { onDuplicateLayer(selected.id) },
                                icon = Icons.Outlined.ContentCopy,
                                size = 30.dp,
                                contentDescription = "Duplicate ${selected.label}"
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            // All the way forward or back. One step at a time is a fine nudge and a poor
                            // destination: a source that needs to be behind six others was six taps.
                            NeuIconButton(
                                onClick = { onBringToFront(selected.id) },
                                icon = Icons.Outlined.VerticalAlignTop,
                                size = 30.dp,
                                contentDescription = "Bring ${selected.label} to the front"
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            NeuIconButton(
                                onClick = { onSendToBack(selected.id) },
                                icon = Icons.Outlined.VerticalAlignBottom,
                                size = 30.dp,
                                contentDescription = "Send ${selected.label} to the back"
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            // Lock sits beside remove, never instead of it: one protects the element,
                            // the other deletes it, and a thumb must not find the wrong one.
                            NeuIconButton(
                                onClick = { onToggleLock(selected.id) },
                                icon = if (selected.locked) {
                                    Icons.Outlined.Lock
                                } else {
                                    Icons.Outlined.LockOpen
                                },
                                size = 30.dp,
                                contentDescription = if (selected.locked) {
                                    "Unlock ${selected.label}"
                                } else {
                                    "Lock ${selected.label}"
                                },
                                tint = if (selected.locked) plate.tinted(TintHue.MINT).contentColor else null
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            NeuIconButton(
                                onClick = { onRemoveLayer(selected.id) },
                                icon = Icons.Outlined.Delete,
                                size = 30.dp,
                                contentDescription = "Remove ${selected.label}"
                            )
                        }
                    }
                ) {
                    // The source's own name, editable in place. Two sources of the same kind are
                    // otherwise identical in every list, and the only way to tell them apart was to
                    // select each one and look at the canvas.
                    var draftName by remember(selected.id, selected.label) {
                        mutableStateOf(selected.label)
                    }
                    SourceNameField(
                        value = draftName,
                        onValueChange = { draftName = it },
                        onCommit = { onRenameLayer(selected.id, draftName) }
                    )

                    if (selected.locked) {
                        Text(
                            text = "LOCKED · position and size are protected. Unlock to move it again.",
                            fontSize = 10.compactSp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.3.sp,
                            color = plate.tinted(TintHue.MINT).contentColor,
                            modifier = Modifier.padding(horizontal = 4.compactSpace)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.compactSpace)
                    ) {
                        // "Full bleed" covers the frame with the picture, and it is the composition's *default* —
                        // one full-bleed source, everything else added over it — so the label says what it produces
                        // rather than describing a transform. Shrinking to a third or a width is a separate tap.
                        SourceAction(
                            icon = Icons.Outlined.Fullscreen,
                            label = "Full bleed",
                            modifier = Modifier.weight(1f),
                            onClick = { onFillFrame(selected.id) }
                        )
                        SourceAction(
                            icon = Icons.Outlined.SwapHoriz,
                            label = "Full width",
                            modifier = Modifier.weight(1f),
                            onClick = { onFillWidth(selected.id) }
                        )
                        SourceAction(
                            icon = Icons.Outlined.CropFree,
                            label = "Native size",
                            modifier = Modifier.weight(1f),
                            onClick = { onFitNative(selected.id) }
                        )
                        SourceAction(
                            icon = Icons.Outlined.CenterFocusStrong,
                            label = "Centre",
                            modifier = Modifier.weight(1f),
                            onClick = { onCentre(selected.id) }
                        )
                    }

                    // Fit is offered wherever there is a picture to fit: a live share, an imported image
                    // or a clip. A source with nothing in it yet has no presentation to choose, so the
                    // row stays away until there is something to present.
                    if (selected.showsPicture) {
                        FitRow(
                            current = selected.fit,
                            onPick = { fit -> onSetFit(selected.id, fit) }
                        )
                    }

                    // FRAMING, directly under the quick actions — not at the foot of a long scroll.
                    //
                    // It was placed below the share row, the media row, the fit row and the geometry form, which on
                    // a phone put it more than a screenful down: the screenshots of the live share show every
                    // control above it and none of the framing itself, which is the one thing a screen share most
                    // often needs. A control for the picture belongs next to the controls for its box.
                    if (selected.showsPicture) {
                        FramingRow(
                            framing = selected.framing,
                            onOpen = { onOpenFraming(selected.id) },
                            onReset = { onResetFraming(selected.id) },
                            onMatchCanvas = { onMatchFraming(selected.id) }
                        )
                    }

                    // Exact geometry. Collapsed by default: the canvas is the primary instrument, and a form that
                    // dominates the inspector would make it a spreadsheet.
                    GeometryRow(
                        layer = selected,
                        aspect = aspect,
                        onSetPosition = { x, y -> onSetPosition(selected.id, x, y) },
                        onSetSize = { w, h -> onSetSize(selected.id, w, h) }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.compactSpace),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SourceAction(
                            icon = Icons.Outlined.RotateLeft,
                            label = "−15°",
                            modifier = Modifier.weight(1f),
                            onClick = { onRotate(selected.id, selected.rotation - 15f) }
                        )
                        Text(
                            text = "${selected.rotation.roundToInt()}°",
                            fontSize = 11.compactSp,
                            fontWeight = FontWeight.ExtraBold,
                            color = plate.textPrimary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(40.dp)
                        )
                        SourceAction(
                            icon = Icons.Outlined.RotateRight,
                            label = "+15°",
                            modifier = Modifier.weight(1f),
                            onClick = { onRotate(selected.id, selected.rotation + 15f) }
                        )
                        if (selected.kind == SceneSourceKind.VIDEO) {
                            SourceAction(
                                icon = Icons.Outlined.Movie,
                                label = if (selected.loop) "Looping" else "One shot",
                                modifier = Modifier.weight(1f),
                                active = selected.loop,
                                onClick = { onToggleLoop(selected.id) }
                            )
                        }
                    }

                    // Where it sits, as **one dropdown** — the same control, and the same immediate
                    // write, as the one the add flow uses. Three pills labelled TOP / MIDDLE / BOTTOM
                    // asked the question three times over; a drop-down states the current answer and
                    // changes it in one tap, and picking is applying, so there is no confirm to forget.
                    ZoneDropdown(
                        current = selected.zoneOf(),
                        enabled = !selected.locked,
                        onPick = { zone -> onFitToThird(selected.id, zone) }
                    )

                    if (selected.kind == SceneSourceKind.IMAGE || selected.kind == SceneSourceKind.VIDEO) {
                        MediaRow(
                            hasMedia = selected.mediaUri != null,
                            isVideo = selected.kind == SceneSourceKind.VIDEO,
                            onPick = onPickMedia
                        )
                        if (selected.kind == SceneSourceKind.VIDEO && selected.mediaUri != null) {
                            val videoStatus = VideoFrameProvider.status(selected.mediaUri).value
                            Text(
                                text = "Video source · $videoStatus. Video audio is not routed into the broadcast yet.",
                                fontSize = 10.compactSp,
                                lineHeight = 14.compactLineSp,
                                color = plate.textSecondary
                            )
                        }
                    }

                    // A screen source is the one kind whose picture is live, so its control is not a
                    // gallery pick but a consent request — and the same row has to be able to *stop* the
                    // share, because a running projection is a system-level read that must be revocable
                    // from where it was started.
                    if (selected.kind == SceneSourceKind.SCREEN) {
                        ScreenShareRow(
                            session = screenShare,
                            onStart = onRequestScreenShare,
                            visible = selected.visible,
                            onToggleLayer = { onToggleVisible(selected.id) },
                            notificationBlocked = shareNotificationBlocked,
                            onOpenNotificationSettings = onOpenNotificationSettings
                        )
                    }

                    if (selected.kind == SceneSourceKind.CAMERA) {
                        val cameraStatus = CameraCaptureProvider.status(selected.cameraFacing).value
                        val zoomMode = CameraCaptureProvider.zoomMode(selected.cameraFacing).value
                        val reportedMax = CameraCaptureProvider.maxZoom(selected.cameraFacing).value
                        val zoomMaximum = if (reportedMax <= 1.01f) {
                            4f
                        } else {
                            reportedMax.coerceIn(1.01f, 4f)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.compactSpace)) {
                            SourceAction(
                                icon = Icons.Outlined.Videocam,
                                label = "${selected.cameraFacing.name.lowercase().replaceFirstChar { it.uppercase() }} lens",
                                modifier = Modifier.weight(1f),
                                active = true,
                                onClick = {
                                    onSetCameraFacing(
                                        selected.id,
                                        if (selected.cameraFacing == CameraFacing.FRONT) CameraFacing.BACK else CameraFacing.FRONT
                                    )
                                }
                            )
                        }
                        Text(
                            text = "$cameraStatus · $zoomMode. Camera layers share one live lens and zoom; resizing this box only changes its scene size.",
                            fontSize = 10.compactSp,
                            lineHeight = 14.compactLineSp,
                            color = plate.textSecondary
                        )
                        if (cameraStatus.startsWith("Permission required")) {
                            TextButton(onClick = onRequestCameraPermission) {
                                Text("Grant camera permission")
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "CAMERA ZOOM · ${"%.1f".format(selected.cameraZoom)}×",
                                fontSize = 10.compactSp,
                                fontWeight = FontWeight.ExtraBold,
                                color = plate.textPrimary
                            )
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { onSetCameraZoom(selected.id, 1f) }) {
                                Text("RESET ZOOM")
                            }
                        }
                        Slider(
                            value = selected.cameraZoom.coerceIn(1f, zoomMaximum),
                            onValueChange = { onSetCameraZoom(selected.id, it) },
                            valueRange = 1f..zoomMaximum,
                            enabled = zoomMaximum > 1.01f && !selected.locked
                        )
                    }

                    // The background is a layer of the composition but not a source on it, so it is reached from
                    // the inspector's foot rather than from the canvas: nothing on the canvas appears when it is
                    // selected, because it is always there, underneath everything.
                    TransitionRow(
                        current = transition,
                        onPick = onSetTransition
                    )

                    BackgroundRow(
                        background = background,
                        onOpen = onOpenBackground
                    )

                    Text(
                        text = "Drag to move, drag a grip to resize, pinch with two fingers to zoom. " +
                            "Everything is stored as fractions of the frame, so the layout holds at " +
                            "1080 × 1920, at 720 × 1280 and in this preview.",
                        fontSize = 11.compactSp,
                        lineHeight = 15.compactLineSp,
                        color = plate.textSecondary,
                        modifier = Modifier.padding(horizontal = 4.compactSpace)
                    )
                }
            }

            // ------------------------------------------------------------ Add source
            //
            // One button, because adding a source is a **dialogue**, not a panel — and a short one:
            // popup 1 lists the source cards, popup 2 asks for the band with a dropdown and applies it
            // on the answer. Both live in the app's sheet overlay (`SceneSourcePickerSheet`,
            // `SceneZonePickerSheet`), so they are answered with the canvas visible and cannot be
            // mistaken for a form embedded in the inspector.
            NeuRaisedSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.compactCorner),
                cornerRadius = 20.dp,
                elevation = 5.dp,
                clayTint = plate.tinted(TintHue.MINT).pale(0.4f, plate.isDark),
                onClick = onOpenAddChain
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.compactSpace, vertical = 13.compactSpace),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PillIconBadge(icon = Icons.Outlined.Add, clayTint = plate.tinted(TintHue.MINT), size = 28.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Add a source",
                            fontSize = 13.compactSp,
                            fontWeight = FontWeight.ExtraBold,
                            color = plate.textPrimary
                        )
                        Text(
                            text = "Pick a source, then a band — two taps, applied on the second",
                            fontSize = 10.5.compactSp,
                            color = plate.textSecondary
                        )
                    }
                    Text(
                        text = "OPEN",
                        fontSize = 9.compactSp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.6.sp,
                        color = plate.accent
                    )
                }
            }

            // ------------------------------------------------------------ Source list
            //
            // A 2-up grid instead of full-width rows: a source list is a menu of things, not a table
            // of details, and two columns fit six sources where three rows used to fit three. The
            // geometry lives in the inspector above, where it can be read for the selected source
            // without repeating on every row.
            NeuBlockCard(
                title = "Sources",
                subtitle = if (sources.isEmpty()) {
                    "Nothing on the canvas yet"
                } else {
                    "${sources.size} on canvas · newest first"
                },
                icon = Icons.Outlined.Layers,
                clayTint = plate.tinted(TintHue.SKY),
                expanded = true
            ) {
                if (sources.isEmpty()) {
                    Text(
                        text = "An empty canvas is the starting point: add a screen share or camera " +
                            "to fill the frame, then images, video loops and widgets land in the " +
                            "free third automatically and can be dragged anywhere.",
                        fontSize = 11.compactSp,
                        lineHeight = 15.compactLineSp,
                        color = plate.textSecondary,
                        modifier = Modifier.padding(horizontal = 4.compactSpace)
                    )
                } else {
                    SourceGrid(
                        sources = sources.asReversed(),
                        selectedId = selectedId,
                        canvasAspect = aspect.width.toFloat() / aspect.height.toFloat(),
                        onSelect = onSelect,
                        onFitTo = onFitToThird,
                        onToggleLock = onToggleLock,
                        onRemove = onRemoveLayer
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
        }
        }
            Row(
                modifier = Modifier.fillMaxWidth().testTag("scene_editor_actions").padding(horizontal = 14.compactSpace, vertical = 8.compactSpace),
                horizontalArrangement = Arrangement.spacedBy(6.compactSpace)
            ) {
                EditorChip(
                    label = aspect.label,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onAspectChange(
                            if (aspect == SceneAspect.VERTICAL) SceneAspect.HORIZONTAL
                            else SceneAspect.VERTICAL
                        )
                    }
                )
                EditorChip(
                    label = if (showGuides) "Guides on" else "Guides off",
                    filled = showGuides,
                    modifier = Modifier.weight(1f),
                    onClick = { showGuides = !showGuides }
                )
                EditorChip(
                    label = "Add source",
                    modifier = Modifier.weight(1f),
                    onClick = onOpenAddChain
                )
                // Clearing the canvas is destructive and sits beside three everyday actions. It asks, and it
                // asks in the app's own modal rather than a system dialog, so the question is a card with a
                // Cancel on it instead of an OS interruption.
                var confirmClear by remember { mutableStateOf(false) }
                EditorChip(
                    label = "Clear",
                    modifier = Modifier.weight(1f),
                    onClick = { if (sources.isEmpty()) onClearCanvas() else confirmClear = true }
                )
                if (confirmClear) {
                    AlertDialog(
                        onDismissRequest = { confirmClear = false },
                        containerColor = plate.clayCanvasTop,
                        titleContentColor = plate.textPrimary,
                        textContentColor = plate.textSecondary,
                        title = { Text("Clear the canvas?", fontWeight = FontWeight.ExtraBold) },
                        text = {
                            Text(
                                "${sources.size} source${if (sources.size == 1) "" else "s"} will be removed from " +
                                    "this scene. The pictures stay on the device and the scene can be rebuilt.",
                                fontSize = 12.compactSp,
                                lineHeight = 16.compactLineSp
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                confirmClear = false
                                onClearCanvas()
                            }) {
                                Text("CLEAR", color = plate.statusAmber, fontWeight = FontWeight.ExtraBold)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { confirmClear = false }) {
                                Text("KEEP", color = plate.textPrimary, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    )
                }
            }
    }
}

/** "Screen share · full width · spans the frame" — the geometry, in words a broadcaster uses. */
private fun fullSourceLine(layer: SceneLayer): String {
    val width = if (layer.w >= 0.999f) "full width" else "${(layer.w * 100).roundToInt()}% wide"
    val coverage = when {
        layer.isFullFrame -> "covers the frame"
        layer.w >= 0.999f -> "spans the frame · ${(layer.h * 100).roundToInt()}% tall"
        else -> "${(layer.h * 100).roundToInt()}% tall · ${layer.areaPercent}% of frame"
    }
    return "${layer.kind.label} · $width · $coverage" + if (layer.loop) " · looping" else ""
}

/**
 * "Where does it sit?" as one dropdown.
 *
 * The inspector asked this twice over — three raised pills tagged TOP THIRD / MIDDLE / BOTTOM THIRD,
 * and the same three again on every row of the source grid. A dropdown says the answer once, states
 * the current one before it is opened, and applies the pick on the tap that makes it: no Apply, no
 * "chosen but not written" state, which is the state the old chain could be left in.
 */
@Composable
private fun ZoneDropdown(
    current: SceneZone,
    enabled: Boolean,
    onPick: (SceneZone) -> Unit
) {
    val plate = LocalArcPlate.current
    var open by remember { mutableStateOf(false) }
    val fieldShape = RoundedCornerShape(16.compactCorner)

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "PLACEMENT",
            fontSize = 8.5.compactSp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp,
            color = plate.textSecondary,
            modifier = Modifier.padding(start = 4.compactSpace, bottom = 5.compactSpace)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(fieldShape)
                .background(plate.insetMid)
                .clickable(enabled = enabled) { open = !open }
                .padding(horizontal = 12.compactSpace, vertical = 11.compactSpace),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(RoundedCornerShape(999.compactCorner))
                    .background(if (enabled) zoneTint(current).fill else plate.textSecondary.copy(alpha = 0.3f))
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = zoneTitle(current),
                fontSize = 11.5.compactSp,
                fontWeight = FontWeight.ExtraBold,
                color = if (enabled) plate.textPrimary else plate.textSecondary,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Outlined.ExpandMore,
                contentDescription = if (open) "Close the list" else "Open the list",
                tint = plate.textSecondary,
                modifier = Modifier
                    .size(17.dp)
                    .graphicsLayer { rotationZ = if (open) 180f else 0f }
            )
        }

        // The list is cheap to show and expensive to lay out: three rows on an inset plate, inside a
        // scrolling inspector, inside a card with four inner shadows. `expandVertically` re-measures that
        // subtree on every frame of the expansion — which is the hitch this list had, not the tap itself.
        //
        // A fade on a pre-composed list is the same reveal with no layout on the clock: the rows are
        // measured once, and only alpha and a short rise animate. The motion reads as a popover settling
        // rather than a drawer sliding, which is what a menu under a field should look like.
        AnimatedVisibility(
            visible = open && enabled,
            enter = fadeIn(tween(90)) +
                slideInVertically(tween(110)) { -it / 3 } +
                scaleIn(tween(110), initialScale = 0.98f),
            exit = fadeOut(tween(70))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 5.compactSpace)
                    .clip(fieldShape)
                    .background(plate.insetLight.copy(alpha = 0.5f))
                    .padding(5.compactSpace),
                verticalArrangement = Arrangement.spacedBy(3.compactSpace)
            ) {
                SceneZone.entries.forEach { zone ->
                    val active = zone == current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.compactCorner))
                            .background(if (active) plate.insetMid else plate.insetLight.copy(alpha = 0.01f))
                            .clickable {
                                open = false
                                // Picking is applying.
                                if (!active) onPick(zone)
                            }
                            .padding(horizontal = 9.compactSpace, vertical = 9.compactSpace),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(RoundedCornerShape(999.compactCorner))
                                .background(zoneTint(zone).fill)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = zoneTitle(zone),
                            fontSize = 11.compactSp,
                            fontWeight = FontWeight.ExtraBold,
                            color = plate.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        if (active) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                tint = plate.statusGreen,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun zoneTitle(zone: SceneZone): String = when (zone) {
    SceneZone.TOP -> "Top third"
    SceneZone.CENTRE -> "Middle"
    SceneZone.BOTTOM -> "Bottom third"
}

@Composable
private fun zoneTint(zone: SceneZone) = LocalArcPlate.current.tinted(
    when (zone) {
        SceneZone.TOP -> TintHue.SKY
        SceneZone.CENTRE -> TintHue.MINT
        SceneZone.BOTTOM -> TintHue.LAVENDER
    }
)

@Composable
private fun EditorChip(
    label: String,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    onClick: () -> Unit
) {
    val plate = LocalArcPlate.current
    // Two materials, resolved once: the filled chip and its quiet sibling. Reading the theme here (rather
    // than in the expressions below) keeps both the body and its ink from the same resolution, so a
    // ground switch cannot pair one with the other's palette.
    val filledTint = plate.tinted(TintHue.MINT)
    val quietTint = plate.tinted(TintHue.LAVENDER).pale(0.45f, plate.isDark)
    NeuRaisedSurface(
        modifier = modifier,
        shape = RoundedCornerShape(999.compactCorner),
        cornerRadius = 999.dp,
        elevation = if (filled) 5.dp else 3.dp,
        clayTint = if (filled) filledTint else quietTint,
        onClick = onClick
    ) {
        Text(
            text = label.uppercase(),
            fontSize = 8.5.compactSp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.5.sp,
            color = if (filled) filledTint.contentColor else quietTint.contentColor,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 9.compactSpace)
                .padding(horizontal = 4.compactSpace)
        )
    }
}

@Composable
private fun SourceAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    onClick: () -> Unit
) {
    val plate = LocalArcPlate.current
    val activeTint = plate.tinted(TintHue.BUTTER)
    val quietTint = plate.tinted(TintHue.LAVENDER).pale(0.5f, plate.isDark)
    NeuRaisedSurface(
        modifier = modifier,
        shape = RoundedCornerShape(14.compactCorner),
        cornerRadius = 14.dp,
        elevation = 3.dp,
        clayTint = if (active) activeTint else quietTint,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.compactSpace),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) activeTint.contentColor else quietTint.contentColor,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = label.uppercase(),
                fontSize = 7.5.compactSp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.3.sp,
                color = if (active) activeTint.contentColor else quietTint.contentColor,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * The presentation row: how a source's picture sits in the box the user drew.
 *
 * Three segments rather than a switch, because there are three honest answers and all three are used: a
 * screen is read (Fit), a background is covered (Fill), and Stretch is the one that distorts — offered
 * because some compositions want it, labelled so nobody discovers it by accident. The row also states the
 * consequence in words under the choice, so "why does my share have bars" is answered where it is asked.
 */
/**
 * The way into the background editor.
 *
 * It states what the background currently is — "Solid · Studio", "Gradient · top to bottom", "Blurred capture" — because
 * the canvas can be entirely covered by sources, and without a line the user has no way to tell whether the ground
 * underneath is the one they set.
 */
/**
 * How this scene arrives on air.
 *
 * A scene-level property, not a global preference: the switch is part of the composition. It is stated with its
 * duration because that is the part users notice — "fade" and "half a second" together are what a viewer sees, and a
 * transition whose length lives somewhere else is one the user has to remember rather than choose.
 *
 * These are the transitions the **frame pipeline** can actually run (see [SceneTransition]); nothing is offered here
 * that would only animate the editor.
 */
@Composable
private fun TransitionRow(
    current: SceneTransition,
    onPick: (SceneTransition) -> Unit
) {
    val plate = LocalArcPlate.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.compactSpace),
        verticalArrangement = Arrangement.spacedBy(5.compactSpace)
    ) {
        Text(
            text = "ARRIVES ON AIR BY",
            fontSize = 8.5.compactSp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.6.sp,
            color = plate.textSecondary
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.compactSpace)) {
            SceneTransition.entries.forEach { option ->
                val active = option == current
                val tint = plate.tinted(if (active) TintHue.MINT else TintHue.LAVENDER)
                NeuRaisedSurface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.compactCorner),
                    cornerRadius = 12.dp,
                    elevation = if (active) 5.dp else 2.dp,
                    clayTint = if (active) tint else tint.pale(0.55f, plate.isDark),
                    onClick = { onPick(option) }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 7.compactSpace),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(1.compactSpace)
                    ) {
                        Text(
                            text = option.label.uppercase(),
                            fontSize = 8.5.compactSp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.4.sp,
                            color = tint.contentColor
                        )
                        Text(
                            text = if (option.durationMs == 0L) "instant" else "${option.durationMs} ms",
                            fontSize = 7.5.compactSp,
                            color = tint.contentColor.copy(alpha = 0.75f)
                        )
                    }
                }
            }
        }
        Text(
            text = current.detail + ".",
            fontSize = 9.compactSp,
            lineHeight = 12.compactLineSp,
            color = plate.textSecondary,
            modifier = Modifier.padding(horizontal = 2.compactSpace)
        )
    }
}

@Composable
private fun BackgroundRow(background: SceneBackground, onOpen: () -> Unit) {
    val plate = LocalArcPlate.current
    val summary = when (background.mode) {
        BackgroundMode.SOLID -> {
            val preset = SceneBackground.PRESETS.firstOrNull { it.second == background.color }
            "Solid" + (preset?.let { " · ${it.first}" } ?: "")
        }
        BackgroundMode.GRADIENT -> "Gradient · ${background.direction.label.lowercase()}"
        BackgroundMode.IMAGE -> if (background.imageUri == null) "Image · none picked yet" else "Image"
        BackgroundMode.BLUR -> if (background.dim > 0.01f) {
            "Blurred capture · dimmed"
        } else {
            "Blurred capture"
        }
        BackgroundMode.TRANSPARENT -> "Transparent · resolves to a colour"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.compactCorner))
            .background(plate.insetMid)
            .border(1.dp, plate.insetDark, RoundedCornerShape(14.compactCorner))
            .clickable(onClick = onOpen)
            .padding(horizontal = 12.compactSpace, vertical = 10.compactSpace),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.compactSpace)
    ) {
        // The swatch is the real colour, not a tint of it: a background colour that only approximates the chosen one
        // is worse than no swatch at all.
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(
                    // Both branches are Brushes: an if/else that yields a Brush on one side and a Color on the
                    // other has `Any` as its type, and `Modifier.background` has no overload for that.
                    if (background.mode == BackgroundMode.GRADIENT) {
                        Brush.linearGradient(listOf(Color(background.color), Color(background.color2)))
                    } else {
                        SolidColor(Color(background.color))
                    }
                )
                .border(1.dp, plate.insetDark, CircleShape)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.compactSpace)) {
            Text(text = "BACKGROUND", fontSize = 8.5.compactSp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp, color = plate.textSecondary)
            Text(text = summary, fontSize = 12.compactSp, fontWeight = FontWeight.Bold, color = plate.textPrimary)
        }
        Text(text = "Edit", fontSize = 10.compactSp, fontWeight = FontWeight.Bold, color = plate.tinted(TintHue.MINT).contentColor)
    }
}

/**
 * The framing row: whether this source is showing all of its picture, and the way to change that.
 *
 * It states the window in the same units the model stores — percentages of the source — because that is the
 * difference between "the app zoomed my picture" and "I chose a window on my picture". A source with no crop says so
 * and offers the one action that applies; a cropped one also offers the reset.
 */
@Composable
private fun FramingRow(
    framing: SourceFraming,
    onOpen: () -> Unit,
    onReset: () -> Unit,
    onMatchCanvas: () -> Unit
) {
    val plate = LocalArcPlate.current
    val crop = framing.crop
    val tint = plate.tinted(TintHue.SKY)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.compactSpace),
        verticalArrangement = Arrangement.spacedBy(5.compactSpace)
    ) {
        Text(
            text = "SOURCE FRAMING",
            fontSize = 8.5.compactSp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.6.sp,
            color = plate.textSecondary
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.compactSpace)) {
            NeuRaisedSurface(
                modifier = Modifier.weight(1.4f),
                shape = RoundedCornerShape(12.compactCorner),
                cornerRadius = 12.dp,
                clayTint = if (crop.isWhole) tint.pale(0.55f, plate.isDark) else tint,
                onClick = onOpen
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.compactSpace),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Crop,
                        contentDescription = null,
                        tint = tint.contentColor,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (crop.isWhole) "FRAME THE PICTURE" else "CHANGE FRAMING",
                        fontSize = 8.5.compactSp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.4.sp,
                        color = tint.contentColor,
                        modifier = Modifier.padding(start = 5.compactSpace)
                    )
                }
            }
            if (!crop.isWhole) {
                NeuRaisedSurface(
                    modifier = Modifier.weight(0.7f),
                    shape = RoundedCornerShape(12.compactCorner),
                    cornerRadius = 12.dp,
                    clayTint = plate.tinted(TintHue.LAVENDER).pale(0.45f, plate.isDark),
                    onClick = onReset
                ) {
                    Text(
                        text = "WHOLE",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.compactSpace),
                        fontSize = 8.5.compactSp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.4.sp,
                        textAlign = TextAlign.Center,
                        color = plate.textPrimary
                    )
                }
            }
        }
        // The one tap that fixes the common case: a capture whose useful part has the canvas's own shape.
        //
        // It is a separate control from "frame the picture" because it is a different question — not "which region?"
        // but "make this fill the frame" — and because it is the answer people actually reach for when a share
        // arrives as a strip.
        NeuRaisedSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.compactCorner),
            cornerRadius = 12.dp,
            clayTint = plate.tinted(TintHue.MINT).pale(0.5f, plate.isDark),
            onClick = onMatchCanvas
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.compactSpace),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.FitScreen,
                    contentDescription = null,
                    tint = plate.tinted(TintHue.MINT).contentColor,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "MATCH THE CANVAS · FILL THE FRAME",
                    fontSize = 8.5.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.4.sp,
                    color = plate.tinted(TintHue.MINT).contentColor,
                    modifier = Modifier.padding(start = 5.compactSpace)
                )
            }
        }
        Text(
            text = if (crop.isWhole) {
                "The whole picture is shown. Framing it crops to a region — the way a landscape game is taken " +
                    "out of a portrait screen capture."
            } else {
                "${(crop.width * 100).roundToInt()}% × ${(crop.height * 100).roundToInt()}% of the picture, at " +
                    "${(framing.zoom * 100).roundToInt()}% zoom. Only this region is broadcast."
            },
            fontSize = 9.compactSp,
            lineHeight = 12.compactLineSp,
            color = plate.textSecondary,
            modifier = Modifier.padding(horizontal = 2.compactSpace)
        )
    }
}

/**
 * Exact position and size, as percentages of the frame.
 *
 * Numeric entry is not a fallback for a missing gesture — the gestures are there — it is what makes a composition
 * *reproducible*: two sources aligned to 50 % are aligned, and a source matched to another's width is a number, not a
 * drag that was nearly right. The fields commit on focus loss and on Done, never per keystroke: a half-typed "1"
 * would otherwise be written as a 1 % box and then corrected, which is two writes and a flicker.
 *
 * Collapsed until asked for, because on a phone the canvas is the instrument and this is the ruler.
 */
@Composable
private fun GeometryRow(
    layer: SceneLayer,
    aspect: SceneAspect,
    onSetPosition: (Float, Float) -> Unit,
    onSetSize: (Float?, Float?) -> Unit
) {
    val plate = LocalArcPlate.current
    var expanded by remember(layer.id) { mutableStateOf(false) }
    var lockProportion by remember(layer.id) { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.compactSpace),
        verticalArrangement = Arrangement.spacedBy(5.compactSpace)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "EXACT GEOMETRY",
                fontSize = 8.5.compactSp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.6.sp,
                color = plate.textSecondary,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${(layer.x * 100).roundToInt()} , ${(layer.y * 100).roundToInt()} · " +
                    "${(layer.w * 100).roundToInt()} × ${(layer.h * 100).roundToInt()} %",
                fontSize = 9.compactSp,
                fontWeight = FontWeight.ExtraBold,
                color = plate.textPrimary
            )
            NeuIconButton(
                onClick = { expanded = !expanded },
                icon = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                size = 26.dp,
                contentDescription = if (expanded) "Hide exact geometry" else "Show exact geometry"
            )
        }

        if (!expanded) return@Column

        val enabled = !layer.locked
        // Position, then size. Two rows of two fields is the smallest honest form: each axis is its own value, and
        // pairing them is how a reader knows the pairs belong together.
        Row(horizontalArrangement = Arrangement.spacedBy(6.compactSpace)) {
            PercentField(
                label = "X",
                value = layer.x,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                onCommit = { onSetPosition(it, layer.y) }
            )
            PercentField(
                label = "Y",
                value = layer.y,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                onCommit = { onSetPosition(layer.x, it) }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.compactSpace)) {
            PercentField(
                label = "W",
                value = layer.w,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                onCommit = { w ->
                    if (lockProportion) {
                        // Proportional: the height follows the width through the picture's own shape, which is what
                        // the corner grips do. Editing one axis must not silently distort the picture.
                        val canvasAspect = aspect.width.toFloat() / aspect.height
                        onSetSize(w, SceneGeometry.heightForWidth(w, layer.croppedAspect, canvasAspect))
                    } else {
                        onSetSize(w, null)
                    }
                }
            )
            PercentField(
                label = "H",
                value = layer.h,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                onCommit = { h ->
                    if (lockProportion) {
                        val canvasAspect = aspect.width.toFloat() / aspect.height
                        onSetSize(SceneGeometry.widthForHeight(h, layer.croppedAspect, canvasAspect), h)
                    } else {
                        onSetSize(null, h)
                    }
                }
            )
            NeuRaisedSurface(
                modifier = Modifier.width(64.dp),
                shape = RoundedCornerShape(10.compactCorner),
                cornerRadius = 10.dp,
                clayTint = if (lockProportion) {
                    plate.tinted(TintHue.MINT)
                } else {
                    plate.tinted(TintHue.LAVENDER).pale(0.5f, plate.isDark)
                },
                onClick = { lockProportion = !lockProportion }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 7.compactSpace),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (lockProportion) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                        contentDescription = null,
                        tint = plate.textPrimary,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = if (lockProportion) "LOCK" else "FREE",
                        fontSize = 8.compactSp,
                        fontWeight = FontWeight.ExtraBold,
                        color = plate.textPrimary,
                        modifier = Modifier.padding(start = 3.compactSpace)
                    )
                }
            }
        }
        Text(
            text = if (lockProportion) {
                "Proportional: editing one size keeps the picture's shape."
            } else {
                "Free: width and height are independent, so the picture can be stretched deliberately."
            },
            fontSize = 9.compactSp,
            lineHeight = 12.compactLineSp,
            color = plate.textSecondary,
            modifier = Modifier.padding(horizontal = 2.compactSpace)
        )
    }
}

/**
 * One percentage field.
 *
 * Holds a draft string while editing so a half-typed value is never written to the model, and commits a clamped
 * fraction on Done or focus loss. The clamp is [SceneGeometry.MIN_SIZE]..1 by way of the model's own setters, so an
 * out-of-range entry is corrected rather than rejected silently.
 */
@Composable
private fun PercentField(
    label: String,
    value: Float,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onCommit: (Float) -> Unit
) {
    val plate = LocalArcPlate.current
    var draft by remember(value) { mutableStateOf((value * 100).roundToInt().toString()) }
    NeuInsetWell(
        modifier = modifier.height(34.dp),
        shape = RoundedCornerShape(9.compactCorner)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 7.compactSpace),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontSize = 9.compactSp,
                fontWeight = FontWeight.ExtraBold,
                color = plate.textSecondary
            )
            BasicTextField(
                value = draft,
                onValueChange = { text -> draft = text.filter { it.isDigit() }.take(3) },
                enabled = enabled,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 11.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (enabled) plate.textPrimary else plate.textSecondary,
                    textAlign = TextAlign.End
                ),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = { draft.toFloatOrNull()?.let { onCommit((it / 100f).coerceIn(0f, 1f)) } }
                ),
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { state ->
                        if (!state.isFocused) {
                            draft.toFloatOrNull()?.let { onCommit((it / 100f).coerceIn(0f, 1f)) }
                        }
                    }
            )
            Text(
                text = "%",
                fontSize = 9.compactSp,
                color = plate.textSecondary
            )
        }
    }
}

@Composable
private fun FitRow(
    current: LayerFit,
    onPick: (LayerFit) -> Unit
) {
    val plate = LocalArcPlate.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.compactSpace),
        verticalArrangement = Arrangement.spacedBy(5.compactSpace)
    ) {
        Text(
            text = "PICTURE FIT",
            fontSize = 8.5.compactSp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.6.sp,
            color = plate.textSecondary
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.compactSpace)) {
            LayerFit.entries.forEach { fit ->
                val active = fit == current
                val tint = plate.tinted(if (active) TintHue.MINT else TintHue.LAVENDER)
                NeuRaisedSurface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.compactCorner),
                    cornerRadius = 12.dp,
                    elevation = if (active) 5.dp else 2.dp,
                    clayTint = if (active) tint else tint.pale(0.55f, plate.isDark),
                    onClick = { onPick(fit) }
                ) {
                    Text(
                        text = fit.label.uppercase(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 7.compactSpace),
                        fontSize = 8.5.compactSp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.4.sp,
                        textAlign = TextAlign.Center,
                        color = tint.contentColor
                    )
                }
            }
        }
        Text(
            text = current.detail + ".",
            fontSize = 9.compactSp,
            lineHeight = 12.compactLineSp,
            color = plate.textSecondary,
            modifier = Modifier.padding(horizontal = 2.compactSpace)
        )
    }
}

/**
 * The Share row: the only control a screen source needs.
 *
 * It is one row that changes meaning with the projection's state rather than a switch plus a status plus
 * a button. Stopping is a different **action**, not an unticked box — the user is revoking a read of their
 * display, and that deserves its own tap and its own word.
 */
@Composable
private fun ScreenShareRow(
    session: ScreenCapture.Session,
    onStart: () -> Unit,
    visible: Boolean,
    onToggleLayer: () -> Unit,
    notificationBlocked: Boolean,
    onOpenNotificationSettings: () -> Unit
) {
    val plate = LocalArcPlate.current
    val live = session.state == ScreenCapture.State.LIVE
    val tint = plate.tinted(if (live) TintHue.MINT else TintHue.SKY)
    NeuRaisedSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.compactCorner),
        cornerRadius = 14.dp,
        elevation = 4.dp,
        clayTint = tint,
        onClick = if (live) onToggleLayer else onStart
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.compactSpace, vertical = 9.compactSpace),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (live) Icons.Outlined.StopScreenShare else Icons.Outlined.ScreenShare,
                contentDescription = null,
                tint = tint.contentColor,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (live) {
                        if (visible) "Hide screen in this scene" else "Show screen in this scene"
                    } else "Connect shared screen input",
                    fontSize = 11.5.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    color = tint.contentColor
                )
                Text(
                    text = if (notificationBlocked && live) {
                        "${session.statusLine} · notification blocked"
                    } else {
                        if (live) "Shared input · crop, size and visibility are independent per layer"
                        else session.statusLine
                    },
                    fontSize = 9.5.compactSp,
                    lineHeight = 12.compactLineSp,
                    color = tint.contentColor.copy(alpha = 0.75f)
                )
            }
        }
    }

    // The notification is how a live share is seen and stopped from the shade. When the platform will
    // not show it, this is the one route a second runtime request cannot open, so it is offered plainly.
    if (notificationBlocked && live) {
        Spacer(modifier = Modifier.height(5.dp))
        NeuRaisedSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.compactCorner),
            cornerRadius = 12.dp,
            elevation = 2.dp,
            clayTint = plate.tinted(TintHue.BUTTER).pale(0.35f, plate.isDark),
            onClick = onOpenNotificationSettings
        ) {
            Column(modifier = Modifier.padding(horizontal = 10.compactSpace, vertical = 8.compactSpace)) {
                Text(
                    text = "Allow notifications",
                    fontSize = 10.5.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    color = plate.tinted(TintHue.BUTTER).contentColor
                )
                Text(
                    text = "Android hides a screen share's notification without it. Opens this app's " +
                        "notification settings.",
                    fontSize = 9.compactSp,
                    lineHeight = 12.compactLineSp,
                    color = plate.tinted(TintHue.BUTTER).contentColor.copy(alpha = 0.75f)
                )
            }
        }
    }
}

/** The gallery row a media source needs: one clear action, and what state it is in. */
@Composable
private fun MediaRow(
    hasMedia: Boolean,
    isVideo: Boolean,
    onPick: ((SceneSourceKind) -> Unit)?
) {
    val plate = LocalArcPlate.current
    NeuRaisedSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.compactCorner),
        cornerRadius = 14.dp,
        elevation = 4.dp,
        clayTint = plate.tinted(TintHue.PEACH),
        onClick = { onPick?.invoke(if (isVideo) SceneSourceKind.VIDEO else SceneSourceKind.IMAGE) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.compactSpace, vertical = 9.compactSpace),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isVideo) Icons.Outlined.Movie else Icons.Outlined.Image,
                contentDescription = null,
                tint = plate.tinted(TintHue.PEACH).contentColor,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (hasMedia) {
                        "Replace ${if (isVideo) "video" else "image"}"
                    } else {
                        "Choose ${if (isVideo) "video" else "image"} from gallery"
                    },
                    fontSize = 11.5.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    color = plate.tinted(TintHue.PEACH).contentColor
                )
                Text(
                    text = if (hasMedia) {
                        "Picked from your gallery · fitted to the frame"
                    } else {
                        "Uses the system picker — no storage permission"
                    },
                    fontSize = 9.5.compactSp,
                    color = plate.tinted(TintHue.PEACH).contentColor.copy(alpha = 0.75f)
                )
            }
        }
    }
}

/**
 * The source grid: two columns of small cards.
 *
 * Each card is the source's identity — kind, name, and whether it covers the frame — and its remove
 * control sits in the card's own corner rather than as a full-width row action. That is the one
 * placement rule this page now follows everywhere: destructive controls belong to the thing they
 * destroy, at its edge, never mid-row where a thumb can catch them on the way to a resize.
 */
@Composable
private fun SourceGrid(
    sources: List<SceneLayer>,
    selectedId: String?,
    canvasAspect: Float,
    onSelect: (String?) -> Unit,
    onFitTo: (String, SceneZone) -> Unit,
    onToggleLock: (String) -> Unit,
    onRemove: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(7.compactSpace)) {
        sources.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.compactSpace)
            ) {
                row.forEach { layer ->
                    SourceCard(
                        layer = layer,
                        selected = layer.id == selectedId,
                        canvasAspect = canvasAspect,
                        modifier = Modifier.weight(1f),
                        onSelect = { onSelect(layer.id) },
                        onFitTo = { zone -> onFitTo(layer.id, zone) },
                        onToggleLock = { onToggleLock(layer.id) },
                        onRemove = { onRemove(layer.id) }
                    )
                }
                if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * One source, in the list.
 *
 * ## Why the tap was broken
 *
 * The whole card was a clickable surface *and* the lock and remove buttons inside it were clickable
 * surfaces of their own. In Compose, a child that handles a click consumes it, so those two buttons
 * worked while the rest of the card — the 60-odd dp between them, which is where a thumb actually lands
 * — did nothing. The card looked selected-or-not with no way to change it, which is exactly what was
 * reported.
 *
 * The rule that fixes it, applied everywhere in this file now: **a container that holds controls does
 * not handle clicks for its own area.** Selection is an explicit, full-width target under the identity
 * row — a real button with its own label — instead of an ambient tap on a panel. That is also better for
 * anyone using a screen reader: "Select Screen share" is an action, not an accident of where you missed.
 */
@Composable
private fun SourceCard(
    layer: SceneLayer,
    selected: Boolean,
    canvasAspect: Float,
    modifier: Modifier = Modifier,
    onSelect: () -> Unit,
    onFitTo: (SceneZone) -> Unit,
    onToggleLock: () -> Unit,
    onRemove: () -> Unit
) {
    val plate = LocalArcPlate.current
    val tint = layer.kind.clayTint()

    NeuRaisedSurface(
        modifier = modifier,
        shape = RoundedCornerShape(15.compactCorner),
        cornerRadius = 15.dp,
        elevation = if (selected) 6.dp else 3.dp,
        clayTint = if (selected) tint else tint.pale(0.42f, plate.isDark)
    ) {
        Column(modifier = Modifier.padding(8.compactSpace)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PillIconBadge(icon = layer.kind.icon(), clayTint = tint, size = 24.dp)
                Spacer(modifier = Modifier.weight(1f))
                NeuIconButton(
                    onClick = onToggleLock,
                    icon = if (layer.locked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                    size = 22.dp,
                    contentDescription = if (layer.locked) {
                        "Unlock ${layer.label}"
                    } else {
                        "Lock ${layer.label}"
                    },
                    tint = if (layer.locked) plate.tinted(TintHue.MINT).contentColor else null
                )
                NeuIconButton(
                    onClick = onRemove,
                    icon = Icons.Outlined.Close,
                    size = 22.dp,
                    contentDescription = "Remove ${layer.label}"
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = layer.label,
                fontSize = 11.compactSp,
                fontWeight = FontWeight.ExtraBold,
                color = plate.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (layer.isFullFrame) "Full frame" else
                    "${(layer.w * 100).roundToInt()}% × ${(layer.h * 100).roundToInt()}",
                fontSize = 9.5.compactSp,
                color = plate.textSecondary,
                maxLines = 1
            )

            // The selection target: the whole width of the card, with a label, so it is unambiguous
            // where to tap and what the tap does. It replaces the ambient click on the panel.
            Spacer(modifier = Modifier.height(7.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.compactCorner))
                    .background(if (selected) tint.fill else plate.insetMid)
                    .clickable(enabled = !selected, role = Role.Button, onClick = onSelect)
                    .padding(vertical = 6.compactSpace),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (selected) "SELECTED · ON CANVAS" else "SELECT ON CANVAS",
                    fontSize = 8.compactSp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                    color = if (selected) tint.contentColor else plate.textSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }

            // The three thirds, offered per card. This is the "ask to apply top or bottom" answer:
            // one tap moves the source into that third at its own proportions, so a banner is never
            // dropped in the middle over the gameplay by accident.
            if (selected) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.compactSpace)) {
                    SceneZone.entries.forEach { zone ->
                        val active = layer.zoneOf() == zone
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(999.compactCorner))
                                .background(if (active) plate.tinted(TintHue.LAVENDER).fill else plate.insetMid)
                                .clickable(enabled = !active) { onFitTo(zone) }
                                .padding(vertical = 4.compactSpace),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = when (zone) {
                                    SceneZone.TOP -> "TOP"
                                    SceneZone.CENTRE -> "MID"
                                    SceneZone.BOTTOM -> "BOT"
                                },
                                fontSize = 7.5.compactSp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.4.sp,
                                color = if (active) plate.tinted(TintHue.LAVENDER).contentColor else plate.textSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The source's name, in a carved field.
 *
 * Kept as local draft text and committed on each change, so the canvas tag and the list stay in step
 * while typing, and a genuinely empty name is simply never written.
 */
@Composable
private fun SourceNameField(
    value: String,
    onValueChange: (String) -> Unit,
    onCommit: () -> Unit
) {
    val plate = LocalArcPlate.current
    NeuInsetWell(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp),
        shape = RoundedCornerShape(999.compactCorner)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.compactSpace),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Edit,
                contentDescription = null,
                tint = plate.textSecondary,
                modifier = Modifier.size(12.dp)
            )
            Spacer(modifier = Modifier.width(7.dp))
            BasicTextField(
                value = value,
                onValueChange = {
                    onValueChange(it)
                    onCommit()
                },
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 12.compactSp,
                    fontWeight = FontWeight.Bold,
                    color = plate.textPrimary
                ),
                cursorBrush = SolidColor(plate.accent),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

