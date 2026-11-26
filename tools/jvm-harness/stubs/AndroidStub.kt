package android.media

/**
 * Minimal android.media surface for the local JVM harness. Values
 * are the REAL Android constants (tests pin the app's mirrors
 * against these), so they must never drift.
 */
class MediaRecorder {
    object AudioSource {
        const val DEFAULT = 0
        const val MIC = 1
        const val VOICE_UPLINK = 2
        const val VOICE_DOWNLINK = 3
        const val VOICE_CALL = 4
        const val CAMCORDER = 5
        const val VOICE_RECOGNITION = 6
        const val VOICE_COMMUNICATION = 7
    }
}

/**
 * Codec-query surface for the M2 pre-flight probe. Structural only
 * (the harness never executes device queries): signatures mirror
 * the framework, constants are the real values.
 */
class MediaCodecList(val kind: Int) {
    companion object {
        const val REGULAR_CODECS = 0
        const val ALL_CODECS = 1
    }

    val codecInfos: Array<MediaCodecInfo> get() = emptyArray()
}

class MediaCodecInfo {
    /** The real API returns the codec's name, never null. */
    val name: String get() = ""
    val isEncoder: Boolean get() = false
    val isHardwareAccelerated: Boolean get() = false
    val supportedTypes: Array<String> get() = emptyArray()
    fun getCapabilitiesForType(type: String): CodecCapabilities = CodecCapabilities()

    class CodecCapabilities {
        companion object {
            const val COLOR_FormatSurface = 0x7F000789
        }

        val colorFormats: IntArray get() = IntArray(0)
        val videoCapabilities: VideoCapabilities? get() = null

        /** Simultaneous-instance hint (API 23+). The real API returns a plain Int. */
        val maxSupportedInstances: Int get() = 0
    }

    class VideoCapabilities {
        fun areSizeAndRateSupported(width: Int, height: Int, fps: Double): Boolean = false
    }
}

class MediaFormat {
    companion object {
        const val MIMETYPE_VIDEO_AVC = "video/avc"
    }
}
