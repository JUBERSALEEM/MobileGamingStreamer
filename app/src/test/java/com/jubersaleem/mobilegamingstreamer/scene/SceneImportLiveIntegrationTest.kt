package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R10 import→studio→live integration: an import (valid, corrupt, or
 * hostile) must never disturb a live session. These tests drive the
 * REAL chain — exchange commit, K2 bind, delivery encoding, live-apply
 * status — the way the activity funnels do, and prove the live bytes
 * and delivery state come out the other side untouched.
 */
class SceneImportLiveIntegrationTest {

    private fun layer(id: String, text: String, sourceId: String = ""): StreamSceneLayer =
        StreamSceneLayer(
            id = id,
            text = text,
            anchor = SceneOverlayAnchor.TOP_LEFT,
            zOrder = 1,
            marginPx = 8,
            maxWidthPx = 500,
            alpha = 1f,
            enabled = true,
            sourceId = sourceId
        )

    private fun scene(id: String, name: String, vararg layers: StreamSceneLayer): StreamScene =
        StreamScene(id = id, name = name, layers = layers.toList())

    private fun source(id: String, name: String, text: String): StreamSceneSource =
        StreamSceneSource(
            id = id, name = name, kind = SceneLayerKind.TEXT,
            text = text, mediaUri = null, implicit = false
        )

    /** A bound live store: active scene + registry, as persistScenes leaves them. */
    private fun liveStore(): Triple<List<StreamScene>, List<StreamSceneSource>, String> {
        val scenes = listOf(
            scene("scene-1", "Live Show", layer("layer-1", "Hello", "source-1"))
        )
        val sources = listOf(source("source-1", "Title", "Hello"))
        val bound = SceneSourceRegistry.bindScenes(scenes, sources)
        return Triple(bound.scenes, bound.sources, "scene-1")
    }

    private fun deliveryOf(
        scenes: List<StreamScene>,
        activeId: String,
        sources: List<StreamSceneSource>
    ): String? = SceneConfigCodec.activeSceneEncoding(
        scenes, activeId, sources, SceneDesignOrientation.LANDSCAPE
    )

    @Test
    fun importPreservesLiveBytesAndSync() {
        val (scenes, sources, activeId) = liveStore()
        val liveBytes = deliveryOf(scenes, activeId, sources)!!
        // A hostile import: colliding ids, same names, hostile URIs.
        val hostile = SceneExchange.exportPackage(
            listOf(scene("scene-1", "Live Show", layer("layer-1", "PWNED"))),
            listOf(
                StreamSceneSource(
                    id = "source-1", name = "Title", kind = SceneLayerKind.TEXT,
                    text = "PWNED", mediaUri = "https://evil.example/x", implicit = false
                )
            ),
            listOf(StreamSceneCollection("c", "C", listOf("scene-1"))),
            listOf(StreamSceneTheme("t", "T"))
        )
        val preview = (SceneExchange.previewImport(hostile) as SceneExchange.ImportResult.Parsed).preview
        val report = SceneExchange.commit(preview, scenes, sources, emptyList(), emptyList())
        // The merged store binds (the persistScenes path) without loss.
        val rebound = SceneSourceRegistry.bindScenes(report.scenes, report.sources)
        val afterBytes = deliveryOf(rebound.scenes, activeId, rebound.sources)
        assertEquals("import perturbed the live bytes", liveBytes, afterBytes)
        // And the delivery status still reads IN_SYNC against the
        // confirmed live encoding.
        assertEquals(
            LiveApplyStatus.IN_SYNC,
            SceneLiveApply.statusFor(true, true, afterBytes, liveBytes)
        )
        // The live scene record itself is byte-identical.
        assertEquals(scenes.first(), rebound.scenes.first { it.id == activeId })
    }

