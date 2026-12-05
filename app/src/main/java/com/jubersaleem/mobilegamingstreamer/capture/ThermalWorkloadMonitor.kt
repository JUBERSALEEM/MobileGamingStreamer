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
    @Volatile var previewFps: Int = 60
        private set
    private var policy = ThermalWorkloadPolicy()
    // Replaced at service teardown so retired render threads cannot mutate a new session.
    @Volatile private var asiGeneration = 0L
    private fun nextObserver(): (AsiCoordinator.Plan) -> Unit {
        val ticket = ++asiGeneration
        return { if (ticket == asiGeneration) com.jubersaleem.mobilegamingstreamer.diagnostics.AsiDecisionJournal.record(it) }
    }
    private fun newCoordinator() = AsiCoordinator(nextObserver())
    @Volatile internal var asi = newCoordinator(); private set
    private var power: PowerManager? = null
    @Volatile private var status: Int? = null
    data class Observation(val status: Int?, val atMs: Long,
        val headroom: Float? = null, val headroomAtMs: Long? = null)
    @Volatile var observation = Observation(null, 0L); private set
    @Volatile var captureFreshnessState: String = "NOT_MEASURED"; private set
    internal fun publishCaptureHealth(state: CaptureFrameHealth.State) { captureFreshnessState = state.name }
    @Volatile var encodedAdmissionCaps: List<Int> = emptyList(); private set
    internal fun publishEncodedCaps(caps: List<Int>) { encodedAdmissionCaps = caps.take(3).map { it.coerceIn(1, 120) } }
    private val outputMutable = MutableStateFlow<Map<String, String>>(emptyMap())
    val outputState = outputMutable.asStateFlow()
    internal fun publishOutputs(decisions: Map<String, String>) { outputMutable.value = decisions }
    data class ForceRenderState(val requestedFps: Int?, val appliedFps: Int?, val result: String)
    @Volatile var forceRenderState = ForceRenderState(null, null, "NOT_APPLICABLE"); private set
    internal fun publishForceRender(requested: Int, applied: Int, succeeded: Boolean) {
        forceRenderState = ForceRenderState(requested, applied.takeIf { it > 0 },
            if (succeeded) "SETTER_RETURNED_UNVERIFIED" else "FAILED")
    }
    private var headroom: Float? = null
    private var lastHeadroomMs = Long.MIN_VALUE / 2
    private var generation = 0L
    private var listener: PowerManager.OnThermalStatusChangedListener? = null

    /** Called from the service main thread. Idempotent, no Activity retained. */
    fun start(context: Context) {
        stop()
        power = context.applicationContext.getSystemService(PowerManager::class.java)
        val ticket = generation
        val observer = PowerManager.OnThermalStatusChangedListener { value ->
            if (ticket == generation) status = value
        }
        listener = observer
        try {
            status = power?.currentThermalStatus
            power?.addThermalStatusListener(context.mainExecutor, observer)
        } catch (_: RuntimeException) { status = null }
        sample()
    }

    /** Called on the service thread only after the previous capture owner has released. */
    internal fun beginSession() { asi = asi.nextSession(nextObserver()) }

    /** Called by the existing two-second service heartbeat for BOTH output routes. */
    fun sample() {
        val now = SystemClock.elapsedRealtime()
        if (Build.VERSION.SDK_INT >= 30 && now - lastHeadroomMs >= 10_000L) {
            lastHeadroomMs = now
            headroom = try { power?.getThermalHeadroom(10)?.takeIf { it.isFinite() } }
                catch (_: RuntimeException) { null }
        }
        // A listener value is only as old as the callback, not this heartbeat. Read the
        // platform status afresh before assigning a heartbeat timestamp; failed reads
        // become unknown instead of silently refreshing a cached cool status.
        val observedStatus = try { power?.currentThermalStatus }
            catch (_: RuntimeException) { null }
        status = observedStatus
        observation = Observation(observedStatus, now, headroom, lastHeadroomMs.takeIf { it >= 0L })
        val freshHeadroom = freshThermalHeadroom(now, headroom, observation.headroomAtMs)
        val next = policy.update(now, observedStatus, freshHeadroom)
        val plan = asi.updateThermal(now, AsiCoordinator.ThermalInput(observedStatus, now, headroom,
            observation.headroomAtMs, next.previewFps))
        previewFps = plan.previewFps
        val reported = if (previewFps != next.previewFps) next.copy(previewFps = previewFps,
            constrained = true, message = "Local preview cap $previewFps FPS: ASI recovery is gradual and requires fresh thermal evidence.") else next
        if (mutable.value != reported) mutable.value = reported
    }

    fun stop() {
        generation++
        listener?.let { observer ->
            try { power?.removeThermalStatusListener(observer) } catch (_: RuntimeException) { }
        }
        listener = null
        power = null; status = null; headroom = null
        lastHeadroomMs = Long.MIN_VALUE / 2
        observation = Observation(null, 0L); outputMutable.value = emptyMap(); encodedAdmissionCaps = emptyList(); captureFreshnessState = "NOT_MEASURED"
        forceRenderState = ForceRenderState(null, null, "NOT_APPLICABLE")
        policy = ThermalWorkloadPolicy(); asi = newCoordinator(); previewFps = 60
        mutable.value = ThermalWorkloadPolicy.Budget()
    }
}
