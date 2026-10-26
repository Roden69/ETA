package com.example.eta.domain

import com.example.eta.domain.recurrence.StretchLane
import com.example.eta.domain.recurrence.overlapLanes
import org.junit.Assert.assertEquals
import org.junit.Test

/** The lanes the week chart draws overlapping tasks in (#35), and the width each one gets (#57). */
class WeekLanesTest {

    @Test
    fun `stretches that do not meet share one lane`() {
        val lanes = overlapLanes(listOf(0..59, 60..119, 200..260))

        assertEquals(listOf(StretchLane(0, 1), StretchLane(0, 1), StretchLane(0, 1)), lanes)
    }

    @Test
    fun `an overlap takes a second lane beside the first`() {
        val lanes = overlapLanes(listOf(540..719, 600..660))

        assertEquals(listOf(StretchLane(0, 2), StretchLane(1, 2)), lanes)
    }

    @Test
    fun `a stretch reuses the first lane that has ended before it starts`() {
        // 9:00–11:59 and 10:00–10:59 need two lanes; 11:30–11:59 fits back into
        // the second one, which has been free since 10:59.
        val lanes = overlapLanes(listOf(540..719, 600..659, 690..719))

        assertEquals(listOf(StretchLane(0, 2), StretchLane(1, 2), StretchLane(1, 2)), lanes)
    }

    @Test
    fun `touching minutes overlap, the next minute does not`() {
        val touching = overlapLanes(listOf(100..200, 200..300))
        val adjacent = overlapLanes(listOf(100..200, 201..300))

        assertEquals(listOf(StretchLane(0, 2), StretchLane(1, 2)), touching)
        assertEquals(listOf(StretchLane(0, 1), StretchLane(0, 1)), adjacent)
    }

    @Test
    fun `a lone bar beside an overlapping pair keeps the full width`() {
        // The Wednesday case of #57: one overlap elsewhere on the day must not halve
        // a bar that meets nothing.
        val lanes = overlapLanes(listOf(540..719, 600..660, 900..960))

        assertEquals(listOf(StretchLane(0, 2), StretchLane(1, 2), StretchLane(0, 1)), lanes)
    }

    @Test
    fun `a chain of overlaps is one cluster even when its ends do not meet`() {
        // A meets B and B meets C, but A and C do not: all three share one cluster,
        // and C reuses A's lane because A has ended before C begins.
        val lanes = overlapLanes(listOf(0..10, 8..20, 18..30))

        assertEquals(listOf(StretchLane(0, 2), StretchLane(1, 2), StretchLane(0, 2)), lanes)
    }

    @Test
    fun `two clusters on one day each count their own lanes`() {
        val lanes = overlapLanes(listOf(0..10, 5..15, 5..15, 500..510, 900..960))

        assertEquals(
            listOf(
                StretchLane(0, 3),
                StretchLane(1, 3),
                StretchLane(2, 3),
                StretchLane(0, 1),
                StretchLane(0, 1),
            ),
            lanes,
        )
    }

    @Test
    fun `an empty day needs no lane`() {
        assertEquals(emptyList<StretchLane>(), overlapLanes(emptyList()))
    }
}
