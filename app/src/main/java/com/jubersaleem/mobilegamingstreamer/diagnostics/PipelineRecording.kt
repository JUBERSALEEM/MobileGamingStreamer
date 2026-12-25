package com.jubersaleem.mobilegamingstreamer.diagnostics

import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe as Probe
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/** Explicit, phone-only recording. No activity/service retained; application context held only during recording.
 * No disk IO in frame loops.
 * One worker exists ONLY while recording. At most 120 samples cover one hour;
 * 30-second sampling preserves the 30-second probe windows but not every 5-second window.
 * Service supplies numeric/enum output status, NEVER labels, endpoints or error strings.
 */
internal object PipelineRecording {
    data class Destination(val slot: Int, val state: String, val bitrateBps: Long, val reconnects: Int,
        val selectedWidth: Int? = null, val selectedHeight: Int? = null, val selectedFps: Int? = null,
        val selectedVideoKbps: Int? = null, val codecWidth: Int? = null, val codecHeight: Int? = null,
        val originalRequest: com.jubersaleem.mobilegamingstreamer.capture.RequestedMediaEvidence.Entry? = null,
        val sentVideoTotal: Long? = null,
        val delivery: com.pedro.rtmp.rtmp.DeliveryStats.Snapshot? = null,
        // Phase 03B follow-up: framing and socket-only recovery evidence.
        val sourceWidth: Int? = null, val sourceHeight: Int? = null,
        val scaling: String? = null, val rotationDegrees: Int? = null,
        val cropRect: String? = null, val destinationRect: String? = null,
        val frameSizeMismatch: Boolean? = null,
        val recoveryPhase: String? = null, val retryAttemptsUsed: Int? = null,
        val retryBudgetRemaining: Int? = null, val stalledMs: Long? = null,
        // Phase 03B diagnostics-correction follow-up: per-destination, session-fenced
        // evidence. `canvasWidth/Height` is genuinely verified only when supplied;
        // requested profile dimensions stay in selectedWidth/Height.
        val canvasWidth: Int? = null, val canvasHeight: Int? = null,
        val selectedCodec: String? = null, val verifiedCodec: String? = null,
        val verifiedCodecMime: String? = null, val verifiedEncoderName: String? = null,
        val observedCodecParameterSet: String? = null,
        val writeFailureCount: Int? = null,
        val audioEncoderActive: Boolean? = null,
        val audioEncodedState: String? = null,
        val audioStateFresh: Boolean = false,
        val audioStatus: String? = null,
        val encodedBitrateBps: Long? = null,
        val encodedBitrateEndMs: Long? = null,
        val encodedBitrateSessionMatches: Boolean = false,
        val encodedBitrateGeneration: Long? = null,
        val expectedEncoderGeneration: Long? = null,
        val transportGenerationMatches: Boolean = true,
        val generationMatch: String? = null,
        val sourceDimensionsBasis: String? = null,
        val geometryEvidenceBasis: String? = null,
        val requestedConfiguration: String? = null,
        val selectedConfiguration: String? = null,
        val verifiedCodecCanvas: String? = null,
        val producerMeasuredGeometry: String? = null,
        val transportDeliveryEvidence: String? = null,
        val receiverPlaybackEvidence: String? = null)
    data class View(val recording: Boolean = false, val seconds: Int = 0, val samples: Int = 0,
        val text: String = "No recording. Start during a broadcast; recording stops after one hour.",
        val exportAvailable: Boolean = false)
    private val mutable = MutableStateFlow(View())
    val state = mutable.asStateFlow()
    private data class Status(val route: String = "unavailable", val sessionEpochMs: Long? = null,
        val atMs: Long = 0L, val destinations: List<Destination> = emptyList(),
        val aggregate: com.jubersaleem.mobilegamingstreamer.capture.WorkloadAggregate.Summary? = null)
    @Volatile private var status = Status()
    private var worker: ScheduledExecutorService? = null
    private val records = ArrayList<JSONObject>(120)
    private val events = PipelineEventHistory()
    private var header = JSONObject()
    private var startedMs = 0L
    private var token = 0L
    private var app: Context? = null

