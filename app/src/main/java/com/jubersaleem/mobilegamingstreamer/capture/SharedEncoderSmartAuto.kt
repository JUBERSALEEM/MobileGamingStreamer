package com.jubersaleem.mobilegamingstreamer.capture

/** Service-thread arbitration for one codec feeding several independent transports.
 * A slow peer's backlog is isolated locally; a shared bitrate reduction is allowed
 * only when every remaining destination has fresh pressure. Recovery requires every
 * member to have fresh clear evidence. Measurements are local, not receiver proof. */
internal class SharedEncoderSmartAuto(private val asi: AsiCoordinator) {
    data class Member(val id: String, val observation: IndependentSmartAuto.Observation?)
    private data class Sample(val at: Long, val generation: Long, val bytes: Long,
        val dropped: Long, val withheld: Long, val pressure: Boolean)
    private data class Group(var members: Map<String, Sample>, val codec: EncoderOutputEvidence,
        var mixedPressure: Boolean = false, var reportedCommand: Long? = null)
    private val groups = mutableMapOf<String, Group>()

    /** Recheck every active transport immediately before a shared upward setter. */
    fun clearForIncrease(id: String, now: Long, members: List<Member>): Boolean {
        val group = groups[id] ?: return false
        if (members.isEmpty() || members.map { it.id }.toSet() != group.members.keys) return false
        return members.all { member ->
            val current = member.observation ?: return@all false
            val prior = group.members[member.id] ?: return@all false
            current.live && current.captureHealthy && current.queueHighWater > 0 && current.queued >= 0 &&
                current.bytes >= 0 && current.droppedVideo >= 0 && current.withheldVideo >= 0 && now >= prior.at && now - prior.at <= 15_000 &&
                current.generation == prior.generation && current.bytes >= prior.bytes && !prior.pressure &&
                current.queued < current.queueHighWater && current.droppedVideo == prior.dropped &&
                current.withheldVideo == prior.withheld
        }
    }

    /** Require current pressure from every same-generation member immediately
     * before a common decrease, unless rolling back an unverified bitrate increase trial. */
    fun clearForDecrease(id: String, now: Long, members: List<Member>): Boolean {
        val group = groups[id] ?: return false
        if (members.isEmpty() || members.map { it.id }.toSet() != group.members.keys) return false
        val trialRollback = asi.isBitrateTrialRollbackPending(id)
        return members.all { member ->
            val current = member.observation ?: return@all false
            val prior = group.members[member.id] ?: return@all false
            current.live && current.captureHealthy && (trialRollback || prior.pressure) && current.queueHighWater > 0 && current.queued >= 0 &&
                current.bytes >= 0 && current.droppedVideo >= 0 && current.withheldVideo >= 0 && now >= prior.at && now - prior.at <= 15_000 &&
                current.generation == prior.generation && current.bytes >= prior.bytes &&
                current.droppedVideo >= prior.dropped && current.withheldVideo >= prior.withheld &&
                (trialRollback || current.queued >= current.queueHighWater || current.droppedVideo > prior.dropped ||
                    current.withheldVideo > prior.withheld)
        }
    }

