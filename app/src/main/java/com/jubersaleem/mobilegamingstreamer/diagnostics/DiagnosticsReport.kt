package com.jubersaleem.mobilegamingstreamer.diagnostics

import com.jubersaleem.mobilegamingstreamer.capture.sanitizeDiagnosticText

/**
 * G6 phone-only diagnostics report (pure builder).
 *
 * Renders the exportable plain-text report the user copies/shares
 * from the Tools page without a computer: app/build identity,
 * redacted destination roster, session lifecycle transitions,
 * STOP/cancellation events, projection/encoder results, frame
 * production, per-output connection truth, YouTube error categories,
 * chat worker truth, and quota ledger state with timestamps.
 *
 * Phase 03B follow-up adds typed, optional evidence sections for
 * framing, rendering, encoding, per-destination transport, audio and
 * health. Every field is sourced from session-scoped counters or system
 * identity; absent measurements render `NOT AVAILABLE`, never an
 * invented number or a claim of receiver playback.
 *
 * Privacy (pinned by tests): the inputs carry NO key material — keys
 * and tokens never enter this builder (callers pass presence flags
 * and redacted labels only) — and every free-text detail passes
 * through [sanitizeDiagnosticText] at render time, so a stray URL or
 * `key=` fragment collapses to a placeholder even if a caller slips.
 *
 * Pure Kotlin with no Android dependencies.
 */
object DiagnosticsReport {
    /** Marker used whenever a measurement is genuinely unavailable. */
    const val NOT_AVAILABLE = "NOT AVAILABLE"

    /** One redacted destination row (key-free by construction). */
    data class DestinationRow(
        val label: String,
        val kind: String,
        /** e.g. CONFIGURED / MISSING_KEY / NOT_CONNECTED. */
        val status: String,
        /** Last session output state, or null outside a session. */
        val outputState: String? = null,
        /** Optional requested codec identity (never a verified encoder claim). */
        val selectedCodec: String? = null,
        /** Optional codec-output-verified codec identity, else NOT AVAILABLE. */
        val verifiedCodec: String? = null
    )

    /** One lifecycle/session incident (details are sanitized). */
    data class Incident(
        /** Session-relative seconds (negative = unknown). */
        val offsetSec: Long,
        val id: String,
        val detail: String
    )

    /** Build and device identity; only fields actually supplied are printed. */
    data class DeviceEvidence(
        val versionName: String? = null,
        val versionCode: Long? = null,
        val androidApi: Int? = null,
        val deviceModel: String? = null,
        val abi: String? = null,
        val encoderIdentity: String? = null,
        val codec: String? = null,
        val selectedWidth: Int? = null,
        val selectedHeight: Int? = null,
        val selectedFps: Int? = null
    )

    /** Resolved geometry for one output; all rectangles in top-left pixels.
     * Canvas dimensions are verified codec/capture evidence only, never a
     * requested profile silently promoted to a verified encoder canvas. */
    data class FramingEvidence(
        val sourceWidth: Int? = null,
        val sourceHeight: Int? = null,
        val canvasWidth: Int? = null,
        val canvasHeight: Int? = null,
        val scaling: String? = null,
        val rotationDegrees: Int? = null,
        val cropRect: String? = null,
        val destinationRect: String? = null,
        val encoderWidth: Int? = null,
        val encoderHeight: Int? = null,
        val frameSizeMismatch: Boolean? = null,
        /** Isolated framing for this destination, not a multi-destination blend. */
        val isolatedDestination: Boolean? = null,
        /** Basis for sourceWidth/sourceHeight: PRODUCER_MEASURED, CODEC_CANVAS_ONLY or NOT_AVAILABLE. */
        val sourceDimensionsBasis: String? = null,
        /** Basis for the geometry shown here (producer-measured vs codec-canvas-only). */
        val geometryEvidenceBasis: String? = null
    )

    /** Local rendering evidence; stage event rates are not receiver FPS. */
    data class RenderingEvidence(
        val renderedFrames: Long? = null,
        val localRenderCadenceFps: Double? = null,
        val droppedFrames: Long? = null,
        val gpuTimingMs: Double? = null,
        val eglContextLossCount: Int? = null,
        val shaderOrRenderErrorCount: Int? = null,
        val stageEventCounts: List<String> = emptyList()
    )

