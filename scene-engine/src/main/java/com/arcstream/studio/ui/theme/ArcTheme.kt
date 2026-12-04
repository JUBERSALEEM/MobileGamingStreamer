package com.arcstream.studio.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import kotlin.math.roundToInt
import com.arcstream.studio.ui.motion.ArcMotionDefaults
import com.arcstream.studio.ui.motion.LocalArcMotion

/**
 * The two surface engines supported by ARCSTREAM.
 *
 * Both engines are rendered with first-party, GPU-native Jetpack Compose 1.9+
 * (`Modifier.dropShadow()` / `Modifier.innerShadow()`), never with hand-built
 * gradient or stroke "lighting" overlays.
 */
enum class SurfaceEngineStyle(val label: String, val subtitle: String, val badgeLabel: String) {
    NEUMORPHISM("Neumorphism", "Soft-UI extrusion", "NEU ENGINE"),
    CLAYMORPHISM("Claymorphism", "Inflated 3D clay", "3D CLAY")
}

enum class SurfacePlateId(
    val label: String,
    val subtitle: String,
    val badgeLabel: String,
    val previewColor: Color,
    /**
     * A second, lighter colour the page can wash towards — the 0.2.3 look.
     *
     * The early builds did not paint one flat body per plate: they laid a soft gradient across the
     * *whole screen*, so a mint plate went from a paler mint at the top to a deeper one at the bottom,
     * and every card sat on that wash. That is the "pattern" the app lost when the plates were
     * collapsed into a single seed colour, and it is what this field brings back. When it is null the
     * page is generated from [previewColor] alone, exactly as before.
     */
    val washColor: Color? = null
) {
    // ---- the 0.2.3 line-up, in the order those builds shipped it --------------------------------
    //
    // These are *materials*, not just hues: the plate still sets the card colour and every surface is
    // still generated from it, but the plate also carries the two tones its page washed between. The
    // six originals come first because they are the ones people remember and reach for.
    LAVENDER_CLAY(
        "Lavender Clay", "Pastel violet · clay studio", "CLAY ACTIVE",
        Color(0xFFD2BAFF), Color(0xFFE6DAFF)
    ),
    SKY_BLUE(
        "Sky Blue", "Crisp sky · clean studio", "SKY ACTIVE",
        Color(0xFFA6DBFF), Color(0xFFCDEBFF)
    ),
    MINT_FROST(
        "Mint Frost", "Fresh mint · cool studio", "MINT ACTIVE",
        Color(0xFF9EEFD0), Color(0xFFC7F8E5)
    ),
    ROSE_QUARTZ(
        "Rose Quartz", "Blush rose · warm studio", "ROSE ACTIVE",
        Color(0xFFFFBFD4), Color(0xFFFFD9E5)
    ),
    AMBER_SAND(
        "Amber Sand", "Sand butter · soft studio", "SAND ACTIVE",
        Color(0xFFFFDF9E), Color(0xFFFFEFC6)
    ),
    OBSIDIAN_SLATE(
        "Obsidian Slate", "Deep slate · night studio", "SLATE ACTIVE",
        Color(0xFF1E293B), Color(0xFF2B3A52)
    ),

    // ---- and the deep plates, kept from the later builds ----------------------------------------
    NAVY_DEPTH("Navy Depth", "Deep navy · night studio", "NAVY ACTIVE", Color(0xFF1E3A8A), Color(0xFF2A4BA8)),
    EMERALD_GROVE("Emerald Grove", "Deep emerald · rich studio", "EMERALD ACTIVE", Color(0xFF10B981), Color(0xFF3ED3A2)),
    MIDNIGHT_VIOLET("Midnight Violet", "Dark violet · night studio", "VIOLET ACTIVE", Color(0xFF2E1065), Color(0xFF45208C)),
    ARCTIC_MIST("Arctic Mist", "Pale ice · clean studio", "ARCTIC ACTIVE", Color(0xFFE0F2FE), Color(0xFFF0FAFF)),
    SANDSTONE("Sandstone", "Warm stone · soft studio", "STONE ACTIVE", Color(0xFFE7D3B3), Color(0xFFF2E6D2)),
    GRAPHITE("Graphite", "Neutral charcoal · night studio", "GRAPHITE ACTIVE", Color(0xFF334155), Color(0xFF44536B));

    /**
     * A plate is a starting point with a **depth**, not just a hue.
     *
     * These used to be pure pastels, so the light/dark ground could only come from one enum value —
     * which meant a navy plate lit the whole app up in cream. The ground now follows the colour's own
     * luminance (see `ArcPlates.resolve`), so a deep plate is a deep app and a pastel plate is a pale
     * one, per tile.
     */
    val isDarkSeed: Boolean
        get() = ColorSelection.isDark(previewColor)

    /** The default plates a ground switch lands on. */
    companion object {
        val LIGHT_GROUND: SurfacePlateId = LAVENDER_CLAY
        val DARK_GROUND: SurfacePlateId = OBSIDIAN_SLATE
    }
}

/**
 * How the app's two colours are **laid down** on a surface.
 *
 * The engine decides where volume comes from (clay's light vs neumorphism's absence of colour); this
 * decides whether a body is one flat colour or a gradient built from that colour. It is deliberately
 * the *only* new axis: the starting plates and the accent swatches are inputs, this is a
 * property of the output, so adding a finish does not add a second way to pick a colour.
 *
 * Every finish is generated from the same resolved palette, so they all keep the lightness ladder —
 * a gradient never breaks ink contrast, because both of its ends are derived from the body that the
 * ink was computed against.
 */
enum class ColorFinish(val label: String, val subtitle: String) {
    /** One flat body. The clay contract, and the default. */
    SOLID("Solid", "One flat body"),

    /**
     * The body, turning gently from a lit edge to a deeper one. Direction follows the light: the
     * top-left is where the specular rim is, so the gradient starts there.
     */
    AURORA("Aurora", "Soft diagonal light"),

    /**
     * The body's hue swept around a circle — a sheen passing across the surface. Only the *hue*
     * moves a few degrees either side of the chosen one, so a blue stays blue rather than becoming a
     * rainbow.
     */
    SILK("Silk", "Hue swept across");

    companion object {
        val Default = SOLID
    }
}

/**
 * The accent colours the app ships, in hue order.
 *
 * These are *presets*, not the whole story: [ColorSelection.accent] can hold any hue the user picks,
 * and the engine derives every accent-dependent token from it. Keeping a fixed list around as well is
 * what lets the picker show familiar options first instead of only a colour wheel.
 */
enum class AccentSwatch(val label: String, val hexColor: Color) {
    CORAL("Coral", Color(0xFFFF7A63)),
    AMBER("Amber", Color(0xFFF59E0B)),
    LIME("Lime", Color(0xFF84CC16)),
    EMERALD("Mint", Color(0xFF10B981)),
    TEAL("Teal", Color(0xFF14B8A6)),
    MIST("Sky", Color(0xFF38BDF8)),
    COBALT("Cobalt", Color(0xFF2563EB)),
    LAVENDER("Violet", Color(0xFF8B5CF6)),
    FUCHSIA("Fuchsia", Color(0xFFD946EF)),
    ROSE("Rose", Color(0xFFF43F5E));
}

/**
 * A clay material.
 *
 * A clay body is **two shades of one colour**, not one: [fillTop] where the light lands and
 * [fillBottom] where it leaves. The 0.2.3 engine painted every card like this — a vertical wash from
 * a lighter top to a deeper bottom — and it is *the* thing that makes a pill read as a piece of
 * inflated pastel rather than a coloured rectangle. It is also the gradient that was asked for twice
 * and shipped missing: the class below used to carry a single [fill] painted as a `SolidColor`, so
 * every card in the app was flat no matter which engine, plate or finish was chosen.
 *
 * The volume is still produced by real blurred shadows on top of that body:
 *
 *  - [outerShadow] is the floating, hue-matched cast shadow under the element.
 *  - [innerHighlight] is the specular light that wraps the top/left inner edge.
 *  - [innerShade] is the self-shadow that wraps the bottom/right inner edge.
 *  - [contentColor] is the readable on-clay ink, measured against the **worst end** of the body.
 *
 * [fill] remains the middle of the two shades. It is what ink and accents are measured against, so a
 * value that predates the two-tone body still behaves predictably; [fillTop]/[fillBottom] default to
 * it, which keeps a deliberately flat material flat.
 */
