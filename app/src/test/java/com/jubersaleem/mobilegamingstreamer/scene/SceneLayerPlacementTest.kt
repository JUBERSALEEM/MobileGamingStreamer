package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R4/K6 per-orientation placements: stash codec, adopt-or-swap
 * switching, output-oriented delivery baking, output-token mapping,
 * and the mismatch-hint matrix. Pure JVM — both harnesses + CI.
 */
class SceneLayerPlacementTest {

    private fun placedLayer(
        id: String = "t",
        anchor: SceneOverlayAnchor = SceneOverlayAnchor.TOP_LEFT,
        marginPx: Int = 27,
        maxWidthPx: Int = 1920,
        transform: SceneLayerTransform = SceneLayerTransform.IDENTITY,
        alt: SceneLayerPlacement? = null
    ) = StreamSceneLayer(
        id = id, text = "Hi", anchor = anchor, zOrder = 1,
        marginPx = marginPx, maxWidthPx = maxWidthPx, alpha = 1f,
        altPlacement = alt
    )

    private val landscapeAlt = SceneLayerPlacement(
        SceneOverlayAnchor.BOTTOM_RIGHT, 60, 1280,
        SceneLayerTransform(40, 0, 120, 0)
    )

    private fun portraitScene() = StreamScene(
        id = "s", name = "Dual", orientation = SceneDesignOrientation.PORTRAIT,
        layers = listOf(
            placedLayer("a", alt = landscapeAlt),
            placedLayer(
                "b", anchor = SceneOverlayAnchor.TOP_RIGHT, marginPx = 10,
                maxWidthPx = 500, transform = SceneLayerTransform(0, 30, 100, 15),
                alt = SceneLayerPlacement(
                    SceneOverlayAnchor.CENTER, 0, 800,
                    SceneLayerTransform(-20, 5, 90, 350)
                )
            ),
            placedLayer("c") // No stash: adopts on first switch.
        )
    )

    // ---- stash codec ----

    @Test
    fun stashRoundTripPreservesBothSides() {
        val original = portraitScene()
        val encoded = SceneConfigCodec.encodeScene(original)
        assertTrue(encoded.startsWith("v10\n"))
        assertEquals(original, SceneConfigCodec.decodeScene(encoded))
    }

    @Test
    fun stashFieldShapeAndCount() {
        assertEquals("v10", SceneConfigCodec.VERSION)
        assertEquals(
            "BOTTOM_RIGHT,60,1280,40,0,120,0",
            landscapeAlt.encode()
        )
        assertEquals(landscapeAlt, SceneLayerPlacement.parse(landscapeAlt.encode()))
        // Current layer lines carry exactly 25 tab fields (v9 + stash).
        val line = SceneConfigCodec.encodeScene(portraitScene())
            .split("\n").first { it.startsWith("layer:") }
        assertEquals(25, line.removePrefix("layer:").split("\t").size)
        // Null stash encodes as the empty 25th field.
        val bare = SceneConfigCodec.encodeScene(
            StreamScene("s", "S", listOf(placedLayer("x")))
        ).split("\n").first { it.startsWith("layer:") }
        assertTrue(bare.endsWith("\tfalse\t"))
    }

    @Test
    fun corruptStashDegradesToNullAndLayerSurvives() {
        val encoded = SceneConfigCodec.encodeScene(portraitScene())
        val garbage = listOf(
            "BOGUS",
            "TOP_LEFT,60",
            "SQUARE,60,1280,40,0,120,0",
            "TOP_LEFT,-1,1280,40,0,120,0",
            "TOP_LEFT,99999,1280,40,0,120,0",
            "TOP_LEFT,60,0,40,0,120,0",
            "TOP_LEFT,60,99999,40,0,120,0",
            "TOP_LEFT,60,1280,40,0,120",
            "TOP_LEFT,60,1280,40,0,120,0,EXTRA",
            "TOP_LEFT,60,1280,99999999,0,120,0",
            "TOP_LEFT,60,1280,0,0,0,0",
            ""
        )
        for (token in garbage) {
            // Corrupt the FIRST layer's stash (line 3 of the encoding).
            val lines = encoded.split("\n").toMutableList()
            lines[2] = lines[2].substringBeforeLast("\t") + "\t" + token
            val decoded = SceneConfigCodec.decodeScene(lines.joinToString("\n"))
            assertNotNull("stash <$token>", decoded)
            assertEquals("stash <$token>", 3, decoded!!.layers.size)
            assertNull("stash <$token>", decoded.layers[0].altPlacement)
            // Live geometry untouched by the stash corruption.
            assertEquals(
                "stash <$token>",
                portraitScene().layers[0].copy(altPlacement = null),
                decoded.layers[0].copy(altPlacement = null)
            )
            // Sibling stashes survive too.
            assertEquals(
                "stash <$token>",
                portraitScene().layers[1].altPlacement,
                decoded.layers[1].altPlacement
            )
        }
    }

