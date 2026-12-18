package com.jubersaleem.mobilegamingstreamer.capture

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import java.security.MessageDigest
import java.util.Locale

/**
 * M2 pre-flight encoder capability probe (Android thin layer).
 *
 * Enumerates hardware AVC encoders with a surface-input color format
 * — the same filter [H264SurfaceEncoder] has always used, now shared
 * — and answers [VideoCapabilityGate] through
 * `VideoCapabilities.areSizeAndRateSupported`. Runs on a background
 * thread (MediaCodecList queries can take tens of ms); advertised results
 * are cached per process per orientation, while real init outcomes live in
 * a separate bounded ledger fenced to the active capture session.
 *
 * Honest states: a combo is SUPPORTED only when a readable encoder
 * reports it, UNSUPPORTED only when every readable encoder declines
 * it, and UNKNOWN when nothing could be read (empty list, exception).
 * UNKNOWN is never reported as SUPPORTED. It stays selectable so a
 * broken probe never blocks streaming, and the prepare-and-fallback
 * ladder stays authoritative regardless.
 */
object EncoderCapabilityProbe {
    private val cacheLock = Any()
    private val initResultLedger = EncoderInitResultLedger()
    /** Diagnostic capture sessions use negative IDs; broadcast ASI sessions use positive IDs. */
    private val standaloneSessionIds = java.util.concurrent.atomic.AtomicLong(Long.MIN_VALUE)

    @Volatile
    private var cachedPortrait: Map<String, CapabilityState>? = null

    @Volatile
    private var cachedLandscape: Map<String, CapabilityState>? = null

    /** Start a fresh, session-fenced epoch for real MediaCodec configure/start evidence. */
    internal fun beginInitSession(sessionId: Long) {
        initResultLedger.beginSession(sessionId, currentDeviceContextFingerprint())
        invalidateProbeCache()
    }

    /** Stop accepting evidence from the session while keeping its completed snapshot readable. */
    internal fun retireInitSession(sessionId: Long): Boolean {
        val retired = initResultLedger.retireSession(sessionId)
        if (retired) invalidateProbeCache()
        return retired
    }

    /** Reserve a real codec initialization attempt for one exact configuration. */
    internal fun beginInitAttempt(
        sessionId: Long,
        width: Int,
        height: Int,
        fps: Int,
        configurationContext: String = ""
    ): EncoderInitResultLedger.AttemptToken? =
        initResultLedger.beginAttempt(sessionId, width, height, fps, configurationContext)

    /** Complete only the session's exact issued attempt; stale completions are ignored. */
    internal fun completeInitAttempt(
        token: EncoderInitResultLedger.AttemptToken?,
        state: CapabilityState
    ): Boolean {
        val completed = initResultLedger.complete(token, state)
        if (completed) invalidateProbeCache()
        return completed
    }

    /** Abandon a reservation when no configure/start verdict was obtained. */
    internal fun cancelInitAttempt(token: EncoderInitResultLedger.AttemptToken?): Boolean =
        initResultLedger.cancel(token)

    /** Snapshot of completed init evidence for this device/encoder inventory. */
    fun initResultsSnapshot(deviceContext: String? = null): Map<String, CapabilityState> =
        initResultLedger.snapshot(deviceContext)

    /**
     * Contextual fence for the device and advertised codec inventory. A system
     * image, ABI, encoder inventory, or format-contract change invalidates old
     * init results instead of reusing them as if they still applied.
     */
    internal fun deviceContextFingerprint(
        infos: Array<MediaCodecInfo>,
        codecListReadable: Boolean = true
    ): String = buildDeviceContextFingerprint(infos, codecListReadable)

    private fun currentDeviceContextFingerprint(): String {
        val infos = try {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        } catch (_: Exception) {
            return buildDeviceContextFingerprint(emptyArray(), codecListReadable = false)
        }
        return buildDeviceContextFingerprint(infos, codecListReadable = true)
    }

    private fun buildDeviceContextFingerprint(
        infos: Array<MediaCodecInfo>,
        codecListReadable: Boolean
    ): String {
        val inventory = infos.map { info ->
            val name = try { info.name } catch (_: Exception) { "<unknown-name>" }
            val encoder = try { info.isEncoder.toString() } catch (_: Exception) { "?" }
            val hardware = try { info.isHardwareAccelerated.toString() } catch (_: Exception) { "?" }
            val types = try {
                info.supportedTypes.map { it.lowercase(Locale.ROOT) }.sorted().joinToString(",")
            } catch (_: Exception) { "?" }
            "$name|$encoder|$hardware|$types"
        }.sorted()
        val raw = buildString {
            append(Build.FINGERPRINT).append('\n')
            append(Build.DEVICE).append('|').append(Build.MANUFACTURER).append('|').append(Build.MODEL).append('\n')
            append(Build.VERSION.SDK_INT).append('|').append(Build.SUPPORTED_ABIS.joinToString(",")).append('\n')
            append("codec-list-readable=").append(codecListReadable).append('\n')
            append(EncoderInitConfigurationContext.FORMAT_VERSION).append('\n')
            inventory.forEach { append(it).append('\n') }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> "%02x".format(Locale.ROOT, byte.toInt() and 0xff) }
    }

