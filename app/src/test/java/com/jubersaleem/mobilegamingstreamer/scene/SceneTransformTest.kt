package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * K3 free-transform tests: model validation/codec, pure composition
 * (static inner, animation outer), draw-frame derivation, hit-test
 * picking, editor viewport math, codec v8 migration (v1–v7 →
 * identity), resolve()/preview integration, preview↔GL parity, and
 * editor-state isolation pins (viewport/selection must never reach
 * GL, service, codec, or delivery code).
 */
class SceneTransformTest {
    private fun rect() = SceneRectPx(100, 50, 300, 150)

    private fun assertQuad(expected: FloatArray, actual: FloatArray, delta: Float) {
        assertEquals(8, actual.size)
        for (i in 0..7) {
            assertTrue(
                "corner $i expected ${expected[i]} but was ${actual[i]}",
                abs(expected[i] - actual[i]) <= delta
            )
        }
    }

    private fun composed(
        rect: SceneRectPx,
        static: SceneLayerTransform,
        anim: SceneAnimTransform? = null
    ): FloatArray {
        val out = FloatArray(8)
        SceneTransformResolve.resolveComposedPx(rect, static, anim, out)
        return out
    }

    private fun layer(
        id: String = "t",
        transform: SceneLayerTransform = SceneLayerTransform.IDENTITY
    ): StreamSceneLayer = StreamSceneLayer(
        id = id,
        text = "Hi",
        anchor = SceneOverlayAnchor.TOP_LEFT,
        zOrder = 1,
        marginPx = 8,
        maxWidthPx = 1920,
        alpha = 1f,
        transform = transform
    )

    // ---- Model: validation, normalization, codec ----

    @Test fun identityDefaults() {
        val t = SceneLayerTransform()
        assertEquals(0, t.dxPx)
        assertEquals(0, t.dyPx)
        assertEquals(100, t.scalePct)
        assertEquals(0, t.rotDeg)
        assertTrue(t.isIdentity())
        assertEquals(t, SceneLayerTransform.IDENTITY)
    }

    @Test fun ofAcceptsBoundaries() {
        assertNotNull(SceneLayerTransform.of(0, 0, 1, 0))
        assertNotNull(SceneLayerTransform.of(16384, -16384, 400, 0))
        assertNotNull(SceneLayerTransform.of(0, 0, 100, -45))
        assertNotNull(SceneLayerTransform.of(0, 0, 100, 720))
    }

    @Test fun ofRejectsOutOfRange() {
        assertNull(SceneLayerTransform.of(0, 0, 0, 0))
        assertNull(SceneLayerTransform.of(0, 0, 401, 0))
        assertNull(SceneLayerTransform.of(16385, 0, 100, 0))
        assertNull(SceneLayerTransform.of(0, -16385, 100, 0))
    }

    @Test fun rotationNormalizes() {
        assertEquals(0, SceneLayerTransform(0, 0, 100, 360).normalizedRot())
        assertEquals(10, SceneLayerTransform(0, 0, 100, 370).normalizedRot())
        assertEquals(315, SceneLayerTransform(0, 0, 100, -45).normalizedRot())
        assertTrue(SceneLayerTransform(0, 0, 100, 720).isIdentity())
        assertEquals(10, SceneLayerTransform.of(0, 0, 100, 370)!!.rotDeg)
    }

    @Test fun sanitizedDegradesToIdentity() {
        assertEquals(
            SceneLayerTransform.IDENTITY,
            SceneLayerTransform(0, 0, 999, 0).sanitized()
        )
        assertEquals(
            SceneLayerTransform.IDENTITY,
            SceneLayerTransform(99999, 0, 100, 0).sanitized()
        )
        val ok = SceneLayerTransform(5, 6, 200, 370)
        assertEquals(SceneLayerTransform(5, 6, 200, 10), ok.sanitized())
    }

    @Test fun clampedStopsAtBoundary() {
        assertEquals(
            SceneLayerTransform(16384, -16384, 400, 10),
            SceneLayerTransform(99999, -99999, 999, 370).clamped()
        )
        assertEquals(
            SceneLayerTransform.IDENTITY,
            SceneLayerTransform.IDENTITY.clamped()
        )
    }

