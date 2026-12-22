package com.pedro.rtmp.utils.socket

import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VerifiedTlsTcpStreamSocketTest {
    @Test fun trustedCertificateAndMatchingHostnameAllowRtmpBytes() {
        val resources = tlsResources()
        val secureServer = resources.serverContext.serverSocketFactory.createServerSocket(0) as SSLServerSocket
        val serverFailure = AtomicReference<Throwable?>()
        val worker = Thread {
            try {
                (secureServer.accept() as SSLSocket).use { peer ->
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
            "localhost", secureServer.localPort, 3_000L, resources.trustManager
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
        val resources = tlsResources()
        val server = openServer(resources.serverContext)
        val client = VerifiedTlsTcpStreamSocket(
            "127.0.0.1", server.serverSocket.localPort, 3_000L, resources.trustManager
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
        val resources = tlsResources()
        val server = openServer(resources.serverContext)
        val client = VerifiedTlsTcpStreamSocket("localhost", server.serverSocket.localPort, 3_000L)
        try {
            assertTlsValidationFailure(client)
            assertFalse(client.isConnected())
        } finally {
            server.close()
            runBlocking { client.close() }
        }
    }

    private fun assertTlsValidationFailure(client: VerifiedTlsTcpStreamSocket) {
        try {
            runBlocking { client.connect() }
            throw AssertionError("TLS validation should have failed")
        } catch (_: TlsCertificateValidationException) {
            // Expected: the failed transport must not expose a writable socket.
            try {
                runBlocking { client.write(0x41) }
                throw AssertionError("TLS failure must not permit a plaintext write")
            } catch (_: IOException) {
                // Expected because the socket was closed before it became established.
            }
        }
    }

    private data class TlsResources(
        val serverContext: SSLContext,
        val trustManager: TrustManager
    )

    private data class Server(
        val serverSocket: SSLServerSocket,
        val worker: Thread
    ) : AutoCloseable {
        override fun close() {
            try { serverSocket.close() } catch (_: Exception) { }
            worker.join(5_000)
        }
    }

    private fun openServer(context: SSLContext): Server {
        val serverSocket = context.serverSocketFactory.createServerSocket(0) as SSLServerSocket
        val worker = Thread {
            try {
                (serverSocket.accept() as SSLSocket).use { it.startHandshake() }
            } catch (_: Exception) {
                // A client-side TLS rejection is expected in negative cases.
            }
        }.apply { isDaemon = true; start() }
        return Server(serverSocket, worker)
    }

    private fun tlsResources(): TlsResources {
        val directory = java.nio.file.Files.createTempDirectory("rtmp-tls-test-").toFile()
        try {
            val keytoolName = if (System.getProperty("os.name").contains("windows", ignoreCase = true))
                "keytool.exe" else "keytool"
            val keytool = File(File(System.getProperty("java.home"), "bin"), keytoolName)
            assertTrue("JDK keytool is required for the TLS fixture", keytool.isFile)
            val keyStoreFile = File(directory, "server.p12")
            val keytoolOutput = File(directory, "keytool-output.txt")
            val process = ProcessBuilder(
                keytool.absolutePath, "-genkeypair", "-noprompt", "-alias", "server",
                "-keyalg", "RSA", "-keysize", "2048", "-validity", "3650",
                "-dname", "CN=localhost", "-ext", "SAN=dns:localhost",
                "-storetype", "PKCS12", "-keystore", keyStoreFile.absolutePath,
                "-storepass", "changeit", "-keypass", "changeit"
            ).redirectErrorStream(true).redirectOutput(keytoolOutput).start()
            val finished = process.waitFor(30, TimeUnit.SECONDS)
            if (!finished) process.destroyForcibly()
            val output = keytoolOutput.takeIf { it.isFile }?.readText().orEmpty()
            assertTrue("Could not generate test certificate: $output", finished)
            assertEquals("Could not generate test certificate: $output", 0, process.exitValue())

            val password = "changeit".toCharArray()
            val keyStore = KeyStore.getInstance("PKCS12").apply {
                keyStoreFile.inputStream().use { load(it, password) }
            }
            val keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
                init(keyStore, password)
            }
            val serverContext = SSLContext.getInstance("TLS").apply {
                init(keyManagers.keyManagers, null, SecureRandom())
            }
            val trustStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                load(null, null)
                setCertificateEntry("server", keyStore.getCertificate("server"))
            }
            val trustManagers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                init(trustStore)
            }.trustManagers
            val trustManager = trustManagers.first { it is X509TrustManager }
            return TlsResources(serverContext, trustManager)
        } finally {
            directory.deleteRecursively()
        }
    }
}
