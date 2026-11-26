package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * RTMP failure taxonomy (master prompt batch 2). TEST TYPE: UNIT — pure
 * Kotlin, no Android dependencies, run on the JVM.
 *
 * Pins:
 *  - every meaningful failure classifies to the right kind;
 *  - retryability matches the historical policy rule exactly (the
 *    StreamConnectionPolicy delegates to this object, and the recovery
 *    driver + dual-output policy depend on the same decisions);
 *  - user messages are actionable per cause;
 *  - credential-bearing raw reasons are sanitized before they reach any
 *    user-visible line (keys and RTMP URLs never leak).
 */
class RtmpFailureTaxonomyTest {

    // ---- Classification ----

    @Test
    fun classifiesMalformedEndpoints() {
        assertEquals(
            RtmpFailureTaxonomy.Kind.MALFORMED_URL,
            RtmpFailureTaxonomy.classify("endpoint malformed: no host")
        )
    }

    @Test
    fun classifiesCredentialRejections() {
        assertEquals(
            RtmpFailureTaxonomy.Kind.AUTH_REJECTED,
            RtmpFailureTaxonomy.classify("auth error")
        )
        assertEquals(
            RtmpFailureTaxonomy.Kind.AUTH_REJECTED,
            RtmpFailureTaxonomy.classify("badname")
        )
        assertEquals(
            RtmpFailureTaxonomy.Kind.AUTH_REJECTED,
            RtmpFailureTaxonomy.classify("stream key rejected by server")
        )
    }

    @Test
    fun classifiesDnsTimeoutRefusedAndTls() {
        assertEquals(
            RtmpFailureTaxonomy.Kind.DNS_FAILURE,
            RtmpFailureTaxonomy.classify("java.net.UnknownHostException: stream.example.com")
        )
        assertEquals(
            RtmpFailureTaxonomy.Kind.CONNECTION_TIMEOUT,
            RtmpFailureTaxonomy.classify("connect timed out")
        )
        assertEquals(
            RtmpFailureTaxonomy.Kind.CONNECTION_REFUSED,
            RtmpFailureTaxonomy.classify("java.net.ConnectException: Connection refused")
        )
        assertEquals(
            RtmpFailureTaxonomy.Kind.TLS_HANDSHAKE_FAILURE,
            RtmpFailureTaxonomy.classify("javax.net.ssl.SSLHandshakeException: certificate")
        )
    }

    @Test
    fun distinguishesPublishRejectionFromTcpRefusal() {
        assertEquals(
            RtmpFailureTaxonomy.Kind.PUBLISH_REJECTED,
            RtmpFailureTaxonomy.classify("NetStream.Publish.BadName rejected")
        )
        // A bare TCP refusal stays a connection refusal even though the
        // sentence contains "refused" but not "publish".
        assertEquals(
            RtmpFailureTaxonomy.Kind.CONNECTION_REFUSED,
            RtmpFailureTaxonomy.classify("Connection refused")
        )
    }

    @Test
    fun classifiesDeliveryAndNetworkBreaks() {
        assertEquals(
            RtmpFailureTaxonomy.Kind.CONNECTION_LOST,
            RtmpFailureTaxonomy.classify("Socket closed")
        )
        assertEquals(
            RtmpFailureTaxonomy.Kind.CONNECTION_LOST,
            RtmpFailureTaxonomy.classify("Broken pipe")
        )
        assertEquals(
            RtmpFailureTaxonomy.Kind.NETWORK_INTERRUPTED,
            RtmpFailureTaxonomy.classify("Network is unreachable")
        )
        assertEquals(
            RtmpFailureTaxonomy.Kind.ENCODER_FAILED,
            RtmpFailureTaxonomy.classify("encoder init failed")
        )
        assertEquals(
            RtmpFailureTaxonomy.Kind.UNKNOWN,
            RtmpFailureTaxonomy.classify("Error connect")
        )
    }

    // ---- Retryability parity with the historical rule ----

    @Test
    fun retryabilityMatchesTheHistoricalPolicyRule() {
        // Terminal exactly as before: malformed endpoints and credentials.
        assertFalse(RtmpFailureTaxonomy.isRetryableReason("endpoint malformed: no host"))
        assertFalse(RtmpFailureTaxonomy.isRetryableReason("auth error"))
        assertFalse(RtmpFailureTaxonomy.isRetryableReason("badname"))
        assertFalse(RtmpFailureTaxonomy.isRetryableReason("publish rejected"))
        // Everything else retried, exactly as before.
        assertTrue(RtmpFailureTaxonomy.isRetryableReason("connect timed out"))
        assertTrue(RtmpFailureTaxonomy.isRetryableReason("Connection refused"))
        assertTrue(RtmpFailureTaxonomy.isRetryableReason("Error connect"))
        assertTrue(RtmpFailureTaxonomy.isRetryableReason("Socket closed"))
    }

    @Test
    fun policyDelegatesToTheTaxonomy() {
        // The shared rule (dual-output + single-output) must be the SAME
        // object's decision, so both paths recover identically.
        for (reason in listOf(
            "endpoint malformed: no host", "auth error", "badname",
            "connect timed out", "Connection refused", "Error connect"
        )) {
            assertEquals(
                "parity for: $reason",
                RtmpFailureTaxonomy.isRetryableReason(reason),
                StreamConnectionPolicy.isRetryableReason(reason)
            )
        }
    }

    // ---- User messages ----

    @Test
    fun messagesAreActionablePerCause() {
        val dns = RtmpFailureTaxonomy.terminalMessage("java.net.UnknownHostException: host")
        assertTrue(dns.contains("could not be found"))
        assertTrue(dns.contains("GO LIVE"))
        val auth = RtmpFailureTaxonomy.terminalMessage("auth error")
        assertTrue(auth.contains("stream key"))
        val tls = RtmpFailureTaxonomy.terminalMessage("SSLHandshakeException")
        assertTrue(tls.contains("RTMPS"))
        val malformed = RtmpFailureTaxonomy.terminalMessage("endpoint malformed: no host")
        assertTrue(malformed.contains("rtmp://"))
    }

    @Test
    fun theRawCauseSurvivesButNeverLeaksSecrets() {
        // The underlying reason stays visible (sanitized) so nothing is
        // hidden from the user or the diagnostic trail.
        val message = RtmpFailureTaxonomy.terminalMessage(
            "connect failed: rtmp://user:deadbeefkey@example.com/live"
        )
        assertTrue("sanitized cause is kept", message.contains("cause:"))
        assertNotEquals(-1, message.indexOf("<url-redacted>"))
        assertFalse("the key must never leak", message.contains("deadbeefkey"))
        assertFalse("the host must never leak", message.contains("example.com"))
    }

    @Test
    fun retryExhaustedAndServiceTerminatedHaveTheirOwnLines() {
        assertEquals(
            "Could not restore the connection after repeated attempts. " +
                "Check your network, then tap GO LIVE for a fresh session.",
            RtmpFailureTaxonomy.userMessage(RtmpFailureTaxonomy.Kind.RETRY_EXHAUSTED, "")
        )
        assertTrue(
            RtmpFailureTaxonomy.userMessage(RtmpFailureTaxonomy.Kind.SERVICE_TERMINATED, "")
                .contains("unexpectedly")
        )
        assertEquals(
            "Broadcast stopped",
            RtmpFailureTaxonomy.userMessage(RtmpFailureTaxonomy.Kind.USER_STOP, "")
        )
    }
}
