package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * K2 behavioral tests: the source registry, placement resolution,
 * binding/migration, deletion safety, the sources:v1 codec, and the
 * scene codec v7 (refs + overrides, v1–v6 compat). Pure JVM.
 */
class SceneSourceRegistryTest {

    private fun layer(
        id: String,
        text: String = "T",
        kind: SceneLayerKind = SceneLayerKind.TEXT,
        uri: String? = null,
        sourceId: String = "",
        overrideText: String? = null,
        overrideUri: String? = null
    ): StreamSceneLayer = StreamSceneLayer(
        id = id, text = text, anchor = SceneOverlayAnchor.TOP_LEFT, zOrder = 1,
        marginPx = 8, maxWidthPx = 1920, alpha = 1f, kind = kind, imageUri = uri,
        sourceId = sourceId, overrideText = overrideText, overrideUri = overrideUri
    )

    private fun scene(id: String, vararg layers: StreamSceneLayer): StreamScene =
        StreamScene(id = id, name = id, layers = layers.toList())

    private fun source(
        id: String,
        kind: SceneLayerKind = SceneLayerKind.TEXT,
        text: String = "S",
        uri: String? = null,
        implicit: Boolean = false,
        name: String = id
    ): StreamSceneSource = StreamSceneSource(
        id = id, name = name, kind = kind, text = text, mediaUri = uri, implicit = implicit
    )

    // --- sources:v1 codec ---

    @Test fun emptyRegistryRoundTrips() {
        val encoded = SceneSourceRegistry.encodeSources(emptyList())
        assertEquals("sources:v1", encoded)
        assertTrue(SceneSourceRegistry.decodeSources(encoded).isEmpty())
    }

    @Test fun sourcesRoundTripExactly() {
        val input = listOf(
            source("source-1", SceneLayerKind.TEXT, "Hello"),
            source("source-2", SceneLayerKind.IMAGE, uri = "content://media/1"),
            source("source-3", SceneLayerKind.VIDEO, uri = "content://media/2"),
            source("source-4", SceneLayerKind.CLOCK),
            source("src-1-a-b", SceneLayerKind.TEXT, "old", implicit = true)
        )
        assertEquals(input, SceneSourceRegistry.decodeSources(SceneSourceRegistry.encodeSources(input)))
    }

    @Test fun nullAndUnknownVersionDecodeEmpty() {
        assertTrue(SceneSourceRegistry.decodeSources(null).isEmpty())
        assertTrue(SceneSourceRegistry.decodeSources("sources:v2\nsource:a\tb\tTEXT\t\t\tfalse").isEmpty())
        assertTrue(SceneSourceRegistry.decodeSources("garbage").isEmpty())
    }

    @Test fun unknownLinesIgnoredButValidSurvive() {
        val encoded = "sources:v1\njunk\nsource:s1\tN\tTEXT\tHi\t\tfalse"
        val decoded = SceneSourceRegistry.decodeSources(encoded)
        assertEquals(1, decoded.size)
        assertEquals("Hi", decoded[0].text)
    }

    @Test fun blankIdsDroppedOnDecode() {
        assertTrue(SceneSourceRegistry.decodeSources("sources:v1\nsource:\tN\tTEXT\tHi\t\tfalse").isEmpty())
    }

    @Test fun duplicateIdsKeepFirstOnDecode() {
        val decoded = SceneSourceRegistry.decodeSources(
            "sources:v1\nsource:s\tFirst\tTEXT\tA\t\tfalse\nsource:s\tSecond\tTEXT\tB\t\tfalse"
        )
        assertEquals(1, decoded.size)
        assertEquals("A", decoded[0].text)
    }

    @Test fun badKindBadImplicitAndFieldCountDropRows() {
        val decoded = SceneSourceRegistry.decodeSources(
            "sources:v1\n" +
                "source:badkind\tN\tNOPE\tHi\t\tfalse\n" +
                "source:badimpl\tN\tTEXT\tHi\t\tmaybe\n" +
                "source:short\tN\tTEXT\n" +
                "source:good\tN\tTEXT\tHi\t\tfalse"
        )
        assertEquals(listOf("good"), decoded.map { it.id })
    }

    @Test fun sourcesOverCapTruncatedOnDecode() {
        val lines = (1..(MAX_STORED_SOURCES + 5)).joinToString("\n") { "source:s$it\tN\tTEXT\tHi\t\tfalse" }
        val decoded = SceneSourceRegistry.decodeSources("sources:v1\n$lines")
        assertEquals(MAX_STORED_SOURCES, decoded.size)
    }