    @Test
    fun legacyV9DecodesWithNullStash() {
        // Genuine v9 shape: v10 encoding minus the 25th field, with the
        // version token downgraded — exactly what the v9 writer wrote.
        val v10 = SceneConfigCodec.encodeScene(portraitScene())
        val v9 = v10.split("\n").joinToString("\n") { line ->
            when {
                line == "v10" -> "v9"
                line.startsWith("layer:") -> line.substringBeforeLast("\t")
                else -> line
            }
        }
        val layer24 = v9.split("\n").first { it.startsWith("layer:") }
        assertEquals(24, layer24.removePrefix("layer:").split("\t").size)
        val decoded = SceneConfigCodec.decodeScene(v9)
        assertNotNull(decoded)
        assertEquals(3, decoded!!.layers.size)
        assertTrue(decoded.layers.all { it.altPlacement == null })
        // Live side identical to the v10 decode's live side.
        val live10 = SceneConfigCodec.decodeScene(v10)!!
        for (i in decoded.layers.indices) {
            assertEquals(
                live10.layers[i].copy(altPlacement = null),
                decoded.layers[i].copy(altPlacement = null)
            )
        }
    }

    @Test
    fun v1LineDecodesWithNullStash() {
        val decoded = SceneConfigCodec.decodeScene(
            "v1\nscene:s\tS\nlayer:t\tHi\tTOP_LEFT\t1\t8\t1920\t1\ttrue"
        )
        assertNotNull(decoded)
        assertNull(decoded!!.layers.single().altPlacement)
    }

    @Test
    fun v10FieldCountMismatchDropsLayer() {
        // 24 fields under a v10 header: structural mismatch, the layer
        // drops (never a partial parse) — mirrors the v9 rule.
        val short = "layer:t\tHi\tTOP_LEFT\t1\t8\t1920\t1\ttrue\tTEXT\t\t" +
            "FFFFFFFF\t\t0\tFFFFFFFF\t0\t0\t99000000\tFIT\t\t\t\t\t0,0,100,0\tfalse"
        val decoded = SceneConfigCodec.decodeScene("v10\nscene:s\tS\n" + short)
        assertNotNull(decoded)
        assertTrue(decoded!!.layers.isEmpty())
        // 26 fields (trailing junk) drops the same way.
        val long = SceneConfigCodec.encodeScene(portraitScene())
            .split("\n").joinToString("\n") { line ->
                if (line.startsWith("layer:")) "$line\tjunk" else line
            }
        val decodedLong = SceneConfigCodec.decodeScene(long)
        assertNotNull(decodedLong)
        assertTrue(decodedLong!!.layers.isEmpty())
    }

    // ---- switching ----

    @Test
    fun doubleSwitchRoundTripsBothSidesExactly() {
        val original = portraitScene()
        val flipped = original.switchDesignOrientation(SceneDesignOrientation.LANDSCAPE)
        assertEquals(SceneDesignOrientation.LANDSCAPE, flipped.orientation)
        // Stashed layers swap; the stash-less layer adopts its live side.
        assertEquals(landscapeAlt.anchor, flipped.layers[0].anchor)
        assertEquals(landscapeAlt.marginPx, flipped.layers[0].marginPx)
        assertEquals(landscapeAlt.maxWidthPx, flipped.layers[0].maxWidthPx)
        assertEquals(landscapeAlt.transform, flipped.layers[0].transform)
        assertEquals(original.layers[2], flipped.layers[2].copy(altPlacement = null))
        assertEquals(
            SceneLayerPlacement(
                original.layers[2].anchor, original.layers[2].marginPx,
                original.layers[2].maxWidthPx, original.layers[2].transform
            ),
            flipped.layers[2].altPlacement
        )
        // And back: stashed layers identical; the stash-less layer
        // keeps its adopted stash (adopt is one-way by design — the
        // live side still equals the original everywhere).
        val back = flipped.switchDesignOrientation(SceneDesignOrientation.PORTRAIT)
        assertEquals(original.orientation, back.orientation)
        assertEquals(original.layers[0], back.layers[0])
        assertEquals(original.layers[1], back.layers[1])
        assertEquals(original.layers[2], back.layers[2].copy(altPlacement = null))
        assertEquals(
            SceneLayerPlacement(
                original.layers[2].anchor, original.layers[2].marginPx,
                original.layers[2].maxWidthPx, original.layers[2].transform
            ),
            back.layers[2].altPlacement
        )
    }

