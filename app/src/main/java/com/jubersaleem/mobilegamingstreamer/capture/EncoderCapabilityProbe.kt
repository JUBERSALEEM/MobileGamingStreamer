package com.jubersaleem.mobilegamingstreamer.capture

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat

/**
 * M2 pre-flight encoder capability probe (Android thin layer).
 *
 * Enumerates hardware AVC encoders with a surface-input color format
 * — the same filter [H264SurfaceEncoder] has always used, now shared
 * — and answers [VideoCapabilityGate] through
 * `VideoCapabilities.areSizeAndRateSupported`. Runs on a background
 * thread (MediaCodecList queries can take tens of ms); results are
 * cached per process per orientation. Any failure yields the
 * fail-open map (everything enabled): a broken probe must never
 * disable options or block streaming, and the prepare-and-fallback
 * ladder stays authoritative regardless.
 */
object EncoderCapabilityProbe {
    private val cacheLock = Any()

    @Volatile
    private var cachedPortrait: Map<String, Boolean>? = null

    @Volatile
    private var cachedLandscape: Map<String, Boolean>? = null

    /**
     * Hardware AVC encoders usable for surface input, best-first in
     * system order. Shared with [H264SurfaceEncoder.selectEncoder].
     */
    fun listSurfaceAvcEncoders(): List<MediaCodecInfo> {
        return try {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { info ->
                    info.isEncoder &&
                        info.isHardwareAccelerated &&
                        info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) } &&
                        info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                            .colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** True when any listed encoder reports this size+rate combo. */
    fun isComboSupported(
        encoders: List<MediaCodecInfo>,
        width: Int,
        height: Int,
        fps: Int
    ): Boolean {
        for (info in encoders) {
            try {
                val video = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                    .videoCapabilities ?: continue
                if (video.areSizeAndRateSupported(width, height, fps.toDouble())) return true
            } catch (_: Exception) {
                continue
            }
        }
        return false
    }

    /** Synchronous probe (call off the main thread). Cached. */
    fun probe(portrait: Boolean): Map<String, Boolean> {
        synchronized(cacheLock) {
            val cached = if (portrait) cachedPortrait else cachedLandscape
            if (cached != null) return cached
        }
        val result = try {
            val encoders = listSurfaceAvcEncoders()
            if (encoders.isEmpty()) {
                VideoCapabilityGate.allSupported()
            } else {
                VideoCapabilityGate.probeAll(portrait) { width, height, fps ->
                    isComboSupported(encoders, width, height, fps)
                }
            }
        } catch (_: Exception) {
            VideoCapabilityGate.allSupported()
        }
        synchronized(cacheLock) {
            if (portrait) cachedPortrait = result else cachedLandscape = result
        }
        return result
    }
}
