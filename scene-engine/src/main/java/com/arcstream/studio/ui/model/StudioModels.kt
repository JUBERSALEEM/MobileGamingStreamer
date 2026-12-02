package com.arcstream.studio.ui.model

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.arcstream.studio.ui.components.IngestMode
import com.arcstream.studio.ui.components.RtmpPlatformCatalog
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Where a destination came from.
 *
 * [CATALOG] entries are the platforms the app ships with: they are switched on/off from Settings and
 * can never be deleted. [PIPELINE] entries were added by the user through the add-destination
 * pipeline and can be removed again.
 */
enum class DestinationOrigin { CATALOG, PIPELINE }

/**
 * One broadcast output.
 *
 * This is the **only** destination model in the app. Live renders the ones that are `enabled`,
 * Settings shows the complete list, and both read the same flags, so a toggle in Settings appears on
 * Live immediately with no second copy of the state to keep in sync.
 */
data class StreamDestinationUi(
    val id: String,
    val platformId: String,
    val displayTitle: String,
    val serverUrl: String = "",
    val streamKey: String = "",
    val linked: Boolean = false,
    val account: String = "",
    val enabled: Boolean = false,
    val origin: DestinationOrigin = DestinationOrigin.CATALOG
) {
    val platform get() = RtmpPlatformCatalog.find(platformId)

    /** Account publishers connect through sign-in and never need a key. */
    val signInOnly: Boolean get() = platform?.mode == IngestMode.SIGN_IN

    val requiresSignIn: Boolean get() = signInOnly && !linked

    val missingKey: Boolean get() = !signInOnly && streamKey.isBlank()

    val urlMissing: Boolean get() = !signInOnly && serverUrl.isBlank()

    /** True when this output could actually connect right now. */
    val connectable: Boolean get() = if (signInOnly) linked else !urlMissing && !missingKey

    /** Short chip text. Never claims a connection the app cannot make. */
    val statusLabel: String
        get() = when {
            requiresSignIn -> "SIGN IN"
            urlMissing -> "NO URL"
            missingKey -> "NO KEY"
            enabled -> "ARMED"
            else -> "OFF"
        }

    /** One-line explanation shown under the title. */
    val statusLine: String
        get() = when {
            requiresSignIn -> "Sign in to publish · no key needed"
            urlMissing -> "No ingest endpoint yet"
            missingKey -> "Paste the stream key to arm this output"
            else -> maskedEndpoint
        }

    /** Endpoint with the middle of the host kept but the path flattened — never shows a key. */
    val maskedEndpoint: String
        get() = when {
            serverUrl.isBlank() -> "No endpoint"
            else -> serverUrl.removePrefix("rtmps://").removePrefix("rtmp://").trimEnd('/') + "/···"
        }

    val maskedKey: String
        get() = when {
            streamKey.isBlank() -> "No key stored"
            streamKey.length <= 8 -> "••••••••"
            else -> streamKey.take(4) + "••••" + streamKey.takeLast(4)
        }
}

/**
 * Per-destination encoder profile.
 *
 * Lives outside the destination so that Live, Settings and the destination sheet all edit the *same*
 * values — the previous build had three independent copies of orientation / resolution / frame rate.
 */
data class VideoProfile(
    /**
     * The live plan ships **portrait at 1440p**.
     *
     * 1 is "Portrait" and 2 is "1440p" in [orientationOptions] / [resolutionOptions] — a phone streams
     * vertically, and the app is built for mobile gamers who broadcast the screen they are holding.
     * These two numbers are the single definition of "the plan this app ships with": the Live page's
     * sections, every destination that has no override yet (`profileFor`), and the "reset" action all
     * read this constructor, so none of them can disagree about the default.
     */
    val orientationIndex: Int = 1,
    val resolutionIndex: Int = 2,
    val frameRateIndex: Int = 0,
    val bitrateIndex: Int = 2,
    val keyframeIndex: Int = 1
) {
    val orientation: String get() = orientationOptions[orientationIndex]
    val resolutionP: Int
        get() = when (resolutionIndex) {
            0 -> 720
            1 -> 1080
            else -> 1440
        }
    val fps: Int get() = if (frameRateIndex == 0) 30 else 60
    val bitrateLabel: String
        get() = if (bitrateIndex == 0) "auto bitrate" else "${bitrateOptions[bitrateIndex]} kbps"
    val keyframeLabel: String get() = keyframeOptions[keyframeIndex]

    /** The plan a destination is actually encoding, as one readable line. */
    val planLine: String
        get() = "${resolutionP}p$fps · $orientation · $bitrateLabel · I-frame $keyframeLabel"

    companion object {
        val orientationOptions = listOf("Auto", "Landscape", "Portrait")
        val resolutionOptions = listOf("720p", "1080p", "1440p")
        val frameRateOptions = listOf("30 fps", "60 fps")
        val bitrateOptions = listOf("Auto", "3500", "6000", "9000", "12000", "18000")
        val keyframeOptions = listOf("1 s", "2 s", "3 s", "4 s")
    }
}

/* ------------------------------------------------------------------------------------------------
 * Scenes
 * ---------------------------------------------------------------------------------------------- */

/**
 * Canvas shape.
 *
 * A scene is built for exactly one canvas and its sources are arranged on it freely, exactly as
 * OBS and Streamlabs work: the canvas has a fixed resolution, and every source carries its own
 * position and size inside that space. Nothing about the layout is imposed — in particular there is
 * no reserved strip at the top or bottom of the frame, because there is no such thing in a broadcast
 * canvas. The frame is simply the frame, and all of it is placeable.
 */
enum class SceneAspect(val label: String, val ratio: Float, val width: Int, val height: Int) {
    VERTICAL("Portrait 9:16", 9f / 16f, 1080, 1920),
    HORIZONTAL("Wide 16:9", 16f / 9f, 1920, 1080);

    val portrait: Boolean get() = this == VERTICAL
    val pixels: String get() = "$width × $height"
}

/**
 * What a source is. The kind decides the icon, the tint and the native shape the source keeps when it
 * is added, and nothing else — position and size are always the user's.
 */
/**
 * The three equal bands of the frame. These are exactly the thirds the canvas draws as its guide, so a
 * layer that is "in the top band" is inside the top third of the picture, and never over the stage.
 */
enum class SceneZone(val label: String) {
    TOP("Top third"),
    CENTRE("Middle third"),
    BOTTOM("Bottom third")
}

/**
 * How a source's picture is presented inside its box.
 *
 * ## Why this is per-layer state and not a global rule
 *
 * The box is the **composition** — the user drew it, and the canvas, the guides and the broadcast all
 * agree on it. The picture inside it is a separate decision, and the three answers are genuinely
 * different:
 *
 *  - [FIT]   the whole picture, letterboxed. Nothing is hidden and nothing is distorted.
 *  - [FILL]  the picture covers the box; the overflow is cropped evenly on both axes.
 *  - [STRETCH] the picture is distorted to the box's exact shape.
 *
 * The previous build had no such concept: every screen source was drawn `FillBounds` — **stretch** —
 * whether or not anyone asked for it. That is why a phone display in a 9:16 box arrived squashed, and why
 * "stretch" could not be tested: it was not a setting, it was the only behaviour.
 *
 * Defaults are chosen per kind, not globally: a screen is read as text, so it defaults to [FIT] and can
 * never be silently cropped or distorted; a photo or clip is a background, so it defaults to [FILL], which
 * is exactly what the canvas already did for them.
 */
enum class LayerFit(val label: String, val detail: String) {
    FIT("Fit", "Whole picture, letterboxed"),
    FILL("Fill", "Covers the box, cropped"),
    STRETCH("Stretch", "Distorted to the box");

    companion object {
        /** The default a newly created source of this kind gets. */
        /**
         * Screen capture stretches into its scene slot without automatic edge cropping; file-backed media and overlays keep their
         * complete picture by default. The source's box is what defines the composition, so a screen layer in a
         * portrait band must cover that whole band rather than float inside it with bars.
         */
        fun defaultFor(kind: SceneSourceKind): LayerFit =
            if (kind == SceneSourceKind.SCREEN) STRETCH else FIT
    }
}

enum class CameraFacing { FRONT, BACK }

enum class SceneSourceKind(val label: String, val aspect: Float) {
    SCREEN("Screen share", 16f / 9f),
    CAMERA("Camera", 16f / 9f),
    IMAGE("Image", 1f),
    VIDEO("Video loop", 16f / 9f),
    TEXT("Text", 3f),
    CHAT("Chat", 3f),
    ALERT("Alert", 3f),
    TIMER("Timer", 3f)
}

/**
 * One source on the canvas.
 *
 * Geometry is stored as **fractions of the canvas** (0..1), never pixels, exactly like OBS's
 * normalised source transform: [x]/[y] are the top-left corner and [w]/[h] the size. Fractions mean
 * the same composition survives a canvas resize — 1080×1920 and 720×1280 are the same layout — while
 * still allowing any source to be any size anywhere, including full frame.
 */
