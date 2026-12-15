package com.jubersaleem.mobilegamingstreamer.scene

import android.content.Context
import com.arcstream.studio.engine.BroadcastSceneHolder
import com.arcstream.studio.ui.model.SceneState
import com.arcstream.studio.ui.model.SceneStore
import com.arcstream.studio.ui.model.SceneStudioState
import java.io.File

/** New library only. Legacy preferences are deliberately never overwritten or interpreted as this schema. */
object ReferenceScenes {
    private var library: SceneStudioState? = null
    @Volatile var editorAttached = false
    @Volatile private var cameraProgrammeAllowed = false
    @Synchronized fun library(context: Context): SceneStudioState {
        library?.let { return it }
        val file = File(context.filesDir, "arc_scenes.json")
        // Restore AtomicFile's backup before the upstream loader reads the base file.
        if (file.exists() || File(file.path + ".bak").exists()) {
            android.util.AtomicFile(file).openRead().use { }
            check(file.length() <= 4L * 1024 * 1024) { "Scene library exceeds the safe read limit; its file was retained." }
        }
        val snapshot = SceneStore.load(context)
        check(snapshot != null || !File(context.filesDir, "arc_scenes.json").exists()) {
            "Scene library could not be read. Its original file has been retained; no replacement was saved."
        }
        return SceneStudioState().also {
            if (snapshot != null) it.restore(snapshot)
            library = it
            BroadcastSceneHolder.install(context.applicationContext)
            BroadcastSceneHolder.scene = if (editorAttached) it.active else SceneState("idle", "Idle")
        }
    }
    @Synchronized fun save(context: Context): Boolean = runCatching {
        val current = library(context)
        SceneStore.save(context, current.snapshot())
        current.markSaved()
    }.isSuccess
    /** Session-local context marker: changes invalidate observations across programme edits. */
    @Volatile var programmeRevision: Long = 0; private set
    @Volatile private var programmes: Map<String, SceneState> = emptyMap()
    @Volatile private var reviewed: Map<String, SceneState> = emptyMap()
    /** Called only after final publication confirmation; does not start camera/capture. */
    @Synchronized fun freezeReviewedScenes(context: Context, profiles: List<com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile>) {
        reviewed = profiles.associate { it.sceneId to checkNotNull(assigned(context, it.sceneId)) }
    }
    fun reviewedScene(context: Context, sceneId: String): SceneState? = reviewed[sceneId] ?: assigned(context, sceneId)
    fun assigned(context: Context, sceneId: String): SceneState? {
        val state = library(context)
        return if (sceneId.isBlank()) state.active else state.scenes.firstOrNull { it.id == sceneId }
    }
    fun assignmentProblem(context: Context, profiles: List<Pair<String, com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile>>, useReviewed: Boolean = false): String? =
        runCatching {
            fun resolve(id: String) = if (useReviewed) reviewedScene(context, id) else assigned(context, id)
            val cameraFacings = profiles.flatMap { (_, profile) -> resolve(profile.sceneId)?.sources.orEmpty() }
                .filter { it.visible && it.kind == com.arcstream.studio.ui.model.SceneSourceKind.CAMERA }
                .map { it.cameraFacing }.distinct()
            if (cameraFacings.size > 1) return@runCatching "Selected scenes request different cameras. Use the same camera facing on both outputs."
            profiles.firstNotNullOfOrNull { (label, profile) ->
                val scene = resolve(profile.sceneId)
                when {
                    scene == null -> "$label: assigned scene is missing. Select a scene again."
                    scene.sources.any { it.visible && it.kind in listOf(
                        com.arcstream.studio.ui.model.SceneSourceKind.IMAGE, com.arcstream.studio.ui.model.SceneSourceKind.VIDEO) && it.mediaUri.isNullOrBlank() } ->
                        "$label: select media for every visible image/video source before going live."
                    scene.aspect.portrait != (profile.orientation == com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation.PORTRAIT) ->
                        "$label: choose a scene matching ${profile.orientation.name.lowercase()} output."
                    scene.sources.none { it.visible } && !scene.background.needsCapture &&
                        scene.background.mode != com.arcstream.studio.ui.model.BackgroundMode.IMAGE ->
                        "$label: the scene has no visible sources. Set up its canvas before going live."
                    else -> null
                }
            }
        }.getOrElse { "Scene library unavailable; open Scenes to repair it before starting." }
    /** Freeze the reviewed scenes once. Reconnect reuses these snapshots, never newer drafts. */
    @Synchronized fun beginProgrammes(context: Context, profiles: List<com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile>) {
        if (programmes.isNotEmpty()) return
        val snapshots = profiles.associate { profile ->
            profile.sceneId to checkNotNull(reviewedScene(context, profile.sceneId)) { "Assigned scene is missing" }
        }
        programmes = snapshots
        BroadcastSceneHolder.outputScenes = snapshots.values.toList()
        programmeRevision++
        cameraProgrammeAllowed = snapshots.values.any { scene -> scene.sources.any {
            it.visible && it.kind == com.arcstream.studio.ui.model.SceneSourceKind.CAMERA } }
        com.arcstream.studio.capture.CameraCaptureProvider.setBroadcastActive(cameraProgrammeAllowed)
        BroadcastSceneHolder.programme = snapshots.values.firstOrNull()
    }
    @Volatile private var transitions: Map<String, com.arcstream.studio.ui.model.TransitionTimeline> = emptyMap()
    fun programme(sceneId: String): SceneState = programmes[sceneId]
        ?: programmes.values.firstOrNull { it.id == sceneId } ?: BroadcastSceneHolder.programmeScene()
    /** True when a transition is running for [sceneId]. Cheap, volatile-read, no allocation;
     * used by the render loop as a per-frame gate so a transition-end is visible even though a
     * completed transition does not bump [programmeRevision] (revision is an ASI/evidence signal,
     * and re-arming an observation window on every transition end would reset its learning clock). */
    fun hasTransition(sceneId: String): Boolean {
        val key = if (programmes.containsKey(sceneId)) sceneId else programmes.entries.firstOrNull { it.value.id == sceneId }?.key ?: return false
        return transitions[key] != null
    }
    @Synchronized fun transition(sceneId: String): com.arcstream.studio.ui.model.TransitionFrame? {
        val key = if (programmes.containsKey(sceneId)) sceneId else programmes.entries.firstOrNull { it.value.id == sceneId }?.key ?: return null
        val timeline = transitions[key] ?: return null
        val frame = timeline.frameAt(android.os.SystemClock.elapsedRealtime())
        if (frame == null) {
            transitions = transitions - key
            BroadcastSceneHolder.outputScenes = programmes.values.toList() + transitions.values.map { it.outgoing }
        }
        return frame
    }
    fun beginProgramme(context: Context, sceneId: String = "") {
        beginProgrammes(context, listOf(com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile(sceneId = sceneId)))
    }
    @Synchronized fun take(scene: SceneState): Boolean {
        if (BroadcastSceneHolder.programme == null) return false
        val targets = programmes.values.filter { it.id == scene.id }
        if (targets.isEmpty() || targets.any { it.aspect != scene.aspect }) return false
        if (!cameraProgrammeAllowed && scene.sources.any { it.visible && it.kind == com.arcstream.studio.ui.model.SceneSourceKind.CAMERA }) return false
        val proposed = programmes.values.map { if (it.id == scene.id) scene else it }
        if (proposed.flatMap { it.sources }.filter { it.visible && it.kind == com.arcstream.studio.ui.model.SceneSourceKind.CAMERA }
                .map { it.cameraFacing }.distinct().size > 1) return false
        // Live Take replaces only outputs already assigned to this scene, never another platform's canvas.
        val now = android.os.SystemClock.elapsedRealtime()
        transitions = transitions + programmes.filterValues { it.id == scene.id && it != scene }
            .mapValues { (_, current) -> com.arcstream.studio.ui.model.TransitionTimeline(current, scene, scene.transition, now) }
        val changed = targets.any { it != scene }
        programmes = programmes.mapValues { (_, current) -> if (current.id == scene.id) scene else current }
        BroadcastSceneHolder.outputScenes = programmes.values.toList() + transitions.values.map { it.outgoing }
        if (changed) programmeRevision++
        if (BroadcastSceneHolder.programme?.id == scene.id) BroadcastSceneHolder.take(scene, scene.transition)
        return true
    }
    @Synchronized fun endProgramme() {
        programmes = emptyMap()
        reviewed = emptyMap()
        transitions = emptyMap()
        BroadcastSceneHolder.outputScenes = emptyList()
        programmeRevision++
        cameraProgrammeAllowed = false
        com.arcstream.studio.capture.CameraCaptureProvider.setBroadcastActive(false)
        BroadcastSceneHolder.endProgramme()
        if (!editorAttached) {
            BroadcastSceneHolder.scene = SceneState("idle", "Idle")
            BroadcastSceneHolder.release()
        }
    }
}
