package com.jubersaleem.mobilegamingstreamer.chat

/**
 * L1 OAuth auth-state model, shared by YouTube and Twitch. Only
 * Twitch speaks RFC 8628-style device authorization (code issue →
 * user approves in a browser → client polls for tokens); YouTube
 * authorizes through Google Play services (account picker + consent,
 * then silent renewal) and only ever uses the Idle / Authorized /
 * Denied / Expired / Failed states — never CodeIssued. Pure:
 * transitions in, states out — transports and timers live in the
 * providers. Secrets (device codes, tokens) pass through opaquely;
 * only their presence/expiry shapes transitions.
 */
object ChatDeviceAuth {
    /** Issued code the user must approve (expires at [expiresAtMs]). */
    data class IssuedCode(
        val deviceCode: String,
        val userCode: String,
        val verificationUri: String,
        val expiresAtMs: Long,
        val pollIntervalMs: Long
    )

    /** Granted tokens (refresh may be absent for short-lived grants). */
    data class Tokens(
        val accessToken: String,
        val refreshToken: String?,
        /** Wall clock when the access token expires (0 = unknown). */
        val accessExpiresAtMs: Long
    )

    sealed interface State {
        data object Idle : State
        data class CodeIssued(val code: IssuedCode) : State
        data class Authorized(val tokens: Tokens) : State
        data class Denied(val reason: String) : State
        data class Expired(val reason: String) : State
        data class Failed(val reason: String) : State
    }

    sealed interface Event {
        data class CodeReceived(val code: IssuedCode) : Event
        data object PollGranted : Event
        data class PollDenied(val reason: String) : Event
        data object PollPending : Event
        /** slow_down: the server asks for gentler polling. */
        data class PollSlowDown(val extraDelayMs: Long) : Event
        data object CodeLapsed : Event
        data class TransportFailed(val reason: String) : Event
        /** Provider-side give-up (failure budget spent). */
        data class GiveUp(val reason: String) : Event
        data object Reset : Event
    }

    /**
     * One transition. [tokens] carries the grant on [Event.PollGranted]
     * (ignored otherwise). Terminal states (Denied/Expired/Failed)
     * only leave via [Event.Reset] — a dead flow never revives by
     * accident. Never throws.
     */
    fun next(state: State, event: Event, tokens: Tokens? = null): State {
        try {
            if (event is Event.Reset || event is Event.CodeReceived && state is State.Idle) {
                return if (event is Event.Reset) State.Idle
                else State.CodeIssued((event as Event.CodeReceived).code)
            }
            return when (state) {
                is State.Idle -> state
                is State.CodeIssued -> when (event) {
                    is Event.PollGranted ->
                        if (tokens == null || tokens.accessToken.isBlank()) state
                        else State.Authorized(tokens)
                    is Event.PollDenied -> State.Denied(event.reason)
                    is Event.PollPending -> state
                    is Event.PollSlowDown -> state.copy(
                        code = state.code.copy(
                            pollIntervalMs = state.code.pollIntervalMs + event.extraDelayMs
                                .coerceAtLeast(0L)
                        )
                    )
                    is Event.CodeLapsed -> State.Expired("The code expired before approval.")
                    // Transport blips stay in the flow (the provider
                    // counts them and gives up via GiveUp).
                    is Event.TransportFailed -> state
                    is Event.GiveUp -> State.Failed(event.reason)
                    else -> state
                }
                // Terminal + Authorized: sticky (refresh is a new flow).
                is State.Authorized, is State.Denied, is State.Expired, is State.Failed -> state
            }
        } catch (_: Exception) {
            return state
        }
    }

    /** True when [tokens] need a refresh at [wallMs] (60s early skew). */
    fun needsRefresh(tokens: Tokens, wallMs: Long): Boolean {
        if (tokens.accessExpiresAtMs <= 0L) return false
        return wallMs >= tokens.accessExpiresAtMs - 60_000L
    }
}
