package com.jubersaleem.mobilegamingstreamer.scene

import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Local rendered scene, never network/publication state. Only the preview service writes. */
internal object SceneDesignerSession {
    data class State(val phase: String = "STOPPED", val sceneId: String? = null,
        val frame: Bitmap? = null, val frameAtMs: Long = 0, val message: String = "")
    private val mutable = MutableStateFlow(State())
    val state = mutable.asStateFlow()
    fun publish(value: State) { mutable.value = value }
    fun clear() { mutable.value = State() }
}
