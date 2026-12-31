package com.jubersaleem.mobilegamingstreamer.capture

import java.net.URLEncoder
import java.util.LinkedHashMap

/**
 * Canonical, bounded identity for a MediaCodec configure/start request. The
 * width/height/rate live in the ledger key; this suffix captures the other
 * format fields that can change whether configure/start succeeds.
 *
 * This is deliberately pure Kotlin so evidence matching is covered by the
 * JVM harness. Keep FORMAT_VERSION in sync with the MediaFormat fields set by
 * H264SurfaceEncoder and OutputPipeline.
 */
object EncoderInitConfigurationContext {
    const val FORMAT_VERSION = "surface-avc-vbr-rotation0-v1"
    const val MAX_CONTEXT_CHARS = 512

    /** A deterministic per-codec MediaFormat context; it contains no endpoint data. */
    fun forEncoder(codecName: String, bitrateBps: Int, iframeSeconds: Int): String? {
        if (codecName.isBlank() || codecName.length > 256 || codecName.any { it.isISOControl() } ||
            bitrateBps <= 0 || iframeSeconds !in 1..4) return null
        val encodedName = try { URLEncoder.encode(codecName, "UTF-8") } catch (_: Exception) { return null }
        return "$FORMAT_VERSION;codec=$encodedName;bitrate=$bitrateBps;iframe=$iframeSeconds"
            .takeIf { it.length <= MAX_CONTEXT_CHARS }
    }

    /** Build the exact key used both when recording and when qualifying evidence. */
    fun evidenceKey(
        width: Int,
        height: Int,
        fps: Int,
        codecName: String,
        bitrateBps: Int,
        iframeSeconds: Int
    ): String? {
        if (width <= 0 || height <= 0 || fps <= 0) return null
        val context = forEncoder(codecName, bitrateBps, iframeSeconds) ?: return null
        return "${width}x${height}@$fps|$context"
    }
}

/**
 * Bounded, process-local record of real MediaCodec configure/start outcomes.
 *
 * Completed evidence survives capture-session restarts on the same device and
 * encoder inventory. A device/context change clears it; attempts are always
 * session-generation fenced. Each result is tied to dimensions, frame rate,
 * codec name, bitrate, I-frame interval and the surface-AVC format contract.
 *
 * Attempts for the same exact configuration may overlap across output
 * pipelines; a failure observed while another same-configuration attempt is
 * active is recorded as UNKNOWN, never as a false global capability denial.
 * A later success is positive evidence and can never be downgraded by a
 * sibling failure.
 *
 * Pure Kotlin so owner concurrency, generations, capacity and stale-token
 * behavior are JVM-testable.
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
    private var deviceContext: String? = null

    /**
     * Start one evidence epoch. Reaffirming the active ID and context is
     * idempotent. A new owner fences all pending work but retains completed
     * process-local results when [context] is unchanged.
     */
    @Synchronized
    fun beginSession(sessionId: Long, context: String = DEFAULT_CONTEXT) {
        require(validContext(context))
        setDeviceContext(context)
        if (activeSessionId == sessionId) return
        activeSessionId = sessionId
        sessionGeneration = nextGeneration(sessionGeneration)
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

    /**
     * Reserve one exact width/height/FPS init attempt, optionally with a
     * MediaFormat context from [EncoderInitConfigurationContext]. Returns null
     * when stale, invalid, over-limit, or the ledger is full of stronger data.
     */
    @Synchronized
    fun beginAttempt(
        sessionId: Long,
        width: Int,
        height: Int,
        fps: Int,
        configurationContext: String = ""
    ): AttemptToken? {
        if (activeSessionId != sessionId || width <= 0 || height <= 0 || fps <= 0 ||
            !validContext(configurationContext) || pendingAttemptCount() >= MAX_PENDING_ATTEMPTS) return null
        val key = evidenceKey(width, height, fps, configurationContext)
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
    fun snapshot(context: String? = null): Map<String, CapabilityState> {
        if (context != null) {
            require(validContext(context))
            setDeviceContext(context)
        }
        return LinkedHashMap(results)
    }

    @Synchronized
    fun activeAttemptCount(configKey: String): Int = pending[configKey]?.size ?: 0

    @Synchronized
    fun activeAttemptCount(
        width: Int,
        height: Int,
        fps: Int,
        configurationContext: String = ""
    ): Int = pending[evidenceKey(width, height, fps, configurationContext)]?.size ?: 0

    @Synchronized
    fun currentSessionId(): Long? = activeSessionId

    @Synchronized
    fun currentDeviceContext(): String? = deviceContext

    private fun isCurrent(token: AttemptToken?): Boolean = token != null &&
        activeSessionId == token.sessionId && sessionGeneration == token.sessionGeneration

    /** Reset results and pending reservations only when the device context changes. */
    private fun setDeviceContext(next: String) {
        val previous = deviceContext
        if (previous == null) {
            deviceContext = next
        } else if (previous != next) {
            deviceContext = next
            results.clear()
            pending.clear()
            // A context change also invalidates tokens when the owner id did
            // not change (for example a refreshed codec inventory).
            sessionGeneration = nextGeneration(sessionGeneration)
        }
    }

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

    private fun evidenceKey(width: Int, height: Int, fps: Int, context: String): String =
        if (context.isEmpty()) "${width}x${height}@$fps" else "${width}x${height}@$fps|$context"

    private fun validContext(context: String): Boolean =
        context.length <= EncoderInitConfigurationContext.MAX_CONTEXT_CHARS &&
            context.none { it.isISOControl() }

    private fun nextAttemptId(): Long {
        val issued = nextAttemptId
        nextAttemptId = nextGeneration(issued)
        return issued
    }

    private fun nextGeneration(value: Long): Long =
        if (value == Long.MAX_VALUE) 1L else value + 1L

    companion object {
        const val MAX_CONFIGURATIONS = 128
        const val MAX_PENDING_ATTEMPTS = 128
        const val DEFAULT_CONTEXT = "legacy-device-context"
    }
}
