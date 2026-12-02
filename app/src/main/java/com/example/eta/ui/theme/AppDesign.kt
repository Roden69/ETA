package com.example.eta.ui.theme

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.min

/**
 * The looks the app can wear, chosen in the settings.
 *
 * A design is a whole set of tokens — a palette by day, one by night, and corner
 * radii — and nothing else: no screen asks which one is on. Adding a third is an
 * entry here plus a branch in [colorsOf] and [shapesOf]. Whether the day or the
 * night palette is worn is a separate answer, [Brightness].
 */
enum class AppDesign(val label: String, val hint: String) {
    /** Built around the app icon: white or near-black, and the icon's red as the accent. */
    ETA(
        label = "Eta",
        hint = "Weiß oder fast schwarz mit dem Rot des App-Icons.",
    ),

    /** The look the app had while it was called ERIK, untouched. */
    LEGACY(
        label = "Legacy",
        hint = "Bisheriges Design mit Indigo statt Rot.",
    );

    companion object {
        val DEFAULT = ETA
    }
}

/** Whether a design wears its day palette, its night palette, or asks the phone. */
enum class Brightness(val label: String) {
    SYSTEM("Dem Handy anpassen"),
    LIGHT("Hell"),
    DARK("Dunkel");

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }

    /** The one after this, round and round: one button steps through all three. */
    fun next(): Brightness = entries[(ordinal + 1) % entries.size]

    companion object {
        val DEFAULT = SYSTEM
    }
}

/** What the settings' Design card holds: which look, and how bright. */
data class DesignChoice(
    val design: AppDesign = AppDesign.DEFAULT,
    val brightness: Brightness = Brightness.DEFAULT,
    /**
     * An accent of the user's own, as ARGB, in place of the design's — null is
     * the design's. A third answer beside the other two: it goes over whichever
     * design and whichever brightness are on.
     */
    val accent: Int? = null,
    /** What the tab bar shows — a look, and so kept with the looks. */
    val tabStyle: TabStyle = TabStyle.DEFAULT,
    /** Haptic and vibration feedback ([EtaHaptics]); a look-and-feel answer, so kept with the looks. */
    val haptics: Boolean = true,
) {
    fun colors(systemDark: Boolean): EtaColors {
        val base = colorsOf(design, brightness.isDark(systemDark))
        return accent?.let { base.withAccent(Color(it)) } ?: base
    }

    companion object {
        /**
         * Reads the two stored names; anything unknown — or nothing — is the default.
         *
         * `ETA_DARK` was a design of its own for one build, before the brightness
         * became a separate answer. Someone who had chosen it gets what they chose.
         */
        fun fromStored(design: String?, brightness: String?): DesignChoice {
            val storedBrightness = Brightness.entries.firstOrNull { it.name == brightness }
            if (design == "ETA_DARK") {
                return DesignChoice(AppDesign.ETA, storedBrightness ?: Brightness.DARK)
            }
            return DesignChoice(
                design = AppDesign.entries.firstOrNull { it.name == design } ?: AppDesign.DEFAULT,
                brightness = storedBrightness ?: Brightness.DEFAULT,
            )
        }

        /** The same, with the two answers of step 44 beside them. */
        fun fromStored(
            design: String?,
            brightness: String?,
            accent: Int?,
            tabStyle: String?,
            haptics: Boolean = true,
        ): DesignChoice =
            fromStored(design, brightness).copy(
                accent = accent,
                tabStyle = TabStyle.entries.firstOrNull { it.name == tabStyle } ?: TabStyle.DEFAULT,
                haptics = haptics,
            )
    }
}

/**
 * What the tab bar draws for each destination: its name, an icon, or both.
 *
 * Both is the default: the icon makes the bar findable at a glance and the name
 * keeps every destination readable in full. Icons alone make the bar short
 * enough that most of it fits without scrolling, which is why it stays a choice.
 */
enum class TabStyle(val label: String) {
    NAMES("Nur Namen"),
    ICONS("Nur Icons"),
    BOTH("Icons und Namen");

    val showsIcon: Boolean get() = this != NAMES
    val showsName: Boolean get() = this != ICONS

    companion object {
        val DEFAULT = BOTH
    }
}

/**
 * The palette with an accent of the user's choosing.
 *
 * Three tokens move together, or the accent would sit on tokens tuned for
 * another colour: the accent itself, the wash behind accented things — the
 * accent thinned onto the palette's own surface, so it is right by day and by
 * night — and what is written **on** the accent, the dark ink or white by
 * whichever reads better ([onAccentFor]). Nothing else changes: the category colours,
 * the warnings and the launch screen are not the accent's.
 */
fun EtaColors.withAccent(accent: Color): EtaColors {
    val fitted = accent.darkenedForLabel()
    return copy(
        accent = fitted,
        accentSoft = fitted.copy(alpha = 0.16f).compositeOver(surface),
        onAccent = onAccentFor(fitted),
        heroAccent = accent.fittedOn(hero, minRatio = 3f),
    )
}

/**
 * This colour moved towards white on a dark [background], or towards black on a
 * light one, in small steps until it reaches [minRatio] there. The hue stays.
 */
internal fun Color.fittedOn(background: Color, minRatio: Float): Color {
    val target = if (background.luminance() < 0.5f) Color.White else Color.Black
    var c = this
    var step = 0
    while (contrastRatio(c, background) < minRatio && step < 40) {
        step++
        c = androidx.compose.ui.graphics.lerp(this, target, step / 40f)
    }
    return c
}

/** WCAG 2 contrast ratio of two colours, from 1 to 21. */
fun contrastRatio(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
}

private val ON_ACCENT_INK = Color(0xFF14142B)