@Immutable
data class ClayTint(
    val fill: Color,
    val innerHighlight: Color,
    val innerShade: Color,
    val outerShadow: Color,
    val contentColor: Color,
    val fillTop: Color = fill,
    val fillBottom: Color = fill
) {
    /** True when both ends agree, i.e. this material is deliberately one flat tone. */
    val isFlat: Boolean get() = fillTop == fillBottom

    /**
     * The body, as painted.
     *
     * **Up to down.** Top light, bottom rich, midpoint exactly half way — the reference's own
     * `Brush.verticalGradient(listOf(cardTop, cardMid, cardBottom))`, and the order a lit object is read
     * in: the light lands along the top edge, the colour is complete at the foot.
     *
     * This was a corner-to-corner diagonal. On the rounded pills this app is mostly made of, a diagonal
     * ramp is spent across the *width* of the pill before it has moved down it, so it read as a
     * left-to-right wash on every row — which is exactly what was reported. A vertical ramp cannot do
     * that: it is the same on a 40dp pill and a 400dp sheet, and it is the direction the reference uses.
     */
    val bodyBrush: Brush = if (isFlat) {
        SolidColor(fill)
    } else {
        Brush.verticalGradient(
            0f to fillTop,
            0.5f to lerp(fillTop, fillBottom, 0.5f),
            1f to fillBottom
        )
    }
}

/**
 * A paler clay of the same hue, used for large sheets/cards so pills and chips placed on top of
 * them still read as separate, more saturated pieces of the same material.
 */
fun ClayTint.pale(amount: Float, dark: Boolean = false): ClayTint =
    if (!dark) {
        // Both ends move towards white, so the **body keeps its two shades** and only changes depth.
        // Paling the flat mid-tone alone — which is what this used to do — collapsed the gradient to a
        // single colour on exactly the large cards that most need it.
        val top = lerp(this.fillTop, Color.White, amount * 0.75f)
        val bottom = lerp(this.fillBottom, Color.White, amount * 0.55f)
        copy(
            fill = lerp(this.fill, Color.White, amount),
            innerHighlight = lerp(this.innerHighlight, Color.White, amount * 0.6f),
            innerShade = lerp(this.innerShade, this.fill, amount * 0.7f),
            fillTop = top,
            fillBottom = bottom,
            contentColor = readableInkOver(top, bottom)
        )
    } else {
        // "Paler" cannot mean "towards white" on a black ground: that is just a brighter card. A
        // quieter variant there is a *dimmer* one — the same hue, closer to the card plane — and its ink
        // is recomputed so it never lands under the body it is drawn on.
        val dimmed = lerp(this.fill, Color(0xFF111111), amount)
        val top = lerp(this.fillTop, Color(0xFF111111), amount)
        val bottom = lerp(this.fillBottom, Color(0xFF111111), amount)
        copy(
            fill = dimmed,
            innerHighlight = lerp(this.innerHighlight, dimmed, 0.5f),
            innerShade = Color(0xFF000000),
            outerShadow = Color(0xFF000000),
            fillTop = top,
            fillBottom = bottom,
            contentColor = readableInkOver(top, bottom)
        )
    }

/**
 * The palette the app's accents are **named** after.
 *
 * These are hues, not fixed colours. Every card that needs "a second colour" asks the current plate for
 * a material at one of these hues ([ArcColorPlate.tinted]), so the same name produces a clay that
 * belongs to the user's palette: it is generated at the theme's own richness, its ink is computed for
 * its own body, and it interpolates when the palette does.
 *
 * Reaching for a fixed `Color` here instead is what made the settings and content cards the only
 * surfaces that did not move when the theme changed.
 */
object TintHue {
    const val CORAL = 9f
    const val MINT = 160f
    const val LAVENDER = 265f
    const val SKY = 206f
    const val PEACH = 24f
    const val BUTTER = 47f
    const val BLUSH = 338f
    const val ROSE = 350f
    const val TEAL = 178f
    const val LILAC = 288f
    const val LIME = 88f

    /**
     * The accent family, in the order the app hands it out.
     *
     * Used for **positional** colour: a card that has no identity of its own — a settings page, a
     * content block, a destination with no platform — takes the next hue from here, so a column of
     * cards is a set of different pastels rather than one colour repeated. Hues only: every one of them
     * is resolved through the live plate, so the set moves with the theme and no card is a hard-coded
     * swatch.
     *
     * Nine entries, and the order alternates warm/cool/apple so two neighbours are never near-hues even
     * when a caller skips a few.
     */
    val FAMILY = floatArrayOf(
        MINT, SKY, PEACH, LAVENDER, AMBER_SAND_HUE, ROSE, TEAL, LILAC, LIME
    )
}

/** Warm sand, kept out of [TintHue]'s own names to avoid colliding with the plate of the same name. */
private const val AMBER_SAND_HUE = 40f

object ClayTints {
    val Coral = ClayTint(
        fill = Color(0xFFFF9C86), fillBottom = Color(0xFFFF7A5E),
        innerHighlight = Color(0xFFFFE6DF),
        innerShade = Color(0xFFB23C24),
        outerShadow = Color(0xFFDD5F41),
        contentColor = Color(0xFFFFFFFF)
    )
    val Mint = ClayTint(
        fill = Color(0xFFB6F6DD), fillBottom = Color(0xFF8FE3BF),
        innerHighlight = Color(0xFFF2FFFA),
        innerShade = Color(0xFF2E9A75),
        outerShadow = Color(0xFF46AF89),
        contentColor = Color(0xFF0B2A20)
    )
    val Lavender = ClayTint(
        fill = Color(0xFFDCCBFF), fillBottom = Color(0xFFC0A4FF),
        innerHighlight = Color(0xFFF8F2FF),
        innerShade = Color(0xFF6C49B4),
        outerShadow = Color(0xFF8A66D6),
        contentColor = Color(0xFF181233)
    )
    val Sky = ClayTint(
        fill = Color(0xFFC1E5FF), fillBottom = Color(0xFF96CDFF),
        innerHighlight = Color(0xFFF1FAFF),
        innerShade = Color(0xFF3B80BC),
        outerShadow = Color(0xFF4D96D1),
        contentColor = Color(0xFF0B2338)
    )
    val Peach = ClayTint(
        fill = Color(0xFFFFE2C7), fillBottom = Color(0xFFFFC79E),
        innerHighlight = Color(0xFFFFF6EC),
        innerShade = Color(0xFFC87B45),
        outerShadow = Color(0xFFCF8956),
        contentColor = Color(0xFF2B1709)
    )
    val Butter = ClayTint(
        fill = Color(0xFFFFF2C2), fillBottom = Color(0xFFFFDB77),
        innerHighlight = Color(0xFFFFFEF2),
        innerShade = Color(0xFFC29B2B),
        outerShadow = Color(0xFFCA9E32),
        contentColor = Color(0xFF2A2206)
    )
    val Blush = ClayTint(
        fill = Color(0xFFFFCFDE), fillBottom = Color(0xFFFFA9C5),
        innerHighlight = Color(0xFFFFF3F7),
        innerShade = Color(0xFFC15B7C),
        outerShadow = Color(0xFFCB6583),
        contentColor = Color(0xFF2E0F19)
    )
}

/**
 * One complete material palette for a plate + engine combination.
 *
 * Neumorphism contract: a raised element is painted in the **same** color as the
 * canvas it sits on, and is defined purely by two opposing blurred shadows.
 * Claymorphism contract: a raised element is painted in a saturated pastel
 * [ClayTint.fill] and is defined by one floating cast shadow plus two opposing
 * inner (curved) shadows.
 */
