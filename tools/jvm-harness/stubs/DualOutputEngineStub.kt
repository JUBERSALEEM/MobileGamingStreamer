package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Compile bridge for the local JVM harness. The real DualOutputEngine
 * (android.opengl / com.pedro RTMP glue) is census-excluded, but pure
 * main code (SessionLifecycle.SessionScopedCallbacks) implements its
 * callback surface, so the type must exist for compilation. The nested
 * interface mirrors the release source exactly — a callback-signature
 * drift in the real engine fails this bridge to compile, which is the
 * drift check. This stub is compile-only: no engine behaviour lives here.
 */
class DualOutputEngine {
    interface Callbacks {
        fun onCaptureEvent(detail: String) {}
        fun onCaptureInterrupted(projection: Any?, reason: String) {}
        fun onCaptureFrame(projection: Any) {}
        fun onVideoFormat(id: String, encoderGeneration: Long, width: Int, height: Int, error: String?) {}
        fun onPipelineLive(id: String)
        fun onPipelineFailed(id: String, reason: FailureReason)
        fun onPipelineReconnecting(id: String, attempt: Int, reason: FailureReason)
        fun onRenderFps(fps: Double)
        fun onPipelineBitrate(id: String, bps: Long) {}
        fun onAllPipelinesEnded()
    }
}
