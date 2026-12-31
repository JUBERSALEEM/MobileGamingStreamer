package com.jubersaleem.mobilegamingstreamer.chat

/**
 * L2 minimal HTTPS surface for chat providers. Production uses
 * [UrlConnectionTransport] (HttpURLConnection, TLS-only URLs);
 * tests use fakes. Bodies are response-capped by the implementation
 * ([MAX_BODY_CHARS]) so a hostile endpoint can't OOM the session.
 * Null return = transport failure (DNS, TLS, timeout, IO).
 */
interface HttpTransport {
    /**
     * One HTTP response. [contentType]/[serverHeader]/[locationHeader]
     * carry safe diagnostic evidence (what answered, not any credential);
     * they are null when an implementation cannot read headers (fakes).
     * Null return = transport failure (DNS, TLS, timeout, IO).
     */
    data class Result(
        val code: Int,
        val body: String,
        val contentType: String? = null,
        val serverHeader: String? = null,
        val locationHeader: String? = null
    )

    fun wallMs(): Long

    fun get(url: String, headers: Map<String, String> = emptyMap()): Result?

    /** Optional session-fenced GET. Implementations should avoid starting if [isCurrent] is false. */
    fun getWhileCurrent(
        url: String,
        headers: Map<String, String> = emptyMap(),
        isCurrent: () -> Boolean
    ): Result? = if (isCurrent()) get(url, headers) else null

    /**
     * Session-fenced GET with an app-side signal at the transport-attempt boundary.
     * A null result before this callback is a pre-I/O cancellation, not an attempt.
     * Implementations with a native fence should override to signal immediately before
     * starting request I/O; this default signals before delegating to [getWhileCurrent].
     */
    fun getWhileCurrent(
        url: String,
        headers: Map<String, String> = emptyMap(),
        isCurrent: () -> Boolean,
        onAttemptStarted: () -> Unit
    ): Result? {
        var attemptSignalled = false
        val fencedCurrent = {
            val current = isCurrent()
            if (current && !attemptSignalled) {
                attemptSignalled = true
                onAttemptStarted()
            }
            current
        }
        return getWhileCurrent(url, headers, fencedCurrent)
    }

    /** Optional session-fenced form POST; implementations should avoid starting if [isCurrent] is false. */
    fun postFormWhileCurrent(
        url: String,
        fields: Map<String, String>,
        isCurrent: () -> Boolean
    ): Result? = if (isCurrent()) postForm(url, fields) else null

    /** Optional session-fenced JSON POST; implementations should avoid starting if [isCurrent] is false. */
    fun postJsonWhileCurrent(
        url: String,
        headers: Map<String, String>,
        body: String,
        isCurrent: () -> Boolean
    ): Result? = if (isCurrent()) postJson(url, headers, body) else null

    /** Cancel active requests owned by this transport instance; test fakes may safely no-op. */
    fun cancelActiveRequests() {}

    fun postForm(url: String, fields: Map<String, String>): Result?

    fun postJson(url: String, headers: Map<String, String>, body: String): Result?
}

/**
 * Production transport: plain HttpURLConnection (no new Gradle deps —
 * dependency-free by design so the chat stack needs no SDK bumps).
 * TLS-only (http:// refused), bounded bodies, conservative timeouts.
 */
