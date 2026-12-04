package com.arcstream.studio.ui.model

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persistence for the scene library.
 *
 * Scenes were previously held only in the composition's memory, which meant every scene, every source,
 * every placement and every imported image reference was destroyed the moment Android reclaimed the
 * process. The scene list even said "saved", which was not true. This is the storage the word implies.
 *
 * Design decisions worth stating, because each one is a way a save can be wrong:
 *
 *  - **The whole library is one file, written atomically.** A scene save is not many partial writes;
 *    it is a single snapshot, so a crash mid-save can never leave a scene with a source list that
 *    disagrees with its aspect. [AtomicFile] gives that for free by writing a temp file and renaming.
 *  - **Plain JSON, not a database.** The data is a handful of objects keyed by ids; a schema
 *    migration service would be more machinery than the data deserves. Every field is read with a
 *    default, so an older file simply produces a scene with the missing value defaulted.
 *  - **Ids are restored, not regenerated.** Layer ids are referenced by the selection state and by
 *    media files on disk; inventing new ids on load would orphan both.
 *  - **Saving is debounced by the caller, never per keystroke.** A drag emits dozens of writes a
 *    second; the store is fast, but a file write per gesture event would still show up as jank.
 */
object SceneStore {

    private const val FILE_NAME = "arc_scenes.json"
    private const val SCHEMA = 1

    /** The persisted library: every scene, which one is active, and the next free ids. */
    data class Snapshot(
        val scenes: List<SceneState>,
        val activeSceneId: String,
        val sceneCounter: Int,
        val layerCounter: Int
    )

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    fun load(context: Context): Snapshot? {
        val handle = file(context)
        if (!handle.exists()) return null
        return runCatching {
            val root = JSONObject(handle.readText())
            val array = root.optJSONArray("scenes") ?: JSONArray()
            val scenes = buildList {
                for (i in 0 until array.length()) {
                    array.optJSONObject(i)?.let { add(readScene(it)) }
                }
            }
            if (scenes.isEmpty()) return null
            Snapshot(
                scenes = scenes,
                activeSceneId = root.optString("activeSceneId").ifBlank { scenes.first().id },
                sceneCounter = root.optInt("sceneCounter", scenes.size),
                layerCounter = root.optInt("layerCounter", 0)
            )
        }.getOrNull()
    }

    fun save(context: Context, snapshot: Snapshot) {
        val handle = AtomicFile(file(context))
        val root = JSONObject()
        root.put("schema", SCHEMA)
        root.put("activeSceneId", snapshot.activeSceneId)
        root.put("sceneCounter", snapshot.sceneCounter)
        root.put("layerCounter", snapshot.layerCounter)
        val array = JSONArray()
        snapshot.scenes.forEach { array.put(writeScene(it)) }
        root.put("scenes", array)

        val output = handle.startWrite()
        try {
            output.write(root.toString().toByteArray())
            handle.finishWrite(output)
        } catch (error: Exception) {
            // A failed write leaves the previous snapshot intact — that is the point of AtomicFile.
            handle.failWrite(output)
            throw error
        }
    }

    /** True when a snapshot exists on disk. Used to tell "saved" from "never saved". */
    fun exists(context: Context): Boolean = file(context).exists()

    /* ------------------------------------------------------------------ scene ⇄ json */

    private fun writeScene(scene: SceneState): JSONObject = JSONObject().apply {
        // Written always, like `fit` on a layer: a scene whose transition an older build does not know must not
        // silently acquire that build's default and start cutting where the user chose to fade.
        put("transition", scene.transition.name)
        put("background", writeBackground(scene.background))
        put("id", scene.id)
        put("name", scene.name)
        put("aspect", scene.aspect.name)
        val sources = JSONArray()
        scene.sources.forEach { sources.put(writeLayer(it)) }
        put("sources", sources)
    }