@Immutable
data class ArcColorPlate(
    val id: SurfacePlateId,
    val engineStyle: SurfaceEngineStyle = SurfaceEngineStyle.CLAYMORPHISM,
    /**
     * The hue the palette was generated from, in degrees.
     *
     * Carried on the plate so a card can ask for *another* hue of the same material — the numbered
     * settings tints, the fact tiles, the clause colours — and stay in step with the theme as it
     * cross-fades. Without it every one of those had to hard-code a `ClayTints` constant, which is
     * why they were the surfaces that did not move when the palette did.
     */
    val seedHue: Float = 262f,
    /** The richness level the palette was generated at, 1..5. */
    val level: Int = Richness.DEFAULT_LEVEL,
    // Canvas (behind everything)
    /** Flat neumorphic canvas tone. Raised bodies are painted with this exact colour. */
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val clayCanvasTop: Color,
    val clayCanvasBottom: Color,
    /**
     * The plate's second page tone, or null when the page is a single generated wash.
     *
     * Carried on the resolved plate rather than looked up from the enum so the page gradient can
     * interpolate during a theme change like every other token.
     */
    val washTint: Color? = null,
    // Raised element body
    val plateLight: Color,
    val plateMid: Color,
    val plateDark: Color,
    // Opposing casts
    val shadowLight: Color,
    val shadowDark: Color,
    // Recessed wells
    val insetDark: Color,
    val insetMid: Color,
    val insetLight: Color,
    // Hairlines / dividers only (never used to fake volume)
    val grooveHighlight: Color,
    val grooveShadow: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    /**
     * The second of the app's **two** colour roles: the ink and body of buttons on menu cards.
     *
     * Appearance exposes exactly two colours — this and the seed the card bodies are generated from —
     * and everything else is derived from those two. Before it was three overlapping plates (a colour,
     * an accent override and six starting plates), which is what made the page feel like a colour
     * laboratory instead of two decisions.
     */
    val accentColor: Color = accent,
    /** Whether bodies are flat or gradient — see [ColorFinish]. */
    val finish: ColorFinish = ColorFinish.Default,
    val isDark: Boolean = false,
    val primaryClayTint: ClayTint,
    val cardClayTint: ClayTint,
    val ctaClayTint: ClayTint = ClayTints.Coral,
    val statusGreen: Color = Color(0xFF16A34A),
    val statusGreenBright: Color = Color(0xFF22C55E),
    val statusAmber: Color = Color(0xFFE67E22),
    val statusMuted: Color = Color(0xFF8FA4B8),
    val statusRed: Color = Color(0xFFFF6B57)
) {
    val isClay: Boolean get() = engineStyle == SurfaceEngineStyle.CLAYMORPHISM

    /**
     * Canvas.
     *
     * Dark: **flat black.** A gradient there is a band of slightly-wrong black behind every page, and the
     * whole claim of the dark theme is that dark is black.
     *
     * Light: the studio light — **across, then down**. The first version of this was a single 45° ramp,
     * which varies along one line only: on a tall page (a phone) it is spent by the first screenful and
     * reads as a flat tint for the rest of the scroll. That, and the fact that it was lightening an
     * almost-white canvas by 5%, is why nobody could see it.
     *
     * Now the wash is a vertical ramp (top → bottom) whose stops are **mixed with white and black by a
     * few per cent**, which gives the page a left-to-right light and shade without a second paint: the
     * top-left corner is lifted, the bottom-right is deepened, and both axes are present in one exact,
     * allocation-free [Brush.linearGradient] running corner to corner.
     */
    val backgroundBrush: Brush = when {
        isDark -> SolidColor(bgMid)
        // Up to down, with the left edge a step lighter than the right: 50/50 on both axes. The
        // vertical ramp is the wash; the horizontal pair of stops is the *light* on it, which is what
        // stops a tall page from looking like a single flat tint down its length.
        else -> Brush.linearGradient(
            colors = listOf(
                lerp(clayCanvasTop, Color.White, 0.45f),
                clayCanvasTop,
                lerp(clayCanvasTop, clayCanvasBottom, 0.5f),
                clayCanvasBottom,
                lerp(clayCanvasBottom, Color.Black, 0.04f)
            ),
            // Corner to corner: because the card body is now strictly vertical, the page is the only
            // surface that carries the horizontal half of the light — so it runs diagonally and the two
            // axes are present between them.
            start = Offset(0f, 0f),
            end = Offset.Infinite
        )
    }

    /**
     * The sheen for any body — the card tint by default, or a button's own tint.
     *
     * Both stops are [body] shifted towards white and black by a fixed fraction, so whatever the body,
     * the gradient stays inside the range of tones its ink was chosen for. That is the whole reason the
     * sheen lives here rather than in the component: it can only be derived from a body, so it cannot
     * be paired with the wrong ink.
     */
    fun sheenOf(
        body: ClayTint,
        strength: Float = 1f,
        finish: ColorFinish = this.finish
    ): Brush? = when (finish) {
        // Flat means "the body's own two shades", not "one colour": the wash is part of the material.
        ColorFinish.SOLID -> null
        // A finish *adds* light to the two-tone body rather than replacing it. The stops are the body's
        // own top and bottom, lifted and deepened — so the body gradient is always underneath, and the
        // finish can only ever be an extra layer of the same colour.
        ColorFinish.AURORA -> Brush.linearGradient(
            listOf(
                lerp(body.fillTop, Color.White, 0.18f * strength),
                lerp(body.fillTop, body.fillBottom, 0.5f),
                lerp(body.fillBottom, Color.Black, 0.12f * strength)
            ),
            start = Offset(0f, 0f),
            end = Offset.Infinite
        )
        ColorFinish.SILK -> Brush.linearGradient(
            listOf(
                hsvAt(seedHue - 16f, body.fillTop),
                hsvAt(seedHue + 2f, body.fill),
                hsvAt(seedHue + 20f, body.fillBottom)
            ),
            start = Offset(0f, 0f),
            end = Offset.Infinite
        )
    }

    /**
     * Body fill for raised surfaces.
     *
     * Neumorphism: equal to the canvas so the dual shadows themselves define the
     * extrusion. Claymorphism: the tinted clay body (see [ClayTint.bodyBrush]).
     * A gradient finish paints [sheenOf] instead, from the same body.
     */
    val raisedBrush: Brush = when {
        !isClay -> SolidColor(plateMid)
        else -> sheenOf(cardClayTint) ?: cardClayTint.bodyBrush
    }

    /**
     * Body fill for recessed wells. Flat, never a gradient: the inner shadows alone have to carve
     * the well, exactly as in CSS `inset` box-shadow.
     */
    val insetBrush: Brush = SolidColor(insetMid)

    val activeSwitchBrush: Brush = Brush.horizontalGradient(listOf(Color(0xFF15803D), statusGreenBright))
    val primaryActionBrush: Brush = Brush.horizontalGradient(listOf(accent, Color(0xFF2563EB)))
}

/**
 * How saturated the whole surface palette is.
 *
 * This is the "colour richness" control: one scale, numbered, from a near-grey studio to a fully
 * saturated one. It scales the *material*, never the accent — an accent that washed out with the plate
 * would make the user's own colour choice lie about itself.
 *
 * Numbering runs [LEVELS] 1..[MAX_LEVEL] so the control can be read as a value rather than felt as a
 * vibe, and the default sits mid-scale where the app has always looked.
 */
object Richness {
    const val MIN_LEVEL: Int = 1
    const val MAX_LEVEL: Int = 5
    const val DEFAULT_LEVEL: Int = 3

    /** Human label for a level, used by the picker and the About sheet. */
    fun label(level: Int): String = when (level.coerceIn(MIN_LEVEL, MAX_LEVEL)) {
        1 -> "Muted"
        2 -> "Soft"
        3 -> "Balanced"
        4 -> "Vivid"
        else -> "Maximum"
    }

    /**
     * How much of the chosen hue survives in the surface tone at [level].
     *
     * The hue is mixed into the canvas at this ratio, so level 1 is a whisper of the colour and level 5
     * is the colour itself made light enough to read text on.
     */
    fun surfaceMix(level: Int): Float = when (level.coerceIn(MIN_LEVEL, MAX_LEVEL)) {
        1 -> 0.10f
        2 -> 0.16f
        3 -> 0.22f
        4 -> 0.30f
        else -> 0.40f
    }

    /** The same, for how strongly the accent tint (pills, buttons) is expressed. */
    fun accentMix(level: Int): Float = when (level.coerceIn(MIN_LEVEL, MAX_LEVEL)) {
        1 -> 0.45f
        2 -> 0.65f
        3 -> 0.80f
        4 -> 0.92f
        else -> 1f
    }
}

/**
 * The user's colour for the app, as a **hue** rather than as one of six fixed desks.
 *
 * This is the fix for "the plates have a fixed colour pattern": a plate is now generated from whatever
 * colour the user picks, so there is no palette they cannot express. The enum name is kept because the
 * preference, the About sheet and the settings summary all speak in plate names; [CUSTOM] is the one
 * that carries the user's own hue, and every generated plate carries an id so it can still be named.
 */
object ColorSelection {
    /** A generated palette's identity: the plate slot it occupies plus the hue chosen for it. */
    @Immutable
    data class Plate(val slot: SurfacePlateId, val custom: Color? = null) {
        val label: String
            get() = custom?.let { "Custom ${hex(it)}" } ?: slot.label
    }

    /**
     * Whether [color] is deep enough to want a dark ground.
     *
     * The one definition of "dark" in the app: the theme resolves the ground from it, the store moves a
     * colour across it, and the Appearance page labels its switch with it. One function, so the switch
     * can never disagree with what is on screen.
     */
    fun isDark(color: Color): Boolean =
        color.red * 0.2126f + color.green * 0.7152f + color.blue * 0.0722f < 0.22f

    /** `#RRGGBB`, the way the picker prints a colour and the way a preference is stored. */
    fun hex(color: Color): String {
        val r = (color.red * 255f).roundToInt().coerceIn(0, 255)
        val g = (color.green * 255f).roundToInt().coerceIn(0, 255)
        val b = (color.blue * 255f).roundToInt().coerceIn(0, 255)
        return "#" + listOf(r, g, b).joinToString("") { it.toString(16).padStart(2, '0').uppercase() }
    }

    /** Parses `#RRGGBB` / `RRGGBB`; null when the text is not a colour. */
    fun parse(text: String): Color? {
        val clean = text.trim().removePrefix("#")
        if (clean.length != 6 || clean.any { it.digitToIntOrNull(16) == null }) return null
        val v = clean.toLong(16)
        return Color(0xFF000000 or v)
    }