    @Test fun encodeParseRoundTrip() {
        val t = SceneLayerTransform(50, -20, 200, 370)
        assertEquals("50,-20,200,10", t.encode())
        assertEquals(SceneLayerTransform(50, -20, 200, 10), SceneLayerTransform.parse(t.encode()))
        assertEquals(SceneLayerTransform.IDENTITY, SceneLayerTransform.parse("0,0,100,0"))
    }

    @Test fun parseRejectsGarbage() {
        for (bad in listOf("", "1,2", "1,2,3", "1,2,3,4,5", "a,b,c,d", "1.5,0,100,0", "0,0,0,0", "0,0,401,0", "99999,0,100,0", "2147483648,0,100,0")) {
            assertNull("token $bad", SceneLayerTransform.parse(bad))
        }
    }

    // ---- Pure composition: known answers ----

    @Test fun identityReproducesRectCornersExactly() {
        val out = composed(rect(), SceneLayerTransform.IDENTITY)
        assertQuad(floatArrayOf(100f, 150f, 300f, 150f, 100f, 50f, 300f, 50f), out, 0f)
    }

    @Test fun translateOnlyShiftsCorners() {
        val out = composed(rect(), SceneLayerTransform(50, -20, 100, 0))
        assertQuad(floatArrayOf(150f, 130f, 350f, 130f, 150f, 30f, 350f, 30f), out, 0f)
    }

    @Test fun scaleOnlyGrowsAboutCenter() {
        val out = composed(rect(), SceneLayerTransform(0, 0, 200, 0))
        assertQuad(floatArrayOf(0f, 200f, 400f, 200f, 0f, 0f, 400f, 0f), out, 1e-3f)
    }

    @Test fun rotate90KnownAnswer() {
        val out = composed(rect(), SceneLayerTransform(0, 0, 100, 90))
        assertQuad(floatArrayOf(150f, 0f, 150f, 200f, 250f, 0f, 250f, 200f), out, 1e-3f)
    }

    @Test fun combinedTransformKnownAnswer() {
        val out = composed(rect(), SceneLayerTransform(10, 20, 50, 180))
        assertQuad(floatArrayOf(260f, 95f, 160f, 95f, 260f, 145f, 160f, 145f), out, 1e-2f)
    }

    @Test fun animOnlyMatchesLegacyNdcPath() {
        val t = SceneAnimTransform(10f, -5f, 1.5f, 1f, 30f)
        val px = composed(rect(), SceneLayerTransform.IDENTITY, t)
        val ndc = FloatArray(8)
        SceneAnimation.writeTransformedNdc(rect(), t, 1000, 500, ndc)
        // Map legacy NDC back to pixels: must equal the pure corners.
        for (i in 0..3) {
            val legacyX = (ndc[i * 2] + 1f) / 2f * 1000f
            val legacyY = (1f - ndc[i * 2 + 1]) / 2f * 500f
            assertTrue("px $i", abs(legacyX - px[i * 2]) <= 1e-2f)
            assertTrue("py $i", abs(legacyY - px[i * 2 + 1]) <= 1e-2f)
        }
    }

    @Test fun animationPivotsOnPlacedCenter() {
        // Static shifts home +100x; a 90° spin must rotate about the
        // PLACED center (300,100) — not the anchor center (200,100).
        val out = composed(
            rect(),
            SceneLayerTransform(100, 0, 100, 0),
            SceneAnimTransform(0f, 0f, 1f, 1f, 90f)
        )
        assertQuad(floatArrayOf(250f, 0f, 250f, 200f, 350f, 0f, 350f, 200f), out, 1e-2f)
    }

    @Test fun subRectRidesStyleFrame() {
        // Video content rect inside a style rect: static pivots on
        // the STYLE center, so content stays glued to the frame.
        val content = SceneRectPx(10, 10, 190, 90)
        val out = FloatArray(8)
        SceneTransformResolve.resolveComposedPx(
            content, SceneLayerTransform(50, 0, 100, 0), 100f, 50f, null, out
        )
        assertQuad(floatArrayOf(60f, 90f, 240f, 90f, 60f, 10f, 240f, 10f), out, 0f)
        SceneTransformResolve.resolveComposedPx(
            content, SceneLayerTransform(0, 0, 200, 0), 100f, 50f, null, out
        )
        // BL(10,90): local (-90,40)*2 about (100,50) → (-80,130).
        assertQuad(floatArrayOf(-80f, 130f, 280f, 130f, -80f, -30f, 280f, -30f), out, 1e-3f)
    }

