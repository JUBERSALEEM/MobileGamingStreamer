package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Session- and generation-fenced transaction coordinator for live media-graph
 * reconfigurations (resolution/FPS/codec/encoder replacement, bitrate, render
 * pacing, and projection-bound audio input replacement).
 *
 *## Architectural Truth & Invariants
 * 1. **Requested vs. Prepared vs. Applied-Readback vs. Downstream-Verified:**
 *    A setter return or candidate switch is NEVER treated as verified output.
 *    A transaction enters [State.SWITCHED_AWAITING_DOWNSTREAM] after switching
 *    and reading back the local owner state, and reaches
 *    [State.COMMITTED_DOWNSTREAM_VERIFIED] only after post-switch codec output
 *    and every non-terminal dependent destination's current-generation media
 *    lineage (`VideoFrameLineage.Match` / `AudioDeliveryHealth`) are observed
 *    within the bounded verification window.
 * 2. **User Selection & Constraint Preservation:**
 *    Transactions cannot alter user-selected destinations, flip orientation,
 *    or exceed manual bitrate/FPS ceilings.
 * 3. **Explicit Rejection of Unsupported Transitions:**
 *    - Shared RootEncoder (`StreamBase`) cannot replace video resolution or
 *      select a named hardware encoder mid-stream without tearing down the
 *      stream; such requests are rejected as [State.REJECTED_UNSUPPORTED].
 *    - Mid-session AAC sample-rate or channel-count changes on active RTMP FLV
 *      connections are rejected as [State.REJECTED_UNSUPPORTED].
 * 4. **Bounded Rollback & Verified Restoration:**
 *    If candidate preparation fails, the active graph is untouched
 *    ([State.ABORTED_PREPARE_FAILED]) and the candidate is cleaned up once.
 *    If switching, applied readback, or downstream verification fails or
 *    expires, the coordinator invokes `rollbackToPrior()`, reads back the
 *    restored configuration (`readbackRestored()`), cleans up the candidate,
 *    and reports [State.ROLLBACK_UNVERIFIED] until downstream restoration is verified.
 *    Local configuration readback alone is not proof of restored delivery.
 */
