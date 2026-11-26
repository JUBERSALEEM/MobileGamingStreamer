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

    fun postForm(url: String, fields: Map<String, String>): Result?

    fun postJson(url: String, headers: Map<String, String>, body: String): Result?

    /**
     * JSON PUT (videos.update metadata). Default null so existing fakes
     * stay valid: an implementation that cannot PUT simply reports a
     * transport failure and the caller treats it as best-effort.
     */
    fun putJson(url: String, headers: Map<String, String>, body: String): Result? = null

    /**
     * Raw binary POST with an explicit content type (thumbnails.set
     * media upload). Default null for the same reason as [putJson].
     */
    fun postRaw(
        url: String,
        headers: Map<String, String>,
        contentType: String,
        body: ByteArray
    ): Result? = null
}

/**
 * Production transport: plain HttpURLConnection (no new Gradle deps —
 * dependency-free by design so the chat stack needs no SDK bumps).
 * TLS-only (http:// refused), bounded bodies, conservative timeouts.
 */
internal class UrlConnectionTransport(
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 20_000
) : HttpTransport {
    override fun wallMs(): Long = System.currentTimeMillis()

    override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? =
        exchange(url, "GET", headers, null)

    override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? {
        val body = fields.entries.joinToString("&") { (key, value) ->
            YouTubeChatApi.urlEncode(key) + "=" + YouTubeChatApi.urlEncode(value)
        }
        return exchange(
            url, "POST",
            mapOf("Content-Type" to "application/x-www-form-urlencoded"),
            body.toByteArray(Charsets.UTF_8)
        )
    }

    override fun postJson(
        url: String,
        headers: Map<String, String>,
        body: String
    ): HttpTransport.Result? {
        val merged = headers.toMutableMap()
        merged["Content-Type"] = "application/json; charset=UTF-8"
        return exchange(url, "POST", merged, body.toByteArray(Charsets.UTF_8))
    }

    override fun putJson(
        url: String,
        headers: Map<String, String>,
        body: String
    ): HttpTransport.Result? {
        val merged = headers.toMutableMap()
        merged["Content-Type"] = "application/json; charset=UTF-8"
        return exchange(url, "PUT", merged, body.toByteArray(Charsets.UTF_8))
    }

    override fun postRaw(
        url: String,
        headers: Map<String, String>,
        contentType: String,
        body: ByteArray
    ): HttpTransport.Result? {
        val merged = headers.toMutableMap()
        merged["Content-Type"] = contentType
        return exchange(url, "POST", merged, body)
    }

    private fun exchange(
        url: String,
        method: String,
        headers: Map<String, String>,
        body: ByteArray?
    ): HttpTransport.Result? {
        if (!isAllowedUrl(url)) return null
        try {
            val connection = java.net.URL(url).openConnection() as? java.net.HttpURLConnection
                ?: return null
            try {
                connection.connectTimeout = connectTimeoutMs
                connection.readTimeout = readTimeoutMs
                connection.requestMethod = method
                connection.instanceFollowRedirects = false
                for ((key, value) in headers) connection.setRequestProperty(key, value)
                if (body != null) {
                    connection.doOutput = true
                    connection.outputStream.use { it.write(body) }
                }
                val code = connection.responseCode
                val stream = if (code in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream ?: connection.inputStream
                }
                val text = stream?.use { readCapped(it) } ?: ""
                return HttpTransport.Result(
                    code = code,
                    body = text,
                    contentType = connection.getHeaderField("Content-Type"),
                    serverHeader = connection.getHeaderField("Server"),
                    locationHeader = connection.getHeaderField("Location")
                )
            } finally {
                connection.disconnect()
            }
        } catch (_: Exception) {
            return null
        }
    }

    private fun isAllowedUrl(url: String): Boolean {
        if (url.startsWith("https://")) return true
        if (!url.startsWith("http://")) return false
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
