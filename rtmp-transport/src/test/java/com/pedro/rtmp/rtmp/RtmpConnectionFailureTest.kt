package com.pedro.rtmp.rtmp

import com.pedro.rtmp.utils.socket.TlsCertificateValidationException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RtmpConnectionFailureTest {
    @Test fun classifiesTransportFailureWithoutExposingExceptionText() {
        val secretUrl = "rtmps://user:password@stream.example.com/app/PRIVATE_KEY"
        val error = IllegalStateException(secretUrl, SocketTimeoutException(secretUrl))
        assertEquals(RtmpConnectionFailure.Kind.TIMEOUT, RtmpConnectionFailure.classify(error))
        assertTrue(RtmpConnectionFailure.isTimeout(error))
        val message = RtmpConnectionFailure.safeMessage(error, DeliveryStats.Stage.SOCKET_CONNECTING)
        assertEquals("TRANSPORT_TIMEOUT at SOCKET_CONNECTING", message)
        assertFalse(message.contains(secretUrl))
        assertFalse(message.contains("PRIVATE_KEY"))
    }

    @Test fun permanentCallbackReasonsAreTerminalButAmbiguousDropsRemainRetryable() {
        listOf(
            "RTMP endpoint rejected (ENDPOINT_INVALID)",
            "TLS_CERTIFICATE_HOSTNAME_VALIDATION_FAILED at SOCKET_CONNECTING",
            "RTMP reconnect rejected (TLS_DOWNGRADE_BLOCKED)",
            "RTMP server rejected a command",
            "RTMP server rejected (NetConnection.Connect.Rejected)",
            "RTMP server rejected (NetStream.Publish.BadName)",
            "RTMP server rejected (NetStream.Publish.Denied)",
            "RTMP server rejected (NetStream.Publish.Rejected)"
        ).forEach { assertTrue(it, RtmpConnectionFailure.isTerminalReason(it)) }

        listOf(
            "TRANSPORT_TIMEOUT at SOCKET_CONNECTING",
            "RTMP server rejected (NetConnection.Connect.Closed)",
            "RTMP server rejected (NetConnection.Connect.Failed)",
            "RTMP server rejected (NetStream.Publish.Failed)"
        ).forEach { assertFalse(it, RtmpConnectionFailure.isTerminalReason(it)) }
    }

    @Test fun distinguishesTlsValidationDnsAndGenericTransportFailures() {
        assertEquals(
            RtmpConnectionFailure.Kind.TLS_VALIDATION,
            RtmpConnectionFailure.classify(TlsCertificateValidationException())
        )
        assertEquals(
            RtmpConnectionFailure.Kind.DNS,
            RtmpConnectionFailure.classify(UnknownHostException("private-host.example"))
        )
        assertEquals(
            RtmpConnectionFailure.Kind.TRANSPORT,
            RtmpConnectionFailure.classify(java.io.IOException("private endpoint details"))
        )
        assertEquals(
            "TLS_CERTIFICATE_HOSTNAME_VALIDATION_FAILED at TLS_VERIFIED",
            RtmpConnectionFailure.safeMessage(
                TlsCertificateValidationException(), DeliveryStats.Stage.TLS_VERIFIED
            )
        )
    }
}
