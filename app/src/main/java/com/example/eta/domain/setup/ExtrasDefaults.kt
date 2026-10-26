package com.example.eta.domain.setup

/**
 * Which Extras a card starts with when it is planned for the first time —
 * "Einstellungen → Extras".
 *
 * Only switches, no values: an extra switched on here starts with the value its
 * checkbox in the card's own "Extras" box gives when ticked (15 minutes of
 * journey, 30/5 pomodoro, a reminder an hour ahead), and every card can change
 * it. A card that already exists keeps what it has; these are read only where a
 * form opens on a card that has never been asked — a new one, or a bare note
 * being filled in.
 *
 * The defaults are what every form offered before the setting existed: the end
 * sound on, everything else off. "Pause danach" is not here: its default is a
 * length, not a switch, and lives under "Pausen & Freizeit" (`defaultBreakAfter`).
 */
data class ExtrasDefaults(
    val endSound: Boolean = true,
    val travelBefore: Boolean = false,
    val returnAfter: Boolean = false,
    val pomodoro: Boolean = false,
    val reminder: Boolean = false,
)