    @Test
    fun stagedEditsAndFlightsSurviveImport() {
        val (scenes, sources, activeId) = liveStore()
        val liveBytes = deliveryOf(scenes, activeId, sources)!!
        // Unpushed staged edit: bound layers render SOURCE content, so
        // the edit lands on the source (the updateSourceText path).
        val stagedSources = listOf(source("source-1", "Title", "Hello v2"))
        val stagedBytes = deliveryOf(scenes, activeId, stagedSources)!!
        assertTrue(stagedBytes != liveBytes)
        val preview = (SceneExchange.previewImport(
            SceneExchange.exportPackage(
                listOf(scene("scene-9", "New", layer("layer-1", "Hi"))),
                emptyList(), emptyList(), emptyList()
            )
        ) as SceneExchange.ImportResult.Parsed).preview
        val report = SceneExchange.commit(preview, scenes, stagedSources, emptyList(), emptyList())
        val rebound = SceneSourceRegistry.bindScenes(report.scenes, report.sources)
        val afterStaged = deliveryOf(rebound.scenes, activeId, rebound.sources)
        // The staged bytes AND the in-flight bytes (identical here)
        // are import-invariant: the pending push still matches, so the
        // ack confirms exactly what the user staged.
        assertEquals(stagedBytes, afterStaged)
        assertEquals(
            LiveApplyStatus.STAGED,
            SceneLiveApply.statusFor(true, true, afterStaged, liveBytes)
        )
        assertTrue(SceneLiveApply.canPush(LiveApplyStatus.STAGED))
    }

    @Test
    fun futureKindSceneImportsInertAndPushRefuses() {
        // Every layer dropped (unknown kinds from a newer app): the
        // scene imports with zero layers — present in the studio, but
        // with no delivery bytes, so live-apply refuses it.
        val good = SceneConfigCodec.encodeScene(
            scene("scene-1", "Future", layer("layer-1", "Hi"))
        ).replace("\tTEXT\t", "\tHOLOGRAM\t")
        val payload = SceneExchange.ENVELOPE_VERSION + "\n#scenes\n" + good + "\n"
        val preview = (SceneExchange.previewImport(payload)
            as SceneExchange.ImportResult.Parsed).preview
        assertEquals(0, preview.scenes.first().layers.size)
        val (scenes, sources, _) = liveStore()
        val report = SceneExchange.commit(preview, scenes, sources, emptyList(), emptyList())
        val importedId = report.scenes.last().id
        val rebound = SceneSourceRegistry.bindScenes(report.scenes, report.sources)
        val bytes = deliveryOf(rebound.scenes, importedId, rebound.sources)
        assertNull("inert scene must have no delivery bytes", bytes)
        assertEquals(
            LiveApplyStatus.STAGED_INVALID,
            SceneLiveApply.statusFor(true, true, bytes, "live-v1")
        )
        assertNull(SceneLiveApply.pushEncoding(bytes, LiveApplyStatus.STAGED_INVALID))
    }

    @Test
    fun collectionsOnlyImportLeavesDeliveryAlone() {
        val (scenes, sources, activeId) = liveStore()
        val liveBytes = deliveryOf(scenes, activeId, sources)!!
        val payload = SceneExchange.ENVELOPE_VERSION + "\n#collections\n" +
            "collections:v1\ncollection:c1\tSet\tscene-1\n"
        val preview = (SceneExchange.previewImport(payload)
            as SceneExchange.ImportResult.Parsed).preview
        assertTrue(preview.scenes.isEmpty())
        val report = SceneExchange.commit(
            preview, scenes, sources,
            listOf(StreamSceneCollection("collection-1", "Mine", listOf("scene-1"))),
            emptyList()
        )
        val rebound = SceneSourceRegistry.bindScenes(report.scenes, report.sources)
        assertEquals(liveBytes, deliveryOf(rebound.scenes, activeId, rebound.sources))
        // Raw foreign ids never resolve against the live store: the
        // member ref (no scene in this package to remap through) is
        // pruned instead of latched onto the live scene.
        assertTrue(report.collections.last().sceneIds.isEmpty())
    }
}
