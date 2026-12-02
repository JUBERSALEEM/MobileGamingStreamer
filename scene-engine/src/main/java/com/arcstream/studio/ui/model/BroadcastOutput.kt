package com.arcstream.studio.ui.model

/**
 * The broadcast output: what resolution and frame rate the encoder is asked for.
 *
 * Deliberately **independent of the phone's display**. The display's own resolution is the capture source's
 * problem, not the output's. Mixing the two is how a stream ends up at whatever the device happens to measure.
 *
 * The canvas's aspect decides the *shape*, this decides the *size*. A 9:16 canvas can publish at 1440×2560,
 * 1080×1920 or 720×1280; the landscape canvas gets the corresponding shapes. A mismatched pair would stretch
 * or letterbox the composition — neither of which is an output the user chose.
 */
enum class OutputResolution(val width: Int, val height: Int, val portrait: Boolean) {
    P1440(1440, 2560, true),
    P1080(1080, 1920, true),
    P720(720, 1280, true),
    L1440(2560, 1440, false),
    L1080(1920, 1080, false),
    L720(1280, 720, false);

    val pixels: String get() = "$width × $height"
    val ratio: Float get() = width.toFloat() / height

    companion object {
        /** Highest listed shape; actual encoder support is checked separately before the launch is enabled. */
        fun forCanvas(aspect: SceneAspect): List<OutputResolution> =
            entries.filter { it.portrait == aspect.portrait }.sortedByDescending { it.height }

        fun defaultFor(aspect: SceneAspect): OutputResolution = forCanvas(aspect).first()
    }
}

/**
 * A quality profile, as a starting point rather than a promise.
 *
 * [fps] and [bitrateKbps] are what the profile *asks for*; [BroadcastQuality.resolve] checks them against the
 * encoder's own advertised capabilities and returns what will actually be used. A profile that cannot be
 * met is downgraded with a stated reason, never silently "succeeded".
 */
enum class BroadcastProfile(
    val label: String,
    val detail: String,
    val targetLongSide: Int,
    val fps: Int,
    val bitrateKbps: Int,
    val keyframeSeconds: Int
) {
    LOW("Low", "720p · 30 · light on data", 720, 30, 2500, 2),
    BALANCED("Balanced", "720p · 30 · steady", 1280, 30, 4000, 2),
    HIGH("High", "1080p · 30 · sharp", 1920, 30, 6000, 2),
    HIGH_FPS("High FPS", "720p · 60 · motion", 720, 60, 5000, 1),
    QHD_60("QHD · 60 fps", "1440p · 60 · high bandwidth", 2560, 60, 20000, 2);

    /** The resolution this profile wants on a given canvas, before capability checks. */
    fun resolutionFor(aspect: SceneAspect): OutputResolution =
        OutputResolution.forCanvas(aspect).minByOrNull {
            kotlin.math.abs(maxOf(it.width, it.height) - targetLongSide)
        }
            ?: OutputResolution.defaultFor(aspect)
}

/** The concrete, validated configuration a broadcast will run at. */
data class BroadcastOutput(
    val resolution: OutputResolution,
    val fps: Int,
    val bitrateKbps: Int,
    val keyframeSeconds: Int,
    /** Set when the requested profile had to be reduced, in words the user can read. */
    val adjustment: String? = null
) {
    /** The `MediaFormat` keyframe interval, in frames. */
    val keyframeFrames: Int get() = (fps * keyframeSeconds).coerceAtLeast(fps)
}

/**
 * Picks a configuration the device can actually encode.
 *
 * Capability data comes from `MediaCodecInfo` through [EncoderCapabilities], an interface rather than a
 * direct call so this whole decision is testable on the JVM: the encoder's published limits are numbers, and
 * choosing between them is arithmetic that must not need a device to check.
 */
object BroadcastQuality {

    /** What an encoder advertises, in the terms this decision needs. */
    interface EncoderCapabilities {
        val maxWidth: Int
        val maxHeight: Int
        val maxFps: Int
        /** Bits per second the encoder is documented to accept, or null when it does not say. */
        val maxBitrate: Int?

        /** Exact orientation-aware capability check; implementations may support rotated dimensions. */
        fun supports(width: Int, height: Int, fps: Int): Boolean =
            width <= maxWidth && height <= maxHeight && fps <= maxFps

        companion object {
            /** What to assume when nothing could be queried — the lowest common denominator, not a guess upward. */
            val CONSERVATIVE = object : EncoderCapabilities {
                override val maxWidth = 1280
                override val maxHeight = 1280
                override val maxFps = 30
                override val maxBitrate: Int? = 4_000_000
            }
        }
    }

    /**
     * Resolves a profile against capabilities.
     *
     * The order is deliberate: resolution first (an encoder that cannot take 1080p is not helped by fewer
     * frames), then frame rate, then bitrate. Each reduction is recorded so the UI can say what happened
     * rather than presenting a downgraded stream as the requested one.
     */
    fun resolve(
        profile: BroadcastProfile,
        canvas: SceneAspect,
        capabilities: EncoderCapabilities
    ): BroadcastOutput {
        val notes = mutableListOf<String>()

        val wanted = profile.resolutionFor(canvas)
        val capabilityFps = minOf(profile.fps, capabilities.maxFps)
        val available = OutputResolution.forCanvas(canvas)
            .filter { capabilities.supports(it.width, it.height, capabilityFps) }
            .sortedByDescending { it.height }
        val fits = wanted in available
        val resolution = if (fits) {
            wanted
        } else {
            // Take the largest the encoder does accept. If it accepts nothing on this canvas, the smallest
            // canvas resolution is attempted anyway and said so — a stream that fails at init with a clear
            // note is better than one silently running at a shape nobody asked for.
            available.firstOrNull() ?: wanted
        }
        if (!fits) {
            notes += if (resolution != wanted) {
                "${wanted.pixels} not supported, using ${resolution.pixels}"
            } else {
                "${wanted.pixels} is not advertised; attempting the requested size without a downgrade"
            }
        }

        val fps = if (profile.fps <= capabilities.maxFps) {
            profile.fps
        } else {
            notes += "${profile.fps} fps not supported, using ${capabilities.maxFps}"
            capabilities.maxFps
        }

        // Bitrate is scaled with the frame rate: asking for 60 fps' worth of bits at 30 wastes the link,
        // and asking for 30 fps' worth at 60 starves every frame.
        var bitrate = if (fps < profile.fps) {
            (profile.bitrateKbps * fps / profile.fps).coerceAtLeast(1200)
        } else {
            profile.bitrateKbps
        }
        val ceiling = capabilities.maxBitrate
        if (ceiling != null && bitrate * 1000 > ceiling) {
            val capped = ceiling / 1000
            notes += "bitrate capped at ${capped} kbps by the encoder"
            bitrate = capped
        }

        return BroadcastOutput(
            resolution = resolution,
            fps = fps,
            bitrateKbps = bitrate,
            keyframeSeconds = profile.keyframeSeconds,
            adjustment = notes.takeIf { it.isNotEmpty() }?.joinToString(" · ")
        )
    }
}
