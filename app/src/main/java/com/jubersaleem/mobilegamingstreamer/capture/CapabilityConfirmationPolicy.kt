package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Pure honest pre-flight confirmation gate applied to a completed selection at GO LIVE.
 *
 * The selection path (StreamingProfileSelector) answers "advertised/effective" for the
 * saved ladder. This gate adds the four-layer DeviceCapabilityQualification view over the
 * same evidence and blocks any selection whose exact configuration the platform reports as
 * UNSUPPORTED (a real recorded init failure for this exact configuration, or a complete
 * negative advertisement for every hardware encoder). Everything else is returned
 * unchanged: UNKNOWN stays selectable and is labelled honestly by the selector,
 * INIT_VERIFIED/RUNTIME_PROVEN/SUSTAINED are not fabricated at selection time.
 *
 * No configuration is promoted to SUPPORTED by this gate; it only refuses.
 */
internal object CapabilityConfirmationPolicy {

    fun confirmSelection(
        selection: StreamingSelection,
        evidence: DeviceEncoderEvidence,
        runtime: Map<String, RuntimeFrameEvidence> = emptyMap(),
        sustained: Map<String, Long> = emptyMap(),
        iframeSeconds: Int = EncoderConfig.DEFAULT_IFRAME_SECONDS
    ): StreamingSelection {
        val chosen = selection.selected ?: return selection
        val (w, h) = chosen.dimensions()
        val fps = com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules.snapFps(chosen.fps)
        val key = DeviceCapabilityQualification.configKey(w, h, fps)
        val scopedEvidence = CapabilityRules.scopedToEncoder(evidence, chosen.encoderName)
        val initResult = CapabilityRules.initState(scopedEvidence, w, h, fps,
            chosen.encoderName, chosen.effectiveVideoBitrateKbps() * 1_000,
            EncoderConfig.iframeOrDefault(iframeSeconds))
        val qualification = DeviceCapabilityQualification.qualificationFor(
            scopedEvidence, w, h, fps,
            runtime[key].takeIf { chosen.encoderName.isBlank() },
            sustained[key].takeIf { chosen.encoderName.isBlank() },
            chosen.quality,
            initResultOverride = initResult
        )
        if (qualification.tier != QualificationTier.UNSUPPORTED) return selection
        return selection.copy(
            selected = null,
            selectedText = "",
            state = CapabilityState.UNSUPPORTED,
            reason = "Not startable: ${qualification.reason.lowercase().let { it.replaceFirstChar { c -> c.uppercase() } }}"
        )
    }

    /** Apply the gate across every selection of the report. A blocked selection marks the
     * whole destination unstartable — never silently re-shaped. */
    fun confirm(
        report: StreamingSelectionReport,
        evidence: DeviceEncoderEvidence,
        runtime: Map<String, RuntimeFrameEvidence> = emptyMap(),
        sustained: Map<String, Long> = emptyMap(),
        iframeSeconds: Int = report.iframeSeconds
    ): StreamingSelectionReport = report.copy(
        selections = report.selections.map { confirmSelection(it, evidence, runtime, sustained, iframeSeconds) }
    )
}
