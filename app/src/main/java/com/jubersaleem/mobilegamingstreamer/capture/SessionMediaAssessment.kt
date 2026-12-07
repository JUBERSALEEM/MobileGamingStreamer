package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats

/** One destination's as-observed local media assessment. The caller supplies a
 * single current-owner transport snapshot and its correlations. These are
 * point-in-time observations, not an atomic device snapshot or receiver proof.
 * The same composition is used by service status and Smart Auto on both engines. */
internal object SessionMediaAssessment {
    data class Result(
        val transport: OutputAggregate.OutputStatus,
        val video: OutputAggregate.OutputStatus,
        val audio: OutputAggregate.OutputStatus,
        val output: OutputAggregate.OutputStatus,
        /** Media eligibility, not a network-clear or sustainable-profile verdict. */
        val directMediaReady: Boolean
    )

    fun direct(base: OutputAggregate.OutputStatus, phase: CapturePhase, captureRunning: Boolean,
        stats: DeliveryStats.Snapshot?, videoMatch: VideoFrameLineage.Match?,
        audioRequired: Boolean, audioEvidence: AudioDeliveryHealth.Evidence?,
        audioMatch: SharedCodecSocketLineage.Match?, slot: Int, elapsedMs: Long, socketMs: Long): Result {
        val transport = DeliveryHealth.present(base, stats, socketMs)
        val currentVideo = videoMatch?.takeIf { match ->
            stats != null && socketMs >= 0 && stats.eventMs >= 0 && stats.eventMs <= socketMs && stats.generation > 0 &&
                stats.event == DeliveryStats.Event.PUBLISH_ACCEPTED && stats.failure == null &&
                match.transportGeneration > 0 && match.codecPtsUs >= 0 &&
                (match.captureSequence == null || match.captureSequence > 0) &&
                match.senderGeneration == stats.generation && match.codecPtsUs == stats.lastVideoMediaPtsUs &&
                match.socketWriteAtMs == stats.lastVideoMediaMs && match.encodedAtMs > stats.eventMs &&
                match.encodedAtMs <= match.socketWriteAtMs && socketMs >= match.socketWriteAtMs &&
                socketMs - match.socketWriteAtMs < 10_000 && socketMs >= match.encodedAtMs &&
                socketMs - match.encodedAtMs < 10_000 &&
                (match.captureSequence == null || match.captureAcquiredAtMs?.let { at ->
                    at >= 0 && at <= match.encodedAtMs && socketMs >= at && socketMs - at < 10_000
                } == true)
        }
        val video = VideoLineageHealth.present(transport, currentVideo)
        val audio = AudioDeliveryHealth.present(video, audioRequired, audioEvidence, stats,
            elapsedMs, socketMs, audioMatch, slot)
        val withCapturePhase = CaptureOutputHealth.present(audio, phase)
        val output = if (phase == CapturePhase.ACTIVE && !captureRunning &&
            withCapturePhase.state in setOf(OutputAggregate.OutputState.LIVE, OutputAggregate.OutputState.DEGRADED))
            withCapturePhase.copy(state = OutputAggregate.OutputState.DEGRADED,
                health = if (withCapturePhase.health == StreamHealth.STALLED || withCapturePhase.health == StreamHealth.DEGRADED)
                    withCapturePhase.health else StreamHealth.UNKNOWN,
                detail = listOf(withCapturePhase.detail, "Current capture progress is unverified.")
                    .filter { it.isNotBlank() }.joinToString(" "))
        else withCapturePhase
        // Evaluate audio independently from network pressure: a congested socket
        // can need a bitrate decrease, but transport LIVE alone must not make
        // missing media eligible. No receiver/playback claim is made here.
        val audioLeg = AudioDeliveryHealth.present(OutputAggregate.OutputStatus(base.label, OutputAggregate.OutputState.LIVE),
            audioRequired, audioEvidence, stats, elapsedMs, socketMs, audioMatch, slot)
        val ready = base.state == OutputAggregate.OutputState.LIVE && phase == CapturePhase.ACTIVE && captureRunning &&
            stats?.event == DeliveryStats.Event.PUBLISH_ACCEPTED && stats.failure == null &&
            currentVideo?.captureSequence != null && audioLeg.state == OutputAggregate.OutputState.LIVE
        return Result(transport, video, audio, output, ready)
    }

