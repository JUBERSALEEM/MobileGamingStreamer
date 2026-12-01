package com.jubersaleem.mobilegamingstreamer.destinations

import com.jubersaleem.mobilegamingstreamer.ManualRtmpStatus
import com.jubersaleem.mobilegamingstreamer.StreamDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Part A/E destination-model pins: multi-destination CRUD, tolerant
 * persistence, multi-select gating, legacy migration, and the key-free
 * guarantee (records never carry stream keys).
 */
class CustomDestinationsTest {
    private fun dest(
        id: String = "d1",
        name: String = "Twitch",
        server: String = "rtmp://live.example/app"
    ) = CustomRtmpDestination(id = id, name = name, serverUrl = server)

    @Test fun nameValidation() {
        assertFalse(CustomDestinationPolicy.isValidName(""))
        assertFalse(CustomDestinationPolicy.isValidName("   "))
        assertFalse(CustomDestinationPolicy.isValidName("x".repeat(49)))
        assertTrue(CustomDestinationPolicy.isValidName("Twitch"))
        assertTrue(CustomDestinationPolicy.isValidName("x".repeat(48)))
    }

    @Test fun statusMirrorsManualGate() {
        assertEquals(
            ManualRtmpStatus.CONFIGURED,
            CustomDestinationPolicy.statusOf(dest(), hasKey = true)
        )
        assertEquals(
            ManualRtmpStatus.MISSING_KEY,
            CustomDestinationPolicy.statusOf(dest(), hasKey = false)
        )
        assertEquals(
            ManualRtmpStatus.INVALID_SERVER,
            CustomDestinationPolicy.statusOf(dest(server = "http://x"), hasKey = true)
        )
        assertEquals(
            ManualRtmpStatus.MISSING_SERVER,
            CustomDestinationPolicy.statusOf(dest(server = "  "), hasKey = true)
        )
    }

    @Test fun upsertReplacesSameIdAndAppendsNew() {
        val first = dest(id = "a")
        val second = dest(id = "b")
        val replaced = CustomDestinationPolicy.upsert(listOf(first, second), dest(id = "a", name = "Renamed"))
        assertEquals(2, replaced.size)
        assertEquals("Renamed", replaced[0].name)
        assertEquals("b", replaced[1].id)
        val appended = CustomDestinationPolicy.upsert(replaced, dest(id = "c"))
        assertEquals(3, appended.size)
    }

    @Test fun upsertRespectsCapAndRemoveIsStable() {
        var stored = emptyList<CustomRtmpDestination>()
        repeat(CustomDestinationPolicy.MAX_DESTINATIONS + 2) { index ->
            stored = CustomDestinationPolicy.upsert(stored, dest(id = "d$index"))
        }
        assertEquals(CustomDestinationPolicy.MAX_DESTINATIONS, stored.size)
        assertEquals(stored, CustomDestinationPolicy.remove(stored, "missing"))
        val removed = CustomDestinationPolicy.remove(stored, "d0")
        assertEquals(CustomDestinationPolicy.MAX_DESTINATIONS - 1, removed.size)
        assertTrue(removed.none { it.id == "d0" })
    }

    @Test fun legacyMigrationShapesTheDefaultRecord() {
        assertNull(CustomDestinationPolicy.migrateLegacy(null))
        assertNull(CustomDestinationPolicy.migrateLegacy("   "))
        val migrated = CustomDestinationPolicy.migrateLegacy("rtmp://a.rtmp.youtube.com/live2")!!
        assertEquals("default", migrated.id)
        assertEquals("Manual RTMP", migrated.name)
        assertEquals("rtmp://a.rtmp.youtube.com/live2", migrated.serverUrl)
    }

    @Test fun codecRoundTripsAndToleratesGarbage() {
        val stored = listOf(
            dest(id = "a", name = "A\tB", server = "rtmp://x/live"),
            dest(id = "b", name = "B", server = "rtmps://y/app")
        )
        val decoded = CustomDestinationCodec.decode(CustomDestinationCodec.encode(stored))
        assertEquals(stored.map { it.id }, decoded.map { it.id })
        assertEquals("A\tB", decoded[0].name)
        assertEquals(emptyList<CustomRtmpDestination>(), CustomDestinationCodec.decode(null))
        assertEquals(emptyList<CustomRtmpDestination>(), CustomDestinationCodec.decode(""))
        assertEquals(emptyList<CustomRtmpDestination>(), CustomDestinationCodec.decode("v9\njunk"))
        // A corrupt line drops; the valid sibling survives.
        val mixed = "v1\nbroken-line\n" + CustomDestinationCodec.encode(listOf(dest())).lines().drop(1).joinToString("\n")
        assertEquals(1, CustomDestinationCodec.decode(mixed).size)
    }

    @Test fun selectionCodecRoundTrips() {
        val selection = LiveSelection(youtube = true, customIds = listOf("a", "b"))
        assertEquals(selection, LiveSelectionCodec.decode(LiveSelectionCodec.encode(selection)))
        assertEquals(LiveSelection(), LiveSelectionCodec.decode(null))
        assertEquals(LiveSelection(), LiveSelectionCodec.decode("v2|1|a"))
        assertEquals(LiveSelection(), LiveSelectionCodec.decode(LiveSelectionCodec.encode(LiveSelection())))
    }