data class SceneLayer(
    val id: String,
    val label: String,
    val kind: SceneSourceKind,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    /** A video loop repeats. Static images and widgets do not. */
    val loop: Boolean = kind == SceneSourceKind.VIDEO,
    /** Degrees, clockwise. A source may be rotated freely, as on any desktop canvas. */
    val rotation: Float = 0f,
    /**
     * For image and video sources: the device media this source displays, as a content Uri string.
     * Null means nothing has been picked yet, and the canvas draws its placeholder. Stored as a
     * string because this model is data, not a Compose or Android type.
     */
    val mediaUri: String? = null,
    /**
     * How the picture is presented inside this box. See [LayerFit] — a separate decision from geometry,
     * and the reason a screen share is no longer silently stretched.
     */
    val fit: LayerFit = LayerFit.defaultFor(kind),
    /**
     * Width ÷ height of the picked media itself. Null until a file is picked, at which point the box
     * adopts it — the stored picture is shown whole, never stretched to the source's default shape.
     */
    val mediaAspect: Float? = null,
    /**
     * How the app placed this source when it was added — a band, the stage, or a responsive primary screen layer —
     * or null once the user has moved or resized it, because from then on the box is theirs.
     *
     * Recorded rather than inferred from the rectangle, and that distinction is not pedantry. Whether a source may
     * be re-shaped to suit its picture is a question about **intent**, and the rectangle cannot answer it: a
     * full-width source in the top third is geometrically indistinguishable from a **stage** source, because
     * "stage" was defined as "full width, flush left" — which a fresh band also is. Inferring it made pressing FIT
     * on a source in a band move that source to the middle of the frame as a full-canvas plate, and made the
     * band-shaped-to-its-picture correction impossible to tell apart from the user's own layout.
     */
    val placement: LayerPlacement? = null,
    /**
     * Which part of this source's **own picture** is shown, and how it is then fitted into the box.
     *
     * Separate from [fit] and from the transform, deliberately: a crop changes *what* the picture is, fit changes
     * how it sits in the box, and the box is the composition. See [SourceFraming]. Defaults to the whole picture, so
     * every scene saved before this field existed loads unchanged.
     */
    val framing: SourceFraming = SourceFraming.WHOLE,
    /**
     * A locked source cannot be moved, resized or rotated until it is unlocked, and its grips are not
     * drawn. Selection still works, because the lock exists to protect a finished element from a thumb
     * on the canvas, not to make it un-editable from the list.
     */
    val locked: Boolean = false,
    /**
     * Whether this source is composited at all.
     *
     * Separate from [locked]: a locked source is protected from editing, a hidden one is not drawn. A
     * single flag could not express "keep this layer's layout, but take it out of the shot", which is the
     * most common thing a broadcaster does with a layer mid-stream.
     */
    val visible: Boolean = true,
    /** Physical lens selected for a camera source; independent of its scene transform. */
    val cameraFacing: CameraFacing = CameraFacing.FRONT,
    /** Camera zoom multiplier; it changes the image crop, never the source rectangle. */
    val cameraZoom: Float = 1f,
    /** Wall-clock start for a count-up timer source; zero means a legacy timer starts when first displayed. */
    val timerStartedAtEpochMs: Long = 0L
) {
    val right: Float get() = x + w
    val bottom: Float get() = y + h
    /** True when the source covers the whole frame. */
    val isFullFrame: Boolean get() = x <= 0.001f && y <= 0.001f && w >= 0.999f && h >= 0.999f
    val centreX: Float get() = x + w / 2f
    val centreY: Float get() = y + h / 2f
    val areaPercent: Int get() = (w * h * 100f).roundToInt()
}

/**
 * A scene: a canvas and the sources on it, bottom of the list drawn first.
 *
 * [sources] is **empty by default**. An empty canvas is the honest starting point — the user adds a
 * screen share, a camera, an image or a looping video, and puts it wherever they want it. The old
 * build shipped a decorated stack of badges that nobody asked for and that could not be cleared
 * without hunting through a menu.
 */
data class SceneState(
    val id: String,
    val name: String,
    val aspect: SceneAspect = SceneAspect.VERTICAL,
    /**
     * How this scene arrives when it is taken to air.
     *
     * Stored per scene because a broadcaster's scenes are not interchangeable in this respect: a gameplay scene is
     * cut to, a "starting soon" card is faded. A global setting would have to be changed before every switch.
     */
    val transition: SceneTransition = SceneTransition.DEFAULT,
    val sources: List<SceneLayer> = emptyList(),
    /**
     * What the composition sits on.
     *
     * A first-class layer of the scene, not a source: it cannot be reordered, selected or deleted, and it is
     * what resolves the frame's transparency for the encoder. Defaults to the studio dark the canvas has
     * always drawn, so every existing scene keeps the ground it had.
     */
    val background: SceneBackground = SceneBackground()
) {
    val isEmpty: Boolean get() = sources.isEmpty()

    /** One-line description for the card: what is on the canvas, or that nothing is. */
    val summary: String
        get() = if (sources.isEmpty()) {
            "Empty canvas"
        } else {
            sources.joinToString(" · ") { it.label }
        }

    fun layer(id: String): SceneLayer? = sources.firstOrNull { it.id == id }
}

/**
 * The single owner of scene state.
 *
 * Hoisted out of the Studio composable so switching tabs, opening the editor or rotating can never
 * discard an edit — the canvas is genuinely live, not a preview that resets on recomposition.
 */
class SceneStudioState {
    val scenes = mutableStateListOf(
        SceneState(id = "scene_1", name = "Vertical live")
    )

    var activeSceneId by mutableStateOf("scene_1")
        private set

    /** Scene currently being renamed, if any. The rename happens inline on the card. */
    var renamingSceneId by mutableStateOf<String?>(null)

    private var counter = 1
    private var layerCounter = 0

    /** True once the library has been written to disk at least once. */
    var hasSavedSnapshot by mutableStateOf(false)
        private set

    /** A monotonically increasing count of committed edits, used to debounce the save. */
    var revision by mutableStateOf(0)
        private set

    val active: SceneState
        get() = scenes.firstOrNull { it.id == activeSceneId } ?: scenes.first()

    fun select(sceneId: String) {
        if (scenes.any { it.id == sceneId }) activeSceneId = sceneId
    }

    /**
     * Replaces the whole library with a loaded snapshot.
     *
     * Called once at start, before the UI can hold a stale scene in its own `remember`. The active id
     * is only adopted when it actually exists in the snapshot, so a corrupt pointer cannot leave the
     * app with no active scene.
     */
    fun restore(snapshot: SceneStore.Snapshot) {
        scenes.clear()
        scenes.addAll(snapshot.scenes)
        counter = maxOf(snapshot.sceneCounter, snapshot.scenes.size)
        layerCounter = snapshot.layerCounter
        activeSceneId = if (snapshot.scenes.any { it.id == snapshot.activeSceneId }) {
            snapshot.activeSceneId
        } else {
            snapshot.scenes.first().id
        }
        hasSavedSnapshot = true
        // Restored layers must keep their ids unique against future ones.
        val highest = snapshot.scenes
            .flatMap { scene -> scene.sources }
            .mapNotNull { layer ->
                layer.id.substringAfter("layer_", "").substringBefore('_').toIntOrNull()
            }
            .maxOrNull() ?: 0
        layerCounter = maxOf(layerCounter, highest)
    }

    /** The value the store writes. Pure read, no side effects. */
    fun snapshot(): SceneStore.Snapshot = SceneStore.Snapshot(
        scenes = scenes.toList(),
        activeSceneId = activeSceneId,
        sceneCounter = counter,
        layerCounter = layerCounter
    )

    /** Called by the owner after a successful write. */
    fun markSaved() {
        hasSavedSnapshot = true
    }

    /**
     * What the card can honestly claim about persistence.
     *
     * It never says a specific time: the save is debounced, so a clock readout would be a guess about
     * when the write landed. "Saved on this device" is true the moment a snapshot exists, and stops
     * being shown if the store is empty.
     */
    fun savedIndicator(): Boolean = hasSavedSnapshot

    private fun touch() {
        revision += 1
    }

    fun create(): SceneState {
        counter += 1
        val scene = SceneState(id = "scene_$counter", name = "Scene $counter")
        scenes.add(scene)
        activeSceneId = scene.id
        touch()
        return scene
    }

    /**
     * A new scene built from a template.
     *
     * This is the path the template gallery uses: a template is a starting point, so it creates its own
     * scene and leaves whatever the user already had untouched.
     */
    fun createFromTemplate(template: SceneTemplate, aspect: SceneAspect = SceneAspect.VERTICAL): SceneState {
        counter += 1
        val scene = SceneState(
            id = "scene_$counter",
            name = template.title,
            aspect = aspect
        )
        scenes.add(scene)
        activeSceneId = scene.id
        applyTemplate(scene.id, template)
        return activeSceneId.let { id -> scenes.first { it.id == id } }
    }

    fun duplicate(sceneId: String): SceneState? {
        val source = scenes.firstOrNull { it.id == sceneId } ?: return null
        counter += 1
        val copy = source.copy(id = "scene_$counter", name = "${source.name} copy")
        scenes.add(copy)
        activeSceneId = copy.id
        touch()
        return copy
    }

    fun delete(sceneId: String): Boolean {
        if (scenes.size <= 1) return false
        val index = scenes.indexOfFirst { it.id == sceneId }
        if (index == -1) return false
        scenes.removeAt(index)
        if (activeSceneId == sceneId) {
            activeSceneId = scenes[index.coerceAtMost(scenes.lastIndex)].id
        }
        touch()
        return true
    }

    fun rename(sceneId: String, name: String): Boolean {
        val clean = name.trim()
        if (clean.isEmpty()) return false
        val index = scenes.indexOfFirst { it.id == sceneId }
        if (index == -1) return false
        scenes[index] = scenes[index].copy(name = clean)
        renamingSceneId = null
        touch()
        return true
    }