    @Test fun identityStaticIgnoresForeignPivot() {
        // Static-identity keeps the legacy rect-center anim pivot even
        // when a foreign static pivot is passed (sub-rect J3-exactness).
        val content = SceneRectPx(10, 10, 190, 90)
        val t = SceneAnimTransform(5f, 5f, 2f, 1f, 45f)
        val out = FloatArray(8)
        SceneTransformResolve.resolveComposedPx(
            content, SceneLayerTransform.IDENTITY, 9999f, 9999f, t, out
        )
        val ndc = FloatArray(8)
        SceneAnimation.writeTransformedNdc(content, t, 1000, 500, ndc)
        for (i in 0..3) {
            val legacyX = (ndc[i * 2] + 1f) / 2f * 1000f
            val legacyY = (1f - ndc[i * 2 + 1]) / 2f * 500f
            assertTrue("px $i", abs(legacyX - out[i * 2]) <= 1e-2f)
            assertTrue("py $i", abs(legacyY - out[i * 2 + 1]) <= 1e-2f)
        }
    }

    @Test fun nullAndIdentityAnimAreBaseQuad() {
        val static = SceneLayerTransform(7, 8, 150, 45)
        val base = composed(rect(), static, null)
        val ident = composed(rect(), static, SceneAnimTransform.IDENTITY)
        assertQuad(base, ident, 0f)
    }

    @Test fun cornersToNdcMatchesLegacyBitForBit() {
        val corners = FloatArray(8)
        SceneTransformResolve.rectCornersPx(rect(), corners)
        val mine = FloatArray(8)
        SceneTransformResolve.cornersToNdc(corners, 1000, 500, mine)
        val legacy = SceneTextLayerLayout.ndcQuad(rect(), 1000, 500)!!
        assertQuad(legacy, mine, 0f)
    }

