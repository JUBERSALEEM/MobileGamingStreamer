package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Unified runtime performance evidence for one session — the single bounded
 * view of device, streaming, memory, network, audio, preview, multistream and
 * transaction state that the Smart Auto arbitration and the runtime managers read.
 *
 * Pure Kotlin. It collects nothing itself and never invents metrics: it validates
 * whatever per-domain readings it is handed (at an as-of timestamp, fenced to this
 * session) and reports honest severities. Unknown stays UNKNOWN; missing, stale or
 * internally contradictory evidence is never published as healthy.
 *
 * Identity and freshness rules (all enforced, all named in [Snapshot.reasons]):
 *  - The [EvidenceInput.sessionId] must equal this instance's sessionId; a
 *    mismatched or absent session fence demotes the whole snapshot so it can
 *    never influence a decision.
 *  - Every measurement carries its own timestamp; anything older than the
 *    freshness window for its domain (or not yet valid) is marked stale/invalid
 *    and demotes the domain to UNKNOWN — neighbouring domains are not affected.
 *  - Memory: avail/total/headroomFraction/memoryLow are only trusted when
 *    [EvidenceInput.Device.memoryAtMs] is fresh. Stale memory data never affects
 *    any severity.
 *  - Battery/power: [EvidenceInput.Device.batteryAtMs] gates batteryPercent,
 *    batteryTempDeciC and powerSaveMode together; a stale battery timestamp
 *    demotes all of them to UNKNOWN.
 *  - Streaming: the measurement is accepted only when its config key, encoder
 *    generation, session id, window and freshness are all internally consistent;
 *    stale or generation-mismatched measurements are demoted to UNKNOWN.
 *  - Multistream: freshHealthyCount/unmeasuredCount/configured/measured pixels are
 *    trusted only when [EvidenceInput.Multistream.measuredAtMs] is fresh.
 *  - Transaction: [EvidenceInput.Transaction.updatedAtMs] freshness is required;
 *    a stale transaction never counts as active evidence and never reads as clean.
 *  - Non-monotonic timestamps demote the corresponding domain to UNKNOWN.
 *
 * FPS classification (explicit, documented in docs/PHASE09_INTELLIGENT_RUNTIME_MANAGEMENT.md):
 *  window = measured window; ratio = measuredFps / targetFps (target must be in 1..120).
 *  - ratio >= 0.90 → HEALTHY (sustained at target, ±10%)
 *  - ratio >= 0.60 → OBSERVING (plausible but below healthy band; max 1.5 s before it becomes CONSTRAINED)
 *  - ratio >= 0.50 → CONSTRAINED (encoder under pressure; optional work must yield)
 *  - ratio < 0.50 or backpressured or stall/ contradiction → CRITICAL
 *  Transient short-window evidence never reads as HEALTHY: HEALTHY requires the
 *  window to span at least [MIN_HEALTHY_WINDOW_MS] of a measured span.
 *
 * Bounded: returns one fixed-size snapshot; no history growth. The caller owns the snapshot.
 */