internal class UrlConnectionTransport(
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 20_000,
    // Explicit test seam. Production call sites never opt into cleartext.
    private val allowLoopbackForTests: Boolean = false
) : HttpTransport {
    private val cancellationGeneration = java.util.concurrent.atomic.AtomicLong(0L)
    private val activeConnections = java.util.concurrent.ConcurrentHashMap.newKeySet<java.net.HttpURLConnection>()

    override fun wallMs(): Long = System.currentTimeMillis()

    override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? =
        exchange(url, "GET", headers, null)

    override fun getWhileCurrent(
        url: String,
        headers: Map<String, String>,
        isCurrent: () -> Boolean
    ): HttpTransport.Result? = exchange(url, "GET", headers, null, isCurrent)

    override fun getWhileCurrent(
        url: String,
        headers: Map<String, String>,
        isCurrent: () -> Boolean,
        onAttemptStarted: () -> Unit
    ): HttpTransport.Result? = exchange(url, "GET", headers, null, isCurrent, onAttemptStarted)

    override fun cancelActiveRequests() {
        cancellationGeneration.incrementAndGet()
        for (connection in activeConnections) {
            try { connection.disconnect() } catch (_: Exception) { }
        }
    }

    override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? =
        postFormWithFence(url, fields) { true }

    override fun postFormWhileCurrent(
        url: String,
        fields: Map<String, String>,
        isCurrent: () -> Boolean
    ): HttpTransport.Result? = postFormWithFence(url, fields, isCurrent)

    private fun postFormWithFence(
        url: String,
        fields: Map<String, String>,
        isCurrent: () -> Boolean
    ): HttpTransport.Result? {
        val body = fields.entries.joinToString("&") { (key, value) ->
            YouTubeChatApi.urlEncode(key) + "=" + YouTubeChatApi.urlEncode(value)
        }
        return exchange(
            url, "POST",
            mapOf("Content-Type" to "application/x-www-form-urlencoded"),
            body.toByteArray(Charsets.UTF_8),
            isCurrent
        )
    }

    override fun postJson(
        url: String,
        headers: Map<String, String>,
        body: String
    ): HttpTransport.Result? = postJsonWithFence(url, headers, body) { true }

    override fun postJsonWhileCurrent(
        url: String,
        headers: Map<String, String>,
        body: String,
        isCurrent: () -> Boolean
    ): HttpTransport.Result? = postJsonWithFence(url, headers, body, isCurrent)

    private fun postJsonWithFence(
        url: String,
        headers: Map<String, String>,
        body: String,
        isCurrent: () -> Boolean
    ): HttpTransport.Result? {
        val merged = headers.toMutableMap()
        merged["Content-Type"] = "application/json; charset=UTF-8"
        return exchange(url, "POST", merged, body.toByteArray(Charsets.UTF_8), isCurrent)
    }

    private fun exchange(
        url: String,
        method: String,
        headers: Map<String, String>,
        body: ByteArray?,
        isCurrent: () -> Boolean = { true },
        onAttemptStarted: () -> Unit = {}
    ): HttpTransport.Result? {
        if (!isAllowedUrl(url) || !isCurrent()) return null
        val requestGeneration = cancellationGeneration.get()
        try {
            val connection = java.net.URL(url).openConnection() as? java.net.HttpURLConnection
                ?: return null
            activeConnections.add(connection)
            var attemptStarted = false
            fun markAttemptStarted() {
                if (attemptStarted) return
                attemptStarted = true
                onAttemptStarted()
            }
            try {
                // Cancellation may race connection creation. Register first, then check both
                // the session fence and transport generation before any socket I/O.
                if (cancellationGeneration.get() != requestGeneration || !isCurrent()) return null
                connection.connectTimeout = connectTimeoutMs
                connection.readTimeout = readTimeoutMs
                connection.requestMethod = method
                connection.instanceFollowRedirects = false
                for ((key, value) in headers) connection.setRequestProperty(key, value)
                if (body != null) {
                    if (cancellationGeneration.get() != requestGeneration || !isCurrent()) return null
                    connection.doOutput = true
                    markAttemptStarted()
                    connection.outputStream.use { it.write(body) }
                }
                if (cancellationGeneration.get() != requestGeneration || !isCurrent()) return null
                if (body == null) markAttemptStarted()
                val code = connection.responseCode
                val stream = if (code in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream ?: connection.inputStream
                }
                val text = stream?.use { readCapped(it) } ?: ""
                if (cancellationGeneration.get() != requestGeneration || !isCurrent()) return null
                return HttpTransport.Result(
                    code = code,
                    body = text,
                    contentType = connection.getHeaderField("Content-Type"),
                    serverHeader = connection.getHeaderField("Server"),
                    locationHeader = connection.getHeaderField("Location")
                )
            } finally {
                activeConnections.remove(connection)
                connection.disconnect()
            }
        } catch (_: Exception) {
            return null
        }
    }

    private fun isAllowedUrl(url: String): Boolean {
        if (url.startsWith("https://")) return true
        if (!allowLoopbackForTests || !url.startsWith("http://")) return false
        // Test/mock only: allow loopback so deterministic local mock
        // servers can be used in JVM/instrumented tests. Never used by
        // production Google endpoints.
        return try {
            val host = java.net.URI(url).host?.lowercase() ?: return false
            host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "10.0.2.2"
        } catch (_: Exception) {
            false
        }
    }

    private fun readCapped(stream: java.io.InputStream): String {
        val out = StringBuilder()
        val buffer = ByteArray(8_192)
        while (out.length < MAX_BODY_CHARS) {
            val read = try {
                stream.read(buffer)
            } catch (_: Exception) {
                break
            }
            if (read <= 0) break
            val remaining = MAX_BODY_CHARS - out.length
            val chunk = String(buffer, 0, read, Charsets.UTF_8)
            out.append(if (chunk.length > remaining) chunk.take(remaining) else chunk)
        }
        return out.toString()
    }

    companion object {
        const val MAX_BODY_CHARS = 1_000_000
    }
}