    fun publish(independent: Boolean, values: List<Destination>, sessionEpochMs: Long? = null,
        aggregate: com.jubersaleem.mobilegamingstreamer.capture.WorkloadAggregate.Summary? = null) {
        // Fixed enum allowlist, not a general-purpose redaction regex.
        val safe = values.take(com.jubersaleem.mobilegamingstreamer.destinations
            .CustomDestinationPolicy.MAX_DESTINATIONS).map { d ->
            // Fixed enum/regex allowlists only; no arbitrary string, log, URL or
            // error message from a destination ever enters the bounded recording.
            fun cleanCodec(raw: String?): String? = raw?.takeIf {
                it in setOf("avc (H.264)", "hevc (H.265)", "video/avc", "video/hevc", "avc", "hevc")
            }
            fun cleanRect(raw: String?): String? = raw?.takeIf { it.matches(Regex("\\(\\d{1,4},\\d{1,4},\\d{1,4},\\d{1,4}\\)")) }
            d.copy(
                state = d.state.takeIf { value ->
                    value in setOf("IDLE", "CONNECTING", "LIVE", "RECONNECTING", "FAILED", "STOPPED", "DEGRADED")
                } ?: "unavailable",
                selectedCodec = cleanCodec(d.selectedCodec),
                verifiedCodec = cleanCodec(d.verifiedCodec),
                verifiedCodecMime = cleanCodec(d.verifiedCodecMime),
                observedCodecParameterSet = cleanCodec(d.observedCodecParameterSet),
                audioEncodedState = d.audioEncodedState?.takeIf { it in setOf(
                    "UNKNOWN", "OBSERVING", "LOCAL_PROGRESS", "STALLED") },
                audioStatus = d.audioStatus?.takeIf { it in setOf(
                    DiagnosticEvidence.AudioEncoderStatus.ACTIVE_CONFIRMED.label,
                    DiagnosticEvidence.AudioEncoderStatus.INITIALIZED_NO_PROGRESS.label,
                    DiagnosticEvidence.AudioEncoderStatus.PACKETS_PROGRESSING.label,
                    DiagnosticEvidence.AudioEncoderStatus.STOPPED.label,
                    DiagnosticEvidence.AudioEncoderStatus.NOT_AVAILABLE.label) },
                scaling = d.scaling?.takeIf { it in setOf("FIT", "FILL", "CROP") },
                rotationDegrees = d.rotationDegrees?.takeIf { it in setOf(0, 90, 180, 270) },
                cropRect = cleanRect(d.cropRect),
                destinationRect = cleanRect(d.destinationRect),
                recoveryPhase = d.recoveryPhase?.takeIf { it in setOf(
                    "IDLE", "STARTING", "LIVE", "RECONNECTING", "STOPPING", "STOPPED") },
                stalledMs = d.stalledMs?.takeIf { it >= 0L },
                writeFailureCount = d.writeFailureCount?.takeIf { it in 0..4096 },
                canvasWidth = d.canvasWidth?.takeIf { it in 1..8192 },
                canvasHeight = d.canvasHeight?.takeIf { it in 1..8192 },
                generationMatch = d.generationMatch?.takeIf { it in setOf("MATCH", "MISMATCH", "UNKNOWN") },
                sourceDimensionsBasis = d.sourceDimensionsBasis?.takeIf { it in setOf(
                    "PRODUCER_MEASURED", "CODEC_CANVAS_ONLY", "NOT_AVAILABLE") },
                geometryEvidenceBasis = d.geometryEvidenceBasis?.takeIf { it in setOf(
                    "PRODUCER_MEASURED", "CODEC_CANVAS_ONLY", "NOT_AVAILABLE") }
            )
        }
        val previous = status
        status = Status(if (independent) "independent" else "shared", sessionEpochMs,
            SystemClock.elapsedRealtime(), safe, aggregate)
        safe.forEach { next ->
            if (previous.sessionEpochMs != sessionEpochMs || previous.destinations.firstOrNull { it.slot == next.slot }?.state != next.state) {
                val state = DiagnosticOutputState.entries.firstOrNull { it.name == next.state } ?: DiagnosticOutputState.NOT_MEASURED
                val toLive = if (state == DiagnosticOutputState.LIVE && sessionEpochMs != null && sessionEpochMs > 0L)
                    (SystemClock.elapsedRealtime() - sessionEpochMs).coerceAtLeast(0) else null
                note(PipelineEvent.OUTPUT_STATE_CHANGED, next.slot, toLive, state)
            }
        }
    }

    @Synchronized fun start(context: Context) {
        if (worker != null) return
        token++
        val current = token
        val application = context.applicationContext
        app = application
        startedMs = SystemClock.elapsedRealtime()
        records.clear()
        events.clear()
        val info = application.packageManager.getPackageInfo(application.packageName, 0)
        header = JSONObject().put("schema", 3).put("version", info.versionName)
            .put("versionCode", info.longVersionCode).put("package", application.packageName)
            .put("deviceModel", Build.MODEL).put("androidApi", Build.VERSION.SDK_INT)
            .put("abi", Build.SUPPORTED_ABIS.firstOrNull() ?: DiagnosticsReport.NOT_AVAILABLE)
            .put("sourceIdentity", "unavailable: map installed APK SHA256 to build attestation")
            .put("windowSeconds", 5).put("rateWindowsSeconds", JSONArray(listOf(5, 30)))
            .put("sampleIntervalSeconds", 30).put("maxSeconds", 3600)
            .put("limitations", JSONArray(listOf(
                "Stage event rates are not interchangeable; source posts are not codec consumption.",
                "Shared RootEncoder internal encoder-input FPS is unavailable.",
                "VirtualDisplay producer FPS and acquireLatestImage replacement drops are unavailable.",
                "Dequeue counter is not atomically bound to a transport generation and no delta is reported; socket packet rates include config packets and are not frame rates.",
                "Original request is optional and consent-fenced; selected profile is not proof of actual output. Missing handoffs remain unknown.",
                "Capture acquired cadence counts distinct acquired producer timestamps, may miss coalesced buffers, and is not game or receiver FPS.",
                "Transport enqueue is not wire delivery; receiver playback FPS is unavailable.",
                "Window percentiles are not whole-session percentiles; 30-second samples may omit short events. The separate ASI change-event history is bounded to 128 entries and may evict older events.",
                "GC counters are cumulative; individual pause durations are unavailable.",
                "Encoded audio/video PTS permit clock inspection, not receiver lip-sync proof.",
                "CPU time is cumulative process CPU; thermal status is not proof of throttling.",
                "OUTPUT_STATE_CHANGED LIVE duration is service-session-to-live time, not encoder-only startup time.",
                "selectedWidth/Height and selectedCodec are requested profile settings; canvasWidth/Height and verifiedCodec are reported only from genuine codec-output/capture evidence, otherwise NOT AVAILABLE.",
                "Video stall duration uses the destination's own last confirmed video socket write (DeliveryStats.lastVideoMs); audio socket progress never resets it. No video progress yet is NOT AVAILABLE, not a zero stall.",
                "Write failure count is the bounded per-destination, per-transport-generation count of WRITE_FAILED events observed in the current session; reconnects and other destinations cannot contribute.",
                "Audio encoder lifecycle is reported separately from MediaProjection activity and from packet progress; projection consent alone never proves an active audio encoder.",
                "Producer source dimensions (sourceDimensionsBasis=PRODUCER_MEASURED) are distinct from verified codec canvas (CODEC_CANVAS_ONLY); classic/shared source and placement are NOT AVAILABLE without producer measurement.",
                "Transport generation is compared against the authoritative owner generation (MATCH/MISMATCH/UNKNOWN); stale generations never contribute to stall, failure count, bitrate or audio status.",
                "Encoded bitrate uses only the latest fresh compressed codec-output window with matching session/encoder generation; configuration commands are never labelled measured.",
                "Missing numeric metrics are null (NOT MEASURED); event history capacity is 128."
            )))
        Probe.configure(true)
        AsiDecisionJournal.start()
        mutable.value = View(recording = true)
        note(PipelineEvent.RECORDING_STARTED)
        worker = Executors.newSingleThreadScheduledExecutor { task ->
            Thread(task, "MGS-PipelineReport").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
        }.also { executor -> executor.scheduleWithFixedDelay({
            synchronized(this) {
                if (current != token || worker == null) return@synchronized
                try { sampleNow() }
                catch (error: Exception) {
                    // Fixed exception class only, never free-text device/transport errors.
                    note(PipelineEvent.SAMPLING_FAILED)
                    finish("sampling_error_" + error.javaClass.simpleName)
                }
            }
        }, 30, 30, TimeUnit.SECONDS)
            executor.execute {
                val hash = try {
                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                    java.io.File(application.applicationInfo.sourceDir).inputStream().buffered().use { input ->
                        val buffer = ByteArray(65536)
                        while (true) {
                            if (Thread.currentThread().isInterrupted) throw InterruptedException()
                            val count = input.read(buffer)
                            if (count < 0) break
                            digest.update(buffer, 0, count)
                        }
                    }
                    digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
                } catch (_: Exception) { null }
                synchronized(this) { if (current == token) header.putNullable("installedBaseApkSha256", hash) }
            }
        }
    }

