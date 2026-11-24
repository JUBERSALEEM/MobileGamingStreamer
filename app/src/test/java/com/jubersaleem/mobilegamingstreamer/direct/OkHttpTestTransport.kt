package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.HttpTransport
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Test-only HttpTransport backed by OkHttp. Bypasses Robolectric's
 * HttpURLConnection shadowing so tests can hit local MockWebServer.
 * Never used in production.
 */
class OkHttpTestTransport : HttpTransport {
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    override fun wallMs(): Long = System.currentTimeMillis()

    override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? = try {
        val req = Request.Builder().url(url).apply { headers.forEach { (k, v) -> addHeader(k, v) } }.build()
        client.newCall(req).execute().use { resp ->
            HttpTransport.Result(resp.code, resp.body?.string() ?: "")
        }
    } catch (_: Exception) { null }

    override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? = try {
        val body = fields.entries.joinToString("&") { (k, v) ->
            java.net.URLEncoder.encode(k, "UTF-8") + "=" + java.net.URLEncoder.encode(v, "UTF-8")
        }.toRequestBody("application/x-www-form-urlencoded".toMediaType())
        val req = Request.Builder().url(url).post(body).build()
        client.newCall(req).execute().use { resp ->
            HttpTransport.Result(resp.code, resp.body?.string() ?: "")
        }
    } catch (_: Exception) { null }

    override fun postJson(url: String, headers: Map<String, String>, body: String): HttpTransport.Result? = try {
        val reqBody = body.toRequestBody("application/json; charset=utf-8".toMediaType())
        val req = Request.Builder().url(url).post(reqBody).apply {
            headers.forEach { (k, v) -> addHeader(k, v) }
        }.build()
        client.newCall(req).execute().use { resp ->
            HttpTransport.Result(resp.code, resp.body?.string() ?: "")
        }
    } catch (_: Exception) { null }
}
