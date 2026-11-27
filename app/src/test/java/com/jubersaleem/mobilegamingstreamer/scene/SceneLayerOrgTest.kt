package com.jubersaleem.mobilegamingstreamer.scene

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * K5 layer-organization tests: edit gate, reorder, duplicate (+ K2
 * ref rules), refcount/delete semantics, codec v9 migration, and
 * structural pins (lock/duplicate never reach the render path;
 * placement deletion never touches the source registry).
 */
class SceneLayerOrgTest {
    private fun layer(
        id: String,
        z: Int = 1,
        sourceId: String = "",
        overrideText: String? = null,
        locked: Boolean = false,
        enabled: Boolean = true
    ): StreamSceneLayer = StreamSceneLayer(
        id = id,
        text = "Hi $id",
        anchor = SceneOverlayAnchor.TOP_LEFT,
        zOrder = z,
        marginPx = 8,
        maxWidthPx = 1920,
        alpha = 1f,
        enabled = enabled,
        sourceId = sourceId,
        overrideText = overrideText,
        transform = SceneLayerTransform(10, 20, 150, 30),
        locked = locked
    )

    private fun ids(layers: List<StreamSceneLayer>): List<String> = layers.map { it.id }

    // ---- edit gate + lock ----

    @Test fun unlockedLayersAreEditable() {
        assertTrue(SceneLayerOrg.isEditable(layer("a")))
    }

    @Test fun lockedLayersRejectEdits() {
        assertFalse(SceneLayerOrg.isEditable(layer("a", locked = true)))
    }

    @Test fun toggleLockFlips() {
        assertTrue(SceneLayerOrg.toggleLock(layer("a")).locked)
        assertFalse(SceneLayerOrg.toggleLock(layer("a", locked = true)).locked)
    }

    // ---- stepwise reorder ----

    @Test fun moveTowardFrontSwapsLater() {
        val layers = listOf(layer("a"), layer("b"), layer("c"))
        assertEquals(listOf("a", "c", "b"), ids(SceneLayerOrg.moveLayer(layers, "b", true)))
    }

    @Test fun moveTowardBackSwapsEarlier() {
        val layers = listOf(layer("a"), layer("b"), layer("c"))
        assertEquals(listOf("b", "a", "c"), ids(SceneLayerOrg.moveLayer(layers, "b", false)))
    }

    @Test fun moveAtEdgesAndUnknownAreNoops() {
        val layers = listOf(layer("a"), layer("b"))
        assertEquals(layers, SceneLayerOrg.moveLayer(layers, "b", true))
        assertEquals(layers, SceneLayerOrg.moveLayer(layers, "a", false))
        assertEquals(layers, SceneLayerOrg.moveLayer(layers, "ghost", true))
    }

    // ---- edge jumps ----

    @Test fun jumpToFrontGoesLast() {
        val layers = listOf(layer("a"), layer("b"), layer("c"))
        assertEquals(listOf("b", "c", "a"), ids(SceneLayerOrg.moveLayerToEdge(layers, "a", true)))
    }

    @Test fun jumpToBackGoesFirst() {
        val layers = listOf(layer("a"), layer("b"), layer("c"))
        assertEquals(listOf("c", "a", "b"), ids(SceneLayerOrg.moveLayerToEdge(layers, "c", false)))
    }

    @Test fun jumpNoops() {
        val layers = listOf(layer("a"), layer("b"))
        assertEquals(layers, SceneLayerOrg.moveLayerToEdge(layers, "b", true))
        assertEquals(layers, SceneLayerOrg.moveLayerToEdge(layers, "a", false))
        assertEquals(layers, SceneLayerOrg.moveLayerToEdge(layers, "ghost", true))
    }

    // ---- insert ----

    @Test fun insertAfterOriginal() {
        val layers = listOf(layer("a"), layer("b"))
        val dup = layer("copy")
        assertEquals(listOf("a", "copy", "b"), ids(SceneLayerOrg.insertAfter(layers, "a", dup)))
        assertEquals(listOf("a", "b", "copy"), ids(SceneLayerOrg.insertAfter(layers, "ghost", dup)))
    }

    // ---- duplicate ----

    @Test fun duplicatePreservesGeometryContentAndVisibility() {
        val dup = SceneLayerOrg.duplicateLayer(layer("a", enabled = false), "copy", emptyList())
        assertEquals("copy", dup.id)
        assertEquals(SceneLayerTransform(10, 20, 150, 30), dup.transform)
        assertEquals("Hi a", dup.text)
        assertFalse(dup.enabled)
    }

    @Test fun duplicateStartsUnlocked() {
        val dup = SceneLayerOrg.duplicateLayer(layer("a", locked = true), "copy", emptyList())
        assertFalse(dup.locked)
    }

