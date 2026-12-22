package com.pedro.rtmp.rtmp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RtmpEndpointPolicyTest {
    @Test fun parsesDirectRtmpSchemesAndRetainsSafeRouteComponents() {
        val plain = RtmpEndpointPolicy.parse("rtmp://LIVE.Example.com:1935/app/key?token=a%2Fb")
        assertEquals("rtmp", plain?.scheme)
        assertEquals("LIVE.Example.com", plain?.host)
        assertEquals(1935, plain?.port)
        assertEquals("/app/key", plain?.rawPath)
        assertEquals("/app/key", plain?.decodedPath)
        assertEquals("token=a%2Fb", plain?.rawQuery)
        val encoded = RtmpEndpointPolicy.parse("rtmp://stream.example.com/app/fake%20key%3F%23")
        assertEquals("/app/fake%20key%3F%23", encoded?.rawPath)
        assertEquals("/app/fake key?#", encoded?.decodedPath)
        assertFalse(plain?.isSecure ?: true)
        assertFalse(plain?.isTunneled ?: true)

        val secure = RtmpEndpointPolicy.parse("RTMPS://[2001:db8::7]:443/live/stream")
        assertEquals("rtmps", secure?.scheme)
        assertEquals("2001:db8::7", secure?.host)
        assertTrue(secure?.isSecure ?: false)
        assertEquals("[2001:db8::7]:443", secure?.rawAuthority)
    }

    @Test fun rejectsMalformedOrAmbiguousAuthoritiesAndRoutes() {
        listOf(
            "rtmp://stream.example.com",
            "rtmp://stream.example.com/",
            "rtmp:///live/key",
            "rtmp://user:secret@stream.example.com/live/key",
            "rtmp://stream.example.com/live/key#fragment",
            "rtmp://stream.example.com/live%2fkey",
            "rtmp://stream.example.com/live%5Ckey",
            "rtmp://stream.example.com/live/%2e%2e/key",
            "rtmp://stream.example.com/live//key",
            "rtmp://stream.example.com/live%00key",
            "rtmp://stream.example.com/live%C2%85key",
            "rtmp://stream.example.com:0/live/key",
            "rtmp://stream.example.com:65536/live/key",
            "rtmp://stream.example.com:/live/key",
            "rtmp://stream.example.com:port/live/key",
            "rtmp://stream.example.com/live\\key",
            "rtmp://stream example.com/live/key",
            "https://stream.example.com/live/key"
        ).forEach { value ->
            assertNull("must reject $value", RtmpEndpointPolicy.parse(value, allowTunneled = true))
        }
    }

    @Test fun tunnelSchemesAreOptInAndReconnectCannotDowngradeTls() {
        assertNull(RtmpEndpointPolicy.parse("rtmpt://stream.example.com/live/key"))
        val tunneled = RtmpEndpointPolicy.parse(
            "rtmpts://stream.example.com/live/key", allowTunneled = true
        )
        assertTrue(tunneled?.isTunneled ?: false)
        assertTrue(tunneled?.isSecure ?: false)

        assertTrue(RtmpEndpointPolicy.permitsReconnect("rtmps", "rtmpts"))
        assertFalse(RtmpEndpointPolicy.permitsReconnect("rtmps", "rtmp"))
        assertTrue(RtmpEndpointPolicy.permitsReconnect("rtmp", "rtmps"))
        assertFalse(RtmpEndpointPolicy.permitsReconnect("https", "rtmps"))
        assertFalse(RtmpEndpointPolicy.permitsReconnect(null, "rtmp"))
    }
}
