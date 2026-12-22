package com.pedro.rtmp.utils.socket

import android.os.Build
import com.pedro.common.socket.base.TcpStreamSocket
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.GeneralSecurityException
import java.security.cert.CertPathBuilderException
import java.security.cert.CertPathValidatorException
import java.security.cert.X509Certificate
import java.security.SecureRandom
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

    private fun verifyPeerHostname(host: String, certificate: X509Certificate?): Boolean =
        TlsPeerHostnameVerifier.matches(host, certificate)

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
