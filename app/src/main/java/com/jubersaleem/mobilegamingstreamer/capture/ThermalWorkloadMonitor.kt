package com.jubersaleem.mobilegamingstreamer.capture

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Service-owned event observation. Uses the existing heartbeat, never another polling thread.
 * No endpoints, device identifiers, pixels, or network calls. Encoded workload decisions are published separately from the preview policy.
 */
object ThermalWorkloadMonitor {
    private val mutable = MutableStateFlow(ThermalWorkloadPolicy.Budget())
    val state = mutable.asStateFlow()
    /** Maximum refresh reported by the phone's display modes; local monitor only. */
    @Volatile var displayMaxPreviewFps: Int = RefreshRatePolicy.DEFAULT_DISPLAY_MAX_FPS
        private set
    internal fun publishDisplayMaxPreviewFps(fps: Int) {
        displayMaxPreviewFps = RefreshRatePolicy.displayMaxFps(
            fps.toFloat().takeIf { it > 0f }, emptyList())
    }
    @Volatile var previewFps: Int = RefreshRatePolicy.DEFAULT_DISPLAY_MAX_FPS
        private set
    // Replaced at service teardown so retired render threads cannot mutate a new session.
    private val autoBitrateMutable = MutableStateFlow<Boolean?>(null)
    internal val autoBitrate = autoBitrateMutable.asStateFlow()
    internal fun publishAutoBitrate(enabled: Boolean) { autoBitrateMutable.value = enabled }
    internal fun currentSessionId(): Long = asi.sessionId

    /** Advisory Smart Auto decision for the active session, published by heartbeat tick sites. */
    @Volatile internal var smartAutoDecision: RuntimeAdaptationCoordinator.Decision? = null; private set
    /** True while the advisory caps optional work (background/overlay/effects). */
    @Volatile internal var optionalWorkOff: Boolean = false; private set
    /** True while the advisory allows scene-switch effects/animations to render. */
    @Volatile internal var sceneEffectsAllowed: Boolean = true; private set
    /** Session-scoped cap applied to published encoded FPS caps (min with the plan-driven caps). */
    @Volatile private var smartAutoAdvisoryCapFps: Int? = null

    /**
     * Apply the advisory Smart Auto decision to viewable actuation surfaces.
     * Only tightens: never raises preview/effect limits above what the plan already chose.
     */
    @Synchronized
    internal fun applySmartAuto(decision: RuntimeAdaptationCoordinator.Decision?) {
        smartAutoDecision = decision
        optionalWorkOff = SmartAutoAdvisory.optionalWorkOff(decision)
        sceneEffectsAllowed = SmartAutoAdvisory.sceneEffectsAllowed(decision)
        if (decision != null) {
            previewFps = minOf(previewFps, SmartAutoAdvisory.previewCap(previewFps, decision))
            smartAutoAdvisoryCapFps = SmartAutoAdvisory.encodedCap(decision)
        } else {
            smartAutoAdvisoryCapFps = null
        }
    }

