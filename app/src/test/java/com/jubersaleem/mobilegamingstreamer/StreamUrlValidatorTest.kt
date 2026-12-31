package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamUrlValidatorTest {
    @Test fun acceptsRtmpAndRtmpsEndpoints() {
        assertTrue(StreamUrlValidator.isValidRtmpServerUrl("rtmp://a.rtmp.youtube.com/live2"))
        assertTrue(StreamUrlValidator.isValidRtmpServerUrl("rtmps://live.example.com:443/app/stream"))
        assertTrue(StreamUrlValidator.isValidRtmpServerUrl(" RTMP://stream.example.com/live "))
    }

    @Test fun rejectsUnsupportedOrMissingSchemes() {
        assertFalse(StreamUrlValidator.isValidRtmpServerUrl("https://stream.example.com/live"))
        assertFalse(StreamUrlValidator.isValidRtmpServerUrl("stream.example.com/live"))
        assertFalse(StreamUrlValidator.isValidRtmpServerUrl("ftp://stream.example.com/live"))
    }

    @Test fun rejectsMissingHostAndMalformedInput() {
        assertFalse(StreamUrlValidator.isValidRtmpServerUrl("rtmp:///live"))
        assertFalse(StreamUrlValidator.isValidRtmpServerUrl("rtmps://"))
        assertFalse(StreamUrlValidator.isValidRtmpServerUrl("rtmp://stream example.com/live"))
        assertFalse(StreamUrlValidator.isValidRtmpServerUrl(""))
        assertFalse(StreamUrlValidator.isValidRtmpServerUrl("   "))
    }

    @Test fun rejectsEmbeddedCredentials() {
        assertFalse(StreamUrlValidator.isValidRtmpServerUrl("rtmp://user:password@stream.example.com/live"))
    }

    @Test fun publishUrlAppendsOneEncodedKeySegmentBeforeExistingQuery() {
        assertEquals(
            "rtmps://Ingest.Example.com/app/My%20Key%3F%23?auth=a%2Fb",
            StreamUrlValidator.publishUrl(
                " RTMPS://Ingest.Example.com/app/?auth=a%2Fb ",
                " My Key?# "
            )
        )
        assertEquals(
            "rtmp://ingest.example.com/live/key%252Fpart",
            StreamUrlValidator.publishUrl("rtmp://ingest.example.com/live", "key%2Fpart")
        )
    }

    @Test fun publishUrlRejectsPathTraversalAndSeparatorKeys() {
        assertNull(StreamUrlValidator.publishUrl("rtmp://ingest.example.com/live", "."))
        assertNull(StreamUrlValidator.publishUrl("rtmp://ingest.example.com/live", ".."))
        assertNull(StreamUrlValidator.publishUrl("rtmp://ingest.example.com/live", "folder/key"))
        assertNull(StreamUrlValidator.publishUrl("rtmp://ingest.example.com/live", "folder\\\\key"))
        assertNull(StreamUrlValidator.publishUrl("rtmp://ingest.example.com/live", "bad\u0000key"))
        assertNull(StreamUrlValidator.publishUrl("rtmp://ingest.example.com/live", "bad\u0085key"))
        assertNull(StreamUrlValidator.publishUrl("rtmp://ingest.example.com/live#fragment", "key"))
    }

    @Test fun parserAndHostValidatorRejectAmbiguousEscapedRoutes() {
        assertFalse(StreamUrlValidator.isValidRtmpServerUrl("rtmp://ingest.example.com/live%2fother"))
        assertFalse(StreamUrlValidator.isValidRtmpServerUrl("rtmp://ingest.example.com/live//other"))
        assertFalse(StreamUrlValidator.isValidRtmpServerUrl("rtmp://ingest.example.com/live/%2e%2e"))
    }
}