    fun shared(base: OutputAggregate.OutputStatus, phase: CapturePhase,
        stats: DeliveryStats.Snapshot?, videoMatch: SharedCodecSocketLineage.Match?,
        audioRequired: Boolean, audioEvidence: AudioDeliveryHealth.Evidence?,
        audioMatch: SharedCodecSocketLineage.Match?, slot: Int, elapsedMs: Long, socketMs: Long,
        lineageMatch: VideoFrameLineage.Match? = null,
        captureRunning: Boolean = phase == CapturePhase.ACTIVE): Result {
        val transport = DeliveryHealth.present(base, stats, socketMs)
        val currentVideo = videoMatch?.takeIf { match ->
            stats != null && socketMs >= 0 && stats.eventMs >= 0 && stats.eventMs <= socketMs &&
                stats.generation > 0 && stats.event == DeliveryStats.Event.PUBLISH_ACCEPTED && stats.failure == null &&
                slot >= 0 && match.destinationSlot == slot && match.media == SharedCodecSocketLineage.Media.VIDEO &&
                match.encoderOwnerId > 0 && match.senderGeneration == stats.generation &&
                match.codecPtsUs >= 0 && match.codecPtsUs == stats.lastVideoMediaPtsUs &&
                match.socketWriteAtMs == stats.lastVideoMediaMs && match.encodedAtMs > stats.eventMs &&
                match.encodedAtMs <= match.socketWriteAtMs && socketMs >= match.socketWriteAtMs &&
                socketMs - match.socketWriteAtMs < 10_000 && socketMs >= match.encodedAtMs &&
                socketMs - match.encodedAtMs < 10_000
        }
        val currentLineage = lineageMatch?.takeIf { match ->
            stats != null && socketMs >= 0 && stats.eventMs >= 0 && stats.eventMs <= socketMs &&
                stats.generation > 0 && stats.event == DeliveryStats.Event.PUBLISH_ACCEPTED && stats.failure == null &&
                slot >= 0 && match.transportGeneration > 0 && match.codecPtsUs >= 0 &&
                (match.captureSequence == null || match.captureSequence > 0) &&
                match.senderGeneration == stats.generation && match.codecPtsUs == stats.lastVideoMediaPtsUs &&
                match.socketWriteAtMs == stats.lastVideoMediaMs && match.encodedAtMs > stats.eventMs &&
                match.encodedAtMs <= match.socketWriteAtMs && socketMs >= match.socketWriteAtMs &&
                socketMs - match.socketWriteAtMs < 10_000 && socketMs >= match.encodedAtMs &&
                socketMs - match.encodedAtMs < 10_000 &&
                (match.captureSequence == null || match.captureAcquiredAtMs?.let { at ->
                    at >= 0 && at <= match.encodedAtMs && socketMs >= at && socketMs - at < 10_000
                } == true)
        }
        val video = SharedMediaEvidence.present(transport, currentVideo, currentLineage)
        val audio = AudioDeliveryHealth.present(video, audioRequired, audioEvidence, stats,
            elapsedMs, socketMs, audioMatch, slot)
        val withCapturePhase = CaptureOutputHealth.present(audio, phase)
        val output = if (phase == CapturePhase.ACTIVE && !captureRunning &&
            withCapturePhase.state in setOf(OutputAggregate.OutputState.LIVE, OutputAggregate.OutputState.DEGRADED))
            withCapturePhase.copy(state = OutputAggregate.OutputState.DEGRADED,
                health = if (withCapturePhase.health == StreamHealth.STALLED || withCapturePhase.health == StreamHealth.DEGRADED)
                    withCapturePhase.health else StreamHealth.UNKNOWN,
                detail = listOf(withCapturePhase.detail, "Current capture progress is unverified.")
                    .filter { it.isNotBlank() }.joinToString(" "))
        else withCapturePhase
        val audioLeg = AudioDeliveryHealth.present(OutputAggregate.OutputStatus(base.label, OutputAggregate.OutputState.LIVE),
            audioRequired, audioEvidence, stats, elapsedMs, socketMs, audioMatch, slot)
        val ready = base.state == OutputAggregate.OutputState.LIVE && phase == CapturePhase.ACTIVE && captureRunning &&
            stats?.event == DeliveryStats.Event.PUBLISH_ACCEPTED && stats.failure == null &&
            currentLineage?.captureSequence != null && audioLeg.state == OutputAggregate.OutputState.LIVE
        return Result(transport, video, audio, output, ready)
    }
}