    private fun clearAdvisory() {
        smartAutoDecision = null
        optionalWorkOff = false
        sceneEffectsAllowed = true
        smartAutoAdvisoryCapFps = null
    }
    // Process-unique and renewed per service session; retained through stop so
    // its final status remains readable. No device or destination identity.
    @Volatile internal var statusOwnerId: String = java.util.UUID.randomUUID().toString()
        private set
    private val asiControlMutable = MutableStateFlow(AsiControlFeed.Snapshot())
    internal val asiControl = asiControlMutable.asStateFlow()
    private val controlFeed = AsiControlFeed { asiControlMutable.value = it }
    private fun nextObserver(active: Boolean = false): (AsiCoordinator.Plan) -> Unit {
        val ticket = controlFeed.begin(active)
        return { plan ->
            controlFeed.publish(ticket, plan) {
                com.jubersaleem.mobilegamingstreamer.diagnostics.AsiDecisionJournal.record(plan)
            }
        }
    }
    private fun newCoordinator() = AsiCoordinator(nextObserver(), displayMaxPreviewFps)
    @Volatile internal var asi = newCoordinator(); private set
    private var power: PowerManager? = null
    private var activityManager: android.app.ActivityManager? = null
    private var appContext: Context? = null
    private var cpuBaseline: DeviceVitals.CpuBaseline? = null
    private val memoryInfo = android.app.ActivityManager.MemoryInfo()
    private var lastMemoryMs = Long.MIN_VALUE / 2
    @Volatile private var status: Int? = null
    @Volatile private var listenerStatusAtMs: Long = Long.MIN_VALUE
    data class Observation(val status: Int?, val atMs: Long,
        val headroom: Float? = null, val headroomAtMs: Long? = null)
    @Volatile var observation = Observation(null, 0L); private set
    @Volatile var captureFreshnessState: String = "NOT_MEASURED"; private set
    internal fun publishCaptureHealth(state: CaptureFrameHealth.State) { captureFreshnessState = state.name }
    internal data class EncodedCaps(val sessionId: Long, val fps: List<Int>)
    @Volatile internal var encodedCaps = EncodedCaps(0, emptyList()); private set
    val encodedAdmissionCaps: List<Int> get() = encodedCaps.fps
    /**
     * One session-wide advisory clamp shared by the source submission cadence
     * and the published encoded caps. Applying it in both places prevents the
     * classic GL render loop from drawing frames that VideoEncoder.fpsLimiter
     * will immediately drop, while never raising a limit above the ASI plan.
     */
    internal fun effectiveEncodedCap(commandedFps: Int): Int {
        val advisory = smartAutoAdvisoryCapFps
        return (if (advisory != null) minOf(commandedFps, advisory) else commandedFps).coerceIn(1, 120)
    }
    internal fun publishEncodedCaps(sessionId: Long, caps: List<Int>) {
        // Up to 8 independent encoder groups (EncoderWorkloadAdmission's hard bound).
        encodedCaps = EncodedCaps(sessionId, caps.map { effectiveEncodedCap(it) }.take(8))
    }
    private val outputMutable = MutableStateFlow<Map<String, String>>(emptyMap())
    val outputState = outputMutable.asStateFlow()
    internal data class OutputEvidence(val atMs: Long, val descriptions: List<String>)
    private val outputEvidenceMutable = MutableStateFlow<OutputEvidence?>(null)
    internal val outputEvidence = outputEvidenceMutable.asStateFlow()
    internal fun publishOutputs(decisions: Map<String, String>) {
        outputMutable.value = decisions
        outputEvidenceMutable.value = OutputEvidence(SystemClock.elapsedRealtime(), decisions.values.distinct())
    }
    data class ForceRenderState(val requestedFps: Int?, val appliedFps: Int?, val result: String)
    @Volatile var forceRenderState = ForceRenderState(null, null, "NOT_APPLICABLE"); private set
    internal fun publishForceRender(requested: Int, applied: Int, succeeded: Boolean, exhausted: Boolean = false) {
        forceRenderState = ForceRenderState(requested, applied.takeIf { it > 0 },
            if (succeeded) "SETTER_RETURNED_UNVERIFIED" else if (exhausted) "RETRY_EXHAUSTED" else "FAILED")
    }
    private var headroom: Float? = null
    private var lastHeadroomMs = Long.MIN_VALUE / 2
    private var generation = 0L
    private var listener: PowerManager.OnThermalStatusChangedListener? = null
    private var audioManager: android.media.AudioManager? = null
    private var audioCallback: android.media.AudioDeviceCallback? = null
    private var audioInputs: List<String>? = null
    @Volatile internal var audioTopologyMonitored = false; private set
    private fun audioInputSignature(manager: android.media.AudioManager): List<String> =
        manager.getDevices(android.media.AudioManager.GET_DEVICES_INPUTS).map { "${it.id}:${it.type}" }.sorted()

