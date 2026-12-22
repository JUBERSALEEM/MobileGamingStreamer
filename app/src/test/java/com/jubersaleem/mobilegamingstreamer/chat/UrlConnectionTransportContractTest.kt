package com.jubersaleem.mobilegamingstreamer.chat

import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The PRODUCTION transport's wire contract, verified against a raw local
 * [ServerSocket] (java.net only — android.jar-compatible; AGP unit tests
 * cannot resolve com.sun.net.httpserver):
 *
 *  - POST carries `Content-Type: application/json; charset=UTF-8` and the
 *    Authorization header YouTube expects.
 *  - GET surfaces safe response-header evidence (Content-Type / Server /
 *    Location) that feeds the gateway diagnostics.
 *  - A redirect is NEVER followed: it comes back as a 3xx result with the
 *    Location header intact.
 *  - Plain-http is refused outside loopback BEFORE any connection.
 *  - Connection failures return null, never throw.
 */
private class Captured(
    val requestLine: String,
    val headers: Map<String, String>,
    val body: String
) {
    fun header(name: String): String? = headers[name.lowercase()]
}

private fun readRequest(input: InputStream): Captured {
        val head = StringBuilder()
        while (!head.toString().endsWith("\r\n\r\n")) {
            val byte = input.read()
            if (byte == -1) break
            head.append(byte.toChar())
        }
        val parts = head.toString().trimEnd('\r', '\n').split("\r\n")
        val requestLine = parts.firstOrNull() ?: ""
        val headers = parts.drop(1).mapNotNull { line ->
            val idx = line.indexOf(':')
            if (idx <= 0) {
                null
            } else {
                line.substring(0, idx).trim().lowercase() to line.substring(idx + 1).trim()
            }
        }.toMap()
        val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
        val bodyBytes = ByteArray(contentLength)
        var read = 0
        while (read < contentLength) {
            val n = input.read(bodyBytes, read, contentLength - read)
            if (n <= 0) break
            read += n
        }
        return Captured(requestLine, headers, String(bodyBytes, StandardCharsets.UTF_8))
    }

private fun respond(socket: Socket, statusLine: String, headers: String, body: String) {
        val payload = body.toByteArray(StandardCharsets.UTF_8)
        val head = "$statusLine\r\n$headers" +
            "Content-Length: ${payload.size}\r\nConnection: close\r\n\r\n"
        socket.getOutputStream().apply {
            write(head.toByteArray(StandardCharsets.UTF_8))
            write(payload)
            flush()
        }
    }

class UrlConnectionTransportContractTest {

    /** One raw HTTP exchange captured from the wire. */

    /** Accepts exactly one connection, captures the request, runs the responder. */
    private class RawServer(private val responder: (Socket) -> Unit) {
        private val serverSocket = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val port: Int = serverSocket.localPort

        @Volatile
        var captured: Captured? = null
            private set

        private val worker = Thread {
            try {
                val socket = serverSocket.accept()
                socket.soTimeout = 15_000
                try {
                    captured = readRequest(socket.getInputStream())
                    responder(socket)
                } finally {
                    try { socket.close() } catch (_: Exception) {}
                }
            } catch (_: Exception) {
            } finally {
                try { serverSocket.close() } catch (_: Exception) {}
            }
        }.apply { isDaemon = true }

        fun start() = worker.start()

        fun shutdown() {
            worker.join(20_000)
            try { serverSocket.close() } catch (_: Exception) {}
        }
    }



