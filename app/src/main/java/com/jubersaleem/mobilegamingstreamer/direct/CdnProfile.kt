package com.jubersaleem.mobilegamingstreamer.direct

/**
 * YouTube `liveStreams.cdn` declaration for the encoder profile this
 * session will actually send.
 *
 * Why this exists: `cdn.format` (e.g. `"1080p"`) is the deprecated
 * shape, and it silently accepts any value while telling YouTube
 * nothing about frame rate. The current API wants three explicit
 * fields:
 *
 * ```
 * "cdn": { "resolution": "1440p", "frameRate": "60fps", "ingestionType": "rtmp" }
 * ```
 *
 * It is also where the "declared profile vs. actual profile" trap
 * lives. YouTube accepts a declaration that does not match the
 * encoded output, so a mismatch produces no error at insert time — it
 * surfaces later as a transcode/quality mismatch nobody can diagnose.
 * This type is therefore built from the same quality/fps values the
 * capture pipeline uses, and [of] is the only place a rendition is
 * chosen.
 *
 * Pure Kotlin with no Android dependencies.
 */
data class CdnProfile(
    /** The encoder's real height, one of [RESOLUTIONS]. */
    val resolution: String,
    /** The encoder's real rate, one of [FRAME_RATES]. */
    val frameRate: String,
    val ingestionType: String = INGESTION_TYPE_RTMP
) {
    /** True when both fields are values the API documents. */
    val valid: Boolean
        get() = resolution in RESOLUTIONS && frameRate in FRAME_RATES &&
            ingestionType == INGESTION_TYPE_RTMP

    /** `{"resolution":"…","frameRate":"…","ingestionType":"rtmp"}` */
    fun toJson(): String =
        "{\"resolution\":\"$resolution\",\"frameRate\":\"$frameRate\"," +
            "\"ingestionType\":\"$ingestionType\"}"

    /** Short diagnostic label ("1440p60"); never carries key material. */
    val label: String
        get() = resolution + frameRate.removeSuffix("fps")

    companion object {
        /** YouTube's accepted `cdn.ingestionType` values (RTMP covers RTMPS). */
        const val INGESTION_TYPE_RTMP = "rtmp"

        /** `cdn.resolution` values YouTube accepts, highest first. */
        val RESOLUTIONS = listOf("1440p", "1080p", "720p", "480p", "360p", "240p")

        /** `cdn.frameRate` values YouTube accepts. */
        val FRAME_RATES = listOf("60fps", "30fps")

        /**
         * The declaration for a selected quality/fps pair.
         *
         * [fps] is snapped onto the documented 30/60 ladder by
         * [frameRateOf], the same rule the encoder ladder applies, so
         * the two can never disagree. An unknown quality falls back to
         * the app's default rather than declaring a value YouTube
         * would reject.
         */
        fun of(quality: String, fps: Int): CdnProfile {
            val resolution = if (quality in RESOLUTIONS) quality else "1080p"
            return CdnProfile(resolution = resolution, frameRate = frameRateOf(fps))
        }

        /** Snap an arbitrary rate onto YouTube's 30/60 ladder. */
        fun frameRateOf(fps: Int): String = if (fps >= 60) "60fps" else "30fps"

        /**
         * Stable wire form for crossing a component boundary
         * (diagnostics, intents): `"<resolution>|<frameRate>"`. Never
         * contains key material.
         */
        fun encode(profile: CdnProfile): String = profile.resolution + "|" + profile.frameRate

        /**
         * Parse [encode] output. Anything unrecognized (blank,
         * truncated, a value this build does not know) falls back to
         * the default rather than throwing: a corrupt extra must never
         * break a GO LIVE, and the fallback is still a VALID
         * declaration, never an invented one.
         */
        fun decode(raw: String?, fallback: CdnProfile = of("1080p", 30)): CdnProfile {
            if (raw.isNullOrBlank()) return fallback
            val parts = raw.split('|')
            if (parts.size != 2) return fallback
            val candidate = CdnProfile(resolution = parts[0], frameRate = parts[1])
            return if (candidate.valid) candidate else fallback
        }
    }
}
