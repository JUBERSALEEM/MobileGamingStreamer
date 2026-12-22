package com.pedro.rtmp.rtmp

import java.net.URI
import java.util.Locale

/**
 * Shared, side-effect-free RTMP endpoint parsing used by the app's input gate
 * and the production transport immediately before protocol selection.
 *
 * The stream name/key remains part of the path and is never returned in an
 * error or diagnostic. RTMP(S) query strings are retained because some custom
 * ingest services use them; fragments and URL user-info are rejected because
 * they are not part of a safe publisher endpoint.
 */
object RtmpEndpointPolicy {
    class Endpoint internal constructor(
        internal val normalizedUrl: String,
        val scheme: String,
        /** Host without IPv6 brackets, suitable for DNS/socket APIs. */
        val host: String,
        val port: Int?,
        val rawAuthority: String,
        val rawPath: String,
        /** URI-decoded path for comparison only; encoded route separators are rejected. */
        val decodedPath: String,
        val rawQuery: String?
    ) {
        val isSecure: Boolean get() = scheme == "rtmps" || scheme == "rtmpts"
        val isTunneled: Boolean get() = scheme == "rtmpt" || scheme == "rtmpts"
    }

    private val directSchemes = setOf("rtmp", "rtmps")
    private val allSchemes = directSchemes + setOf("rtmpt", "rtmpts")
    private val encodedSeparator = Regex("(?i)%(?:2f|5c)")
    private val encodedDot = Regex("(?i)%2e")
    private val encodedControl = Regex("(?i)%(?:0[0-9a-f]|1[0-9a-f]|7f)")

    /** Parse a complete server/publish endpoint. Tunnel schemes are opt-in. */
    fun parse(value: String?, allowTunneled: Boolean = false): Endpoint? {
        val raw = value?.trim().orEmpty()
        if (raw.isEmpty() || raw.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7f } || '\\' in raw) {
            return null
        }
        val uri = try {
            URI(raw)
        } catch (_: Exception) {
            return null
        }
        if (!uri.isAbsolute || uri.isOpaque || uri.rawUserInfo != null || uri.rawFragment != null) return null

        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        val allowedSchemes = if (allowTunneled) allSchemes else directSchemes
        if (scheme !in allowedSchemes) return null
        val host = uri.host?.removeSurrounding("[", "]")?.takeIf { it.isNotBlank() } ?: return null
        val authority = uri.rawAuthority?.takeIf { it.isNotBlank() } ?: return null
        val port = uri.port.takeIf { it >= 0 }
        if (port != null && port !in 1..65_535) return null
        if (!hasValidPortSyntax(authority, uri.host, port)) return null

        val path = uri.rawPath.orEmpty()
        val decodedPath = uri.path.orEmpty()
        // UrlParser requires an RTMP application path. Reject ambiguous encoded
        // separators and dot-segments before the library interprets the route.
        if (path.isEmpty() || !path.startsWith('/') || path.trim('/').isEmpty() ||
            path.contains("//") || encodedSeparator.containsMatchIn(path) || encodedControl.containsMatchIn(path) ||
            decodedPath.any { it.code in 0x00..0x1f || it.code in 0x7f..0x9f }) {
            return null
        }
        if (path.split('/').any { segment ->
                val dotSafe = encodedDot.replace(segment, ".")
                dotSafe == "." || dotSafe == ".."
            }) return null

        val normalized = buildString(raw.length) {
            append(scheme)
            append("://")
            append(authority)
            append(path)
            uri.rawQuery?.let { append('?'); append(it) }
        }
        return Endpoint(normalized, scheme, host, port, authority, path, decodedPath, uri.rawQuery)
    }

    /** A secure endpoint may be retried only on another secure RTMP(S) scheme. */
    fun permitsReconnect(originalScheme: String?, candidateScheme: String?): Boolean {
        val original = originalScheme?.lowercase(Locale.ROOT) ?: return false
        val candidate = candidateScheme?.lowercase(Locale.ROOT) ?: return false
        if (original !in allSchemes || candidate !in allSchemes) return false
        return !original.endsWith('s') || candidate.endsWith('s')
    }

    private fun hasValidPortSyntax(authority: String, uriHost: String, port: Int?): Boolean {
        val rawHostAndPort = authority.substringAfterLast('@') // user-info is rejected above.
        val suffix = if (uriHost.startsWith("[")) {
            val end = rawHostAndPort.indexOf(']')
            if (end < 0) return false
            rawHostAndPort.substring(end + 1)
        } else {
            val colon = rawHostAndPort.lastIndexOf(':')
            if (colon < 0) return port == null
            if (rawHostAndPort.indexOf(':') != colon) return false
            rawHostAndPort.substring(colon)
        }
        if (suffix.isEmpty()) return port == null
        if (!suffix.startsWith(':')) return false
        val digits = suffix.drop(1)
        if (digits.isEmpty() || digits.any { !it.isDigit() }) return false
        val explicit = digits.toIntOrNull() ?: return false
        return explicit in 1..65_535 && port == explicit
    }
}
