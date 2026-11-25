package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BroadcastMetadataTest {
    @Test fun defaultMetadataIsValid() {
        assertNull(BroadcastMetadata.validate(BroadcastMetadata()))
        assertTrue(BroadcastMetadata().valid)
    }

    @Test fun blankTitleIsRejected() {
        assertNotNull(BroadcastMetadata.validate(BroadcastMetadata(title = "")))
        assertNotNull(BroadcastMetadata.validate(BroadcastMetadata(title = "   ")))
    }

    @Test fun overlongFieldsAreRejected() {
        assertNotNull(
            BroadcastMetadata.validate(
                BroadcastMetadata(title = "x".repeat(BroadcastMetadata.MAX_TITLE + 1))
            )
        )
        assertNotNull(
            BroadcastMetadata.validate(
                BroadcastMetadata(description = "x".repeat(BroadcastMetadata.MAX_DESCRIPTION + 1))
            )
        )
    }

    @Test fun badPrivacyIsRejected() {
        assertNotNull(BroadcastMetadata.validate(BroadcastMetadata(privacy = "friends")))
        assertNull(BroadcastMetadata.validate(BroadcastMetadata(privacy = "public")))
        assertNull(BroadcastMetadata.validate(BroadcastMetadata(privacy = "unlisted")))
        assertNull(BroadcastMetadata.validate(BroadcastMetadata(privacy = "private")))
    }

    @Test fun capTruncatesToLimit() {
        assertEquals("abc", BroadcastMetadata.cap("abcdef", 3))
        assertEquals("ab", BroadcastMetadata.cap("ab", 5))
    }

    @Test fun codecRoundTripsMetadataAndPresets() {
        val meta = BroadcastMetadata(
            title = "BGMI Live — Up17 Gaming",
            description = "Line one\nLine two\tTabbed",
            tags = "bgmi,pubg",
            category = "Gaming",
            gameName = "BGMI",
            thumbnailRef = "thumb-1",
            privacy = "public"
        )
        val presets = listOf(
            MetadataPreset("p1", "Morning", meta.copy(title = "Morning stream")),
            MetadataPreset("p2", "Night", meta.copy(title = "Night stream"))
        )
        val (decodedMeta, decodedPresets) = BroadcastMetadataCodec.decode(
            BroadcastMetadataCodec.encode(meta, presets)
        )
        assertEquals(meta, decodedMeta)
        assertEquals(presets, decodedPresets)
    }

    @Test fun codecToleratesGarbage() {
        val (meta, presets) = BroadcastMetadataCodec.decode("not-a-codec")
        assertEquals(BroadcastMetadata(), meta)
        assertTrue(presets.isEmpty())
        val (meta2, presets2) = BroadcastMetadataCodec.decode(null)
        assertEquals(BroadcastMetadata(), meta2)
        assertTrue(presets2.isEmpty())
    }

    @Test fun codecDropsMalformedLines() {
        val raw = "v1\nmeta\tOnly\tTwo\npreset\t\t\t\t\n"
        val (meta, presets) = BroadcastMetadataCodec.decode(raw)
        assertEquals(BroadcastMetadata(), meta)
        assertTrue(presets.isEmpty())
    }
}