    /** Unique namespace for diagnostic H.264 sessions, disjoint from positive ASI IDs. */
    internal fun newStandaloneInitSessionId(): Long = standaloneSessionIds.incrementAndGet()

    private fun invalidateProbeCache() {
        synchronized(cacheLock) {
            cachedPortrait = null
            cachedLandscape = null
        }
    }

    /**
     * Hardware AVC encoders usable for surface input, best-first in
     * system order. Shared with [H264SurfaceEncoder.selectEncoder].
     */
    data class SurfaceEncoderList(val encoders: List<MediaCodecInfo>, val complete: Boolean)

    /** Preserve discovery failures: an unreadable codec is not evidence of absence. */
    fun listSurfaceAvcEncodersDetailed(): SurfaceEncoderList {
        var complete = true
        val encoders = try {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { info ->
                try {
                    info.isEncoder && info.isHardwareAccelerated &&
                        info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) } &&
                        info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                            .colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                } catch (_: RuntimeException) { complete = false; false }
            }.distinctBy { it.name }
        } catch (_: Exception) { complete = false; emptyList() }
        return SurfaceEncoderList(encoders, complete)
    }

    fun listSurfaceAvcEncoders(): List<MediaCodecInfo> = listSurfaceAvcEncodersDetailed().encoders

    /** Surface-capable software AVC encoders for fallback when hardware encoders decline or fail init. */
    fun listSoftwareSurfaceAvcEncodersDetailed(): SurfaceEncoderList {
        var complete = true
        val encoders = try {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { info ->
                try {
                    info.isEncoder && !info.isHardwareAccelerated &&
                        info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) } &&
                        info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                            .colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                } catch (_: RuntimeException) { complete = false; false }
            }.distinctBy { it.name }
        } catch (_: Exception) { complete = false; emptyList() }
        return SurfaceEncoderList(encoders, complete)
    }

    fun listSoftwareSurfaceAvcEncoders(): List<MediaCodecInfo> = listSoftwareSurfaceAvcEncodersDetailed().encoders

    /**
     * Tri-state answer for one combo across the listed encoders: true when any
     * readable encoder reports it, false when readable encoders all decline it,
     * null when no encoder gave a readable answer.
     */
    fun comboAnswer(encoders: List<MediaCodecInfo>, width: Int, height: Int, fps: Int): Boolean? {
        var answered = false
        var missing = false
        for (info in encoders) {
            try {
                val video = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                    .videoCapabilities
                if (video == null) { missing = true; continue }
                val ok = video.areSizeAndRateSupported(width, height, fps.toDouble())
                answered = true
                if (ok) return true
            } catch (_: Exception) {
                missing = true
            }
        }
        return if (answered && !missing) false else null
    }

    /** True when any listed encoder reports this size+rate combo. */
    fun isComboSupported(
        encoders: List<MediaCodecInfo>,
        width: Int,
        height: Int,
        fps: Int
    ): Boolean = comboAnswer(encoders, width, height, fps) == true

    /** Synchronous honest probe (call off the main thread). Cached for callers
     * without a fresh snapshot. A supplied snapshot bypasses that cache, so a
     * refreshed Activity review and its editor labels use the same evidence. */
    fun probeStates(portrait: Boolean, snapshot: DeviceEncoderEvidence? = null): Map<String, CapabilityState> {
        if (snapshot == null) synchronized(cacheLock) {
            val cached = if (portrait) cachedPortrait else cachedLandscape
            if (cached != null) return cached
        }
        val result = try {
            val evidence = snapshot ?: EncoderEvidenceReader.read()
            VideoCapabilityGate.probeStates(portrait) { width, height, fps ->
                val hw = CapabilityRules.effective(evidence, width, height, fps)
                val state = if (hw == CapabilityState.UNSUPPORTED && evidence.softwareAvcEncoders.isNotEmpty() &&
                    fps <= 30 && width * height <= 1280 * 720
                ) {
                    CapabilityRules.softwareFallback(evidence, width, height, fps)
                } else hw
                when (state) {
                    CapabilityState.SUPPORTED -> true
                    CapabilityState.UNSUPPORTED -> false
                    CapabilityState.UNKNOWN, CapabilityState.NOT_TESTED -> null
                }
            }
        } catch (_: Exception) {
            VideoCapabilityGate.unknownStates()
        }
        if (snapshot == null) synchronized(cacheLock) {
            if (portrait) cachedPortrait = result else cachedLandscape = result
        }
        return result
    }

    /**
     * Selectable view of [probeStates]: every combo that is not UNSUPPORTED.
     * This is an enable decision only. It is never a capability claim.
     */
    fun probe(portrait: Boolean): Map<String, Boolean> =
        probeStates(portrait).mapValues { it.value != CapabilityState.UNSUPPORTED }
}
