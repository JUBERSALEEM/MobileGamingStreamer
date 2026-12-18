package com.jubersaleem.mobilegamingstreamer.capture

import java.util.LinkedHashMap

/**
 * Bounded, session-scoped record of real MediaCodec configure/start outcomes.
 *
 * A result is tied to both the active session generation and the exact attempt
 * token that began it. Retiring or replacing a session fences late completions.
 * Attempts for the same configuration may overlap across output pipelines; a
 * failure observed while another same-configuration attempt is active is
 * recorded as UNKNOWN, never as a false global capability denial. A later
 * success is positive evidence and can never be downgraded by a sibling failure.
 *
 * Pure Kotlin so concurrency, stale-token and bound behavior is JVM-testable.
 */
class EncoderInitResultLedger(
    private val maxConfigurations: Int = MAX_CONFIGURATIONS
) {
    init {
        require(maxConfigurations > 0)
    }

    class AttemptToken internal constructor(
        internal val sessionId: Long,
        internal val sessionGeneration: Long,
        internal val attemptId: Long,
        val configKey: String
    )

    private class PendingAttempt(
        val token: AttemptToken,
        var overlapped: Boolean
    )

    private val results = LinkedHashMap<String, CapabilityState>()
    private val pending = LinkedHashMap<String, LinkedHashMap<Long, PendingAttempt>>()
    private var activeSessionId: Long? = null
    private var sessionGeneration = 0L
    private var nextAttemptId = 1L

    /** Start one evidence epoch. Reaffirming the active ID is idempotent. */
    @Synchronized
    fun beginSession(sessionId: Long) {
        if (activeSessionId == sessionId) return
        activeSessionId = sessionId
        sessionGeneration = nextGeneration(sessionGeneration)
        results.clear()
        pending.clear()
    }

    /** Retire only the matching session; keep its completed snapshot readable. */
    @Synchronized
    fun retireSession(sessionId: Long): Boolean {
        if (activeSessionId != sessionId) return false
        activeSessionId = null
        pending.clear()
        return true
    }

    /** Reserve one exact width/height/FPS init attempt, or return null when stale/invalid/full. */
    @Synchronized
    fun beginAttempt(
        sessionId: Long,
        width: Int,
        height: Int,
        fps: Int
    ): AttemptToken? {
        if (activeSessionId != sessionId || width <= 0 || height <= 0 || fps <= 0 ||
            pendingAttemptCount() >= MAX_PENDING_ATTEMPTS) return null
        val key = configKey(width, height, fps)
        if (!ensureCapacityFor(key)) return null
        val sameConfig = pending.getOrPut(key) { LinkedHashMap() }
        val isOverlapping = sameConfig.isNotEmpty()
        if (isOverlapping) sameConfig.values.forEach { it.overlapped = true }
        val token = AttemptToken(sessionId, sessionGeneration, nextAttemptId(), key)
        sameConfig[token.attemptId] = PendingAttempt(token, isOverlapping)
        return token
    }

    /** Complete exactly one issued token. Duplicate, stale and forged tokens are ignored. */
    @Synchronized
    fun complete(token: AttemptToken?, state: CapabilityState): Boolean {
        if (!isCurrent(token) ||
            state != CapabilityState.SUPPORTED && state != CapabilityState.UNSUPPORTED &&
            state != CapabilityState.UNKNOWN) return false
        token ?: return false
        val attempts = pending[token.configKey] ?: return false
        val attempt = attempts[token.attemptId] ?: return false
        if (attempt.token !== token) return false
        attempts.remove(token.attemptId)

        val previous = results[token.configKey]
        val resolved = when {
            previous == CapabilityState.SUPPORTED -> CapabilityState.SUPPORTED
            state == CapabilityState.SUPPORTED -> CapabilityState.SUPPORTED
            previous == CapabilityState.UNSUPPORTED && state == CapabilityState.UNKNOWN -> CapabilityState.UNSUPPORTED
            state == CapabilityState.UNKNOWN -> CapabilityState.UNKNOWN
            attempt.overlapped || attempts.isNotEmpty() -> CapabilityState.UNKNOWN
            else -> CapabilityState.UNSUPPORTED
        }
        results[token.configKey] = resolved
        if (attempts.isEmpty()) pending.remove(token.configKey)
        return true
    }

    /** Abandon a token when no configure/start verdict was obtained. */
    @Synchronized
    fun cancel(token: AttemptToken?): Boolean {
        if (!isCurrent(token)) return false
        token ?: return false
        val attempts = pending[token.configKey] ?: return false
        val attempt = attempts[token.attemptId] ?: return false
        if (attempt.token !== token) return false
        attempts.remove(token.attemptId)
        if (attempts.isEmpty()) pending.remove(token.configKey)
        return true
    }

    /** Immutable ordered copy for encoder-evidence snapshots. */
    @Synchronized
    fun snapshot(): Map<String, CapabilityState> = LinkedHashMap(results)

    @Synchronized
    fun activeAttemptCount(configKey: String): Int = pending[configKey]?.size ?: 0

    @Synchronized
    fun currentSessionId(): Long? = activeSessionId

    private fun isCurrent(token: AttemptToken?): Boolean = token != null &&
        activeSessionId == token.sessionId && sessionGeneration == token.sessionGeneration

    private fun ensureCapacityFor(key: String): Boolean {
        if (key in results || key in pending || configurationCount() < maxConfigurations) return true
        // Keep positive evidence intact. Evict the oldest completed negative or
        // unknown row; if every slot contains positive/in-flight evidence, stop
        // recording new configurations rather than losing a stronger result.
        val evict = results.keys.firstOrNull { candidate ->
            candidate !in pending && results[candidate] != CapabilityState.SUPPORTED
        } ?: return false
        results.remove(evict)
        return configurationCount() < maxConfigurations
    }

    private fun configurationCount(): Int =
        (results.keys + pending.keys).toSet().size

    private fun pendingAttemptCount(): Int = pending.values.sumOf { it.size }

    private fun nextAttemptId(): Long {
        val issued = nextAttemptId
        nextAttemptId = nextGeneration(issued)
        return issued
    }

    private fun configKey(width: Int, height: Int, fps: Int): String = "${width}x${height}@${fps}"

    private fun nextGeneration(value: Long): Long =
        if (value == Long.MAX_VALUE) 1L else value + 1L

    companion object {
        const val MAX_CONFIGURATIONS = 128
        const val MAX_PENDING_ATTEMPTS = 128
    }
}