    @Synchronized fun stop() { if (worker != null) finish("user_stopped") }

    @Synchronized internal fun sampleNow() {
        if (worker == null) return
        val snapshot = status
        val destinations = snapshot.destinations
        val route = snapshot.route
        val stages = Probe.snapshot() + Probe.snapshot(windowSeconds = 30)
        val metrics = JSONArray()
        stages.forEach { value ->
            metrics.put(JSONObject().put("stage", value.stage.name).put("lane", value.lane)
                .put("events", value.events).put("eventRate", value.fps)
                .put("windowSeconds", value.windowSeconds).putNullable("frameIntervalMeanMs", value.intervalMeanMs)
                .putNullable("frameIntervalJitterMs", value.intervalJitterMs).put("droppedFrames", JSONObject.NULL)
                .put("lastEventMonotonicNs", value.lastEventNs).put("silentMs", value.silentMs)
                .put("totalEventsSinceRecording", value.totalEvents)
                .putNullable("avgMs", value.avgMs).putNullable("p50Ms", value.p50Ms)
                .putNullable("p95Ms", value.p95Ms).putNullable("p99Ms", value.p99Ms)
                .putNullable("maxMs", value.maxMs).putNullable("frameAgeP95Ms", value.ageP95Ms)
                .putNullable("ptsDeltaP95Ms", value.ptsDeltaP95Ms)
                .putNullable("lastPtsNs", value.lastPtsNs).putNullable("queueMax", value.queueMax)
                .put("nonIncreasingPtsTotal", value.nonIncreasingPtsTotal)
                .put("explicitBitmapBytes", value.allocationBytes).put("truncated", value.truncated))
        }
        val outputs = JSONArray()
        destinations.forEach { value ->
            outputs.put(JSONObject().put("slot", value.slot)
            .put("transport", value.delivery?.let { d -> JSONObject()
                .put("generation", d.generation).put("event", d.event.name).put("eventMonotonicMs", d.eventMs)
                .put("connectionStage", d.stage.name).put("connectionStageMonotonicMs", d.stageMs)
                .put("videoPacketsWritten", d.videoPackets).put("audioPacketsWritten", d.audioPackets)
                .put("videoBytesWritten", d.videoBytes).put("audioBytesWritten", d.audioBytes)
                .putNullable("lastVideoWrittenMonotonicMs", d.lastVideoMs).putNullable("lastAudioWrittenMonotonicMs", d.lastAudioMs)
                .put("avcConfigWritten", d.avcConfig).put("keyframeWritten", d.keyframe)
                .putNullable("lastFailure", d.failure?.name).putNullable("failureMonotonicMs", d.failureMs)
                .put("videoPacketsPerSecond5", d.video5.fps).put("videoPacketsPerSecond30", d.video30.fps)
                .put("videoBitrateBps5", d.video5.bitrateBps).put("videoBitrateBps30", d.video30.bitrateBps)
                .put("audioPacketsPerSecond5", d.audio5.fps).put("audioPacketsPerSecond30", d.audio30.fps)
                .putNullable("videoPacketIntervalMeanMs", d.video5.intervalMeanMs)
                .putNullable("videoPacketIntervalJitterMs", d.video5.intervalJitterMs)
                .put("writeWindowTruncated", d.video30.truncated) } ?: JSONObject.NULL)
            // Separate reads of the dequeue counter and transport snapshot are
            // not atomic across client replacement. Do not derive a rate across them.
            .putNullable("senderDequeuedVideoTotalUnattributed", value.sentVideoTotal)
            .put("state", value.state).put("measuredBitrateBps", value.bitrateBps)
            .put("reconnects", value.reconnects).put("probeLane", if (route == "independent") value.slot else 0)
            .putNullable("selectedWidth", value.selectedWidth).putNullable("selectedHeight", value.selectedHeight)
            .putNullable("selectedFps", value.selectedFps).putNullable("selectedVideoKbps", value.selectedVideoKbps)
            .put("originalRequest", value.originalRequest?.let { r -> JSONObject()
                .put("width", r.width).put("height", r.height).put("fps", r.fps)
                .putNullable("explicitBitrateKbps", r.explicitBitrateKbps)
            } ?: JSONObject.NULL)
            .putNullable("codecWidth", value.codecWidth).putNullable("codecHeight", value.codecHeight)
            .putNullable("selectedCodec", value.selectedCodec)
            .putNullable("verifiedCodec", value.verifiedCodec)
            .put("framing", JSONObject()
                .putNullable("sourceWidth", value.sourceWidth)
                .putNullable("sourceHeight", value.sourceHeight)
                .putNullable("canvasWidth", value.canvasWidth)
                .putNullable("canvasHeight", value.canvasHeight)
                .putNullable("scaling", value.scaling?.takeIf { it in setOf("FIT", "FILL", "CROP") })
                .putNullable("rotationDegrees", value.rotationDegrees?.takeIf { it in setOf(0, 90, 180, 270) })
                .putNullable("cropRect", value.cropRect)
                .putNullable("destinationRect", value.destinationRect)
                .putNullable("encoderWidth", value.codecWidth)
                .putNullable("encoderHeight", value.codecHeight)
                .putNullable("frameSizeMismatch", value.frameSizeMismatch)
                .putNullable("sourceDimensionsBasis", value.sourceDimensionsBasis)
                .putNullable("geometryEvidenceBasis", value.geometryEvidenceBasis))
            .put("recovery", JSONObject()
                .putNullable("phase", value.recoveryPhase?.takeIf { it in setOf(
                    "IDLE", "STARTING", "LIVE", "RECONNECTING", "STOPPING", "STOPPED") })
                .putNullable("retryAttemptsUsed", value.retryAttemptsUsed)
                .putNullable("retryBudgetRemaining", value.retryBudgetRemaining)
                .putNullable("stalledMs", value.stalledMs)
                .putNullable("writeFailureCount", value.writeFailureCount)
                .putNullable("generationMatch", value.generationMatch)
                .putNullable("lastDeliveryEvent", value.delivery?.event?.name
                    ?.takeIf { value.generationMatch == "MATCH" }))
            .put("audio", JSONObject()
                .putNullable("encoderActive", value.audioEncoderActive)
                .putNullable("encodedState", value.audioEncodedState)
                .put("fresh", value.audioStateFresh)
                .putNullable("status", value.audioStatus))
            .put("encoding", JSONObject()
                .putNullable("encodedBitrateBps", value.encodedBitrateBps)
                .putNullable("encodedBitrateEndMs", value.encodedBitrateEndMs)
                .put("encodedBitrateSessionMatches", value.encodedBitrateSessionMatches))) }
        val elapsed = ((SystemClock.elapsedRealtime() - startedMs) / 1000).toInt()
        val resources = JSONObject()
        Probe.resourceCounts().forEach { (key, value) -> resources.put(key.name, value) }
        val gc = JSONObject()
        Debug.getRuntimeStats().filterKeys { it in setOf("art.gc.gc-count", "art.gc.gc-time", "art.gc.bytes-allocated") }
            .forEach { (key, value) -> gc.putNullable(key, value.toLongOrNull()) }
        val memory = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        val thermal = if (Build.VERSION.SDK_INT >= 29)
            app?.getSystemService(PowerManager::class.java)?.currentThermalStatus else null
        val monitor = com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.observation
        val forceRender = com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.forceRenderState
        val asi = com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.asi.snapshot()
        val monitorNow = SystemClock.elapsedRealtime()
        val vitals = asi.vitalsSnapshot()
        val capture = com.arcstream.studio.capture.ScreenCaptureRegistry.diagnostics.value
        val captureHealth = JSONObject().put("state", capture.sessionState)
            .put("projectionActive", capture.projectionActive).put("virtualDisplayActive", capture.virtualDisplayActive)
            .put("surfaceValid", capture.surfaceValid).put("publishedFramesTotal", capture.inputFrames)
            .put("lastPublishedElapsedMs", capture.lastFrameAtMillis)
            .putNullable("publishedSilentMs", capture.lastFrameAtMillis.takeIf { it > 0 }?.let {
                (SystemClock.elapsedRealtime() - it).coerceAtLeast(0) })
            .put("generation", Probe.captureGeneration)
        records.add(JSONObject().put("capture", captureHealth).put("elapsedSeconds", elapsed).put("probeEnabled", Probe.enabled)
            .put("route", route).putNullable("sessionEpochElapsedMs", snapshot.sessionEpochMs).put("stages", metrics).put("destinations", outputs)
            .put("workload", workloadJson(snapshot.aggregate))
            .putNullable("destinationStatusAgeMs", snapshot.atMs.takeIf { it > 0L }?.let { SystemClock.elapsedRealtime() - it })
            .put("resources", resources).put("processCpuMs", Process.getElapsedCpuTime())
            .put("pssKb", memory.totalPss).put("gcCumulative", gc).putNullable("thermalStatus", thermal)
            .put("captureFreshnessState", com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.captureFreshnessState)
            .put("encoderGroupAdmissionFpsCaps", JSONArray(com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.encodedAdmissionCaps))
            // Policy messages are generated by the app's fixed governor paths; no IDs,
            // endpoints or exception strings are exported. This is not delivered FPS.
            .put("encodedWorkloadDecisions", JSONArray(com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.outputState.value.values.distinct().take(3)))
            .put("sharedForceRender", JSONObject().putNullable("requestedFps", forceRender.requestedFps)
                .put("appliedFps", JSONObject.NULL).putNullable("lastSetterFps", forceRender.appliedFps)
                .put("result", forceRender.result))
            .put("asi", JSONObject().put("sessionId", asi.sessionId).put("sequence", asi.sequence).put("decisionElapsedMs", asi.atMs)
                .put("state", asi.state.name).put("thermalRisk", asi.thermalRisk.name).put("networkRisk", asi.networkRisk.name)
                .put("headroomTrend", asi.headroomTrend.name)
                .putNullable("thermalStatusAgeAtDecisionMs", asi.thermalStatusAgeMs)
                .putNullable("headroomAgeAtDecisionMs", asi.headroomAgeMs)
                .put("previewCommandFps", asi.previewFps).put("recoveryEligible", asi.recoveryEligible)
                .putNullable("osLowMemory", asi.memoryLow).putNullable("memorySampleElapsedMs", asi.memoryAtMs)
                .put("memoryPreviewLimited", asi.memoryPreviewLimited)
                .put("reason", asi.reason).put("rejectedCount", asi.rejected.size)
                .put("measurements", asi.measurements?.let { m -> JSONObject()
                    .put("capturedAtMs", m.capturedAtMs).put("confidence", m.confidence.name)
                    .put("thermalStatus", measurementJson(m.thermalStatus))
                    .put("thermalHeadroom", measurementJson(m.thermalHeadroom))
                    .put("memoryLow", measurementJson(m.memoryLow))
                    .put("network", measurementJson(m.network, false).put("evidence", m.network.value?.let { n -> JSONObject()
                        .put("valid", n.valid).put("healthPressure", n.pressure).put("healthHealthy", n.healthy)
                        .put("limitingSlots", JSONArray(n.limitingSlots)).put("unknownSlots", JSONArray(n.unknownSlots))
                        .put("policyAction", n.action.name).put("requestedBps", n.requestedBps)
                        .put("lastTargetBps", n.appliedBps).putNullable("proposedBps", n.proposedBps)
                    } ?: JSONObject.NULL))
                    .put("captureHealthy", measurementJson(m.captureHealthy))
                    .put("groups", measurementJson(m.groups, false).put("evidence", JSONArray().apply {
                        m.groups.value?.take(3)?.forEach { g -> put(JSONObject().put("requestedFps", g.requestedFps)
                            .put("proposedFps", g.proposedFps).put("proposedSlots", g.proposedSlots)
                            .put("backpressured", g.backpressured).put("sharesNetworkEncoder", g.sharesNetworkEncoder)
                            .put("captureAcquiredCadence", g.captureCadence?.let { c -> JSONObject()
                                .put("atMs", c.atMs).put("windowMs", c.windowMs)
                                .put("acquiredFrames", c.frames).put("fps", c.fps)
                                .put("freshAtRecording", monitorNow >= c.atMs && monitorNow - c.atMs <= 5_000)
                                .put("meaning", "distinct acquired producer timestamps; coalescing may reduce count; not game or receiver FPS")
                            } ?: JSONObject.NULL)
                            .put("codecOutputCadence", g.encodedCadence?.let { c -> JSONObject()
                                .put("atMs", c.atMs).put("windowMs", c.windowMs)
                                .put("encodedFrames", c.encodedFrames).put("fps", c.fps)
                                .put("freshAtRecording", monitorNow >= c.atMs && monitorNow - c.atMs <= 5_000)
                                .put("meaning", "codec output events; not receiver playback or actuator verification")
                            } ?: JSONObject.NULL)) }
                    }))
                } ?: JSONObject.NULL)
                .put("manualBitrates", JSONArray().apply { asi.manualBitrates.values.take(3).forEach { b ->
                    put(JSONObject().put("requestedBps", b.requestedBps).putNullable("lastTargetBps", b.lastTargetBps)
                        .putNullable("commandedBps", b.commandedBps).putNullable("commandId", b.commandId)
                        .put("result", b.result).put("reason", b.reason))
                } })
                .put("lastBitrateCommands", JSONArray().apply {
                    asi.executedBitrates.values
                        .sortedByDescending { it.submittedAtMs }
                        .take(3)
                        .forEach { b ->
                            put(JSONObject().put("commandId", b.commandId).put("targetBps", b.targetBps)
                                .put("source", b.source).put("submittedAtMs", b.submittedAtMs)
                                .put("result", "SETTER_RETURNED_UNVERIFIED")
                                .put("codecOutput", b.output?.let { w -> JSONObject().put("startMs", w.startMs)
                                    .put("endMs", w.endMs).put("frames", w.frames).put("bytes", w.bytes)
                                    .put("fps", w.fps).put("bitrateBps", w.bitrateBps)
                                    .putNullable("encoderGeneration", b.output?.encoderGeneration)
                                    .put("sessionId", com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.asi.sessionId)
                                    .put("meaning", "compressed codec output; not target readback, causality or receiver delivery")
                                } ?: JSONObject.NULL))
                        }
                })
                .put("groups", JSONArray().apply { asi.groups.values.take(3).forEach { group ->
                    put(JSONObject().put("requestedFps", group.requestedFps).put("recommendedFps", group.recommendedFps)
                        .put("commandedFps", group.commandedFps).put("recommendedSlots", group.recommendedSlots)
                        .put("commandedSlots", group.commandedSlots).put("reason", group.reason))
                } })
                .put("bitrate", asi.bitrate?.let { b -> JSONObject().put("requestedBps", b.requestedBps)
                    .putNullable("recommendedBps", b.recommendedBps).putNullable("commandedBps", b.commandedBps)
                    .putNullable("commandId", b.commandId).put("lastSetterBps", b.appliedBps).put("result", b.result).put("reason", b.reason) } ?: JSONObject.NULL))
            .putNullable("thermalHeadroom", monitor.headroom)
            .put("thermalHeadroomForecastSeconds", 10)
            .putNullable("thermalHeadroomSampleAgeMs", monitor.headroomAtMs?.let { (monitorNow - it).coerceAtLeast(0L) })
            .putNullable("thermalMonitorObservationAgeMs", monitor.atMs.takeIf { it > 0L }?.let { (monitorNow - it).coerceAtLeast(0L) })
            // Bounded thermal/vitals evidence: battery temperature is explicitly a battery
            // proxy, never SoC/CPU temperature; CPU share is an estimate; missing or stale
            // readings stay null (never a cool or healthy claim). No identifiers or tokens.
            .put("batteryTemperatureProxyNote", "battery temperature proxy, not SoC/CPU temperature")
            .putNullable("batteryTempProxyDeciC", vitals?.batteryTempDeciC)
            .putNullable("batteryTempProxySampleAgeMs", vitals?.atMs?.let { (monitorNow - it).coerceAtLeast(0L) })
            .putNullable("cpuPercentEstimate", vitals?.processCpuPercent?.toDouble())
            .putNullable("powerSaveMode", vitals?.powerSaveMode)
            .putNullable("systemLowMemory", asi.memoryLow)
            .putNullable("memorySampleAgeMs", asi.memoryAtMs?.let { (monitorNow - it).coerceAtLeast(0L) })
            .putNullable("thermalPolicyLevel", com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.smartAutoDecision?.thermalLevel?.name)
            .putNullable("thermalPolicyAction", com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.smartAutoDecision?.action?.name)
            .put("encodedCapSessionId", com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.encodedCaps.sessionId)
            .put("encodedCapActuatorState", com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.forceRenderState.result)
            .put("localMonitorPolicy", com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.state.value.message)
            .put("localMonitorBudgetFps", com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.previewFps)
            .put("localMonitorThermallyConstrained", com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.state.value.constrained)
            .put("receiverPlaybackFps", JSONObject.NULL).put("wireTransmissionFps", JSONObject.NULL))
        val text = buildString {
            appendLine("$route · ${elapsed}s · ${records.size} samples")
            appendLine("Capture ${capture.sessionState} · generation ${Probe.captureGeneration}")
            if (capture.lastFrameAtMillis > 0 && SystemClock.elapsedRealtime() - capture.lastFrameAtMillis > 1500)
                appendLine("No fresh capture for >1.5s: static content OR capture stall; LIVE is connection state only.")
            destinations.forEach { appendLine("Destination ${it.slot}: ${it.state} · ${it.bitrateBps / 1000} kbps · retry ${it.reconnects}") }
            stages.filter { it.windowSeconds == 5 && it.stage in setOf(Probe.Stage.CAPTURE_COPY, Probe.Stage.SCENE_PREPARE, Probe.Stage.SCENE_DRAW,
                Probe.Stage.SURFACE_POST, Probe.Stage.ENCODER_INPUT, Probe.Stage.ENCODED_VIDEO) }.forEach {
                appendLine("${it.stage} lane ${it.lane}: %.1f events/s · P95 %s ms".format(it.fps, it.p95Ms?.let { ms -> "%.2f".format(ms) } ?: "NOT MEASURED"))
            }
            if (stages.isEmpty()) appendLine("No stage events in the last five seconds; not zero FPS proof.")
        }
        mutable.value = View(true, elapsed, records.size, text, true)
        if (records.size >= 120 || elapsed >= 3600) finish("time_limit")
    }