    @Test fun blankAndOverlongNamesRepaired() {
        val long = "n".repeat(MAX_SOURCE_NAME_CHARS + 9)
        val decoded = SceneSourceRegistry.decodeSources(
            "sources:v1\nsource:a\t\tTEXT\tHi\t\tfalse\n" +
                "source:b\t" + SceneConfigCodec.escape(long) + "\tTEXT\tHi\t\tfalse"
        )
        assertEquals(REPAIRED_SOURCE_NAME, decoded[0].name)
        assertEquals(long.take(MAX_SOURCE_NAME_CHARS), decoded[1].name)
    }

    @Test fun blankTextAndUriKeptLeniently() {
        // Records persist even when content renders as absent.
        val decoded = SceneSourceRegistry.decodeSources(
            "sources:v1\nsource:a\tN\tTEXT\t\t\tfalse\nsource:b\tN\tIMAGE\t\t\tfalse"
        )
        assertEquals(2, decoded.size)
        assertEquals("", decoded[0].text)
        assertNull(decoded[1].mediaUri)
    }

    @Test fun escapesRoundTrip() {
        val input = listOf(source("a\\b", SceneLayerKind.TEXT, "x\ty\nz", name = "n\\1"))
        assertEquals(input, SceneSourceRegistry.decodeSources(SceneSourceRegistry.encodeSources(input)))
    }

    // --- naming ---

    @Test fun freshIdsAndNamesSkipTaken() {
        val existing = listOf(source("source-1"), source("source-3"))
        assertEquals("source-4", SceneSourceRegistry.freshSourceId(existing))
        val named = listOf(source("a", name = "Source 1"))
        assertEquals("Source 2", SceneSourceRegistry.freshSourceName(named))
    }

    @Test fun repairedNameRules() {
        assertEquals(REPAIRED_SOURCE_NAME, SceneSourceRegistry.repairedName("  "))
        assertEquals("ok", SceneSourceRegistry.repairedName("ok"))
    }

    @Test fun implicitSourceIdsAreInjective() {
        // "a-b"+"c" vs "a"+"b-c" must NOT share a slot.
        val first = SceneSourceRegistry.implicitSourceId("a-b", "c")
        val second = SceneSourceRegistry.implicitSourceId("a", "b-c")
        assertFalse(first == second)
        assertEquals(first, SceneSourceRegistry.implicitSourceId("a-b", "c"))
    }

    // --- CRUD ---

    @Test fun createSourceAssignsFreshId() {
        val created = SceneSourceRegistry.createSource(emptyList(), SceneLayerKind.TEXT, "Title", "Hello")!!
        assertEquals(1, created.size)
        assertEquals("source-1", created[0].id)
        assertEquals("Hello", created[0].text)
        assertFalse(created[0].implicit)
    }

    @Test fun createSourceNullAtCap() {
        val full = (1..MAX_STORED_SOURCES).map { source("source-$it") }
        assertNull(SceneSourceRegistry.createSource(full, SceneLayerKind.TEXT, "x", "y"))
    }

    @Test fun createSourceRequiresValidMediaUri() {
        assertNull(SceneSourceRegistry.createSource(emptyList(), SceneLayerKind.IMAGE, "i", mediaUri = "http://x"))
        val ok = SceneSourceRegistry.createSource(emptyList(), SceneLayerKind.VIDEO, "v", mediaUri = "content://m/1")!!
        assertEquals("content://m/1", ok[0].mediaUri)
    }

    @Test fun createSourceIgnoresForeignPayloads() {
        val text = SceneSourceRegistry.createSource(emptyList(), SceneLayerKind.TEXT, "t", "Hi", "content://m/1")!!
        assertNull(text[0].mediaUri)
        val clock = SceneSourceRegistry.createSource(emptyList(), SceneLayerKind.CLOCK, "c", "nope")!!
        assertEquals("", clock[0].text)
    }

    @Test fun renameRepairsAndPromotesImplicit() {
        val renamed = SceneSourceRegistry.renameSource(listOf(source("a", implicit = true)), "a", "  ")
        assertEquals(REPAIRED_SOURCE_NAME, renamed[0].name)
        assertFalse(renamed[0].implicit)
        assertEquals(listOf(source("a")), SceneSourceRegistry.renameSource(listOf(source("a")), "ghost", "x"))
    }

