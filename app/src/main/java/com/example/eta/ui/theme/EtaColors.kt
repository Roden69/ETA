package com.example.eta.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * The palette. Which values fill it is the design's business — see [AppDesign];
 * the legacy one is warm neutrals with an indigo accent, calm enough to sit behind
 * a dense planner without competing with the cards on it.
 *
 * The three category colours are part of the palette rather than local constants
 * because Fokus/Nebenbei/Achtsam are shown on nearly every surface in the app.
 */
@Immutable
data class EtaColors(
    val background: Color,
    val surface: Color,
    /**
     * The tone of a control sitting on a panel — a secondary button, a text field,
     * an unchosen option. Separated from the panel by tone alone in the ETA design;
     * legacy keeps its outline ([panelEdge]) and has no tone to spare.
     */
    val inset: Color,
    val surfaceRaised: Color,
    val border: Color,
    /**
     * The outline of a panel. The hairline [border] in a design that separates by
     * outline (legacy), transparent in one that separates by tone: a raised sheet
     * on a darker ground needs no line, and a line would be one more thing to look at.
     */
    val panelEdge: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    /**
     * A whole surface that is bad news, rather than a word that is.
     *
     * [danger] is for text and borders and stays legible on the ordinary
     * background; this is the wash behind a box that is itself the problem — a
     * contract slot locked by a breach. Kept as a token rather than a `danger`
     * with an alpha, so the dark theme can pick its own instead of getting a
     * washed-out red over a near-black ground.
     */
    val dangerSoft: Color,
    /**
     * The mirror of [dangerSoft]: a whole surface that is good news.
     *
     * The wash behind a stretch of the day that has been dealt with — a task
     * ticked off releases the time it was given, and the planner shades it rather
     * than leaving a finished block in the way. A token rather than [success] with
     * an alpha, for the same reason: the dark theme has to pick its own green
     * instead of getting a washed-out one over a near-black ground.
     */
    val successSoft: Color,
    val fokus: Color,
    val nebenbei: Color,
    val achtsam: Color,
    /** Sleep hours in the day planner, which are shaded rather than drawn as blocks. */
    val sleep: Color,
    /**
     * Imported calendar appointments.
     *
     * A colour of its own rather than a category colour, because what it says is
     * not "this is Fokus" but "this came from outside and is not yours to move".
     * Ochre because it has to sit next to Fokus, Nebenbei and Achtsam without
     * being mistaken for a fourth category — warm where all three are cool.
     */
    val calendar: Color,
    /**
     * The one surface per screen that carries the screen's weight: the ground
     * turned inside out — ink on a light day, paper at night. A token rather than
     * a derived colour so the hero is the same on every screen and never drifts
     * towards the cards around it.
     */
    val hero: Color,
    val onHero: Color,
    /** Secondary text on [hero]. */
    val onHeroMuted: Color,
    /**
     * The accent as it reads on [hero]: [accent] moved until it reaches 3:1 there
     * (WCAG non-text contrast), for a bar or a ring, never for small text.
     */
    val heroAccent: Color,
    val isDark: Boolean,
)

/** The palette of the [AppDesign.LEGACY] design by day. */
val LegacyLightColors = EtaColors(
    background = Color(0xFFFAFAF8),
    surface = Color(0xFFFFFFFF),
    inset = Color(0xFFFFFFFF),
    surfaceRaised = Color(0xFFFFFFFF),
    border = Color(0xFFE4E2DD),
    panelEdge = Color(0xFFE4E2DD),
    textPrimary = Color(0xFF1A1A17),
    textSecondary = Color(0xFF5C5A54),
    textMuted = Color(0xFF8E8B83),
    accent = Color(0xFF4F46E5),
    accentSoft = Color(0xFFEEF0FF),
    onAccent = Color(0xFFFFFFFF),
    success = Color(0xFF15803D),
    warning = Color(0xFFB45309),
    danger = Color(0xFFB91C1C),
    dangerSoft = Color(0xFFFDECEC),
    successSoft = Color(0xFFE8F6EC),
    fokus = Color(0xFF4F46E5),
    nebenbei = Color(0xFF0891B2),
    achtsam = Color(0xFF059669),
    sleep = Color(0xFFEDEDF3),
    calendar = Color(0xFFB07D1A),
    hero = Color(0xFF1A1A17),
    onHero = Color(0xFFFAFAF8),
    onHeroMuted = Color(0xFFB5B2AA),
    heroAccent = Color(0xFF818CF8),
    isDark = false,
)

