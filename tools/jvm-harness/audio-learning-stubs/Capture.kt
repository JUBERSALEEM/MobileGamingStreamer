package com.jubersaleem.mobilegamingstreamer.capture
object NativeScenePreviewRegistry { fun isAttached() = false }
object RtmpBroadcastService { const val STATE_PREFS = "state"; const val KEY_STREAM_AUDIO_MUTED = "stream"; const val KEY_MIC_MUTED = "mic" }
class CaptureFrameHealth { enum class State { UNKNOWN } }