internal class MediaGraphTransaction(
    val sessionId: Long,
    private val commandTimeoutMs: Long = 15_000L,
    private val verificationTimeoutMs: Long = 15_000L
) {
    enum class Architecture { DIRECT_DUAL_ENGINE, SHARED_ROOTENCODER }

    enum class Kind {
        VIDEO_PROFILE,
        VIDEO_BITRATE,
        VIDEO_PACING,
        AUDIO_INPUT_REPLACEMENT,
        AUDIO_FORMAT
    }

    enum class State {
        REQUESTED,
        PREPARED_CANDIDATE,
        SWITCHED_AWAITING_DOWNSTREAM,
        COMMITTED_DOWNSTREAM_VERIFIED,
        ROLLED_BACK_VERIFIED,
        ROLLBACK_UNVERIFIED,
        ABORTED_PREPARE_FAILED,
        REJECTED_CONSTRAINTS,
        REJECTED_UNSUPPORTED,
        SUPERSEDED_OR_EXPIRED
    }

    data class Spec(
        val groupId: String,
        val width: Int,
        val height: Int,
        val fps: Int,
        val bitrateBps: Int,
        val videoCodec: String = "H264",
        val encoderName: String = "",
        val audioSampleRate: Int = 48_000,
        val audioStereo: Boolean = true,
        val audioBitrateBps: Int = 128_000,
        val audioInputGeneration: Long = 1L,
        val destinationIds: Set<String>
    ) {
        val isLandscape: Boolean get() = width > height
    }

    data class Constraints(
        val architecture: Architecture,
        val manualCeilingBps: Int,
        val minBitrateBps: Int = 300_000,
        val manualCeilingFps: Int,
        val preserveOrientation: Boolean = true
    )

    data class Fence(
        val sessionId: Long,
        val groupGeneration: Long,
        val captureGeneration: Long,
        val memberGenerations: Map<String, Long>
    )

    data class Record(
        val transactionId: Long,
        val groupId: String,
        val kind: Kind,
        val currentSpec: Spec,
        val requestedSpec: Spec,
        val appliedReadback: Spec? = null,
        val restoredReadback: Spec? = null,
        /** Restoration command and ownership checks succeeded; not downstream proof. */
        val rollbackLocallyRestored: Boolean = false,
        val state: State,
        val reason: String,
        val startedAtMs: Long,
        val switchedAtMs: Long? = null,
        val completedAtMs: Long? = null,
        val verificationDeadlineMs: Long? = null,
        val verifiedDestinations: Set<String> = emptySet(),
        val requiredDestinations: Set<String> = requestedSpec.destinationIds,
        val fence: Fence
    ) {
        val id: Long get() = transactionId

        val isTerminal: Boolean
            get() = state != State.REQUESTED &&
                state != State.PREPARED_CANDIDATE &&
                state != State.SWITCHED_AWAITING_DOWNSTREAM
    }

    interface Hooks<C> {
        fun currentFence(): Fence?
        fun prepareCandidate(requested: Spec): C?
        fun switchToCandidate(candidate: C, requested: Spec): Boolean
        fun readbackApplied(): Spec?
        fun commitCandidate(candidate: C) {}
        fun rollbackToPrior(prior: Spec, candidate: C?): Boolean
        fun readbackRestored(): Spec?
        fun cleanupCandidate(candidate: C?) {}
    }

    private inner class ActiveTransaction<C>(
        var record: Record,
        val candidate: C,
        val hooks: Hooks<C>,
        var candidateCleanedUp: Boolean = false,
        var priorRetired: Boolean = false
    ) {
        fun cleanupCandidateOnce() {
            if (candidateCleanedUp) return
            candidateCleanedUp = true
            try { hooks.cleanupCandidate(candidate) } catch (_: Throwable) { }
        }

        fun commitPriorOnce() {
            if (priorRetired) return
            priorRetired = true
            try { hooks.commitCandidate(candidate) } catch (_: Throwable) { }
        }
    }

    private var nextTransactionId = 1L
    private var retired = false
    private val inFlightGroups = HashSet<String>()
    private val active = LinkedHashMap<String, ActiveTransaction<*>>()
    private val latestByGroup = LinkedHashMap<String, Record>()
    private val history = ArrayDeque<Record>()

    @Synchronized
    fun retire(nowMs: Long) {
        if (retired) return
        retired = true
        val pending = active.values.toList()
        active.clear()
        inFlightGroups.clear()
        for (entry in pending) {
            @Suppress("UNCHECKED_CAST")
            val typed = entry as ActiveTransaction<Any?>
            val rolledBack = try {
                typed.hooks.rollbackToPrior(typed.record.currentSpec, typed.candidate)
            } catch (_: Throwable) {
                false
            }
            val restoredSpec = try { typed.hooks.readbackRestored() } catch (_: Throwable) { null }
            typed.cleanupCandidateOnce()
            val localRestored = rolledBack && restoredSpec == typed.record.currentSpec
            val finalRecord = typed.record.copy(
                restoredReadback = restoredSpec,
                state = State.ROLLBACK_UNVERIFIED,
                reason = if (localRestored) "Session retired; prior configuration read back locally, downstream restoration unverified"
                else "Session retired during verification; prior configuration restoration unverified",
                completedAtMs = nowMs.coerceAtLeast(typed.record.startedAtMs)
            )
            recordOutcome(finalRecord)
        }
    }

    @Synchronized
    fun snapshot(): Map<String, Record> = LinkedHashMap(latestByGroup)

    @Synchronized
    fun historySnapshot(): List<Record> = history.toList()

    @Synchronized
    fun hasUncertainRollback(groupId: String): Boolean =
        latestByGroup[groupId]?.state == State.ROLLBACK_UNVERIFIED

    @Synchronized
    fun isAwaitingDownstream(groupId: String): Boolean =
        active[groupId]?.record?.state == State.SWITCHED_AWAITING_DOWNSTREAM

    private fun recordOutcome(record: Record) {
        latestByGroup[record.groupId] = record
        history.addLast(record)
        while (history.size > MAX_HISTORY) history.removeFirst()
    }

    private fun validateRequest(
        kind: Kind,
        current: Spec,
        requested: Spec,
        constraints: Constraints
    ): Pair<State, String>? {
        if (current.groupId.isBlank() || current.groupId != requested.groupId) {
            return State.REJECTED_CONSTRAINTS to "Mismatched or blank group identity"
        }
        if (current.destinationIds.isEmpty() || current.destinationIds.any { it.isBlank() } ||
            requested.destinationIds != current.destinationIds
        ) {
            return State.REJECTED_CONSTRAINTS to "Transaction cannot add, remove or alter selected destinations"
        }
        if (requested.width <= 0 || requested.height <= 0 || requested.fps !in 1..120 || requested.bitrateBps <= 0) {
            return State.REJECTED_CONSTRAINTS to "Invalid target dimensions, frame rate or bitrate"
        }
        if (constraints.preserveOrientation && current.isLandscape != requested.isLandscape) {
            return State.REJECTED_CONSTRAINTS to "Transaction cannot change stream orientation (${current.width}x${current.height} -> ${requested.width}x${requested.height})"
        }
        if (requested.bitrateBps > constraints.manualCeilingBps) {
            return State.REJECTED_CONSTRAINTS to "Requested bitrate ${requested.bitrateBps} exceeds manual ceiling ${constraints.manualCeilingBps}"
        }
        if (requested.bitrateBps < constraints.minBitrateBps) {
            return State.REJECTED_CONSTRAINTS to "Requested bitrate ${requested.bitrateBps} is below profile minimum ${constraints.minBitrateBps}"
        }
        if (requested.fps > constraints.manualCeilingFps) {
            return State.REJECTED_CONSTRAINTS to "Requested FPS ${requested.fps} exceeds manual ceiling ${constraints.manualCeilingFps}"
        }
        if (requested.videoCodec != "H264") {
            return State.REJECTED_UNSUPPORTED to "Live codec switch to ${requested.videoCodec} is not supported on active H.264 RTMP streams"
        }
        if (kind == Kind.AUDIO_FORMAT ||
            requested.audioSampleRate != current.audioSampleRate ||
            requested.audioStereo != current.audioStereo ||
            requested.audioBitrateBps != current.audioBitrateBps
        ) {
            return State.REJECTED_UNSUPPORTED to "Live AAC sample-rate, channel-count or bitrate reconfiguration is not supported on active RTMP FLV streams"
        }
        if (constraints.architecture == Architecture.SHARED_ROOTENCODER && kind == Kind.VIDEO_PROFILE) {
            if (requested.width != current.width || requested.height != current.height) {
                return State.REJECTED_UNSUPPORTED to "Shared RootEncoder path does not support live resolution replacement without restarting stream"
            }
            if (requested.encoderName.isNotBlank() && requested.encoderName != current.encoderName) {
                return State.REJECTED_UNSUPPORTED to "Shared RootEncoder path does not support named encoder replacement"
            }
        }
        return null
    }

    /**
     * Execute prepare -> generation-fenced switch -> applied readback for [groupId].
     * Re-entrant or overlapping transactions on the same group are rejected.
     * Unrelated encoder groups remain completely independent.
     */
    @Synchronized
    fun <C> execute(
        nowMs: Long,
        kind: Kind,
        current: Spec,
        requested: Spec,
        constraints: Constraints,
        clock: () -> Long = { nowMs },
        hooks: Hooks<C>
    ): Record {
        val txId = nextTransactionId++
        val initialFence = try { hooks.currentFence() } catch (_: Throwable) { null }
            ?: Fence(sessionId, -1L, -1L, emptyMap())
        if (retired || nowMs < 0) {
            return Record(
                transactionId = txId,
                groupId = requested.groupId,
                kind = kind,
                currentSpec = current,
                requestedSpec = requested,
                state = State.SUPERSEDED_OR_EXPIRED,
                reason = "Session retired or invalid timestamp",
                startedAtMs = nowMs.coerceAtLeast(0L),
                completedAtMs = nowMs.coerceAtLeast(0L),
                fence = initialFence
            ).also { recordOutcome(it) }
        }
        // A local rollback readback does not establish downstream recovery. Do not
        // let a newer request overwrite that uncertainty or touch the media graph.
        latestByGroup[requested.groupId]?.takeIf { it.state == State.ROLLBACK_UNVERIFIED }?.let { return it }
        if (requested.groupId in inFlightGroups || active.containsKey(requested.groupId)) {
            return Record(
                transactionId = txId,
                groupId = requested.groupId,
                kind = kind,
                currentSpec = current,
                requestedSpec = requested,
                state = State.REJECTED_CONSTRAINTS,
                reason = "Another transaction is already active or in flight for group ${requested.groupId}",
                startedAtMs = nowMs,
                completedAtMs = nowMs,
                fence = initialFence
            ).also { recordOutcome(it) }
        }
        validateRequest(kind, current, requested, constraints)?.let { (rejectionState, reason) ->
            return Record(
                transactionId = txId,
                groupId = requested.groupId,
                kind = kind,
                currentSpec = current,
                requestedSpec = requested,
                state = rejectionState,
                reason = reason,
                startedAtMs = nowMs,
                completedAtMs = nowMs,
                fence = initialFence
            ).also { recordOutcome(it) }
        }
        if (initialFence.sessionId != sessionId || initialFence.groupGeneration <= 0L ||
            initialFence.captureGeneration <= 0L ||
            initialFence.memberGenerations.keys != current.destinationIds ||
            initialFence.memberGenerations.values.any { it <= 0L }
        ) {
            return Record(
                transactionId = txId,
                groupId = requested.groupId,
                kind = kind,
                currentSpec = current,
                requestedSpec = requested,
                state = State.SUPERSEDED_OR_EXPIRED,
                reason = "Owner, capture or destination generation fence invalid before preparation",
                startedAtMs = nowMs,
                completedAtMs = nowMs,
                fence = initialFence
            ).also { recordOutcome(it) }
        }

        inFlightGroups.add(requested.groupId)
        var preparedCandidate: C? = null
        var cleanedUp = false
        fun cleanupOnce() {
            if (cleanedUp) return
            cleanedUp = true
            try { hooks.cleanupCandidate(preparedCandidate) } catch (_: Throwable) { }
        }
        try {
            preparedCandidate = try {
                hooks.prepareCandidate(requested)
            } catch (_: Throwable) {
                null
            }
            val afterPrepareMs = clock()
            if (preparedCandidate == null) {
                cleanupOnce()
                return Record(
                    transactionId = txId,
                    groupId = requested.groupId,
                    kind = kind,
                    currentSpec = current,
                    requestedSpec = requested,
                    state = State.ABORTED_PREPARE_FAILED,
                    reason = "Candidate preparation failed; prior configuration retained untouched",
                    startedAtMs = nowMs,
                    completedAtMs = afterPrepareMs.coerceAtLeast(nowMs),
                    fence = initialFence
                ).also { recordOutcome(it) }
            }

            val postPrepareFence = try { hooks.currentFence() } catch (_: Throwable) { null }
            if (retired || afterPrepareMs < nowMs || afterPrepareMs - nowMs > commandTimeoutMs ||
                postPrepareFence != initialFence || active.containsKey(requested.groupId)
            ) {
                cleanupOnce()
                return Record(
                    transactionId = txId,
                    groupId = requested.groupId,
                    kind = kind,
                    currentSpec = current,
                    requestedSpec = requested,
                    state = State.SUPERSEDED_OR_EXPIRED,
                    reason = "Transaction expired or owner/destination generation changed during candidate preparation",
                    startedAtMs = nowMs,
                    completedAtMs = afterPrepareMs.coerceAtLeast(nowMs),
                    fence = initialFence
                ).also { recordOutcome(it) }
            }

            val switched = try {
                hooks.switchToCandidate(preparedCandidate, requested)
            } catch (_: Throwable) {
                false
            }
            val switchedAtMs = clock()
            val postSwitchFence = try { hooks.currentFence() } catch (_: Throwable) { null }
            val appliedSpec = if (switched) {
                try { hooks.readbackApplied() } catch (_: Throwable) { null }
            } else null
            val postSwitchFenceValid = postSwitchFence != null &&
                postSwitchFence.sessionId == initialFence.sessionId &&
                postSwitchFence.captureGeneration == initialFence.captureGeneration &&
                postSwitchFence.memberGenerations == initialFence.memberGenerations &&
                postSwitchFence.groupGeneration >= initialFence.groupGeneration
            val switchValid = switched && !retired && switchedAtMs >= afterPrepareMs &&
                switchedAtMs - nowMs <= commandTimeoutMs &&
                postSwitchFenceValid && appliedSpec == requested

            if (!switchValid) {
                val rolledBack = try {
                    hooks.rollbackToPrior(current, preparedCandidate)
                } catch (_: Throwable) {
                    false
                }
                val restoredSpec = try { hooks.readbackRestored() } catch (_: Throwable) { null }
                val postRestoreFence = try { hooks.currentFence() } catch (_: Throwable) { null }
                val restoreFenceValid = postRestoreFence != null &&
                    postRestoreFence.sessionId == initialFence.sessionId &&
                    postRestoreFence.captureGeneration == initialFence.captureGeneration &&
                    postRestoreFence.memberGenerations == initialFence.memberGenerations &&
                    postRestoreFence.groupGeneration >= initialFence.groupGeneration
                cleanupOnce()
                val localRestored = rolledBack && restoredSpec == current && restoreFenceValid
                val completedAt = clock().coerceAtLeast(nowMs)
                return Record(
                    transactionId = txId,
                    groupId = requested.groupId,
                    kind = kind,
                    currentSpec = current,
                    requestedSpec = requested,
                    appliedReadback = appliedSpec,
                    restoredReadback = restoredSpec,
                    rollbackLocallyRestored = localRestored,
                    state = State.ROLLBACK_UNVERIFIED,
                    reason = if (localRestored) {
                        "Candidate switch or applied readback failed; prior configuration read back locally, downstream restoration unverified"
                    } else {
                        "Candidate switch failed and prior configuration restoration could not be verified"
                    },
                    startedAtMs = nowMs,
                    switchedAtMs = switchedAtMs.coerceAtLeast(nowMs),
                    completedAtMs = completedAt,
                    fence = postRestoreFence ?: initialFence
                ).also { recordOutcome(it) }
            }

            val record = Record(
                transactionId = txId,
                groupId = requested.groupId,
                kind = kind,
                currentSpec = current,
                requestedSpec = requested,
                appliedReadback = appliedSpec,
                state = State.SWITCHED_AWAITING_DOWNSTREAM,
                reason = "Candidate switched and local configuration read back; awaiting post-switch codec and per-destination media verification",
                startedAtMs = nowMs,
                switchedAtMs = switchedAtMs,
                verificationDeadlineMs = switchedAtMs + verificationTimeoutMs,
                requiredDestinations = requested.destinationIds,
                fence = checkNotNull(postSwitchFence)
            )
            active[requested.groupId] = ActiveTransaction(record, preparedCandidate, hooks)
            recordOutcome(record)
            return record
        } finally {
            inFlightGroups.remove(requested.groupId)
        }
    }

    /**
     * Evaluate post-switch codec consistency and per-destination media lineage
     * for an active [State.SWITCHED_AWAITING_DOWNSTREAM] transaction.
     *
     * @param nonTerminalDestinations active non-terminal destination IDs in the group.
     * @param verifiedDestinations destinations that have verified post-switch
     *   current-generation video lineage (and audio when required) strictly
     *   after `switchedAtMs`.
     * @param codecConsistent true when post-switch codec output window is
     *   consistent with the target configuration.
     * @param codecContradicted true when post-switch codec output violates the
     *   target band or fails.
     */
    @Synchronized
    fun observeDownstream(
        groupId: String,
        nowMs: Long,
        nonTerminalDestinations: Set<String>,
        verifiedDestinations: Set<String>,
        codecConsistent: Boolean,
        codecContradicted: Boolean = false
    ): Record? {
        @Suppress("UNCHECKED_CAST")
        val entry = active[groupId] as? ActiveTransaction<Any?> ?: return latestByGroup[groupId]
        val currentRecord = entry.record
        val switchedAt = checkNotNull(currentRecord.switchedAtMs)
        val deadline = checkNotNull(currentRecord.verificationDeadlineMs)
        val liveFence = try { entry.hooks.currentFence() } catch (_: Throwable) { null }
        val appliedNow = try { entry.hooks.readbackApplied() } catch (_: Throwable) { null }

        val fenceChanged = retired || nowMs < switchedAt || liveFence == null ||
            liveFence.sessionId != currentRecord.fence.sessionId ||
            liveFence.groupGeneration != currentRecord.fence.groupGeneration ||
            liveFence.captureGeneration != currentRecord.fence.captureGeneration ||
            nonTerminalDestinations.isEmpty() ||
            currentRecord.requiredDestinations != nonTerminalDestinations ||
            liveFence.memberGenerations.keys != currentRecord.requiredDestinations ||
            nonTerminalDestinations.any { id ->
                liveFence.memberGenerations[id] == null ||
                    liveFence.memberGenerations[id] != currentRecord.fence.memberGenerations[id]
            } ||
            appliedNow != currentRecord.requestedSpec

        // A member that was healthy on a previous tick may have stalled since.
        // Only one current observation can qualify all members together; never
        // combine old lineage with a different member's later fresh lineage.
        val mergedVerified = verifiedDestinations.intersect(nonTerminalDestinations)
        val allDestinationsVerified = nonTerminalDestinations.all { it in mergedVerified }

        if (!fenceChanged && !codecContradicted && allDestinationsVerified && codecConsistent && nowMs <= deadline) {
            active.remove(groupId)
            entry.commitPriorOnce()
            val committed = currentRecord.copy(
                state = State.COMMITTED_DOWNSTREAM_VERIFIED,
                reason = "Post-switch codec output and all active destination media lineage verified locally; receiver playback remains external",
                completedAtMs = nowMs,
                verifiedDestinations = mergedVerified,
                requiredDestinations = nonTerminalDestinations
            )
            recordOutcome(committed)
            return committed
        }

        val timedOut = nowMs >= deadline
        if (fenceChanged || codecContradicted || timedOut) {
            active.remove(groupId)
            val rolledBack = try {
                entry.hooks.rollbackToPrior(currentRecord.currentSpec, entry.candidate)
            } catch (_: Throwable) {
                false
            }
            val restoredSpec = try { entry.hooks.readbackRestored() } catch (_: Throwable) { null }
            val restoreFence = try { entry.hooks.currentFence() } catch (_: Throwable) { null }
            entry.cleanupCandidateOnce()
            val localRestored = rolledBack && restoredSpec == currentRecord.currentSpec &&
                restoreFence != null && restoreFence.sessionId == sessionId && restoreFence.groupGeneration > 0L &&
                restoreFence.captureGeneration > 0L && restoreFence.memberGenerations.keys == currentRecord.currentSpec.destinationIds &&
                restoreFence.memberGenerations.values.all { it > 0L }
            val cause = when {
                fenceChanged -> "Owner, capture or destination generation changed before verification"
                codecContradicted -> "Post-switch codec output contradicted target"
                else -> "Post-switch downstream media verification timed out"
            }
            val finished = currentRecord.copy(
                restoredReadback = restoredSpec,
                rollbackLocallyRestored = localRestored,
                fence = restoreFence ?: currentRecord.fence,
                state = State.ROLLBACK_UNVERIFIED,
                reason = if (localRestored) "$cause; prior configuration read back locally, downstream restoration unverified"
                else "$cause; prior configuration restoration could not be verified",
                completedAtMs = nowMs.coerceAtLeast(switchedAt),
                verifiedDestinations = mergedVerified,
                requiredDestinations = nonTerminalDestinations
            )
            recordOutcome(finished)
            return finished
        }

        val updated = currentRecord.copy(
            verifiedDestinations = mergedVerified,
            requiredDestinations = nonTerminalDestinations
        )
        entry.record = updated
        latestByGroup[groupId] = updated
        return updated
    }

    /** A reconnect or capture reattachment can change lineage after restoration.
     * Rebase only the transport/capture fence, never the codec generation or
     * selected membership. All previous evidence must then be discarded. */
    @Synchronized
    fun rebaseRollbackFence(groupId: String, nowMs: Long, liveFence: Fence?, liveSpec: Spec?): Record? {
        val record = latestByGroup[groupId] ?: return null
        if (retired || record.state != State.ROLLBACK_UNVERIFIED || !record.rollbackLocallyRestored ||
            liveSpec != record.currentSpec || liveFence == null || liveFence.sessionId != sessionId ||
            liveFence.groupGeneration != record.fence.groupGeneration || liveFence.captureGeneration <= 0L ||
            liveFence.memberGenerations.keys != record.currentSpec.destinationIds ||
            liveFence.memberGenerations.values.any { it <= 0L } ||
            nowMs < (record.completedAtMs ?: return record)) return record
        if (liveFence == record.fence) return record
        val rebased = record.copy(fence = liveFence, completedAtMs = nowMs, verifiedDestinations = emptySet(),
            reason = "Restoration ownership changed; fresh codec and destination lineage must be requalified")
        recordOutcome(rebased)
        return rebased
    }

    /** A prior rollback remains blocked until fresh local codec output and every
     * selected destination's video and required audio lineage are observed in
     * the same ownership fence. This is not receiver playback verification. */
    @Synchronized
    fun requalifyRollback(groupId: String, nowMs: Long, evidenceStartedAtMs: Long,
        liveFence: Fence?, liveSpec: Spec?, freshDestinations: Set<String>, codecConsistent: Boolean): Record? {
        val record = latestByGroup[groupId] ?: return null
        if (retired || record.state != State.ROLLBACK_UNVERIFIED || !record.rollbackLocallyRestored ||
            record.restoredReadback != record.currentSpec || liveSpec != record.currentSpec ||
            liveFence == null || liveFence != record.fence || liveFence.sessionId != sessionId ||
            liveFence.memberGenerations.keys != record.currentSpec.destinationIds ||
            record.currentSpec.destinationIds.isEmpty() || freshDestinations != record.currentSpec.destinationIds ||
            !codecConsistent || evidenceStartedAtMs < (record.completedAtMs ?: return record) ||
            nowMs < evidenceStartedAtMs) return record
        val qualified = record.copy(state = State.ROLLED_BACK_VERIFIED,
            reason = "Restored codec output and all destination video/required audio lineage requalified locally; receiver playback remains unverified",
            completedAtMs = nowMs, verifiedDestinations = freshDestinations,
            requiredDestinations = record.currentSpec.destinationIds)
        recordOutcome(qualified)
        return qualified
    }

    companion object {
        private const val MAX_HISTORY = 32
    }
}
