package com.jubersaleem.mobilegamingstreamer

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Clay lighting, ported from ProGlassAutomation 3.0 (branch ThemeStudio-9):
 *   Theme/ThemeClaymorphism/step1.e.11.ClayLightingModel.cs
 *   Theme/ThemeClaymorphism/step1.e.12.ClayBevelRenderer.cs
 *   Theme/ThemeClaymorphism/step1.e.10.ClayGeometry.cs
 *   Theme/ThemeClaymorphism/ThemeClaymorphism.{Light,Dark}.Extras.xaml (tokens)
 *
 * Pure Kotlin on purpose: no Android or Compose types, so the same maths runs
 * as a JVM unit test. Colours are packed ARGB ints. Lengths are in px; the
 * caller converts dp with the screen density.
 */

/** Colour and light parameters for one clay material (ProGlass ClayMaterialSettings). */
internal class ClayMaterialSettings(
    val fill: Int,
    val shadow: Int,
    val bevelWidth: Double,
    val lightAngle: Double,
    val lightElevation: Double,
    val highlight: Double,
    val shade: Double,
    val gloss: Double,
    val glossFocus: Double,
    val curvature: Double,
    val balanced: Boolean,
    val recessed: Boolean
)

/** One nine-slice patch: pixels drawn into the rect (left, top, width, height), in px. */
internal class ClayPatch(
    val left: Double,
    val top: Double,
    val width: Double,
    val height: Double,
    val pixelWidth: Int,
    val pixelHeight: Int,
    val pixels: IntArray
)

internal object ClayMath {
    fun clamp(value: Double, low: Double, high: Double): Double =
        if (value < low) low else if (value > high) high else value

