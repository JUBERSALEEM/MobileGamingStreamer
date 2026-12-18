package com.jubersaleem.mobilegamingstreamer.capture

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat

/**
 * Thin platform reader: turns the codec list into [DeviceEncoderEvidence].
 *
 * Read-only. It creates no encoder and runs no hidden test, so it is safe during
 * a live broadcast. Every failure is mapped to "no answer" (UNKNOWN), never to a pass.
 */
object EncoderEvidenceReader {

    fun read(): DeviceEncoderEvidence {
        val infos: Array<MediaCodecInfo> = try {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        } catch (_: Exception) {
            return DeviceEncoderEvidence(
                codecListReadable = false,
                hardwareAvcEncoders = emptyList(),
                initResults = EncoderCapabilityProbe.initResultsSnapshot()
            )
        }
        val encoders = mutableListOf<AvcEncoderFacts>()
        val softwareEncoders = mutableListOf<AvcEncoderFacts>()
        var unclassified = false
        for (info in infos) {
            when (isHardwareSurfaceAvcEncoder(info)) {
                true -> try {
                    encoders += AvcEncoderFacts(
                        name = info.name,
                        sizeRate = SizeRateQuery { width, height, fps -> sizeRateAnswer(info, width, height, fps) },
                        maxInstances = maxInstances(info),
                        performancePoint = performancePointQuery(info)
                    )
                } catch (_: Exception) { unclassified = true }
                null -> unclassified = true
                false -> {
                    // A software surface-AVC encoder whose classification could not
                    // be read is NOT a refusal: an unreadable codec is unknown, not
                    // absent. Only a verified-false or a verified-true classification
                    // may contribute to the answer.
                    when (isSoftwareSurfaceAvcEncoder(info)) {
                        true -> try {
                            softwareEncoders += AvcEncoderFacts(
                                name = info.name,
                                sizeRate = SizeRateQuery { width, height, fps -> sizeRateAnswer(info, width, height, fps) },
                                maxInstances = maxInstances(info)
                            )
                        } catch (_: Exception) { unclassified = true }
                        null -> unclassified = true
                        false -> { }
                    }
                }
            }
        }
        return DeviceEncoderEvidence(
            codecListReadable = true,
            hardwareAvcEncoders = encoders,
            unclassifiedCodecs = unclassified,
            initResults = EncoderCapabilityProbe.initResultsSnapshot(
                EncoderCapabilityProbe.deviceContextFingerprint(infos, codecListReadable = true)
            ),
            softwareAvcEncoders = softwareEncoders
        )
    }

    /** A failed codec query cannot establish that this codec is ineligible. */
    private fun isHardwareSurfaceAvcEncoder(info: MediaCodecInfo): Boolean? = try {
        info.isEncoder &&
            info.isHardwareAccelerated &&
            info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) } &&
            info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                .colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
    } catch (_: Exception) {
        null
    }

    private fun isSoftwareSurfaceAvcEncoder(info: MediaCodecInfo): Boolean? = try {
        info.isEncoder &&
            !info.isHardwareAccelerated &&
            info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) } &&
            info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                .colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
    } catch (_: Exception) {
        null
    }

    /** null when the platform gives no answer for this size and rate. */
    private fun sizeRateAnswer(info: MediaCodecInfo, width: Int, height: Int, fps: Int): Boolean? = try {
        val video = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities
        video?.areSizeAndRateSupported(width, height, fps.toDouble())
    } catch (_: Exception) {
        null
    }

    /**
     * Simultaneous-instance hint: `MediaCodecInfo.CodecCapabilities.getMaxSupportedInstances()`
     * (added in API 23; this app's minSdk is 29). It is declared on CodecCapabilities, not on
     * VideoCapabilities. The platform documents it as a hint for an upper bound. A missing or
     * non-positive answer is null (UNKNOWN), never a substituted limit.
     */
    private fun maxInstances(info: MediaCodecInfo): Int? = try {
        info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
            .maxSupportedInstances
            .takeIf { it > 0 }
    } catch (_: Exception) {
        null
    }

    /**
     * Real-time performance-point coverage (`VideoCapabilities.getSupportedPerformancePoints()`,
     * added in API 29). Returns null when the codec does not report performance points.
     */
    private fun performancePointQuery(info: MediaCodecInfo): SizeRateQuery? = try {
        val points = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
            .videoCapabilities
            ?.supportedPerformancePoints
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        SizeRateQuery { width, height, fps ->
            try {
                val target = MediaCodecInfo.VideoCapabilities.PerformancePoint(width, height, fps)
                points.any { it.covers(target) }
            } catch (_: Exception) {
                null
            }
        }
    } catch (_: Exception) {
        null
    }
}
