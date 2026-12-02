package com.arcstream.studio.ui.model

/** Pure policy used by CameraCaptureProvider before it owns hardware or schedules recovery. */
object CameraLifecyclePolicy {
    const val FRAME_STALE_AFTER_MS = 1_500L

    enum class Action { OPEN, PAUSE, NO_SOURCE, PERMISSION_REQUIRED }

    fun isFrameFresh(frameAgeMs: Long): Boolean = frameAgeMs in 0..FRAME_STALE_AFTER_MS

    fun action(hasVisibleSource: Boolean, hasPermission: Boolean, uiVisible: Boolean, broadcastActive: Boolean): Action =
        when {
            !hasVisibleSource -> Action.NO_SOURCE
            !hasPermission -> Action.PERMISSION_REQUIRED
            !uiVisible && !broadcastActive -> Action.PAUSE
            else -> Action.OPEN
        }

    fun shouldRecover(frameAgeMs: Long, staleAfterMs: Long, alreadyRecovering: Boolean): Boolean =
        !alreadyRecovering && frameAgeMs >= staleAfterMs
}