    /** Mix two ARGB colours. The result is opaque, as in ProGlass ClayColor.Mix. */
    fun mix(a: Int, b: Int, amount: Double): Int {
        val t = clamp(amount, 0.0, 1.0)
        fun channel(shift: Int): Int {
            val x = (a shr shift) and 0xFF
            val y = (b shr shift) and 0xFF
            return (x + (y - x) * t).toInt()
        }
        return (0xFF shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    /**
     * ProGlass ClayGeometry.Normalize: cap each radius, then shrink any side whose
     * two radii do not fit. Radii are ordered TL, TR, BR, BL.
     */
    fun normalizeRadii(width: Double, height: Double, radii: DoubleArray, limit: Double): DoubleArray {
        val cap = max(0.0, min(limit, min(width, height) * 0.45))
        val r = DoubleArray(4) { min(radii[it], cap) }
        var scale = 1.0
        fun fit(available: Double, sum: Double) {
            if (sum > 0) scale = min(scale, available / sum)
        }
        fit(width, r[0] + r[1])   // top edge
        fit(width, r[3] + r[2])   // bottom edge
        fit(height, r[0] + r[3])  // left edge
        fit(height, r[1] + r[2])  // right edge
        return DoubleArray(4) { r[it] * scale }
    }
}

/**
 * Analytic rounded-surface lighting. A quarter-round bevel gives a 3D normal;
 * diffuse light and a view-facing specular lobe are evaluated against a flat
 * centre. Pixels outside the rounded outline are fully transparent.
 */
internal class ClayLightingModel(
    private val width: Double,
    private val height: Double,
    radii: DoubleArray,
    private val material: ClayMaterialSettings,
    normalizeLimit: Double
) {
    private val r: DoubleArray = ClayMath.normalizeRadii(width, height, radii, normalizeLimit)
    private val focus: Double = ClayMath.clamp(material.glossFocus, 4.0, 96.0)
    private val lx: Double
    private val ly: Double
    private val lz: Double
    private val hx: Double
    private val hy: Double
    private val hz: Double
    private val lightPlanar: Double
    private val halfPlanar: Double
    private val flatSpecular: Double
    private val light: Int
    private val shadeColor: Int

    init {
        val angle = material.lightAngle * PI / 180
        val elevation = ClayMath.clamp(material.lightElevation, 15.0, 80.0) * PI / 180
        lx = cos(angle) * cos(elevation)
        ly = -sin(angle) * cos(elevation)
        lz = sin(elevation)
        val length = sqrt(lx * lx + ly * ly + (1 + lz) * (1 + lz))
        hx = lx / length
        hy = ly / length
        hz = (1 + lz) / length
        lightPlanar = sqrt(lx * lx + ly * ly)
        halfPlanar = sqrt(hx * hx + hy * hy)
        flatSpecular = hz.pow(focus)
        light = ClayMath.mix(material.fill, 0xFFFFFF, 0.94)
        shadeColor = ClayMath.mix(material.fill, material.shadow, 0.8)
    }

    /** ARGB colour at (x, y) px. Fully transparent outside the rounded outline. */
    fun sample(x: Double, y: Double): Int {
        val (distance, ox, oy) = boundary(x, y)
        if (distance < 0) return 0
        val bevel = min(max(0.0, material.bevelWidth), min(width, height) * 0.24)
        if (bevel <= 0 || distance >= bevel) return material.fill
        val t = ClayMath.clamp(distance / bevel, 0.0, 1.0)
        val slope = t.pow(ClayMath.clamp(material.curvature, 0.5, 2.0)) * PI / 2
        val horizontal = cos(slope)
        val nz = sin(slope)
        val sign = if (material.recessed) -1.0 else 1.0
        val nx = ox * horizontal * sign
        val ny = oy * horizontal * sign
        val dot: Double
        val specular: Double
        if (material.balanced) {
            val flip = if (material.recessed) -1.0 else 1.0
            dot = flip * horizontal * lightPlanar + nz * lz
            specular = flip * horizontal * halfPlanar + nz * hz
        } else {
            dot = nx * lx + ny * ly + nz * lz
            specular = nx * hx + ny * hy + nz * hz
        }
        val diffuse = dot - lz
        val bright = max(0.0, diffuse) / max(0.1, 1 - lz) * material.highlight
        val dark = max(0.0, -diffuse) / max(0.1, lz) * material.shade
        val shine = max(0.0, max(0.0, specular).pow(focus) - flatSpecular) * material.gloss
        var result = ClayMath.mix(material.fill, shadeColor, ClayMath.clamp(dark, 0.0, 0.85))
        result = ClayMath.mix(result, light, ClayMath.clamp(bright + shine, 0.0, 0.92))
        return (material.fill and -0x1000000) or (result and 0xFFFFFF)
    }

    /** Distance to the outline (negative outside), and the outward normal direction. */
    private fun boundary(x: Double, y: Double): Triple<Double, Double, Double> {
        fun corner(cx: Double, cy: Double, radius: Double): Triple<Double, Double, Double> {
            val dx = x - cx
            val dy = y - cy
            val length = sqrt(dx * dx + dy * dy)
            return if (length > 0.00001) Triple(radius - length, dx / length, dy / length)
            else Triple(radius, 0.0, -1.0)
        }
        val tl = r[0]
        val tr = r[1]
        val br = r[2]
        val bl = r[3]
        if (x < tl && y < tl) return corner(tl, tl, tl)
        if (x > width - tr && y < tr) return corner(width - tr, tr, tr)
        if (x > width - br && y > height - br) return corner(width - br, height - br, br)
        if (x < bl && y > height - bl) return corner(bl, height - bl, bl)
        var distance = x
        var nx = -1.0
        var ny = 0.0
        fun edge(candidate: Double, ex: Double, ey: Double) {
            if (candidate < distance) {
                distance = candidate
                nx = ex
                ny = ey
            }
        }
        edge(width - x, 1.0, 0.0)
        edge(y, 0.0, -1.0)
        edge(height - y, 0.0, 1.0)
        return Triple(distance, nx, ny)
    }
}

/**
 * The bevel as nine-slice patches (ProGlass ClayBevelRenderer.Draw). Corners
 * are sampled 1:1 in px and capped at 128 px per side. Edge strips are one
 * pixel across and are stretched by the caller; they are constant along their
 * length, so this is exact, not an approximation.
 */
internal object ClayBevel {
    private const val MAX_PATCH_PIXELS = 128

    fun patches(
        width: Double,
        height: Double,
        radii: DoubleArray,
        material: ClayMaterialSettings,
        normalizeLimit: Double
    ): List<ClayPatch> {
        if (material.bevelWidth <= 0 || (material.fill ushr 24) == 0) return emptyList()
        val model = ClayLightingModel(width, height, radii, material, normalizeLimit)
        val r = ClayMath.normalizeRadii(width, height, radii, normalizeLimit)
        val depth = min(max(0.0, material.bevelWidth), min(width, height) * 0.24)
        val tl = max(r[0], depth)
        val tr = max(r[1], depth)
        val br = max(r[2], depth)
        val bl = max(r[3], depth)
        val out = ArrayList<ClayPatch>(8)

        fun patch(left: Double, top: Double, w: Double, h: Double, stripX: Boolean, stripY: Boolean) {
            if (w <= 0 || h <= 0) return
            val pw = if (stripX) 1 else min(MAX_PATCH_PIXELS, max(1, ceil(w).toInt()))
            val ph = if (stripY) 1 else min(MAX_PATCH_PIXELS, max(1, ceil(h).toInt()))
            val pixels = IntArray(pw * ph)
            for (py in 0 until ph) {
                for (px in 0 until pw) {
                    pixels[py * pw + px] = model.sample(
                        left + (px + 0.5) * w / pw,
                        top + (py + 0.5) * h / ph
                    )
                }
            }
            out.add(ClayPatch(left, top, w, h, pw, ph, pixels))
        }

        patch(0.0, 0.0, tl, tl, stripX = false, stripY = false)                                  // TL corner
        patch(width - tr, 0.0, tr, tr, stripX = false, stripY = false)                           // TR corner
        patch(width - br, height - br, br, br, stripX = false, stripY = false)                   // BR corner
        patch(0.0, height - bl, bl, bl, stripX = false, stripY = false)                          // BL corner
        patch(tl, 0.0, max(0.0, width - tl - tr), depth, stripX = true, stripY = false)          // top edge
        patch(bl, height - depth, max(0.0, width - bl - br), depth, stripX = true, stripY = false) // bottom edge
        patch(0.0, tl, depth, max(0.0, height - tl - bl), stripX = false, stripY = true)         // left edge
        patch(width - depth, tr, depth, max(0.0, height - tr - br), stripX = false, stripY = true) // right edge
        return out
    }
}

/** One ProGlass DropShadowEffect. depthDp 0 is the ambient layer (no offset). */
data class ClayShadowLayer(
    val blurDp: Double,
    val depthDp: Double,
    val directionDeg: Double,
    val opacity: Double
)

/**
 * The token set for one theme, from ThemeClaymorphism.{Light,Dark}.Extras.xaml.
 * Only tokens that the ProGlass sources consume are present. The glow and
 * pressed-shade tokens have no consumer in the files read, so they are omitted.
 */
data class ClayTokens(
    val shadowColor: Int,
    val highlightColor: Int,
    val shadeColor: Int,
    val edgeColor: Int,
    val highlight: Double,
    val shade: Double,
    val lightAngle: Double,
    val lightElevation: Double,
    val curvature: Double,
    val gloss: Double,
    val glossFocus: Double,
    val rimOpacity: Double,
    val lineWidth: Double,
    val insetCard: Double,
    val insetControl: Double,
    val insetChip: Double,
    val cardAmbient: ClayShadowLayer,
    val cardShadow: ClayShadowLayer,
    val controlAmbient: ClayShadowLayer,
    val controlShadow: ClayShadowLayer,
    val liftShadow: ClayShadowLayer
)

/** ProGlass Claymorphism Light tokens (ThemeClaymorphism.Light.Extras.xaml). */
internal val ClayLightTokens = ClayTokens(
    shadowColor = 0xFFA89CBC.toInt(),
    highlightColor = 0xFFFFFFFF.toInt(),
    shadeColor = 0xFF675080.toInt(),
    edgeColor = 0xFF5A5478.toInt(),
    highlight = 0.58,
    shade = 0.22,
    lightAngle = 135.0,
    lightElevation = 45.0,
    curvature = 1.2,
    gloss = 0.22,
    glossFocus = 28.0,
    rimOpacity = 0.35,
    lineWidth = 1.0,
    insetCard = 12.0,
    insetControl = 5.0,
    insetChip = 2.0,
    cardAmbient = ClayShadowLayer(24.0, 0.0, 0.0, 0.08),
    cardShadow = ClayShadowLayer(14.0, 3.0, 315.0, 0.20),
    controlAmbient = ClayShadowLayer(14.0, 0.0, 0.0, 0.06),
    controlShadow = ClayShadowLayer(10.0, 2.0, 315.0, 0.16),
    liftShadow = ClayShadowLayer(18.0, 5.0, 315.0, 0.24)
)

/**
 * ProGlass Claymorphism Dark tokens, cooled for the true-black dark root. The shadow is a
 * near-black cool value so clay bevels read against the black background, and the highlight
 * and edge are cool greys instead of the previous warm tan, matching the Lavender Clay dark
 * identity. Lighting maths is unchanged; only the colour tokens are cooled.
 */
internal val ClayDarkTokens = ClayTokens(
    shadowColor = 0xFF050507.toInt(),
    highlightColor = 0xFF3A3A48.toInt(),
    shadeColor = 0xFF050507.toInt(),
    edgeColor = 0xFF3A3A48.toInt(),
    highlight = 0.26,
    shade = 0.40,
    lightAngle = 135.0,
    lightElevation = 45.0,
    curvature = 1.2,
    gloss = 0.22,
    glossFocus = 28.0,
    rimOpacity = 0.35,
    lineWidth = 1.0,
    insetCard = 12.0,
    insetControl = 5.0,
    insetChip = 2.0,
    cardAmbient = ClayShadowLayer(24.0, 0.0, 0.0, 0.30),
    cardShadow = ClayShadowLayer(14.0, 3.0, 315.0, 0.42),
    controlAmbient = ClayShadowLayer(14.0, 0.0, 0.0, 0.22),
    controlShadow = ClayShadowLayer(10.0, 2.0, 315.0, 0.34),
    liftShadow = ClayShadowLayer(18.0, 5.0, 315.0, 0.50)
)
