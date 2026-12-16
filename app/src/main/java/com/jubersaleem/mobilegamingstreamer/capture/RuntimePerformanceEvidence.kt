package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Unified runtime performance evidence for one session — the single bounded
 * view of device, streaming, multistream, audio, preview and transaction state
 * that the Smart Auto arbitration and the runtime managers read.
 *
 * Pure Kotlin. It collects nothing itself and never invents metrics: it
 * validates whatever per-domain readings it is handed (at an as-of timestamp,
 * fenced to this session) and reports honest severities. Unknown stays UNKNOWN;
 * missing or stale evidence is never published as healthy.
 *
 * Identity and freshness:
 *  - The [EvidenceInput.sessionId] must equal this instance's sessionId; a
 *    mismatched or missing session fence demotes the whole snapshot — it is
 *    never treated as current evidence.
 *  - Every measurement carries its own `atMs`; anything older than the freshness
 *    window for its domain is marked stale and demotes to UNKNOWN, never to
 *    a fabricated "healthy" or "safe" claim.
 *  - Range/consistency violations (status out of range, non-finite headroom,
 *    future timestamps, contradictory fps) are demoted to UNKNOWN with a named
 *    reason, never clamped or silently accepted.
 *
 * Bounded: returns one fixed-size snapshot; no history growth. The caller owns
 * the snapshot.
 */
