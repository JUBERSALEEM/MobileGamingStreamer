package com.jubersaleem.mobilegamingstreamer.diagnostics

import com.jubersaleem.mobilegamingstreamer.capture.AudioEncodedProgress
import com.jubersaleem.mobilegamingstreamer.capture.sanitizeDiagnosticText
import com.pedro.rtmp.rtmp.DeliveryStats

/**
 * Phase 03B diagnostics-correction follow-up: pure, deterministic evidence
 * reducers shared by [PipelineRecording] and its tests.
 *
 * Every reducer is key-free, bounded and conservative: a stale generation,
 * out-of-order timestamp, missing session identity or unverified measurement
 * produces null (`NOT AVAILABLE` in the text report), never a fabricated value.
 * Local encoder/capture/socket observations are never receiver playback proof.
 */
internal object DiagnosticEvidence {
    /** Maximum accepted age of a sampled codec-output window or audio state. */
    const val MAX_SAMPLE_AGE_MS = 15_000L
    /** Maximum accepted age of a video socket-progress timestamp for stall timing. */
    const val MAX_STALL_CLOCK_SKEW_MS = 5_000L

    /** Fixed codec allowlist; never infer a codec from a default command. */
    enum class VideoCodecIdentity(val label: String) {
        AVC("avc (H.264)"), HEVC("hevc (H.265)");

        companion object {
            fun fromRequest(raw: String?): VideoCodecIdentity? = when (raw?.lowercase()) {
                "avc", "h264", "h.264", "avc (h264)", "avc (h.264)" -> AVC
                "hevc", "h265", "h.265", "hevc (h265)", "hevc (h.265)" -> HEVC
                else -> null
            }
            fun fromMime(raw: String?): VideoCodecIdentity? = when (raw?.lowercase()) {
                "video/avc" -> AVC
                "video/hevc" -> HEVC
                else -> null
            }
            fun fromEncoderName(raw: String?): VideoCodecIdentity? = when {
                raw == null -> null
                raw.contains("hevc", true) || raw.contains("h265", true) ||
                    raw.contains("265", true) -> HEVC
                raw.contains("avc", true) || raw.contains("h264", true) ||
                    raw.contains("264", true) -> AVC
                else -> null
            }
        }
    }

    /** Requested/selected codec and (when actually observed) verified encoder codec. */
    data class CodecEvidence(val selected: VideoCodecIdentity?, val verified: VideoCodecIdentity?)

    /**
     * Resolve codec identity from explicit, bounded evidence only.
     * A codec-output `MediaFormat` MIME, codec name or observed parameter-set
     * type confirms the encoder; a requested profile alone is only `selected`.
     */
    fun codecEvidence(
        requestedName: String?,
        verifiedMime: String? = null,
        verifiedCodecName: String? = null,
        observedParameterSet: String? = null
    ): CodecEvidence {
        val selected = VideoCodecIdentity.fromRequest(requestedName)
        val verified = VideoCodecIdentity.fromMime(verifiedMime)
            ?: VideoCodecIdentity.fromEncoderName(verifiedCodecName)
            ?: VideoCodecIdentity.fromRequest(observedParameterSet)
        return CodecEvidence(selected, verified)
    }

    /** Render selected/verified codec without inventing a default. */
    fun describeCodec(selected: VideoCodecIdentity?, verified: VideoCodecIdentity?): String =
        sanitizeDiagnosticText(when {
            verified != null && selected != null && verified != selected ->
                "selected ${selected.label}, verified ${verified.label}"
            verified != null -> verified.label
            selected != null -> "selected ${selected.label} (encoder unverified)"
            else -> DiagnosticsReport.NOT_AVAILABLE
        })

    /**
     * Confirmed video stall duration from one destination's own socket-progress
     * snapshot (`DeliveryStats.lastVideoMs`). Audio-only progress never resets it.
     * Returns null both before any confirmed video progress and on stale/invalid
     * transport timing or session mismatch.
     */
    fun videoStallMs(
        delivery: DeliveryStats.Snapshot?,
        nowMs: Long,
        expectedGeneration: Long? = null,
        sessionMatches: Boolean = true
    ): Long? {
        if (!sessionMatches || nowMs < 0L || delivery == null) return null
        if (expectedGeneration != null && delivery.generation != expectedGeneration) return null
        if (delivery.eventMs < 0L || delivery.eventMs > nowMs + MAX_STALL_CLOCK_SKEW_MS) return null
        val lastVideo = delivery.lastVideoMs ?: return null
        if (lastVideo < 0L || lastVideo > nowMs + MAX_STALL_CLOCK_SKEW_MS) return null
        if (nowMs < lastVideo) return null
        return (nowMs - lastVideo).coerceAtLeast(0L)
    }

