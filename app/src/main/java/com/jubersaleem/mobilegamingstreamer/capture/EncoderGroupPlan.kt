package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation
import com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode

/**
 * Video-encoder compatibility grouping.
 *
 * Two destinations share one video encoder only when they produce the SAME encoded
 * picture and bitstream: same scene composition, orientation, resolution, snapped
 * frame rate, effective video bitrate, codec, encoder choice, framing (scaling and
 * crop position) and keyframe cadence.
 *
 * Phase-2 (T18): audio-only fields are deliberately EXCLUDED from this key. Audio is a
 * single shared session-level AAC encoder (one bitrate/sample-rate for the whole session),
 * so incompatible per-destination audio is refused by MediaExecutionConfig, rather than
 * producing a second audio encoder or an unnecessary second VIDEO encoder group. Including audio here was
 * over-conservative: an audio-bitrate-only mismatch was reproduced as two video groups.
 *
 * User-facing compatibility messages (DestinationProfileRules.sameOutput /
 * describeDifference) still describe the FULL profile, including audio, so the UI reports
 * real differences. This key only decides which destinations may share a video encoder.
 */
internal object EncoderGroupPlan {
    data class Member(val id: String, val profile: DestinationProfile, val iframeSeconds: Int)

    /** Video picture/bitstream compatibility key. Audio policy is intentionally absent. */
    data class Key(
        val sceneId: String,
        val orientation: OutputOrientation,
        val quality: String,
        val fps: Int,
        val videoBitrateKbps: Int,
        val videoCodec: String,
        val encoderName: String,
        val scaling: ScalingMode,
        val cropPanPercent: Int,
        val cropTiltPercent: Int,
        val iframeSeconds: Int
    )

    fun key(member: Member): Key {
        val p = member.profile
        return Key(
            sceneId = p.sceneId,
            orientation = p.orientation,
            quality = p.quality,
            fps = DestinationProfileRules.snapFps(p.fps),
            videoBitrateKbps = p.effectiveVideoBitrateKbps(),
            videoCodec = p.videoCodec,
            encoderName = p.encoderName,
            scaling = p.scaling,
            cropPanPercent = p.cropPanPercent,
            cropTiltPercent = p.cropTiltPercent,
            iframeSeconds = EncoderConfig.iframeOrDefault(member.iframeSeconds)
        )
    }

    fun groups(members: List<Member>): List<List<Member>> {
        require(members.map { it.id }.distinct().size == members.size)
        return members.groupBy(::key).values.toList()
    }
}