    /**
     * Changing the canvas keeps the sources and re-fits them to their new shape.
     *
     * This is what OBS does when the base canvas changes: the coordinate space changes, the sources
     * stay, and anything that no longer fits has to be dealt with. Rather than silently clipping
     * them, each source is clamped back inside the frame with its proportions intact.
     */
    fun setAspect(sceneId: String, aspect: SceneAspect) {
        val index = scenes.indexOfFirst { it.id == sceneId }
        if (index == -1) return
        val scene = scenes[index]
        if (scene.aspect == aspect) return
        val hasResponsiveScreen = scene.sources.any { layer ->
            isResponsiveScreenLayout(scene, layer)
        }
        val background = if (
            aspect == SceneAspect.VERTICAL && hasResponsiveScreen && scene.background == SceneBackground()
        ) {
            scene.background.copy(mode = BackgroundMode.BLUR)
        } else {
            scene.background
        }
        scenes[index] = scene.copy(
            aspect = aspect,
            sources = scene.sources.map { layer ->
                if (isResponsiveScreenLayout(scene, layer)) {
                    val geometry = screenSourceGeometry(aspect)
                    layer.copy(
                        x = geometry.x,
                        y = geometry.y,
                        w = geometry.w,
                        h = geometry.h,
                        placement = LayerPlacement.RESPONSIVE_SCREEN
                    )
                } else {
                    layer.clamped()
                }
            },
            background = background
        )
        // Aspect changes affect persistence and the broadcast scene holder as well as Compose's list state.
        touch()
    }

    // ------------------------------------------------------------------ background

    /**
     * Edits the active scene's background.
     *
     * One entry point for every background change, taking a transform of the current value. Separate setters per
     * field would each have to remember to bump [revision] — and the one that forgot would leave a background change
     * unsaved, which is indistinguishable from a background that does not work after a restart. The transform also
     * means no caller has to hold a copy of the whole background to change its dim.
     */
    fun editBackground(sceneId: String, transform: (SceneBackground) -> SceneBackground) {
        val index = scenes.indexOfFirst { it.id == sceneId }
        if (index == -1) return
        val scene = scenes[index]
        val updated = transform(scene.background)
        if (updated == scene.background) return
        scenes[index] = scene.copy(background = updated)
        revision += 1
    }

    /** The background of the scene being edited, for a control that reads before it writes. */
    fun backgroundOf(sceneId: String): SceneBackground? =
        scenes.firstOrNull { it.id == sceneId }?.background

    /**
     * Moves a source.
     *
     * Position only — the size is untouched, so a drag can never change a picture's scale. The write is
     * rejected outright if any value is not finite: `Float.coerceIn` does not reject NaN, so a broken
     * gesture used to be able to store a rectangle that draws nothing and cannot be selected again.
     *
     * Off-canvas positions are allowed on purpose. A compositor lets a source hang off the frame and clips
     * it; clamping everything to `1 - w` made a deliberate framing, or a rotated source, impossible.
     */
    fun moveLayer(sceneId: String, layerId: String, x: Float, y: Float) {
        if (!x.isFinite() || !y.isFinite()) return
        // Moving it makes the box the user's: it is no longer the band the app placed, so it must not be re-shaped to
        // suit a picture any more. Clearing the record is what makes that permanent.
        updateLayer(sceneId, layerId) {
            if (it.locked) it else it.copy(x = x, y = y, placement = null)
        }
    }

    fun resizeLayer(sceneId: String, layerId: String, x: Float, y: Float, w: Float, h: Float) {
        val candidate = Quad(x, y, w, h)
        if (!SceneGeometry.isTrustworthy(candidate)) return
        updateLayer(sceneId, layerId) {
            if (it.locked) it
            else it.copy(x = candidate.x, y = candidate.y, w = candidate.w, h = candidate.h, placement = null)
        }
    }

    // ------------------------------------------------------------------ layer state

    /** Shows or hides a source. Hiding is not deleting: the layout survives, the pixels do not. */
    fun setVisible(sceneId: String, layerId: String, visible: Boolean) {
        updateLayer(sceneId, layerId) { it.copy(visible = visible) }
    }

    /**
     * Brings a source one step towards the front, or further.
     *
     * Z-order is the list's order — the last source is drawn last, on top — which is the same convention a
     * compositor uses and the reason this needs no separate index that could disagree with the render.
     */
    fun raiseLayer(sceneId: String, layerId: String) = reorder(sceneId, layerId, +1)

    /** Sends a source one step back. */
    fun lowerLayer(sceneId: String, layerId: String) = reorder(sceneId, layerId, -1)

    /** Brings a source to the front of the composition. */
    fun bringToFront(sceneId: String, layerId: String) = moveToEdge(sceneId, layerId, front = true)

    /**
     * Sends a source to the back of the composition — behind every other source, and in front of the background.
     *
     * The counterpart of [bringToFront], and it exists for the same reason: stepping a source past ten others one
     * tap at a time is not a control, it is a chore.
     */
    fun sendToBack(sceneId: String, layerId: String) = moveToEdge(sceneId, layerId, front = false)

    private fun moveToEdge(sceneId: String, layerId: String, front: Boolean) {
        val index = scenes.indexOfFirst { it.id == sceneId }
        if (index == -1) return
        val scene = scenes[index]
        val layer = scene.sources.firstOrNull { it.id == layerId } ?: return
        val atEdge = if (front) scene.sources.lastOrNull()?.id == layerId else scene.sources.firstOrNull()?.id == layerId
        if (atEdge) return
        val rest = scene.sources.filterNot { it.id == layerId }
        scenes[index] = scene.copy(sources = if (front) rest + layer else listOf(layer) + rest)
        touch()
    }

    private fun reorder(sceneId: String, layerId: String, delta: Int) {
        val index = scenes.indexOfFirst { it.id == sceneId }
        if (index == -1) return
        val scene = scenes[index]
        val from = scene.sources.indexOfFirst { it.id == layerId }
        if (from == -1) return
        val to = (from + delta).coerceIn(0, scene.sources.lastIndex)
        if (to == from) return
        val list = scene.sources.toMutableList()
        val moved = list.removeAt(from)
        list.add(to, moved)
        scenes[index] = scene.copy(sources = list)
        touch()
    }

    /**
     * Copies a source, with its transform, presentation and configuration.
     *
     * The copy is offset slightly so it does not hide the original: a duplicate placed exactly on top of its
     * source is a duplicate the user cannot see or grab, and looks like the command failed.
     */
    fun duplicateLayer(sceneId: String, layerId: String): SceneLayer? {
        val index = scenes.indexOfFirst { it.id == sceneId }
        if (index == -1) return null
        val scene = scenes[index]
        val layer = scene.sources.firstOrNull { it.id == layerId } ?: return null
        layerCounter += 1
        val copy = layer.copy(
            id = "layer_${layerCounter}_${layer.kind.name.lowercase()}",
            label = "${layer.label} copy",
            x = (layer.x + 0.04f).coerceAtMost(1f - layer.w.coerceAtLeast(0.1f)),
            y = (layer.y + 0.04f).coerceAtMost(1f - layer.h.coerceAtLeast(0.1f)),
            locked = false
        )
        val at = scene.sources.indexOfFirst { it.id == layerId }
        val list = scene.sources.toMutableList().apply { add(at + 1, copy) }
        scenes[index] = scene.copy(sources = list)
        touch()
        return copy
    }

    /**
     * Builds a scene from a template.
     *
     * Applying a template **replaces** the canvas inside the chosen scene rather than creating another
     * scene — a template is a layout for the scene you are working on, and the caller decides whether
     * that is a new scene or the current one. Existing sources are removed deliberately: merging a
     * template into an existing composition produces overlapping stacks that look broken, which is the
     * opposite of what a template is for.
     *
     * Labels come from the template, so the result reads like a hand-built scene, and the layer ids
     * stay unique against everything else in the library.
     */
    fun applyTemplate(sceneId: String, template: SceneTemplate): SceneState? {
        val index = scenes.indexOfFirst { it.id == sceneId }
        if (index == -1) return null
        val scene = scenes[index]
        val sources = template.slots(scene.aspect).map { slot ->
            layerCounter += 1
            SceneLayer(
                id = "layer_${layerCounter}_${slot.kind.name.lowercase()}",
                label = slot.label,
                kind = slot.kind,
                x = slot.x.coerceIn(0f, 1f),
                y = slot.y.coerceIn(0f, 1f),
                w = slot.w.coerceIn(MIN_SOURCE, 1f),
                h = slot.h.coerceIn(MIN_SOURCE, 1f),
                // A template's slots are bands drawn by the app, so they are recorded as such: without this a
                // template source would fall back to a geometry guess, and a full-frame slot would be treated as a
                // stage that a fit may not reshape.
                placement = if (slot.w >= 0.999f && slot.h >= 0.999f) LayerPlacement.STAGE
                else LayerPlacement.IN_BAND
            ).clampedSize()
        }
        val updated = scene.copy(sources = sources)
        scenes[index] = updated
        touch()
        return updated
    }

    /** Renames one source. Blank is rejected rather than stored, so a label can never vanish. */
    fun renameLayer(sceneId: String, layerId: String, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        updateLayer(sceneId, layerId) { it.copy(label = clean) }
    }

    fun toggleLoop(sceneId: String, layerId: String) {
        updateLayer(sceneId, layerId) { it.copy(loop = !it.loop) }
    }

    fun setCameraFacing(sceneId: String, layerId: String, facing: CameraFacing) {
        updateLayer(sceneId, layerId) { layer ->
            if (layer.kind == SceneSourceKind.CAMERA) {
                layer.copy(cameraFacing = facing, mediaAspect = null)
            } else layer
        }
    }

