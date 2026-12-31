package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile

/**
 * Bounded, generation-fenced production recovery coordination for one encoder group.
 *
 * This controller is deliberately NOT a second Smart Auto or a second thermal governor.
 * It answers exactly three bounded questions:
 * 1. Is the current encoder producing (real windows, real counters) — via [monitor]?
 * 2. May a bounded safe-alternative recovery be attempted, and where does it stop —
 *    via [monitor.decideRecovery] with bounded attempts/cooldown and a strict "never
 *    above the failed rung" candidate constraint?
 * 3. What is the last transactionally verified configuration ([knownGood]) — the only
 *    configuration we are willing to call safe?
 *
 * All decisions are pure, bounded, non-blocking and generation-fenced: the render owner
 * feeds real windows, captures a plan, and hands the plan to its transactional switch-over
 * path. The controller never swaps codecs itself, never retries a transport/network/auth/
 * capture/thermal failure, never raises the configuration, and it never refreshes codec
 * evidence per frame.
 */
internal class EncoderRecoveryController(
    val groupId: String,
    val portrait: Boolean,
    private val maxAttempts: Int = 3,
    private val minCooldownMs: Long = 10_000L
) {
    // --- real-production evidence -----------------------------------------
    val monitor = EncoderHealthMonitor(maxAttempts, minCooldownMs)
    val ledger = RuntimeEvidenceLedger()

    /** One pending replacement: the transaction is in flight and owns the group. */
    private data class PendingPlan(val targetKey: String, val requested: DestinationProfile, val generationAtPlan: Long, val attempt: Int, val transactionId: Long = -1L)

    @Volatile private var pending: PendingPlan? = null

    /** Documented last-verified-good configuration; advanced only by a verified commit. */
    @Volatile var knownGoodProfile: DestinationProfile? = null; private set

    /** Bounded, session-scoped log of the last refusal for the status card. */
    @Volatile var lastRefusal: String? = null; private set

    /** Number of attempts this controller has recorded (monitor-owned; mirrored for callers). */
    fun attemptsUsed(): Int = monitor.attemptsUsed()

    /** Record that a replacement was committed and verified. */
    fun markKnownGood(profile: DestinationProfile?) {
        if (profile != null) knownGoodProfile = profile
    }

    /** The replacement for [targetKey] is in flight; the group is now owned by it. */
    fun markPending(requested: DestinationProfile, generationAtPlan: Long, attempt: Int, transactionId: Long = -1L) {
        pending = PendingPlan(
            DeviceCapabilityQualification.configKey(
                requested.dimensions().first, requested.dimensions().second,
                com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules.snapFps(requested.fps)
            ), requested, generationAtPlan, attempt, transactionId
        )
    }

    /** Set the transaction id of the pending plan once the transaction is submitted.
     * A transaction never stamps itself retroactively; the plan stays fenced to the
     * exact in-flight transaction so a terminal record cannot be mistaken for it. */
    fun setPendingTransactionId(transactionId: Long) {
        val p = pending ?: return
        if (p.transactionId == transactionId) return
        pending = p.copy(transactionId = transactionId)
    }

    /** The transaction id of the pending plan, or null. */
    fun pendingTransactionId(): Long? = pending?.transactionId?.takeIf { it >= 0L }

    fun pendingRequested(): DestinationProfile? = pending?.requested

    /** Clear only the pending-replacement marker; the monitor attempt record survives. */
    fun clearPending() { pending = null }

    fun isPending(): Boolean = pending != null

    fun pendingTargetKey(): String? = pending?.targetKey

    /** Feed one real encoded-frame window into the monitor and the ledger. */
    fun noteWindow(
        nowMs: Long,
        configKey: String,
        targetFps: Int,
        windowMs: Long,
        framesEncoded: Long,
        stalls: Int,
        initFailures: Int,
        drainErrors: Int,
        outputFormatChanges: Int,
        codecGeneration: Long
    ): HealthObservation? {
        if (nowMs < 0 || codecGeneration <= 0L) return null
        ledger.noteWindow(configKey, targetFps, windowMs, framesEncoded, stalls, nowMs, codecGeneration)
        return monitor.observe(
            EncoderHealthSample(nowMs, targetFps, windowMs, framesEncoded, stalls, drainErrors, outputFormatChanges, initFailures)
        )
    }

    /**
     * Evaluate the current health state against the evidence stack.
     *
     * Returns the [RecoveryDecision] from the monitor, or null when recovery cannot
     * start right now: a replacement is already pending, the status does not warrant
     * recovery, and no decision has ever been made. A refusal is surfaced once per
     * observation wave as [lastRefusal] for the status card.
     */
    fun evaluate(
        nowMs: Long,
        failedQuality: String,
        failedFps: Int,
        evidence: DeviceEncoderEvidence,
        excludedKeys: Set<String> = emptySet(),
        encoderName: String? = null,
        iframeSeconds: Int = EncoderConfig.DEFAULT_IFRAME_SECONDS
    ): RecoveryDecision? {
        if (pending != null) return null
        val decision = monitor.decideRecovery(
            failedQuality, failedFps, portrait, evidence,
            ledger.runtimeMap(), ledger.sustainedMap(), excludedKeys, nowMs,
            encoderName, iframeSeconds
        )
        if (decision.plan == null) {
            if (decision.reason.isNotBlank()) {
                if (lastRefusal != decision.reason) lastRefusal = decision.reason
            }
            return null
        }
        // Honest layering: the engine never attempts a replacement whose candidate
        // is unverified or untested — no verified alternatives exist on this evidence,
        // so the plan must be treated as a refusal, not a fit. Everything above ADVERTISED
        // is an honestly-labeled candidate (SUSTAINED / RUNTIME_PROVEN / INIT_VERIFIED / ADVERTISED).
        val tier = decision.plan.tier
        if (tier == QualificationTier.UNKNOWN || tier == QualificationTier.NOT_TESTED) {
            val honest = "No verified safe alternative exists on this evidence; " +
                "never treat this as a verified configuration. ${decision.plan.reason}"
            if (lastRefusal != honest) lastRefusal = honest
            return null
        }
        return decision
    }

    /** Called when a submitted replacement completes (committed or rolled back). */
    fun recordAttempt(nowMs: Long): Int {
        pending = null
        return monitor.recordRecoveryAttempt(nowMs)
    }

    /** Pending-plan fence check: a transaction plan fenced at capture-submit time. */
    fun isPendingGenerationStale(expectedGeneration: Long): Boolean {
        val p = pending ?: return false
        return p.generationAtPlan >= 0L && p.generationAtPlan != expectedGeneration
    }

    /** Session change: reset every bounded state so no previous session leaks in. */
    fun reset() {
        monitor.reset()
        ledger.invalidate()
        pending = null
        knownGoodProfile = null
        lastRefusal = null
    }
}