    /** Local codec evidence; configured and encoded bitrates are distinct. */
    data class EncoderEvidence(
        val encodedFrames: Long? = null,
        val localEncodedFps: Double? = null,
        val encoderQueueDepth: Int? = null,
        val ptsProgression: String? = null,
        val encoderErrorCount: Int? = null,
        val encoderRecreationCount: Int? = null,
        val configuredBitrateBps: Long? = null,
        val encodedBitrateBps: Long? = null
    )

    /** Per-destination transport evidence; no credentials or endpoints. */
    data class TransportEvidence(
        val slot: Int,
        val state: String? = null,
        val videoBytesWritten: Long? = null,
        val confirmedVideoProgress: Boolean? = null,
        val writeFailureCount: Int? = null,
        val queueDepth: Int? = null,
        val writeIntervalMeanMs: Double? = null,
        val reconnectAttempts: Int? = null,
        val recoveryResult: String? = null,
        val stalledMs: Long? = null,
        val deliveredBitrateBps: Long? = null,
        /** MATCH / MISMATCH / UNKNOWN from independently captured authoritative generation. */
        val generationMatch: String? = null
    )

    /** Audio route/progress evidence; no microphone content. */
    data class AudioEvidence(
        val source: String? = null,
        val route: String? = null,
        val encodingStatus: String? = null,
        val packetProgress: Long? = null,
        val timestampDiscontinuities: Long? = null,
        val avSyncEvidence: String? = null
    )

    /** Process health evidence already supported by the phone recorder. */
    data class HealthEvidence(
        val cpuMs: Long? = null,
        val pssKb: Int? = null,
        val thermalStatus: String? = null,
        val gcCount: Long? = null,
        val workloadAdmissionEvents: Long? = null,
        val watchdogTransitions: Long? = null,
        val captureInterruptions: Long? = null
    )

    /** Optional structured evidence assembled from real session counters. */
    data class Evidence(
        val device: DeviceEvidence? = null,
        val framing: FramingEvidence? = null,
        val rendering: RenderingEvidence? = null,
        val encoder: EncoderEvidence? = null,
        val transport: List<TransportEvidence> = emptyList(),
        val audio: AudioEvidence? = null,
        val health: HealthEvidence? = null
    )

    /** All report inputs (assembled by the Android collector). */
    data class Input(
        val appVersion: String,
        val buildFingerprint: String,
        val packageName: String,
        val signingSha1: String,
        val generatedAtIso: String,
        val destinations: List<DestinationRow> = emptyList(),
        val selectionLine: String = "",
        val sessionId: String = "",
        val lifecycleLine: String = "",
        val incidents: List<Incident> = emptyList(),
        val stopEvents: List<String> = emptyList(),
        val projectionLine: String = "",
        val encoderLine: String = "",
        val framesLine: String = "",
        val outputsLine: String = "",
        val youTubeErrorsLine: String = "",
        val chatLine: String = "",
        val quotaLine: String = "",
        val evidence: Evidence? = null
    )

    /** Render the full report. Never throws. */
    fun render(input: Input): String {
        return try {
            build(input)
        } catch (_: Exception) {
            "MGS diagnostics unavailable (report render failed)."
        }
    }

