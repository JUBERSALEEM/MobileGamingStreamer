package com.jubersaleem.mobilegamingstreamer

/**
 * Color plates: curated accent palettes that re-skin the whole app.
 *
 * ## What a plate is (and is not)
 *
 * A plate overrides the ACCENT system — primary (buttons, GO LIVE, the
 * floating LIVE dot), secondary and the informational accent — in BOTH
 * the light and the dark clay theme, plus the floating HUD's brand
 * gradient (the app-icon badge / badge family on the dashboard pill).
 * Surfaces, text, shadows and the semantic status colours (success /
 * warning / danger) stay the ProGlass clay values: a plate changes how
 * the app FEELS, never whether a status reads truthfully.
 *
 * ## Why pure Kotlin
 *
 * The specs carry plain ARGB ints — no Compose, no Android — so the
 * registry, the persistence vocabulary and the contrast rules are all
 * unit-tested in the JVM harness. The Compose adapter
 * (`ColorPlateTheme.kt`) converts a spec to an [MgsPalette]; the
 * overlay service converts it to `DashboardColors`.
 *
 * ## Contrast contract (test-enforced)
 *
 * - `primaryInk` on `primarySoft` ≥ 4.5:1 in BOTH modes (accent text on
 *   its soft surface must be readable).
 * - `onPrimary` on `primary` ≥ 3.0:1 in BOTH modes (button labels).
 * - White on `hudMid` ≥ 2.5:1 (the launcher icon over the badge).
 */
data class ColorPlateSpec(
    /** Stable id persisted in prefs ("CLAY", "VIOLET", …). */
    val id: String,
    /** Picker label. */
    val label: String,
    /** One-line picker hint. */
    val hint: String,
    // ---- light-mode accents ----
    val lightPrimary: Int,
    val lightPrimaryDeep: Int,
    val lightPrimaryInk: Int,
    val lightPrimarySoft: Int,
    val lightOnPrimary: Int,
    val lightSecondary: Int,
    val lightSecondaryDeep: Int,
    val lightSecondaryInk: Int,
    val lightAccent: Int,
    val lightAccentDeep: Int,
    val lightAccentSoft: Int,
    // ---- dark-mode accents ----
    val darkPrimary: Int,
    val darkPrimaryDeep: Int,
    val darkPrimaryInk: Int,
    val darkPrimarySoft: Int,
    val darkOnPrimary: Int,
    val darkSecondary: Int,
    val darkSecondaryDeep: Int,
    val darkSecondaryInk: Int,
    val darkAccent: Int,
    val darkAccentDeep: Int,
    val darkAccentSoft: Int,
    // ---- the floating HUD's brand gradient (top → mid → bottom) ----
    val hudTop: Int,
    val hudMid: Int,
    val hudBottom: Int
) {
    /** The shipped look: the ProGlass clay accents, unchanged. */
    val isDefault: Boolean get() = id == ColorPlateRegistry.DEFAULT_ID
}

/** The registry: the curated plates, their order, and the prefs vocabulary. */
object ColorPlateRegistry {

    val DEFAULT_ID = "CLAY"

