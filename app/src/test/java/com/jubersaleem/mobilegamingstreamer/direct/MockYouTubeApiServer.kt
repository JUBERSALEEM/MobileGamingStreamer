package com.jubersaleem.mobilegamingstreamer.direct

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Deterministic test-only mock of the YouTube Data API v3 endpoints used by
 * MobileGamingStreamer. Never used in production code.
 */
class MockYouTubeApiServer {
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val nextId = AtomicInteger(1000)

    @Volatile var authorizedToken: String = "test-token"
    @Volatile var channelTitle: String = "Test Channel"
    @Volatile var liveChatId: String? = "mock-chat-1"
    @Volatile var broadcastLifecycle: String = "ready"
    @Volatile var boundStreamId: String? = null
    @Volatile var lastBroadcastId: String? = null
    @Volatile var lastStreamId: String? = null
    @Volatile var failNextWith: MockError? = null
    @Volatile var tokenExpired: Boolean = false
    @Volatile var chatDisabled: Boolean = false
    @Volatile var chatMessages: MutableList<String> = mutableListOf()
    @Volatile var sentMessages: MutableList<String> = mutableListOf()

    data class MockError(val code: Int, val reason: String, val message: String)

    val baseUrl: String get() = "http://127.0.0.1:${server.address.port}/youtube/v3"

    init {
        server.createContext("/youtube/v3/liveBroadcasts") { ex -> handle(ex) { handleBroadcasts(ex) } }
        server.createContext("/youtube/v3/liveStreams") { ex -> handle(ex) { handleStreams(ex) } }
        server.createContext("/youtube/v3/liveChatMessages") { ex -> handle(ex) { handleChatMessages(ex) } }
        server.createContext("/youtube/v3/channels") { ex -> handle(ex) { handleChannels(ex) } }
        server.executor = Executors.newCachedThreadPool()
    }

    fun start() { server.start() }
    fun stop() { server.stop(0) }

