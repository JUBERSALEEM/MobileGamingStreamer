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
    fun beginProgramme(context: Context) {
        val state = library(context)
        if (BroadcastSceneHolder.programme == null) {
            cameraProgrammeAllowed = state.active.sources.any { it.visible && it.kind == com.arcstream.studio.ui.model.SceneSourceKind.CAMERA }
            com.arcstream.studio.capture.CameraCaptureProvider.setBroadcastActive(cameraProgrammeAllowed)
            android.util.Log.i("ReferenceScene", "programme=${state.active.aspect.name} sources=${state.active.sources.size}")
            BroadcastSceneHolder.programme = state.active
        }
    }
    fun take(scene: SceneState): Boolean {
        if (BroadcastSceneHolder.programme == null) return false
        if (BroadcastSceneHolder.programme?.aspect?.let { it != scene.aspect } == true) return false
        if (!cameraProgrammeAllowed && scene.sources.any { it.visible && it.kind == com.arcstream.studio.ui.model.SceneSourceKind.CAMERA }) return false
        BroadcastSceneHolder.take(scene, scene.transition)
        return true
    }
    fun endProgramme() {
        cameraProgrammeAllowed = false
        com.arcstream.studio.capture.CameraCaptureProvider.setBroadcastActive(false)
        BroadcastSceneHolder.endProgramme()
        if (!editorAttached) {
            BroadcastSceneHolder.scene = SceneState("idle", "Idle")
            BroadcastSceneHolder.release()
        }
    }
}
