package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.StreamUrlValidator
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationPlanCodec
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.LiveOutputPlanCodec
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation
import com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode

/** Production Go Live selection, destination routing and profile handoff.
 * Keeping these seams pure lets JVM tests exercise the same selector and wire
 * plan that MainActivity sends to RtmpBroadcastService. */
internal object StartupSelectionPipeline {
    fun select(
        requests: List<StreamRequest>,
        mode: StreamingMode,
        evidence: DeviceEncoderEvidence,
        conditions: StartupPreflightConditions,
        records: List<AdaptiveWorkloadLearning.Record>,
        nowWallMs: Long,
        keyFor: (List<StreamingSelection>) -> String?
    ): StreamingSelectionReport = select(
        requests, mode, evidence, conditions, records, nowWallMs, EncoderConfig.DEFAULT_IFRAME_SECONDS, keyFor)

    fun select(
        requests: List<StreamRequest>,
        mode: StreamingMode,
        evidence: DeviceEncoderEvidence,
        conditions: StartupPreflightConditions,
        records: List<AdaptiveWorkloadLearning.Record>,
        nowWallMs: Long,
        iframeSeconds: Int,
        keyFor: (List<StreamingSelection>) -> String?
    ): StreamingSelectionReport = CapabilityConfirmationPolicy.confirm(
        ExperienceDrivenStartup.select(requests, mode, evidence, conditions, records, nowWallMs, iframeSeconds, keyFor),
        evidence,
        iframeSeconds = iframeSeconds
    )

    fun route(
        report: StreamingSelectionReport,
        requests: List<DestinationRouting.Requested>,
        capabilityProbe: (DestinationProfile) -> Boolean?
    ): DestinationRouting.Routed = routeSelected(report, requests, capabilityProbe)

    /** Route with the exact format interval used by selection, so evidence probes cannot
     * accidentally inspect a different MediaFormat context than the startup decision. */
    fun routeWithFormatProbe(
        report: StreamingSelectionReport,
        requests: List<DestinationRouting.Requested>,
        capabilityProbe: (DestinationProfile, Int) -> Boolean?
    ): DestinationRouting.Routed = routeSelected(report, requests) { profile ->
        capabilityProbe(profile, report.iframeSeconds)
    }

    private fun routeSelected(
        report: StreamingSelectionReport,
        requests: List<DestinationRouting.Requested>,
        capabilityProbe: (DestinationProfile) -> Boolean?
    ): DestinationRouting.Routed {
        val selected = report.selections.mapNotNull { row -> row.selected?.let { row.destinationId to it } }.toMap()
        return DestinationRouting.route(requests.map { request ->
            selected[request.destinationId]?.let { request.copy(profile = it) } ?: request
        }, capabilityProbe, report.iframeSeconds)
    }

    /** Convert the routed, selected profiles into the exact v2 intent payload.
     * URLs stay in this transient value and are never logged or displayed. */
    fun handoff(
        routed: DestinationRouting.Routed,
        urlsById: Map<String, String>,
        labelsById: Map<String, String>
    ): DestinationPlanCodec.Decoded {
        require(routed.isStartable) { "Cannot create an encoder plan for a refused route" }
        val plan = DestinationPlanCodec.build(routed.bound.map { output ->
            val rawEndpoint = urlsById[output.destinationId]
                ?: throw IllegalArgumentException("A selected destination has no valid RTMP endpoint")
            val endpoint = rawEndpoint.takeIf { it.length <= DestinationPlanCodec.MAX_ENDPOINT_CHARS }
                ?.trim()?.takeIf { StreamUrlValidator.isValidRtmpServerUrl(it) }
                ?: throw IllegalArgumentException("A selected destination has no valid RTMP endpoint")
            DestinationPlanCodec.BoundOutput(
                destinationId = output.destinationId,
                profile = output.profile,
                independent = output.route == DestinationRouting.Route.INDEPENDENT_PIPELINE,
                url = endpoint
            )
        }, labels = labelsById)
        // Validate the actual wire representation before MainActivity builds
        // and dispatches the service launch intent.
        DestinationPlanCodec.encode(plan)
        return plan
    }
}

/** The independent route consumes one immutable selected profile per output.
 * This is the same mapping used immediately before DualOutputEngine.start(). */
internal data class IndependentOutputInput(
    val id: String,
    val label: String,
    val profile: DestinationProfile,
    val url: String,
    val iframeSeconds: Int
)

internal object StartupOutputInputs {
    fun independent(plan: DestinationPlanCodec.Decoded, iframeSeconds: Int): List<IndependentOutputInput> {
        val interval = EncoderConfig.iframeOrDefault(iframeSeconds)
        return plan.pipelineEntries.map { entry ->
            IndependentOutputInput(entry.destinationId, entry.label, entry.toProfile(), entry.url, interval)
        }
    }
}

/** Fully resolved shared-encoder input. The service uses this profile and
 * initial target to build the real VideoProfileSelector candidates and call
 * RootEncoder prepareVideo; the plan is authoritative over scalar fallbacks. */
internal data class EncoderStartupConfiguration(
    val profile: DestinationProfile,
    val initialBitrateBps: Int,
    val iframeSeconds: Int
) {
    companion object {
        fun resolve(
            selected: DestinationPlanCodec.Entry?,
            legacy: LiveOutputPlanCodec.Entry?,
            fallbackProfile: DestinationProfile,
            fallbackBitrateBps: Int,
            iframeSeconds: Int
        ): EncoderStartupConfiguration {
            val planned = selected?.toProfile() ?: legacy?.toProfile()
            val profile = planned ?: fallbackProfile
            val bitrate = if (planned == null) fallbackBitrateBps
                else profile.effectiveVideoBitrateKbps() * 1_000
            return EncoderStartupConfiguration(
                profile = profile,
                initialBitrateBps = bitrate,
                iframeSeconds = EncoderConfig.iframeOrDefault(iframeSeconds)
            )
        }
    }
}

private fun LiveOutputPlanCodec.Entry.toProfile(): DestinationProfile = DestinationProfile(
    orientation = if (orientation == "PORTRAIT") OutputOrientation.PORTRAIT else OutputOrientation.LANDSCAPE,
    quality = quality,
    fps = fps,
    videoBitrateKbps = videoBitrateKbps,
    scaling = ScalingMode.FILL
)