    @Test
    fun sidesDivergeOnFirstEditAfterAdopt() {
        val bare = StreamScene(
            "s", "S", listOf(placedLayer("a")),
            orientation = SceneDesignOrientation.PORTRAIT
        )
        val flipped = bare.switchDesignOrientation(SceneDesignOrientation.LANDSCAPE)
        // Adopted: live unchanged, stash mirrors it.
        assertEquals(bare.layers, flipped.layers.map { it.copy(altPlacement = null) })
        // Edit the landscape side, flip back: portrait intact.
        val edited = flipped.copy(
            layers = listOf(
                flipped.layers[0].copy(
                    anchor = SceneOverlayAnchor.BOTTOM_LEFT, marginPx = 99
                )
            )
        )
        val back = edited.switchDesignOrientation(SceneDesignOrientation.PORTRAIT)
        assertEquals(bare.layers[0].anchor, back.layers[0].anchor)
        assertEquals(bare.layers[0].marginPx, back.layers[0].marginPx)
        assertEquals(
            SceneLayerPlacement(SceneOverlayAnchor.BOTTOM_LEFT, 99, 1920),
            back.layers[0].altPlacement
        )
        // Forward again: the edited landscape side returns.
        val forth = back.switchDesignOrientation(SceneDesignOrientation.LANDSCAPE)
        assertEquals(edited.layers[0].anchor, forth.layers[0].anchor)
        assertEquals(edited.layers[0].marginPx, forth.layers[0].marginPx)
    }

    @Test
    fun switchToCurrentOrientationIsIdentity() {
        val original = portraitScene()
        assertTrue(original === original.switchDesignOrientation(SceneDesignOrientation.PORTRAIT))
        val landscape = original.switchDesignOrientation(SceneDesignOrientation.LANDSCAPE)
        assertTrue(landscape === landscape.switchDesignOrientation(SceneDesignOrientation.LANDSCAPE))
    }

    @Test
    fun switchPreservesAllSharedState() {
        val rich = StreamScene(
            "s", "Rich", orientation = SceneDesignOrientation.LANDSCAPE,
            layers = listOf(
                StreamSceneLayer(
                    id = "w", text = "", anchor = SceneOverlayAnchor.CENTER,
                    zOrder = 1, marginPx = 5, maxWidthPx = 900, alpha = 0.75f,
                    enabled = false, kind = SceneLayerKind.CLOCK,
                    textColor = 0xFF112233.toInt(), borderWidthPx = 2,
                    scaleMode = SceneScaleMode.FILL,
                    animation = SceneLayerAnimation.parse("SLIDE_IN_LEFT,750,250,LOOP,EASE_OUT"),
                    sourceId = "src", overrideText = "Ov",
                    transform = SceneLayerTransform(1, 2, 110, 45),
                    locked = true, altPlacement = landscapeAlt
                )
            )
        )
        val flipped = rich.switchDesignOrientation(SceneDesignOrientation.PORTRAIT)
        // Reset the five moved fields: full equality must hold.
        val reset = flipped.layers[0].copy(
            anchor = rich.layers[0].anchor,
            marginPx = rich.layers[0].marginPx,
            maxWidthPx = rich.layers[0].maxWidthPx,
            transform = rich.layers[0].transform,
            altPlacement = rich.layers[0].altPlacement
        )
        assertEquals(rich.layers[0], reset)
        assertEquals("Rich", flipped.name)
        assertEquals("s", flipped.id)
    }

    @Test
    fun otherIsAnInvolution() {
        assertEquals(
            SceneDesignOrientation.LANDSCAPE,
            SceneDesignOrientation.PORTRAIT.other()
        )
        assertEquals(
            SceneDesignOrientation.PORTRAIT,
            SceneDesignOrientation.LANDSCAPE.other()
        )
        for (o in SceneDesignOrientation.values()) assertEquals(o, o.other().other())
    }

    // ---- delivery ----

