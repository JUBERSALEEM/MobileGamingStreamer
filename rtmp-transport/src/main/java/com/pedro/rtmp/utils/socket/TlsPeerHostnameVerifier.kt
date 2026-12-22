package com.pedro.rtmp.utils.socket

import java.net.IDN
import java.net.InetAddress
import java.security.cert.X509Certificate
import java.util.Locale
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLSession

/**
 * Strict RFC-style peer identity check shared by direct RTMPS and the HTTPS
 * RTMPT tunnel. Trust-manager chain validation is performed by the TLS stack;
 * this class independently requires a matching subjectAltName on every API.
 * Common-name fallback is intentionally unsupported.
 */
internal object TlsPeerHostnameVerifier : HostnameVerifier {
    override fun verify(hostname: String, session: SSLSession): Boolean {
        val certificate = try {
            session.peerCertificates.firstOrNull() as? X509Certificate
        } catch (_: Exception) {
            null
        }
        return matches(hostname, certificate)
    }

    fun matches(hostname: String, certificate: X509Certificate?): Boolean {
        certificate ?: return false
        val host = hostname.removeSurrounding("[", "]").trimEnd('.')
        if (host.isEmpty() || '*' in host) return false
        val altNames = try {
            certificate.subjectAlternativeNames.orEmpty()
        } catch (_: Exception) {
            return false
        }
        if (isIpLiteral(host)) {
            val expected = parseIpAddress(host) ?: return false
            return altNames.any { entry ->
                if (entry.size < 2 || (entry[0] as? Number)?.toInt() != 7) return@any false
                val candidate = when (val value = entry[1]) {
                    is ByteArray -> value
                    is String -> parseIpAddress(value)
                    else -> null
                }
                candidate?.contentEquals(expected) == true
            }
        }

        val normalizedHost = normalizeDnsName(host) ?: return false
        return altNames.any { entry ->
            entry.size >= 2 && (entry[0] as? Number)?.toInt() == 2 &&
                (entry[1] as? String)?.let { matchesDnsName(normalizedHost, it) } == true
        }
    }

    private fun isIpLiteral(host: String): Boolean =
        ':' in host || ('.' in host && host.all { it.isDigit() || it == '.' })

    private fun parseIpAddress(host: String): ByteArray? {
        val value = host.removeSurrounding("[", "]").substringBefore('%')
        if (':' in value) {
            return try {
                InetAddress.getByName(value).address.takeIf { it.size == 16 }
            } catch (_: Exception) {
                null
            }
        }
        return parseIpv4(value)
    }

    private fun parseIpv4(value: String): ByteArray? {
        val parts = value.split('.')
        if (parts.size != 4) return null
        val bytes = ByteArray(4)
        for (index in parts.indices) {
            val part = parts[index]
            if (part.isEmpty() || part.length > 1 && part.startsWith('0')) return null
            val octet = part.toIntOrNull()?.takeIf { it in 0..255 } ?: return null
            bytes[index] = octet.toByte()
        }
        return bytes
    }

    private fun normalizeDnsName(value: String): String? {
        val host = value.removeSurrounding("[", "]").trimEnd('.')
        if (host.isEmpty() || '*' in host) return null
        return try {
            IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES).lowercase(Locale.ROOT)
                .takeIf { name ->
                    name.isNotEmpty() && name.length <= 253 &&
                        name.split('.').all { it.isNotEmpty() && it.length <= 63 }
                }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun matchesDnsName(host: String, rawPattern: String): Boolean {
        val pattern = rawPattern.trimEnd('.')
        if (!pattern.startsWith("*.")) {
            if ('*' in pattern) return false
            return normalizeDnsName(pattern) == host
        }
        if (pattern.drop(2).contains('*')) return false
        val suffix = normalizeDnsName(pattern.drop(2)) ?: return false
        // Refuse public-suffix-like wildcards such as *.com and *.co.
        val suffixLabels = suffix.split('.')
        if (suffixLabels.size < 2) return false
        val hostLabels = host.split('.')
        return hostLabels.size == suffixLabels.size + 1 &&
            hostLabels.first().isNotEmpty() && hostLabels.drop(1) == suffixLabels
    }
}