    /** The shipped clay look (rose-red primary), both modes. */
    private val CLAY = ColorPlateSpec(
        id = "CLAY",
        label = "Clay Rose",
        hint = "The shipped look — warm rose-red on clay.",
        lightPrimary = 0xFFC81E1E.toInt(),
        lightPrimaryDeep = 0xFF8E1414.toInt(),
        lightPrimaryInk = 0xFFA81818.toInt(),
        lightPrimarySoft = 0xFFFFE8E0.toInt(),
        lightOnPrimary = 0xFFFFFFFF.toInt(),
        lightSecondary = 0xFF10603D.toInt(),
        lightSecondaryDeep = 0xFF10603D.toInt(),
        lightSecondaryInk = 0xFF10603D.toInt(),
        lightAccent = 0xFF2158A8.toInt(),
        lightAccentDeep = 0xFF2158A8.toInt(),
        lightAccentSoft = 0xFFD6E8FF.toInt(),
        darkPrimary = 0xFFFF8A80.toInt(),
        darkPrimaryDeep = 0xFFE07068.toInt(),
        darkPrimaryInk = 0xFFFF8A80.toInt(),
        darkPrimarySoft = 0xFF4A342C.toInt(),
        darkOnPrimary = 0xFF2A1814.toInt(),
        darkSecondary = 0xFF5EE0C0.toInt(),
        darkSecondaryDeep = 0xFF5EE0C0.toInt(),
        darkSecondaryInk = 0xFF5EE0C0.toInt(),
        darkAccent = 0xFFB8A8FF.toInt(),
        darkAccentDeep = 0xFFB8A8FF.toInt(),
        darkAccentSoft = 0xFF2A2450.toInt(),
        hudTop = 0xFFFF5874.toInt(),
        hudMid = 0xFFE11D48.toInt(),
        hudBottom = 0xFFBE123C.toInt()
    )

    private val VIOLET = ColorPlateSpec(
        id = "VIOLET",
        label = "Violet Haze",
        hint = "Deep violet accents with a cyan partner.",
        lightPrimary = 0xFF6D28D9.toInt(),
        lightPrimaryDeep = 0xFF5B21B6.toInt(),
        lightPrimaryInk = 0xFF5B21B6.toInt(),
        lightPrimarySoft = 0xFFEDE9FE.toInt(),
        lightOnPrimary = 0xFFFFFFFF.toInt(),
        lightSecondary = 0xFF0E7490.toInt(),
        lightSecondaryDeep = 0xFF0E7490.toInt(),
        lightSecondaryInk = 0xFF0E7490.toInt(),
        lightAccent = 0xFF7C3AED.toInt(),
        lightAccentDeep = 0xFF6D28D9.toInt(),
        lightAccentSoft = 0xFFEDE9FE.toInt(),
        darkPrimary = 0xFFC4B5FD.toInt(),
        darkPrimaryDeep = 0xFFA78BFA.toInt(),
        darkPrimaryInk = 0xFFC4B5FD.toInt(),
        darkPrimarySoft = 0xFF2E1065.toInt(),
        darkOnPrimary = 0xFF1E1033.toInt(),
        darkSecondary = 0xFF67E8F9.toInt(),
        darkSecondaryDeep = 0xFF67E8F9.toInt(),
        darkSecondaryInk = 0xFF67E8F9.toInt(),
        darkAccent = 0xFFA78BFA.toInt(),
        darkAccentDeep = 0xFF8B5CF6.toInt(),
        darkAccentSoft = 0xFF312E81.toInt(),
        hudTop = 0xFFA78BFA.toInt(),
        hudMid = 0xFF7C3AED.toInt(),
        hudBottom = 0xFF6D28D9.toInt()
    )

    private val OCEAN = ColorPlateSpec(
        id = "OCEAN",
        label = "Ocean Deep",
        hint = "Sky-blue accents with a teal partner.",
        lightPrimary = 0xFF0369A1.toInt(),
        lightPrimaryDeep = 0xFF075985.toInt(),
        lightPrimaryInk = 0xFF075985.toInt(),
        lightPrimarySoft = 0xFFE0F2FE.toInt(),
        lightOnPrimary = 0xFFFFFFFF.toInt(),
        lightSecondary = 0xFF0F766E.toInt(),
        lightSecondaryDeep = 0xFF0F766E.toInt(),
        lightSecondaryInk = 0xFF0F766E.toInt(),
        lightAccent = 0xFF0284C7.toInt(),
        lightAccentDeep = 0xFF0369A1.toInt(),
        lightAccentSoft = 0xFFE0F2FE.toInt(),
        darkPrimary = 0xFF7DD3FC.toInt(),
        darkPrimaryDeep = 0xFF38BDF8.toInt(),
        darkPrimaryInk = 0xFF7DD3FC.toInt(),
        darkPrimarySoft = 0xFF082F49.toInt(),
        darkOnPrimary = 0xFF0C1B2A.toInt(),
        darkSecondary = 0xFF5EEAD4.toInt(),
        darkSecondaryDeep = 0xFF5EEAD4.toInt(),
        darkSecondaryInk = 0xFF5EEAD4.toInt(),
        darkAccent = 0xFF38BDF8.toInt(),
        darkAccentDeep = 0xFF0EA5E9.toInt(),
        darkAccentSoft = 0xFF0C4A6E.toInt(),
        hudTop = 0xFF7DD3FC.toInt(),
        hudMid = 0xFF0EA5E9.toInt(),
        hudBottom = 0xFF0284C7.toInt()
    )

