package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats

/** Distinct local input, AAC codec and per-destination socket observations.
 * These are not PCM-to-AAC lineage, intelligibility, A/V sync or receiver proof. */
internal object AudioDeliveryHealth {
    data class Evidence(val atElapsedMs: Long, val capture: AudioCaptureProgress.State?,
        val encoded: AudioEncodedProgress.State, val sourceGeneration: Long = 0)
    fun present(base: OutputAggregate.OutputStatus, required: Boolean, evidence: Evidence?,
        stats: DeliveryStats.Snapshot?, nowElapsedMs: Long, nowSocketMs: Long): OutputAggregate.OutputStatus {
        if (!required || base.state !in setOf(OutputAggregate.OutputState.LIVE, OutputAggregate.OutputState.DEGRADED)) return base
        val fresh = evidence != null && nowElapsedMs >= evidence.atElapsedMs && nowElapsedMs - evidence.atElapsedMs <= 5_000
        val problem = when {
            !fresh -> "Audio input and AAC observations unavailable or stale"
            evidence?.capture == AudioCaptureProgress.State.STALLED -> "Audio input stalled"
            evidence?.encoded == AudioEncodedProgress.State.STALLED -> "AAC encoder stalled"
            evidence?.capture != AudioCaptureProgress.State.LOCAL_PROGRESS -> "Audio input progress unverified"
            evidence.encoded != AudioEncodedProgress.State.LOCAL_PROGRESS -> "AAC encoder progress unverified"
            stats?.lastAudioMediaPtsUs == null || stats.lastAudioMediaMs == null -> "Destination AAC socket writes not observed"
            nowSocketMs < stats.lastAudioMediaMs || nowSocketMs - stats.lastAudioMediaMs >= 10_000 -> "Destination AAC socket writes stale or inconsistent"
            else -> null
        } ?: return base
        val detail = "$problem; receiver audio is unverified."
        val previous = base.detail.takeIf { base.state == OutputAggregate.OutputState.DEGRADED && it.isNotBlank() }
        return base.copy(state = OutputAggregate.OutputState.DEGRADED,
            health = if (base.health == StreamHealth.STALLED || base.health == StreamHealth.DEGRADED) base.health
                else if (evidence?.capture == AudioCaptureProgress.State.STALLED ||
                    evidence?.encoded == AudioEncodedProgress.State.STALLED) StreamHealth.DEGRADED else StreamHealth.UNKNOWN,
            detail = if (previous == null) detail else "$previous $detail")
    }
}
