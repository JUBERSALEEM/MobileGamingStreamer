package com.pedro.rtmp.utils.socket

import com.pedro.common.socket.base.SocketType
import java.io.IOException
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VerifiedTlsTcpStreamSocketTest {
  @Test fun trustedCertificateAndMatchingHostnameAllowRtmpBytes() {
    val identity = TlsTestFixtures.create()
    val secureServer = identity.serverContext.serverSocketFactory.createServerSocket(0) as SSLServerSocket
    val serverFailure = AtomicReference<Throwable?>()
    val worker = Thread {
      try {
        secureServer.accept().use { accepted ->
          val peer = accepted as SSLSocket
          peer.startHandshake()
          assertEquals(0x41, peer.inputStream.read())
          peer.outputStream.write(0x42)
          peer.outputStream.flush()
        }
      } catch (error: Throwable) {
        serverFailure.set(error)
      }
    }.apply { isDaemon = true; start() }

    val client = VerifiedTlsTcpStreamSocket(
      "localhost", secureServer.localPort, 3_000L, identity.trustManager
    )
    try {
      runBlocking {
        client.connect()
        assertTrue(client.isConnected())
        client.write(0x41)
        client.flush()
        assertEquals(0x42, client.read(1).single().toInt() and 0xff)
        client.close()
      }
    } finally {
      secureServer.close()
      worker.join(5_000)
    }
    assertEquals(null, serverFailure.get())
    assertFalse(client.isConnected())
  }

  @Test fun trustedCertificateForAnotherHostnameIsRejectedBeforeRtmpIo() {
    val identity = TlsTestFixtures.create()
    val server = openServer(identity.serverContext.serverSocketFactory.createServerSocket(0) as SSLServerSocket)
    val client = VerifiedTlsTcpStreamSocket(
      "127.0.0.1", server.serverSocket.localPort, 3_000L, identity.trustManager
    )
    try {
      assertTlsValidationFailure(client)
      assertFalse(client.isConnected())
    } finally {
      server.close()
      runBlocking { client.close() }
    }
  }

  @Test fun untrustedCertificateChainIsRejected() {
    val identity = TlsTestFixtures.create()
    val server = openServer(identity.serverContext.serverSocketFactory.createServerSocket(0) as SSLServerSocket)
    val client = VerifiedTlsTcpStreamSocket("localhost", server.serverSocket.localPort, 3_000L)
    try {
      assertTlsValidationFailure(client)
      assertFalse(client.isConnected())
    } finally {
      server.close()
      runBlocking { client.close() }
    }
  }

  @Test fun secureTcpSocketIgnoresTheLegacyDisabledHostnameFlagForEveryBackend() {
    val identity = TlsTestFixtures.create()
    val server = identity.serverContext.serverSocketFactory.createServerSocket(0) as SSLServerSocket
    val failures = AtomicReference<Throwable?>()
    val worker = Thread {
      try {
        repeat(SocketType.values().size) {
          server.accept().use { accepted ->
            val peer = accepted as SSLSocket
            peer.startHandshake()
            assertEquals(0x51, peer.inputStream.read())
          }
        }
      } catch (error: Throwable) {
        failures.set(error)
      }
    }.apply { isDaemon = true; start() }
    try {
      SocketType.values().forEach { type ->
        val socket = TcpSocket(type, "localhost", server.localPort, true, 3_000L,
          hostVerification = false, certificates = identity.trustManager)
        runBlocking {
          socket.connect()
          assertTrue(socket.isConnected())
          socket.write(0x51)
          socket.flush()
          socket.close()
        }
      }
    } finally {
      server.close()
      worker.join(5_000)
    }
    assertEquals(null, failures.get())
  }

  @Test fun directTcpSocketRejectsWrongHostnameEvenWhenLegacyFlagIsDisabled() {
    val identity = TlsTestFixtures.create()
    val server = openServer(identity.serverContext.serverSocketFactory.createServerSocket(0) as SSLServerSocket)
    val socket = TcpSocket(SocketType.JAVA, "127.0.0.1", server.serverSocket.localPort, true,
      3_000L, hostVerification = false, certificates = identity.trustManager)
    try {
      try {
        runBlocking { socket.connect() }
        throw AssertionError("TLS hostname mismatch must fail")
      } catch (_: TlsCertificateValidationException) {
        try {
          runBlocking { socket.write(0x41) }
          throw AssertionError("a rejected TLS socket must not accept RTMP bytes")
        } catch (_: IOException) { }
      }
    } finally {
      server.close()
      runBlocking { socket.close() }
    }
  }

  @Test fun hostnameMatcherRequiresSanAndUsesIpSanForIpLiterals() {
    val commonNameOnly = TlsTestFixtures.create(san = null)
    assertFalse(TlsPeerHostnameVerifier.matches("localhost", commonNameOnly.certificate))

    val dnsOnly = TlsTestFixtures.create(san = "dns:127.0.0.1")
    assertFalse(TlsPeerHostnameVerifier.matches("127.0.0.1", dnsOnly.certificate))

    val ipSan = TlsTestFixtures.create(san = "ip:127.0.0.1")
    assertTrue(TlsPeerHostnameVerifier.matches("127.0.0.1", ipSan.certificate))
  }

  @Test fun wildcardSanMatchesExactlyOneDnsLabel() {
    val identity = TlsTestFixtures.create(san = "dns:*.ingest.example.test")
    assertTrue(TlsPeerHostnameVerifier.matches("east.ingest.example.test", identity.certificate))
    assertFalse(TlsPeerHostnameVerifier.matches("a.east.ingest.example.test", identity.certificate))
    assertFalse(TlsPeerHostnameVerifier.matches("ingest.example.test", identity.certificate))
  }

  private fun assertTlsValidationFailure(client: VerifiedTlsTcpStreamSocket) {
    try {
      runBlocking { client.connect() }
      throw AssertionError("TLS validation should have failed")
    } catch (_: TlsCertificateValidationException) {
      try {
        runBlocking { client.write(0x41) }
        throw AssertionError("TLS failure must not permit a plaintext write")
      } catch (_: IOException) {
        // The socket is closed before it can be exposed for RTMP I/O.
      }
    }
  }

  private data class Server(val serverSocket: SSLServerSocket, val worker: Thread) : AutoCloseable {
    override fun close() {
      try { serverSocket.close() } catch (_: Exception) { }
      worker.join(5_000)
    }
  }

  private fun openServer(serverSocket: SSLServerSocket): Server {
    val worker = Thread {
      try {
        (serverSocket.accept() as SSLSocket).use { it.startHandshake() }
      } catch (_: Exception) {
        // A client-side TLS rejection is expected in the negative cases.
      }
    }.apply { isDaemon = true; start() }
    return Server(serverSocket, worker)
  }
}