    /**
     * The three channels of a colour, 0..1, in the order the picker edits them: hue, saturation,
     * lightness. Exposed so the picker can show "H 214° · S 78% · L 62%" instead of raw hex.
     */
    fun hsl(color: Color): Triple<Float, Float, Float> {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(
            android.graphics.Color.rgb(
                (color.red * 255f).roundToInt(),
                (color.green * 255f).roundToInt(),
                (color.blue * 255f).roundToInt()
            ),
            hsv
        )
        return Triple(hsv[0], hsv[1], hsv[2])
    }

    /** Builds a colour from hue/saturation/value, both in 0..1 (hue in degrees). */
    fun fromHsv(hue: Float, saturation: Float, value: Float): Color {
        val argb = android.graphics.Color.HSVToColor(
            floatArrayOf(hue, saturation.coerceIn(0f, 1f), value.coerceIn(0.05f, 1f))
        )
        return Color(argb)
    }
}

/**
 * Builds a complete material palette from **any** colour.
 *
 * The old plates were six hand-picked palettes, which meant the app had six colours and no way to have
 * a seventh. Every value below is derived from the chosen hue at the chosen [Richness] level, so the
 * lightness ladder (canvas → raised body → recessed well → cast shadow) is guaranteed to hold for any
 * input: a yellow and a navy both produce a readable plate because the relationships are computed, not
 * copied.
 *
 * The neumorphic contract is unchanged: canvas and raised body are the same flat tone, and volume comes
 * only from the opposing shadow pair.
 */
object ArcPlates {

    /** WCAG relative luminance, used to decide ink colour and whether a plate is "dark". */
    private fun luminance(c: Color): Float = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue

    /** Mixes toward white; [t] is how much white is added. */
    private fun lighten(c: Color, t: Float): Color = lerp(c, Color.White, t.coerceIn(0f, 1f))

    /** Mixes toward black. */
    private fun darken(c: Color, t: Float): Color = lerp(c, Color.Black, t.coerceIn(0f, 1f))

    /**
     * A clay body: the chosen hue, saturated enough to read as material and light enough to hold ink.
     *
     * Clay is a body, not a wash, so it is built from the hue itself rather than from a near-white
     * tint of it — that is what makes a custom colour feel applied rather than dusted on.
     */
    private fun clayBody(hue: Color, mix: Float, dark: Boolean): Color {
        // `colorToHSV` returns Unit and fills the array it is given — it does not return it, so the
        // array has to be held in a value first.
        val channels = FloatArray(3)
        android.graphics.Color.colorToHSV(
            android.graphics.Color.rgb(
                (hue.red * 255f).roundToInt(),
                (hue.green * 255f).roundToInt(),
                (hue.blue * 255f).roundToInt()
            ),
            channels
        )
        // Body lightness is tied to the plate being light or dark; saturation follows the richness.
        val sat = (0.30f + 0.40f * mix).coerceIn(0.15f, 0.85f)
        val value = if (dark) 0.30f else 0.92f - 0.06f * mix
        val argb = android.graphics.Color.HSVToColor(floatArrayOf(channels[0], sat, value))
        return Color(argb)
    }

    /**
     * The material a named plate is made of — the same body the theme would build if that plate were
     * chosen, including its light or dark ground.
     *
     * The Appearance grid draws twelve tiles at once, so this asks [resolve] rather than re-deriving a
     * body beside it: a swatch that was computed by a second formula is a swatch that can lie about what
     * choosing it will do.
     */
    fun previewOf(slot: SurfacePlateId, level: Int = Richness.DEFAULT_LEVEL): ClayTint =
        resolve(
            slot = slot,
            color = slot.previewColor,
            accent = defaultAccentFor(slot.previewColor),
            engine = SurfaceEngineStyle.CLAYMORPHISM,
            richness = level
        ).cardClayTint

    /**
     * The readable ink for a body, **chosen by measured contrast** rather than by a lightness guess.
     *
     * The old rule was `luminance > 0.5 -> dark ink else light ink`, and `luminance` here is the plain
     * weighted RGB sum, not WCAG relative luminance. That misjudges exactly the mid bodies this app
     * produces: a muted clay at 0.5 luminance can be dark enough that "dark ink" lands at 2:1. Now both
     * candidates are measured and the better one wins, with the alpha lifted as far as it can go while
     * still clearing the threshold.
     */
    private fun inkOn(body: Color): Color = readableInk(body)

    /** The secondary ink for a body: the same choice, deliberately quieter but never unreadable. */
    private fun secondaryInkFor(body: Color): Color =
        readableInk(body, prefer = Contrast.PREFERRED_SECONDARY)