    @Test fun updateSourceTextIsTextOnlyAndBounded() {
        val long = "x".repeat(MAX_TEXT_LAYER_CHARS + 50)
        val updated = SceneSourceRegistry.updateSourceText(listOf(source("a")), "a", long)
        assertEquals(long.take(MAX_TEXT_LAYER_CHARS), updated[0].text)
        assertFalse(updated[0].implicit)
        val images = listOf(source("i", SceneLayerKind.IMAGE, uri = "content://m/1"))
        assertEquals(images, SceneSourceRegistry.updateSourceText(images, "i", "nope"))
        assertEquals(images, SceneSourceRegistry.updateSourceText(images, "ghost", "x"))
    }

    @Test fun updateSourceMediaValidatesAndPromotes() {
        val images = listOf(source("i", SceneLayerKind.IMAGE, uri = "content://m/1", implicit = true))
        assertEquals(images, SceneSourceRegistry.updateSourceMedia(images, "i", "bad-scheme"))
        val updated = SceneSourceRegistry.updateSourceMedia(images, "i", "content://m/2")
        assertEquals("content://m/2", updated[0].mediaUri)
        assertFalse(updated[0].implicit)
        val texts = listOf(source("t"))
        assertEquals(texts, SceneSourceRegistry.updateSourceMedia(texts, "t", "content://m/2"))
    }

    @Test fun deleteRefusesUnknownAndReferenced() {
        val sources = listOf(source("a"), source("b"))
        assertNull(SceneSourceRegistry.deleteSource(sources, listOf(scene("s", layer("l"))), "ghost"))
        val used = listOf(scene("s", layer("l", sourceId = "a")))
        assertNull(SceneSourceRegistry.deleteSource(sources, used, "a"))
        assertEquals(1, SceneSourceRegistry.placementRefCount(used, "a"))
        val deleted = SceneSourceRegistry.deleteSource(sources, used, "b")!!
        assertEquals(listOf("a"), deleted.map { it.id })
    }

    @Test fun placementRefCountBlankIsZeroAndSpansScenes() {
        val scenes = listOf(
            scene("s1", layer("a", sourceId = "x"), layer("b", sourceId = "y")),
            scene("s2", layer("c", sourceId = "x"))
        )
        assertEquals(0, SceneSourceRegistry.placementRefCount(scenes, ""))
        assertEquals(2, SceneSourceRegistry.placementRefCount(scenes, "x"))
        assertEquals(1, SceneSourceRegistry.placementRefCount(scenes, "y"))
    }

    @Test fun orphanSourcesListsZeroRef() {
        val sources = listOf(source("a"), source("b"))
        val scenes = listOf(scene("s", layer("l", sourceId = "a")))
        assertEquals(listOf("b"), SceneSourceRegistry.orphanSources(sources, scenes).map { it.id })
    }

    // --- placement resolution ---

    @Test fun blankRefReturnsLayerUnchanged() {
        val input = layer("l", "Keep")
        assertEquals(input, SceneSourceRegistry.resolvePlacement(input, listOf(source("a"))))
    }

    @Test fun danglingRefFallsBackToEmbedded() {
        val baked = SceneSourceRegistry.resolvePlacement(layer("l", "Keep", sourceId = "ghost"), emptyList())
        assertEquals("Keep", baked.text)
    }

    @Test fun kindMismatchFallsBackToEmbedded() {
        val baked = SceneSourceRegistry.resolvePlacement(
            layer("l", "Keep", sourceId = "a"),
            listOf(source("a", SceneLayerKind.IMAGE, uri = "content://m/1"))
        )
        assertEquals("Keep", baked.text)
    }

    @Test fun textInheritsOrOverrides() {
        val sources = listOf(source("a", text = "Shared"))
        assertEquals("Shared", SceneSourceRegistry.resolvePlacement(layer("l", "old", sourceId = "a"), sources).text)
        val overridden = layer("l", "old", sourceId = "a", overrideText = "Mine")
        assertEquals("Mine", SceneSourceRegistry.resolvePlacement(overridden, sources).text)
        val blankOverride = layer("l", "old", sourceId = "a", overrideText = "  ")
        assertEquals("Shared", SceneSourceRegistry.resolvePlacement(blankOverride, sources).text)
    }