    @Synchronized fun note(type: PipelineEvent, slot: Int = 0, durationMs: Long? = null,
        state: DiagnosticOutputState? = null) {
        if (!mutable.value.recording) return
        events.record(type, (SystemClock.elapsedRealtime() - startedMs).coerceAtLeast(0), slot, durationMs, state)
    }

    private fun finish(reason: String) {
        note(PipelineEvent.RECORDING_STOPPED)
        AsiDecisionJournal.stop()
        header.put("stopReason", reason)
        worker?.shutdownNow()
        worker = null
        app = null
        Probe.configure(false)
        mutable.value = mutable.value.copy(recording = false,
            text = mutable.value.text + "\nStopped: $reason." +
                if (records.isNotEmpty()) " Export the JSON report." else " No periodic samples recorded (first sample is after 30 seconds); event history can be exported.",
            exportAvailable = true)
    }

    @Synchronized fun json(): String {
        // Only fixed schema, numeric metrics, system identity, and enum states enter this report.
        // No logs, stream URLs/keys, source names/URIs, auth data, exception messages or pixels.
        val history = JSONArray()
        events.snapshot().forEach { value -> history.put(JSONObject()
            .put("type", value.type.name).put("elapsedMs", value.elapsedMs).put("slot", value.slot)
            .putNullable("durationMs", value.durationMs).putNullable("state", value.state?.name)) }
        val (decisions, decisionsDropped) = AsiDecisionJournal.snapshot()
        val decisionHistory = JSONArray()
        decisions.forEach { event -> decisionHistory.put(JSONObject()
            .put("decisionElapsedMs", event.atMs).put("sequence", event.sequence).put("state", event.state)
            .put("thermalRisk", event.thermalRisk).put("networkRisk", event.networkRisk)
            .put("previewCommandFps", event.previewFps).put("groupCommandFps", JSONArray(event.groupFps))
            .put("groupCommandSlots", JSONArray(event.groupSlots)).putNullable("bitrateCommandBps", event.bitrateCommandBps)
            .putNullable("bitrateResult", event.bitrateResult).put("manualResults", JSONArray(event.manualResults))
            .put("rejectedCount", event.rejectedCount).put("reason", event.reason)) }
        return JSONObject().put("recording", mutable.value.recording)
            .put("header", header).put("samples", JSONArray(records.toList()))
            .put("events", history).put("eventsDropped", events.dropped)
            .put("asiDecisionEvents", decisionHistory).put("asiDecisionEventsDropped", decisionsDropped).toString(2)
    }