    fun tick(id: String, now: Long, members: List<Member>, codec: EncoderOutputCounter.Snapshot,
        requested: Int, submittedTarget: Int, quality: String, fps: Int, enabled: Boolean,
        clock: () -> Long = { now }, validate: (Int) -> Boolean = { true }, retune: (Int) -> Boolean): IndependentSmartAuto.Outcome {
        require(members.map { it.id }.distinct().size == members.size)
        val observations = members.mapNotNull { member -> member.observation?.let { member.id to it } }.toMap()
        if (members.isEmpty() || observations.size != members.size || observations.values.any { !it.live || !it.captureHealthy }) {
            groups.remove(id); asi.resetIndependentNetwork(id, now)
            return IndependentSmartAuto.Outcome(null, false, "Waiting for every active shared destination")
        }
        val old = groups[id]
        val changed = old == null || old.members.keys != observations.keys || observations.any { (member, o) ->
            val p = old.members[member]
            p == null || p.generation != o.generation || now <= p.at || now - p.at > 15_000 ||
                o.bytes < p.bytes || o.droppedVideo < p.dropped || o.withheldVideo < p.withheld
        }
        if (changed) {
            asi.resetIndependentNetwork(id, now)
            val tracker = EncoderOutputEvidence().also { it.sample(now, codec) }
            groups[id] = Group(observations.mapValues { (_, o) ->
                Sample(now, o.generation, o.bytes, o.droppedVideo, o.withheldVideo, true)
            }, tracker)
            return IndependentSmartAuto.Outcome(null, false, "Collecting shared encoder and transport evidence")
        }
        val group = checkNotNull(old)
        val window = group.codec.sample(now, codec)
        val observed = if (window != null) asi.observeEncodedOutput(id, window).executedBitrates[id]
        else { asi.observeEncodedOutputTick(id); null }
        val evidence = observed?.takeIf { it.source == "AUTO" && it.output != null && group.reportedCommand != it.commandId }
        val verification = evidence?.let {
            group.reportedCommand = it.commandId
            if (checkNotNull(it.output).frames > 0 && it.output.bytes > 0)
                "Shared codec output observed after target; bitrate and receivers remain unverified"
            else "No shared codec output observed after target; bitrate and receivers remain unverified"
        }
        val rates = mutableListOf<Pair<String, Double>>()
        group.members = observations.mapValues { (member, o) ->
            val p = group.members.getValue(member)
            val pressure = o.queued >= o.queueHighWater || o.droppedVideo > p.dropped || o.withheldVideo > p.withheld
            rates += member to (o.bytes - p.bytes) * 8_000.0 / (now - p.at)
            Sample(now, o.generation, o.bytes, o.droppedVideo, o.withheldVideo, pressure)
        }
        val pressured = group.members.values.count { it.pressure }
        val mixed = pressured > 0 && pressured < group.members.size
        val changedMixed = mixed != group.mixedPressure
        group.mixedPressure = mixed
        if (!enabled || mixed) {
            asi.resetIndependentNetwork(id, now)
            asi.observeIndependentTransport(id, now, window != null && window.frames > 0 && window.bytes > 0,
                pressured > 0, rates.all { it.second > 0 })
            return IndependentSmartAuto.Outcome(null, false, verification ?: if (mixed)
                "One shared destination is congested; local backlog is isolated and the common encoder target is held"
                else "Shared destination pressure cleared; gathering recovery evidence", changedMixed || verification != null)
        }
        val limiting = rates.minByOrNull { it.second }
        // Slot identity is local to this codec group and stable while its membership is stable.
        val slot = limiting?.first?.let { member -> members.indexOfFirst { it.id == member } }
        val valid = window != null && window.frames > 0 && window.bytes > 0 && limiting != null && requested > 0 && submittedTarget > 0
        val sample = SustainableAbrPolicy.Sample(now, 0, submittedTarget, requested,
            BitratePolicy.rangeFor(quality, fps).minBps, valid, pressured > 0, limiting?.second, slot)
        val decision = asi.evaluateIndependentNetwork(id, sample, quality, fps, true, rates.all { it.second > 0 }).independentBitrates.getValue(id)
        val target = decision.commandedBps ?: return IndependentSmartAuto.Outcome(null, false,
            verification ?: decision.reason, verification != null || changedMixed)
        val commandId = decision.commandId ?: return IndependentSmartAuto.Outcome(null, false, "Command identity unavailable")
        val success = asi.executeBitrate(clock(), id, commandId, clock, validate = { validate(target) }, setter = retune)
        return IndependentSmartAuto.Outcome(target, success, if (success)
            "Shared encoder target affects ${members.size} destinations · ${decision.reason} · setter returned; output unverified"
            else asi.failedBitrateMessage(id, commandId), notify = true)
    }
}
