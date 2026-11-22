package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * K10 import/export: envelope round-trips, strict-envelope rejection,
 * unsafe-URI stripping, id remap with ref rewrites, cap discipline
 * (existing records never evicted, overflow counted), and legacy
 * migration through the exchange path.
 */
class SceneExchangeTest {

    private fun scene(
        id: String,
        name: String,
        sourceId: String = "",
        text: String = "hello"
    ): StreamScene = StreamScene(
        id = id,
        name = name,
        layers = listOf(
            StreamSceneLayer(
                id = "layer-1",
                text = text,
                anchor = SceneOverlayAnchor.TOP_LEFT,
                zOrder = 1,
                marginPx = 8,
                maxWidthPx = 500,
                alpha = 1f,
                enabled = true,
                sourceId = sourceId
            )
        )
    )

    private fun source(id: String, name: String, uri: String? = null): StreamSceneSource =
        StreamSceneSource(
            id = id,
            name = name,
            kind = SceneLayerKind.TEXT,
            text = "payload",
            mediaUri = uri,
            implicit = false
        )

    private fun parsed(raw: String): SceneExchange.ImportPreview {
        val result = SceneExchange.previewImport(raw)
        assertTrue("expected Parsed, got $result", result is SceneExchange.ImportResult.Parsed)
        return (result as SceneExchange.ImportResult.Parsed).preview
    }

    private fun rejectedReason(raw: String?): String {
        val result = SceneExchange.previewImport(raw)
        assertTrue("expected Rejected, got $result", result is SceneExchange.ImportResult.Rejected)
        return (result as SceneExchange.ImportResult.Rejected).reason
    }

    @Test
    fun exportImportRoundTrip() {
        val scenes = listOf(scene("scene-1", "Intro", "source-9"))
        val sources = listOf(source("source-9", "Title"))
        val collections = listOf(
            StreamSceneCollection(id = "collection-1", name = "Set", sceneIds = listOf("scene-1"))
        )
        val themes = listOf(StreamSceneTheme(id = "theme-1", name = "Brand"))
        val payload = SceneExchange.exportPackage(scenes, sources, collections, themes)
        val preview = parsed(payload)
        assertEquals(listOf("scene-1"), preview.scenes.map { it.id })
        assertEquals("Intro", preview.scenes.first().name)
        assertEquals("source-9", preview.scenes.first().layers.first().sourceId)
        assertEquals(listOf("source-9"), preview.sources.map { it.id })
        assertEquals(listOf("scene-1"), preview.collections.first().sceneIds)
        assertEquals(listOf("theme-1"), preview.themes.map { it.id })
        assertEquals(0, preview.droppedBlocks)
        assertEquals(0, preview.strippedUris)
        assertTrue(preview.unknownSections.isEmpty())
    }

    @Test
    fun emptyExportPreviewsToNoRecordsRejection() {
        val payload = SceneExchange.exportPackage(emptyList(), emptyList(), emptyList(), emptyList())
        assertEquals(SceneExchange.REJECT_NO_RECORDS, rejectedReason(payload))
    }

    @Test
    fun rejections() {
        assertEquals(SceneExchange.REJECT_EMPTY, rejectedReason(null))
        assertEquals(SceneExchange.REJECT_EMPTY, rejectedReason("   "))
        assertEquals(
            SceneExchange.REJECT_NOT_EXCHANGE,
            rejectedReason("v10\nscene:x\tY\tLANDSCAPE")
        )
        assertEquals(
            SceneExchange.REJECT_NOT_EXCHANGE,
            rejectedReason("mgs-exchange:v2\n#scenes\n")
        )
        val dupe = SceneExchange.ENVELOPE_VERSION + "\n#scenes\n#scenes\n"
        assertEquals(SceneExchange.REJECT_DUPLICATE_SECTION, rejectedReason(dupe))
        val huge = SceneExchange.ENVELOPE_VERSION + "\n" + "x".repeat(SceneExchange.MAX_EXCHANGE_CHARS)
        assertEquals(SceneExchange.REJECT_TOO_LARGE, rejectedReason(huge))
    }

    @Test
    fun corruptSceneBlocksDropButValidOnesParse() {
        val good = SceneConfigCodec.encodeScene(scene("scene-1", "Good"))
        val payload = SceneExchange.ENVELOPE_VERSION + "\n#scenes\n" + good +
            "\n===\n" + "v10\nscene:broken" + "\n#sources\n" + SceneSourceRegistry.VERSION + "\n"
        val preview = parsed(payload)
        assertEquals(listOf("scene-1"), preview.scenes.map { it.id })
        assertEquals(1, preview.droppedBlocks)
    }

    @Test
    fun unknownSectionsSkippedForForwardCompatibility() {
        val good = SceneConfigCodec.encodeScene(scene("scene-1", "Good"))
        val payload = SceneExchange.ENVELOPE_VERSION + "\n#widgets\nwidget:future\n#scenes\n" + good + "\n"
        val preview = parsed(payload)
        assertEquals(listOf("scene-1"), preview.scenes.map { it.id })
        assertEquals(listOf("#widgets"), preview.unknownSections)
    }

