package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.*
import org.junit.Assert.*
import org.junit.Test

class AuthorizedYouTubeTransportTest {
    private class Tokens : YouTubeTokenSupplier {
        var drops = 0
        var grants = 0
        override fun dropCached(accessToken: String) { drops++ }
        override fun authorizeSilently(): SilentAuth { grants++; return SilentAuth.Granted("fresh") }
    }
    private class Wire(val codes: MutableList<Int?>) : HttpTransport {
        val headers = mutableListOf<Map<String, String>>()
        val bodies = mutableListOf<String>()
        override fun wallMs() = 0L
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? {
            this.headers += headers
            return codes.removeAt(0)?.let { HttpTransport.Result(it, "{}") }
        }
        override fun postJson(url: String, headers: Map<String, String>, body: String): HttpTransport.Result? {
            bodies += body
            return get(url, headers)
        }
        override fun postForm(url: String, fields: Map<String, String>) = error("not used")
    }
    @Test fun refreshesOnlyOnceAndReplacesStaleHeaderOnFollowingCalls() {
        val wire = Wire(mutableListOf(401, 200, 200)); val tokens = Tokens()
        val transport = AuthorizedYouTubeTransport(wire, "old", tokens)
        assertEquals(200, transport.get("https://example.test", mapOf("Authorization" to "Bearer old"))?.code)
        transport.get("https://example.test", mapOf("Authorization" to "Bearer old"))
        assertEquals(listOf("Bearer old", "Bearer fresh", "Bearer fresh"), wire.headers.map { it["Authorization"] })
        assertEquals(1, tokens.drops); assertEquals(1, tokens.grants)
    }
    @Test fun neverRetriesAmbiguousMutatingTimeoutOrQuotaError() {
        for (code in listOf(null, 403, 500)) {
            val wire = Wire(mutableListOf(code)); val tokens = Tokens()
            AuthorizedYouTubeTransport(wire, "old", tokens).postJson("https://example.test", emptyMap(), "payload")
            assertEquals(1, wire.headers.size); assertEquals(0, tokens.grants)
        }
    }
    @Test fun aSecond401DoesNotLoopOrDuplicateMutationBody() {
        val wire = Wire(mutableListOf(401, 401)); val tokens = Tokens()
        assertEquals(401, AuthorizedYouTubeTransport(wire, "old", tokens).postJson("https://example.test", emptyMap(), "payload")?.code)
        assertEquals(listOf("payload", "payload"), wire.bodies)
        assertEquals(1, tokens.grants)
    }
    @Test fun refreshRetryRespectsQuotaReservation() {
        val wire = Wire(mutableListOf(401)); val tokens = Tokens()
        val transport = AuthorizedYouTubeTransport(wire, "old", tokens, reserveRetry = { false })
        assertEquals(401, transport.get("https://example.test", emptyMap())?.code)
        assertEquals(1, wire.headers.size)
    }

}