/** The palette of the [AppDesign.LEGACY] design by night. */
val LegacyDarkColors = EtaColors(
    background = Color(0xFF111113),
    surface = Color(0xFF1B1B1F),
    inset = Color(0xFF1B1B1F),
    surfaceRaised = Color(0xFF232329),
    border = Color(0xFF4A4A55),
    panelEdge = Color(0xFF4A4A55),
    textPrimary = Color(0xFFF2F2F0),
    textSecondary = Color(0xFFA8A6A0),
    textMuted = Color(0xFF77756F),
    accent = Color(0xFF818CF8),
    accentSoft = Color(0xFF262A45),
    onAccent = Color(0xFF14142B),
    success = Color(0xFF4ADE80),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFF87171),
    dangerSoft = Color(0xFF2A1718),
    successSoft = Color(0xFF17251C),
    fokus = Color(0xFF818CF8),
    nebenbei = Color(0xFF22D3EE),
    achtsam = Color(0xFF34D399),
    sleep = Color(0xFF4D4547),
    calendar = Color(0xFFE3B341),
    hero = Color(0xFFF2F2F0),
    onHero = Color(0xFF111113),
    onHeroMuted = Color(0xFF4A4A55),
    heroAccent = Color(0xFF4F46E5),
    isDark = true,
)

/** The red of the app icon's glyph, sampled from it. */
val EtaBrandRed = Color(0xFFE5322D)

/**
 * The palette of the [AppDesign.ETA] design by day.
 *
 * A cool mineral ground with the lights slightly down, so a white sheet reads as
 * raised without a border or a shadow, and ink instead of black. The icon's red
 * is no longer the identity but the default accent: everything that answers a
 * touch wears it, and [DesignChoice.accent] replaces it.
 *
 * [hero] is the ink the text is set in, turned into a surface: the one block per
 * screen that is allowed to be heavy.
 *
 * Two things stay out of the accent's way whatever it is. **[danger] is a dark
 * wine**, not a second red, so a warning never looks like one more button. And
 * **Fokus keeps its blue**: a day full of Fokus blocks painted in the accent would
 * be indistinguishable from the mark that says two blocks overlap.
 */
val EtaDayColors = EtaColors(
    background = Color(0xFFE8EBEF),
    surface = Color(0xFFF5F6F8),
    inset = Color(0xFFDDE2E9),
    surfaceRaised = Color(0xFFFFFFFF),
    border = Color(0xFFD3D8DF),
    panelEdge = Color.Transparent,
    textPrimary = Color(0xFF0E1318),
    textSecondary = Color(0xFF3F4955),
    textMuted = Color(0xFF5A6471),
    // The brand red, a shade darker: white label text on it must reach 4.5:1 (WCAG AA).
    accent = Color(0xFFD92D28),
    accentSoft = Color(0xFFF9E1E0),
    onAccent = Color(0xFFFFFFFF),
    success = Color(0xFF15803D),
    warning = Color(0xFFB45309),
    danger = Color(0xFF8B1538),
    dangerSoft = Color(0xFFF2DAE1),
    successSoft = Color(0xFFDFF1E5),
    fokus = Color(0xFF3F51B5),
    nebenbei = Color(0xFF0891B2),
    achtsam = Color(0xFF059669),
    sleep = Color(0xFFDCE0E6),
    calendar = Color(0xFFB07D1A),
    hero = Color(0xFF10151B),
    onHero = Color(0xFFF4F6F8),
    onHeroMuted = Color(0xFFA4AEBA),
    heroAccent = Color(0xFFF0524C),
    isDark = false,
)

/**
 * The palette of the [AppDesign.ETA] design by night: [EtaDayColors] with the lights
 * out. The ground is a blue-black one step darker than the sheets on it, and the
 * hero is paper — at night the heavy block is the light one.
 *
 * [danger] cannot be the wine it is by day, which would vanish here; it is a
 * rose, still clearly not the accent.
 */
val EtaNightColors = EtaColors(
    background = Color(0xFF0B0E12),
    surface = Color(0xFF12161C),
    inset = Color(0xFF222A33),
    surfaceRaised = Color(0xFF1A2028),
    border = Color(0xFF262E38),
    panelEdge = Color.Transparent,
    textPrimary = Color(0xFFF2F5F8),
    textSecondary = Color(0xFFAAB4C0),
    textMuted = Color(0xFF8893A0),
    accent = Color(0xFFEB4640),
    accentSoft = Color(0xFF331B1C),
    // White reaches only 3.8:1 on this red; the near-black ground reaches 4.9:1.
    onAccent = Color(0xFF0E1318),
    success = Color(0xFF4ADE80),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFFB7AA5),
    dangerSoft = Color(0xFF331A26),
    successSoft = Color(0xFF15261C),
    fokus = Color(0xFF8C9EFF),
    nebenbei = Color(0xFF22D3EE),
    achtsam = Color(0xFF34D399),
    sleep = Color(0xFF232A33),
    calendar = Color(0xFFE3B341),
    hero = Color(0xFFF3F5F8),
    onHero = Color(0xFF0E1318),
    onHeroMuted = Color(0xFF47515D),
    heroAccent = Color(0xFFC8231E),
    isDark = true,
)
