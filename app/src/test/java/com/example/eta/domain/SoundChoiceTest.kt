package com.example.eta.domain

import com.example.eta.domain.audio.BundledTone
import com.example.eta.domain.audio.SoundChoice
import com.example.eta.domain.audio.SoundSlot
import com.example.eta.domain.audio.decodeSoundChoice
import com.example.eta.domain.audio.defaultChoice
import com.example.eta.domain.audio.encode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SoundChoiceTest {

    private val slot = SoundSlot.TASK_END

    @Test
    fun `every choice survives being stored and read back`() {
        val choices = BundledTone.entries.map { SoundChoice.Bundled(it) } +
            SoundChoice.SystemDefault +
            SoundChoice.Custom("Klingel: leise.mp3")

        choices.forEach { assertEquals(it, decodeSoundChoice(it.encode(), slot)) }
    }

    @Test
    fun `nothing stored means the slot's own tone`() {
        assertEquals(slot.defaultChoice(), decodeSoundChoice(null, slot))
        assertEquals(SoundChoice.Bundled(BundledTone.END), decodeSoundChoice(null, slot))
    }

    @Test
    fun `an unknown or empty stored value falls back to the slot's own tone`() {
        listOf("", "bundled:GONE", "custom:", "custom:   ", "loud", "bundled").forEach {
            assertEquals(it, slot.defaultChoice(), decodeSoundChoice(it, slot))
        }
    }

    @Test
    fun `a custom name may contain the separator`() {
        val choice = SoundChoice.Custom("a:b:c.ogg")
        assertEquals(choice, decodeSoundChoice(choice.encode(), slot))
    }

    @Test
    fun `the seven slots start on seven different tones`() {
        assertEquals(SoundSlot.entries.size, SoundSlot.entries.map { it.defaultTone }.toSet().size)
        assertNotEquals(SoundSlot.TASK_START.defaultTone, SoundSlot.TASK_END.defaultTone)
    }

    @Test
    fun `tone ids name the shipped files`() {
        assertEquals(
            setOf("notification", "planning_start", "task_start", "task_end", "still_active", "pom_pause_start", "pom_work_start"),
            BundledTone.entries.map { it.id }.toSet(),
        )
    }
}