    @Test
    fun deliveryBakesRequestedOrientationAndStripsStashes() {
        val scene = portraitScene()
        // Concrete landscape output: live becomes the stashes.
        val land = scene.forOutputOrientation(SceneDesignOrientation.LANDSCAPE)
        assertEquals(landscapeAlt.anchor, land.layers[0].anchor)
        assertEquals(landscapeAlt.marginPx, land.layers[0].marginPx)
        assertEquals(landscapeAlt.maxWidthPx, land.layers[0].maxWidthPx)
        assertEquals(landscapeAlt.transform, land.layers[0].transform)
        // Stash-less layer adopts live; every stash stripped.
        assertEquals(scene.layers[2], land.layers[2])
        assertTrue(land.layers.all { it.altPlacement == null })
        // Design-orientation output keeps live, still stripped.
        val port = scene.forOutputOrientation(SceneDesignOrientation.PORTRAIT)
        assertEquals(scene.layers.map { it.copy(altPlacement = null) }, port.layers)
        // Ambiguous output falls back to the design list.
        assertEquals(port, scene.forOutputOrientation(null))
        // Non-mutating: the stored scene keeps both sides.
        assertEquals(landscapeAlt, scene.layers[0].altPlacement)
    }

    @Test
    fun activeSceneEncodingThreadsOutputOrientation() {
        val scene = portraitScene()
        val land = SceneConfigCodec.decodeScene(
            SceneConfigCodec.activeSceneEncoding(
                listOf(scene), "s", emptyList(), SceneDesignOrientation.LANDSCAPE
            )
        )
        assertNotNull(land)
        assertEquals(landscapeAlt.anchor, land!!.layers[0].anchor)
        assertEquals(landscapeAlt.transform, land.layers[0].transform)
        assertTrue(land.layers.all { it.altPlacement == null })
        // Default (null) output bakes the live design list, stripped.
        val live = SceneConfigCodec.decodeScene(
            SceneConfigCodec.activeSceneEncoding(listOf(scene), "s")
        )
        assertNotNull(live)
        assertEquals(scene.layers[0].anchor, live!!.layers[0].anchor)
        assertEquals(scene.layers[0].transform, live.layers[0].transform)
        assertTrue(live.layers.all { it.altPlacement == null })
        // The gate still holds on the materialized path.
        val empty = StreamScene("e", "E", emptyList(), SceneDesignOrientation.PORTRAIT)
        assertNull(
            SceneConfigCodec.activeSceneEncoding(
                listOf(empty), "e", emptyList(), SceneDesignOrientation.LANDSCAPE
            )
        )
    }

    // ---- output tokens ----

    @Test
    fun outputTokenMappingIsLenient() {
        assertEquals(
            SceneDesignOrientation.PORTRAIT,
            designOrientationForOutputToken("PORTRAIT")
        )
        assertEquals(
            SceneDesignOrientation.LANDSCAPE,
            designOrientationForOutputToken("LANDSCAPE")
        )
        for (ambiguous in listOf(null, "", "AUTO", "auto", "SQUARE", " portrait")) {
            assertNull(
                "token <$ambiguous>",
                designOrientationForOutputToken(ambiguous)
            )
        }
    }

    // ---- mismatch hint ----

    @Test
    fun mismatchHintMatrix() {
        val landCopy = "Scene is portrait but stream output is landscape — " +
            "layers without a landscape layout reuse these placements (capped to fit)."
        val portCopy = "Scene is landscape but stream output is portrait — " +
            "layers without a portrait layout reuse these placements (capped to fit)."
        // Exact copy, both directions.
        assertEquals(
            landCopy,
            orientationMismatchHint(SceneDesignOrientation.PORTRAIT, "LANDSCAPE", true)
        )
        assertEquals(
            portCopy,
            orientationMismatchHint(SceneDesignOrientation.LANDSCAPE, "PORTRAIT", true)
        )
        // Silent unless concrete output mismatches AND a layout is missing.
        for (design in SceneDesignOrientation.values()) {
            for (output in listOf(null, "", "AUTO", "SQUARE")) {
                assertNull(
                    "$design/$output",
                    orientationMismatchHint(design, output, true)
                )
                assertNull(
                    "$design/$output nodesign",
                    orientationMismatchHint(design, output, false)
                )
            }
            val same = if (design == SceneDesignOrientation.PORTRAIT) "PORTRAIT" else "LANDSCAPE"
            assertNull(orientationMismatchHint(design, same, true))
        }
        assertNull(orientationMismatchHint(SceneDesignOrientation.PORTRAIT, "LANDSCAPE", false))
        assertNull(orientationMismatchHint(SceneDesignOrientation.LANDSCAPE, "PORTRAIT", false))
    }
}