    /** Transport-generation equality is a three-state check, never a boolean default. */
    enum class GenerationMatch { MATCH, MISMATCH, UNKNOWN }

    /**
     * Compare an observed `DeliveryStats.Snapshot` generation against the
     * independently captured authoritative expected transport generation.
     * Missing expected generation is UNKNOWN, never a match.
     */
    fun generationMatch(delivery: DeliveryStats.Snapshot?, expectedGeneration: Long?): GenerationMatch =
        generationMatchForDelivery(delivery, expectedGeneration)

    private fun generationMatchForDelivery(delivery: DeliveryStats.Snapshot?, expectedGeneration: Long?): GenerationMatch =
        when {
            delivery == null || expectedGeneration == null || expectedGeneration <= 0L -> GenerationMatch.UNKNOWN
            delivery.generation == expectedGeneration -> GenerationMatch.MATCH
            else -> GenerationMatch.MISMATCH
        }

    /**
     * Persistent, destination-owned write-failure counter with explicit session
     * and transport-generation lifetime. Counts only genuine `WRITE_FAILED`
     * milestones strictly newer than the last observed event timestamp; a
     * new session or a newer transport generation resets the count, and stale
     * previous-generation callbacks are rejected.
     */
    class WriteFailureCounter(private val capacity: Int = 64) {
        init { require(capacity in 1..256) }
        private var sessionEpochMs: Long? = null
        private var transportGeneration: Long? = null
        private var lastEventMs = -1L
        private var count = 0

        @Synchronized fun reset() {
            sessionEpochMs = null
            transportGeneration = null
            lastEventMs = -1L
            count = 0
        }

        /**
         * Apply one destination's own `DeliveryStats.Snapshot` observation.
         * `expectedGeneration` must come from the transport lifecycle owner;
         * `sessionMatches` must be checked separately from generation equality.
         */
        @Synchronized fun observe(
            delivery: DeliveryStats.Snapshot?,
            expectedGeneration: Long?,
            sessionEpochMs: Long?,
            sessionMatches: Boolean
        ): Int? {
            if (!sessionMatches || sessionEpochMs == null || sessionEpochMs <= 0L ||
                delivery == null || expectedGeneration == null || expectedGeneration <= 0L ||
                generationMatchForDelivery(delivery, expectedGeneration) != GenerationMatch.MATCH) return null
            val eventMs = delivery.failureMs ?: delivery.eventMs
            if (eventMs < 0L) return if (this.sessionEpochMs == sessionEpochMs &&
                this.transportGeneration == expectedGeneration) count else null
            if (this.sessionEpochMs != sessionEpochMs) {
                this.sessionEpochMs = sessionEpochMs
                this.transportGeneration = null
                lastEventMs = -1L
                count = 0
            }
            if (this.transportGeneration != expectedGeneration) {
                this.transportGeneration = expectedGeneration
                lastEventMs = -1L
                count = 0
            }
            val failure = delivery.failure == DeliveryStats.Event.WRITE_FAILED
            if (eventMs > lastEventMs) {
                lastEventMs = eventMs
                if (failure && count < capacity) count++
            }
            return count
        }

        /** Current count only for the exact session and transport generation. */
        @Synchronized fun current(expectedGeneration: Long?, sessionEpochMs: Long?, sessionMatches: Boolean): Int? =
            if (sessionMatches && sessionEpochMs != null && sessionEpochMs > 0L &&
                expectedGeneration != null && expectedGeneration > 0L &&
                this.sessionEpochMs == sessionEpochMs && this.transportGeneration == expectedGeneration) count
            else null
    }