    fun setCameraZoom(sceneId: String, layerId: String, zoom: Float) {
        updateLayer(sceneId, layerId) { layer ->
            if (layer.kind == SceneSourceKind.CAMERA) {
                layer.copy(cameraZoom = CameraZoomMath.sanitize(zoom, CameraZoomMath.MAX_SOFTWARE_ZOOM))
            } else layer
        }
    }

    /** Rotates a source. Snapped to whole degrees so the stored value stays readable. */
    fun rotateLayer(sceneId: String, layerId: String, degrees: Float) {
        updateLayer(sceneId, layerId) { if (it.locked) it else it.copy(rotation = degrees.mod(360f)) }
    }

    /** Locks or unlocks a source. Locking is never a geometry change, so it is always allowed. */
    fun setLocked(sceneId: String, layerId: String, locked: Boolean) {
        updateLayer(sceneId, layerId) { it.copy(locked = locked) }
    }

    /**
     * Covers the frame with the picture — the "full bleed" every broadcaster reaches for.
     *
     * "Fill frame" used to set the box to 0..1 and leave the presentation alone, so a `FIT` layer became a
     * letterboxed picture inside a full-frame plate — a control whose label promised a fill the engine never
     * performed. Covering means the presentation changes too, which is what makes the outline and the
     * picture agree afterwards.
     */
    fun fillFrame(sceneId: String, layerId: String) {
        val layer = scenes.firstOrNull { it.id == sceneId }?.sources?.firstOrNull { it.id == layerId } ?: return
        if (layer.locked) return
        // The box is the frame, and `FILL` inside it crops whatever of the picture overflowed. Shaping the box from
        // the **cropped** shape is what the screenshot defect was: a display framed down to its landscape game band
        // was given a window shaped by the display's own portrait aspect, so the box and the picture disagreed.
        val cover = SceneGeometry.coverFrame(scenes.first { it.id == sceneId }.aspect)
        updateLayer(sceneId, layerId) {
            it.copy(
                fit = LayerFit.FILL,
                x = cover.x,
                y = cover.y,
                w = cover.w,
                h = cover.h,
                placement = LayerPlacement.STAGE
            )
        }
    }

    /**
     * Restores a source to its own shape, spanning the frame's width.
     *
     * "Native size" used to mean "86% of the frame, letterboxed", which is neither native nor useful.
     * A picture's native presentation is its own aspect ratio, shown as large as the frame allows —
     * so the width is the frame's and the height follows the shape.
     */
    fun fitNative(sceneId: String, layerId: String, canvas: SceneAspect) {
        val scene = scenes.firstOrNull { it.id == sceneId } ?: return
        val layer = scene.sources.firstOrNull { it.id == layerId } ?: return
        if (layer.locked) return
        // Bounded on both axes. The old version set the width to the frame and clamped only the height, so
        // any source taller than the canvas became the whole frame — which is what "native size" must
        // never do, since its whole job is to show the picture at its own shape.
        val box = SceneGeometry.fitInside(layer.croppedAspect, canvas)
        updateLayer(sceneId, layerId) {
            it.copy(x = box.x, y = box.y, w = box.w, h = box.h, fit = LayerFit.FIT, placement = null)
        }
    }

    /**
     * Puts a source into one of the three equal thirds — **edge to edge**.
     *
     * The thirds are the layout, and a band is a full-width strip of the frame. Sizing a source to a
     * percentage *of the frame* and calling that "top" is what left the gap on both sides: the strip
     * was 88% of the frame, centred, so nothing ever reached the edge. A band placement is now:
     *
     *  - the source **spans the whole width**, so a wide picture is genuinely edge to edge and the
     *    only thing left to do is choose a third;
     *  - the height follows the source's own shape, clamped to the band so it cannot spill into the
     *    neighbouring third (a tall photo is scaled to the band's height and centred, keeping its
     *    proportions instead of being squashed);
     *  - the whole band is used when the source can fill it, which for a 16:9 source in a portrait
     *    frame means the band's height, and for a square source means the band's height too.
     */
    fun fitToThird(sceneId: String, layerId: String, zone: SceneZone) {
        val scene = scenes.firstOrNull { it.id == sceneId } ?: return
        val layer = scene.sources.firstOrNull { it.id == layerId } ?: return
        if (layer.locked) return
        // `croppedAspect`, and this is the defect the screenshots show: a source framed to a landscape band was
        // still given a band shaped by the *display's* 0.46 aspect, so it came out 27 % wide in portrait and 9 %
        // wide in landscape — a sliver of a band. The window must be shaped by what the picture now is.
        val geometry = SceneGeometry.band(layer.croppedAspect, scene.aspect, zone, layer.fit)
        updateLayer(sceneId, layerId) {
            it.copy(
                x = geometry.x,
                y = geometry.y,
                w = geometry.w,
                h = geometry.h,
                placement = LayerPlacement.IN_BAND
            )
        }
    }

    /**
     * Makes a source span the frame's width, keeping its own shape.
     *
     * This is what "full width" means without lying about the picture: the width is the frame's, and
     * the height is whatever that width makes of the source's own aspect. A 16:9 screen share on a
     * 9:16 frame cannot cover the frame's height as well without being cropped or stretched, so it
     * does not pretend to — it spans the width and stays centred.
     */
    fun fillWidth(sceneId: String, layerId: String) {
        val scene = scenes.firstOrNull { it.id == sceneId } ?: return
        val layer = scene.sources.firstOrNull { it.id == layerId } ?: return
        if (layer.locked) return
        // Width is the frame's; height follows the content's own shape; the vertical position is kept as
        // close to where the user had it as the new height allows. Nothing about the presentation changes:
        // a full-width window showing the whole picture is exactly what Fit means.
        val q = SceneGeometry.fullWidth(
            aspect = layer.croppedAspect,
            canvas = scene.aspect,
            anchorY = layer.centreY - SceneGeometry.heightForWidth(
                1f, layer.croppedAspect, scene.aspect.width.toFloat() / scene.aspect.height.toFloat()
            ) / 2f
        )
        updateLayer(sceneId, layerId) {
            it.copy(x = 0f, w = 1f, h = q.h, y = q.y, placement = null)
        }
    }

    fun centre(sceneId: String, layerId: String) {
        updateLayer(sceneId, layerId) {
            if (it.locked) it else it.copy(x = (1f - it.w) / 2f, y = (1f - it.h) / 2f)
        }
    }

    fun removeLayer(sceneId: String, layerId: String) {
        val index = scenes.indexOfFirst { it.id == sceneId }
        if (index == -1) return
        val scene = scenes[index]
        scenes[index] = scene.copy(sources = scene.sources.filterNot { it.id == layerId })
    }

    fun clear(sceneId: String) {
        val index = scenes.indexOfFirst { it.id == sceneId }
        if (index != -1) {
            scenes[index] = scenes[index].copy(sources = emptyList())
            touch()
        }
    }

    /**
     * Adds a source, already in the place it belongs.
     *
     * This is the rule that makes the scene usable without arranging anything by hand, and it is the
     * direct expression of how a phone stream is composed:
     *
     *  - **Screen share / camera were meant to fill the frame.** They go full-bleed, because a
     *    screen capture that is not edge to edge is a wasted frame. Full-bleed is still just a
     *    position — it can be dragged and resized immediately, and nothing about it is locked.
     *  - **Anything added *after* the stage is a layer** — an image, a video loop, a widget — and it
     *    is placed automatically in one of the three equal horizontal bands of the portrait frame:
     *    it goes to the empty band (top first, then bottom), and if it happens to land over the
     *    stage it snaps to whichever band clears it. So "add an image" never drops a picture on top of
     *    the gameplay: it lands in the space that is free.
     *  - **Every source is then independent.** Once added, it moves, resizes, rotates and layers on
     *    its own; nothing here couples one source to another.
     */
    /**
     * Adds a source, either automatically placed or into a named third.
     *
     * [zone] is the user's explicit answer to "top or bottom". Null means automatic: a stage source
     * fills the frame, anything else takes the first free third. The zone is applied through the same
     * fitting code the inspector uses, so an explicit top and an automatic top land identically.
     */
    fun addLayer(
        sceneId: String,
        kind: SceneSourceKind,
        label: String = kind.label,
        mediaUri: String? = null,
        zone: SceneZone? = null
    ): SceneLayer? {
        val index = scenes.indexOfFirst { it.id == sceneId }
        if (index == -1) return null
        val scene = scenes[index]
        layerCounter += 1

        // A default label is numbered per kind. Two sources calling themselves "Image" are
        // indistinguishable in the list, on the canvas and in the header, and the only way to tell
        // them apart was to select each one.
        val resolvedLabel = if (label == kind.label) {
            val existing = scene.sources.count { it.kind == kind }
            if (existing == 0) kind.label else "${kind.label} ${existing + 1}"
        } else {
            label
        }

        // The first screen share without an explicit placement is responsive: wide scenes get one full-frame layer;
        // portrait scenes get a centred, full-width landscape band. When portrait placement was explicitly chosen,
        // that third is honoured instead. In either case capture dimensions never rewrite the source box.
        val primaryScreen = scene.sources.isEmpty() && kind == SceneSourceKind.SCREEN
        val responsiveScreen = zone == null && primaryScreen
        val asStage = zone == null &&
            scene.sources.isEmpty() &&
            (kind == SceneSourceKind.IMAGE || kind == SceneSourceKind.VIDEO)
        val placement = when {
            responsiveScreen -> LayerPlacement.RESPONSIVE_SCREEN
            asStage -> LayerPlacement.STAGE
            else -> LayerPlacement.IN_BAND
        }
        val geometry = when {
            responsiveScreen -> screenSourceGeometry(scene.aspect)
            asStage -> SceneGeometry.coverFrame(scene.aspect)
            zone != null -> bandGeometry(kind.aspect, scene.aspect, zone, LayerFit.defaultFor(kind))
            else -> placementFor(scene, kind)
        }
        val layer = SceneLayer(
            id = "layer_${layerCounter}_${kind.name.lowercase()}",
            label = resolvedLabel,
            kind = kind,
            x = geometry.x,
            y = geometry.y,
            w = geometry.w,
            h = geometry.h,
            mediaUri = mediaUri,
            placement = placement,
            // A real screen-share source must fill its assigned frame/band, not be FIT into it with bars. Other
            // source kinds keep the non-cropping FIT default unless they are the known-picture stage.
            fit = if (kind == SceneSourceKind.SCREEN) LayerFit.STRETCH
                else if (asStage) LayerFit.FILL else LayerFit.defaultFor(kind),
            timerStartedAtEpochMs = if (kind == SceneSourceKind.TIMER) System.currentTimeMillis() else 0L
        )
        val background = if (
            primaryScreen &&
            scene.aspect == SceneAspect.VERTICAL &&
            scene.background == SceneBackground()
        ) {
            // In portrait, softly extend the primary screen capture behind its selected third so unused canvas
            // regions are not black bars. A user's deliberately chosen background stays.
            scene.background.copy(mode = BackgroundMode.BLUR)
        } else {
            scene.background
        }
        scenes[index] = scene.copy(sources = scene.sources + layer, background = background)
        return layer
    }

