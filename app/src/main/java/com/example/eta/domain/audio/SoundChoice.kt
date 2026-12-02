package com.example.eta.domain.audio

/**
 * The sounds Eta ships, each a short mp3 with its silent tail cut off.
 *
 * Any of them can be given to any [SoundSlot]; [id] is what a stored choice names,
 * so a rename here would orphan a saved setting.
 */
enum class BundledTone(val id: String, val label: String) {
    HINT("notification", "Eta Hinweis"),
    PLANNING("planning_start", "Eta Planung"),
    START("task_start", "Eta Start"),
    END("task_end", "Eta Ende"),
    ASK("still_active", "Eta Nachfrage"),
    PAUSE("pom_pause_start", "Eta Pause"),
    WORK("pom_work_start", "Eta Arbeit"),
}

/** One thing Eta announces by sound, with the tone it starts with. */
enum class SoundSlot(val key: String, val label: String, val defaultTone: BundledTone) {
    REMINDER("reminder", "Erinnerung", BundledTone.HINT),
    PLANNING("planning", "Planungsphase", BundledTone.PLANNING),
    TASK_START("task_start", "Aufgabe beginnt", BundledTone.START),
    TASK_END("task_end", "Aufgabe endet", BundledTone.END),
    STILL_ACTIVE("still_active", "Nachfrage „Noch bei der Sache?“", BundledTone.ASK),
    POMODORO_PAUSE("pomodoro_pause", "Pause beginnt, Timer fertig", BundledTone.PAUSE),
    POMODORO_WORK("pomodoro_work", "Arbeitsphase beginnt, Belohnung voll", BundledTone.WORK),
}

/** What a [SoundSlot] plays. */
sealed interface SoundChoice {
    /** One of Eta's own tones. */
    data class Bundled(val tone: BundledTone) : SoundChoice

    /** The phone's default notification tone, whatever it is set to. */
    data object SystemDefault : SoundChoice

    /** A file the user picked, kept in the app's own storage under [name] as shown. */
    data class Custom(val name: String) : SoundChoice
}

/** The tone a slot has until the user chooses another. */
fun SoundSlot.defaultChoice(): SoundChoice = SoundChoice.Bundled(defaultTone)

/** The stored form: `bundled:<tone>`, `system` or `custom:<name>`. */
fun SoundChoice.encode(): String = when (this) {
    is SoundChoice.Bundled -> "bundled:${tone.name}"
    SoundChoice.SystemDefault -> "system"
    is SoundChoice.Custom -> "custom:$name"
}

/** Reads a stored choice back; anything unknown or missing is the slot's default. */
fun decodeSoundChoice(stored: String?, slot: SoundSlot): SoundChoice {
    if (stored == null) return slot.defaultChoice()
    if (stored == "system") return SoundChoice.SystemDefault
    val (kind, value) = stored.split(':', limit = 2).let { it[0] to it.getOrNull(1) }
    return when (kind) {
        "bundled" -> BundledTone.entries.firstOrNull { it.name == value }?.let { SoundChoice.Bundled(it) }
        "custom" -> value?.takeIf { it.isNotBlank() }?.let { SoundChoice.Custom(it) }
        else -> null
    } ?: slot.defaultChoice()
}