    @Test fun gateRequiresSelectionLinkAndReadyCustoms() {
        val customs = listOf(dest(id = "a"))
        assertNotNull(
            LiveSelectionPolicy.blockReason(LiveSelection(), customs, { true }, true)
        )
        assertNotNull(
            "YouTube needs a linked account",
            LiveSelectionPolicy.blockReason(LiveSelection(youtube = true), customs, { true }, false)
        )
        assertNull(
            LiveSelectionPolicy.blockReason(LiveSelection(youtube = true), customs, { true }, true)
        )
        assertNotNull(
            "missing key blocks",
            LiveSelectionPolicy.blockReason(LiveSelection(customIds = listOf("a")), customs, { false }, false)
        )
        assertNull(
            "manual works without Google",
            LiveSelectionPolicy.blockReason(LiveSelection(customIds = listOf("a")), customs, { true }, false)
        )
        assertNotNull(
            "unknown ids block loudly",
            LiveSelectionPolicy.blockReason(LiveSelection(customIds = listOf("gone")), customs, { true }, false)
        )
    }

    @Test fun orderedOutputsPutsYouTubeFirst() {
        val customs = listOf(dest(id = "a", name = "A"), dest(id = "b", name = "B"))
        val outputs = LiveSelectionPolicy.orderedOutputs(
            LiveSelection(youtube = true, customIds = listOf("b", "a", "gone")), customs
        )
        assertEquals(3, outputs.size)
        assertTrue(outputs[0].isYouTube)
        assertEquals("youtube", outputs[0].id)
        assertEquals("B", outputs[1].label)
        assertEquals("A", outputs[2].label)
    }

    @Test fun legacyMappingRoundTrips() {
        assertEquals(
            LiveSelection(youtube = true, customIds = listOf("default")),
            LiveSelectionPolicy.fromLegacy(StreamDestination.DUAL, "default")
        )
        assertEquals(
            LiveSelection(customIds = listOf("default")),
            LiveSelectionPolicy.fromLegacy(StreamDestination.MANUAL_RTMP, "default")
        )
        assertEquals(LiveSelection(), LiveSelectionPolicy.fromLegacy(StreamDestination.NONE, "default"))
        assertEquals(
            StreamDestination.DUAL,
            LiveSelectionPolicy.toLegacy(LiveSelection(youtube = true, customIds = listOf("a")))
        )
        assertEquals(
            StreamDestination.MANUAL_RTMP,
            LiveSelectionPolicy.toLegacy(LiveSelection(customIds = listOf("a")))
        )
        assertEquals(StreamDestination.YOUTUBE, LiveSelectionPolicy.toLegacy(LiveSelection(youtube = true)))
        assertEquals(StreamDestination.NONE, LiveSelectionPolicy.toLegacy(LiveSelection()))
    }

    @Test fun recordsNeverCarryKeys() {
        val encoded = CustomDestinationCodec.encode(listOf(dest())) +
            LiveSelectionCodec.encode(LiveSelection(youtube = true, customIds = listOf("a")))
        assertFalse(encoded.contains("key-", ignoreCase = true))
        assertFalse(dest().toString().contains("streamKey"))
    }

    @Test fun idGenerationIsStableForFixedInputs() {
        val first = CustomDestinationPolicy.newId(1_000L, 42)
        val second = CustomDestinationPolicy.newId(1_000L, 42)
        assertEquals(first, second)
        assertTrue(first.startsWith("d"))
    }


    // Manual RTMP without a saved record: GO LIVE must still send the leg.
    @Test fun unsavedManualServerBuildsTheLegFromTheLiveField() {
        val live = CustomDestinationPolicy.withLiveManual(emptyList(), "  rtmp://live.example/app  ")
        assertEquals(1, live.size)
        assertEquals("default", live[0].id)
        assertEquals("rtmp://live.example/app", live[0].serverUrl)

        val outputs = LiveSelectionPolicy.orderedOutputs(
            LiveSelection(customIds = listOf("default")), live
        )
        assertEquals(listOf("default"), outputs.map { it.id })
        assertFalse(outputs.single().isYouTube)
    }

    @Test fun storedManualRecordIsNeverDuplicatedOrReplaced() {
        val stored = listOf(CustomRtmpDestination("default", "Manual RTMP", "rtmp://saved.example/app"))
        val merged = CustomDestinationPolicy.withLiveManual(stored, "rtmp://typed.example/app")
        assertEquals(stored, merged)
    }

    @Test fun invalidLiveServerAddsNothing() {
        assertTrue(CustomDestinationPolicy.withLiveManual(emptyList(), "").isEmpty())
        assertTrue(CustomDestinationPolicy.withLiveManual(emptyList(), "https://live.example/app").isEmpty())
        assertTrue(CustomDestinationPolicy.withLiveManual(emptyList(), "rtmp:/bad").isEmpty())
        assertTrue(CustomDestinationPolicy.withLiveManual(emptyList(), null).isEmpty())
    }

    @Test fun liveManualLegSitsBesideOtherCustomOutputs() {
        val stored = listOf(dest(id = "d1", server = "rtmp://twitch.example/app"))
        val live = CustomDestinationPolicy.withLiveManual(stored, "rtmp://live.example/app")
        val outputs = LiveSelectionPolicy.orderedOutputs(
            LiveSelection(customIds = listOf("d1", "default")), live
        )
        assertEquals(listOf("d1", "default"), outputs.map { it.id })
    }
}