    private fun startAudioTopology(context: Context) {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager ?: return
        try {
            audioInputs = audioInputSignature(manager)
            val ticket = generation
            val callback = object : android.media.AudioDeviceCallback() {
                private fun changed() {
                    if (ticket != generation) return
                    val current = try { audioInputSignature(manager) } catch (_: RuntimeException) { null }
                    if (current == null || current != audioInputs) AdaptiveWorkloadStore.retire()
                    audioInputs = current
                    if (current == null) audioTopologyMonitored = false
                }
                override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>) = changed()
                override fun onAudioDevicesRemoved(removedDevices: Array<out android.media.AudioDeviceInfo>) = changed()
            }
            manager.registerAudioDeviceCallback(callback, android.os.Handler(android.os.Looper.getMainLooper()))
            audioManager = manager; audioCallback = callback; audioTopologyMonitored = true
        } catch (_: RuntimeException) { audioInputs = null; audioTopologyMonitored = false }
    }


    /** Called from the service main thread. Idempotent, no Activity retained. */
    fun start(context: Context) {
        // Publish the display ceiling before stop() builds the fresh coordinator so
        // its preview policy starts on the right refresh bound without a double swap.
        publishDisplayMaxPreviewFps(DisplayRefreshProvider.read(context.applicationContext)
            ?: RefreshRatePolicy.DEFAULT_DISPLAY_MAX_FPS)
        stop()
        appContext = context.applicationContext
        previewFps = displayMaxPreviewFps
        mutable.value = ThermalWorkloadPolicy.Budget(displayMaxPreviewFps)
        cpuBaseline = DeviceVitals.cpuBaseline()
        power = context.applicationContext.getSystemService(PowerManager::class.java)
        activityManager = context.applicationContext.getSystemService(android.app.ActivityManager::class.java)
        startAudioTopology(context.applicationContext)
        val ticket = generation
        val observer = PowerManager.OnThermalStatusChangedListener { value ->
            if (ticket == generation) {
                status = value
                // Only a real OS callback earns a fresh observation timestamp;
                // a later heartbeat without a new callback must not age-reset it.
                listenerStatusAtMs = SystemClock.elapsedRealtime()
            }
        }
        listener = observer
        try {
            status = power?.currentThermalStatus
            power?.addThermalStatusListener(context.mainExecutor, observer)
        } catch (_: RuntimeException) { status = null }
        sample()
    }

    /** Called on the service thread only after the previous capture owner has released. */
    internal fun beginSession(automaticWorkload: Boolean = true) {
        statusOwnerId = java.util.UUID.randomUUID().toString()
        lateinit var next: AsiCoordinator
        next = asi.nextSession(nextObserver(active = true), automaticWorkload) { sample ->
            AdaptiveWorkloadStore.observe(next.sessionId, sample)
        }
        EncoderCapabilityProbe.beginInitSession(next.sessionId)
        // The old coordinator is retired before clearing its published values.
        // Its render callbacks cannot republish after nextSession returns.
        clearAdvisory()
        encodedCaps = EncodedCaps(next.sessionId, emptyList())
        outputMutable.value = emptyMap()
        outputEvidenceMutable.value = null
        autoBitrateMutable.value = null
        captureFreshnessState = "NOT_MEASURED"
        asi = next
    }

    /** Invalidate both control and presentation before native teardown. */
    internal fun retireSession() {
        clearAdvisory()
        EncoderCapabilityProbe.retireInitSession(asi.sessionId)
        asi.retire()
        AdaptiveWorkloadStore.retire()
        controlFeed.begin(false)
        outputEvidenceMutable.value = null
        outputMutable.value = emptyMap()
        autoBitrateMutable.value = null
    }

    /** Called by the existing two-second service heartbeat for BOTH output routes. */
    fun sample() {
        val now = SystemClock.elapsedRealtime()
        if (Build.VERSION.SDK_INT >= 30 && now - lastHeadroomMs >= 10_000L) {
            lastHeadroomMs = now
            headroom = try { power?.getThermalHeadroom(10)?.takeIf { it.isFinite() } }
                catch (_: RuntimeException) { null }
        }
        // System low-memory state is checked at most every 10 seconds and only
        // limits the optional local preview. A failed read never means healthy.
        if (now - lastMemoryMs >= 10_000L) {
            lastMemoryMs = now
            val memReadOk = try { activityManager?.let { it.getMemoryInfo(memoryInfo); true } == true }
                catch (_: RuntimeException) { false }
            val low = if (memReadOk) memoryInfo.lowMemory else null
            asi.observeMemory(now, low)
            val ctx = appContext
            val battery = if (ctx != null) DeviceVitals.readBattery(ctx) else (null to null)
            val powerSave = try { power?.isPowerSaveMode } catch (_: RuntimeException) { null }
            val cpuPct = DeviceVitals.cpuPercentSince(cpuBaseline)?.toFloat()
            cpuBaseline = DeviceVitals.cpuBaseline()
            asi.observeVitals(
                now = now,
                availMemoryBytes = if (memReadOk) memoryInfo.availMem else null,
                totalMemoryBytes = if (memReadOk) memoryInfo.totalMem else null,
                batteryPercent = battery.first,
                batteryTempDeciC = battery.second,
                powerSaveMode = powerSave,
                processCpuPercent = cpuPct,
                availableCpuCount = Runtime.getRuntime().availableProcessors().takeIf { it > 0 }
            )
        }
        // A listener value is only as old as the callback, not this heartbeat. Read the
        // platform status afresh before assigning a heartbeat timestamp; failed reads
        // become unknown instead of silently refreshing a cached cool status.
        val callbackStatus = status.takeIf { listenerStatusAtMs >= 0L && now - listenerStatusAtMs <= 2_000L }
        val observedStatus = callbackStatus ?: try { power?.currentThermalStatus }
            catch (_: RuntimeException) { null }
        val statusAtMs = if (callbackStatus != null) listenerStatusAtMs else now
        status = observedStatus
        observation = Observation(observedStatus, statusAtMs, headroom, lastHeadroomMs.takeIf { it >= 0L })
        val evaluation = asi.evaluateThermal(now, observedStatus, statusAtMs, headroom, observation.headroomAtMs)
        previewFps = RefreshRatePolicy.effectivePreviewCap(displayMaxPreviewFps, evaluation.plan.previewFps)
        val budget = if (evaluation.plan.memoryPreviewLimited) evaluation.preview.copy(
            previewFps = evaluation.plan.previewFps, constrained = true,
            message = "OS low-memory pressure: optional preview capped at ${evaluation.plan.previewFps} FPS; stream quality unchanged. Clear memory evidence is required before recovery.")
            else evaluation.preview
        if (mutable.value != budget) mutable.value = budget
    }

    fun stop() {
        generation++
        listener?.let { observer ->
            try { power?.removeThermalStatusListener(observer) } catch (_: RuntimeException) { }
        }
        listener = null
        audioCallback?.let { callback -> try { audioManager?.unregisterAudioDeviceCallback(callback) } catch (_: RuntimeException) { } }
        audioCallback = null; audioManager = null; audioInputs = null; audioTopologyMonitored = false
        power = null; activityManager = null; appContext = null; cpuBaseline = null; lastMemoryMs = Long.MIN_VALUE / 2
        status = null; headroom = null
        lastHeadroomMs = Long.MIN_VALUE / 2
        clearAdvisory()
        EncoderCapabilityProbe.retireInitSession(asi.sessionId)
        asi.retire()
        AdaptiveWorkloadStore.retire()
        autoBitrateMutable.value = null
        outputEvidenceMutable.value = null
        observation = Observation(null, 0L); outputMutable.value = emptyMap(); encodedCaps = EncodedCaps(0, emptyList()); captureFreshnessState = "NOT_MEASURED"
        forceRenderState = ForceRenderState(null, null, "NOT_APPLICABLE")
        asi = newCoordinator(); previewFps = displayMaxPreviewFps
        mutable.value = ThermalWorkloadPolicy.Budget(displayMaxPreviewFps)
    }
}
