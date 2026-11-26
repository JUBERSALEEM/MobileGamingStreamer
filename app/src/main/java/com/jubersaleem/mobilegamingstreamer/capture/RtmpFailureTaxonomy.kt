package com.jubersaleem.mobilegamingstreamer.capture

/**
 * RTMP failure taxonomy (master prompt batch 2).
 *
 * RootEncoder reports connection failures as free-form strings (often raw
 * exception text). Until now the user saw that text interpolated verbatim
 * into "Connection failed: <raw>" — jargon, with no distinction between a
 * dead DNS name, a refused port, a TLS failure or a rejected key.
 *
 * This object classifies the raw reason into a kind and renders ONE
 * actionable, jargon-free line per kind. Rules:
 *
 *  - Retryability is DECIDED HERE and matches the historical keyword rule
 *    exactly ("endpoint malformed"/auth/badname/rejected are terminal;
 *    everything else retried). [StreamConnectionPolicy] delegates to this
 *    object, so dual-output and single-output recovery keep identical
 *    semantics.
 *  - The raw cause is never hidden: it is redacted through
 *    [sanitizeDiagnosticText] (RTMP URLs and key/token assignments
 *    collapse to placeholders) and appended as a technical detail, so the
 *    underlying exception survives in both the UI line and diagnostics.
 *  - Stream keys, full credential-bearing URLs and tokens never appear:
 *    the input is sanitized before it reaches any message.
 *
 * Pure Kotlin with no Android dependencies; covered by JVM unit tests.
 */
object RtmpFailureTaxonomy {

    /** Every meaningful RTMP failure the service can surface. */
    enum class Kind {
        /** The server URL is malformed (bad scheme/shape). */
        MALFORMED_URL,
        /** The server rejected the credentials (auth error / badname). */
        AUTH_REJECTED,
        /** The server hostname could not be resolved. */
        DNS_FAILURE,
        /** The server did not answer within the connect window. */
        CONNECTION_TIMEOUT,
        /** The server actively refused the connection (port/socket). */
        CONNECTION_REFUSED,
        /** The secure (RTMPS) handshake failed. */
        TLS_HANDSHAKE_FAILURE,
        /** Connected, but the server refused the publish/start command. */
        PUBLISH_REJECTED,
        /** An established connection dropped. */
        CONNECTION_LOST,
        /** The network path broke (unreachable / downstream outage). */
        NETWORK_INTERRUPTED,
        /** The local video encoder failed before or during delivery. */
        ENCODER_FAILED,
        /** The reconnect episode exhausted its attempts. */
        RETRY_EXHAUSTED,
        /** The user requested the stop. */
        USER_STOP,
        /** The service ended without a normal stop path. */
        SERVICE_TERMINATED,
        /** No pattern matched. */
        UNKNOWN
    }

    /**
     * Classify a raw failure string. Pure keyword matching over the
     * lowercased reason; the FIRST matching rule wins, ordered so the most
     * specific causes (auth, malformed) beat the generic network ones.
     */
    fun classify(rawReason: String): Kind {
        val lower = rawReason.lowercase()
        return when {
            "endpoint malformed" in lower -> Kind.MALFORMED_URL
            "auth" in lower -> Kind.AUTH_REJECTED
            "invalid stream key" in lower || "wrong stream key" in lower ||
                "stream key" in lower && ("reject" in lower || "denied" in lower) ->
                Kind.AUTH_REJECTED
            // Publish rejection before a bare "refused"/"badname": a server
            // that refuses the publish command is a publish rejection, not
            // a closed TCP port.
            "publish" in lower || "netconnection.connect.invalidapp" in lower ||
                "reject" in lower -> Kind.PUBLISH_REJECTED
            "badname" in lower -> Kind.AUTH_REJECTED
            "unknownhost" in lower || "unable to resolve" in lower ||
                "could not resolve" in lower || "unresolved address" in lower ->
                Kind.DNS_FAILURE
            "ssl" in lower || "tls" in lower || "handshake" in lower ||
                "certificate" in lower -> Kind.TLS_HANDSHAKE_FAILURE
            "timed out" in lower || "timeout" in lower -> Kind.CONNECTION_TIMEOUT
            "refused" in lower -> Kind.CONNECTION_REFUSED
            "encoder" in lower -> Kind.ENCODER_FAILED
            "broken pipe" in lower || "connection reset" in lower ||
                "econnreset" in lower || "aborted" in lower -> Kind.CONNECTION_LOST
            "unreachable" in lower || "network" in lower || "no route" in lower ->
                Kind.NETWORK_INTERRUPTED
            "disconnect" in lower || "socket closed" in lower -> Kind.CONNECTION_LOST
            else -> Kind.UNKNOWN
        }
    }