    /**
     * Replaces the media behind a source, and records the picked file's own shape.
     *
     * The box itself is **not** rewritten here — a source the user has placed keeps its rectangle — but a box that
     * is still the placeholder the add flow created adopts the file's shape, through the same one-time correction
     * every other picture path uses ([adoptPictureShape]). Without that, importing a portrait photo into a band
     * produced the same defect as a share: a wide window with a small picture letterboxed inside it.
     */
    fun setMedia(sceneId: String, layerId: String, uri: String, mediaAspect: Float) {
        val layer = scenes.firstOrNull { it.id == sceneId }
            ?.sources?.firstOrNull { it.id == layerId } ?: return
        val ratio = if (mediaAspect > 0f) mediaAspect else layer.kind.aspect

        updateLayer(sceneId, layerId) {
            it.copy(
                mediaUri = uri,
                mediaAspect = ratio,
                // A picked video is a loop by default: a video source that plays once on a live scene
                // ends as a freeze frame. The toggle is still there to make it one-shot.
                loop = if (it.kind == SceneSourceKind.VIDEO) true else it.loop
            )
        }
        adoptPictureShape(sceneId, layerId, ratio)
    }

    /**
     * Records the shape of what a source displays. **It does not touch the box.**
     *
     * This is the correction of a real defect. The previous version re-derived the box's height from the
     * picture's aspect — with the aspect inverted, so a 1080×2400 display on a 9:16 canvas computed a
     * height of 3.95 and clamped to 1, i.e. **the entire frame**. A source the user had just placed in the
     * middle third swallowed the canvas the moment frames started arriving.
     *
     * The professional split is the one every compositor makes: the *box* is the composition, the
     * *picture inside it* is a presentation choice ([LayerFit]). Geometry the user chose is never rewritten
     * because a picture turned up — if the shape does not match, that is what fit/fill/stretch and the
     * user's own resize handles are for. The aspect is still stored, because the inspector needs it to
     * label the source honestly ("1080×2400") and because a resize can be shape-preserving on request.
     */
    fun setMediaAspect(sceneId: String, layerId: String, aspect: Float) {
        if (aspect <= 0f) return
        updateLayer(sceneId, layerId) { it.copy(mediaAspect = aspect) }
        // Recording the shape is also the moment the shape becomes usable for geometry, so a source still sitting on
        // its placeholder band adopts it here. Doing it at this single point means **every** caller that reports a
        // picture's shape gets the correction, instead of only the call sites that remember to ask for it — which is
        // how a fix reaches one path and silently misses another.
        adoptPictureShape(sceneId, layerId, aspect)
    }

    /**
     * Gives a source the **picture's own shape** the first time that picture's shape is known.
     *
     * ## The defect this fixes
     *
     * A box is created from the *kind's nominal* shape, because nothing has produced a frame yet: a screen source is
     * 16:9 on paper, so its box is a full-width window about 32 % of the frame's height — whichever way it was
     * placed, a band or the stage. A phone display is not 16:9; it is closer to 0.45. `FIT` never distorts, so a
     * narrow portrait picture is letterboxed inside that wide window, and the reported screenshot is exactly that:
     * a small picture floating in the middle of a large empty frame, with the source's own box drawn around the
     * emptiness.
     *
     * So when the real shape arrives — the capture's size from the share service, or a picked file's size — the box
     * adopts it: a **band** is shaped to the picture and stays inside the third the user chose; a **stage** is
     * shaped to the picture and stays centred in the frame. Either way `FIT` then has nothing left to letterbox.
     *
     * ## Why this is not the old auto-reshape bug
     *
     * An earlier build re-derived the box **every time a frame arrived**, so a composition was rewritten under the
     * user's hands and a source could swell to the whole frame. This is the narrow, one-time correction:
     *
     *  - it runs **only while the box is still the placeholder the add flow created** for that kind and placement —
     *    a box the user has moved or resized no longer matches, and is never touched;
     *  - a locked source is never touched;
     *  - it runs **once**: the box it produces is not a placeholder, so a later shape change (the display rotating)
     *    updates the recorded shape but leaves the user's box alone;
     *  - `FILL` and `STRETCH` are left out entirely — "cover" and "stretch" are choices about fitting a picture
     *    into a window, so changing the window under them would defeat the choice.
     */
    fun adoptPictureShape(sceneId: String, layerId: String, aspect: Float) {
        if (aspect <= 0f || !aspect.isFinite()) return
        val scene = scenes.firstOrNull { it.id == sceneId } ?: return
        val layer = scene.sources.firstOrNull { it.id == layerId } ?: return
        if (layer.locked || layer.fit != LayerFit.FIT) return

        val stage = layer.isStageIntent(scene)
        val zone = if (stage) null else layer.zoneOf()
        // The placeholder is exactly what `addLayer` produced for this kind **with the layer's own fit**: a screen's
        // default is FIT, whose 16:9 box is only 0.316 tall, not the full third that FILL and STRETCH use.
        val placeholder = if (stage) {
            stageGeometry(layer.kind.aspect, scene.aspect)
        } else {
            bandGeometry(layer.kind.aspect, scene.aspect, zone!!, layer.fit)
        }
        if (!layer.sameBoxAs(placeholder)) return

        val shaped = if (stage) {
            stageGeometry(aspect, scene.aspect)
        } else {
            bandGeometry(aspect, scene.aspect, zone!!, layer.fit)
        }
        if (layer.sameBoxAs(shaped)) return
        updateLayer(sceneId, layerId) {
            it.copy(x = shaped.x, y = shaped.y, w = shaped.w, h = shaped.h)
        }
    }

    /**
     * Shapes a **stage** source to the picture it is going to show, and leaves every other source alone.
     *
     * A stage source is the one that spans the frame; on it the picture is the subject, so an edge-to-edge
     * plate holding a portrait display is a small picture in a large empty window. Here — and only here —
     * the box follows the picture, through [stageGeometry], which is bounded in **both** axes so a tall
     * display becomes a tall box with room at the sides rather than a clamp to full frame.
     *
     * A source the user placed in a band is never touched: they chose the window, so the window stays.
     */
    fun fitStageToAspect(sceneId: String, layerId: String, aspect: Float) {
        val scene = scenes.firstOrNull { it.id == sceneId } ?: return
        val layer = scene.sources.firstOrNull { it.id == layerId } ?: return
        // Not a stage source: the user placed it somewhere specific, so the box is theirs.
        if (layer.locked || !layer.isStageIntent(scene)) return
        val geometry = stageGeometry(aspect, scene.aspect)
        updateLayer(sceneId, layerId) {
            it.copy(x = geometry.x, y = geometry.y, w = geometry.w, h = geometry.h)
        }
    }

