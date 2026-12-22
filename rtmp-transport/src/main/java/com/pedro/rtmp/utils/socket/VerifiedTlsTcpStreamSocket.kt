package com.pedro.rtmp.utils.socket

import android.os.Build
import com.pedro.common.socket.base.TcpStreamSocket
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.IDN
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.GeneralSecurityException
import java.security.cert.CertPathBuilderException
import java.security.cert.CertPathValidatorException
import java.security.cert.X509Certificate
import java.security.SecureRandom
import java.util.Locale
import javax.security.auth.x500.X500Principal
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import java.security.cert.CertificateException

/**
 * Java-socket RTMPS transport with mandatory platform certificate-chain and
 * hostname checks. A null [certificates] uses the platform default trust
 * managers. The supplied endpoint name is used both for TLS peer identity and
 * HTTPS endpoint identification; no plaintext socket is exposed on failure.
 *
 * One instance represents one connection attempt. Closing it while connect or
 * handshake is in progress closes the underlying socket and fences later work.
 */
class VerifiedTlsTcpStreamSocket(
    private val host: String,
    private val port: Int,
    private val timeoutMs: Long,
    private val certificates: TrustManager? = null
) : TcpStreamSocket() {
    private val socketLock = Any()
    @Volatile private var socket: Socket? = null
    @Volatile private var established = false
    private var closed = false

    override suspend fun connect() {
        synchronized(socketLock) {
            if (closed) throw IOException("TLS socket is already closed")
            if (socket != null) throw IOException("TLS socket is already connected")
        }
        val timeout = timeoutMs.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        val raw = Socket()
        if (!install(raw)) {
            try { raw.close() } catch (_: IOException) { }
            throw IOException("TLS socket closed before connect")
        }
        try {
            raw.connect(InetSocketAddress(host, port), timeout)
            raw.soTimeout = timeout
            val context = SSLContext.getInstance("TLS")
            context.init(null, certificates?.let { arrayOf(it) }, SecureRandom())
            val tls = context.socketFactory.createSocket(raw, host, port, true) as SSLSocket
            tls.soTimeout = timeout
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                tls.sslParameters = tls.sslParameters.apply {
                    endpointIdentificationAlgorithm = "HTTPS"
                }
            }
            if (!replace(raw, tls)) {
                try { tls.close() } catch (_: IOException) { }
                throw IOException("TLS socket closed before handshake")
            }
            try {
                tls.startHandshake()
            } catch (error: IOException) {
                if (isCertificateValidationFailure(error)) throw TlsCertificateValidationException(error)
                throw error
            }
            // API 21-23 do not consistently enforce endpoint identification at
            // handshake time. Always verify the peer certificate ourselves
            // before exposing the socket or writing RTMP bytes.
            if (!verifyPeerHostname(host, tls.session.peerCertificates.firstOrNull() as? X509Certificate)) {
                throw TlsCertificateValidationException()
            }
            if (!markEstablished(tls)) throw IOException("TLS socket closed during handshake")
        } catch (error: GeneralSecurityException) {
            closeAfterFailure()
            throw IOException("TLS setup failed", error)
        } catch (error: IOException) {
            closeAfterFailure()
            throw error
        } catch (error: RuntimeException) {
            closeAfterFailure()
            throw IOException("TLS setup failed", error)
        }
    }

    override suspend fun close() {
        val current = synchronized(socketLock) {
            closed = true
            established = false
            socket.also { socket = null }
        }
        try { current?.close() } catch (_: IOException) { }
    }

    override fun isConnected(): Boolean = established && socket?.let { it.isConnected && !it.isClosed } == true

    override fun isReachable(): Boolean = isConnected()

    override suspend fun write(bytes: ByteArray) {
        activeSocket().getOutputStream().write(bytes)
    }

    override suspend fun write(bytes: ByteArray, offset: Int, size: Int) {
        activeSocket().getOutputStream().write(bytes, offset, size)
    }

    override suspend fun write(b: Int) {
        activeSocket().getOutputStream().write(b)
    }

    override suspend fun write(string: String) {
        write(string.toByteArray(Charsets.UTF_8))
    }

    override suspend fun flush() {
        activeSocket().getOutputStream().flush()
    }

    override suspend fun read(bytes: ByteArray) {
        val result = read(bytes.size)
        result.copyInto(bytes)
    }

    override suspend fun read(size: Int): ByteArray {
        require(size >= 0) { "read size must not be negative" }
        val input = activeSocket().getInputStream()
        val result = ByteArray(size)
        var offset = 0
        while (offset < size) {
            val count = input.read(result, offset, size - offset)
            if (count < 0) throw EOFException("TLS peer closed the connection")
            if (count == 0) continue
            offset += count
        }
        return result
    }

    override suspend fun readLine(): String? {
        val input = activeSocket().getInputStream()
        val out = ByteArrayOutputStream()
        while (true) {
            val value = input.read()
            if (value < 0) return if (out.size() == 0) null else out.toString(Charsets.UTF_8.name())
            if (value == '\n'.code) break
            if (value != '\r'.code) out.write(value)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun verifyPeerHostname(host: String, certificate: X509Certificate?): Boolean {
        certificate ?: return false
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
        if (altNames.isNotEmpty()) {
            return altNames.any { entry ->
                entry.size >= 2 && (entry[0] as? Number)?.toInt() == 2 &&
                    (entry[1] as? String)?.let { matchesDnsName(normalizedHost, it) } == true
            }
        }
        // Preserve the legacy HTTPS behavior for certificates without SANs.
        val commonName = commonName(certificate) ?: return false
        return matchesDnsName(normalizedHost, commonName)
    }

    private fun isIpLiteral(host: String): Boolean = ':' in host ||
        ('.' in host && host.all { it.isDigit() || it == '.' })

    private fun parseIpAddress(host: String): ByteArray? {
        val value = host.substringBefore('%')
        if (':' in value) {
            return try { InetAddress.getByName(value).address.takeIf { it.size == 16 } }
            catch (_: Exception) { null }
        }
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
        val host = value.trimEnd('.')
        if (host.isEmpty() || '*' in host) return null
        return try {
            IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES).lowercase(Locale.ROOT)
                .takeIf { it.isNotEmpty() && it.length <= 253 }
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
        if ('.' !in suffix) return false
        val hostLabels = host.split('.')
        val suffixLabels = suffix.split('.')
        return hostLabels.size == suffixLabels.size + 1 &&
            hostLabels.first().isNotEmpty() && hostLabels.drop(1) == suffixLabels
    }

    private fun commonName(certificate: X509Certificate): String? {
        val distinguishedName = certificate.subjectX500Principal.getName(X500Principal.RFC2253)
        for (rdn in splitUnescaped(distinguishedName, ',')) {
            for (attribute in splitUnescaped(rdn, '+')) {
                val equals = firstUnescaped(attribute, '=')
                if (equals < 0 || !attribute.substring(0, equals).equals("CN", ignoreCase = true)) continue
                return unescapeDistinguishedName(attribute.substring(equals + 1).trim())
            }
        }
        return null
    }

    private fun splitUnescaped(value: String, separator: Char): List<String> {
        val parts = ArrayList<String>()
        val current = StringBuilder()
        var escaped = false
        for (character in value) {
            if (character == separator && !escaped) {
                parts.add(current.toString())
                current.setLength(0)
                continue
            }
            current.append(character)
            if (escaped) escaped = false else if (character == '\\') escaped = true
        }
        parts.add(current.toString())
        return parts
    }

    private fun firstUnescaped(value: String, searched: Char): Int {
        var escaped = false
        value.forEachIndexed { index, character ->
            if (character == searched && !escaped) return index
            if (escaped) escaped = false else if (character == '\\') escaped = true
        }
        return -1
    }

    private fun unescapeDistinguishedName(value: String): String? {
        val bytes = ByteArrayOutputStream()
        var index = 0
        while (index < value.length) {
            val character = value[index]
            if (character != '\\') {
                bytes.write(character.toString().toByteArray(Charsets.UTF_8))
                index++
                continue
            }
            if (index + 2 < value.length) {
                val high = value[index + 1].digitToIntOrNull(16)
                val low = value[index + 2].digitToIntOrNull(16)
                if (high != null && low != null) {
                    bytes.write((high shl 4) or low)
                    index += 3
                    continue
                }
            }
            if (index + 1 >= value.length) return null
            bytes.write(value[index + 1].toString().toByteArray(Charsets.UTF_8))
            index += 2
        }
        return bytes.toByteArray().toString(Charsets.UTF_8)
    }

    private fun activeSocket(): Socket {
        if (!established) throw IOException("TLS socket is not connected")
        return socket?.takeIf { !it.isClosed }
            ?: throw IOException("TLS socket is not connected")
    }

    private fun install(candidate: Socket): Boolean = synchronized(socketLock) {
        if (closed || socket != null) false else {
            socket = candidate
            true
        }
    }

    private fun replace(expected: Socket, candidate: Socket): Boolean = synchronized(socketLock) {
        if (closed || socket !== expected) false else {
            socket = candidate
            true
        }
    }

    private fun markEstablished(candidate: SSLSocket): Boolean = synchronized(socketLock) {
        if (closed || socket !== candidate || candidate.isClosed) false else {
            established = true
            true
        }
    }

    private fun closeAfterFailure() {
        val current = synchronized(socketLock) {
            established = false
            socket.also { socket = null }
        }
        try { current?.close() } catch (_: IOException) { }
    }

    private fun isCertificateValidationFailure(error: Throwable): Boolean {
        val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Throwable, Boolean>())
        var current: Throwable? = error
        repeat(16) {
            val cause = current ?: return false
            if (!seen.add(cause)) return false
            if (cause is CertificateException || cause is CertPathBuilderException ||
                cause is CertPathValidatorException || cause is SSLPeerUnverifiedException ||
                cause is TlsCertificateValidationException) return true
            val message = cause.message.orEmpty().lowercase()
            if (cause is SSLHandshakeException && listOf(
                    "certificate", "hostname", "subject alternative", "no name matching", "not valid for"
                ).any { it in message }) return true
            current = cause.cause
        }
        return false
    }
}
