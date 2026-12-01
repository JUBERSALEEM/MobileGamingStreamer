package com.arcstream.studio.ui.theme

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/**
 * What the user's appearance choice actually is, as one value.
 *
 * It is a single object rather than three loose states because the fields are not independent: the
 * accent follows the colour unless the user overrides it, and the plate slot only decides whether the
 * generated palette leans light or dark. Treating them as one value is what lets the whole choice be
 * stored, restored and passed to the theme without any of the three falling out of step.
 */
data class AppearanceChoice(
    /** Which named plate is in use. Naming only: the ground follows the depth of [color]. */
    val plate: SurfacePlateId = SurfacePlateId.LAVENDER_CLAY,
    /** The user's colour. Every surface token is generated from it. */
    val color: Color = SurfacePlateId.LAVENDER_CLAY.previewColor,
    /**
     * The accent ink. `null` means "derive it from [color]", which is the default and keeps one pick
     * colouring the whole app. A user who wants a different accent stores one here.
     */
    val accentOverride: Color? = null,
    val richness: Int = Richness.DEFAULT_LEVEL,
    val engine: SurfaceEngineStyle = SurfaceEngineStyle.CLAYMORPHISM,
    /** Flat or gradient bodies — see [ColorFinish]. Orthogonal to the engine. */
    val finish: ColorFinish = ColorFinish.Default
) {
    /**
     * Whether the theme is dark.
     *
     * One definition, read by the Appearance page, the header switch and the system-bar styling. It is
     * the *colour's* depth rather than a separate flag, so what the switch says and what is on screen
     * cannot disagree.
     */
    val isDark: Boolean get() = ColorSelection.isDark(color)

    /** The accent that will actually be drawn. */
    val accent: Color get() = accentOverride ?: defaultAccentFor(color)

    /** Printed in About and the settings summary; `#RRGGBB` so it is unambiguous. */
    val colorHex: String get() = ColorSelection.hex(color)
}

/**
 * Appearance persistence.
 *
 * Kept in `SharedPreferences` rather than in the scene library because it is one small record that must
 * be readable **before the first frame** — a theme that loads a moment late paints the default palette
 * first, which is exactly the flash the rest of the theme code works to avoid. Scenes are a big
 * document and are stored as a file; preferences are not.
 */
object AppearanceStore {
    private const val FILE = "arc_appearance"
    private const val KEY_PLATE = "plate"
    private const val KEY_FINISH = "finish"
    private const val KEY_COLOR = "color"
    private const val KEY_ACCENT = "accent"
    private const val KEY_RICHNESS = "richness"
    private const val KEY_ENGINE = "engine"

    fun load(context: Context): AppearanceChoice {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val plate = prefs.getString(KEY_PLATE, null)
            ?.let { name -> SurfacePlateId.entries.firstOrNull { it.name == name } }
            ?: SurfacePlateId.LAVENDER_CLAY
        // A stored colour that no longer parses falls back to the plate's own colour rather than to
        // black: a corrupt preference must never leave the app unreadable.
        val color = prefs.getString(KEY_COLOR, null)
            ?.let(ColorSelection::parse)
            ?: plate.previewColor
        val accent = prefs.getString(KEY_ACCENT, null)?.let(ColorSelection::parse)
        val richness = prefs.getInt(KEY_RICHNESS, Richness.DEFAULT_LEVEL)
        val engine = prefs.getString(KEY_ENGINE, null)
            ?.let { name -> SurfaceEngineStyle.entries.firstOrNull { it.name == name } }
            ?: SurfaceEngineStyle.CLAYMORPHISM
        // Absent on every record written before finishes existed, and that is correct: those users
        // chose a flat look, and they get it.
        val finish = prefs.getString(KEY_FINISH, null)
            ?.let { name -> ColorFinish.entries.firstOrNull { it.name == name } }
            ?: ColorFinish.Default
        return AppearanceChoice(plate, color, accent, richness, engine, finish)
    }

