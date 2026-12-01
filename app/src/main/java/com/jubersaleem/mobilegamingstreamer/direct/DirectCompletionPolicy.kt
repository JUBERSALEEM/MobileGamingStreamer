package com.jubersaleem.mobilegamingstreamer.direct

/** COMPLETE is not valid for a scheduled broadcast that never went on air. */
object DirectCompletionPolicy {
    enum class Action { REQUEST_COMPLETE, ALREADY_ENDED, NOT_ON_AIR, WAIT }
    fun action(lifecycle: String?): Action = when (lifecycle) {
        "live", "testing" -> Action.REQUEST_COMPLETE
        "complete", "revoked" -> Action.ALREADY_ENDED
        "created", "ready" -> Action.NOT_ON_AIR
        else -> Action.WAIT
    }
}
