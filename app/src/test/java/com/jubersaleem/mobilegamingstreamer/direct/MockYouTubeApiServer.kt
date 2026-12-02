package com.jubersaleem.mobilegamingstreamer.direct

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger

/**
 * Deterministic test-only mock of the YouTube Data API v3 endpoints used by
 * MobileGamingStreamer. Backed by OkHttp MockWebServer for Robolectric/Gradle
 * unit test compatibility. Never used in production code.
 */
class MockYouTubeApiServer {
    private val server = MockWebServer()
    private val nextId = AtomicInteger(1000)

    @Volatile var authorizedToken: String = "test-token"
    @Volatile var channelTitle: String = "Test Channel"
    @Volatile var liveChatId: String? = "mock-chat-1"
    @Volatile var broadcastLifecycle: String = "ready"
    @Volatile var boundStreamId: String? = null
    @Volatile var lastBroadcastId: String? = null
    @Volatile var lastStreamId: String? = null

    /**
     * Ingest state of the mock stream. Default false ("idle") so a
     * freshly minted stream is reusable, matching the real API's
     * inactive-until-ingest behaviour.
     */
    @Volatile var streamActive: Boolean = false

    /**
     * When true the mock behaves like a broadcast created with
     * `enableMonitorStream: true`: YouTube refuses the direct
     * ready→live transition and demands a testing stage first. This
     * models the failure mode that makes a stream ingest healthily
     * while never appearing live.
     */
    @Volatile var monitorStreamOn: Boolean = false

    /** Declaration stored with the last created stream (reported by GET). */
    @Volatile private var declaredResolution: String = "1080p"
    @Volatile private var declaredFrameRate: String = "30fps"
    @Volatile var failNextWith: MockError? = null
    @Volatile var tokenExpired: Boolean = false
    @Volatile var chatDisabled: Boolean = false

    /** Last `liveStreams.insert` cdn block, verbatim (null = none yet). */
    @Volatile var lastStreamCdnBody: String? = null

    /** Count of stream inserts the mock REFUSED for a bad/legacy cdn block. */
    @Volatile var rejectedStreamInserts: Int = 0
    val chatMessages: MutableList<String> = mutableListOf()
    val sentMessages: MutableList<String> = mutableListOf()

    data class MockError(val code: Int, val reason: String, val message: String)

