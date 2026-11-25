package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Phase 2: the lifecycle of ONE independent output pipeline.
 *
 * The whole point of the dual-output architecture is that two pipelines
 * fail, stop and reconnect **independently**. That property is easy to
 * claim and easy to get wrong (a shared `stop()` that kills both, a
 * shared error channel that takes the session down). It is therefore
 * modelled here as an explicit state machine, in pure Kotlin, so the
 * rule "one destination failing must not stop the other" is a testable
 * fact rather than a comment.
 *
 * States and the only legal transitions:
 *
 * ```
 * IDLE ──start──► STARTING ──ok──► LIVE ──stop──► STOPPED
 *                    │                │
 *                    └──fail──► FAILED◄──fail──┘
 *                                 │
 *                                 └──retry──► STARTING
 * ```
 *
 * `STOPPED` and `FAILED` are both terminal for that pipeline but never
 * for the session: the other pipeline is untouched by either.
 *
 * Deliberately NOT modelled here: threads, sockets, codecs. This file is
 * the contract the Android layer must obey, and it is exhaustively
 * tested without a device.
 */
enum class PipelineState {
    /** Not yet commanded to start. */
    IDLE,

    /** Encoder and/or transport coming up. Not yet delivering media. */
    STARTING,

    /** Encoder delivering and transport connected. */
    LIVE,

    /** Failed on its own; the session and the sibling are unaffected. */
    FAILED,

    /** Deliberately stopped by the user or by session teardown. */
    STOPPED;

    val isActive: Boolean get() = this == STARTING || this == LIVE
    val isTerminal: Boolean get() = this == FAILED || this == STOPPED
}

/** Why a pipeline left LIVE/STARTING. Carried for honest reporting. */
enum class FailureReason {
    /** The device refused to open a second encoder, or none supports the size. */
    ENCODER_UNAVAILABLE,

    /** The RTMP endpoint refused or dropped the connection. */
    TRANSPORT_FAILED,

    /** The capture source went away (projection revoked). */
    CAPTURE_LOST,

    /** A programming error or an unexpected runtime exception. */
    INTERNAL;

    /** One short user-facing line. Never contains URLs or keys. */
    fun describe(): String = when (this) {
        ENCODER_UNAVAILABLE -> "the device could not start this encoder"
        TRANSPORT_FAILED -> "the stream connection dropped"
        CAPTURE_LOST -> "screen capture ended"
        INTERNAL -> "an internal error occurred"
    }
}

/**
 * One pipeline's state, plus the facts needed to report it honestly.
 *
 * Immutable: every command returns a NEW [PipelineLifecycle]. That makes
 * "did B change when A failed?" a comparison, not a guess.
 */
data class PipelineLifecycle(
    val id: String,
    val state: PipelineState = PipelineState.IDLE,
    val failure: FailureReason? = null,
    /** How many times this pipeline has been (re)started. Telemetry only. */
    val startAttempts: Int = 0
) {
    /** Command: begin (or retry) this pipeline. Idempotent while starting/live. */
    fun start(): PipelineLifecycle = when (state) {
        PipelineState.IDLE, PipelineState.FAILED, PipelineState.STOPPED ->
            copy(state = PipelineState.STARTING, failure = null, startAttempts = startAttempts + 1)
        PipelineState.STARTING, PipelineState.LIVE -> this
    }

    /** The pipeline actually connected and is delivering media. */
    fun onLive(): PipelineLifecycle =
        if (state == PipelineState.STARTING) copy(state = PipelineState.LIVE) else this

    /**
     * The pipeline failed on its own.
     *
     * A failure while already STOPPED is ignored: a late socket callback
     * from a pipeline the user already stopped must not resurrect it as
     * FAILED, which would misreport a deliberate stop as a fault.
     */
    fun fail(reason: FailureReason): PipelineLifecycle = when (state) {
        PipelineState.STARTING, PipelineState.LIVE ->
            copy(state = PipelineState.FAILED, failure = reason)
        PipelineState.IDLE, PipelineState.FAILED, PipelineState.STOPPED -> this
    }

    /** Command: stop this pipeline. Safe from any state. */
    fun stop(): PipelineLifecycle = copy(state = PipelineState.STOPPED)
}

/**
 * A pair (or more) of pipelines that must be operated independently.
 *
 * The invariant this type exists to guarantee, and which is tested
 * exhaustively: **a command aimed at one pipeline never changes another.**
 */
data class PipelineSet(
    val pipelines: List<PipelineLifecycle>
) {
    init {
        require(pipelines.map { it.id }.distinct().size == pipelines.size) {
            "pipeline ids must be unique"
        }
    }

    fun byId(id: String): PipelineLifecycle? = pipelines.firstOrNull { it.id == id }

    private fun replace(updated: PipelineLifecycle): PipelineSet =
        PipelineSet(pipelines.map { if (it.id == updated.id) updated else it })

    fun start(id: String): PipelineSet = byId(id)?.let { replace(it.start()) } ?: this
    fun stop(id: String): PipelineSet = byId(id)?.let { replace(it.stop()) } ?: this
    fun onLive(id: String): PipelineSet = byId(id)?.let { replace(it.onLive()) } ?: this
    fun fail(id: String, reason: FailureReason): PipelineSet =
        byId(id)?.let { replace(it.fail(reason)) } ?: this

    /** Start every pipeline (session GO LIVE). */
    fun startAll(): PipelineSet = PipelineSet(pipelines.map { it.start() })

    /** Stop every pipeline (session teardown). */
    fun stopAll(): PipelineSet = PipelineSet(pipelines.map { it.stop() })

    /** True while at least one pipeline is still delivering. */
    val anyLive: Boolean get() = pipelines.any { it.state == PipelineState.LIVE }

    /** Every output connected. False for an empty set, so it never reads as success. */
    val allLive: Boolean get() = pipelines.isNotEmpty() && pipelines.all { it.state == PipelineState.LIVE }

    /** True when every pipeline has ended (failed or stopped). */
    val allEnded: Boolean get() = pipelines.all { it.state.isTerminal }

    /**
     * The session should keep running while ANY pipeline is active.
     *
     * This is the rule that makes "one destination disconnecting must not
     * kill the other" real: the session tears down only when nothing is
     * left to deliver.
     */
    val sessionShouldContinue: Boolean get() = pipelines.any { it.state.isActive }

    /** Honest per-output line for the dashboard. */
    fun describe(): String = pipelines.joinToString(" • ") { pipeline ->
        val suffix = when (pipeline.state) {
            PipelineState.IDLE -> "idle"
            PipelineState.STARTING -> "starting"
            PipelineState.LIVE -> "live"
            PipelineState.STOPPED -> "stopped"
            PipelineState.FAILED -> "failed (" + (pipeline.failure?.describe() ?: "unknown") + ")"
        }
        "${pipeline.id}: $suffix"
    }
}