    private fun <T> withServer(responder: (Socket) -> Unit, block: (RawServer) -> T): T {
        val server = RawServer(responder)
        server.start()
        try {
            return block(server)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun postJsonSendsTheJsonContentTypeAndBearerHeader() {
        withServer({ socket ->
            respond(
                socket,
                "HTTP/1.1 200 OK",
                "Content-Type: application/json; charset=UTF-8\r\n",
                "{\"id\":\"sent-1\"}"
            )
        }) { server ->
            val transport = UrlConnectionTransport(allowLoopbackForTests = true)
            val result = transport.postJson(
                "http://127.0.0.1:${server.port}/youtube/v3/liveChat/messages?part=snippet",
                mapOf("Authorization" to "Bearer tok"),
                "{\"snippet\":{\"liveChatId\":\"C\"}}"
            )
            assertEquals(200, result?.code)
            val cap = server.captured
            assertEquals("POST", cap?.requestLine?.substringBefore(' '))
            assertEquals(
                "/youtube/v3/liveChat/messages?part=snippet",
                cap?.requestLine?.substringAfter(' ')?.substringBefore(' ')
            )
            // The REQUEST carries exactly the content type YouTube expects.
            assertEquals("application/json; charset=UTF-8", cap?.header("Content-Type"))
            assertEquals("Bearer tok", cap?.header("Authorization"))
            assertEquals("{\"snippet\":{\"liveChatId\":\"C\"}}", cap?.body)
            // And the response evidence flows back through the metadata.
            val meta = result?.let { YouTubeChatApi.transportMetaOf(it) }
            assertEquals("application/json; charset=UTF-8", meta?.contentType)
        }
    }

    @Test
    fun getSurfacesResponseHeaderEvidenceAndNeverFollowsRedirects() {
        withServer({ socket ->
            respond(
                socket,
                "HTTP/1.1 302 Found",
                "Content-Type: text/html; charset=UTF-8\r\n" +
                    "Server: gws\r\n" +
                    "Location: https://portal.example.net/login\r\n",
                "<html>302</html>"
            )
        }) { server ->
            val transport = UrlConnectionTransport(allowLoopbackForTests = true)
            val result = transport.get("http://127.0.0.1:${server.port}/fake/chat")
            // instanceFollowRedirects=false: the 3xx IS the result.
            assertEquals(302, result?.code)
            assertEquals("GET", server.captured?.requestLine?.substringBefore(' '))
            assertEquals("text/html; charset=UTF-8", result?.contentType)
            assertEquals("gws", result?.serverHeader)
            assertEquals("https://portal.example.net/login", result?.locationHeader)
            val meta = YouTubeChatApi.transportMetaOf(result)
            assertTrue(
                "evidence drives the intermediary verdict",
                YouTubeChatApi.parseApiError(result?.body ?: "", 302, "e", meta)
                    .message.contains("likely intercepting")
            )
        }
    }

    @Test
    fun productionTransportRefusesCleartextEvenOnLoopback() {
        val transport = UrlConnectionTransport()
        assertNull(transport.get("http://127.0.0.1:1/private"))
        assertNull(transport.get("http://localhost:1/private"))
        assertNull(transport.get("http://10.0.2.2:1/private"))
    }

    @Test
    fun plainHttpIsRefusedOutsideLoopbackBeforeAnyConnection() {
        val transport = UrlConnectionTransport(allowLoopbackForTests = true)
        // Not loopback, not TLS: refused locally (no socket, no DNS).
        assertNull(transport.get("http://203.0.113.7/steal"))
        assertNull(transport.postJson("http://203.0.113.7/steal", emptyMap(), "{}"))
    }

    @Test
    fun staleFenceDoesNotOpenASocketAndCancellationDisconnectsAnActiveRequest() {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val transport = UrlConnectionTransport(
            connectTimeoutMs = 1_000,
            readTimeoutMs = 10_000,
            allowLoopbackForTests = true
        )
        try {
            server.soTimeout = 200
            var preflightAttemptSignalled = false
            assertNull(transport.getWhileCurrent(
                "http://127.0.0.1:${server.localPort}/fenced", emptyMap(), { false }
            ) { preflightAttemptSignalled = true })
            assertFalse("a pre-I/O fence rejection is not an attempt", preflightAttemptSignalled)
            try {
                server.accept().use { fail("stale session opened a socket") }
            } catch (_: java.net.SocketTimeoutException) {
                // Correct: the transport rejected the stale fence before opening.
            }

            val accepted = java.util.concurrent.CountDownLatch(1)
            val releaseServer = java.util.concurrent.CountDownLatch(1)
            val serverThread = Thread {
                try {
                    server.soTimeout = 5_000
                    server.accept().use { socket ->
                        readRequest(socket.getInputStream())
                        accepted.countDown()
                        releaseServer.await(5, java.util.concurrent.TimeUnit.SECONDS)
                    }
                } catch (_: Exception) {
                }
            }.apply { isDaemon = true; start() }
            val active = java.util.concurrent.atomic.AtomicBoolean(true)
            val result = java.util.concurrent.atomic.AtomicReference<HttpTransport.Result?>()
            val attemptSignals = java.util.concurrent.atomic.AtomicInteger()
            val clientThread = Thread {
                result.set(transport.getWhileCurrent(
                    "http://127.0.0.1:${server.localPort}/active", emptyMap(), { active.get() }
                ) { attemptSignals.incrementAndGet() })
            }.apply { isDaemon = true; start() }
            assertTrue("request did not reach the local server", accepted.await(3, java.util.concurrent.TimeUnit.SECONDS))
            assertEquals("one app attempt starts before socket I/O", 1, attemptSignals.get())
            active.set(false)
            transport.cancelActiveRequests()
            clientThread.join(3_000L)
            assertFalse("disconnect must unblock the HTTP call", clientThread.isAlive)
            assertNull("canceled transport must not return a response", result.get())
            releaseServer.countDown()
            serverThread.join(3_000L)
        } finally {
            transport.cancelActiveRequests()
            try { server.close() } catch (_: Exception) { }
        }
    }

    @Test
    fun connectionFailuresComeBackNullNotThrown() {
        // Port 1 on loopback is never listening: connect refused -> null.
        val transport = UrlConnectionTransport(connectTimeoutMs = 500, readTimeoutMs = 500, allowLoopbackForTests = true)
        assertNull(transport.get("http://127.0.0.1:1/nothing"))
    }


}
