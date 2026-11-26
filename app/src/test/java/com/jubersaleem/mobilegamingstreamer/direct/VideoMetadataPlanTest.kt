package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.BroadcastMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The professional YouTube metadata plan (device ask: tags, category,
 * game name and the thumbnail must actually reach YouTube). The whole
 * snippet must be sent on videos.update (omitted fields are cleared,
 * title/categoryId are required), a reused broadcast is never
 * rewritten, and the game name has no dedicated API field — it becomes
 * a tag plus a visible "Game:" line.
 */
class VideoMetadataPlanTest {

    private fun metadata(
        description: String = "",
        tags: String = "",
        category: String = "Gaming",
        gameName: String = ""
    ) = BroadcastMetadata(
        title = "T",
        description = description,
        tags = tags,
        category = category,
        gameName = gameName
    )

    @Test
    fun aFreshBroadcastGetsTheFullSnippet() {
        val plan = VideoMetadataPlan.snippetFor(
            metadata(description = "My stream", tags = "bgmi, gameplay", gameName = "BGMI"),
            freshBroadcast = true,
            sessionTitle = "T"
        )!!
        assertEquals("T", plan.title)
        assertTrue(plan.description.contains("My stream"))
        assertTrue(plan.description.contains("🎮 Game: BGMI"))
        assertEquals(listOf("bgmi", "gameplay", "BGMI"), plan.tags)
        assertEquals("20", plan.categoryId)
    }

    @Test
    fun aBlankDescriptionFallsBackToTheStockLine() {
        val plan = VideoMetadataPlan.snippetFor(
            metadata(), freshBroadcast = true, sessionTitle = "T"
        )!!
        assertEquals("Streamed live from Mobile Gaming Streamer.", plan.description)
    }

    @Test
    fun categoryNamesMapToYouTubeIdsAndUnknownFallsBackToGaming() {
        assertEquals("20", VideoMetadataPlan.CATEGORY_IDS["Gaming"])
        assertEquals("10", VideoMetadataPlan.CATEGORY_IDS["Music"])
        val mapped = VideoMetadataPlan.snippetFor(
            metadata(category = "Education"), freshBroadcast = true, sessionTitle = "T"
        )!!
        assertEquals("27", mapped.categoryId)
        val unmapped = VideoMetadataPlan.snippetFor(
            metadata(category = "Not a real category"), freshBroadcast = true, sessionTitle = "T"
        )!!
        assertEquals(VideoMetadataPlan.DEFAULT_CATEGORY_ID, unmapped.categoryId)
    }

    @Test
    fun aReusedBroadcastIsNeverRewritten() {
        assertNull(
            VideoMetadataPlan.snippetFor(
                metadata(description = "user text"), freshBroadcast = false, sessionTitle = "T"
            )
        )
    }

    @Test
    fun gameLineIsNeverDuplicated() {
        val first = VideoMetadataPlan.snippetFor(
            metadata(description = "x\n🎮 Game: BGMI", gameName = "BGMI"),
            freshBroadcast = true, sessionTitle = "T"
        )!!
        assertEquals(1, Regex("🎮 Game: BGMI").findAll(first.description).count())
    }

    @Test
    fun tagsParseOnCommasAndSemicolonsAndDropBlanks() {
        assertEquals(
            listOf("a", "b", "c"),
            VideoMetadataPlan.parseTags(" a ,;b,, c ")
        )
    }

    @Test
    fun aChosenThumbnailIsAlwaysSentButNeverHalfBroken() {
        assertEquals("/tmp/x.jpg", VideoMetadataPlan.thumbnailFor(
            metadata().copy(thumbnailRef = "/tmp/x.jpg"), freshBroadcast = true
        ))
        assertNull(VideoMetadataPlan.thumbnailFor(metadata(), freshBroadcast = true))
    }
}