    fun save(context: Context, choice: AppearanceChoice) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString(KEY_PLATE, choice.plate.name)
            .putString(KEY_COLOR, choice.colorHex)
            // An absent accent is the "derive it" state, so the key is removed rather than written as a
            // copy of the colour — otherwise a later colour change would not carry the accent with it.
            .apply {
                if (choice.accentOverride == null) {
                    remove(KEY_ACCENT)
                } else {
                    putString(KEY_ACCENT, ColorSelection.hex(choice.accentOverride))
                }
            }
            .putInt(KEY_RICHNESS, choice.richness.coerceIn(Richness.MIN_LEVEL, Richness.MAX_LEVEL))
            .putString(KEY_ENGINE, choice.engine.name)
            .putString(KEY_FINISH, choice.finish.name)
            .apply()
    }
}

/**
 * The appearance choice as Compose state, restored on first composition and written back on every
 * change.
 *
 * The write is immediate (not debounced): it is a handful of primitives into a preferences file, and
 * waiting would risk a kill between the tap and the write losing the choice the user just made.
 */
@Composable
fun rememberAppearance(context: Context): AppearanceState {
    val restored = remember { AppearanceStore.load(context) }
    return remember(restored) { AppearanceState(restored, context) }
}

/** Mutable holder for [AppearanceChoice]; every setter persists. */
class AppearanceState(
    initial: AppearanceChoice,
    private val context: Context
) {
    var choice by mutableStateOf(initial)
        private set

    /** 1..5. Kept as its own observable so the slider re-composes without copying the whole choice. */
    var richnessLevel by mutableIntStateOf(initial.richness)
        private set

    fun update(transform: (AppearanceChoice) -> AppearanceChoice) {
        val next = transform(choice).let { it.copy(richness = it.richness.coerceIn(Richness.MIN_LEVEL, Richness.MAX_LEVEL)) }
        choice = next
        richnessLevel = next.richness
        AppearanceStore.save(context, next)
    }

    fun setPlate(plate: SurfacePlateId) = update {
        // Choosing a named plate also sets its colour: a plate is a starting point, and leaving the old
        // hue attached to a new plate would produce a palette the user did not ask for.
        it.copy(plate = plate, color = plate.previewColor)
    }

    fun setColor(color: Color) = update { it.copy(color = color) }

    /**
     * Light or dark ground.
     *
     * The ground is no longer a separate switch: it follows the depth of the card colour (see
     * `ArcPlates.resolve`), which is what lets Navy be dark and Arctic Mist be pale without a second
     * setting contradicting the first. So switching the ground moves the **colour** to the same hue at
     * the other depth, and leaves the hue alone — the pair the user chose still looks like their choice,
     * just in the other light. The accent is untouched, and an accent they set explicitly stays set.
     */
    fun setDark(dark: Boolean) = update {
        it.copy(
            color = groundOf(it.color, dark = dark),
            // The slot only names the plate, so it follows the colour it now holds: the Appearance page
            // and the hub summary must not say "Lavender" while the app is navy.
            plate = if (dark) SurfacePlateId.DARK_GROUND else SurfacePlateId.LIGHT_GROUND
        )
    }

    /** Sets an explicit accent, detaching it from the colour until [followColor] is called again. */
    fun setAccent(accent: Color) = update { it.copy(accentOverride = accent) }

    fun followColor() = update { it.copy(accentOverride = null) }

    fun setRichness(level: Int) = update { it.copy(richness = level) }

    fun setEngine(engine: SurfaceEngineStyle) = update { it.copy(engine = engine) }

    fun setFinish(finish: ColorFinish) = update { it.copy(finish = finish) }
}

/**
 * The same hue at the other depth.
 *
 * Light grounds are built from a near-white so the ink ladder has room; dark grounds from a deep tone.
 * Only the lightness moves: the hue and the saturation are kept, so a colour does not change identity
 * when the ground flips — a navy stays navy, just as a pale blue.
 */
private fun groundOf(color: Color, dark: Boolean): Color {
    if (ColorSelection.isDark(color) == dark) return color
    return if (dark) {
        // Deep enough to be a dark ground, but still recognisably the user's hue.
        Color(android.graphics.Color.HSVToColor(floatArrayOf(
            ColorSelection.hsl(color).first,
            ColorSelection.hsl(color).second.coerceAtLeast(0.45f),
            0.24f
        )))
    } else {
        Color(android.graphics.Color.HSVToColor(floatArrayOf(
            ColorSelection.hsl(color).first,
            ColorSelection.hsl(color).second * 0.45f,
            0.86f
        )))
    }
}