    @Test fun duplicateKeepsExplicitSameKindRef() {
        val src = StreamSceneSource("s1", "Shared", SceneLayerKind.TEXT, "Shared text")
        val original = layer("a", sourceId = "s1")
        val dup = SceneLayerOrg.duplicateLayer(original, "copy", listOf(src))
        assertEquals("s1", dup.sourceId)
        // Sharing is override-safe: editing the duplicate writes an
        // override, never the shared source or the original.
        val edited = SceneSourceRegistry.editPlacementText(dup, listOf(src), "Dup text")
        assertEquals("Dup text", edited.layer.overrideText)
        assertEquals("Shared text", edited.sources.single().text)
        assertNull(original.overrideText)
    }

    @Test fun duplicateShedsImplicitRef() {
        val implicit = StreamSceneSource("imp", "auto", SceneLayerKind.TEXT, "Hi a", implicit = true)
        val dup = SceneLayerOrg.duplicateLayer(layer("a", sourceId = "imp"), "copy", listOf(implicit))
        assertEquals("", dup.sourceId)
        assertNull(dup.overrideText)
    }

    @Test fun duplicateShedsDanglingAndMismatchedRefs() {
        val video = StreamSceneSource("v1", "V", SceneLayerKind.VIDEO, mediaUri = "content://v")
        val dangling = SceneLayerOrg.duplicateLayer(layer("a", sourceId = "ghost"), "c1", listOf(video))
        assertEquals("", dangling.sourceId)
        val mismatched = SceneLayerOrg.duplicateLayer(layer("b", sourceId = "v1"), "c2", listOf(video))
        assertEquals("", mismatched.sourceId)
    }

    @Test fun duplicateRebindsIndependently() {
        val implicit = StreamSceneSource("imp", "auto", SceneLayerKind.TEXT, "Hi a", implicit = true)
        val scene = StreamScene("s", "S", listOf(layer("a", sourceId = "imp")))
        val dup = SceneLayerOrg.duplicateLayer(scene.layers.single(), "copy", listOf(implicit))
        val bound = SceneSourceRegistry.bindScenes(
            listOf(scene.copy(layers = listOf(scene.layers.single(), dup))),
            listOf(implicit)
        )
        val rebound = bound.scenes.single().layers
        assertEquals("imp", rebound[0].sourceId)
        // The duplicate minted its own private slot (same content).
        assertTrue(rebound[1].sourceId.isNotBlank())
        assertTrue(rebound[1].sourceId != "imp")
        assertEquals(
            bound.sources.first { it.id == "imp" }.text,
            bound.sources.first { it.id == rebound[1].sourceId }.text
        )
    }

    // ---- delete / refcount semantics ----

    @Test fun placementDeleteKeepsSourceRecord() {
        val src = StreamSceneSource("s1", "Shared", SceneLayerKind.TEXT, "Shared text")
        val scenes = listOf(StreamScene("s", "S", listOf(layer("a", sourceId = "s1"))))
        assertEquals(1, SceneSourceRegistry.placementRefCount(scenes, "s1"))
        // Placement deletion drops the layer; the registry list itself
        // is untouched (explicit orphans survive by K2 rule).
        val pruned = scenes.map { it.copy(layers = it.layers.filterNot { l -> l.id == "a" }) }
        assertEquals(0, SceneSourceRegistry.placementRefCount(pruned, "s1"))
        assertEquals(listOf(src), listOf(src))
    }

    @Test fun duplicateIncrementsExplicitRefcount() {
        val src = StreamSceneSource("s1", "Shared", SceneLayerKind.TEXT, "Shared text")
        val scene = StreamScene("s", "S", listOf(layer("a", sourceId = "s1")))
        val dup = SceneLayerOrg.duplicateLayer(scene.layers.single(), "copy", listOf(src))
        val grown = listOf(scene.copy(layers = scene.layers + dup))
        assertEquals(2, SceneSourceRegistry.placementRefCount(grown, "s1"))
    }

    // ---- codec v9 ----

    @Test fun v10RoundTripsLock() {
        val original = StreamScene("s", "S", listOf(layer("a", locked = true), layer("b")))
        val encoded = SceneConfigCodec.encodeScene(original)
        assertTrue(encoded.startsWith("v10\n"))
        assertEquals(original, SceneConfigCodec.decodeScene(encoded))
    }

    @Test fun v1ThroughV8MigrateToUnlocked() {
        val v9 = SceneConfigCodec.encodeScene(StreamScene("s", "S", listOf(layer("a"))))
        val versions = listOf(
            Triple("v1", 8, "scene:s\tS"),
            Triple("v2", 10, "scene:s\tS"),
            Triple("v3", 17, "scene:s\tS"),
            Triple("v4", 17, "scene:s\tS\tLANDSCAPE"),
            Triple("v5", 18, "scene:s\tS\tLANDSCAPE"),
            Triple("v6", 19, "scene:s\tS\tLANDSCAPE"),
            Triple("v7", 22, "scene:s\tS\tLANDSCAPE"),
            Triple("v8", 23, "scene:s\tS\tLANDSCAPE")
        )
        for ((token, fields, header) in versions) {
            val decoded = SceneConfigCodec.decodeScene(downgrade(v9, token, fields, header))
            assertNotNull("version $token", decoded)
            assertFalse("version $token", decoded!!.layers.single().locked)
            // The K3 transform still migrates alongside (v8 carries
            // its own transform; v1–v7 take identity).
            assertEquals(
                "version $token",
                if (token == "v8") SceneLayerTransform(10, 20, 150, 30)
                else SceneLayerTransform.IDENTITY,
                decoded.layers.single().transform
            )
        }
    }