    private fun readScene(json: JSONObject): SceneState = SceneState(
        id = json.optString("id").ifBlank { "scene_1" },
        name = json.optString("name").ifBlank { "Scene" },
        aspect = runCatching { SceneAspect.valueOf(json.optString("aspect")) }
            .getOrDefault(SceneAspect.VERTICAL),
        // An unknown name (a build that had a transition this one does not) falls back to the default rather than
        // failing the scene: the composition is worth more than the switch.
        transition = runCatching { SceneTransition.valueOf(json.optString("transition")) }
            .getOrDefault(SceneTransition.DEFAULT),
        background = readBackground(json.optJSONObject("background")),
        sources = json.optJSONArray("sources")?.let { array ->
            buildList {
                for (i in 0 until array.length()) {
                    array.optJSONObject(i)?.let { add(readLayer(it)) }
                }
            }
        } ?: emptyList()
    )

    /**
     * The background, with every field defaulted independently.
     *
     * A scene written by an older build has no `background` object at all, and a partially written one may
     * be missing fields; both must load as the studio dark rather than fail the whole library. Reading each
     * field with its own default is what makes that true.
     */
    private fun readBackground(json: JSONObject?): SceneBackground {
        if (json == null) return SceneBackground()
        val mode = runCatching { BackgroundMode.valueOf(json.optString("mode")) }
            .getOrDefault(BackgroundMode.SOLID)
        val direction = runCatching { GradientDirection.valueOf(json.optString("direction")) }
            .getOrDefault(GradientDirection.TOP_DOWN)
        val fit = runCatching { LayerFit.valueOf(json.optString("imageFit")) }
            .getOrDefault(LayerFit.FILL)
        val defaults = SceneBackground()
        return SceneBackground(
            mode = mode,
            color = json.optLong("color", defaults.color.toLong()).toInt().toLong() and 0xFFFFFFFFL,
            color2 = json.optLong("color2", defaults.color2.toLong()).toInt().toLong() and 0xFFFFFFFFL,
            direction = direction,
            imageUri = json.optString("imageUri").takeIf { it.isNotBlank() },
            imageFit = fit,
            dim = json.optDouble("dim", defaults.dim.toDouble()).toFloat().coerceIn(0f, 1f),
            blur = json.optDouble("blur", defaults.blur.toDouble()).toFloat().coerceIn(0f, 1f),
            tint = if (json.has("tint")) json.optLong("tint").toInt().toLong() and 0xFFFFFFFFL else null,
            tintAmount = json.optDouble("tintAmount", defaults.tintAmount.toDouble()).toFloat().coerceIn(0f, 1f),
            fallback = json.optLong("fallback", defaults.fallback.toLong()).toInt().toLong() and 0xFFFFFFFFL
        )
    }

    private fun writeBackground(background: SceneBackground): JSONObject = JSONObject().apply {
        put("mode", background.mode.name)
        put("color", background.color.toInt().toLong())
        put("color2", background.color2.toInt().toLong())
        put("direction", background.direction.name)
        background.imageUri?.let { put("imageUri", it) }
        put("imageFit", background.imageFit.name)
        put("dim", background.dim.toDouble())
        put("blur", background.blur.toDouble())
        background.tint?.let { put("tint", it.toInt().toLong()) }
        put("tintAmount", background.tintAmount.toDouble())
        put("fallback", background.fallback.toInt().toLong())
    }

    private fun writeLayer(layer: SceneLayer): JSONObject = JSONObject().apply {
        put("id", layer.id)
        put("label", layer.label)
        put("kind", layer.kind.name)
        put("x", layer.x.toDouble())
        put("y", layer.y.toDouble())
        put("w", layer.w.toDouble())
        put("h", layer.h.toDouble())
        put("loop", layer.loop)
        put("rotation", layer.rotation.toDouble())
        layer.mediaUri?.let { put("mediaUri", it) }
        layer.mediaAspect?.let { put("mediaAspect", it.toDouble()) }
        // Written for every layer, not only non-default ones: a source whose fit is unknown to an older
        // build must not silently acquire that build's default and arrive cropped or stretched.
        put("fit", layer.fit.name)
        layer.placement?.let { put("placement", it.name) }
        put("visible", layer.visible)
        put("locked", layer.locked)
        put("cameraFacing", layer.cameraFacing.name)
        put("cameraZoom", layer.cameraZoom.toDouble())
        if (layer.kind == SceneSourceKind.TIMER && layer.timerStartedAtEpochMs > 0L) {
            put("timerStartedAtEpochMs", layer.timerStartedAtEpochMs)
        }
        // Only when it is not the whole picture: most sources are uncropped, and a file that records "whole" for
        // every layer is noise. A missing object means the whole picture, which is what older files mean.
        if (!layer.framing.crop.isWhole) {
            put("framing", JSONObject().apply {
                put("left", layer.framing.crop.left.toDouble())
                put("top", layer.framing.crop.top.toDouble())
                put("right", layer.framing.crop.right.toDouble())
                put("bottom", layer.framing.crop.bottom.toDouble())
            })
        }
    }

