package com.jubersaleem.mobilegamingstreamer.capture

/** Session-only, conservative correlation of existing local observations. This is
 * deliberately NOT a certification of device capacity, gameplay FPS, audio,
 * preview, battery, receiver playback or unused headroom. Context changes,
 * pressure, sparse demand and gaps invalidate the window; no result is persisted
 * or reused to select a future device profile. Owner: AsiCoordinator monitor. */
internal class LocalWorkloadQualification {
    enum class State { UNKNOWN, OBSERVING, LOCAL_WINDOW, PRESSURED, INCONCLUSIVE }
    data class Group(val id: String, val pixelsPerSecond: Long, val requestedFps: Int,
        val appliedFps: Int, val sceneRevision: Long, val bitrateCommand: Long,
        val evidence: RuntimeWorkloadEvidence.State?, val captureWidth: Int = 0, val captureHeight: Int = 0,
        val previewAttached: Boolean? = null)
    /** This context is a recent local observation, not a transferable device ceiling. */
    data class Envelope(val id: String, val requestedPixelsPerSecond: Long, val requestedFps: Int,
        val appliedFps: Int, val captureWidth: Int, val captureHeight: Int, val previewAttached: Boolean)
    data class Result(val state: State = State.UNKNOWN, val sampledAtMs: Long? = null,
        val observedMs: Long = 0, val groups: Int = 0, val envelope: List<Envelope> = emptyList())
    private data class Context(val groups: List<Group>)
    private var context: Context? = null
    private var first: Long? = null
    private var last: Long? = null
    private var result = Result()

    fun reset() { context = null; first = null; last = null; result = Result() }
    fun current() = result

    fun sample(now: Long, groups: List<Group>, capture: Boolean?, memoryClear: Boolean,
        thermal: AsiCoordinator.Risk, network: AsiCoordinator.Risk,
        audio: AudioEncodedProgress.State): Result {
        if (now < 0 || last?.let { now <= it } == true) { reset(); return result }
        if (last?.let { now - it > 5_000 } == true) { context = null; first = null }
        last = now
        val ordered = groups.sortedBy { it.id }
        val stable = Context(ordered.map { it.copy(evidence = null) })
        val pressure = audio == AudioEncodedProgress.State.STALLED || capture == false || thermal == AsiCoordinator.Risk.CAUTION || thermal == AsiCoordinator.Risk.CRITICAL ||
            (network == AsiCoordinator.Risk.CAUTION || network == AsiCoordinator.Risk.CRITICAL) || groups.any { it.evidence == RuntimeWorkloadEvidence.State.PRESSURED }
        val state = when {
            pressure -> State.PRESSURED
            groups.isEmpty() || audio == AudioEncodedProgress.State.UNKNOWN || capture != true || !memoryClear || thermal != AsiCoordinator.Risk.CLEAR || network != AsiCoordinator.Risk.CLEAR -> State.UNKNOWN
            audio != AudioEncodedProgress.State.LOCAL_PROGRESS -> State.OBSERVING
            groups.any { it.pixelsPerSecond <= 0 || it.requestedFps <= 0 || it.appliedFps <= 0 ||
                it.captureWidth <= 0 || it.captureHeight <= 0 || it.previewAttached == null } -> State.UNKNOWN
            groups.any { it.appliedFps != it.requestedFps } -> State.OBSERVING
            groups.any { it.evidence == RuntimeWorkloadEvidence.State.LOCAL_PROGRESS } -> State.INCONCLUSIVE
            groups.any { it.evidence != RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED } -> State.OBSERVING
            else -> null
        }
        if (state != null) {
            context = null; first = null
            return Result(state, now, 0, groups.size).also { result = it }
        }
        if (stable != context) { context = stable; first = now }
        val elapsed = now - checkNotNull(first)
        val qualified = elapsed >= 120_000
        val envelope = if (!qualified) emptyList() else ordered.map {
            Envelope(it.id, it.pixelsPerSecond, it.requestedFps, it.appliedFps,
                it.captureWidth, it.captureHeight, checkNotNull(it.previewAttached))
        }
        return Result(if (qualified) State.LOCAL_WINDOW else State.OBSERVING,
            now, elapsed, groups.size, envelope).also { result = it }
    }
}