    private val EMERALD = ColorPlateSpec(
        id = "EMERALD",
        label = "Emerald Field",
        hint = "Rich green accents with an amber partner.",
        lightPrimary = 0xFF047857.toInt(),
        lightPrimaryDeep = 0xFF065F46.toInt(),
        lightPrimaryInk = 0xFF065F46.toInt(),
        lightPrimarySoft = 0xFFD1FAE5.toInt(),
        lightOnPrimary = 0xFFFFFFFF.toInt(),
        lightSecondary = 0xFFB45309.toInt(),
        lightSecondaryDeep = 0xFFB45309.toInt(),
        lightSecondaryInk = 0xFFB45309.toInt(),
        lightAccent = 0xFF059669.toInt(),
        lightAccentDeep = 0xFF047857.toInt(),
        lightAccentSoft = 0xFFD1FAE5.toInt(),
        darkPrimary = 0xFF6EE7B7.toInt(),
        darkPrimaryDeep = 0xFF34D399.toInt(),
        darkPrimaryInk = 0xFF6EE7B7.toInt(),
        darkPrimarySoft = 0xFF022C22.toInt(),
        darkOnPrimary = 0xFF0A1F18.toInt(),
        darkSecondary = 0xFFFCD34D.toInt(),
        darkSecondaryDeep = 0xFFFCD34D.toInt(),
        darkSecondaryInk = 0xFFFCD34D.toInt(),
        darkAccent = 0xFF34D399.toInt(),
        darkAccentDeep = 0xFF10B981.toInt(),
        darkAccentSoft = 0xFF064E3B.toInt(),
        hudTop = 0xFF6EE7B7.toInt(),
        hudMid = 0xFF10B981.toInt(),
        hudBottom = 0xFF059669.toInt()
    )

    private val SUNSET = ColorPlateSpec(
        id = "SUNSET",
        label = "Sunset Blaze",
        hint = "Hot orange accents with a rose partner.",
        lightPrimary = 0xFFC2410C.toInt(),
        lightPrimaryDeep = 0xFF9A3412.toInt(),
        lightPrimaryInk = 0xFF9A3412.toInt(),
        lightPrimarySoft = 0xFFFFEDD5.toInt(),
        lightOnPrimary = 0xFFFFFFFF.toInt(),
        lightSecondary = 0xFFBE185D.toInt(),
        lightSecondaryDeep = 0xFFBE185D.toInt(),
        lightSecondaryInk = 0xFFBE185D.toInt(),
        lightAccent = 0xFFEA580C.toInt(),
        lightAccentDeep = 0xFFC2410C.toInt(),
        lightAccentSoft = 0xFFFFEDD5.toInt(),
        darkPrimary = 0xFFFDBA74.toInt(),
        darkPrimaryDeep = 0xFFFB923C.toInt(),
        darkPrimaryInk = 0xFFFDBA74.toInt(),
        darkPrimarySoft = 0xFF431407.toInt(),
        darkOnPrimary = 0xFF2A1206.toInt(),
        darkSecondary = 0xFFF9A8D4.toInt(),
        darkSecondaryDeep = 0xFFF9A8D4.toInt(),
        darkSecondaryInk = 0xFFF9A8D4.toInt(),
        darkAccent = 0xFFFB923C.toInt(),
        darkAccentDeep = 0xFFF97316.toInt(),
        darkAccentSoft = 0xFF7C2D12.toInt(),
        hudTop = 0xFFFDBA74.toInt(),
        hudMid = 0xFFF97316.toInt(),
        hudBottom = 0xFFEA580C.toInt()
    )