    val baseUrl: String get() = server.url("/youtube/v3").toString().trimEnd('/')

    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return try {
                    handle(request)
                } catch (e: Exception) {
                    json(500, errorBody(500, "backendError", e.message ?: "mock error"))
                }
            }
        }
        server.start()
    }

    fun stop() {
        try { server.shutdown() } catch (_: Exception) {}
    }

    private fun handle(req: RecordedRequest): MockResponse {
        if (!authorized(req)) {
            return if (tokenExpired) json(401, errorBody(401, "authError", "Invalid Credentials"))
            else json(401, errorBody(401, "authError", "Unauthorized"))
        }
        failNextWith?.let { err ->
            failNextWith = null
            return json(err.code, errorBody(err.code, err.reason, err.message))
        }
        val path = req.path?.substringBefore('?') ?: ""
        return when {
            path.contains("/channels") -> handleChannels(req)
            path.contains("/liveBroadcasts") -> handleBroadcasts(req)
            path.contains("/liveStreams") -> handleStreams(req)
            // Exact documented route only: a legacy unrouted path must
            // fail loudly (it would hide a route regression).
            path.contains("/liveChat/messages") -> handleChatMessages(req)
            else -> json(404, errorBody(404, "notFound", "unknown path $path"))
        }
    }

    private fun authorized(req: RecordedRequest): Boolean {
        if (tokenExpired) return false
        val auth = req.getHeader("Authorization") ?: return false
        return auth == "Bearer $authorizedToken"
    }

    private fun handleChannels(req: RecordedRequest): MockResponse {
        if (req.method != "GET") return json(405, errorBody(405, "methodNotAllowed", ""))
        return json(200, """{"items":[{"snippet":{"title":"${esc(channelTitle)}"}}]}""")
    }

    private fun handleBroadcasts(req: RecordedRequest): MockResponse {
        val path = req.path?.substringBefore('?') ?: ""
        val q = query(req)
        return when {
            path.endsWith("/bind") && req.method == "POST" -> {
                val id = q["id"] ?: return json(400, errorBody(400, "invalidParameter", "missing id"))
                val streamId = q["streamId"] ?: return json(400, errorBody(400, "invalidParameter", "missing streamId"))
                boundStreamId = streamId
                lastBroadcastId = id
                json(200, broadcastJson(id))
            }
            path.endsWith("/transition") && req.method == "POST" -> {
                val status = q["broadcastStatus"] ?: return json(400, errorBody(400, "invalidParameter", "missing status"))
                val id = q["id"] ?: lastBroadcastId ?: "bc-mock"
                // Model YouTube's transition rules instead of accepting
                // anything. An always-success mock is how a broken
                // lifecycle survives to production: the app requests
                // `live` on a monitor-enabled broadcast, the mock says
                // 200, and nothing notices the broadcast can never
                // actually go live. These are the documented edges.
                val allowed: Boolean = when (status) {
                    "live" -> broadcastLifecycle == "ready" ||
                        broadcastLifecycle == "testing" ||
                        broadcastLifecycle == "liveStarting"
                    "testing" -> broadcastLifecycle == "ready"
                    "complete" -> broadcastLifecycle != "complete" &&
                        broadcastLifecycle != "revoked"
                    else -> false
                }
                if (!allowed) {
                    return json(
                        403,
                        errorBody(403, "invalidTransition", "Cannot transition from " + broadcastLifecycle)
                    )
                }
                // The monitor stream gates the LIVE transition: with it
                // enabled YouTube requires a `testing` stage first.
                if (status == "live" && monitorStreamOn && broadcastLifecycle == "ready") {
                    return json(
                        403,
                        errorBody(
                            403, "invalidTransition",
                            "Monitor stream requires a testing stage before live"
                        )
                    )
                }
                broadcastLifecycle = when (status) {
                    "testing" -> "testing"
                    "live" -> "live"
                    "complete" -> "complete"
                    else -> broadcastLifecycle
                }
                // Going live activates the ingest stream, exactly as a
                // real session would: this is what makes a later reuse
                // check realistically reject an in-use stream.
                if (broadcastLifecycle == "live") streamActive = true
                json(200, """{"id":"${esc(id)}","status":{"lifeCycleStatus":"${esc(broadcastLifecycle)}"}}""")
            }
            req.method == "GET" -> {
                val id = q["id"]
                if (id != null) {
                    if (lastBroadcastId == id || id.startsWith("bc-")) {
                        return json(200, """{"items":[${broadcastJson(id)}]}""")
                    }
                    return json(200, """{"items":[]}""")
                }
                val items = if (lastBroadcastId != null) broadcastJson(lastBroadcastId!!) else ""
                json(200, """{"items":[${items}]}""")
            }
            req.method == "POST" -> {
                val id = "bc-${nextId.incrementAndGet()}"
                lastBroadcastId = id
                if (broadcastLifecycle == "complete" || broadcastLifecycle == "revoked") broadcastLifecycle = "ready"
                json(200, broadcastJson(id))
            }
            else -> json(405, errorBody(405, "methodNotAllowed", ""))
        }
    }

    private fun handleStreams(req: RecordedRequest): MockResponse {
        return when (req.method) {
            "GET" -> {
                val id = lastStreamId
                val items = if (id != null) streamJson(id) else ""
                json(200, """{"items":[${items}]}""")
            }
            "POST" -> {
                // A real liveStreams.insert validates `cdn`: the
                // deprecated `format` field and a missing
                // resolution/frameRate/ingestionType are 400s. The old
                // mock said 200 to every body, which is exactly why the
                // deprecated request survived. Behave like the API.
                val body = req.body.readString(StandardCharsets.UTF_8)
                lastStreamCdnBody = body
                val cdn = body.substringAfter("\"cdn\"", "")
                val hasFormat = cdn.contains("\"format\"")
                val hasResolution = cdn.contains("\"resolution\"")
                val hasFrameRate = cdn.contains("\"frameRate\"")
                val hasIngestion = cdn.contains("\"ingestionType\"")
                if (hasFormat || !hasResolution || !hasFrameRate || !hasIngestion) {
                    rejectedStreamInserts += 1
                    val why = if (hasFormat) {
                        "cdn.format is deprecated; send cdn.resolution + cdn.frameRate"
                    } else {
                        "cdn requires resolution, frameRate and ingestionType"
                    }
                    return json(400, errorBody(400, "invalidParameter", why))
                }
                val id = "st-${nextId.incrementAndGet()}"
                lastStreamId = id
                // The declaration this stream was created with is what
                // later list/get calls must report back.
                declaredResolution = declaredCdnValue("resolution") ?: "1080p"
                declaredFrameRate = declaredCdnValue("frameRate") ?: "30fps"
                json(200, streamJson(id, lastStreamCdnBody))
            }
            else -> json(405, errorBody(405, "methodNotAllowed", ""))
        }
    }

    private fun handleChatMessages(req: RecordedRequest): MockResponse {
        val q = query(req)
        return when (req.method) {
            "GET" -> {
                if (chatDisabled) return json(403, errorBody(403, "liveChatDisabled", "Chat disabled"))
                val lcid = q["liveChatId"]
                if (liveChatId == null || lcid != liveChatId) return json(404, errorBody(404, "liveChatNotFound", "Not found"))
                val items = synchronized(chatMessages) {
                    val out = chatMessages.mapIndexed { i, t ->
                        """{"id":"m$i","snippet":{"type":"textMessageEvent","liveChatId":"${esc(lcid ?: "")}","textMessageDetails":{"messageText":"${esc(t)}"},"publishedAt":"2026-01-01T00:00:00Z"},"authorDetails":{"displayName":"Viewer"}}"""
                    }
                    chatMessages.clear()
                    out.joinToString(",")
                }
                json(200, """{"items":[${items}],"pollingIntervalMillis":5000,"nextPageToken":"tok2"}""")
            }
            "POST" -> {
                if (chatDisabled) return json(403, errorBody(403, "liveChatDisabled", "Chat disabled"))
                val body = req.body.readString(StandardCharsets.UTF_8)
                val msg = Regex("\"messageText\"\\s*:\\s*\"([^\"]*)\"").find(body)?.groupValues?.get(1) ?: "sent"
                synchronized(sentMessages) { sentMessages.add(msg) }
                json(200, """{"id":"sent-${nextId.incrementAndGet()}"}""")
            }
            else -> json(405, errorBody(405, "methodNotAllowed", ""))
        }
    }

    private fun broadcastJson(id: String): String {
        val bound = boundStreamId?.let { ""","boundStreamId":"${esc(it)}"""" } ?: ""
        val lcid = liveChatId?.let { ""","liveChatId":"${esc(it)}"""" } ?: ""
        return """{"id":"${esc(id)}","snippet":{"title":"Mock Broadcast","description":"desc","scheduledStartTime":"2026-01-01T00:00:00Z"${lcid}},"status":{"lifeCycleStatus":"${esc(broadcastLifecycle)}","privacyStatus":"private","selfDeclaredMadeForKids":false},"contentDetails":{"enableAutoStart":true,"monitorStream":{"enableMonitorStream":${monitorStreamOn}}${bound}}}"""
    }

    /**
     * One liveStream resource. [echoBody] (POST only) echoes the cdn
     * block of the request that just created it; list/get calls report
     * the stored declaration instead, exactly like the real API.
     */
    private fun streamJson(id: String, echoBody: String? = null): String {
        val resolution = if (echoBody != null) {
            Regex("\"resolution\"\\s*:\\s*\"([^\"]*)\"")
                .find(echoBody)?.groupValues?.get(1) ?: "1080p"
        } else {
            declaredResolution
        }
        val frameRate = if (echoBody != null) {
            Regex("\"frameRate\"\\s*:\\s*\"([^\"]*)\"")
                .find(echoBody)?.groupValues?.get(1) ?: "30fps"
        } else {
            declaredFrameRate
        }
        val status = if (streamActive) "active" else "inactive"
        return """{"id":"${esc(id)}","snippet":{"title":"Mock Stream"},"cdn":{"resolution":"${esc(resolution)}","frameRate":"${esc(frameRate)}","ingestionType":"rtmp","ingestionInfo":{"ingestionAddress":"rtmp://127.0.0.1/live","streamName":"key123"}},"status":{"streamStatus":"$status"}}"""
    }

    /** Field from the last accepted stream body, or null. */
    fun declaredCdnValue(field: String): String? {
        // Block body: an early `return` is illegal in an expression body.
        val body = lastStreamCdnBody ?: return null
        val pattern = Regex("\"" + Regex.escape(field) + "\"\\s*:\\s*\"([^\"]*)\"")
        return pattern.find(body)?.groupValues?.get(1)
    }

    private fun query(req: RecordedRequest): Map<String, String> {
        val raw = req.requestUrl?.encodedQuery ?: return emptyMap()
        return raw.split("&").filter { it.isNotBlank() }.associate {
            val parts = it.split("=", limit = 2)
            val k = URLDecoder.decode(parts[0], "UTF-8")
            val v = if (parts.size > 1) URLDecoder.decode(parts[1], "UTF-8") else ""
            k to v
        }
    }

    private fun json(code: Int, body: String): MockResponse =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json; charset=utf-8").setBody(body)

    private fun errorBody(code: Int, reason: String, message: String): String =
        """{"error":{"code":$code,"message":"${esc(message)}","errors":[{"reason":"${esc(reason)}","message":"${esc(message)}"}]}}"""

    private fun esc(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"")
}
