package com.jubersaleem.mobilegamingstreamer.overlay

import com.jubersaleem.mobilegamingstreamer.capture.AsiControlFeed
import com.jubersaleem.mobilegamingstreamer.capture.AsiControlModel
import com.jubersaleem.mobilegamingstreamer.capture.AsiCoordinator

/** Read-only projection of the service-owned ASI session; no policy or controller. */
internal object FloatingAsiModel {
    data class View(val compact: String, val detail: String, val sessionId: Long?,
        val autoEnabled: Boolean?, val canToggle: Boolean)

    fun render(snapshot: AsiControlFeed.Snapshot, now: Long, active: Boolean, autoEnabled: Boolean?,
        currentSessionId: Long): View {
        val plan = snapshot.plan
        if (!active || plan == null || plan.sessionId != currentSessionId || now < plan.atMs || now - plan.atMs > 5_000)
            return View("ASI —", "ASI session or observations unavailable or stale", null, null, false)
        val screen = AsiControlModel.render(snapshot, now, true)
        val mode = if (!plan.automaticWorkload) "CUSTOM" else when (autoEnabled) {
            true -> "ABR ON"; false -> "ABR OFF"; null -> "ABR ?"
        }
        val groups = plan.measurements?.groups?.takeIf {
            it.freshness == AsiCoordinator.Freshness.FRESH && it.sampledAtMs?.let { at ->
                now >= at && now - at <= 5_000
            } == true
        }
        val cadence = groups?.value.orEmpty().singleOrNull()?.encodedCadence
            ?.takeIf { now >= it.atMs && now - it.atMs <= 5_000 }
        val fps = cadence?.fps?.takeIf { it.isFinite() && it >= 0 }?.let { "${it.toInt()}fps" } ?: "fps —"
        val bitrateWindow = plan.observedCodecOutput.values.singleOrNull()
            ?.takeIf { now >= it.endMs && now - it.endMs <= 5_000 && it.bytes > 0 && it.frames > 0 }
        val bitrateKbps = bitrateWindow?.bitrateBps?.takeIf { it.isFinite() && it > 0 }
            ?.let { (it / 1000).toInt() }
        val bitrate = bitrateKbps?.let { "$it kbps" } ?: "rate —"
        val compactMode = if (!plan.automaticWorkload) "CUSTOM" else when (autoEnabled) {
            true -> "ABR+"; false -> "ABR−"; null -> "ABR?"
        }
        val compactState = when (plan.state) {
            AsiCoordinator.State.INITIALIZING -> "INIT"
            AsiCoordinator.State.STABLE -> "STABLE"
            AsiCoordinator.State.CAUTION -> "CAUTION"
            AsiCoordinator.State.ADAPTING -> "ADAPT"
            AsiCoordinator.State.RECOVERING -> "RECOVER"
            AsiCoordinator.State.CRITICAL -> "CRITICAL"
        }
        val compact = "$compactMode $compactState ${fps.replace("fps —", "—fps")} ${bitrateKbps?.let { "${it}k" } ?: "—k"}"
        val detail = buildString {
            append("ASI ").append(plan.state.name).append(" · ").append(mode).append('\n')
            append("Operating state: ").append(screen.status).append('\n')
            append("Local codec: ").append(fps).append(" · ").append(bitrate)
                .append(" (recent codec window; not receiver playback)").append('\n')
            append(screen.detail).append('\n')
            screen.signals.forEach { append(it.label).append(": ").append(it.value).append('\n') }
            screen.workload.forEach { append(it.label).append(": ").append(it.value).append('\n') }
            screen.commands.forEach { append(it.label).append(": ").append(it.value).append('\n') }
            append("Recovery: ").append(screen.recovery)
        }
        return View(compact, detail, plan.sessionId, autoEnabled,
            plan.automaticWorkload && autoEnabled != null)
    }
}