    private val MIDNIGHT = ColorPlateSpec(
        id = "MIDNIGHT",
        label = "Midnight Steel",
        hint = "Monochrome steel — quiet, pro, no colour noise.",
        lightPrimary = 0xFF334155.toInt(),
        lightPrimaryDeep = 0xFF1E293B.toInt(),
        lightPrimaryInk = 0xFF1E293B.toInt(),
        lightPrimarySoft = 0xFFE2E8F0.toInt(),
        lightOnPrimary = 0xFFFFFFFF.toInt(),
        lightSecondary = 0xFF475569.toInt(),
        lightSecondaryDeep = 0xFF475569.toInt(),
        lightSecondaryInk = 0xFF475569.toInt(),
        lightAccent = 0xFF64748B.toInt(),
        lightAccentDeep = 0xFF475569.toInt(),
        lightAccentSoft = 0xFFE2E8F0.toInt(),
        darkPrimary = 0xFFCBD5E1.toInt(),
        darkPrimaryDeep = 0xFF94A3B8.toInt(),
        darkPrimaryInk = 0xFFCBD5E1.toInt(),
        darkPrimarySoft = 0xFF1E293B.toInt(),
        darkOnPrimary = 0xFF0F172A.toInt(),
        darkSecondary = 0xFF94A3B8.toInt(),
        darkSecondaryDeep = 0xFF94A3B8.toInt(),
        darkSecondaryInk = 0xFF94A3B8.toInt(),
        darkAccent = 0xFF94A3B8.toInt(),
        darkAccentDeep = 0xFF64748B.toInt(),
        darkAccentSoft = 0xFF334155.toInt(),
        hudTop = 0xFFCBD5E1.toInt(),
        hudMid = 0xFF64748B.toInt(),
        hudBottom = 0xFF475569.toInt()
    )

    /** The curated plates, in picker order. The default is first. */
    val ALL: List<ColorPlateSpec> = listOf(CLAY, VIOLET, OCEAN, EMERALD, SUNSET, MIDNIGHT)

    /** Case-insensitive lookup; null when unknown (callers fall back to [resolve]). */
    fun byId(id: String?): ColorPlateSpec? =
        ALL.firstOrNull { it.id.equals(id?.trim()?.uppercase(), ignoreCase = true) }

    /** Resolve any stored/raw id to a plate — never null, never a crash. */
    fun resolve(id: String?): ColorPlateSpec = byId(id) ?: ALL.first()

    /** ---- persistence vocabulary (the Activity owns SharedPreferences) ---- */

    const val KEY_COLOR_PLATE = "color_plate_v1"

    fun encode(id: String): String = id.trim().uppercase()

    /** Unknown or blank stored values always resolve to the default plate. */
    fun decode(raw: String?): String = byId(raw)?.id ?: DEFAULT_ID

    /** ---- pure contrast helpers (also the contract's enforcement math) ---- */

    /** WCAG relative luminance of an opaque ARGB int. */
    fun relativeLuminance(argb: Int): Double {
        fun channel(v: Int): Double {
            val c = (v and 0xFF) / 255.0
            return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        val r = channel(argb ushr 16)
        val g = channel(argb ushr 8)
        val b = channel(argb)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /** WCAG contrast ratio between two opaque ARGB ints (≥ 1.0). */
    fun contrastRatio(a: Int, b: Int): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        val lighter = maxOf(la, lb)
        val darker = minOf(la, lb)
        return (lighter + 0.05) / (darker + 0.05)
    }
}