    @Test fun mediaInheritsOrOverrides() {
        val sources = listOf(source("a", SceneLayerKind.IMAGE, uri = "content://m/1"))
        val base = layer("l", "", SceneLayerKind.IMAGE, "content://old", "a")
        assertEquals("content://m/1", SceneSourceRegistry.resolvePlacement(base, sources).imageUri)
        val overridden = base.copy(overrideUri = "content://m/9")
        assertEquals("content://m/9", SceneSourceRegistry.resolvePlacement(overridden, sources).imageUri)
    }

    @Test fun widgetsResolveWithoutContent() {
        val input = layer("l", "", SceneLayerKind.CLOCK, sourceId = "a")
        val baked = SceneSourceRegistry.resolvePlacement(input, listOf(source("a", SceneLayerKind.CLOCK)))
        assertEquals(input, baked)
    }

    @Test fun resolveSceneBakesEveryLayer() {
        val sources = listOf(source("a", text = "Shared"))
        val baked = SceneSourceRegistry.resolveScene(
            scene("s", layer("l1", "old", sourceId = "a"), layer("l2", "Solo")), sources
        )
        assertEquals(listOf("Shared", "Solo"), baked.layers.map { it.text })
    }

    // --- binding ---

    @Test fun blankRefsMaterializeDeterministically() {
        val scenes = listOf(scene("s", layer("l", "Hi")))
        val first = SceneSourceRegistry.bindScenes(scenes, emptyList())
        val expected = SceneSourceRegistry.implicitSourceId("s", "l")
        assertEquals(expected, first.scenes[0].layers[0].sourceId)
        assertEquals(1, first.sources.size)
        assertEquals("Hi", first.sources[0].text)
        assertTrue(first.sources[0].implicit)
        val second = SceneSourceRegistry.bindScenes(scenes, emptyList())
        assertEquals(first, second)
    }

    @Test fun bindIsIdempotent() {
        val scenes = listOf(
            scene("s1", layer("a", "A"), layer("b", sourceId = "dangling")),
            scene("s2", layer("c", "", SceneLayerKind.IMAGE, "content://m/1"))
        )
        val once = SceneSourceRegistry.bindScenes(scenes, emptyList())
        val twice = SceneSourceRegistry.bindScenes(once.scenes, once.sources)
        assertEquals(once, twice)
    }

    @Test fun danglingHealsWithReferencedId() {
        val bound = SceneSourceRegistry.bindScenes(
            listOf(scene("s", layer("l", "Keep", sourceId = "lost"))), emptyList()
        )
        assertEquals("lost", bound.scenes[0].layers[0].sourceId)
        assertEquals(1, bound.sources.size)
        assertEquals("lost", bound.sources[0].id)
        assertEquals("Keep", bound.sources[0].text)
        assertTrue(bound.sources[0].implicit)
    }

    @Test fun kindMismatchClearsToImplicitSlot() {
        val bound = SceneSourceRegistry.bindScenes(
            listOf(scene("s", layer("l", "Keep", sourceId = "a"))),
            listOf(source("a", SceneLayerKind.IMAGE, uri = "content://m/1"))
        )
        // The foreign record is untouched; the layer gets its own slot.
        assertEquals("content://m/1", bound.sources.first { it.id == "a" }.mediaUri)
        val ref = bound.scenes[0].layers[0].sourceId
        assertEquals(SceneSourceRegistry.implicitSourceId("s", "l"), ref)
        assertEquals("Keep", bound.sources.first { it.id == ref }.text)
    }

    @Test fun capOverflowLeavesLayersUnboundButIntact() {
        val full = (1..MAX_STORED_SOURCES).map { source("source-$it") }
        val bound = SceneSourceRegistry.bindScenes(listOf(scene("s", layer("l", "Hi"))), full)
        assertEquals("", bound.scenes[0].layers[0].sourceId)
        assertEquals("Hi", bound.scenes[0].layers[0].text)
        assertEquals(MAX_STORED_SOURCES, bound.sources.size)
    }

    @Test fun explicitSlotCollisionMintsStableSibling() {
        val slot = SceneSourceRegistry.implicitSourceId("s", "l")
        val foreign = listOf(StreamSceneSource(slot, "Foreign", SceneLayerKind.TEXT, "X", null, false))
        val once = SceneSourceRegistry.bindScenes(listOf(scene("s", layer("l", "Hi"))), foreign)
        val ref = once.scenes[0].layers[0].sourceId
        assertEquals("$slot#2", ref)
        assertEquals("Hi", once.sources.first { it.id == ref }.text)
        assertEquals("X", once.sources.first { it.id == slot }.text)
        val twice = SceneSourceRegistry.bindScenes(once.scenes, once.sources)
        assertEquals(once, twice)
    }

