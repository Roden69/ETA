package com.example.eta.domain

import com.example.eta.domain.model.Category
import com.example.eta.domain.model.Item
import com.example.eta.domain.model.RecurrenceRule
import com.example.eta.domain.model.WeekParity
import com.example.eta.domain.recurrence.groupRecurring
import com.example.eta.domain.recurrence.recurringTasks
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class RecurringTasksTest {

    private val now = Instant.parse("2026-10-01T08:00:00Z")

    private fun definition(
        name: String,
        rule: RecurrenceRule,
        start: LocalTime,
        length: kotlin.time.Duration,
    ) = Item.newRecurring(
        name = name,
        category = Category.FOKUS,
        recurrenceRule = rule,
        startTime = start,
        estimatedDuration = length,
        now = now,
    )

    @Test
    fun `variants of one task are one task with each variant's own hour and length`() {
        // The example from the issue: Mo, Mi, Fr with three different hours and lengths.
        val groups = groupRecurring(
            listOf(
                definition("Sport", RecurrenceRule.Weekly(DayOfWeek.FRIDAY), LocalTime(13, 0), 15.minutes),
                definition("Sport", RecurrenceRule.Weekly(DayOfWeek.WEDNESDAY), LocalTime(17, 0), 30.minutes),
                definition("Sport", RecurrenceRule.Weekly(DayOfWeek.MONDAY), LocalTime(14, 0), 1.hours),
            ),
        )

        val tasks = recurringTasks(groups)

        assertEquals(1, tasks.size)
        assertEquals(
            listOf(
                Triple(setOf(DayOfWeek.MONDAY), LocalTime(14, 0), 1.hours),
                Triple(setOf(DayOfWeek.WEDNESDAY), LocalTime(17, 0), 30.minutes),
                Triple(setOf(DayOfWeek.FRIDAY), LocalTime(13, 0), 15.minutes),
            ),
            tasks.single().variants.map { Triple(it.weekdays, it.startTime, it.duration) },
        )
    }

    @Test
    fun `days with the same hour and length share one line, a different hour stays its own`() {
        val groups = groupRecurring(
            listOf(
                definition("Vorlesung", RecurrenceRule.Weekly(DayOfWeek.MONDAY), LocalTime(8, 15), 90.minutes),
                definition("Vorlesung", RecurrenceRule.Weekly(DayOfWeek.WEDNESDAY), LocalTime(8, 15), 90.minutes),
                definition("Vorlesung", RecurrenceRule.Weekly(DayOfWeek.FRIDAY), LocalTime(9, 0), 90.minutes),
            ),
        )

        val variants = recurringTasks(groups).single().variants

        assertEquals(
            listOf(
                Triple(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), LocalTime(8, 15), 90.minutes),
                Triple(setOf(DayOfWeek.FRIDAY), LocalTime(9, 0), 90.minutes),
            ),
            variants.map { Triple(it.weekdays, it.startTime, it.duration) },
        )
    }

    @Test
    fun `two hours on the same weekday are two variants, earlier first`() {
        val groups = groupRecurring(
            listOf(
                definition("Achtsamkeit", RecurrenceRule.Weekly(DayOfWeek.MONDAY), LocalTime(18, 0), 10.minutes),
                definition("Achtsamkeit", RecurrenceRule.Weekly(DayOfWeek.MONDAY), LocalTime(8, 0), 10.minutes),
            ),
        )

        val variants = recurringTasks(groups).single().variants

        assertEquals(listOf(LocalTime(8, 0), LocalTime(18, 0)), variants.map { it.startTime })
        assertEquals(listOf(setOf(DayOfWeek.MONDAY), setOf(DayOfWeek.MONDAY)), variants.map { it.weekdays })
    }

    @Test
    fun `variants are ordered by their first weekday, then by hour`() {
        val groups = groupRecurring(
            listOf(
                definition("Wäsche", RecurrenceRule.Weekly(DayOfWeek.SUNDAY), LocalTime(9, 0), 1.hours),
                definition("Wäsche", RecurrenceRule.Weekly(DayOfWeek.TUESDAY), LocalTime(18, 0), 1.hours),
                definition("Wäsche", RecurrenceRule.Weekly(DayOfWeek.TUESDAY), LocalTime(7, 0), 1.hours),
            ),
        )

        val variants = recurringTasks(groups).single().variants

        assertEquals(
            listOf(
                LocalTime(7, 0) to setOf(DayOfWeek.TUESDAY),
                LocalTime(18, 0) to setOf(DayOfWeek.TUESDAY),
                LocalTime(9, 0) to setOf(DayOfWeek.SUNDAY),
            ),
            variants.map { it.startTime to it.weekdays },
        )
    }

    @Test
    fun `tasks are ordered by their earliest hour, then by name`() {
        val groups = groupRecurring(
            listOf(
                definition("Zähne", RecurrenceRule.Weekly(DayOfWeek.MONDAY), LocalTime(7, 0), 5.minutes),
                definition("Lesen", RecurrenceRule.Weekly(DayOfWeek.MONDAY), LocalTime(21, 0), 30.minutes),
                definition("Dehnen", RecurrenceRule.Weekly(DayOfWeek.TUESDAY), LocalTime(7, 0), 10.minutes),
                definition("Dehnen", RecurrenceRule.Weekly(DayOfWeek.FRIDAY), LocalTime(20, 0), 10.minutes),
            ),
        )

        // "Dehnen" starts earliest (07:00, shared with "Zähne"), and by name it wins the tie.
        assertEquals(
            listOf("Dehnen", "Zähne", "Lesen"),
            recurringTasks(groups).map { it.name },
        )
    }

    @Test
    fun `a fortnightly variant keeps its own line and does not merge with the weekly one`() {
        val groups = groupRecurring(
            listOf(
                definition("Hausputz", RecurrenceRule.Weekly(DayOfWeek.SATURDAY), LocalTime(10, 0), 2.hours),
                definition(
                    "Hausputz",
                    RecurrenceRule.Biweekly(DayOfWeek.SATURDAY, WeekParity.EVEN),
                    LocalTime(10, 0),
                    2.hours,
                ),
            ),
        )

        val variants = recurringTasks(groups).single().variants

        assertEquals(2, variants.size)
        assertEquals(2, variants.map { it.group.rhythm }.distinct().size)
    }
}
