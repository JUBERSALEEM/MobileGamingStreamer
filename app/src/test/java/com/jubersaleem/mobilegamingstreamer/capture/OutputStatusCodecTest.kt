package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.RtmpProviderIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputStatusCodecTest {
    @Test
    fun boundedStatusRowsRoundTripWithProviderIdentityAndNoEndpointSecrets() {
        val rows = listOf(
            OutputAggregate.OutputStatus(
                label = "YouTube",
                state = OutputAggregate.OutputState.LIVE,
                bitrateBps = 4_000_000L,
                providerIdentity = RtmpProviderIdentity.YOUTUBE
            ),
            OutputAggregate.OutputStatus(
                label = "Custom destination",
                state = OutputAggregate.OutputState.FAILED,
                detail = "connect failed at rtmp://ingest.example.test/live/private-key",
                providerIdentity = RtmpProviderIdentity.GENERIC_RTMP
            )
        )

        val encoded = OutputStatusCodec.encode(rows)!!
        val decoded = OutputStatusCodec.decode(encoded)!!

        assertEquals(rows[0].providerIdentity, decoded[0].providerIdentity)
        assertEquals(rows[1].providerIdentity, decoded[1].providerIdentity)
        assertFalse(encoded.contains("rtmp://"))
        assertFalse(encoded.contains("private-key"))
        assertTrue(OutputStatusCodec.displayLine(encoded).contains("<url-redacted>"))
    }

    @Test
    fun oversizedRowCountsAndTruncatedPayloadsAreRejectedAsWholeRecords() {
        val row = OutputAggregate.OutputStatus("A", OutputAggregate.OutputState.CONNECTING)
        assertNull(OutputStatusCodec.encode(List(OutputStatusCodec.MAX_ROWS + 1) { row }))

        val encoded = OutputStatusCodec.encode(listOf(row))!!
        assertNull(OutputStatusCodec.decode(encoded.dropLast(1)))
        assertNull(OutputStatusCodec.decode(encoded + "x"))
        assertNull(OutputStatusCodec.decode("x".repeat(OutputStatusCodec.MAX_ENCODED_CHARS + 1)))
    }

    @Test
    fun aggregateLimitsRowsAndKeepsAVisibleOmissionRecord() {
        val primary = OutputAggregate.OutputStatus("Primary", OutputAggregate.OutputState.LIVE,
            providerIdentity = RtmpProviderIdentity.KICK)
        val extras = (1..15).map { index ->
            OutputAggregate.OutputStatus("Output $index", OutputAggregate.OutputState.CONNECTING,
                providerIdentity = if (index == 1) RtmpProviderIdentity.TWITCH else RtmpProviderIdentity.GENERIC_RTMP)
        }

        val aggregate = OutputAggregate.combineAll(primary, extras)
        val decoded = OutputStatusCodec.decode(aggregate.outputsCodec)!!

        assertEquals(OutputStatusCodec.MAX_ROWS, decoded.size)
        assertEquals(RtmpProviderIdentity.KICK, decoded.first().providerIdentity)
        assertEquals(RtmpProviderIdentity.TWITCH, decoded[1].providerIdentity)
        assertEquals("Additional outputs", decoded.last().label)
        assertTrue(decoded.last().detail.contains("omitted"))
        assertTrue(aggregate.outputsLine.length <= OutputStatusCodec.MAX_DISPLAY_LINE_CHARS)
    }

    @Test
    fun displayFallbackIsSanitizedAndBounded() {
        val raw = "Manual live at rtmp://ingest.example.test/live/stream-key"
        val result = OutputStatusCodec.displayLine(null, raw)
        assertFalse(result.contains("stream-key"))
        assertTrue(result.contains("<url-redacted>"))
        assertTrue(OutputStatusCodec.displayLine("invalid-wire", raw).isEmpty())
    }
}