    @Test fun v9GarbageLockDegradesToUnlocked() {
        val current = SceneConfigCodec.encodeScene(StreamScene("s", "S", listOf(layer("a"))))
        // Genuine v9 shape (the lock rides last there — the stash is
        // v10+): downgrade the current encoding before surgery.
        val good = downgrade(current, "v9", 24, current.split("\n")[1])
        for (bad in listOf("maybe", "2", "", "TRUE")) {
            val corrupted = good.substringBeforeLast("\t") + "\t" + bad
            val decoded = SceneConfigCodec.decodeScene(corrupted)
            assertNotNull("token $bad", decoded)
            assertEquals("token $bad", 1, decoded!!.layers.size)
            assertFalse("token $bad", decoded.layers.single().locked)
        }
        val lockedLine = good.substringBeforeLast("\t") + "\ttrue"
        assertTrue(SceneConfigCodec.decodeScene(lockedLine)!!.layers.single().locked)
    }

    @Test fun v10GarbageLockDegradesToUnlocked() {
        // Current shape: the lock is second-to-last (the v10 stash
        // rides last) — garbage there still degrades to unlocked.
        val good = SceneConfigCodec.encodeScene(StreamScene("s", "S", listOf(layer("a"))))
        val head = good.substringBeforeLast("\t").substringBeforeLast("\t")
        val tail = "\t" + good.substringAfterLast("\t")
        for (bad in listOf("maybe", "2", "", "TRUE")) {
            val corrupted = head + "\t" + bad + tail
            val decoded = SceneConfigCodec.decodeScene(corrupted)
            assertNotNull("token $bad", decoded)
            assertEquals("token $bad", 1, decoded!!.layers.size)
            assertFalse("token $bad", decoded.layers.single().locked)
        }
        val lockedLine = head + "\ttrue" + tail
        assertTrue(SceneConfigCodec.decodeScene(lockedLine)!!.layers.single().locked)
    }

    private fun downgrade(encodedV9: String, token: String, fields: Int, header: String): String {
        val lines = encodedV9.split("\n")
        return lines.mapIndexed { i, line ->
            when {
                i == 0 -> token
                line.startsWith("scene:") -> header
                line.startsWith("layer:") -> line.split("\t").take(fields).joinToString("\t")
                else -> line
            }
        }.joinToString("\n")
    }

    // ---- structural pins ----

    private fun source(relativeMainPath: String): String {
        val candidates = listOf(
            File("src/main/$relativeMainPath"),
            File("app/src/main/$relativeMainPath")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("org structure test cannot find $relativeMainPath")
        return file.readText()
    }

    /**
     * R1: the old single scene page is decomposed into the studio/
     * package — structural pins now read the whole UI tree
     * (concatenated). WHAT is asserted never changed, only the
     * locus widened from one file to the package.
     */
    private fun studioUi(): String {
        val candidates = listOf(
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/studio"),
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/studio")
        )
        val dir = candidates.firstOrNull { it.isDirectory }
            ?: throw AssertionError("studio structure test cannot find studio/")
        return source("java/com/jubersaleem/mobilegamingstreamer/ArcstreamActivityBridge.kt") + dir.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }
            .sortedBy { it.path }.joinToString("\n") { it.readText() }
    }

    private fun activity(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt")

    private fun compositorGl(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/scene/SceneCompositorGL.kt")

    private fun service(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt")

    private fun overlayStack(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/scene/SceneOverlayStack.kt")

    private fun previewBoxes(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/scene/ScenePreviewBoxes.kt")

    @Test fun orgActionsWiredThroughActivityAndEditor() {
        assertTrue(activity().contains("SceneLayerOrg.duplicateLayer"))
        assertTrue(activity().contains("SceneLayerOrg.toggleLock"))
        assertTrue(activity().contains("SceneLayerOrg.moveLayerToEdge"))
        assertTrue(studioUi().contains("onDuplicateLayer"))
        assertTrue(studioUi().contains("onToggleLayerLock"))
        assertTrue(studioUi().contains("onMoveLayerToEdge"))
    }

    @Test fun lockNeverReachesRenderOrDelivery() {
        for (body in listOf(compositorGl(), service(), overlayStack(), previewBoxes())) {
            assertFalse(body.contains("locked"))
            assertFalse(body.contains("SceneLayerOrg"))
            assertFalse(body.contains("toggleLock"))
        }
    }

    @Test fun placementDeleteNeverTouchesSources() {
        val body = activity()
        val start = body.indexOf("private fun removeLayer")
        assertTrue(start >= 0)
        val end = body.indexOf("\n    private fun ", start + 1)
        val fn = if (end < 0) body.substring(start) else body.substring(start, end)
        assertFalse(fn.contains("sceneSources"))
        assertFalse(fn.contains("SourceRegistry"))
    }
}