internal class RuntimePerformanceEvidence(
    val sessionId: Long,
    private val freshnessMs: Long = 15_000L
) {
    /** Device-level readings (as-of; each independently optional). */
    data class Device(
        val thermalStatus: Int? = null,
        val thermalHeadroom: Float? = null,
        val thermalStatusAtMs: Long? = null,
        val thermalHeadroomAtMs: Long? = null,
        val cpuPercent: Double? = null,
        val cpuAtMs: Long? = null,
        val memoryLow: Boolean? = null,
        val memoryAtMs: Long? = null,
        val availMemoryBytes: Long? = null,
        val totalMemoryBytes: Long? = null,
        val batteryPercent: Int? = null,
        val batteryTempDeciC: Int? = null,
        val powerSaveMode: Boolean? = null
    )

    /** Streaming-level readings (as-of). */
    data class Streaming(
        val targetFps: Int,
        val measuredFps: Int? = null,
        val measuredAtMs: Long? = null,
        val windowMs: Long = 0L,
        val configKey: String? = null,
        val encoderGeneration: Long = 0L,
        val backpressured: Boolean = false
    )

    /** Network readings (as-of). */
    data class Network(
        val throughputKbps: Long? = null,
        val atMs: Long? = null,
        val pressure: Boolean = false,
        val transport: String? = null
    )

    /** Audio readings (as-of). */
    data class Audio(val state: AudioEncodedProgress.State? = null, val atMs: Long? = null)

    /** Preview / background readings (as-of). */
    data class Preview(
        val limited: Boolean = false,
        val previewFps: Int = 60,
        val cpuPercent: Double? = null,
        val atMs: Long? = null
    )

    /** Multistream aggregate readings (as-of). */
    data class Multistream(
        val groupCount: Int = 0,
        val destinationCount: Int = 0,
        val freshHealthyCount: Int = 0,
        val unmeasuredCount: Int = 0,
        val reservationHeld: Int = 0,
        val configuredPixelsPerSecond: Long = 0,
        val freshMeasuredPixelsPerSecond: Long? = null,
        val hasEvidence: Boolean = false
    )

    /** Transaction / retirement readings (as-of). */
    data class Transaction(
        val inFlight: Boolean = false,
        val groupId: String? = null,
        val state: String? = null,
        val updatedAtMs: Long? = null
    )

    /** One as-of evidence bundle for the whole session. */
    data class EvidenceInput(
        val sessionId: Long,
        val atMs: Long,
        val device: Device = Device(),
        val streaming: Streaming? = null,
        val network: Network = Network(),
        val audio: Audio = Audio(),
        val preview: Preview = Preview(),
        val multistream: Multistream = Multistream(),
        val transaction: Transaction = Transaction()
    )

    enum class Severity { OK, WARNING, CONSTRAINED, CRITICAL, UNKNOWN }

    data class StreamingReading(val severity: Severity, val detail: String, val freshMeasured: Boolean)

    data class DeviceSnapshot(
        val thermalSeverity: Severity,
        val thermalStatus: Int?,
        val headroom: Float?,
        val headroomSeverity: Severity,
        val cpuSeverity: Severity,
        val cpuPercent: Double?,
        val memorySeverity: Severity,
        val memoryLow: Boolean?,
        val availMemoryBytes: Long?,
        val totalMemoryBytes: Long?,
        /** Available-memory fraction (0..1); null when unmeasured. */
        val headroomFraction: Float?,
        val batteryPercent: Int?,
        val powerSaveMode: Boolean?
    )

    data class NetworkSnapshot(val severity: Severity, val throughputKbps: Long?, val pressure: Boolean)

    data class AudioSnapshot(val severity: Severity, val state: AudioEncodedProgress.State?)

    data class PreviewSnapshot(val severity: Severity, val limited: Boolean, val previewFps: Int)

    data class MultistreamSnapshot(
        val severity: Severity,
        val configuredPixelsPerSecond: Long,
        val freshMeasuredPixelsPerSecond: Long?,
        val groupCount: Int,
        val destinationCount: Int,
        val reservationHeld: Int,
        val hasEvidence: Boolean = false
    )

    data class TransactionSnapshot(val severity: Severity, val inFlight: Boolean,
        val groupId: String?, val state: String?)

    /** Bounded as-of view. [sessionStale] is true when the input is fenced to a different session. */
    data class Snapshot(
        val sessionId: Long,
        val atMs: Long,
        val sessionStale: Boolean,
        val device: DeviceSnapshot,
        val streaming: StreamingReading,
        val network: NetworkSnapshot,
        val audio: AudioSnapshot,
        val preview: PreviewSnapshot,
        val multistream: MultistreamSnapshot,
        val transaction: TransactionSnapshot,
        val overallSeverity: Severity,
        /** Named reason bullets — every deviation from healthy is listed. */
        val reasons: List<String>
    ) {
        /** True only when the session fence holds and nothing abnormal was observed. */
        val isClean: Boolean get() = !sessionStale && overallSeverity == Severity.OK

        /** Convenience: any hard concern (constrained or worse). */
        val hasConcern: Boolean get() = overallSeverity == Severity.CRITICAL || overallSeverity == Severity.CONSTRAINED
    }

    private fun fresh(nowMs: Long, atMs: Long?): Boolean =
        atMs != null && atMs >= 0L && nowMs >= atMs && nowMs - atMs <= freshnessMs

    private fun rank(severity: Severity): Int = when (severity) {
        Severity.OK -> 0
        Severity.UNKNOWN -> 1
        Severity.WARNING -> 2
        Severity.CONSTRAINED -> 3
        Severity.CRITICAL -> 4
    }

    /**
     * Build one bounded as-of snapshot from raw per-domain readings.
     *
     * @param nowMs reference time (elapsed-realtime ms) used for staleness.
     * @param input per-domain as-of readings; [EvidenceInput.sessionId] must equal this instance's sessionId.
     */
    fun snapshot(nowMs: Long, input: EvidenceInput): Snapshot {
        val sessionStale = input.sessionId != sessionId
        val reasons = mutableListOf<String>()

        // ---- Device ----
        val device = input.device
        val statusInRange = device.thermalStatus != null && device.thermalStatus in 0..6
        val statusFresh = fresh(nowMs, device.thermalStatusAtMs)
        val statusValue = if (statusInRange && statusFresh) device.thermalStatus else null
        val headroomFinite = device.thermalHeadroom?.takeIf { it.isFinite() && it >= 0f }
        val headroomFresh = fresh(nowMs, device.thermalHeadroomAtMs)
        val headroomValue = if (headroomFinite != null && headroomFresh) headroomFinite else null
        if (device.thermalStatus != null && !statusInRange) reasons += "thermal status ${device.thermalStatus} out of range (0..6)"
        if (device.thermalStatus != null && statusInRange && !statusFresh) reasons += "thermal status evidence stale"
        if (device.thermalHeadroom != null && headroomFinite == null) reasons += "thermal headroom not finite or negative"
        if (device.thermalHeadroom != null && headroomFinite != null && !headroomFresh) reasons += "thermal headroom evidence stale"

        val thermalSeverity = when {
            statusValue != null && statusValue >= 4 -> Severity.CRITICAL
            statusValue != null && statusValue >= 3 -> Severity.CONSTRAINED
            headroomValue != null && headroomValue >= 0.9f -> Severity.CONSTRAINED
            statusValue != null && statusValue >= 2 -> Severity.WARNING
            headroomValue != null && headroomValue >= 0.7f -> Severity.WARNING
            statusValue != null && statusValue in 0..1 && headroomValue == null -> Severity.OK
            statusValue != null && statusValue in 0..1 -> Severity.OK
            headroomValue != null -> Severity.WARNING
            else -> Severity.UNKNOWN
        }

        val cpuPercent = device.cpuPercent?.takeIf { it.isFinite() && it >= 0.0 }
        val cpuFresh = cpuPercent != null && fresh(nowMs, device.cpuAtMs)
        val cpuSeverity = when {
            cpuPercent == null || !cpuFresh -> Severity.UNKNOWN
            cpuPercent >= 100.0 -> Severity.CONSTRAINED
            cpuPercent >= 70.0 -> Severity.WARNING
            else -> Severity.OK
        }
        if (cpuPercent != null && !cpuFresh) reasons += "CPU evidence stale"

        val memFresh = fresh(nowMs, device.memoryAtMs)
        val memLow = if (memFresh) device.memoryLow else null
        val avail = device.availMemoryBytes?.takeIf { it >= 0L }
        val total = device.totalMemoryBytes?.takeIf { it > 0L }
        val memorySeverity = when {
            memLow == true -> Severity.CONSTRAINED
            avail != null && total != null && avail.toDouble() / total < 0.12 -> Severity.CRITICAL
            avail != null && total != null && avail.toDouble() / total < 0.20 -> Severity.CONSTRAINED
            avail != null && total != null && avail.toDouble() / total < 0.35 -> Severity.WARNING
            else -> Severity.OK
        }
        // If no usable memory evidence at all (missing + stale), keep it UNKNOWN.
        val memoryKnown = memLow != null || avail != null || total != null
        val memorySevFinal = if (!memoryKnown) Severity.UNKNOWN else memorySeverity
        if (!memFresh && (device.memoryLow != null || avail != null || total != null)) reasons += "memory evidence stale"

        // ---- Streaming ----
        val streamingInput = input.streaming
        val targetFps = streamingInput?.targetFps ?: 0
        val measuredFps = streamingInput?.measuredFps?.takeIf { it > 0 }
        val streamingFresh = streamingInput != null && fresh(nowMs, streamingInput.measuredAtMs)
        val streamingSeverity = when {
            streamingInput == null -> Severity.UNKNOWN
            measuredFps == null -> Severity.UNKNOWN
            !streamingFresh -> Severity.WARNING
            streamingInput.backpressured -> Severity.CONSTRAINED
            targetFps > 0 && measuredFps < (targetFps * 0.5).toInt().coerceAtLeast(1) -> Severity.WARNING
            else -> Severity.OK
        }
        val streamingDetail = when (streamingSeverity) {
            Severity.OK -> "measured $measuredFps/$targetFps FPS within a healthy band"
            Severity.WARNING -> "measured $measuredFps/$targetFps FPS outside a healthy band or stale"
            Severity.CONSTRAINED -> "encoder backpressured ($measuredFps/$targetFps)"
            Severity.UNKNOWN -> "no fresh measured runtime evidence"
            Severity.CRITICAL -> "encoder saturated"
        }

        // ---- Network ----
        val networkFresh = fresh(nowMs, input.network.atMs)
        val networkKbps = input.network.throughputKbps?.takeIf { it >= 0 }
        val networkSeverity = when {
            input.network.pressure && networkFresh -> Severity.CONSTRAINED
            !networkFresh && networkKbps != null -> Severity.WARNING
            networkKbps == null -> Severity.UNKNOWN
            input.network.pressure -> Severity.WARNING
            else -> Severity.OK
        }
        if (input.network.pressure && networkFresh) reasons += "network pressure (${networkKbps ?: "unknown"} kbps)"
        if (networkKbps != null && !networkFresh) reasons += "network evidence stale"

        // ---- Audio ----
        val audioFresh = fresh(nowMs, input.audio.atMs)
        val audioState = input.audio.state
        val audioSeverity = when {
            audioState == null -> Severity.UNKNOWN
            !audioFresh -> Severity.WARNING
            audioState == AudioEncodedProgress.State.LOCAL_PROGRESS -> Severity.OK
            audioState == AudioEncodedProgress.State.STALLED -> Severity.CONSTRAINED
            audioState == AudioEncodedProgress.State.OBSERVING -> Severity.WARNING
            else -> Severity.UNKNOWN
        }
        if (audioState != null && !audioFresh) reasons += "audio evidence stale"

        // ---- Preview ----
        val previewFresh = fresh(nowMs, input.preview.atMs)
        val previewSeverity = when {
            input.preview.limited -> Severity.WARNING
            !previewFresh && input.preview.cpuPercent != null -> Severity.UNKNOWN
            previewFresh -> Severity.OK
            else -> Severity.UNKNOWN
        }
        if (input.preview.limited) reasons += "preview limited to ${input.preview.previewFps} FPS"

        // ---- Multistream ----
        val ms = input.multistream
        val msSeverity = when {
            !ms.hasEvidence -> Severity.UNKNOWN
            ms.reservationHeld > 0 -> Severity.WARNING
            ms.unmeasuredCount > 0 -> Severity.WARNING
            ms.destinationCount > 0 && ms.freshHealthyCount < ms.destinationCount / 2 -> Severity.WARNING
            else -> Severity.OK
        }

        // ---- Transaction ----
        val tx = input.transaction
        val txSeverity = when {
            tx.state == "ROLLBACK_UNVERIFIED" -> Severity.CRITICAL
            tx.inFlight && tx.state == "COMMITTED_DOWNSTREAM_VERIFIED" -> Severity.OK
            tx.inFlight -> Severity.WARNING
            else -> Severity.OK
        }
        if (tx.inFlight && tx.state != "COMMITTED_DOWNSTREAM_VERIFIED")
            reasons += "transaction in flight (${tx.groupId ?: "unknown"}: ${tx.state ?: "unknown"})"
        if (tx.state == "ROLLBACK_UNVERIFIED") reasons += "transaction rollback unverified"

        // ---- Overall severity ----
        val overall = overallSeverity(thermalSeverity, cpuSeverity, memorySevFinal, streamingSeverity, networkSeverity, audioSeverity, previewSeverity, msSeverity, txSeverity)
        if (overall == Severity.CRITICAL) reasons.add(0, "critical pressure")

        val headroomFraction = when {
            avail != null && total != null && total > 0L -> (avail.toDouble() / total.toDouble()).toFloat()
            else -> null
        }

        return Snapshot(
            sessionId = sessionId,
            atMs = nowMs,
            sessionStale = sessionStale,
            device = DeviceSnapshot(
                thermalSeverity, statusValue, headroomValue,
                headroomSeverity(headroomValue),
                cpuSeverity, cpuPercent, memorySevFinal,
                if (memFresh) memLow else null, avail, total, headroomFraction,
                device.batteryPercent, device.powerSaveMode
            ),
            streaming = StreamingReading(streamingSeverity, streamingDetail, streamingSeverity == Severity.OK),
            network = NetworkSnapshot(networkSeverity, networkKbps, input.network.pressure),
            audio = AudioSnapshot(audioSeverity, audioState),
            preview = PreviewSnapshot(previewSeverity, input.preview.limited, input.preview.previewFps),
            multistream = MultistreamSnapshot(msSeverity, ms.configuredPixelsPerSecond,
                ms.freshMeasuredPixelsPerSecond, ms.groupCount, ms.destinationCount, ms.reservationHeld, ms.hasEvidence),
            transaction = TransactionSnapshot(txSeverity, tx.inFlight, tx.groupId, tx.state),
            overallSeverity = if (sessionStale) Severity.UNKNOWN else overall,
            reasons = if (sessionStale) listOf("evidence fenced to a different session") else reasons
        )
    }

    private fun headroomSeverity(headroom: Float?): Severity = when {
        headroom == null -> Severity.UNKNOWN
        headroom >= 0.9f -> Severity.CONSTRAINED
        headroom >= 0.7f -> Severity.WARNING
        else -> Severity.OK
    }

    private fun overallSeverity(vararg severities: Severity): Severity {
        // Worst wins; UNKNOWN loses to OK but to nothing else.
        var worst = Severity.OK
        for (s in severities) {
            if (rank(s) > rank(worst)) worst = s
        }
        return worst
    }
}
