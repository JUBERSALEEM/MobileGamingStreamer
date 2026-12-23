package com.pedro.rtmp.rtmp

import com.pedro.rtmp.utils.socket.TlsCertificateValidationException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertPathBuilderException
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLPeerUnverifiedException

/** Fixed-schema error classification; exception messages and URLs are never forwarded. */
object RtmpConnectionFailure {
    private val permanentServerStatuses = setOf(
        "netconnection.connect.rejected",
        "netstream.publish.badname",
        "netstream.publish.denied",
        "netstream.publish.rejected"
    )
    private val permanentReasonMarkers = listOf(
        "endpoint malformed",
        "endpoint_invalid",
        "tls_certificate_hostname_validation_failed",
        "tls_validation_failed",
        "tls_downgrade_blocked",
        "auth",
        "rtmp server rejected a command"
    )

    /** True for fixed, non-recoverable callback reasons; ambiguous status drops remain retryable. */
    fun isTerminalReason(reason: String): Boolean {
        val normalized = reason.lowercase()
        return permanentReasonMarkers.any { it in normalized } ||
            permanentServerStatuses.any { it in normalized }
    }

    enum class Kind {
        TLS_VALIDATION,
        TLS_NEGOTIATION,
        DNS,
        TIMEOUT,
        TRANSPORT,
        INTERNAL
    }

    fun classify(error: Throwable): Kind {
        val causes = causeChain(error)
        if (causes.any { it is TlsCertificateValidationException ||
                it is CertificateException || it is CertPathBuilderException ||
                it is CertPathValidatorException || it is SSLPeerUnverifiedException ||
                (it is javax.net.ssl.SSLHandshakeException && isHostnameOrCertificateMessage(it.message)) }) {
            return Kind.TLS_VALIDATION
        }
        if (causes.any { it is SocketTimeoutException }) return Kind.TIMEOUT
        if (causes.any { it is UnknownHostException }) return Kind.DNS
        if (causes.any { it is SSLException }) return Kind.TLS_NEGOTIATION
        if (causes.any { it is java.io.IOException }) return Kind.TRANSPORT
        return Kind.INTERNAL
    }

    fun isTimeout(error: Throwable): Boolean = classify(error) == Kind.TIMEOUT

    /** Safe for application callback, log and status surfaces. */
    fun safeMessage(error: Throwable, stage: DeliveryStats.Stage): String {
        val code = when (classify(error)) {
            Kind.TLS_VALIDATION -> "TLS_CERTIFICATE_HOSTNAME_VALIDATION_FAILED"
            Kind.TLS_NEGOTIATION -> "TLS_NEGOTIATION_FAILED"
            Kind.DNS -> "DNS_LOOKUP_FAILED"
            Kind.TIMEOUT -> "TRANSPORT_TIMEOUT"
            Kind.TRANSPORT -> "TRANSPORT_FAILED"
            Kind.INTERNAL -> "RTMP_INTERNAL_FAILURE"
        }
        return "$code at ${stage.name}"
    }

    private fun isHostnameOrCertificateMessage(message: String?): Boolean {
        val safeInspection = message.orEmpty().lowercase()
        return listOf("certificate", "hostname", "subject alternative", "no name matching", "not valid for")
            .any { it in safeInspection }
    }

    private fun causeChain(error: Throwable): List<Throwable> {
        val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Throwable, Boolean>())
        val out = ArrayList<Throwable>(4)
        var current: Throwable? = error
        repeat(16) {
            val value = current ?: return out
            if (!seen.add(value)) return out
            out.add(value)
            current = value.cause
        }
        return out
    }
}
