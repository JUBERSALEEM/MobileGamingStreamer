package com.jubersaleem.mobilegamingstreamer.chat

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpHandler
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The PRODUCTION transport's wire contract, verified against a real local
 * HTTP server (JDK HttpServer — no extra dependencies): POST carries the
 * JSON content type; GET surfaces safe response-header evidence
 * (Content-Type / Server / Location) for the gateway diagnostics; a
 * redirect is NEVER followed (it comes back as a 3xx result with the
 * Location header intact); plain-http is refused outside loopback before
 * any connection; and null (not an exception) is returned on connection
 * failures.
 */
class UrlConnectionTransportContractTest {

    private class Captured(
        val method: String,
        val path: String,
        val contentType: String?,
        val authorization: String?,
        val body: String
    )

    private class ServerHandle(val root: String, private val ref: AtomicReference<Captured?>) {
        fun captured(): Captured? = ref.get()
    }

    /** Starts one local server; the block receives its handle. */
    private fun withServer(
        handler: (HttpExchange) -> Unit,
        block: (ServerHandle) -> Unit
    ) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val captured = AtomicReference<Captured?>(null)
        // Explicit SAM constructor: the createContext overloads block
        // implicit SAM inference for the trailing lambda in some
        // compiler configurations.
        server.createContext(
            "/",
            HttpHandler { exchange ->
                try {
                    val bytes = exchange.requestBody.readBytes()
                    captured.set(
                        Captured(
                            method = exchange.requestMethod,
                            path = exchange.requestURI.toString(),
                            contentType = exchange.requestHeaders.getFirst("Content-Type"),
                            authorization = exchange.requestHeaders.getFirst("Authorization"),
                            body = String(bytes, Charsets.UTF_8)
                        )
                    )
                    handler(exchange)
                } finally {
                    exchange.close()
                }
            }
        )
        server.start()
        val handle = ServerHandle("http://127.0.0.1:${server.address.port}", captured)
        try {
            block(handle)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun postJsonSendsTheJsonContentTypeAndBearerHeader() {
        withServer({ exchange ->
            exchange.responseHeaders.add("Content-Type", "application/json; charset=UTF-8")
            val payload = "{\"id\":\"sent-1\"}".toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.use { it.write(payload) }
        }) { h ->
            val root = h.root
            val transport = UrlConnectionTransport()
            val result = transport.postJson(
                "$root/youtube/v3/liveChat/messages?part=snippet",
                mapOf("Authorization" to "Bearer tok"),
                "{\"snippet\":{\"liveChatId\":\"C\"}}"
            )
            assertEquals(200, result?.code)
            // The REQUEST carries exactly the content type YouTube expects.
            assertEquals("application/json; charset=UTF-8", h.captured()?.contentType)
            assertEquals("Bearer tok", h.captured()?.authorization)
            assertEquals(
                "{\"snippet\":{\"liveChatId\":\"C\"}}",
                h.captured()?.body
            )
            // And the response evidence flows back through the metadata.
            val meta = result?.let { YouTubeChatApi.transportMetaOf(it) }
            assertEquals("application/json; charset=UTF-8", meta?.contentType)
        }
    }

    @Test
    fun getSurfacesResponseHeaderEvidenceAndNeverFollowsRedirects() {
        withServer({ exchange ->
            exchange.responseHeaders.add("Content-Type", "text/html; charset=UTF-8")
            exchange.responseHeaders.add("Server", "gws")
            exchange.responseHeaders.add("Location", "https://portal.example.net/login")
            val payload = "<html>302</html>".toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(302, payload.size.toLong())
            exchange.responseBody.use { it.write(payload) }
        }) { h ->
            val root = h.root
            val transport = UrlConnectionTransport()
            val result = transport.get("$root/fake/chat")
            // instanceFollowRedirects=false: the 3xx IS the result.
            assertEquals(302, result?.code)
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
    fun plainHttpIsRefusedOutsideLoopbackBeforeAnyConnection() {
        val transport = UrlConnectionTransport()
        // Not loopback, not TLS: refused locally (no socket, no DNS).
        assertNull(transport.get("http://203.0.113.7/steal"))
        assertNull(transport.postJson("http://203.0.113.7/steal", emptyMap(), "{}"))
    }

    @Test
    fun connectionFailuresComeBackNullNotThrown() {
        // Port 1 on loopback is never listening: connect refused -> null.
        val transport = UrlConnectionTransport(connectTimeoutMs = 500, readTimeoutMs = 500)
        assertNull(transport.get("http://127.0.0.1:1/nothing"))
    }
}
