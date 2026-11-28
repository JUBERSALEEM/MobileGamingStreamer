package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.HttpTransport
import com.jubersaleem.mobilegamingstreamer.chat.SilentAuth
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeTokenSupplier

/** One control operation: refresh only after an explicit 401, never retry a
 * timed-out insert (which may already have created a resource). No token logging.
 * Subsequent calls use the refreshed header, not the original caller's token. */
internal class AuthorizedYouTubeTransport(
    private val delegate: HttpTransport,
    initialToken: String,
    private val tokens: YouTubeTokenSupplier,
    private val reserveRetry: () -> Boolean = { true }
) : HttpTransport {
    private var token = initialToken
    private var refreshed = false
    override fun wallMs(): Long = delegate.wallMs()
    private fun authorized(call: (Map<String, String>) -> HttpTransport.Result?, headers: Map<String, String>): HttpTransport.Result? {
        fun currentHeaders() = headers.filterKeys { !it.equals("Authorization", true) } + ("Authorization" to "Bearer $token")
        val result = call(currentHeaders())
        if (result?.code != 401 || refreshed) return result
        refreshed = true
        tokens.dropCached(token)
        val auth = tokens.authorizeSilently()
        if (auth !is SilentAuth.Granted) return result
        if (!reserveRetry()) return result
        token = auth.accessToken
        return call(currentHeaders())
    }
    override fun get(url: String, headers: Map<String, String>) = authorized({ delegate.get(url, it) }, headers)
    override fun postJson(url: String, headers: Map<String, String>, body: String) = authorized({ delegate.postJson(url, it, body) }, headers)
    override fun postForm(url: String, fields: Map<String, String>) = delegate.postForm(url, fields)
}