    /**
     * Sets how the picture is presented inside an existing box.
     *
     * [LayerFit.FIT] and [LayerFit.STRETCH] show the whole picture, so on a **stage** source (one that
     * spans the frame) the box is first brought to the picture's shape — otherwise "fit" of a portrait
     * display inside a full-frame box is a small picture in a large empty plate, which is technically
     * correct and visually useless. A source the user has placed elsewhere keeps its box untouched: there,
     * fitting means fitting *inside what they drew*.
     */
    fun setFit(sceneId: String, layerId: String, fit: LayerFit) {
        val scene = scenes.firstOrNull { it.id == sceneId } ?: return
        val layer = scene.sources.firstOrNull { it.id == layerId } ?: return
        if (layer.locked) return

        // Fit and Stretch show the **whole** picture. On a stage source — one spanning the frame — that is
        // only useful if the box also has the picture's shape, so a stage source is given its picture's
        // geometry here, by the user's own tap: an explicit action, which is the difference between this
        // and the old behaviour that reshaped a source the moment frames arrived.
        //
        // Order matters. The box is written first, then the fit: the canvas reads both from one model, and
        // a frame cannot land between them. A source the user placed in a band is never re-shaped — there,
        // fitting means fitting inside the window they drew.
        // The box follows the presentation, because a presentation is only meaningful if the window it
        // applies to suits it. A stage source takes the picture's largest fitting box; a source in a band
        // takes that band sized to the picture — still inside the band, never spilling into its neighbours.
        // A source the user placed free-hand is left alone: there, fitting means fitting inside what they
        // drew, and moving it would be the app overruling a deliberate layout.
        // Stretch changes sampling, not the user's canvas box. Reshaping a stage to the
        // capture aspect first would make Stretch indistinguishable from Fit.
        if (fit == LayerFit.STRETCH && layer.kind == SceneSourceKind.SCREEN) {
            updateLayer(sceneId, layerId) { it.copy(fit = fit) }
            return
        }
        // A FIT image can be narrower than the band. Its explicit placement survives
        // picture-shape adoption; manual move/resize clears it to null.
        val placedInBand = layer.isStageIntent(scene).not() &&
            (layer.placement == LayerPlacement.IN_BAND || isBandPlaced(layer))
        when {
            layer.isStageIntent(scene) -> {
                val geometry = if (fit == LayerFit.STRETCH) SceneGeometry.coverFrame(scene.aspect)
                    else stageGeometry(layer.croppedAspect, scene.aspect)
                updateLayer(sceneId, layerId) {
                    it.copy(x = geometry.x, y = geometry.y, w = geometry.w, h = geometry.h, fit = fit)
                }
            }
            placedInBand -> {
                val geometry = bandGeometry(layer.croppedAspect, scene.aspect, layer.zoneOf(), fit)
                updateLayer(sceneId, layerId) {
                    it.copy(x = geometry.x, y = geometry.y, w = geometry.w, h = geometry.h, fit = fit)
                }
            }
            else -> updateLayer(sceneId, layerId) { it.copy(fit = fit) }
        }
    }

    /**
     * The band a new layer should occupy: the top band if nothing is there, otherwise the bottom band,
     * otherwise the centre. Bands are thirds of the portrait frame — the same thirds the canvas draws
     * as guides — so "top" and "bottom" mean the same thing to the user and to the model.
     */
    /** Explicit shared-input action for existing scenes; never reset crops or move a layer. */
    fun stretchScreenLayers() {
        scenes.indices.forEach { index ->
            val scene = scenes[index]
            val sources = scene.sources.map { layer ->
                if (layer.kind == SceneSourceKind.SCREEN && !layer.locked) layer.copy(fit = LayerFit.STRETCH) else layer
            }
            if (sources != scene.sources) { scenes[index] = scene.copy(sources = sources); touch() }
        }
    }

    fun freeBand(scene: SceneState): SceneZone {
        val bands = listOf(SceneZone.TOP, SceneZone.BOTTOM)
        return bands.firstOrNull { band ->
            scene.sources.none { it.zoneOf() == band }
        } ?: SceneZone.BOTTOM
    }

    /** Every media file any scene currently refers to. Used to prune copied files on launch. */
    fun allMediaUris(): List<String> =
        scenes.flatMap { scene -> scene.sources.mapNotNull { it.mediaUri } }

    /**
     * Where a non-primary source goes when no placement was specified. The primary screen source has its own responsive
     * rule in [screenSourceGeometry]: full-frame for wide output and a centred full-width band for portrait output.
     * File-backed first sources with a known shape take the full frame; additional layers use free thirds.
     */
    private fun placementFor(scene: SceneState, kind: SceneSourceKind): Quad {
        // Only a picture whose shape is known at add time takes the frame here. The primary screen share is handled
        // separately by `screenSourceGeometry`; other captures and additional overlay layers use a free third.
        val shapeKnown = kind == SceneSourceKind.IMAGE || kind == SceneSourceKind.VIDEO
        if (scene.sources.isEmpty() && shapeKnown) {
            return SceneGeometry.coverFrame(scene.aspect)
        }

        // Everything else is a layer on the thirds grid, edge to edge.
        val band = if (scene.sources.isEmpty()) SceneZone.TOP else freeBand(scene)
        return bandGeometry(kind.aspect, scene.aspect, band, LayerFit.defaultFor(kind))
    }

    /** Sets how a scene arrives on air. */
    fun setTransition(sceneId: String, transition: SceneTransition) {
        val index = scenes.indexOfFirst { it.id == sceneId }
        if (index == -1) return
        scenes[index] = scenes[index].copy(transition = transition)
        touch()
    }

    /**
     * A share's display shape has arrived. Record the real capture aspect without turning its source box into the
     * capture's aspect ratio. The source is a scene layer: wide output uses the full frame, portrait output uses the
     * centred, full-width 16:9 band. `FILL` makes the captured picture cover that box instead of leaving bars.
     *
     * Moving/resizing a source clears its placement marker, so user-edited geometry is never rewritten here. A narrow
     * migration recognizes the previous automatic full-frame/FIT default and converts it to the responsive layout;
     * an explicitly chosen stage with FILL remains untouched.
     */
    fun adoptDisplayShape(sceneId: String, layerId: String, aspect: Float) {
        if (aspect <= 0f || !aspect.isFinite()) return
        val scene = scenes.firstOrNull { it.id == sceneId } ?: return
        val layer = scene.sources.firstOrNull { it.id == layerId } ?: return
        if (layer.locked) return

        val legacyAutomaticStage = layer.kind == SceneSourceKind.SCREEN &&
            (layer.placement == LayerPlacement.STAGE || layer.placement == null) &&
            layer.isFullFrame && layer.fit == LayerFit.FIT

        updateLayer(sceneId, layerId) { current ->
            if (current.placement == LayerPlacement.RESPONSIVE_SCREEN || legacyAutomaticStage) {
                val geometry = screenSourceGeometry(scene.aspect)
                current.copy(
                    x = geometry.x,
                    y = geometry.y,
                    w = geometry.w,
                    h = geometry.h,
                    placement = LayerPlacement.RESPONSIVE_SCREEN,
                    fit = if (legacyAutomaticStage) LayerFit.STRETCH else current.fit,
                    mediaAspect = aspect
                )
            } else {
                current.copy(mediaAspect = aspect)
            }
        }
    }

    /**
     * Frames a source: which part of its own picture is shown.
     *
     * This is the crop operation, and it deliberately does **not** touch the layer's box. Cropping is a statement
     * about the picture, not about the composition: the user framed the picture they have, in the box they already
     * placed. What changes is the shape the picture presents, so a `FIT` inside the same box immediately shows the
     * cropped region larger — which is the entire point of cropping a screen share down to its game.
     *
     * The one thing that *is* written is the layer's recorded shape when the picture's meaning changes kind: a
     * portrait display cropped to a landscape band is a landscape source, and the inspector must say so rather than
     * continue reporting the display's resolution.
     */
    fun setFraming(sceneId: String, layerId: String, framing: SourceFraming) {
        updateLayer(sceneId, layerId) {
            if (it.locked) it else it.copy(framing = SourceFraming(framing.crop.sanitized()))
        }
    }

    /**
     * Frames a source to the **canvas's shape**, in one tap.
     *
     * The case this exists for is on the screenshots: a portrait phone capture containing a landscape game. Matching
     * the canvas finds the band whose presentation has the frame's shape, so the game fills the frame instead of
     * sitting in a thin strip of it. The user can then move the window, zoom it, or reset — this is a starting point,
     * not a decision made for them.
     */
    fun matchFramingToCanvas(sceneId: String, layerId: String) {
        val scene = scenes.firstOrNull { it.id == sceneId } ?: return
        val layer = scene.sources.firstOrNull { it.id == layerId } ?: return
        if (layer.locked) return
        val canvasAspect = scene.aspect.width.toFloat() / scene.aspect.height
        val framing = layer.framing.toAspect(canvasAspect, layer.effectiveAspect)
        // The framing *and* the box, in one edit: a window shaped like the frame inside a box of some other shape is
        // still letterboxed, so the tap would look like it did nothing. `FILL` is the fit that agrees with a matched
        // window — the picture fills the frame and is cropped by it, rather than shrunk to fit inside it again.
        // Not `setFit`, deliberately: that command sizes a stage source to the *picture's* shape, which is the
        // opposite of what "match the canvas" asks for.
        val frame = SceneGeometry.coverFrame(scene.aspect)
        updateLayer(sceneId, layerId) {
            if (it.locked) {
                it
            } else {
                it.copy(
                    framing = framing,
                    fit = LayerFit.FILL,
                    x = frame.x,
                    y = frame.y,
                    w = frame.w,
                    h = frame.h,
                    placement = LayerPlacement.STAGE
                )
            }
        }
    }

    /** Resets a source to its whole picture, and to the fit that shows it whole. */
    fun resetFraming(sceneId: String, layerId: String) {
        updateLayer(sceneId, layerId) {
            if (it.locked) it else it.copy(framing = SourceFraming.WHOLE)
        }
    }

    /**
     * Moves a source and keeps its centre — the "Centre" command.
     *
     * A one-line idea that used to be three lines of setter calls in the shell, which is where a command starts
     * drifting away from the model it edits.
     */
    fun centreLayer(sceneId: String, layerId: String) {
        updateLayer(sceneId, layerId) {
            if (it.locked) it
            else it.copy(x = ((1f - it.w) / 2f).coerceAtLeast(0f), y = ((1f - it.h) / 2f).coerceAtLeast(0f))
        }
    }

