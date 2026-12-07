package com.pedro.library.view

/**
 * Generation-fenced observer at the actual GL texture latch, timestamp rewrite,
 * FPS limiter, mute gate, and encoder-surface EGL swap boundary inside [GlStreamInterface].
 */
interface GlFrameLineageObserver {
  fun onGlStarted(glGeneration: Long)
  fun onGlStopped(glGeneration: Long)
  fun onEncoderSurfaceAttached(glGeneration: Long, surfaceGeneration: Long)
  fun onEncoderSurfaceDetached(glGeneration: Long, surfaceGeneration: Long)
  fun onGlFrameOffered(
    glGeneration: Long,
    surfaceGeneration: Long,
    sourcePtsNs: Long,
    glPtsNs: Long,
    forced: Boolean
  )
  fun onGlFramePresented(glGeneration: Long, surfaceGeneration: Long, glPtsNs: Long)
  fun onGlFrameCancelled(glGeneration: Long, surfaceGeneration: Long, glPtsNs: Long)
  fun onGlFrameDropped(glGeneration: Long, surfaceGeneration: Long, sourcePtsNs: Long, glPtsNs: Long)
  fun onGlFrameMuted(glGeneration: Long, surfaceGeneration: Long, glPtsNs: Long)
}
