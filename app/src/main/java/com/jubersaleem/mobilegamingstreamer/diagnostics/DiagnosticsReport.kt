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
 * Privacy (pinned by tests): the inputs carry NO key material — keys
 * and tokens never enter this builder (callers pass presence flags
 * and redacted labels only) — and every free-text detail passes
 * through [sanitizeDiagnosticText] at render time, so a stray URL or
 * `key=` fragment collapses to a placeholder even if a caller slips.
 *
 * Pure Kotlin with no Android dependencies.
 */
object DiagnosticsReport {
    /** One redacted destination row (key-free by construction). */
    data class DestinationRow(
        val label: String,
        val kind: String,
        /** e.g. CONFIGURED / MISSING_KEY / NOT_CONNECTED. */
        val status: String,
        /** Last session output state, or null outside a session. */
        val outputState: String? = null
    )

    /** One lifecycle/session incident (details are sanitized). */
    data class Incident(
        /** Session-relative seconds (negative = unknown). */
        val offsetSec: Long,
        val id: String,
        val detail: String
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
        val quotaLine: String = ""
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
                lines.appendLine(
                    "  - ${safe(destination.label)} [${safe(destination.kind)}] " +
                        safe(destination.status) + output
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
        lines.append(
            "Privacy: stream keys, OAuth tokens, passwords and chat " +
                "message text are never included in this report."
        )
        return lines.toString()
    }

    private fun safe(raw: String): String {
        return try {
            sanitizeDiagnosticText(raw.replace('\n', ' ').replace('\r', ' ').trim())
        } catch (_: Exception) {
            ""
        }
    }
}