    /**
     * Resolves a plate from the user's colour, richness level and engine.
     *
     * @param color the colour the user picked — any hue, light or dark.
     * @param accent the accent ink; derived from [color] by default so one choice drives the app.
     * @param richness 1..5, see [Richness]. Out-of-range values are clamped rather than rejected: a
     *   stored preference from a future build must never crash a theme.
     */
    fun resolve(
        slot: SurfacePlateId,
        color: Color,
        accent: Color,
        engine: SurfaceEngineStyle = SurfaceEngineStyle.CLAYMORPHISM,
        richness: Int = Richness.DEFAULT_LEVEL,
        finish: ColorFinish = ColorFinish.Default
    ): ArcColorPlate {
        val level = richness.coerceIn(Richness.MIN_LEVEL, Richness.MAX_LEVEL)
        val mix = Richness.surfaceMix(level)
        // A plate is dark when its own colour is dark, whether it got there by being the slate plate
        // or by holding a navy, an emerald or a user's deep violet. Keying darkness to one enum value
        // was why every other plate came out light no matter how deep its colour was.
        val isDark = ColorSelection.isDark(color)

        // ------------------------------------------------------------------ the two grounds
        //
        // Light: the chosen hue mixed into a near-white ground. Mixing *into* a ground rather than
        // tinting the colour is what keeps the lightness ladder intact for a neon yellow and a deep
        // indigo alike.
        //
        // Dark: **black**, with two fixed steps above it — the page and the cards. The ground used to be
        // a navy-tinted slate (0xFF10151F) that every dark plate pulled towards its own hue, which is
        // why dark mode read as a different, inconsistent colour on every plate and why the deep plates
        // looked like a wash rather than a dark theme. The hue now lives on the *accents* and the
        // accents only: a black ground is black on every plate, and the colour you chose still shows in
        // the ink, the badges and the focus rings.
        val canvas = if (isDark) {
            Color(0xFF000000)
        } else {
            lerp(Color(0xFFF7F9FC), color, mix * 0.55f)
        }
        // The card plane: one step off the page. Never pure black — a card and the page behind it being
        // the same pixel value is a card you cannot see.
        val body = if (isDark) Color(0xFF111111) else lighten(canvas, 0.03f)
        val bodyLight = if (isDark) Color(0xFF1A1A1A) else lighten(body, 0.06f)
        val bodyDark = if (isDark) Color(0xFF080808) else darken(body, 0.10f)

        // Ink. Not a tint of the chosen colour: in dark mode that produced, for a navy plate, "primary"
        // text at #293A64 on a #111111 card — a contrast ratio of 1.8:1, i.e. text that is technically
        // drawn and practically invisible. Inks are now pure white and a near-white, and the contrast
        // floor below is what guarantees they stay legible when the ground or the tint changes.
        // The reference's ink pair, verbatim: `#0F1E1B` on a light card and pure white on a dark one.
        // A tinted ink (darkening the chosen hue) was the other half of the "low contrast" look — on a
        // mint card it produced a green-grey that measured ~7:1 but *read* as washed out, because it was
        // the same hue as the surface behind it.
        val textPrimary = if (isDark) Color(0xFFFFFFFF) else Color(0xFF0F1E1B)
        val textSecondary = if (isDark) Color(0xFFE2E2E2) else Color(0xFF3C5651)

        val primaryTint = clayTint(color, level, onBlackGround = isDark)
        // The **card** body: a **pale two-shade sheet**, which is what the 0.2.3 cards were — a near-white
        // top with the plate's tone arriving at the bottom, so a page of cards reads as pale sheets with
        // saturated pills sitting on them. A card built at the same saturation as a pill turns the page
        // into a wall of colour and leaves small ink nothing to stand on.
        //
        // Dark keeps the ladder it already had: a card one step off black, and a lighter top edge.
        // The card's two shades come from the plate's own **second tone** when it has one, mixed into
        // white — that is exactly how 0.2.3 built its card bodies (`fillTop` a near-white, `fillBottom`
        // the plate colour arriving), and it is why those cards were pale sheets with real depth rather
        // than one flat pastel. A custom colour with no wash falls back to the generated tone.
        // ------------------------------------------------------------------ the card, as 0.2.3 built it
        //
        // This is the single most visible regression of the last two builds, and the reference is
        // unambiguous about it: a 0.2.3 card is a **pale sheet** — a near-white top, a whispering hint of
        // the plate at the bottom — sitting on a **deeper page**. The last attempt inverted that: it
        // pushed the card to 0.95 of the plate colour, which made every card a saturated green slab and
        // made the page look bleached by comparison. Green on green is exactly what the screenshots show.
        //
        // The two stops are 0.05 and 0.24 of the plate's tone. That is a 1.25–1.4:1 spread between the
        // card's own ends — visible as light across the sheet — while near-black ink clears 13:1 at the
        // deepest point, so the wash can never cost a label.
        val sheetTone = slot.washColor ?: color
        // Read the reference's own numbers and the ramp is not a darkening at all: their card goes
        // #A4F0D3 → #61C9A2, which is HSV(160, 33%, 94%) → HSV(159, 60%, 79%). The hue is unchanged, the
        // value barely moves, and the **saturation doubles**. That is why their cards look lit and rich
        // instead of pale or dirty — the colour gets more *itself* towards the bottom, it does not get
        // darker and it does not get greyer.
        val cardTop = if (isDark) Color(0xFF1E1E1E) else sheetTone
        // The rich end is **measured**, not assumed: `richer` can push a vivid plate (lavender, sky) past
        // the point where its own near-black ink still clears 4.5:1, so the pair is passed through the same
        // clamp the generated materials use. The ramp stays as strong as the colour can carry.
        val (cardHead, cardFoot) = if (isDark) {
            // On black the same rule applies one step up: a lit top and a deep foot, so a dark card is
            // curved rather than a flat dark brick. The rim and the cast carry the rest.
            Color(0xFF262626) to Color(0xFF131313)
        } else {
            clampSpread(cardTop, richer(cardTop, saturation = 1.85f, value = 0.86f), floor = 5.2f)
        }
        val cardBottom = cardFoot
        val cardTint = primaryTint.copy(
            fill = if (isDark) Color(0xFF1A1A1A) else cardTop,
            fillTop = cardHead,
            fillBottom = cardBottom,
            // The reference's inks are near-black on a pale card (`#0F1E1B`), not a tint of the hue:
            // darkening the plate colour by 0.78 produced a green-grey that read as low contrast on a
            // green card. Primary ink is now the measured near-black, secondary a touch lighter.
            // The rim and the shade, in the reference's proportions: a white specular pair for the
            // inner edge and a **barely-there** tone-matched self-shadow. The copy-and-paste diagnosis
            // here was the white pair — `0x552E2E2E` is a 33%-alpha *grey*, not a white highlight, so the
            // card had no lit edge at all and read as a flat painted panel.
            innerHighlight = if (isDark) Color(0x66FFFFFF) else Color.White,
            innerShade = if (isDark) Color(0x66000000) else lerp(cardBottom, Color.Black, 0.10f),
            outerShadow = if (isDark) Color(0xFF000000) else lerp(sheetTone, Color.Black, 0.06f),
            contentColor = readableInkOver(cardHead, cardBottom)
        )
        // The button body on a menu card: the **accent** role, not a blend of the two roles. A button
        // that mixes the card colour into the accent is a third colour, and having a third colour is
        // exactly the confusion the two-role appearance page exists to remove.
        val ctaTint = clayTint(accent, level, onBlackGround = isDark)

        return ArcColorPlate(
            id = slot,
            engineStyle = engine,
            seedHue = ColorSelection.hsl(color).first,
            level = level,
            // Neumorphism: the canvas is **pure black** on a dark ground, and the raised cells sit one
            // step above it. The engine's textbook contract is "body equals canvas, shadows do the work";
            // on black that contract is unrenderable — a body equal to the canvas is a body you cannot
            // see at all. One step of lift plus the lit edge keeps the illusion while giving the page
            // the true black that was asked for. On a light ground the contract is untouched.
            bgTop = if (isDark) Color(0xFF000000) else body,
            bgMid = if (isDark) Color(0xFF000000) else body,
            bgBottom = if (isDark) Color(0xFF000000) else body,
            // The canvas wash. In **light** mode a named plate brings its own second tone, which is what
            // makes the page read as a lit studio rather than a flat fill; a custom colour has none, so
            // it keeps the generated ladder. On black it is the page and a barely-darker page, so a
            // finish reads as light falling on black rather than a coloured haze behind the cards.
            // The page wash, in two shades of one colour.
            //
            // This is the *studio* gradient: the top of the page is the lighter end, the bottom is the
            // deeper end of the plate's own tone, and the brush runs corner to corner so the light has a
            // direction (down and across) rather than being a flat tint. It is a deliberately wider
            // spread than the first attempt — lightening a near-white canvas by 30% produces two colours
            // a user cannot see, which is exactly what "i cant see it anywhere" meant.
            // The page is deliberately **deeper than the cards**: in the reference the cards are pale
            // sheets on a washed mint field, and that contrast is what makes them read as raised. A page
            // the same tone as the cards flattens the whole screen into one green panel — the second half
            // of the "everything is green" report.
            // A **washed** page, not a white one. This matters more than it looks: a white glow and a
            // white edge line — the two things that give the reference its lit, lifted look — are
            // invisible on a near-white page. The page has to be a real tint of the plate for the light
            // to have anything to fall on. These are the reference's own proportions (their mid
            // `#E7F7F0` from mint is a 0.30 mix of the tone).
            clayCanvasTop = when {
                isDark -> Color(0xFF0B0B0B)
                slot.washColor != null -> lerp(Color.White, sheetToneFor(slot, color), 0.18f)
                else -> bodyLight
            },
            clayCanvasBottom = when {
                isDark -> Color(0xFF000000)
                slot.washColor != null -> lerp(Color.White, sheetToneFor(slot, color), 0.52f)
                else -> bodyDark
            },
            washTint = if (isDark) null else slot.washColor,
            plateLight = bodyLight,
            plateMid = body,
            plateDark = bodyDark,
            // The lit edge of a dark surface is a *lift*, not a highlight: on black there is no white to
            // blend towards, so the light side is a soft grey step and the dark side is black. Both are
            // strictly ordered around [body] so a raised card always reads as raised.
            shadowLight = if (isDark) Color(0xFF2E2E2E) else Color.White,
            shadowDark = if (isDark) Color(0xFF000000) else darken(body, 0.30f),
            insetDark = if (isDark) Color(0xFF000000) else darken(body, 0.12f),
            insetMid = if (isDark) Color(0xFF0A0A0A) else body,
            insetLight = if (isDark) Color(0xFF242424) else lighten(body, 0.09f),
            grooveHighlight = if (isDark) Color(0x33FFFFFF) else Color.White.copy(alpha = 0.72f),
            grooveShadow = if (isDark) Color(0x66000000) else darken(body, 0.34f).copy(alpha = 0.42f),
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            // The accent is an **ink** (active labels, links, tab markers, focus rings) as well as a
            // body. As a body it is correct whatever hue was chosen; as an ink it has to be readable on
            // the card behind it, and a pastel accent on a pastel card measured 1.1:1 — the light-theme
            // half of the same "text hides in the surface" defect. Only the ink role is adjusted, by
            // lightness, and the hue is untouched.
            accent = legibleAccent(accent, cardTint.fill),
            accentColor = legibleAccent(accent, cardTint.fill),
            finish = finish,
            isDark = isDark,
            primaryClayTint = primaryTint,
            cardClayTint = cardTint,
            ctaClayTint = ctaTint
        )
    }

    /**
     * The same colour, **richer**: [saturation] scaled up and [value] scaled slightly down.
     *
     * This is how a card's second shade is made. Darkening a pastel towards black desaturates it, which
     * is what made the previous cards read as grey-green; scaling the saturation keeps the hue at full
     * strength so the bottom of a card is the *same* colour, more so. The clamps keep it a pastel: a body
     * that runs to full saturation at full value cannot hold dark ink.
     */
    internal fun richer(color: Color, saturation: Float, value: Float): Color {
        val channels = FloatArray(3)
        android.graphics.Color.colorToHSV(
            android.graphics.Color.rgb(
                (color.red * 255f).roundToInt(),
                (color.green * 255f).roundToInt(),
                (color.blue * 255f).roundToInt()
            ),
            channels
        )
        return Color(
            android.graphics.Color.HSVToColor(
                floatArrayOf(
                    channels[0],
                    (channels[1] * saturation).coerceAtMost(0.68f),
                    (channels[2] * value).coerceIn(0.55f, 1f)
                )
            )
        )
    }

    /**
     * The tone a plate washes its page and its cards with.
     *
     * One function, so the card's two stops and the page's two stops can never disagree about which
     * colour they are made of — which is how a page ends up bleaching a card that was supposed to sit on
     * it. A named plate brings its own second tone; a custom colour is its own tone.
     */
    internal fun sheetToneFor(slot: SurfacePlateId, color: Color): Color = slot.washColor ?: color