    @Test fun orphanedImplicitCollectedExplicitKept() {
        val sources = listOf(
            source("gone", implicit = true),
            source("lib", implicit = false)
        )
        val bound = SceneSourceRegistry.bindScenes(listOf(scene("s", layer("l"))), sources)
        assertEquals(listOf("lib"), bound.sources.filter { it.id == "lib" || it.id == "gone" }.map { it.id })
    }

    // --- store resolution ---

    @Test fun freshStoreBindsAndRewrites() {
        val scenes = listOf(scene("s", layer("l", "Hi")))
        val resolved = SceneSourceRegistry.resolveStoredSources(null, scenes)
        assertEquals(1, resolved.sources.size)
        assertEquals(resolved.sources[0].id, resolved.scenes[0].layers[0].sourceId)
        assertTrue(resolved.rewriteSources)
    }

    @Test fun storedRoundTripDoesNotRewrite() {
        val scenes = listOf(scene("s", layer("l", "Hi"), layer("m", "Yo")))
        val first = SceneSourceRegistry.resolveStoredSources(null, scenes)
        val second = SceneSourceRegistry.resolveStoredSources(first.repairedEncoding, first.scenes)
        assertEquals(first.sources, second.sources)
        assertEquals(first.scenes, second.scenes)
        assertFalse(second.rewriteSources)
    }

    @Test fun corruptEncodingHealsFromEmbeddedFallback() {
        val scenes = listOf(scene("s", layer("l", "Hi", sourceId = "ghost")))
        val resolved = SceneSourceRegistry.resolveStoredSources("not-a-store", scenes)
        assertEquals("ghost", resolved.scenes[0].layers[0].sourceId)
        assertEquals("Hi", resolved.sources.first { it.id == "ghost" }.text)
        assertTrue(resolved.rewriteSources)
    }

    @Test fun doubleLoadIsStable() {
        val scenes = listOf(scene("s", layer("l", "Hi")))
        val once = SceneSourceRegistry.resolveStoredSources(null, scenes)
        val twice = SceneSourceRegistry.resolveStoredSources(once.repairedEncoding, once.scenes)
        assertFalse(twice.rewriteSources)
        assertEquals(once.sources, twice.sources)
        assertEquals(once.scenes, twice.scenes)
        assertEquals(once.repairedEncoding, twice.repairedEncoding)
    }

    @Test fun saveResolutionIsCanonical() {
        val sources = listOf(source("b"), source("a"))
        val scenes = listOf(scene("s", layer("l", sourceId = "a")))
        val saved = SceneSourceRegistry.resolveSourceSave(sources, scenes)
        // Explicit orphan "b" survives save (library); encoding round-trips.
        assertEquals(listOf("b", "a"), saved.sources.map { it.id })
        assertEquals(saved.sources, SceneSourceRegistry.decodeSources(saved.encoding))
    }

    // --- scene codec v7 ---

    @Test fun v6LayersDecodeAsImplicitLegacy() {
        val v6 = "v6\nscene:s\tS\tLANDSCAPE\n" +
            "layer:t\tHi\tTOP_LEFT\t1\t8\t1920\t1.0\ttrue\tTEXT\t\tFFFFFFFF\t\t0\tFF000000\t0\t0\tFF000000\tFIT\t"
        val decoded = SceneConfigCodec.decodeScene(v6)!!
        assertEquals("", decoded.layers[0].sourceId)
        assertNull(decoded.layers[0].overrideText)
        assertNull(decoded.layers[0].overrideUri)
        assertEquals("Hi", decoded.layers[0].text)
    }

    @Test fun v10RoundTripsRefsAndOverrides() {
        val input = scene(
            "s",
            layer("l", "old", sourceId = "a", overrideText = "Mine"),
            layer("m", "", SceneLayerKind.IMAGE, "content://old", "b", overrideUri = "content://m/9")
        )
        val decoded = SceneConfigCodec.decodeScene(SceneConfigCodec.encodeScene(input))!!
        assertEquals(input.layers, decoded.layers)
        assertTrue(SceneConfigCodec.encodeScene(input).startsWith("v10\n"))
    }

