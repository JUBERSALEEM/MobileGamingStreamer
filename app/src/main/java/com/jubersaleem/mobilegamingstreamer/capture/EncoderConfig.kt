package com.jubersaleem.mobilegamingstreamer.capture

/**
 * M4 encoder configuration (pure).
 *
 * Verified against RootEncoder 2.8.1 sources (`StreamBase.prepareVideo`
 * → `VideoEncoder.prepareVideoEncoder`): the I-frame interval flows to
 * `MediaFormat.KEY_I_FRAME_INTERVAL`, so 1–4 seconds with a 1-second
 * default is a supported, conservative exposure. A 1-second GOP keeps
 * IDR recovery inside ~1 second after a brief transport interruption and
 * limits P-frame drift on fast gameplay at every rung (720p/1080p/2K).
 * Profile/level
 * parameters exist on the same call but stay at the library default
 * (-1): a forced profile/level pair must match the device codec's
 * advertised `CodecProfileLevel` set or `configure()` fails, and the
 * app has no per-device table — MediaCodec's negotiated default is
 * the compatible choice, and RTMP carriage is profile-agnostic at
 * this layer. See docs/ROADMAP.md (M4) for the full finding.
 *
 * Hardware H.264 stays mandatory (`CodecUtil.CodecType.HARDWARE` at
 * the call site); nothing here changes the codec selection.
 *
 * Pure Kotlin with no Android dependencies.
 */
object EncoderConfig {
    const val DEFAULT_IFRAME_SECONDS = 1
    val IFRAME_OPTIONS = listOf(1, 2, 3, 4)

    /** Coerce a requested interval into the supported 1–4s window. */
    fun iframeOrDefault(requested: Int): Int {
        return if (requested <= 0) DEFAULT_IFRAME_SECONDS else requested.coerceIn(1, 4)
    }

    fun iframeLabel(seconds: Int): String = "$seconds s"
}
