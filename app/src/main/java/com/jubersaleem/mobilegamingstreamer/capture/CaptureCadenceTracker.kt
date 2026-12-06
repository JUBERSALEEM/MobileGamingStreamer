package com.jubersaleem.mobilegamingstreamer.capture

/** Render-owner observations of accepted, distinct producer timestamps. Frames
 * coalesced before acquisition are not counted, so this is acquired cadence,
 * not an estimate of game FPS. Static screens may legitimately produce zero.
 * Reset on capture generation/size changes; never use it as an actuator proof. */
internal class CaptureCadenceTracker {
    data class Observation(val atMs: Long, val windowMs: Long, val frames: Long, val fps: Double)
    private var count = 0L
    private var cadence = EncoderCadenceTracker()
    fun acquired() { count++ }
    fun reset() { count = 0; cadence = EncoderCadenceTracker() }
    fun sample(nowMs: Long): Observation? = cadence.sample(nowMs, count)?.let {
        Observation(it.atMs, it.windowMs, it.encodedFrames, it.fps)
    }
}