    @Test fun invalidOverridesDegradeNeverDrop() {
        val longText = "x".repeat(MAX_TEXT_LAYER_CHARS + 40)
        val longUri = "content://" + "y".repeat(MAX_IMAGE_URI_CHARS)
        val encoded = SceneConfigCodec.encodeScene(
            scene("s", layer("l", "Keep", sourceId = "a", overrideText = longText, overrideUri = longUri))
        )
        val decoded = SceneConfigCodec.decodeScene(encoded)!!
        // Layer survives: text truncated, overlong URI degrades to inherit.
        assertEquals("Keep", decoded.layers[0].text)
        assertEquals(longText.take(MAX_TEXT_LAYER_CHARS), decoded.layers[0].overrideText)
        assertNull(decoded.layers[0].overrideUri)
    }

    @Test fun v1ThroughV6FixturesStillDecode() {
        val style = "\tFFFFFFFF\t\t0\tFF000000\t0\t0\tFF000000"
        val base = "layer:t\tHi\tTOP_LEFT\t1\t8\t1920\t1\ttrue"
        val fixtures = listOf(
            "v1\nscene:s\tS\n$base",
            "v2\nscene:s\tS\n$base\tTEXT\t",
            "v3\nscene:s\tS\n$base\tTEXT\t$style",
            "v4\nscene:s\tS\tLANDSCAPE\n$base\tTEXT\t$style",
            "v5\nscene:s\tS\tLANDSCAPE\n$base\tTEXT\t$style\tFIT",
            "v6\nscene:s\tS\tLANDSCAPE\n$base\tTEXT\t$style\tFIT\t"
        )
        for (fixture in fixtures) {
            val decoded = SceneConfigCodec.decodeScene(fixture)
            assertTrue(fixture.substring(0, 2), decoded != null)
            assertEquals("Hi", decoded!!.layers[0].text)
            assertEquals("", decoded.layers[0].sourceId)
        }
    }

    @Test fun migrationPreservesContentExactly() {
        // Pre-K2 v6 store → bind → bake: rendered content identical.
        val style = "\tFFFFFFFF\t\t0\tFF000000\t0\t0\tFF000000"
        val base = "layer:t\tHi\tTOP_LEFT\t1\t8\t1920\t1\ttrue"
        val v6store = "v6\nscene:s\tS\tLANDSCAPE\n$base\tTEXT\t$style\tFIT\t"
        val scenes = SceneConfigCodec.decodeStore(v6store)
        val bound = SceneSourceRegistry.bindScenes(scenes, emptyList())
        val baked = bound.scenes.map { SceneSourceRegistry.resolveScene(it, bound.sources) }
        assertEquals(listOf("Hi"), baked[0].layers.map { it.text })
        // And the baked layers equal the pre-migration layers in full.
        assertEquals(scenes[0].layers[0].text, baked[0].layers[0].text)
        assertEquals(scenes[0].layers, baked[0].layers.map { it.copy(sourceId = "") })
    }

    @Test fun deliveryBakingMatchesServiceDecode() {
        // Sourced scene, stale embedded: delivery encodes effective
        // content; the registry-free service path resolves it.
        val sources = listOf(source("a", text = "Live text"))
        val scenes = listOf(scene("s", layer("l", "", sourceId = "a")))
        val delivered = SceneConfigCodec.activeSceneEncoding(scenes, "s", sources)!!
        val specs = SceneConfigCodec.streamableSpecs(delivered)
        assertEquals(1, specs.size)
        assertEquals("Live text", specs[0].text)
        // Without the registry the stale embedded renders nothing.
        assertNull(SceneConfigCodec.activeSceneEncoding(scenes, "s"))
    }

    @Test fun noAccidentalCrossSceneMutation() {
        val sources = listOf(source("a", text = "Shared"))
        val l1 = layer("l1", "old", sourceId = "a")
        val l2 = layer("l2", "old", sourceId = "a", overrideText = "Mine")
        val edited = SceneSourceRegistry.updateSourceText(sources, "a", "Changed")
        assertEquals("Changed", SceneSourceRegistry.resolvePlacement(l1, edited).text)
        assertEquals("Mine", SceneSourceRegistry.resolvePlacement(l2, edited).text)
        // The source record itself changed (explicit global edit).
        assertEquals("Changed", edited[0].text)
    }

