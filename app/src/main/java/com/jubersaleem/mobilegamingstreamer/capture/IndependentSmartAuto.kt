package com.jubersaleem.mobilegamingstreamer.capture

/** Service-thread controller for a single-transport encoder group. All changes
 * still pass through the session coordinator; no socket or codec is owned here. */
internal class IndependentSmartAuto(private val asi: AsiCoordinator) {
    data class Observation(val generation: Long, val bytes: Long, val queued: Int,
        val queueHighWater: Int, val droppedVideo: Long, val withheldVideo: Long,
        val codec: EncoderOutputCounter.Snapshot, val live: Boolean, val captureHealthy: Boolean)
    data class Outcome(val target: Int?, val submitted: Boolean, val reason: String, val notify: Boolean = false)
    private data class Baseline(val generation: Long, val dropped: Long, val withheld: Long,
        val bytes: Long, val at: Long, val codec: EncoderOutputEvidence, val pressure: Boolean = false)
    private val baselines = mutableMapOf<String, Baseline>()
    private val reportedEvidence = mutableMapOf<String, Long>()

    /** Manual increases also recheck the actual current generation/queue immediately
     * before the setter, not only the last five-second policy sample. */
    fun clearForIncrease(id: String, now: Long, current: Observation?): Boolean {
        val prior = baselines[id] ?: return false
        return current != null && current.live && current.captureHealthy && current.queueHighWater > 0 &&
            current.queued >= 0 && current.bytes >= 0 && current.droppedVideo >= 0 && current.withheldVideo >= 0 &&
            current.generation == prior.generation && now >= prior.at && now - prior.at <= 15_000 &&
            current.bytes >= prior.bytes && current.queued < current.queueHighWater &&
            current.droppedVideo == prior.dropped && current.withheldVideo == prior.withheld
    }

    /** Require the sampled pressure to persist on the same current socket,
     * unless rolling back an unverified automatic bitrate increase trial. */
    fun clearForDecrease(id: String, now: Long, current: Observation?): Boolean {
        val prior = baselines[id] ?: return false
        val trialRollback = asi.isBitrateTrialRollbackPending(id)
        return current != null && current.live && current.captureHealthy && (trialRollback || prior.pressure) && current.queueHighWater > 0 &&
            current.queued >= 0 && current.bytes >= 0 && current.droppedVideo >= 0 && current.withheldVideo >= 0 &&
            current.generation == prior.generation && now >= prior.at && now - prior.at <= 15_000 &&
            current.bytes >= prior.bytes && current.droppedVideo >= prior.dropped && current.withheldVideo >= prior.withheld &&
            (trialRollback || current.queued >= current.queueHighWater || current.droppedVideo > prior.dropped ||
                current.withheldVideo > prior.withheld)
    }

    fun tick(id: String, now: Long, observation: Observation?, requested: Int, submittedTarget: Int,
        quality: String, fps: Int, enabled: Boolean, clock: () -> Long = { now },
        validate: (Int) -> Boolean = { true }, retune: (Int) -> Boolean): Outcome {
        if (observation == null || !observation.live || !observation.captureHealthy) {
            baselines.remove(id); asi.resetIndependentNetwork(id, now)
            return Outcome(null, false, "Waiting for live transport and fresh capture")
        }
        val previous = baselines[id]
        if (previous == null || previous.generation != observation.generation || now <= previous.at || now - previous.at > 15_000 ||
            observation.bytes < previous.bytes || observation.droppedVideo < previous.dropped || observation.withheldVideo < previous.withheld) {
            asi.resetIndependentNetwork(id, now)
            val evidence = EncoderOutputEvidence()
            evidence.sample(now, observation.codec)
            baselines[id] = Baseline(observation.generation, observation.droppedVideo, observation.withheldVideo,
                observation.bytes, now, evidence)
            return Outcome(null, false, "Collecting fresh transport and codec evidence")
        }
        val window = previous.codec.sample(now, observation.codec)
        val observed = if (window != null) asi.observeEncodedOutput(id, window).executedBitrates[id]
        else { asi.observeEncodedOutputTick(id); null }
        val evidence = observed?.takeIf { it.source == "AUTO" && it.output != null && reportedEvidence[id] != it.commandId }
        val verification = evidence?.let {
            reportedEvidence[id] = it.commandId
            if (checkNotNull(it.output).frames > 0 && it.output.bytes > 0)
                "Post-command codec output observed; bitrate target and receiver remain unverified"
            else "No codec output observed in the post-command window; target and receiver remain unverified"
        }
        val pressure = observation.queued >= observation.queueHighWater ||
            observation.droppedVideo > previous.dropped || observation.withheldVideo > previous.withheld
        val transportProgress = observation.bytes > previous.bytes
        baselines[id] = previous.copy(dropped = observation.droppedVideo, withheld = observation.withheldVideo,
            bytes = observation.bytes, at = now, pressure = pressure)
        val valid = window != null && window.frames > 0 && window.bytes > 0 && requested > 0 && submittedTarget > 0
        val sample = SustainableAbrPolicy.Sample(now, observation.bytes, submittedTarget, requested,
            BitratePolicy.rangeFor(quality, fps).minBps, valid, pressure)
        val decision = asi.evaluateIndependentNetwork(id, sample, quality, fps, enabled, transportProgress).independentBitrates.getValue(id)
        val target = decision.commandedBps ?: return Outcome(null, false, verification ?: decision.reason, verification != null)
        val commandId = decision.commandId ?: return Outcome(null, false, "Command identity unavailable")
        val success = asi.executeBitrate(clock(), id, commandId, clock, validate = { validate(target) }, setter = retune)
        return Outcome(target, success, if (success) decision.reason + " · setter returned; codec/receiver unverified"
            else asi.failedBitrateMessage(id, commandId), notify = true)
    }
}
