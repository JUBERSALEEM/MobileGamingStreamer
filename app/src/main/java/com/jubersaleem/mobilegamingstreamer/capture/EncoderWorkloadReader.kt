package com.jubersaleem.mobilegamingstreamer.capture

import android.media.MediaCodecInfo
import android.media.MediaFormat

/** Invoked before native encoder allocation, off frame loops. Platform evidence only. */
internal object EncoderWorkloadReader {
    fun evaluate(requests: List<EncoderWorkloadAdmission.Request>, thermalStatus: Int?): EncoderWorkloadAdmission.Result {
        val discovered = EncoderCapabilityProbe.listSurfaceAvcEncodersDetailed()
        var complete = discovered.complete
        val candidates = discovered.encoders.mapNotNull { info ->
            try {
                val caps = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                val video = caps.videoCapabilities ?: run { complete = false; return@mapNotNull null }
                EncoderWorkloadAdmission.Encoder(info.name, caps.maxSupportedInstances.takeIf { it > 0 },
                    EncoderWorkloadAdmission.Query { request ->
                        try { video.areSizeAndRateSupported(request.width, request.height, request.fps.toDouble()) &&
                            video.bitrateRange.contains(request.bitrateBps) }
                        catch (_: RuntimeException) { null }
                    },
                    EncoderWorkloadAdmission.Query { request ->
                        try {
                            val points = video.supportedPerformancePoints
                            if (points.isNullOrEmpty()) null else {
                                val needed = MediaCodecInfo.VideoCapabilities.PerformancePoint(request.width, request.height, request.fps)
                                points.any { it.covers(needed) }
                            }
                        } catch (_: RuntimeException) { null }
                    }, capacityKey = info.canonicalName)
            } catch (_: RuntimeException) { complete = false; null }
        }
        return EncoderWorkloadAdmission.evaluate(requests, candidates, thermalStatus, complete)
    }
}