    private fun handle(ex: HttpExchange, block: () -> Response) {
        val resp = try {
            if (!authorized(ex)) {
                if (tokenExpired) Response(401, errorBody(401, "authError", "Invalid Credentials"))
                else Response(401, errorBody(401, "authError", "Unauthorized"))
            } else {
                failNextWith?.let { err ->
                    failNextWith = null
                    Response(err.code, errorBody(err.code, err.reason, err.message))
                } ?: block()
            }
        } catch (e: Exception) {
            Response(500, errorBody(500, "backendError", e.message ?: "mock error"))
        }
        val bytes = resp.body.toByteArray(StandardCharsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
        ex.sendResponseHeaders(resp.code, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    private fun authorized(ex: HttpExchange): Boolean {
        if (tokenExpired) return false
        val auth = ex.requestHeaders.getFirst("Authorization") ?: return false
        return auth == "Bearer $authorizedToken"
    }

    private fun handleChannels(ex: HttpExchange): Response {
        if (ex.requestMethod != "GET") return Response(405, errorBody(405, "methodNotAllowed", ""))
        return Response(200, """{"items":[{"snippet":{"title":"${esc(channelTitle)}"}}]}""")
    }

    private fun handleBroadcasts(ex: HttpExchange): Response {
        val path = ex.requestURI.path
        val q = query(ex.requestURI)
        return when {
            path.endsWith("/bind") && ex.requestMethod == "POST" -> {
                val id = q["id"] ?: return Response(400, errorBody(400, "invalidParameter", "missing id"))
                val streamId = q["streamId"] ?: return Response(400, errorBody(400, "invalidParameter", "missing streamId"))
                boundStreamId = streamId
                lastBroadcastId = id
                Response(200, broadcastJson(id))
            }
            path.endsWith("/transition") && ex.requestMethod == "POST" -> {
                val status = q["broadcastStatus"] ?: return Response(400, errorBody(400, "invalidParameter", "missing status"))
                val id = q["id"] ?: lastBroadcastId ?: "bc-mock"
                broadcastLifecycle = when (status) {
                    "testing" -> "testing"
                    "live" -> "live"
                    "complete" -> "complete"
                    else -> broadcastLifecycle
                }
                Response(200, """{"id":"${esc(id)}","status":{"lifeCycleStatus":"${esc(broadcastLifecycle)}"}}""")
            }
            ex.requestMethod == "GET" -> {
                val id = q["id"]
                if (id != null) {
                    if (lastBroadcastId == id || id.startsWith("bc-")) {
                        return Response(200, """{"items":[${broadcastJson(id)}]}""")
                    }
                    return Response(200, """{"items":[]}""")
                }
                val items = if (lastBroadcastId != null) broadcastJson(lastBroadcastId!!) else ""
                Response(200, """{"items":[${items}]}""")
            }
            ex.requestMethod == "POST" -> {
                val id = "bc-${nextId.incrementAndGet()}"
                lastBroadcastId = id
                if (broadcastLifecycle == "complete" || broadcastLifecycle == "revoked") broadcastLifecycle = "ready"
                Response(200, broadcastJson(id))
            }
            else -> Response(405, errorBody(405, "methodNotAllowed", ""))
        }
    }

    private fun handleStreams(ex: HttpExchange): Response {
        val q = query(ex.requestURI)
        return when (ex.requestMethod) {
            "GET" -> {
                val id = lastStreamId
                val items = if (id != null) streamJson(id) else ""
                Response(200, """{"items":[${items}]}""")
            }
            "POST" -> {
                val id = "st-${nextId.incrementAndGet()}"
                lastStreamId = id
                Response(200, streamJson(id))
            }
            else -> Response(405, errorBody(405, "methodNotAllowed", ""))
        }
    }

    private fun handleChatMessages(ex: HttpExchange): Response {
        val q = query(ex.requestURI)
        return when (ex.requestMethod) {
            "GET" -> {
                if (chatDisabled) return Response(403, errorBody(403, "liveChatDisabled", "Chat disabled"))
                val lcid = q["liveChatId"]
                if (liveChatId == null || lcid != liveChatId) return Response(404, errorBody(404, "liveChatNotFound", "Not found"))
                val items = synchronized(chatMessages) {
                    val out = chatMessages.mapIndexed { i, t ->
                        """{"id":"m$i","snippet":{"type":"textMessageEvent","liveChatId":"${esc(lcid ?: "")}","textMessageDetails":{"messageText":"${esc(t)}"},"publishedAt":"2026-01-01T00:00:00Z"},"authorDetails":{"displayName":"Viewer"}}"""
                    }
                    chatMessages.clear()
                    out.joinToString(",")
                }
                Response(200, """{"items":[${items}],"pollingIntervalMillis":5000,"nextPageToken":"tok2"}""")
            }
            "POST" -> {
                if (chatDisabled) return Response(403, errorBody(403, "liveChatDisabled", "Chat disabled"))
                val body = ex.requestBody.readBytes().toString(StandardCharsets.UTF_8)
                val msg = Regex("\"messageText\"\\s*:\\s*\"([^\"]*)\"").find(body)?.groupValues?.get(1) ?: "sent"
                synchronized(sentMessages) { sentMessages.add(msg) }
                Response(200, """{"id":"sent-${nextId.incrementAndGet()}"}""")
            }
            else -> Response(405, errorBody(405, "methodNotAllowed", ""))
        }
    }

    private fun broadcastJson(id: String): String {
        val bound = boundStreamId?.let { ""","boundStreamId":"${esc(it)}"""" } ?: ""
        val lcid = liveChatId?.let { ""","liveChatId":"${esc(it)}"""" } ?: ""
        return """{"id":"${esc(id)}","snippet":{"title":"Mock Broadcast","description":"desc","scheduledStartTime":"2026-01-01T00:00:00Z"${lcid}},"status":{"lifeCycleStatus":"${esc(broadcastLifecycle)}","privacyStatus":"private","selfDeclaredMadeForKids":false},"contentDetails":{"monitorStream":{"enableMonitorStream":false}${bound}}}"""
    }

    private fun streamJson(id: String): String {
        return """{"id":"${esc(id)}","snippet":{"title":"Mock Stream"},"cdn":{"ingestionType":"rtmp","ingestionInfo":{"ingestionAddress":"rtmp://127.0.0.1/live","streamName":"key123"}},"status":{"streamStatus":"active"}}"""
    }

    private fun query(uri: URI): Map<String, String> {
        val raw = uri.rawQuery ?: return emptyMap()
        return raw.split("&").filter { it.isNotBlank() }.associate {
            val parts = it.split("=", limit = 2)
            val k = URLDecoder.decode(parts[0], "UTF-8")
            val v = if (parts.size > 1) URLDecoder.decode(parts[1], "UTF-8") else ""
            k to v
        }
    }

    private fun errorBody(code: Int, reason: String, message: String): String =
        """{"error":{"code":$code,"message":"${esc(message)}","errors":[{"reason":"${esc(reason)}","message":"${esc(message)}"}]}}"""

    private fun esc(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"")

    private data class Response(val code: Int, val body: String)
}