    /** A source's crop, or the whole picture when there is none or it is unreadable. */
    private fun readFraming(json: JSONObject?): SourceFraming {
        if (json == null) return SourceFraming.WHOLE
        val crop = SourceCrop(
            left = json.optDouble("left", 0.0).toFloat(),
            top = json.optDouble("top", 0.0).toFloat(),
            right = json.optDouble("right", 1.0).toFloat(),
            bottom = json.optDouble("bottom", 1.0).toFloat()
        )
        return SourceFraming(crop.sanitized())
    }

    private fun readLayer(json: JSONObject): SceneLayer {
        val kind = runCatching { SceneSourceKind.valueOf(json.optString("kind")) }
            .getOrDefault(SceneSourceKind.SCREEN)
        return SceneLayer(
            id = json.optString("id").ifBlank { "layer_${json.hashCode()}" },
            label = json.optString("label").ifBlank { kind.label },
            kind = kind,
            // Geometry is validated on read. A hand-edited or truncated file can contain a NaN or a
            // zero-size rectangle, which draws nothing and cannot be grabbed — a source the user can see in
            // the list but never on the canvas. Positions are permitted to sit slightly outside the frame
            // (deliberate overscan survives a save/load cycle); only the size and the finiteness are
            // enforced.
            x = json.optDouble("x", 0.0).toFloat().takeIf { it.isFinite() } ?: 0f,
            y = json.optDouble("y", 0.0).toFloat().takeIf { it.isFinite() } ?: 0f,
            w = json.optDouble("w", 1.0).toFloat().takeIf { it.isFinite() }?.coerceIn(0.01f, 1f) ?: 1f,
            h = json.optDouble("h", 1.0).toFloat().takeIf { it.isFinite() }?.coerceIn(0.01f, 1f) ?: 1f,
            loop = json.optBoolean("loop", kind == SceneSourceKind.VIDEO),
            rotation = json.optDouble("rotation", 0.0).toFloat(),
            mediaUri = json.optString("mediaUri").takeIf { it.isNotBlank() },
            mediaAspect = json.optDouble("mediaAspect", 0.0).toFloat().takeIf { it > 0f },
            // Files written before this field existed get the kind's default, which is what that build
            // was drawing anyway — so the upgrade changes nothing for a scene already composed.
            fit = runCatching { LayerFit.valueOf(json.optString("fit")) }
                .getOrDefault(LayerFit.defaultFor(kind)),
            // Older files have neither flag: a source used to be visible-and-unlocked by definition, so
            // the defaults reproduce that build's behaviour exactly and no saved scene changes on upgrade.
            visible = json.optBoolean("visible", true),
            locked = json.optBoolean("locked", false),
            cameraFacing = runCatching { CameraFacing.valueOf(json.optString("cameraFacing")) }
                .getOrDefault(CameraFacing.FRONT),
            cameraZoom = CameraZoomMath.sanitize(
                json.optDouble("cameraZoom", 1.0).toFloat(),
                CameraZoomMath.MAX_SOFTWARE_ZOOM
            ),
            timerStartedAtEpochMs = json.optLong(
                "timerStartedAtEpochMs",
                if (kind == SceneSourceKind.TIMER) System.currentTimeMillis() else 0L
            ).coerceAtLeast(0L),
            // Absent in a file written before the field existed, and absent means "unknown" rather than "in a band":
            // the model then falls back to geometry, which is what that build was doing anyway.
            placement = runCatching { LayerPlacement.valueOf(json.optString("placement")) }.getOrNull(),
            // Read field by field, each independently defaulted, then sanitised: a hand-edited or truncated crop
            // must not be able to produce a window that draws nothing.
            framing = readFraming(json.optJSONObject("framing"))
        )
    }
}
