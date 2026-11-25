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
            return DeviceEncoderEvidence(codecListReadable = false, hardwareAvcEncoders = emptyList())
        }
        val encoders = infos
            .filter { isHardwareSurfaceAvcEncoder(it) }
            .map { info ->
                AvcEncoderFacts(
                    name = info.name,
                    sizeRate = SizeRateQuery { width, height, fps -> sizeRateAnswer(info, width, height, fps) },
                    maxInstances = maxInstances(info)
                )
            }
        return DeviceEncoderEvidence(codecListReadable = true, hardwareAvcEncoders = encoders)
    }

    private fun isHardwareSurfaceAvcEncoder(info: MediaCodecInfo): Boolean = try {
        info.isEncoder &&
            info.isHardwareAccelerated &&
            info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) } &&
            info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                .colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
    } catch (_: Exception) {
        false
    }

    /** null when the platform gives no answer for this size and rate. */
    private fun sizeRateAnswer(info: MediaCodecInfo, width: Int, height: Int, fps: Int): Boolean? = try {
        val video = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities
        video?.areSizeAndRateSupported(width, height, fps.toDouble())
    } catch (_: Exception) {
        null
    }

    private fun maxInstances(info: MediaCodecInfo): Int? = try {
        info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities?.maxSupportedInstances
    } catch (_: Exception) {
        null
    }
}