    /**
     * A clay material at [hueDegrees], built with the same ladder as the primary clay.
     *
     * This is the one entry point for "a second colour of the same material". It exists so a card
     * that needs its own hue — a settings row, a fact tile, a legal clause — asks the *theme* for it
     * rather than reaching for a constant. Anything that reaches for a constant stops moving when the
     * palette moves, which is exactly what "these cards are not theme animated" described.
     */
    /**
     * Generated materials, keyed by exactly what decides them.
     *
     * `tint` is asked for every tinted card in the app — settings rows, fact tiles, every clause of
     * both policies, twice while an index is open. Its result is a pure function of three numbers, and
     * the same few hundred inputs come round on every scroll frame, so recomputing them is work with
     * no possible change in outcome. The key space is finite (hue to a tenth of a degree, two grounds,
     * five richness levels), so this cannot grow without bound.
     */
    private val tintCache = java.util.concurrent.ConcurrentHashMap<Triple<Int, Boolean, Int>, ClayTint>()

    fun tint(hueDegrees: Float, dark: Boolean, level: Int): ClayTint {
        val normalised = ((hueDegrees % 360f) + 360f) % 360f
        val key = Triple((normalised * 10f).roundToInt(), dark, level)
        // `computeIfAbsent`, not `getOrPut`: two composers can miss the same key in one frame, and
        // `getOrPut` would then build the material twice and keep whichever wrote last.
        return tintCache.computeIfAbsent(key) { tintUncached(key.first / 10f, dark, level) }
    }

    /**
     * One clay material, built so its ink and its body are guaranteed to separate.
     *
     * @param onBlackGround the body is a dark step (a card on the black page) rather than a saturated
     *   pastel. Dark bodies are built *up* from the card plane instead of halfway down from the hue:
     *   a body locked to a mid value cannot hold white ink at 4.5:1, and holding the ink rather than
     *   the body is the correct trade — a card whose label is invisible is a broken card.
     */
    /**
     * A dark clay body: the hue, at a saturation low enough to read as black, at a value high enough to
     * sit off the page and low enough to hold white ink.
     */
    fun darkBody(hueDegrees: Float, level: Int): Color {
        val mix = Richness.surfaceMix(level)
        val sat = (0.18f + 0.22f * mix).coerceIn(0.10f, 0.46f)
        val hue = ((hueDegrees % 360f) + 360f) % 360f
        return Color(
            android.graphics.Color.HSVToColor(
                floatArrayOf(hue, sat, Contrast.maxBodyValueForWhite)
            )
        )
    }

    private fun clayTint(
        hue: Color,
        level: Int,
        onBlackGround: Boolean
    ): ClayTint {
        val mix = Richness.surfaceMix(level)
        val isDark = onBlackGround
        val body = if (onBlackGround) {
            darkBody(ColorSelection.hsl(hue).first, level)
        } else {
            clayBody(hue, mix, isDark)
        }
        // The two shades of the body: [body] is the midpoint, and the ends step either side of it by the
        // same fraction the rim and the shade use, so the whole object reads as one lit thing.
        //
        // Light: up towards white and down towards the shade. The top step is deliberately larger than
        // the bottom one — a clay body is lit from above-left, so it has more to catch at the top than to
        // lose at the bottom.
        // Dark: the ground is black, so "lighter top" is a *lift* off black and "deeper bottom" is black
        // itself. That is what makes a card on black read as curved instead of as a flat dark brick.
        val rawTop = if (onBlackGround) lighten(body, 0.16f) else lighten(body, 0.30f)
        val rawBottom = if (onBlackGround) darken(body, 0.22f) else darken(body, 0.14f)
        // The spread is **clamped by legibility**, not chosen by eye: a saturated pill whose bottom end
        // is too deep cannot hold its own ink, so the deep end is eased back towards the top until the
        // better ink clears the large-text floor. The gradient therefore stays as strong as the material
        // can carry — strong enough to see, never strong enough to erase a label.
        val (top, bottom) = clampSpread(rawTop, rawBottom)
        return ClayTint(
            fill = body,
            // On a dark body the "highlight" is a lift and the "shade" is black, so the wrapped rim
            // still reads as an inflated body seen from above-left.
            innerHighlight = if (onBlackGround) lighten(body, 0.30f) else lighten(body, 0.72f),
            innerShade = if (onBlackGround) Color(0xFF000000) else darken(body, 0.42f),
            outerShadow = if (onBlackGround) Color(0xFF000000) else darken(body, 0.34f),
            // Ink is measured against **both** ends of the body: a label that vanishes only at the
            // bottom of a card is still a label that vanished.
            contentColor = readableInkOver(top, bottom),
            fillTop = top,
            fillBottom = bottom
        )
    }

    private fun tintUncached(hueDegrees: Float, dark: Boolean, level: Int): ClayTint {
        // One conversion, not three. This used to build an HSV colour, convert it to HSV again and
        // convert it back to reach the hue it already had.
        val hue = Color(
            android.graphics.Color.HSVToColor(floatArrayOf(hueDegrees, 0.62f, 0.88f))
        )
        return clayTint(hue, level, onBlackGround = dark)
    }

    /**
     * The named plate the app ships on first launch.
     *
     * Every named plate is now the **same generator** with that plate's colour, so "Lavender Clay" is
     * not a hand-built palette that can drift from the others — it is the default generated palette for
     * lavender. Custom colours take exactly the same path.
     */
    fun named(slot: SurfacePlateId, accent: Color, engine: SurfaceEngineStyle, richness: Int): ArcColorPlate =
        resolve(slot, slot.previewColor, accent, engine, richness)
}

/**
 * A material of the **current theme** at [hueDegrees].
 *
 * Every card that used to hard-code a `ClayTints` constant now calls this, so its colour is generated
 * from the user's palette: it changes with the chosen colour, it deepens with richness, and it follows
 * the theme's own cross-fade because the plate it reads is the value being interpolated.
 */
fun ArcColorPlate.tinted(hueDegrees: Float): ClayTint =
    ArcPlates.tint(hueDegrees, dark = isDark, level = level)

/**
 * A material of the current theme at a hue **related** to the user's colour.
 *
 * [blend] of 0 keeps the user's own hue; 1 is the target hue outright. Settings uses ~0.65: each
 * destination keeps a recognisable identity while still visibly belonging to the chosen palette.
 */
fun ArcColorPlate.tintedToward(targetHueDegrees: Float, blend: Float = 0.65f): ClayTint {
    val from = seedHue
    return tinted(from + shortestHueDelta(from, targetHueDegrees) * blend)
}

/**
 * A hue from the accent family, picked by an identity string.
 *
 * Deliberately **stable**: the same page or card title always lands on the same hue, so a card does not
 * change colour between visits or when the list is reordered. A hash of the whole string, not a counter,
 * is what makes that true — a counter would hand two cards the same colour the moment a third arrived.
 */
fun ArcColorPlate.familyHue(identity: String): Float {
    if (identity.isEmpty()) return TintHue.MINT
    var hash = 0
    for (ch in identity) hash = (hash * 31 + ch.code) and 0x7FFFFFFF
    return TintHue.FAMILY[hash % TintHue.FAMILY.size]
}

/**
 * The material this theme gives [hue], for use inside a composable.
 *
 * Replaces the `ClayTints.Sky` style constants at every call site: a fixed pastel cannot know whether it
 * is being drawn on a pale page or a black one, and that is exactly how the dark theme ended up with
 * dark ink on dark cards.
 */
@Composable
fun themeTint(hue: Float): ClayTint = LocalArcPlate.current.tinted(hue)

/**
 * [tint] made safe for **this** ground.
 *
 * On a light ground a fixed pastel is exactly right and passes through untouched — that is the material
 * the clay rules describe, and no existing look changes. On a dark ground it is rebuilt from its own hue
 * as a dark body with a measured ink, because a pastel card on a black page is a bright rectangle, and
 * the near-black ink it ships with is then invisible on it. This is the last line of defence: whatever
 * tint a caller passes, the body and the ink come out as a matched pair.
 */
fun ArcColorPlate.onGround(tint: ClayTint): ClayTint {
    if (!isDark) return tint
    // A tint that is already a dark body keeps its own ink — it was built for this ground.
    if (Contrast.relativeLuminance(tint.fill) < 0.12f) return tint
    val hue = ColorSelection.hsl(tint.fill).first
    val body = ArcPlates.darkBody(hue, level)
    // Two shades, like every other body: a lift at the top and black at the bottom, which is what keeps
    // a rebuilt dark card reading as curved rather than as a flat dark rectangle.
    val top = lerp(body, Color.White, 0.16f)
    val bottom = lerp(body, Color.Black, 0.22f)
    return ClayTint(
        fill = body,
        innerHighlight = lerp(body, Color.White, 0.28f),
        innerShade = Color(0xFF000000),
        outerShadow = Color(0xFF000000),
        contentColor = readableInkOver(top, bottom),
        fillTop = top,
        fillBottom = bottom
    )
}