    /**
     * Bounded per-destination owner for persistent write-failure counters.
     * Keyed by the authoritative 1-based destination slot (1..MAX_DESTINATIONS),
     * NOT by list position. Invalid slots return null rather than clamping into
     * another destination's counter.
     */
    class DestinationFailureLedger(
        private val capacity: Int = com.jubersaleem.mobilegamingstreamer.destinations
            .CustomDestinationPolicy.MAX_DESTINATIONS
    ) {
        init { require(capacity in 1..com.jubersaleem.mobilegamingstreamer.destinations
            .CustomDestinationPolicy.MAX_DESTINATIONS) }
        private val counters: Map<Int, WriteFailureCounter> =
            (1..capacity).associateWith { WriteFailureCounter() }

        /** Returns the exact destination's counter, or null for an invalid slot. */
        @Synchronized fun counter(destinationSlot: Int): WriteFailureCounter? =
            counters[destinationSlot]

        @Synchronized fun reset() = counters.values.forEach { it.reset() }
    }

    /** Audio lifecycle evidence, strictly separate from MediaProjection activity. */
    enum class AudioEncoderStatus(val label: String) {
        ACTIVE_CONFIRMED("encoder active, packets confirmed"),
        INITIALIZED_NO_PROGRESS("encoder initialized, no packet progress"),
        PACKETS_PROGRESSING("encoder packets progressing"),
        STOPPED("encoder stopped / not active"),
        NOT_AVAILABLE(DiagnosticsReport.NOT_AVAILABLE)
    }

    data class AudioLifecycle(
        val encoderActive: Boolean? = null,
        val packetProgress: AudioEncodedProgress.State? = null,
        val audioPackets: Long? = null,
        val stateFresh: Boolean = false
    )

    /**
     * Derive audio encoder status from actual lifecycle + packet evidence.
     * Projection activity alone never makes this `active`.
     */
    fun audioStatus(lifecycle: AudioLifecycle): AudioEncoderStatus = when {
        lifecycle.encoderActive == false -> AudioEncoderStatus.STOPPED
        lifecycle.encoderActive == null && lifecycle.packetProgress == null &&
            lifecycle.audioPackets == null -> AudioEncoderStatus.NOT_AVAILABLE
        lifecycle.audioPackets != null && lifecycle.audioPackets > 0L ->
            AudioEncoderStatus.PACKETS_PROGRESSING
        lifecycle.packetProgress == AudioEncodedProgress.State.LOCAL_PROGRESS ->
            AudioEncoderStatus.PACKETS_PROGRESSING
        lifecycle.encoderActive == true && lifecycle.stateFresh ->
            AudioEncoderStatus.ACTIVE_CONFIRMED
        lifecycle.encoderActive == true && lifecycle.packetProgress != null ->
            AudioEncoderStatus.INITIALIZED_NO_PROGRESS
        else -> AudioEncoderStatus.NOT_AVAILABLE
    }

    /**
     * Latest valid compressed codec-output bitrate measurement for one output.
     * Rejects missing timestamps, non-finite/zero/negative values, future or
     * stale windows, out-of-order `endMs`, and samples from a different session
     * or encoder generation. Never returns a configuration command as measured.
     */
    fun latestEncodedBitrateBps(
        samples: List<EncodedBitrateSample>,
        nowMs: Long,
        sessionMatches: Boolean,
        maxAgeMs: Long = MAX_SAMPLE_AGE_MS
    ): Long? {
        if (!sessionMatches || nowMs < 0L) return null
        var newestEnd = -1L
        var newestAt = -1L
        var best: Long? = null
        for (sample in samples) {
            if (!sample.sessionMatches) continue
            val end = sample.endMs
            val start = sample.startMs
            if (start < 0L || end <= start || end > nowMs || nowMs - end > maxAgeMs) continue
            if (sample.encoderGeneration != null && sample.expectedGeneration != null &&
                sample.encoderGeneration != sample.expectedGeneration) continue
            val bps = sample.bitrateBps
            if (!bps.isFinite() || bps <= 0.0) continue
            val at = sample.commandSubmittedAtMs
            if (end > newestEnd || (end == newestEnd && at > newestAt)) {
                newestEnd = end
                newestAt = at
                best = bps.toLong()
            }
        }
        return best
    }

    data class EncodedBitrateSample(
        val startMs: Long,
        val endMs: Long,
        val bitrateBps: Double,
        val commandSubmittedAtMs: Long = -1L,
        val encoderGeneration: Long? = null,
        val expectedGeneration: Long? = null,
        val sessionMatches: Boolean = true
    )
}