    private fun build(input: Input): String {
        val lines = StringBuilder()
        lines.appendLine("MGS diagnostics — ${safe(input.generatedAtIso)}")
        lines.appendLine("App ${safe(input.appVersion)} • ${safe(input.buildFingerprint)}")
        lines.appendLine("Package ${safe(input.packageName)}")
        lines.appendLine("Signing SHA-1 ${safe(input.signingSha1)}")
        lines.appendLine("Selection: ${safe(input.selectionLine).ifBlank { "none" }}")
        if (input.destinations.isEmpty()) {
            lines.appendLine("Destinations: none configured")
        } else {
            lines.appendLine("Destinations:")
            for (destination in input.destinations) {
                val output = if (destination.outputState.isNullOrBlank()) {
                    ""
                } else {
                    " • output ${safe(destination.outputState)}"
                }
                val codec = if (destination.selectedCodec == null && destination.verifiedCodec == null) {
                    ""
                } else {
                    " • codec ${v(destination.verifiedCodec ?: NOT_AVAILABLE)} (selected ${v(destination.selectedCodec ?: NOT_AVAILABLE)})"
                }
                lines.appendLine(
                    "  - ${safe(destination.label)} [${safe(destination.kind)}] " +
                        safe(destination.status) + output + codec
                )
            }
        }
        if (input.sessionId.isNotBlank()) lines.appendLine("Session: ${safe(input.sessionId)}")
        if (input.lifecycleLine.isNotBlank()) {
            lines.appendLine("Lifecycle: ${safe(input.lifecycleLine)}")
        }
        if (input.projectionLine.isNotBlank()) {
            lines.appendLine("Projection: ${safe(input.projectionLine)}")
        }
        if (input.encoderLine.isNotBlank()) lines.appendLine("Encoder: ${safe(input.encoderLine)}")
        if (input.framesLine.isNotBlank()) lines.appendLine("Frames: ${safe(input.framesLine)}")
        if (input.outputsLine.isNotBlank()) lines.appendLine("Outputs: ${safe(input.outputsLine)}")
        if (input.youTubeErrorsLine.isNotBlank()) {
            lines.appendLine("YouTube errors: ${safe(input.youTubeErrorsLine)}")
        }
        if (input.chatLine.isNotBlank()) lines.appendLine("Chat: ${safe(input.chatLine)}")
        if (input.quotaLine.isNotBlank()) lines.appendLine("Quota: ${safe(input.quotaLine)}")
        if (input.stopEvents.isNotEmpty()) {
            lines.appendLine("Stop/cancel events:")
            for (event in input.stopEvents) lines.appendLine("  - ${safe(event)}")
        }
        if (input.incidents.isEmpty()) {
            lines.appendLine("Session incidents: none recorded")
        } else {
            lines.appendLine("Session incidents:")
            for (incident in input.incidents) {
                val offset = if (incident.offsetSec < 0L) "+?s" else "+${incident.offsetSec}s"
                lines.appendLine("  $offset ${safe(incident.id)} ${safe(incident.detail)}")
            }
        }
        input.evidence?.let { appendEvidence(lines, it) }
        lines.appendLine("Receiver playback $NOT_AVAILABLE.")
        lines.appendLine("Evidence boundaries: local render/encoder FPS are NOT receiver playback FPS (receiver FPS $NOT_AVAILABLE).")
        lines.appendLine("Bitrates: configured (requested) ≠ encoded (compressed codec output) ≠ delivered (socket bytes written); none is receiver throughput.")
        lines.appendLine("Evidence layers: requested configuration ≠ selected configuration ≠ verified codec/canvas ≠ producer-measured geometry ≠ local encoder/capture evidence ≠ transport delivery ≠ receiver playback ($NOT_AVAILABLE).")
        lines.append(
            "Privacy: stream keys, OAuth tokens, passwords and chat " +
                "message text are never included in this report."
        )
        return lines.toString()
    }