    /**
     * Sets an exact size, centred where the source already is.
     *
     * The numeric fields in the inspector and the grips on the canvas must produce the same kind of value; this is
     * the numeric path, and it keeps the centre so typing a width does not make the source jump across the frame.
     * A proportional change passes both [w] and [h]; an independent one passes only the axis that was edited and
     * `null` for the other, which is what "unlocked" means in the inspector.
     */
    fun setLayerSize(sceneId: String, layerId: String, w: Float?, h: Float?) {
        val scene = scenes.firstOrNull { it.id == sceneId } ?: return
        val layer = scene.sources.firstOrNull { it.id == layerId } ?: return
        if (layer.locked) return
        if (w != null && !w.isFinite()) return
        if (h != null && !h.isFinite()) return
        val newW = (w ?: layer.w).coerceIn(SceneGeometry.MIN_SIZE, 1f)
        val newH = (h ?: layer.h).coerceIn(SceneGeometry.MIN_SIZE, 1f)
        updateLayer(sceneId, layerId) {
            val cx = it.x + it.w / 2f
            val cy = it.y + it.h / 2f
            it.copy(
                x = (cx - newW / 2f).coerceIn(0f, (1f - newW).coerceAtLeast(0f)),
                y = (cy - newH / 2f).coerceIn(0f, (1f - newH).coerceAtLeast(0f)),
                w = newW,
                h = newH,
                // A typed size is the user's decision about the box, exactly like a drag.
                placement = null
            )
        }
    }

    /** Sets an exact position, in frame fractions, keeping the size. */
    fun setLayerPosition(sceneId: String, layerId: String, x: Float, y: Float) {
        if (!x.isFinite() || !y.isFinite()) return
        val scene = scenes.firstOrNull { it.id == sceneId } ?: return
        val layer = scene.sources.firstOrNull { it.id == layerId } ?: return
        updateLayer(sceneId, layerId) {
            if (it.locked) it
            else it.copy(
                x = x.coerceIn(0f, (1f - layer.w).coerceAtLeast(0f)),
                y = y.coerceIn(0f, (1f - layer.h).coerceAtLeast(0f)),
                placement = null
            )
        }
    }

    private fun updateLayer(sceneId: String, layerId: String, transform: (SceneLayer) -> SceneLayer) {
        val index = scenes.indexOfFirst { it.id == sceneId }
        if (index == -1) return
        val scene = scenes[index]
        scenes[index] = scene.copy(
            sources = scene.sources.map { if (it.id == layerId) transform(it) else it }
        )
        touch()
    }
}


/**
 * The strip a band covers, for a source of [aspect].
 *
 * Full width, and a height derived from that width and the source's own shape, clamped to the band.
 * One function means the automatic placement, the "top / middle / bottom" buttons and the band chips
 * on every source card can never disagree about what a third is.
 */
internal fun bandGeometry(aspect: Float, canvas: SceneAspect, zone: SceneZone): Quad =
    SceneGeometry.band(aspect, canvas, zone, LayerFit.FILL)

/**
 * A band as a **bounding box**, sized to how the picture will be presented in it.
 *
 * This is the OBS "scale to outer/inner bounds" idea, applied to the one case where it is unmistakably
 * right. The middle third of a portrait frame is a **landscape** window — 1.69:1 — so a portrait display
 * (0.45:1) presented `FIT` inside it is a small letterboxed sliver in a large grey plate. That is exactly
 * what "it should read the shared source window only" was describing: the box was right and the picture
 * inside it shrank away from it.
 *
 * So the box follows the presentation:
 *
 *  - [LayerFit.FIT] — the band is the **picture's shape**, as large as the band allows and centred in it.
 *    The whole display is visible and it fills its window; no bars, no sliver, nothing cropped.
 *  - [LayerFit.FILL] / [LayerFit.STRETCH] — the band stays the full-width third, because that is what
 *    "cover the third" means, and the overflow (fill) or the distortion (stretch) is the user's choice.
 *
 * The box never leaves its band, in any case: `y` is clamped inside the third and the height can never
 * exceed it, so a picture shaped window inside a band never eats the composition around it.
 */
internal fun bandGeometry(aspect: Float, canvas: SceneAspect, zone: SceneZone, fit: LayerFit): Quad =
    SceneGeometry.band(aspect, canvas, zone, fit)

/**
 * The largest box of this shape that fits **inside** the frame, centred.
 *
 * This is the shape-preserving placement, and it is bounded in both directions. The previous version set
 * the width to 1 and derived the height, then clamped the height to 1 — so any source *taller* than the
 * frame silently became a full-frame box, which is what a 1080×2400 display did on a 9:16 canvas. A
 * portrait display belongs on the canvas as a portrait box with room at the sides, not as a full-frame
 * plate that swallows the composition.
 */
internal fun stageGeometry(aspect: Float, canvas: SceneAspect): Quad = SceneGeometry.fitInside(aspect, canvas)

/**
 * Thirds band geometry, as fractions of the portrait frame.
 *
 * The canvas draws three equal bands as its guide, and these are the same three: a layer placed in
 * the top band sits inside the top third, one in the bottom band inside the bottom third. Keeping one
 * definition means the guide can never disagree with the placement.
 */
internal const val TOP_BAND_Y = 0f
internal const val BOTTOM_BAND_Y = 2f / 3f
internal const val TOP_BAND_H = 1f / 3f
internal const val BOTTOM_BAND_H = 1f / 3f

/** The shape a source actually shows: the picked media's own, or the kind's default. */
val SceneLayer.effectiveAspect: Float
    get() = mediaAspect ?: kind.aspect

/**
 * The shape the picture **presents** once its crop is applied — what a fit is computed against.
 *
 * Not the same as [effectiveAspect]: a portrait display cropped to a landscape band is a landscape picture, and
 * fitting it as a portrait one is the defect the crop exists to fix. Both renderers use this, so a cropped source
 * cannot be shaped one way in the editor and another on the stream.
 */
val SceneLayer.croppedAspect: Float
    get() = contentAspectOf(this)

/**
 * Whether this source has a picture in it to present — a live share, an imported file.
 *
 * Used by the inspector to decide whether to offer a fit at all: a text box has no picture, and offering
 * "Fit / Fill / Stretch" over one would be a control with no effect, which is worse than no control.
 */
/**
 * Whether this source occupies the whole frame — what the editor's "stage" languages call a full-bleed
 * source. Distinct from [SceneLayer.isFullFrame], which requires an exact 0..1 rect: a stage source that
 * was shaped to a portrait picture is still the stage, it simply has room at the sides.
 */
/**
 * How the app placed a source when it added it.
 *
 * See [SceneLayer.placement] for why this is stored instead of read off the rectangle.
 */
enum class LayerPlacement { IN_BAND, STAGE, RESPONSIVE_SCREEN }

/**
 * True for a screen source whose box follows the canvas orientation automatically.
 *
 * Older portrait scenes created by the picker stored their default centre band as IN_BAND. Recognize that exact,
 * untouched primary-screen geometry as the responsive preset too, so a device rotation can reflow existing scenes.
 * Any move or resize clears placement and therefore opts out; top/bottom bands and secondary sources stay user-owned.
 */
internal fun isResponsiveScreenLayout(scene: SceneState, layer: SceneLayer): Boolean {
    if (layer.kind != SceneSourceKind.SCREEN) return false
    if (layer.placement == LayerPlacement.RESPONSIVE_SCREEN) return true
    if (scene.aspect != SceneAspect.VERTICAL || layer.placement != LayerPlacement.IN_BAND) return false
    if (scene.sources.firstOrNull()?.id != layer.id || scene.sources.count { it.kind == SceneSourceKind.SCREEN } != 1) {
        return false
    }
    val expected = Quad(0f, 1f / 3f, 1f, 1f / 3f)
    return abs(layer.x - expected.x) < 0.002f &&
        abs(layer.y - expected.y) < 0.002f &&
        abs(layer.w - expected.w) < 0.002f &&
        abs(layer.h - expected.h) < 0.002f
}

/**
 * Default geometry for the primary live screen source. Landscape output is a full-frame source; portrait output
 * keeps the landscape capture as one edge-to-edge, one-third-height strip in the centre. The same function is used
 * when the user toggles the scene aspect or follows device orientation, so the fit stays intentional across formats.
 */
internal fun screenSourceGeometry(aspect: SceneAspect): Quad =
    if (aspect == SceneAspect.HORIZONTAL) {
        SceneGeometry.coverFrame(aspect)
    } else {
        SceneGeometry.band(
            aspect = SceneSourceKind.SCREEN.aspect,
            canvas = aspect,
            zone = SceneZone.CENTRE,
            fit = LayerFit.FILL
        )
    }

/**
 * Whether this source is a **stage** source — one the app places spanning the frame — as opposed to one it placed
 * in a band, which may be re-shaped to suit the picture inside the third the user chose.
 *
 * The record is authoritative. Geometry is only a fallback for a source saved by a build that predates the record,
 * and it is a *conservative* fallback: a full-frame, flush-left box is treated as a stage, which is what such a
 * build would have meant if the source really were one, and which in the worst case leaves a band the user can
 * still re-shape with one tap rather than moving a source they never touched.
 */