/** The label colour that reads better on [accent]: the dark ink or white, by contrast ratio. */
fun onAccentFor(accent: Color): Color =
    if (contrastRatio(accent, ON_ACCENT_INK) >= contrastRatio(accent, Color.White)) ON_ACCENT_INK else Color.White

/**
 * The accent, darkened in steps until white label text reaches 4.5:1 when neither
 * label colour does. Mid-tones (roughly luminance 0.18 to 0.21) fall between white
 * and the dark ink, so the hue is kept and only the lightness moves.
 */
private fun Color.darkenedForLabel(): Color {
    var c = this
    while (contrastRatio(c, onAccentFor(c)) < 4.5f) {
        c = Color(c.red * 0.98f, c.green * 0.98f, c.blue * 0.98f, c.alpha)
    }
    return c
}

/**
 * The accents offered as swatches, beside the free choice of a hue.
 *
 * Mid-tones on purpose: each has to carry white text as a button and still be
 * readable as text on white and on near-black.
 *
 * And hues the app already means something by are left out: Fokus (indigo),
 * Nebenbei (cyan), Achtsam (green), the calendar's ochre, the red of a conflict
 * and the grey of what is booked. A task painted in one of those would read as
 * the category, or as a warning. A stored accent outside this list keeps its
 * colour; it just is not offered as a swatch any more.
 */
val ACCENT_PRESETS: List<Int> = listOf(
    0xFFE0662B, 0xFF65A30D, 0xFFC94FB0, 0xFFD5456E, 0xFF8A4FD5, 0xFF9A5B2E,
).map { it.toInt() }

/** A hue of the user's own, at the saturation and value the presets sit at. */
fun accentOfHue(hue: Float): Int =
    Color.hsv(hue.coerceIn(0f, 359.9f), 0.72f, 0.82f).toArgb()

fun colorsOf(design: AppDesign, dark: Boolean): EtaColors = when (design) {
    AppDesign.ETA -> if (dark) EtaNightColors else EtaDayColors
    AppDesign.LEGACY -> if (dark) LegacyDarkColors else LegacyLightColors
}

fun shapesOf(design: AppDesign): EtaShapes = when (design) {
    AppDesign.ETA -> EtaDesignShapes
    AppDesign.LEGACY -> EtaShapes()
}

/**
 * Whether a stored tab style was picked on purpose rather than being the default.
 *
 * Installs from before the default changed stored a style on every save, so the
 * stored name alone does not say. Icons or both can only have come from a pick (the
 * old default was names); names without a flag is the old default, which moves to
 * the new one. [storedFlag] is null when no pick was ever recorded.
 */
internal fun tabStylePicked(storedStyle: String?, storedFlag: Boolean?): Boolean =
    storedFlag ?: (storedStyle == TabStyle.ICONS.name || storedStyle == TabStyle.BOTH.name)

/**
 * Which design is on, and how bright.
 *
 * In `SharedPreferences` and not in `user_setup` like the other settings: the
 * design has to be known before the first frame is drawn — a database read would
 * show one palette and then swap it — and it has to exist before the
 * questionnaire has produced a row at all. The price is that it does not travel
 * in a backup, which copies the database.
 */
class DesignStore(context: Context) {
    private val prefs =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private var tabStyleChosen = tabStylePicked(
        storedStyle = prefs.getString(KEY_TAB_STYLE, null),
        storedFlag = if (prefs.contains(KEY_TAB_STYLE_CHOSEN)) prefs.getBoolean(KEY_TAB_STYLE_CHOSEN, false) else null,
    )

    private val _choice = MutableStateFlow(
        DesignChoice.fromStored(
            design = prefs.getString(KEY_DESIGN, null),
            brightness = prefs.getString(KEY_BRIGHTNESS, null),
            accent = if (prefs.contains(KEY_ACCENT)) prefs.getInt(KEY_ACCENT, 0) else null,
            tabStyle = if (tabStyleChosen) prefs.getString(KEY_TAB_STYLE, null) else null,
            haptics = prefs.getBoolean(KEY_HAPTICS, true),
        ),
    )
    val choice: StateFlow<DesignChoice> = _choice.asStateFlow()

    fun select(design: AppDesign) = store(_choice.value.copy(design = design))

    fun select(brightness: Brightness) = store(_choice.value.copy(brightness = brightness))

    /** An accent of the user's own, or null for the design's. */
    fun selectAccent(accent: Int?) = store(_choice.value.copy(accent = accent))

    /** Whether the phone answers taps with haptics and vibration; on unless switched off. */
    fun selectHaptics(haptics: Boolean) = store(_choice.value.copy(haptics = haptics))

    fun select(tabStyle: TabStyle) {
        tabStyleChosen = true
        store(_choice.value.copy(tabStyle = tabStyle))
    }

    private fun store(choice: DesignChoice) {
        prefs.edit {
            putString(KEY_DESIGN, choice.design.name)
            putString(KEY_BRIGHTNESS, choice.brightness.name)
            putString(KEY_TAB_STYLE, choice.tabStyle.name)
            putBoolean(KEY_TAB_STYLE_CHOSEN, tabStyleChosen)
            if (choice.accent == null) remove(KEY_ACCENT) else putInt(KEY_ACCENT, choice.accent)
            putBoolean(KEY_HAPTICS, choice.haptics)
        }
        _choice.value = choice
    }

    private companion object {
        const val PREFS = "design"
        const val KEY_DESIGN = "design"
        const val KEY_BRIGHTNESS = "brightness"
        const val KEY_ACCENT = "accent"
        const val KEY_TAB_STYLE = "tabStyle"
        const val KEY_TAB_STYLE_CHOSEN = "tabStyleChosen"
        const val KEY_HAPTICS = "haptics"
    }
}