    private fun appendEvidence(lines: StringBuilder, evidence: Evidence) {
        lines.appendLine("--- Measured evidence ---")
        evidence.device?.let { d ->
            lines.appendLine("Build and device:")
            lines.appendLine("  version ${v(d.versionName)} (code ${v(d.versionCode)}) • Android API ${v(d.androidApi)} • model ${v(d.deviceModel)} • ABI ${v(d.abi)}")
            lines.appendLine("  encoder ${v(d.encoderIdentity)} (${v(d.codec)}) • output ${dim(d.selectedWidth, d.selectedHeight)} @ ${v(d.selectedFps)} fps")
        }
        evidence.framing?.let { f ->
            lines.appendLine("Video framing (top-left pixels):")
            lines.appendLine("  producer source ${dim(f.sourceWidth, f.sourceHeight)} (basis ${v(f.sourceDimensionsBasis)}) → verified codec canvas ${dim(f.canvasWidth, f.canvasHeight)} (basis ${v(f.geometryEvidenceBasis)})")
            lines.appendLine("  scaling ${v(f.scaling)} • rotation ${v(f.rotationDegrees)}° • crop ${v(f.cropRect)} → destination ${v(f.destinationRect)} • encoder ${dim(f.encoderWidth, f.encoderHeight)} • frame-size mismatch ${v(f.frameSizeMismatch)} • isolated destination ${v(f.isolatedDestination)}")
        }
        evidence.rendering?.let { r ->
            lines.appendLine("Rendering (local stage evidence):")
            lines.appendLine("  rendered frames ${v(r.renderedFrames)} • local render cadence ${v(r.localRenderCadenceFps)} fps • dropped frames ${v(r.droppedFrames)}")
            lines.appendLine("  GPU timing ${ms(r.gpuTimingMs)} • EGL/context loss ${v(r.eglContextLossCount)} • shader/render errors ${v(r.shaderOrRenderErrorCount)}")
            if (r.stageEventCounts.isNotEmpty()) {
                lines.appendLine("  stage event counts (5s window):")
                for (entry in r.stageEventCounts.take(12)) lines.appendLine("    - ${safe(entry)}")
            }
        }
        evidence.encoder?.let { e ->
            lines.appendLine("Encoder (local):")
            lines.appendLine("  encoded frames ${v(e.encodedFrames)} • local encoded cadence ${v(e.localEncodedFps)} fps • queue depth ${v(e.encoderQueueDepth)}")
            lines.appendLine("  PTS progression ${v(e.ptsProgression)} • encoder errors ${v(e.encoderErrorCount)} • recreations ${v(e.encoderRecreationCount)}")
            lines.appendLine("  configured bitrate ${bps(e.configuredBitrateBps)} • encoded bitrate ${bps(e.encodedBitrateBps)}")
        }
        if (evidence.transport.isNotEmpty()) {
            lines.appendLine("Transport (per destination, socket-level only):")
            for (t in evidence.transport.take(3)) {
                lines.appendLine("  slot ${v(t.slot)}: state ${v(t.state)} • video bytes written ${v(t.videoBytesWritten)} • confirmed video progress ${v(t.confirmedVideoProgress)}")
                lines.appendLine("    write failures ${v(t.writeFailureCount)} • queue depth ${v(t.queueDepth)} • write-interval mean ${ms(t.writeIntervalMeanMs)}")
                lines.appendLine("    transport generation ${v(t.generationMatch)} • reconnect attempts ${v(t.reconnectAttempts)} • recovery ${v(t.recoveryResult)} • time stalled ${v(t.stalledMs)} ms • delivered bitrate ${bps(t.deliveredBitrateBps)}")
            }
        }
        evidence.audio?.let { a ->
            lines.appendLine("Audio:")
            lines.appendLine("  source ${v(a.source)} • route ${v(a.route)} • encoding ${v(a.encodingStatus)} • packet progress ${v(a.packetProgress)}")
            lines.appendLine("  timestamp discontinuities ${v(a.timestampDiscontinuities)} • A/V sync evidence ${v(a.avSyncEvidence)}")
        }
        evidence.health?.let { h ->
            lines.appendLine("Health:")
            lines.appendLine("  CPU ${v(h.cpuMs)} ms • PSS ${v(h.pssKb)} KB • thermal ${v(h.thermalStatus)} • GC count ${v(h.gcCount)}")
            lines.appendLine("  workload admission events ${v(h.workloadAdmissionEvents)} • watchdog transitions ${v(h.watchdogTransitions)} • capture interruptions ${v(h.captureInterruptions)}")
        }
    }

    private fun v(raw: Any?): String = when (raw) {
        null -> NOT_AVAILABLE
        is String -> if (raw.isBlank()) NOT_AVAILABLE else safe(raw)
        else -> safe(raw.toString())
    }

    private fun dim(width: Int?, height: Int?): String =
        if (width != null && height != null) "${width}x$height" else NOT_AVAILABLE

    private fun ms(value: Double?): String =
        if (value != null && value.isFinite()) "%.2f ms".format(value) else NOT_AVAILABLE

    private fun bps(value: Long?): String =
        if (value != null && value >= 0L) "$value bps" else NOT_AVAILABLE

    private fun safe(raw: String): String {
        return try {
            sanitizeDiagnosticText(raw.replace('\n', ' ').replace('\r', ' ').trim())
        } catch (_: Exception) {
            ""
        }
    }
}