    /**
     * Retryability, with the exact semantics of the historical rule:
     * a malformed endpoint and credential rejections are terminal;
     * everything else may be retried. Kept as a raw-string predicate so
     * [StreamConnectionPolicy.isRetryableReason] can delegate verbatim.
     */
    fun isRetryableReason(rawReason: String): Boolean {
        val lower = rawReason.lowercase()
        if ("endpoint malformed" in lower) return false
        if ("auth" in lower) return false
        if ("badname" in lower || "rejected" in lower) return false
        return true
    }

    /**
     * One actionable line per kind. Every message names the fix the user
     * can actually perform. The sanitized raw cause is appended so nothing
     * is hidden (and so the diagnostic trail matches what was shown).
     */
    fun userMessage(kind: Kind, sanitizedCause: String): String {
        val cause = sanitizedCause.trim()
        val body = when (kind) {
            Kind.MALFORMED_URL ->
                "The streaming server URL is invalid. Open Settings → Streaming destinations and use rtmp://host/app or rtmps://host/app."
            Kind.AUTH_REJECTED ->
                "The server rejected the stream key. Re-copy the key in Settings → Streaming destinations and try again."
            Kind.DNS_FAILURE ->
                "The streaming server's address could not be found. Check the server URL for typos and your internet connection."
            Kind.CONNECTION_TIMEOUT ->
                "The streaming server did not answer in time. Check your upload speed and whether the server is online."
            Kind.CONNECTION_REFUSED ->
                "The server refused the connection. Verify the address and port, and that the server is running."
            Kind.TLS_HANDSHAKE_FAILURE ->
                "The secure (RTMPS) handshake failed. Confirm the server supports RTMPS with a valid certificate, or use rtmp://."
            Kind.PUBLISH_REJECTED ->
                "The server accepted the connection but refused the stream. The key may be wrong, or the slot is already in use."
            Kind.CONNECTION_LOST ->
                "The connection to the server dropped. Check the server and your network, then tap GO LIVE for a fresh session."
            Kind.NETWORK_INTERRUPTED ->
                "Your network dropped while streaming. Move to a stronger connection, then tap GO LIVE."
            Kind.ENCODER_FAILED ->
                "The video encoder failed to start. Try a lower resolution in Output Engineering, then tap GO LIVE."
            Kind.RETRY_EXHAUSTED ->
                "Could not restore the connection after repeated attempts. Check your network, then tap GO LIVE for a fresh session."
            Kind.USER_STOP ->
                "Broadcast stopped"
            Kind.SERVICE_TERMINATED ->
                "The broadcast service ended unexpectedly. Tap GO LIVE to start a fresh session."
            Kind.UNKNOWN ->
                "The connection to the streaming server failed. Check the server and your network, then tap GO LIVE."
        }
        return if (cause.isBlank() || cause == body) body
        else "$body (cause: $cause)"
    }

    /**
     * Terminal message for a connection failure that recovery policy will
     * not retry: classified, actionable, with the sanitized raw cause kept
     * visible. Preserves the historical "tap GO LIVE for a fresh
     * screen-capture session" contract (a restart always needs a fresh
     * projection grant) without leaking raw library jargon as the headline.
     */
    fun terminalMessage(rawReason: String): String {
        val kind = classify(rawReason)
        val sanitized = sanitizeDiagnosticText(rawReason)
        val base = userMessage(kind, sanitized)
        // Non-retryable kinds already end with their fix; append the fresh
        // GO LIVE instruction only when it is not already present.
        if ("GO LIVE" in base) return base
        return "$base Tap GO LIVE to grant a fresh screen-capture session and retry."
    }
}