internal fun SceneLayer.isStageIntent(scene: SceneState): Boolean = when (placement) {
    LayerPlacement.STAGE -> true
    LayerPlacement.IN_BAND -> false
    LayerPlacement.RESPONSIVE_SCREEN -> scene.aspect == SceneAspect.HORIZONTAL
    // Unknown: a file written before the field existed. Full-frame is the stage's shape, which `fitInside` gives
    // for the stage kind's own aspect. The comparison can only be approximate, because the layer stores the shape
    // it was saved with.
    null -> sameBoxAs(stageGeometry(kind.aspect, scene.aspect), tolerance = 0.05f)
}

/** Whether two boxes are the same to within [tolerance], as fractions of the frame. */
internal fun SceneLayer.sameBoxAs(other: Quad, tolerance: Float = 0.01f): Boolean =
    abs(x - other.x) < tolerance && abs(y - other.y) < tolerance &&
        abs(w - other.w) < tolerance && abs(h - other.h) < tolerance

/**
 * Whether a source occupies exactly a third band — full frame width, exactly one third tall, starting on a
 * third boundary.
 *
 * This is how the inspector distinguishes "the user put this in a band" from "the user dragged this
 * somewhere". The distinction matters because a band is a layout the app owns and may re-size to suit the
 * picture, whereas a free-hand box is a composition the user owns and may not be moved.
 */
internal fun isBandPlaced(layer: SceneLayer): Boolean {
    // Full frame width is the starting point: it is what the add flow gives a band, and what FILL and STRETCH
    // bands keep. A FIT band is full-width too **until** its picture's shape is known.
    if (layer.w < 0.999f) return false
    // A band's vertical extent is a third. It starts either on a third boundary (a full third, centred on one for
    // FILL/STRETCH) or **centred inside** a third — which is exactly where a FIT band of unknown shape sits: a
    // 16:9 placeholder in the top third is 0.316 tall and starts at 0.0085, neither of which is a boundary, and
    // that is why pressing FIT/STRETCH on a fresh screen source used to do nothing.
    val third = 1f / 3f
    return listOf(TOP_BAND_Y, TOP_BAND_H, BOTTOM_BAND_Y).any { top ->
        val startsOnBoundary = kotlin.math.abs(layer.y - top) < 0.02f
        val centredInThird = kotlin.math.abs(layer.y + layer.h / 2f - (top + third / 2f)) < 0.02f &&
            layer.h <= third + 0.02f
        startsOnBoundary || centredInThird
    }
}

internal val SceneLayer.showsPicture: Boolean
    get() = kind == SceneSourceKind.SCREEN || kind == SceneSourceKind.CAMERA || !mediaUri.isNullOrEmpty()

/** The band a source currently sits in, decided by its centre. */
internal fun SceneLayer.zoneOf(): SceneZone = when {
    centreY < 1f / 3f -> SceneZone.TOP
    centreY > 2f / 3f -> SceneZone.BOTTOM
    else -> SceneZone.CENTRE
}

/** Minimum source size, so a source can never be dragged down to nothing and lost. */
private const val MIN_SOURCE = 0.06f

/** Pulls a source back inside the frame without changing its size. */
/**
 * Brings a source back inside the frame after the canvas itself changes shape.
 *
 * Only the canvas change uses this: a source may sit off the frame on purpose, but when the coordinate
 * space under it changes, the honest thing is to keep it visible rather than leave it floating somewhere
 * the new frame does not cover.
 */
private fun SceneLayer.clamped(): SceneLayer {
    if (!SceneGeometry.isTrustworthy(Quad(x, y, w, h))) return this
    return copy(
        x = x.coerceIn(0f, (1f - w).coerceAtLeast(0f)),
        y = y.coerceIn(0f, (1f - h).coerceAtLeast(0f))
    )
}

/** Keeps a source at a usable size after a template or a canvas change. Rejects a broken rectangle. */
private fun SceneLayer.clampedSize(): SceneLayer {
    if (!SceneGeometry.isTrustworthy(Quad(x, y, w, h))) return this
    val newW = w.coerceIn(MIN_SOURCE, 1f)
    val newH = h.coerceIn(MIN_SOURCE, 1f)
    return copy(
        w = newW,
        h = newH,
        x = x.coerceIn(0f, 1f - newW),
        y = y.coerceIn(0f, 1f - newH)
    )
}

/* ------------------------------------------------------------------------------------------------
 * Audio
 * ---------------------------------------------------------------------------------------------- */

/**
 * Audio state, hoisted for the same reason as scenes: the card's three-dot menu has to be able to
 * reset a level without owning a second copy of it.
 */
class AudioStudioState {
    var sourceIndex by mutableStateOf(3)
    var micLevel by mutableStateOf(1.20f)
    var gameLevel by mutableStateOf(0.80f)
    var muteMicOnly by mutableStateOf(false)

    val sourceOptions = listOf("Mic", "Game", "Normal", "Balanced")

    fun resetLevels() {
        micLevel = 1.20f
        gameLevel = 0.80f
        sourceIndex = 3
    }
}

/* ------------------------------------------------------------------------------------------------
 * Destination collection helpers
 * ---------------------------------------------------------------------------------------------- */

/** Profiles are keyed by destination id so every surface edits one shared value. */
class DestinationStudioState {
    val destinations = mutableStateListOf<StreamDestinationUi>()
    val profiles = mutableStateMapOf<String, VideoProfile>()
    private var counter = 0

    val enabled: List<StreamDestinationUi> get() = destinations.filter { it.enabled }

    /**
     * The plan a destination actually encodes.
     *
     * One rule, in one place: whatever was chosen for this destination, or else the plan the app
     * ships with. `fallback` is the shell's live default so that changing it on the Live page updates
     * every destination that has not been given a plan of its own — a destination with no override
     * should follow the app, not be pinned to a constant that the rest of the app has moved past.
     */
    fun profileFor(destinationId: String, fallback: VideoProfile = VideoProfile()): VideoProfile =
        profiles[destinationId] ?: fallback

    fun updateProfile(destinationId: String, profile: VideoProfile) {
        profiles[destinationId] = profile
    }

    fun toggle(destinationId: String, enabled: Boolean) {
        val index = indexOf(destinationId)
        if (index == -1) return
        val dest = destinations[index]
        if (enabled && !dest.connectable && dest.signInOnly) return
        destinations[index] = dest.copy(enabled = enabled)
    }

    fun indexOf(destinationId: String): Int = destinations.indexOfFirst { it.id == destinationId }

    fun find(destinationId: String): StreamDestinationUi? =
        destinations.firstOrNull { it.id == destinationId }

    fun seed(catalogEntries: List<StreamDestinationUi>) {
        destinations.clear()
        destinations.addAll(catalogEntries)
        counter = catalogEntries.size
    }

    fun link(platformId: String, account: String): String? {
        val index = destinations.indexOfFirst { it.platformId == platformId }
        if (index == -1) return null
        destinations[index] = destinations[index].copy(
            linked = true,
            account = account.ifBlank { "Creator account" },
            enabled = true
        )
        return destinations[index].id
    }

    /**
     * Adds a platform to the pipeline.
     *
     * A platform the app ships with already has a row (unarmed, no key). Adding it again fills and
     * arms **that** row instead of creating a second destination for the same platform — one
     * platform, one row, wherever it was switched on from.
     */
    /**
     * Adds a destination from the pipeline sheet.
     *
     * [arm] decides whether it is live immediately. It defaults to false — a destination is added
     * idle unless the user arms it — and it is overridden to false whenever the transport does not
     * exist yet, so the hub can never show an armed destination that has nothing to send.
     */
    fun addPipeline(
        platform: com.arcstream.studio.ui.components.RtmpPlatform,
        serverUrl: String,
        key: String,
        arm: Boolean = false
    ): String {
        val enabled = arm
        val existingIndex = destinations.indexOfFirst { it.platformId == platform.id }
        if (existingIndex != -1) {
            destinations[existingIndex] = destinations[existingIndex].copy(
                serverUrl = serverUrl,
                streamKey = key,
                enabled = enabled
            )
            return destinations[existingIndex].id
        }
        counter += 1
        val id = "pipeline_${counter}"
        destinations.add(
            StreamDestinationUi(
                id = id,
                platformId = platform.id,
                displayTitle = platform.title,
                serverUrl = serverUrl,
                streamKey = key,
                enabled = enabled,
                origin = DestinationOrigin.PIPELINE
            )
        )
        return id
    }

    /** Platform ids that must not be offered again: anything already able to connect or armed. */
    fun committedPlatformIds(): Set<String> =
        destinations.filter { it.connectable || it.enabled || it.linked }.map { it.platformId }.toSet()

    /** Returns true when the destination was actually removed. */
    fun remove(destinationId: String): Boolean {
        val dest = find(destinationId) ?: return false
        if (dest.origin != DestinationOrigin.PIPELINE) return false
        destinations.remove(dest)
        profiles.remove(destinationId)
        return true
    }

    fun updateEndpoint(destinationId: String, url: String) {
        val index = indexOf(destinationId)
        if (index == -1) return
        destinations[index] = destinations[index].copy(serverUrl = url.trim())
    }

    fun updateKey(destinationId: String, key: String) {
        val index = indexOf(destinationId)
        if (index == -1) return
        destinations[index] = destinations[index].copy(streamKey = key.trim())
    }

    fun clearKey(destinationId: String) {
        val index = indexOf(destinationId)
        if (index == -1) return
        destinations[index] = destinations[index].copy(streamKey = "", enabled = false)
    }

    fun clearAccountLink(destinationId: String) {
        val index = indexOf(destinationId)
        if (index == -1) return
        destinations[index] = destinations[index].copy(linked = false, account = "", enabled = false)
    }
}