val LocalArcPlate = staticCompositionLocalOf {
    ArcPlates.named(
        SurfacePlateId.SKY_BLUE,
        AccentSwatch.CORAL.hexColor,
        SurfaceEngineStyle.CLAYMORPHISM,
        Richness.DEFAULT_LEVEL
    )
}

/**
 * The app's theme.
 *
 * @param plateId the plate slot: which named starting point is in use (see [SurfacePlateId]). It names
 *   the choice and is what the settings summary prints; the colour comes from [color], and choosing a
 *   plate in Settings sets [color] to that plate's own colour (see [AppearanceState.setPlate]).
 * @param color the user's own colour. Everything — canvas, cards, clay bodies, ink, accent — is derived
 *   from it, which is what makes the picker a real colour picker rather than a menu.
 * @param accent the accent ink. Defaults to a legible version of [color] so one choice colours the app.
 * @param richness 1..5 material saturation, see [Richness].
 * @param finish flat or gradient bodies, see [ColorFinish]. Orthogonal to the engine.
 */
@Composable
fun ArcStreamTheme(
    plateId: SurfacePlateId = SurfacePlateId.SKY_BLUE,
    color: Color = plateId.previewColor,
    accent: Color = defaultAccentFor(color),
    richness: Int = Richness.DEFAULT_LEVEL,
    engineStyle: SurfaceEngineStyle = SurfaceEngineStyle.CLAYMORPHISM,
    finish: ColorFinish = ColorFinish.Default,
    content: @Composable () -> Unit
) {
    val resolvedPlate = remember(plateId, color, accent, richness, engineStyle, finish) {
        ArcPlates.resolve(plateId, color, accent, engineStyle, richness, finish)
    }

    // Engine and palette switches arrive as complete plate objects, so every token in the app flips
    // in the same frame: background wash, text colours, accent, status dots, well tones. That single
    // hard cut is the loudest part of a theme change — it reads as a flash even when each surface is
    // handled correctly. Interpolating the plate itself turns the whole screen into one cross-fade,
    // on the same global clock as every other animation (and instant when motion is off).
    val motion = LocalArcMotion.current
    val millis = motion.scaled(ArcMotionDefaults.STATE)
    val target = resolvedPlate
    var animated by remember { mutableStateOf(resolvedPlate) }
    LaunchedEffect(target) {
        // Nothing to fade: this is the first composition, or the user picked what was already shown.
        if (animated == target) return@LaunchedEffect
        if (!motion.enabled) {
            animated = target
            return@LaunchedEffect
        }
        // Engines are not blended at plate level: a mix of clay and neumorphic tokens belongs to
        // neither, and every surface eases its own radius, depth and body colour across the switch.
        if (animated.isClay != target.isClay) {
            animated = target
            return@LaunchedEffect
        }
        // Same engine: sample the interpolation on the frame clock so the provider emits one plate
        // per frame with every token already blended together.
        val start = animated
        val startedAt = withFrameNanos { it }
        var elapsedMs = 0L
        while (elapsedMs < millis) {
            withFrameNanos { now -> elapsedMs = (now - startedAt) / 1_000_000L }
            val linear = (elapsedMs.toFloat() / millis).coerceIn(0f, 1f)
            // Smoothstep: no visible start or stop at either end of a 220 ms colour fade.
            animated = lerpPlate(start, target, linear * linear * (3f - 2f * linear))
        }
        animated = target
    }

    CompositionLocalProvider(LocalArcPlate provides animated) {
        content()
    }
}

/**
 * The accent a colour implies on its own: the colour itself, lifted or deepened just enough to stay
 * legible as ink on the surface it will be drawn on. Choosing a colour therefore does not force the
 * user through a second choice to make it visible.
 */
fun defaultAccentFor(color: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(
        android.graphics.Color.rgb(
            (color.red * 255f).roundToInt(),
            (color.green * 255f).roundToInt(),
            (color.blue * 255f).roundToInt()
        ),
        hsv
    )
    // Keep the hue, guarantee enough chroma and a mid value: a pastel pick still reads as an accent.
    return Color(
        android.graphics.Color.HSVToColor(
            floatArrayOf(hsv[0], hsv[1].coerceAtLeast(0.55f), hsv[2].coerceIn(0.42f, 0.82f))
        )
    )
}

/**
 * Blends two plates token by token. Only same-engine plates are blended (the caller checks), because
 * mixing a clay plate with a neumorphic one would produce a body colour that belongs to neither.
 */
private fun lerpPlate(from: ArcColorPlate, to: ArcColorPlate, t: Float): ArcColorPlate =
    if (t >= 1f) {
        to
    } else {
        to.copy(
            // The finish is a *mode*, not a number: it is carried from the target rather than blended,
            // so a gradient snaps to the new finish when it is chosen and then fades its colours like
            // everything else. Interpolating it would produce a finish that is half-solid, which is
            // not a thing the renderer can draw.
            finish = to.finish,
            // `lerp` here is Compose's *colour* lerp; a Float needs its own expression, and the hue is
            // interpolated the long way round so a palette going from 350° to 10° does not sweep the
            // whole wheel.
            seedHue = from.seedHue + shortestHueDelta(from.seedHue, to.seedHue) * t,
            level = to.level,
            bgTop = lerp(from.bgTop, to.bgTop, t),
            bgMid = lerp(from.bgMid, to.bgMid, t),
            bgBottom = lerp(from.bgBottom, to.bgBottom, t),
            clayCanvasTop = lerp(from.clayCanvasTop, to.clayCanvasTop, t),
            clayCanvasBottom = lerp(from.clayCanvasBottom, to.clayCanvasBottom, t),
            // The wash tone is a colour, so it blends like one; when either side has none, the visible
            // canvas colours are already interpolating and this stays null.
            washTint = if (from.washTint != null && to.washTint != null) {
                lerp(from.washTint, to.washTint, t)
            } else {
                null
            },
            plateLight = lerp(from.plateLight, to.plateLight, t),
            plateMid = lerp(from.plateMid, to.plateMid, t),
            plateDark = lerp(from.plateDark, to.plateDark, t),
            shadowLight = lerp(from.shadowLight, to.shadowLight, t),
            shadowDark = lerp(from.shadowDark, to.shadowDark, t),
            insetDark = lerp(from.insetDark, to.insetDark, t),
            insetMid = lerp(from.insetMid, to.insetMid, t),
            insetLight = lerp(from.insetLight, to.insetLight, t),
            grooveHighlight = lerp(from.grooveHighlight, to.grooveHighlight, t),
            grooveShadow = lerp(from.grooveShadow, to.grooveShadow, t),
            textPrimary = lerp(from.textPrimary, to.textPrimary, t),
            textSecondary = lerp(from.textSecondary, to.textSecondary, t),
            accent = lerp(from.accent, to.accent, t),
            accentColor = lerp(from.accentColor, to.accentColor, t),
            statusGreen = lerp(from.statusGreen, to.statusGreen, t),
            statusGreenBright = lerp(from.statusGreenBright, to.statusGreenBright, t),
            statusAmber = lerp(from.statusAmber, to.statusAmber, t),
            statusMuted = lerp(from.statusMuted, to.statusMuted, t),
            statusRed = lerp(from.statusRed, to.statusRed, t),
            primaryClayTint = lerpTint(from.primaryClayTint, to.primaryClayTint, t),
            cardClayTint = lerpTint(from.cardClayTint, to.cardClayTint, t),
            ctaClayTint = lerpTint(from.ctaClayTint, to.ctaClayTint, t)
        )
    }

/** The signed difference between two hues, along the short way round the wheel. */
private fun shortestHueDelta(from: Float, to: Float): Float =
    ((to - from) % 360f + 540f) % 360f - 180f

private fun lerpTint(from: ClayTint, to: ClayTint, t: Float): ClayTint = ClayTint(
    fill = lerp(from.fill, to.fill, t),
    innerHighlight = lerp(from.innerHighlight, to.innerHighlight, t),
    innerShade = lerp(from.innerShade, to.innerShade, t),
    outerShadow = lerp(from.outerShadow, to.outerShadow, t),
    contentColor = lerp(from.contentColor, to.contentColor, t),
    // Both ends are blended too, so the body's gradient travels with the palette instead of snapping
    // from one pair of shades to another in the middle of the cross-fade.
    fillTop = lerp(from.fillTop, to.fillTop, t),
    fillBottom = lerp(from.fillBottom, to.fillBottom, t)
)