    /**
     * Phase 03B follow-up: explicit, user-controlled plain-text diagnostic
     * export assembled from the SAME bounded session counters as [json].
     * Only fixed-schema numbers, enum names and system identity enter the
     * builder; every text field is sanitized again by [DiagnosticsReport].
     * Unavailable metrics stay null so the report prints NOT AVAILABLE.
     */
    @Synchronized fun textReport(): String {
        val last = records.lastOrNull()
        val capture = last?.optJSONObject("capture")
        val first = status.destinations.firstOrNull()
        val nowMs = SystemClock.elapsedRealtime()
        // ASI session identity travels with every sample; a stale sample from
        // an earlier coordinator/session cannot qualify as current evidence.
        val currentAsiSession = com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.asi.sessionId
        val sampleSession = last?.optJSONObject("asi")?.optLong("sessionId", -1L)
        val sessionEpoch = status.sessionEpochMs
        val sessionMatches = sessionEpoch != null && sessionEpoch > 0L &&
            last != null && !last.isNull("sessionEpochElapsedMs") &&
            last.optLong("sessionEpochElapsedMs", -1L) == sessionEpoch &&
            sampleSession == currentAsiSession
        val encodedSamples = last?.optJSONObject("asi")?.optJSONArray("lastBitrateCommands")
            ?.let { commands ->
                (0 until commands.length()).mapNotNull { i -> commands.optJSONObject(i) }
                    .mapNotNull { command ->
                        val output = command.optJSONObject("codecOutput") ?: return@mapNotNull null
                        DiagnosticEvidence.EncodedBitrateSample(
                            startMs = output.optLong("startMs", -1L),
                            endMs = output.optLong("endMs", -1L),
                            bitrateBps = output.optDouble("bitrateBps", Double.NaN),
                            commandSubmittedAtMs = command.optLong("submittedAtMs", -1L),
                            encoderGeneration = output.optLong("encoderGeneration", -1L)
                                .takeIf { it >= 0L },
                            expectedGeneration = first?.expectedEncoderGeneration,
                            sessionMatches = sessionMatches
                        )
                    }
            }.orEmpty()
        val measuredEncodedBps = DiagnosticEvidence.latestEncodedBitrateBps(
            encodedSamples, nowMs, sessionMatches)
        val audioLifecycle = DiagnosticEvidence.AudioLifecycle(
            encoderActive = first?.audioEncoderActive,
            packetProgress = first?.audioEncodedState?.let { raw ->
                runCatching { com.jubersaleem.mobilegamingstreamer.capture.AudioEncodedProgress.State.valueOf(raw) }
                    .getOrNull()
            },
            audioPackets = first?.delivery?.audioPackets,
            stateFresh = first?.audioStateFresh == true
        )
        val audioStatus = first?.audioStatus?.takeIf { it in setOf(
            DiagnosticEvidence.AudioEncoderStatus.ACTIVE_CONFIRMED.label,
            DiagnosticEvidence.AudioEncoderStatus.INITIALIZED_NO_PROGRESS.label,
            DiagnosticEvidence.AudioEncoderStatus.PACKETS_PROGRESSING.label,
            DiagnosticEvidence.AudioEncoderStatus.STOPPED.label,
            DiagnosticEvidence.AudioEncoderStatus.NOT_AVAILABLE.label
        ) } ?: DiagnosticEvidence.audioStatus(audioLifecycle).label
        val incidents = events.snapshot().map { entry ->
            DiagnosticsReport.Incident(
                offsetSec = entry.elapsedMs / 1000L,
                id = entry.type.name,
                detail = "slot=${entry.slot}" +
                    (entry.state?.let { " state=${it.name}" } ?: "") +
                    (entry.durationMs?.let { " toLiveMs=$it" } ?: "")
            )
        }
        val stageCounts = last?.optJSONArray("stages")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                val stage = array.optJSONObject(index) ?: return@mapNotNull null
                if (stage.optInt("windowSeconds", 0) != 5) return@mapNotNull null
                "%s lane %d: %d events (%.1f/s, local stage only)".format(
                    stage.optString("stage"), stage.optInt("lane"),
                    stage.optInt("events"), stage.optDouble("eventRate", 0.0))
            }
        } ?: emptyList()
        val transport = status.destinations.map { d ->
            val delivery = d.delivery
            DiagnosticsReport.TransportEvidence(
                slot = d.slot,
                state = d.state,
                videoBytesWritten = delivery?.videoBytes?.takeIf { d.generationMatch == "MATCH" },
                confirmedVideoProgress = delivery?.videoPackets?.let { it > 0L }
                    ?.takeIf { d.generationMatch == "MATCH" },
                writeFailureCount = d.writeFailureCount,
                queueDepth = null,
                writeIntervalMeanMs = delivery?.video5?.intervalMeanMs
                    ?.takeIf { d.generationMatch == "MATCH" },
                reconnectAttempts = d.retryAttemptsUsed ?: d.reconnects,
                recoveryResult = d.recoveryPhase?.takeIf { it == "RECONNECTING" }
                    ?.let { "IN_PROGRESS" } ?: delivery?.failure?.name.takeIf { d.generationMatch == "MATCH" },
                stalledMs = d.stalledMs,
                deliveredBitrateBps = delivery?.video5?.bitrateBps
                    ?.takeIf { it.isFinite() && d.generationMatch == "MATCH" }?.toLong(),
                generationMatch = d.generationMatch
            )
        }
        val evidence = DiagnosticsReport.Evidence(
            device = DiagnosticsReport.DeviceEvidence(
                versionName = header.optString("version").ifBlank { null },
                versionCode = header.optLong("versionCode", -1L).takeIf { it > 0L },
                androidApi = header.optInt("androidApi", 0).takeIf { it > 0 },
                deviceModel = header.optString("deviceModel").ifBlank { null },
                abi = header.optString("abi").ifBlank { null },
                encoderIdentity = first?.verifiedEncoderName?.takeIf {
                    it in setOf("avc", "hevc")
                },
                codec = DiagnosticEvidence.describeCodec(
                    DiagnosticEvidence.VideoCodecIdentity.fromRequest(first?.selectedCodec),
                    DiagnosticEvidence.VideoCodecIdentity.fromMime(first?.verifiedCodecMime)
                        ?: DiagnosticEvidence.VideoCodecIdentity.fromRequest(first?.verifiedCodec)
                ),
                selectedWidth = first?.selectedWidth,
                selectedHeight = first?.selectedHeight,
                selectedFps = first?.selectedFps
            ),
            framing = first?.let { d ->
                DiagnosticsReport.FramingEvidence(
                    sourceWidth = d.sourceWidth,
                    sourceHeight = d.sourceHeight,
                    canvasWidth = d.canvasWidth ?: d.codecWidth,
                    canvasHeight = d.canvasHeight ?: d.codecHeight,
                    scaling = d.scaling,
                    rotationDegrees = d.rotationDegrees,
                    cropRect = d.cropRect,
                    destinationRect = d.destinationRect,
                    encoderWidth = d.codecWidth,
                    encoderHeight = d.codecHeight,
                frameSizeMismatch = d.frameSizeMismatch,
                isolatedDestination = true,
                sourceDimensionsBasis = d.sourceDimensionsBasis,
                geometryEvidenceBasis = d.geometryEvidenceBasis
            )
            },
            rendering = DiagnosticsReport.RenderingEvidence(
                // Stage rates are local producer/encoder events, never receiver FPS.
                localRenderCadenceFps = last?.optJSONArray("stages")?.let { array ->
                    (0 until array.length()).mapNotNull { i -> array.optJSONObject(i) }
                        .firstOrNull { it.optString("stage") == "SCENE_DRAW" && it.optInt("windowSeconds", 0) == 5 }
                        ?.optDouble("eventRate", Double.NaN)?.takeIf { it.isFinite() }
                },
                gpuTimingMs = null,
                eglContextLossCount = null,
                shaderOrRenderErrorCount = last?.optJSONArray("stages")?.let { array ->
                    (0 until array.length()).mapNotNull { i -> array.optJSONObject(i) }
                        .filter { it.optString("stage") == "STAGE_ERROR" && it.optInt("windowSeconds", 0) == 5 }
                        .sumOf { it.optInt("events", 0) }.takeIf { it > 0 }
                },
                stageEventCounts = stageCounts
            ),
            encoder = DiagnosticsReport.EncoderEvidence(
                localEncodedFps = last?.optJSONArray("stages")?.let { array ->
                    (0 until array.length()).mapNotNull { i -> array.optJSONObject(i) }
                        .firstOrNull { it.optString("stage") == "ENCODED_VIDEO" && it.optInt("windowSeconds", 0) == 5 }
                        ?.optDouble("eventRate", Double.NaN)?.takeIf { it.isFinite() }
                },
                configuredBitrateBps = first?.selectedVideoKbps?.toLong()?.times(1000L),
                // Only the latest fresh compressed codec-output window counts as
                // encoded bitrate; socket video bytes/s is delivered bitrate.
                encodedBitrateBps = measuredEncodedBps
            ),
            transport = transport,
            audio = DiagnosticsReport.AudioEvidence(
                source = if (status.route == "independent") "shared audio encode" else "shared audio encode",
                route = null,
                encodingStatus = audioStatus,
                packetProgress = first?.delivery?.audioPackets?.takeIf { first.generationMatch == "MATCH" },
                avSyncEvidence = null
            ),
            health = DiagnosticsReport.HealthEvidence(
                cpuMs = last?.optLong("processCpuMs", -1L)?.takeIf { it >= 0L },
                pssKb = last?.optInt("pssKb", -1)?.takeIf { it > 0 },
                thermalStatus = last?.opt("thermalStatus")?.let {
                    if (it == JSONObject.NULL) null else it.toString()
                },
                gcCount = last?.optJSONObject("gcCumulative")?.optLong("art.gc.gc-count", -1L)?.takeIf { it >= 0L },
                // Encoded-workload decisions are policy strings, not counted events;
                // capture interruptions are not exposed by the bounded event history.
                workloadAdmissionEvents = null,
                watchdogTransitions = incidents.count {
                    it.id == "STALL_RECOVERY_SCHEDULED" || it.id == "WATCHDOG_STOP"
                }.toLong(),
                captureInterruptions = null
            )
        )
        val input = DiagnosticsReport.Input(
            appVersion = header.optString("version"),
            buildFingerprint = header.optString("installedBaseApkSha256").ifBlank { "NOT AVAILABLE" }.take(12),
            packageName = header.optString("package"),
            signingSha1 = DiagnosticsReport.NOT_AVAILABLE,
            generatedAtIso = java.time.Instant.now().toString(),
            destinations = status.destinations.map { d ->
                DiagnosticsReport.DestinationRow(
                    label = "Destination ${d.slot}",
                    kind = status.route,
                    status = "SESSION_STATE",
                    outputState = d.state,
                    selectedCodec = d.selectedCodec,
                    verifiedCodec = d.verifiedCodec
                )
            },
            sessionId = status.sessionEpochMs?.let { "epoch=$it" } ?: "",
            projectionLine = capture?.let { c ->
                "projection=${c.optBoolean("projectionActive")} virtualDisplay=${c.optBoolean("virtualDisplayActive")} " +
                    "capturePublishedFrames=${c.optLong("publishedFramesTotal", 0L)} (local capture timestamps; not receiver FPS)"
            } ?: "",
            encoderLine = first?.let { d ->
                val requested = d.originalRequest?.let { r -> "requested ${r.width}x${r.height} @ ${r.fps} fps" }
                    ?: "requested NOT AVAILABLE"
                val selected = "${d.selectedWidth ?: "?"}x${d.selectedHeight ?: "?"} @ ${d.selectedFps ?: "?"} fps (selected)"
                val verified = if (d.canvasWidth != null && d.canvasHeight != null)
                    " • verified codec canvas ${d.canvasWidth}x${d.canvasHeight}"
                else " • verified codec canvas NOT AVAILABLE"
                val producer = if (d.sourceDimensionsBasis == "PRODUCER_MEASURED" &&
                    d.sourceWidth != null && d.sourceHeight != null)
                    " • producer source ${d.sourceWidth}x${d.sourceHeight}"
                else " • producer source NOT AVAILABLE"
                listOf(requested, selected, verified, producer).joinToString(" • ")
            } ?: "",
            evidence = evidence
        )
        return DiagnosticsReport.render(input)
    }

    private fun JSONObject.putNullable(key: String, value: Any?): JSONObject = put(key, value ?: JSONObject.NULL)

    private fun <T> measurementJson(value: com.jubersaleem.mobilegamingstreamer.capture.AsiCoordinator.Measurement<T>,
        includeValue: Boolean = true): JSONObject {
        val raw = value.value
        val safe = if (!includeValue || raw is Float && !raw.isFinite() || raw is Double && !raw.isFinite()) null else raw
        return JSONObject().put("freshness", value.freshness.name).putNullable("sampledAtMs", value.sampledAtMs)
            .putNullable("ageMs", value.ageMs).putNullable("value", safe)
    }

    /** T06 aggregate workload: group count, aggregate encoded pixels/s and total uplink.
     * Diagnostics-only — reports configured cost, never changes any streaming behaviour. */
    private fun workloadJson(
        agg: com.jubersaleem.mobilegamingstreamer.capture.WorkloadAggregate.Summary?
    ): Any = agg?.let {
        JSONObject()
            .put("independentEncoders", it.independent)
            .put("encoderGroupCount", it.groupCount)
            .put("destinationCount", it.destinationCount)
            .put("aggregateEncodedPixelsPerSecond", it.aggregateEncodedPixelsPerSecond)
            .put("aggregateUplinkKbps", it.aggregateUplinkKbps)
            .put("aggregateAudioKbps", it.upload.audioKbps)
            .put("aggregateProtocolOverheadKbps", it.upload.protocolOverheadKbps)
            .put("aggregateSafetyMarginKbps", it.upload.safetyMarginKbps)
            .put("aggregateTotalKbps", it.upload.totalKbps)
            .put("measurementFreshness", it.measurementFreshness)
            .putNullable("aggregateMeasuredEncodedPixelsPerSecond", it.freshMeasuredEncodedPixelsPerSecond)
            .put("groups", JSONArray(it.groups.map { g -> JSONObject()
                .put("members", JSONArray(g.members))
                .put("width", g.width).put("height", g.height).put("fps", g.snappedFps)
                .put("encodedPixelsPerSecond", g.encodedPixelsPerSecond) }))
    } ?: JSONObject.NULL
}