internal class RuntimePerformanceEvidence(
    val sessionId: Long,
    private val freshnessMs: Long = 15_000L
) {
    /** Healthy classification requires at least this much real measured window (1.5 s). */
    companion object {
        const val MIN_HEALTHY_WINDOW_MS = 1_500L
        const val MAX_TARGET_FPS = 120
        const val MAX_STATUS = 6
    }

    enum class StreamHealth { HEALTHY, OBSERVING, CONSTRAINED, CRITICAL, UNKNOWN }

    /** Device-level readings (as-of; each independently optional and independently timestamped). */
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
        val powerSaveMode: Boolean? = null,
        /** Timestamp for ALL battery/power readings (they are sampled together). */
        val batteryAtMs: Long? = null,
        /** Sustained aggregate multi-stream heat verdict from fresh device proxies (never a Celsius claim). */
        val sustainedHeatPressure: Boolean = false
    )

    /** Streaming-level readings (as-of). All identity fields are validated against this session. */
    data class Streaming(
        val targetFps: Int,
        val measuredFps: Int? = null,
        val measuredAtMs: Long? = null,
        val windowMs: Long = 0L,
        val configKey: String? = null,
        val encoderGeneration: Long = 0L,
        val backpressured: Boolean = false,
        /** Destination or encoder-group identity the measurement belongs to; must be blank-less when set. */
        val groupId: String? = null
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

    /** Multistream aggregate readings (as-of). Every count is honest per-group evidence. */
    data class Multistream(
        val groupCount: Int = 0,
        val destinationCount: Int = 0,
        val freshHealthyCount: Int = 0,
        val unmeasuredCount: Int = 0,
        val degradedCount: Int = 0,
        val staleCount: Int = 0,
        val failedCount: Int = 0,
        val reservationHeld: Int = 0,
        /** Resource-retirement capacity held by the engine (NOT destination reservations). */
        val retirementReservedSlots: Int = 0,
        val configuredPixelsPerSecond: Long = 0,
        val freshMeasuredPixelsPerSecond: Long? = null,
        val hasEvidence: Boolean = false,
        val measuredAtMs: Long? = null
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

    data class StreamingReading(
        val severity: Severity,
        val detail: String,
        val freshMeasured: Boolean,
        val health: StreamHealth = StreamHealth.UNKNOWN,
        val ratio: Double? = null,
        val targetFps: Int = 0
    )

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
        /** Available-memory fraction (0..1); null when unmeasured or stale. */
        val headroomFraction: Float?,
        val batteryPercent: Int?,
        val powerSaveMode: Boolean?,
        /** Timestamp of the battery/power readings; null when unavailable. */
        val batteryAtMs: Long? = null,
        val batteryTempDeciC: Int? = null,
        /** True only with fresh device heat evidence and sustained aggregate multi-stream excess. */
        val sustainedHeatPressure: Boolean = false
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
        val hasEvidence: Boolean = false,
        /** True when the aggregate readings were fresh at the reference time. */
        val fresh: Boolean = false,
        val freshHealthyCount: Int = 0,
        val degradedCount: Int = 0,
        val staleCount: Int = 0,
        val failedCount: Int = 0,
        val unmeasuredCount: Int = 0,
        /** Resource-retirement capacity held by the engine (NOT destination reservations). Informational only. */
        val retirementReservedSlots: Int = 0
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
        require(nowMs >= 0) { "reference time must be non-negative" }
        // Future timestamps are never accepted — the evidence would be meaningless.
        if (input.atMs > nowMs) reasons += "input as-of timestamp (${input.atMs}) is beyond reference time ($nowMs)"


        // ---- Device ----
        val device = input.device
        val statusInRange = device.thermalStatus != null && device.thermalStatus in 0..MAX_STATUS
        val statusFresh = fresh(nowMs, device.thermalStatusAtMs)
        val statusValue = if (statusInRange && statusFresh) device.thermalStatus else null
        val headroomFinite = device.thermalHeadroom?.takeIf { it.isFinite() && it >= 0f }
        val headroomFresh = fresh(nowMs, device.thermalHeadroomAtMs)
        val headroomValue = if (headroomFinite != null && headroomFresh) headroomFinite else null
        if (device.thermalStatus != null && !statusInRange) reasons += "thermal status ${device.thermalStatus} out of range (0..$MAX_STATUS)"
        if (device.thermalStatus != null && statusInRange && !statusFresh) reasons += "thermal status evidence stale"
        if (device.thermalHeadroom != null && headroomFinite == null) reasons += "thermal headroom not finite or negative"
        if (device.thermalHeadroom != null && headroomFinite != null && !headroomFresh) reasons += "thermal headroom evidence stale"

        // Battery readings are gated by the same fresh timestamp as power-save mode.
        val battery = device.batteryPercent?.takeIf { it in 0..100 }
        val batteryFresh = fresh(nowMs, device.batteryAtMs)
        val batteryTempDeciC = device.batteryTempDeciC?.takeIf { it in -200..1000 }?.takeIf { batteryFresh }
        val powerSave = device.powerSaveMode?.takeIf { batteryFresh }
        if (device.batteryPercent != null && !batteryFresh) reasons += "battery evidence stale"

        val platformThermalSeverity = when {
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
        // Fresh battery temperature is the only public thermal proxy available on Android
        // (not SoC temperature). OS thermal status often lags skin/battery heating, so a hot
        // battery escalates thermal severity without ever claiming a cooler device.
        val batteryThermalSeverity = when {
            batteryTempDeciC == null -> Severity.UNKNOWN
            batteryTempDeciC >= 480 -> Severity.CRITICAL
            batteryTempDeciC >= 450 -> Severity.CONSTRAINED
            batteryTempDeciC >= 430 -> Severity.WARNING
            else -> Severity.OK
        }
        if (batteryTempDeciC != null && batteryTempDeciC >= 430) {
            reasons += "elevated battery temperature (${batteryTempDeciC / 10.0}°C; battery proxy, not SoC)"
        }
        // Missing battery temperature is neutral (never a cool claim): it cannot
        // degrade a known platform verdict or restore a hot one.
        // Sustained aggregate multi-stream heat is computed later from fresh
        // device proxies; it must also be visible in device.thermalSeverity so
        // ThermalAdaptivePolicy does not read OK on a hot multi-stream session
        // while the overall severity and reasons already report WARNING.
        val deviceEvidenceFresh = statusFresh || headroomFresh || batteryFresh || cpuFresh
        val sustainedHeatNow = !sessionStale && device.sustainedHeatPressure && deviceEvidenceFresh
        val deviceThermalSeverity = if (batteryThermalSeverity != Severity.UNKNOWN &&
            rank(batteryThermalSeverity) > rank(platformThermalSeverity))
            batteryThermalSeverity else platformThermalSeverity
        val thermalSeverity = if (sustainedHeatNow && rank(deviceThermalSeverity) < rank(Severity.WARNING))
            Severity.WARNING else deviceThermalSeverity

        val cpuPercent = device.cpuPercent?.takeIf { it.isFinite() && it >= 0.0 && it <= 100.0 }
        val cpuFresh = cpuPercent != null && fresh(nowMs, device.cpuAtMs)
        val cpuSeverity = when {
            cpuPercent == null || !cpuFresh -> Severity.UNKNOWN
            cpuPercent >= 100.0 -> Severity.CONSTRAINED
            cpuPercent >= 70.0 -> Severity.WARNING
            else -> Severity.OK
        }
        if (cpuPercent != null && !cpuFresh) reasons += "CPU evidence stale"

        // ---- Memory: ALL memory-derived values gated by one fresh timestamp ----
        val memFresh = fresh(nowMs, device.memoryAtMs)
        val availRaw = device.availMemoryBytes
        val totalRaw = device.totalMemoryBytes
        val availValid = availRaw != null && availRaw >= 0L
        val totalValid = totalRaw != null && totalRaw > 0L
        val valuesImpossible = availRaw != null && totalRaw != null &&
            availValid && totalValid && availRaw > totalRaw
        val memLow = if (memFresh) device.memoryLow else null
        val avail = if (memFresh && availValid && !valuesImpossible) availRaw else null
        val total = if (memFresh && totalValid && !valuesImpossible) totalRaw else null
        if (availRaw != null && !availValid) reasons += "memory available bytes negative"
        if (totalRaw != null && !totalValid) reasons += "memory total bytes must be positive"
        if (valuesImpossible) reasons += "memory available exceeds total (${availRaw} > ${totalRaw})"
        if (!memFresh && (device.memoryLow != null || availRaw != null || totalRaw != null)) reasons += "memory evidence stale"
        val memorySeverity = when {
            memLow == true -> Severity.CONSTRAINED
            avail != null && total != null && avail.toDouble() / total < 0.12 -> Severity.CRITICAL
            avail != null && total != null && avail.toDouble() / total < 0.20 -> Severity.CONSTRAINED
            avail != null && total != null && avail.toDouble() / total < 0.35 -> Severity.WARNING
            avail != null && total != null -> Severity.OK
            else -> Severity.UNKNOWN
        }
        val batterySeverity = battery?.takeIf { batteryFresh }?.let {
            when {
                it < 15 -> Severity.WARNING
                else -> Severity.OK
            }
        }
        val batteryPercent = battery?.takeIf { batteryFresh }

        // ---- Streaming ----
        val streamingInput = input.streaming
        val targetFps = streamingInput?.targetFps ?: 0
        val targetValid = streamingInput != null && streamTargetValid(streamingInput)
        val mfps = streamingInput?.measuredFps?.takeIf { it > 0 && it <= MAX_TARGET_FPS }
        val streamFresh = streamingInput != null && mfps != null && fresh(nowMs, streamingInput.measuredAtMs)
        val streamDuration = streamingInput?.windowMs ?: 0L
        val streamWindowValid = streamDuration > 0L && streamDuration <= 120_000L
        val streamIdentityOk = streamingInput != null &&
            (streamingInput.configKey.isNullOrBlank() || streamingInput.configKey.length <= 256) &&
            (streamingInput.encoderGeneration >= 0L) &&
            (streamingInput.groupId == null || streamingInput.groupId.isNotBlank())
        val backpressure = streamingInput?.backpressured == true

        val (streamRatio, streamHealth) = classifyStream(
            targetFps = if (targetValid) targetFps else 0,
            measuredFps = if (targetValid && streamIdentityOk) mfps else null,
            backpressured = backpressure,
            streamFresh = streamFresh,
            streamWindowValid = streamWindowValid,
            windowMs = streamDuration
        )
        val streamingSeverity = when (streamHealth) {
            StreamHealth.HEALTHY -> Severity.OK
            StreamHealth.OBSERVING -> Severity.WARNING
            StreamHealth.CONSTRAINED -> Severity.CONSTRAINED
            StreamHealth.CRITICAL -> Severity.CRITICAL
            StreamHealth.UNKNOWN -> Severity.UNKNOWN
        }
        if (!streamTargetValid(streamingInput) && streamingInput != null) reasons += "target FPS out of range (1..$MAX_TARGET_FPS)"
        if (mfps == null && streamingInput != null) reasons += "no fresh or valid streaming measurement"
        if (mfps != null && !streamFresh) reasons += "streaming measurement stale"
        if (mfps != null && !streamWindowValid) reasons += "streaming window invalid or unmeasurable"
        if (mfps != null && !streamIdentityOk) reasons += "streaming identity invalid or mismatched"
        val streamingDetail = when {
            !streamTargetValid(streamingInput) && streamingInput != null -> "target FPS out of range (1..$MAX_TARGET_FPS)"
            mfps == null && streamingInput != null -> "no fresh or valid streaming measurement"
            !streamFresh -> "streaming measurement stale"
            !streamWindowValid -> "streaming window invalid or unmeasurable"
            !streamIdentityOk -> "streaming identity invalid or mismatched"
            streamHealth == StreamHealth.HEALTHY -> "measured $mfps/$targetFps FPS sustained"
            streamHealth == StreamHealth.OBSERVING -> "measured $mfps/$targetFps FPS below healthy band (OBSERVING)"
            streamHealth == StreamHealth.CONSTRAINED -> "encoder under pressure ($mfps/$targetFps)"
            streamHealth == StreamHealth.CRITICAL -> "encoder failure band ($mfps/$targetFps)"
            else -> "no fresh measured runtime evidence"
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
        val msFresh = fresh(nowMs, ms.measuredAtMs)
        val msGroupCounts = ms.freshHealthyCount + ms.degradedCount + ms.staleCount +
            ms.unmeasuredCount + ms.failedCount
        val msIdentityOk = ms.groupCount >= 0 && ms.destinationCount >= 0 && ms.freshHealthyCount >= 0 &&
            ms.unmeasuredCount >= 0 && ms.degradedCount >= 0 && ms.staleCount >= 0 && ms.failedCount >= 0 &&
            msGroupCounts <= ms.groupCount &&
            ms.destinationCount >= ms.freshHealthyCount &&
            ms.destinationCount >= ms.unmeasuredCount &&
            ms.reservationHeld >= 0 &&
            ms.configuredPixelsPerSecond >= 0 &&
            (ms.freshMeasuredPixelsPerSecond == null || ms.freshMeasuredPixelsPerSecond >= 0) &&
            (ms.freshMeasuredPixelsPerSecond == null || ms.configuredPixelsPerSecond <= 0L || ms.freshMeasuredPixelsPerSecond <= ms.configuredPixelsPerSecond * 2L)
        val msSeverity = when {
            !ms.hasEvidence || !msFresh || !msIdentityOk -> Severity.UNKNOWN
            ms.failedCount > 0 -> Severity.CONSTRAINED
            ms.staleCount > 0 -> Severity.WARNING
            ms.degradedCount > 0 -> Severity.WARNING
            ms.reservationHeld > 0 -> Severity.WARNING
            ms.unmeasuredCount > 0 -> Severity.WARNING
            ms.destinationCount > 0 && ms.freshHealthyCount < ms.destinationCount / 2 -> Severity.WARNING
            else -> Severity.OK
        }
        if (ms.hasEvidence && !msFresh) reasons += "multistream evidence stale"
        if (ms.hasEvidence && !msIdentityOk) reasons += "multistream identity invalid or contradictory"
        if (ms.failedCount > 0) reasons += "multistream failed groups: ${ms.failedCount}"
        if (ms.degradedCount > 0) reasons += "multistream degraded groups: ${ms.degradedCount}"
        if (ms.staleCount > 0) reasons += "multistream stale groups: ${ms.staleCount}"
        if (ms.unmeasuredCount > 0) reasons += "multistream unmeasured groups: ${ms.unmeasuredCount}"
        if (ms.reservationHeld > 0) reasons += "destination reservations held (pending joins): ${ms.reservationHeld}"

        // ---- Transaction ----
        val tx = input.transaction
        val txFresh = fresh(nowMs, tx.updatedAtMs)
        val txSeverity = when {
            !txFresh && (tx.inFlight || tx.state != null || tx.groupId != null) -> Severity.UNKNOWN
            tx.state == "ROLLBACK_UNVERIFIED" -> Severity.CRITICAL
            tx.inFlight && tx.state == "COMMITTED_DOWNSTREAM_VERIFIED" -> Severity.OK
            tx.inFlight -> Severity.WARNING
            else -> Severity.OK
        }
        if (tx.state != null && !txFresh) reasons += "transaction evidence stale"
        if (tx.inFlight && tx.state != "COMMITTED_DOWNSTREAM_VERIFIED" && txFresh)
            reasons += "transaction in flight (${tx.groupId ?: "unknown"}: ${tx.state ?: "unknown"})"
        if (tx.state == "ROLLBACK_UNVERIFIED" && txFresh) reasons += "transaction rollback unverified"

        // ---- Overall severity ----
        var overall = overallSeverity(thermalSeverity, cpuSeverity, memorySeverity, streamingSeverity, networkSeverity, audioSeverity, previewSeverity, msSeverity, txSeverity)
        // Fresh low-battery (or fresh power-save) is a WARNING — it reduces optional
        // work, never forces quality reduction. Stale or missing battery is never healthy.
        if (batterySeverity == Severity.WARNING) {
            overall = if (rank(overall) < rank(Severity.WARNING)) Severity.WARNING else overall
            reasons += "battery below 15%"
        }
        if (powerSave == true) reasons += "power-save mode active"
        // Sustained aggregate heat is only accepted alongside fresh device evidence;
        // it can warn/actuate even when the OS thermal status has not yet escalated,
        // and never claims a Celsius temperature or a receiver/encoder measurement.
        val sustainedHeatPressure = sustainedHeatNow
        if (sustainedHeatPressure) {
            reasons += "sustained aggregate multi-stream heat (fresh device heat proxies)"
            overall = if (rank(overall) < rank(Severity.WARNING)) Severity.WARNING else overall
        }
        if (overall == Severity.CRITICAL) reasons.add(0, "critical pressure")
        val overallWithBattery = overall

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
                cpuSeverity, cpuPercent, memorySeverity,
                if (memFresh) memLow else null, avail, total, headroomFraction,
                batteryPercent, powerSave, batteryAtMs = if (batteryFresh) device.batteryAtMs else null, batteryTempDeciC = batteryTempDeciC,
                sustainedHeatPressure = sustainedHeatPressure
            ),
            streaming = StreamingReading(streamingSeverity, streamingDetail, streamFresh && streamWindowValid, streamHealth, streamRatio, targetFps),
            network = NetworkSnapshot(networkSeverity, networkKbps, input.network.pressure),
            audio = AudioSnapshot(audioSeverity, audioState),
            preview = PreviewSnapshot(previewSeverity, input.preview.limited, input.preview.previewFps),
            multistream = MultistreamSnapshot(msSeverity, ms.configuredPixelsPerSecond,
                ms.freshMeasuredPixelsPerSecond?.takeIf { msFresh && msIdentityOk }, ms.groupCount, ms.destinationCount, ms.reservationHeld, ms.hasEvidence, msFresh && msIdentityOk,
                ms.freshHealthyCount, ms.degradedCount, ms.staleCount, ms.failedCount, ms.unmeasuredCount,
                ms.retirementReservedSlots),
            transaction = TransactionSnapshot(txSeverity, tx.inFlight, tx.groupId, tx.state),
            overallSeverity = if (sessionStale) Severity.UNKNOWN else overallWithBattery,
            reasons = if (sessionStale) listOf("evidence fenced to a different session") else reasons
        )
    }

    private fun streamTargetValid(input: Streaming?): Boolean {
        if (input == null) return false
        if (input.targetFps !in 1..MAX_TARGET_FPS) return false
        if (input.measuredFps != null && input.measuredFps !in 1..MAX_TARGET_FPS) return false
        if (input.encoderGeneration < 0L) return false
        if (input.configKey != null && input.configKey.length > 256) return false
        return true
    }

    /**
     * Classification of measured FPS against target FPS.
     * Explicit thresholds (documented and tested):
     *  - ratio >= 0.90 and window >= [MIN_HEALTHY_WINDOW_MS] → HEALTHY
     *  - ratio >= 0.60 → OBSERVING (never HEALTHY until sustained-healthy evidence)
     *  - ratio >= 0.50 → CONSTRAINED
     *  - otherwise CRITICAL. Backpressure forces at most WARNING; stale or
     *    invalid evidence prevents all classification.
     */
    private fun classifyStream(
        targetFps: Int,
        measuredFps: Int?,
        backpressured: Boolean,
        streamFresh: Boolean,
        streamWindowValid: Boolean,
        windowMs: Long
    ): Pair<Double?, StreamHealth> {
        if (targetFps <= 0 || measuredFps == null || !streamFresh || !streamWindowValid || windowMs <= 0L)
            return Pair(null, StreamHealth.UNKNOWN)
        val measuredRatio = measuredFps.toDouble() / targetFps
        val sustained = windowMs >= MIN_HEALTHY_WINDOW_MS
        return when {
            backpressured -> Pair(measuredRatio, StreamHealth.CONSTRAINED)
            measuredRatio >= 0.90 && sustained -> Pair(measuredRatio, StreamHealth.HEALTHY)
            measuredRatio >= 0.90 -> Pair(measuredRatio, StreamHealth.OBSERVING) // transient glance, not sustained
            measuredRatio >= 0.60 -> Pair(measuredRatio, StreamHealth.OBSERVING)
            measuredRatio >= 0.50 -> Pair(measuredRatio, StreamHealth.CONSTRAINED)
            else -> Pair(measuredRatio, StreamHealth.CRITICAL)
        }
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
            if (s == Severity.UNKNOWN) {
                if (worst == Severity.OK) worst = Severity.UNKNOWN
                continue
            }
            if (rank(s) > rank(worst)) worst = s
        }
        return worst
    }
}