    @Test fun editTextUnboundWritesEmbedded() {
        val edited = SceneSourceRegistry.editPlacementText(layer("l", "old"), emptyList(), "New")
        assertEquals("New", edited.layer.text)
        assertTrue(edited.sources.isEmpty())
    }

    @Test fun editTextImplicitWritesSourceStaysImplicit() {
        val sources = listOf(source("a", text = "old", implicit = true))
        val edited = SceneSourceRegistry.editPlacementText(layer("l", "old", sourceId = "a"), sources, "New")
        assertEquals("old", edited.layer.text)
        assertEquals("New", edited.sources[0].text)
        assertTrue(edited.sources[0].implicit)
    }

    @Test fun editTextExplicitWritesOverride() {
        val sources = listOf(source("a", text = "Shared"))
        val edited = SceneSourceRegistry.editPlacementText(layer("l", "old", sourceId = "a"), sources, "Mine")
        assertEquals("Mine", edited.layer.overrideText)
        assertEquals("Shared", edited.sources[0].text)
    }

    @Test fun editTextRejectsForeignKindsAndTruncates() {
        val image = layer("l", "", SceneLayerKind.IMAGE, "content://m/1")
        assertEquals(image, SceneSourceRegistry.editPlacementText(image, emptyList(), "x").layer)
        val long = "x".repeat(MAX_TEXT_LAYER_CHARS + 10)
        val edited = SceneSourceRegistry.editPlacementText(layer("l"), emptyList(), long)
        assertEquals(long.take(MAX_TEXT_LAYER_CHARS), edited.layer.text)
    }

    @Test fun editMediaRoutesLikeText() {
        val implicit = listOf(source("a", SceneLayerKind.IMAGE, uri = "content://m/1", implicit = true))
        val toPrivate = SceneSourceRegistry.editPlacementMedia(
            layer("l", "", SceneLayerKind.IMAGE, "content://m/1", "a"), implicit, "content://m/2"
        )
        assertEquals("content://m/2", toPrivate.sources[0].mediaUri)
        assertTrue(toPrivate.sources[0].implicit)
        val shared = listOf(source("b", SceneLayerKind.IMAGE, uri = "content://m/1"))
        val toOverride = SceneSourceRegistry.editPlacementMedia(
            layer("l", "", SceneLayerKind.IMAGE, "content://m/1", "b"), shared, "content://m/2"
        )
        assertEquals("content://m/2", toOverride.layer.overrideUri)
        assertEquals("content://m/1", toOverride.sources[0].mediaUri)
        // Invalid URIs and foreign kinds are a no-op.
        assertEquals(implicit, SceneSourceRegistry.editPlacementMedia(
            layer("l", "", SceneLayerKind.IMAGE, "content://m/1", "a"), implicit, "bad"
        ).sources)
        val text = layer("l", "Hi")
        assertEquals(text, SceneSourceRegistry.editPlacementMedia(text, emptyList(), "content://m/1").layer)
    }

    @Test fun unlinkImplicitSyncsAndKeepsRef() {
        val sources = listOf(source("a", text = "old", implicit = true))
        val edited = SceneSourceRegistry.unlinkPlacement(
            layer("l", "old", sourceId = "a", overrideText = "Mine"), sources
        )
        assertEquals("a", edited.layer.sourceId)
        assertEquals("Mine", edited.layer.text)
        assertEquals("Mine", edited.sources[0].text)
        assertNull(edited.layer.overrideText)
    }

    @Test fun unlinkExplicitDetachesWithBakedContent() {
        val sources = listOf(source("a", text = "Shared"))
        val edited = SceneSourceRegistry.unlinkPlacement(layer("l", "old", sourceId = "a"), sources)
        assertEquals("", edited.layer.sourceId)
        assertEquals("Shared", edited.layer.text)
        assertEquals(sources, edited.sources)
    }

    @Test fun unlinkUnboundIsNoop() {
        val input = layer("l", "Solo")
        assertEquals(input, SceneSourceRegistry.unlinkPlacement(input, emptyList()).layer)
    }

    @Test fun promoteFlagPinsLibraryMembership() {
        val implicit = listOf(source("a", implicit = true))
        assertFalse(SceneSourceRegistry.updateSourceText(implicit, "a", "x")[0].implicit)
        assertTrue(SceneSourceRegistry.updateSourceText(implicit, "a", "x", promote = false)[0].implicit)
        val media = listOf(source("m", SceneLayerKind.IMAGE, uri = "content://m/1", implicit = true))
        assertFalse(SceneSourceRegistry.updateSourceMedia(media, "m", "content://m/2")[0].implicit)
        assertTrue(SceneSourceRegistry.updateSourceMedia(media, "m", "content://m/2", promote = false)[0].implicit)
    }