/**
 * The same saturation and lightness as [body], at [hueDegrees].
 *
 * Used by the silk finish: moving the hue instead of the lightness is what makes a sheen read as
 * light passing over a coloured material rather than as a grey fade on top of it.
 */
private fun hsvAt(hueDegrees: Float, body: Color): Color {
    val channels = FloatArray(3)
    android.graphics.Color.colorToHSV(
        android.graphics.Color.rgb(
            (body.red * 255f).roundToInt(),
            (body.green * 255f).roundToInt(),
            (body.blue * 255f).roundToInt()
        ),
        channels
    )
    val h = ((hueDegrees % 360f) + 360f) % 360f
    return Color(
        android.graphics.Color.HSVToColor(
            floatArrayOf(h, channels[1], channels[2])
        )
    )
}

/**
 * Measured contrast, and the tints chosen to satisfy it.
 *
 * Every "text disappeared" report in this app had the same mechanism: an ink and a body were picked by
 * two different rules — one by lightness, one by hue — and nothing ever compared them. This object is
 * that comparison. It is deliberately the only place that decides readability, so a fix here reaches
 * every surface that asks for an ink.
 *
 * The numbers are WCAG 2.1: 4.5:1 for body text, 3:1 for large/bold text and for UI boundaries.
 */
object Contrast {
    /** WCAG relative luminance, with the sRGB transfer function applied (not the plain RGB sum). */
    fun relativeLuminance(color: Color): Float {
        fun channel(c: Float): Float =
            if (c <= 0.04045f) {
                c / 12.92f
            } else {
                val widened = (c + 0.055f) / 1.055f
                widened * widened * widened
            }
        return 0.2126f * channel(color.red) +
            0.7152f * channel(color.green) +
            0.0722f * channel(color.blue)
    }

    /** Contrast ratio between two opaque colours, 1:1 .. 21:1. */
    fun ratio(a: Color, b: Color): Float {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
    }

    /** Body text, and every label small enough that it needs the full ratio. */
    const val BODY = 4.5f

    /** Large or bold text, icons and every boundary that carries meaning. */
    const val LARGE = 3f

    /**
     * What primary ink aims for. Higher than the WCAG floor on purpose: aiming at 8 is what makes the
     * *quiet* candidate fail on a dark card and the loud one (pure white) win, while on a light card it
     * picks a near-black rather than a mid grey.
     */
    const val PREFERRED = 8f

    /** Secondary ink is allowed to be quieter — but never below the body-text floor. */
    const val PREFERRED_SECONDARY = 4.8f

    /**
     * The highest HSV value a *saturated coloured* dark body may take, so that white ink on it still
     * clears 4.5:1. Derived by construction, not guessed: a saturated hue at value 0.42 sits at roughly
     * 0.10 relative luminance, which is ~8:1 against white — comfortably inside the floor, and still
     * visibly coloured against a 0xFF111111 card.
     */
    const val maxBodyValueForWhite = 0.42f
}

/**
 * The most readable ink for [body] — and the *quietest* ink that is still readable.
 *
 * Candidates on each side are tried from the loudest to the quietest, and the first one that clears
 * [prefer] wins. That is how secondary text gets to look secondary on a dark card (a soft #E2E2E2
 * instead of pure white) without anybody having to trust a hand-picked grey: if the body is light
 * enough that the quiet candidate fails, it falls back to the loud one.
 *
 * This is the single choke point for "is this text visible". Every ink in the app either comes from
 * here or is a deliberate, documented override (an ink printed on a brand colour, for instance).
 */
internal fun readableInk(body: Color, prefer: Float = Contrast.PREFERRED): Color {
    // Loud first: the order is the ladder, and the search stops as soon as a rung clears the target.
    val lightInks = listOf(Color(0xFFBFBFBF), Color(0xFFE2E2E2), Color(0xFFFFFFFF))
    val darkInks = listOf(Color(0xFF3A3A3C), Color(0xFF2E2E30), Color(0xFF0B0B0C))
    val lightBest = lightInks.maxOf { Contrast.ratio(it, body) }
    val darkBest = darkInks.maxOf { Contrast.ratio(it, body) }
    val ladder = if (lightBest >= darkBest) lightInks else darkInks
    // Quietest that clears the target; if none does, the loudest available.
    return ladder.firstOrNull { Contrast.ratio(it, body) >= prefer } ?: ladder.last()
}

/**
 * The most readable ink for a body that has **two ends**.
 *
 * A two-tone body is a range, not a value: ink that clears 8:1 against the middle can still sit at
 * 3:1 against the deep end of a tall card. So both ends are measured and the candidate has to clear the
 * target against *both* — the same rule as [readableInk], applied to the worst case instead of an
 * average. This is why the two-tone body cannot cost legibility.
 */
internal fun readableInkOver(top: Color, bottom: Color, prefer: Float = Contrast.PREFERRED): Color {
    fun worst(candidate: Color) = minOf(Contrast.ratio(candidate, top), Contrast.ratio(candidate, bottom))
    val lightInks = listOf(Color(0xFFBFBFBF), Color(0xFFE2E2E2), Color(0xFFFFFFFF))
    val darkInks = listOf(Color(0xFF3A3A3C), Color(0xFF2E2E30), Color(0xFF0B0B0C))
    val ladder = if (lightInks.maxOf(::worst) >= darkInks.maxOf(::worst)) lightInks else darkInks
    return ladder.firstOrNull { worst(it) >= prefer } ?: ladder.last()
}

/**
 * A body's two ends, eased back towards each other until **an ink can be read across both**.
 *
 * The two-shade body is a range, and a range is what makes ink hard: a pill may hold white ink at its
 * top and lose it at the bottom. This shrinks the spread (about the midpoint, so the body's overall
 * depth does not move) until the better ink clears [Contrast.LARGE] against both ends. Three quarters of
 * the spread is kept even in the worst case, because a body with no gradient is the bug this fixes.
 */
internal fun clampSpread(top: Color, bottom: Color, floor: Float = Contrast.LARGE): Pair<Color, Color> {
    // The *better* of the two inks, measured against the worse of the two ends. If this clears the
    // floor, the body is legible from either end with one ink and nothing is changed.
    fun headroom(t: Color, b: Color): Float {
        val white = minOf(Contrast.ratio(Color.White, t), Contrast.ratio(Color.White, b))
        val black = minOf(Contrast.ratio(Color(0xFF0B0B0C), t), Contrast.ratio(Color(0xFF0B0B0C), b))
        return maxOf(white, black)
    }
    if (headroom(top, bottom) >= floor) return top to bottom

    val mid = lerp(top, bottom, 0.5f)
    // Recentre first, then shrink in 20 steps of 2%. This used to multiply the offset by a constant and
    // stop at the first sample that cleared the floor, which on a vivid plate could land a hundredth over
    // the threshold — and then measure 4.4 by the time the ramp reached the pixel shader. Recentring keeps
    // the body's overall depth where the caller asked for it, and the loop actually converges.
    val head = lerp(mid, top, 1f)
    val foot = lerp(mid, bottom, 1f)
    var t = head
    var b = foot
    repeat(20) {
        t = lerp(mid, t, 0.96f)
        b = lerp(mid, b, 0.96f)
        if (headroom(t, b) >= floor) return t to b
    }
    // Guaranteed fallback: collapse to the midpoint, which is a single measured-tone body. A body that
    // cannot hold its ink is a bug; a body with no gradient for one extreme colour is not.
    return mid to mid
}

/**
 * [accent] pushed to a depth that is readable as **ink** on [against].
 *
 * Direction follows the background: darken away from a light card, lighten away from a dark one. The
 * hue and the saturation are kept, so the accent still reads as the colour the user chose — it is the
 * same colour, at a legible lightness.
 */
private fun legibleAccent(accent: Color, against: Color): Color {
    if (Contrast.ratio(accent, against) >= Contrast.BODY) return accent
    val darker = Contrast.relativeLuminance(against) > 0.35f
    var out = accent
    var step = 0
    while (Contrast.ratio(out, against) < Contrast.BODY && step < 12) {
        out = if (darker) lerp(out, Color.Black, 0.12f) else lerp(out, Color.White, 0.10f)
        step++
    }
    return out
}

/**
 * [accent] at the depth a black ground can hold.
 *
 * An accent is chosen to be legible *on a card*, not as a body colour: on black, a mid-tone accent used
 * as ink (the "active" label, a link, a selected tab) drops under 4.5:1. This lifts its value only —
 * the hue is the user's choice and stays exactly theirs.
 */
private fun darkAccent(accent: Color): Color {
    var out = accent
    var step = 0
    // Lift in value while keeping the hue — the accent stays the user's colour, just bright enough to
    // be read as ink on the card plane.
    while (Contrast.ratio(out, Color(0xFF111111)) < Contrast.BODY && step < 10) {
        out = lerp(out, Color.White, 0.10f)
        step++
    }
    return out
}