    @Test fun cornersToNdcDegradesOnBadCanvas() {
        val corners = floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f)
        val out = FloatArray(8) { 9f }
        SceneTransformResolve.cornersToNdc(corners, 0, 500, out)
        assertQuad(FloatArray(8), out, 0f)
    }

    @Test fun inPlaceCompositionIsSafe() {
        val buf = FloatArray(8)
        SceneTransformResolve.rectCornersPx(rect(), buf)
        SceneTransformResolve.applyStaticPx(buf, SceneLayerTransform(5, 5, 100, 0), 200f, 100f, buf)
        SceneTransformResolve.cornersToNdc(buf, 1000, 500, buf)
        val fresh = composed(rect(), SceneLayerTransform(5, 5, 100, 0))
        val expect = FloatArray(8)
        SceneTransformResolve.cornersToNdc(fresh, 1000, 500, expect)
        assertQuad(expect, buf, 0f)
    }

    // ---- Draw frame derivation + parity inverse ----

    @Test fun frameFromAxisRect() {
        val corners = composed(rect(), SceneLayerTransform.IDENTITY)
        val frame = SceneTransformResolve.drawFrameFromQuad(corners)
        assertEquals(200f, frame.cx, 1e-4f)
        assertEquals(100f, frame.cy, 1e-4f)
        assertEquals(100f, frame.halfW, 1e-4f)
        assertEquals(50f, frame.halfH, 1e-4f)
        assertEquals(0f, frame.rotDeg, 1e-4f)
    }

    @Test fun frameFromRotatedQuad() {
        val corners = composed(rect(), SceneLayerTransform(0, 0, 100, 90))
        val frame = SceneTransformResolve.drawFrameFromQuad(corners)
        assertEquals(200f, frame.cx, 1e-2f)
        assertEquals(100f, frame.cy, 1e-2f)
        // Rotation preserves edge lengths: the 200-wide edge stands
        // vertical now; rot=90 describes exactly that.
        assertEquals(100f, frame.halfW, 1e-2f)
        assertEquals(50f, frame.halfH, 1e-2f)
        assertEquals(90f, frame.rotDeg, 0.05f)
    }

    @Test fun frameRoundTripsEveryQuad() {
        val cases = listOf(
            SceneLayerTransform.IDENTITY,
            SceneLayerTransform(50, -20, 100, 0),
            SceneLayerTransform(0, 0, 200, 0),
            SceneLayerTransform(0, 0, 100, 90),
            SceneLayerTransform(10, 20, 50, 180),
            SceneLayerTransform(-30, 40, 150, 30)
        )
        for (static in cases) {
            val quad = composed(rect(), static)
            val frame = SceneTransformResolve.drawFrameFromQuad(quad)
            val back = FloatArray(8)
            SceneTransformResolve.frameCornersPx(frame, back)
            // Set comparison: 180° canonically swaps diagonal labels;
            // the drawn rect is identical either way.
            for (k in 0..3) {
                var best = Float.MAX_VALUE
                for (j in 0..3) {
                    val dx = back[k * 2] - quad[j * 2]
                    val dy = back[k * 2 + 1] - quad[j * 2 + 1]
                    val dist = dx * dx + dy * dy
                    if (dist < best) best = dist
                }
                assertTrue("case $static corner $k drifts", best <= 1e-4f)
            }
        }
    }

    @Test fun frameDegenerateIsZero() {
        val frame = SceneTransformResolve.drawFrameFromQuad(FloatArray(8))
        assertEquals(0f, frame.halfW, 0f)
        assertEquals(0f, frame.halfH, 0f)
        val nan = SceneTransformResolve.drawFrameFromQuad(FloatArray(8) { Float.NaN })
        assertEquals(0f, nan.cx, 0f)
    }

    // ---- Hit testing + picking ----

    @Test fun hitAxisAligned() {
        val quad = composed(rect(), SceneLayerTransform.IDENTITY)
        assertTrue(SceneTransformResolve.quadContainsPx(quad, 200f, 100f))
        assertTrue(SceneTransformResolve.quadContainsPx(quad, 100f, 50f))
        assertFalse(SceneTransformResolve.quadContainsPx(quad, 99f, 100f))
        assertFalse(SceneTransformResolve.quadContainsPx(quad, 200f, 151f))
    }

    @Test fun hitRotatedDiamond() {
        val square = SceneRectPx(0, 0, 100, 100)
        val quad = composed(square, SceneLayerTransform(0, 0, 100, 45))
        assertTrue(SceneTransformResolve.quadContainsPx(quad, 50f, 50f))
        // Pre-rotation corner (0,0) lies outside the rotated diamond.
        assertFalse(SceneTransformResolve.quadContainsPx(quad, 0f, 0f))
        // West vertex region stays inside.
        assertTrue(SceneTransformResolve.quadContainsPx(quad, 0f, 50f))
    }

    @Test fun hitDegenerateNeverThrows() {
        assertFalse(SceneTransformResolve.quadContainsPx(FloatArray(8), 0f, 0f))
        assertFalse(
            SceneTransformResolve.quadContainsPx(
                floatArrayOf(1f, 1f, 2f, 2f, 3f, 3f, 4f, 4f), Float.NaN, 0f
            )
        )
        assertFalse(
            SceneTransformResolve.quadContainsPx(FloatArray(8) { Float.NaN }, 0f, 0f)
        )
    }

    @Test fun pickTopmostFrontFirst() {
        val back = ScenePickQuad("b", composed(SceneRectPx(0, 0, 100, 100), SceneLayerTransform.IDENTITY))
        val front = ScenePickQuad("f", composed(SceneRectPx(50, 50, 150, 150), SceneLayerTransform.IDENTITY))
        val order = listOf(back, front)
        assertEquals("f", SceneTransformResolve.pickTopmost(order, 75f, 75f))
        assertEquals("b", SceneTransformResolve.pickTopmost(order, 25f, 25f))
        assertNull(SceneTransformResolve.pickTopmost(order, 500f, 500f))
    }

    @Test fun pickTopmostTieGoesToLater() {
        val x = ScenePickQuad("x", composed(rect(), SceneLayerTransform.IDENTITY))
        val y = ScenePickQuad("y", composed(rect(), SceneLayerTransform.IDENTITY))
        assertEquals("y", SceneTransformResolve.pickTopmost(listOf(x, y), 200f, 100f))
    }

    @Test fun pickTopmostRespectsRotation() {
        val diamond = ScenePickQuad(
            "d",
            composed(SceneRectPx(0, 0, 100, 100), SceneLayerTransform(0, 0, 100, 45))
        )
        assertEquals("d", SceneTransformResolve.pickTopmost(listOf(diamond), 50f, 50f))
        assertNull(SceneTransformResolve.pickTopmost(listOf(diamond), 0f, 0f))
    }

    // ---- Editor viewport (pure math; state stays in the editor) ----

    @Test fun defaultViewportMatchesLegacyMapping() {
        val vp = SceneEditorViewport.default(1920, 1080)
        for (x in listOf(0f, 960f, 1920f)) {
            assertEquals(x * 1280f / 1920f, vp.toScreenX(x, 1280f, 1920f), 1e-3f)
        }
        for (y in listOf(0f, 540f, 1080f)) {
            assertEquals(y * 720f / 1080f, vp.toScreenY(y, 720f, 1080f), 1e-3f)
        }
    }

    @Test fun viewportRoundTrips() {
        val vp = SceneEditorViewport(2f, 900f, 400f)
        for (p in listOf(0f to 0f, 1920f to 1080f, 123.5f to 456.25f)) {
            val sx = vp.toScreenX(p.first, 1280f, 1920f)
            val sy = vp.toScreenY(p.second, 720f, 1080f)
            assertEquals(p.first, vp.toCanvasX(sx, 1280f, 1920f), 1e-2f)
            assertEquals(p.second, vp.toCanvasY(sy, 720f, 1080f), 1e-2f)
        }
    }

    @Test fun zoomAtKeepsFocusAnchored() {
        val vp = SceneEditorViewport.default(1920, 1080)
        val before = vp.toCanvasX(800f, 1280f, 1920f) to vp.toCanvasY(300f, 720f, 1080f)
        val zoomed = vp.zoomAt(800f, 300f, 2f, 1280f, 720f, 1920f, 1080f)
        assertEquals(2f, zoomed.zoom, 0f)
        assertEquals(before.first, zoomed.toCanvasX(800f, 1280f, 1920f), 1e-2f)
        assertEquals(before.second, zoomed.toCanvasY(300f, 720f, 1080f), 1e-2f)
    }

    @Test fun zoomAtSurvivesZeroZoom() {
        val broken = SceneEditorViewport(0f, 960f, 540f)
        val fixed = broken.zoomAt(640f, 360f, 2f, 1280f, 720f, 1920f, 1080f)
        assertTrue(fixed.zoom.isFinite())
        assertTrue(fixed.centerX.isFinite())
        assertEquals(1f, fixed.zoom, 0f)
    }

    @Test fun zoomClamps() {
        val vp = SceneEditorViewport.default(1920, 1080)
        assertEquals(4f, vp.zoomAt(0f, 0f, 100f, 1280f, 720f, 1920f, 1080f).zoom, 0f)
        assertEquals(0.5f, vp.zoomAt(0f, 0f, 0.001f, 1280f, 720f, 1920f, 1080f).zoom, 0f)
        assertEquals(4f, SceneEditorViewport(99f, 0f, 0f).clampedZoom().zoom, 0f)
    }

    // ---- Codec v8: round-trip, migration, recovery ----

    @Test fun v10RoundTripPreservesTransform() {
        val original = StreamScene(
            "s", "S",
            listOf(layer(transform = SceneLayerTransform(50, -20, 200, 90)))
        )
        val encoded = SceneConfigCodec.encodeScene(original)
        assertTrue(encoded.startsWith("v10\n"))
        assertTrue(encoded.endsWith("\t50,-20,200,90\tfalse\t"))
        assertEquals(original, SceneConfigCodec.decodeScene(encoded))
    }

    @Test fun v10IdentityEncodesCompactly() {
        val encoded = SceneConfigCodec.encodeScene(StreamScene("s", "S", listOf(layer())))
        assertTrue(encoded.endsWith("\t0,0,100,0\tfalse\t"))
        assertEquals(
            SceneLayerTransform.IDENTITY,
            SceneConfigCodec.decodeScene(encoded)!!.layers.single().transform
        )
    }

    private fun downgrade(encodedV8: String, token: String, fields: Int, header: String): String {
        val lines = encodedV8.split("\n")
        return lines.mapIndexed { i, line ->
            when {
                i == 0 -> token
                line.startsWith("scene:") -> header
                line.startsWith("layer:") -> line.split("\t").take(fields).joinToString("\t")
                else -> line
            }
        }.joinToString("\n")
    }

    @Test fun v1ThroughV7MigrateToIdentity() {
        val v8 = SceneConfigCodec.encodeScene(StreamScene("s", "S", listOf(layer())))
        // (token, field count, header shape) per version.
        val versions = listOf(
            Triple("v1", 8, "scene:s\tS"),
            Triple("v2", 10, "scene:s\tS"),
            Triple("v3", 17, "scene:s\tS"),
            Triple("v4", 17, "scene:s\tS\tLANDSCAPE"),
            Triple("v5", 18, "scene:s\tS\tLANDSCAPE"),
            Triple("v6", 19, "scene:s\tS\tLANDSCAPE"),
            Triple("v7", 22, "scene:s\tS\tLANDSCAPE")
        )
        for ((token, fields, header) in versions) {
            val decoded = SceneConfigCodec.decodeScene(downgrade(v8, token, fields, header))
            assertNotNull("version $token", decoded)
            assertEquals(
                "version $token",
                SceneLayerTransform.IDENTITY,
                decoded!!.layers.single().transform
            )
        }
    }

    @Test fun corruptTransformRecoversToIdentityWithoutDropping() {
        val good = SceneConfigCodec.encodeScene(StreamScene("s", "S", listOf(layer())))
        for (bad in listOf("bogus", "1,2", "0,0,0,0", "0,0,999,0", "1,2,3,4,5", "")) {
            val corrupted = good.substringBeforeLast("\t") + "\t" + bad
            val decoded = SceneConfigCodec.decodeScene(corrupted)
            assertNotNull("token $bad", decoded)
            assertEquals("token $bad", 1, decoded!!.layers.size)
            assertEquals("token $bad", "Hi", decoded.layers.single().text)
            assertEquals(
                "token $bad",
                SceneLayerTransform.IDENTITY,
                decoded.layers.single().transform
            )
        }
    }

    // ---- resolve() integration ----

    private fun spec(
        id: String = "t",
        transform: SceneLayerTransform = SceneLayerTransform.IDENTITY,
        animation: SceneLayerAnimation? = null,
        enabled: Boolean = true,
        zOrder: Int = 1
    ): SceneOverlaySpec = SceneOverlaySpec.of(
        id, "Hi", SceneOverlayAnchor.TOP_LEFT, zOrder, 8, 1920, 1f, enabled,
        SceneLayerKind.TEXT, null,
        TEXT_COLOR_DEFAULT, null, 0, BORDER_COLOR_DEFAULT, 0, 0, SHADOW_COLOR_DEFAULT,
        SceneScaleMode.FIT, animation, transform
    )!!

    @Test fun specSanitizesTransform() {
        val parsed = SceneOverlaySpec.of(
            "t", "Hi", SceneOverlayAnchor.TOP_LEFT, 1, 8, 1920, 1f, true,
            SceneLayerKind.TEXT, null,
            TEXT_COLOR_DEFAULT, null, 0, BORDER_COLOR_DEFAULT, 0, 0, SHADOW_COLOR_DEFAULT,
            SceneScaleMode.FIT, null, SceneLayerTransform(0, 0, 999, 0)
        )!!
        assertEquals(SceneLayerTransform.IDENTITY, parsed.transform)
    }

    @Test fun resolveIdentityCarriesExactCorners() {
        val canvas = SceneCanvas(1000, 500)
        val entries = SceneOverlayStack.resolve(
            canvas, listOf(SceneOverlayLayerInput(spec(), SceneSizePx(200, 100)))
        )!!
        val entry = entries.single()
        val corners = FloatArray(8)
        SceneTransformResolve.rectCornersPx(entry.rectPx, corners)
        assertQuad(corners, entry.quadPx, 0f)
        val legacy = SceneTextLayerLayout.ndcQuad(entry.rectPx, 1000, 500)!!
        assertQuad(legacy, entry.ndcQuad, 0f)
    }

    @Test fun resolveTranslatedKnownNdc() {
        val canvas = SceneCanvas(1000, 500)
        val entries = SceneOverlayStack.resolve(
            canvas,
            listOf(
                SceneOverlayLayerInput(
                    spec(transform = SceneLayerTransform(50, 0, 100, 0)),
                    SceneSizePx(200, 100)
                )
            )
        )!!
        val entry = entries.single()
        // Anchor rect is (8,8,208,108); +50x shifts to x 58..258.
        assertQuad(
            floatArrayOf(58f, 108f, 258f, 108f, 58f, 8f, 258f, 8f),
            entry.quadPx,
            1e-3f
        )
        // NDC: nx=(x/1000)*2-1, ny=1-(y/500)*2.
        assertQuad(
            floatArrayOf(-0.884f, 0.568f, -0.484f, 0.568f, -0.884f, 0.968f, -0.484f, 0.968f),
            entry.ndcQuad,
            1e-5f
        )
        assertEquals(1f, entry.alpha, 0f)
    }

    @Test fun resolveRotatedKeepsOrderAndAlpha() {
        val canvas = SceneCanvas(1000, 500)
        val entries = SceneOverlayStack.resolve(
            canvas,
            listOf(
                SceneOverlayLayerInput(spec("a", zOrder = 1), SceneSizePx(200, 100)),
                SceneOverlayLayerInput(
                    spec("b", transform = SceneLayerTransform(0, 0, 100, 90), zOrder = 2),
                    SceneSizePx(200, 100)
                )
            )
        )!!
        assertEquals(listOf("a", "b"), entries.map { it.id })
        assertFalse(entries[0].quadPx.contentEquals(entries[1].quadPx))
    }

    // ---- Preview boxes + parity ----

    @Test fun previewBoxCarriesResolvedQuad() {
        val boxes = ScenePreviewBoxes.layout(
            1000, 500,
            listOf(
                SceneOverlayLayerInput(
                    spec(transform = SceneLayerTransform(50, 0, 100, 0)),
                    SceneSizePx(200, 100)
                )
            ),
            0L
        )!!
        val box = boxes.single()
        assertTrue(box.enabled)
        assertEquals(box.alpha, box.drawAlpha, 0f)
        assertQuad(
            floatArrayOf(0.058f, 0.216f, 0.258f, 0.216f, 0.058f, 0.016f, 0.258f, 0.016f),
            box.quad,
            1e-5f
        )
    }

    @Test fun previewGhostIsStaticOnly() {
        val anim = SceneLayerAnimation.of(
            SceneAnimPreset.SLIDE_IN_LEFT, 1000, 0, SceneAnimRepeat.ONCE, SceneAnimEasing.LINEAR
        )!!
        val boxes = ScenePreviewBoxes.layout(
            1000, 500,
            listOf(
                SceneOverlayLayerInput(
                    spec(animation = anim, enabled = false),
                    SceneSizePx(200, 100)
                )
            ),
            0L
        )!!
        val ghost = boxes.single()
        assertFalse(ghost.enabled)
        // Ghost ignores the slide (same quad as the static anchor box).
        val plain = ScenePreviewBoxes.layout(
            1000, 500,
            listOf(SceneOverlayLayerInput(spec(enabled = false), SceneSizePx(200, 100))),
            0L
        )!!.single()
        assertQuad(plain.quad, ghost.quad, 0f)
    }

    @Test fun previewSamplesFadeAlpha() {
        val anim = SceneLayerAnimation.of(
            SceneAnimPreset.FADE_IN, 1000, 0, SceneAnimRepeat.ONCE, SceneAnimEasing.LINEAR
        )!!
        val boxes = ScenePreviewBoxes.layout(
            1000, 500,
            listOf(SceneOverlayLayerInput(spec(animation = anim), SceneSizePx(200, 100))),
            500L
        )!!
        assertEquals(0.5f, boxes.single().drawAlpha, 1e-4f)
    }

    @Test fun previewSamplesSlideGeometry() {
        val anim = SceneLayerAnimation.of(
            SceneAnimPreset.SLIDE_IN_LEFT, 1000, 0, SceneAnimRepeat.ONCE, SceneAnimEasing.LINEAR
        )!!
        val boxes = ScenePreviewBoxes.layout(
            1000, 500,
            listOf(SceneOverlayLayerInput(spec(animation = anim), SceneSizePx(200, 100))),
            0L
        )!!
        // Phase 0: dx = -rect.right (8+200=208 → BL.x = 8-208 = -200).
        assertEquals(-200f / 1000f, boxes.single().quad[0], 1e-5f)
        assertEquals(boxes.single().alpha, boxes.single().drawAlpha, 0f)
    }

    @Test fun previewGlParityWithinOnePx() {
        val static = SceneLayerTransform(30, -15, 150, 30)
        val anim = SceneLayerAnimation.of(
            SceneAnimPreset.ZOOM, 1000, 0, SceneAnimRepeat.ONCE, SceneAnimEasing.LINEAR
        )!!
        val input = SceneOverlayLayerInput(spec(transform = static, animation = anim), SceneSizePx(200, 100))
        val boxes = ScenePreviewBoxes.layout(1000, 500, listOf(input), 400L)!!
        // GL path: same pure composition the renderer samples.
        val canvas = SceneCanvas(1000, 500)
        val rect = SceneOverlayStack.placeRect(canvas, input.measuredPx, input.spec)!!
        val phase = SceneAnimation.phaseAt(anim, 400L)!!
        val t = SceneAnimation.transformFor(
            anim.preset, SceneAnimation.ease(anim.easing, phase.phase01), rect, 1000, 500
        )
        val glPx = FloatArray(8)
        SceneTransformResolve.resolveComposedPx(rect, static, t, glPx)
        val box = boxes.single()
        for (i in 0..3) {
            val px = box.quad[i * 2] * 1000f
            val py = box.quad[i * 2 + 1] * 500f
            val dx = px - glPx[i * 2]
            val dy = py - glPx[i * 2 + 1]
            assertTrue("corner $i drifts ${dx},${dy}", dx * dx + dy * dy <= 1f)
        }
    }

    // ---- Structural pins: editor state never reaches output paths ----

    private fun source(relativeMainPath: String): String {
        val candidates = listOf(
            File("src/main/$relativeMainPath"),
            File("app/src/main/$relativeMainPath")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("transform structure test cannot find $relativeMainPath")
        return file.readText()
    }

    private fun compositorGl(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/scene/SceneCompositorGL.kt")

    private fun service(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt")

    private fun overlayStack(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/scene/SceneOverlayStack.kt")

    private fun sceneConfig(): String =
        source("java/com/jubersaleem/mobilegamingstreamer/scene/SceneConfig.kt")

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
        return dir.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }
            .sortedBy { it.path }.joinToString("\n") { it.readText() }
    }

    @Test fun glNeverReferencesEditorViewport() {
        assertFalse(compositorGl().contains("SceneEditorViewport"))
        assertFalse(compositorGl().contains("pickTopmost"))
        assertFalse(compositorGl().contains("selectedLayerId"))
    }

    @Test fun serviceNeverReferencesEditorState() {
        assertFalse(service().contains("SceneEditorViewport"))
        assertFalse(service().contains("Viewport"))
        assertFalse(service().contains("pickTopmost"))
    }

    @Test fun codecAndDeliveryNeverKnowTheViewport() {
        assertFalse(sceneConfig().contains("Viewport"))
        assertFalse(overlayStack().contains("Viewport"))
    }

    @Test fun editorOwnsViewportAndPicking() {
        assertTrue(studioUi().contains("SceneEditorViewport"))
        assertTrue(studioUi().contains("pickTopmost"))
    }

    @Test fun sharedCoreWiring() {
        assertTrue(overlayStack().contains("SceneTransformResolve"))
        assertTrue(compositorGl().contains("SceneTransformResolve"))
        // Full composition (static inner, animation outer) must be
        // wired into the GL animated-sample path — not just the
        // video-content static path.
        assertTrue(compositorGl().contains("resolveComposedPx"))
        assertTrue(studioUi().contains("SceneTransformResolve"))
    }
}
