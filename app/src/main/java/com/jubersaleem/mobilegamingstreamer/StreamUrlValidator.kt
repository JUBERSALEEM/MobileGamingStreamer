package com.jubersaleem.mobilegamingstreamer

import com.pedro.rtmp.rtmp.RtmpEndpointPolicy

/** Strict, side-effect-free validation for an RTMP server URL entered by the user. */
internal object StreamUrlValidator {
    fun isValidRtmpServerUrl(value: String): Boolean = parseRtmpServerUrl(value) != null

    /** The same parser/route rules used by the RTMP transport before it opens a socket. */
    internal fun parseRtmpServerUrl(value: String): RtmpEndpointPolicy.Endpoint? =
        RtmpEndpointPolicy.parse(value, allowTunneled = false)

    /**
     * Build a complete publish URL without allowing a key to change the route,
     * query, or fragment. Existing custom query parameters stay after the key.
     * Keys are encoded as a single RFC 3986 path segment.
     */
    fun publishUrl(serverUrl: String, streamKey: String): String? {
        val endpoint = parseRtmpServerUrl(serverUrl) ?: return null
        val key = streamKey.trim()
        if (key.isEmpty() || key == "." || key == ".." ||
            key.any { it == '/' || it == '\\' || it.code < 0x20 || it.code in 0x7f..0x9f }) return null
        val path = endpoint.rawPath.trimEnd('/')
        val query = endpoint.rawQuery?.let { "?$it" }.orEmpty()
        return "${endpoint.scheme}://${endpoint.rawAuthority}$path/${encodePathSegment(key)}$query"
    }

    private fun encodePathSegment(value: String): String {
        val hex = "0123456789ABCDEF"
        val out = StringBuilder(value.length)
        for (byte in value.toByteArray(Charsets.UTF_8)) {
            val code = byte.toInt() and 0xff
            val c = code.toChar()
            val allowed = code in 'a'.code..'z'.code || code in 'A'.code..'Z'.code ||
                code in '0'.code..'9'.code || c in "-._~!$&'()*+,;=:@"
            if (allowed) {
                out.append(c)
            } else {
                out.append('%').append(hex[code ushr 4]).append(hex[code and 0x0f])
            }
        }
        return out.toString()
    }
}