    @Test fun coDanglingLayersHealIndependently() {
        val scenes = listOf(
            scene("s1", layer("a", "First", sourceId = "lost")),
            scene("s2", layer("b", "Second", sourceId = "lost"))
        )
        val bound = SceneSourceRegistry.bindScenes(scenes, emptyList())
        assertEquals("lost", bound.scenes[0].layers[0].sourceId)
        assertEquals("First", bound.sources.first { it.id == "lost" }.text)
        val other = bound.scenes[1].layers[0].sourceId
        assertEquals(SceneSourceRegistry.implicitSourceId("s2", "b"), other)
        assertEquals("Second", bound.sources.first { it.id == other }.text)
        // Repeat bind is stable (healed records are authoritative now).
        val again = SceneSourceRegistry.bindScenes(bound.scenes, bound.sources)
        assertEquals(bound, again)
    }

    @Test fun coDanglingLayersShareWhenContentIdentical() {
        val scenes = listOf(
            scene("s1", layer("a", "Same", sourceId = "lost")),
            scene("s2", layer("b", "Same", sourceId = "lost"))
        )
        val bound = SceneSourceRegistry.bindScenes(scenes, emptyList())
        assertEquals("lost", bound.scenes[1].layers[0].sourceId)
        assertEquals(1, bound.sources.size)
    }

    @Test fun detachKeepsExplicitShedsTheRest() {
        val sources = listOf(
            source("shared", text = "S"),
            source("priv", text = "P", implicit = true)
        )
        val layers = listOf(
            layer("a", "x", sourceId = "shared", overrideText = "O"),
            layer("b", "y", sourceId = "priv"),
            layer("c", "z", sourceId = "ghost"),
            layer("d", "w")
        )
        val detached = SceneSourceRegistry.detachImplicitRefs(layers, sources)
        assertEquals("shared", detached[0].sourceId)
        assertEquals("O", detached[0].overrideText)
        assertEquals("", detached[1].sourceId)
        assertEquals("", detached[2].sourceId)
        assertEquals("", detached[3].sourceId)
        assertEquals("y", detached[1].text)
    }

    @Test fun duplicatedSceneCopiesStayIndependent() {
        // duplicateScene(m): detach → rebind gives the copy private
        // slots; editing one side never crosses to the other.
        val original = scene("s", layer("l", "Hi"))
        val bound = SceneSourceRegistry.bindScenes(listOf(original), emptyList())
        val copied = SceneSourceRegistry.detachImplicitRefs(bound.scenes[0].layers, bound.sources)
        val rebound = SceneSourceRegistry.bindScenes(
            listOf(bound.scenes[0], scene("copy", copied[0].copy())), bound.sources
        )
        val first = rebound.scenes[0].layers[0].sourceId
        val second = rebound.scenes[1].layers[0].sourceId
        assertFalse(first == second)
        val edited = SceneSourceRegistry.editPlacementText(
            rebound.scenes[1].layers[0], rebound.sources, "Changed"
        )
        val bakedFirst = SceneSourceRegistry.resolvePlacement(rebound.scenes[0].layers[0], edited.sources)
        assertEquals("Hi", bakedFirst.text)
        assertEquals("Changed", edited.sources.first { it.id == second }.text)
    }

    @Test fun unlinkRoundTripReturnsToImplicitSlot() {
        // Link → unlink → rebind: the layer lands back on its own
        // deterministic slot with its content intact.
        val scenes = listOf(scene("s", layer("l", "Hi")))
        val bound = SceneSourceRegistry.bindScenes(scenes, emptyList())
        val slot = bound.scenes[0].layers[0].sourceId
        val linked = bound.scenes[0].layers[0].copy(sourceId = "shared")
        val shared = listOf(source("shared", text = "Shared"))
        val unlinked = linked.copy(
            text = SceneSourceRegistry.resolvePlacement(linked, shared).text,
            sourceId = "",
            overrideText = null
        )
        val rebound = SceneSourceRegistry.bindScenes(listOf(scene("s", unlinked)), shared)
        assertEquals(slot, rebound.scenes[0].layers[0].sourceId)
        assertEquals("Shared", rebound.scenes[0].layers[0].text)
    }
}