    @Test
    fun unsafeSourceUrisStrippedAndCounted() {
        val payload = SceneExchange.exportPackage(
            listOf(scene("scene-1", "S")),
            listOf(
                source("source-1", "File", "file:///etc/passwd"),
                source("source-2", "Http", "https://evil.example/x.png"),
                source("source-3", "Content", "content://media/1")
            ),
            emptyList(),
            emptyList()
        )
        val preview = parsed(payload)
        val byId = preview.sources.associateBy { it.id }
        // file:// is store-valid (same gate as decodeLayer) and stays;
        // remote https:// is outside the allowlist and is stripped.
        assertEquals("file:///etc/passwd", byId["source-1"]!!.mediaUri)
        assertEquals(null, byId["source-2"]!!.mediaUri)
        assertEquals("content://media/1", byId["source-3"]!!.mediaUri)
        assertEquals(1, preview.strippedUris)
    }

    @Test
    fun commitRemapsEveryIdAndRewritesRefs() {
        // Imported ids deliberately collide with the current store.
        val preview = parsed(
            SceneExchange.exportPackage(
                listOf(scene("scene-1", "Intro", "source-1")),
                listOf(source("source-1", "Title")),
                listOf(
                    StreamSceneCollection(
                        id = "collection-1", name = "Set", sceneIds = listOf("scene-1")
                    )
                ),
                listOf(StreamSceneTheme(id = "theme-1", name = "Brand"))
            )
        )
        val report = SceneExchange.commit(
            preview,
            scenes = listOf(scene("scene-1", "Intro")),
            sources = listOf(source("source-1", "Title")),
            collections = listOf(
                StreamSceneCollection(id = "collection-1", name = "Set", sceneIds = listOf("scene-1"))
            ),
            themes = listOf(StreamSceneTheme(id = "theme-1", name = "Brand"))
        )
        // Existing records kept verbatim (identity-identical).
        assertEquals("scene-1", report.scenes[0].id)
        assertEquals("Intro", report.scenes[0].name)
        assertEquals("source-1", report.sources[0].id)
        // Imported records appended with fresh ids, no collisions.
        assertEquals(2, report.scenes.size)
        assertEquals(2, report.sources.size)
        assertEquals(2, report.collections.size)
        assertEquals(2, report.themes.size)
        assertEquals(
            report.scenes.map { it.id }.toSet().size,
            report.scenes.size
        )
        val importedScene = report.scenes[1]
        val importedSource = report.sources[1]
        assertTrue(importedScene.id != "scene-1")
        // Internal refs rewritten through the remap.
        assertEquals(importedSource.id, importedScene.layers.first().sourceId)
        assertEquals(listOf(importedScene.id), report.collections[1].sceneIds)
        // Names uniquified, never silently duplicated.
        assertTrue(report.scenes[1].name != "Intro")
        assertTrue(report.collections[1].name != "Set")
        assertEquals(1, report.importedScenes)
        assertEquals(0, report.droppedScenes)
    }

    @Test
    fun commitRespectsCapsAndCountsOverflow() {
        val many = (1..20).map { scene("scene-x$it", "Bulk $it") }
        val preview = parsed(SceneExchange.exportPackage(many, emptyList(), emptyList(), emptyList()))
        // Note: decodeStore itself caps at MAX_STORED_SCENES; the commit
        // cap path is exercised with a nearly-full current store.
        val current = (1..15).map { scene("scene-$it", "Kept $it") }
        val report = SceneExchange.commit(preview, current, emptyList(), emptyList(), emptyList())
        assertEquals(MAX_STORED_SCENES, report.scenes.size)
        // Every pre-existing scene survives, in order.
        assertEquals((1..15).map { "scene-$it" }, report.scenes.take(15).map { it.id })
        assertEquals(1, report.importedScenes)
        assertEquals(preview.scenes.size - 1, report.droppedScenes)
    }

    @Test
    fun legacySceneVersionMigratesThroughExchange() {
        // A v1-encoded scene inside the envelope migrates on parse.
        val v1 = "v1\nscene:legacy\tOld\nlayer:l1\tHi\tTOP_LEFT\t1\t8\t500\t1.0\ttrue"
        val payload = SceneExchange.ENVELOPE_VERSION + "\n#scenes\n" + v1 + "\n"
        val preview = parsed(payload)
        assertEquals(listOf("legacy"), preview.scenes.map { it.id })
        assertEquals(SceneLayerKind.TEXT, preview.scenes.first().layers.first().kind)
        assertEquals(0, preview.droppedBlocks)
    }

    @Test
    fun futureKindRowDropsWithoutKillingTheScene() {
        // Unknown kind tokens (a newer app's layer kind) drop the row;
        // the scene and its other layers survive.
        val good = SceneConfigCodec.encodeScene(scene("scene-1", "Mixed"))
        val tampered = good.replace("\tTEXT\t", "\tHOLOGRAM\t")
        val payload = SceneExchange.ENVELOPE_VERSION + "\n#scenes\n" + tampered + "\n"
        val preview = parsed(payload)
        assertEquals(listOf("scene-1"), preview.scenes.map { it.id })
        assertTrue(preview.scenes.first().layers.isEmpty())
        assertEquals(0, preview.droppedBlocks)
    }
}
