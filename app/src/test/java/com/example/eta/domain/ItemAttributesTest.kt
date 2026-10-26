package com.example.eta.domain

import com.example.eta.domain.model.Category
import com.example.eta.domain.model.Item
import com.example.eta.domain.model.Priority
import com.example.eta.domain.recurrence.weekdaysOf
import com.example.eta.domain.model.RecurrenceRule
import com.example.eta.ui.attributes.RecurringAttributes
import com.example.eta.ui.attributes.TodoAttributes
import com.example.eta.ui.attributes.withExtrasDefaults
import com.example.eta.domain.model.ItemExtras
import com.example.eta.domain.setup.ExtrasDefaults
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shared attribute form, and the one property that made it necessary: a card
 * that goes through it comes out finished.
 */
class ItemAttributesTest {

    private val now = Instant.parse("2026-09-01T06:00:00Z")
    private val today = LocalDate(2026, 9, 1)

    @Test
    fun `a bare quick-add gets defaults that finish it`() {
        val bare = Item.newQuickTodo("Steuer", now)
        assertFalse(bare.isConcretized)

        val attributes = TodoAttributes.of(bare, today, ExtrasDefaults())
        val finished = bare.concretized(
            category = attributes.category,
            priority = attributes.priority,
            targetDate = today,
            estimatedDuration = attributes.duration,
        )

        assertTrue(finished.isConcretized)
    }

    private fun finished(unlock: LocalDate?) = Item.newTodo(
        name = "Steuer",
        category = Category.FOKUS,
        priority = Priority.MUST,
        targetDate = unlock,
        estimatedDuration = 1.hours,
        now = now,
    )

    @Test
    fun `an unlock day that stands can be brought forward but not pushed back`() {
        val card = finished(LocalDate(2026, 10, 1))

        assertEquals(LocalDate(2026, 9, 15), card.cappedUnlock(LocalDate(2026, 9, 15)))
        assertEquals(LocalDate(2026, 10, 1), card.cappedUnlock(LocalDate(2026, 10, 1)))
        // Later is cut back to the day that stands.
        assertEquals(LocalDate(2026, 10, 1), card.cappedUnlock(LocalDate(2027, 3, 1)))
        // "Heute" is the furthest forward there is.
        assertEquals(null, card.cappedUnlock(null))
    }

    @Test
    fun `a card that is free at once stays free at once`() {
        assertEquals(null, finished(null).cappedUnlock(LocalDate(2027, 3, 1)))
    }

    @Test
    fun `a bare note has not been asked yet and takes any day`() {
        val bare = Item.newQuickTodo("Steuer", now)

        assertEquals(LocalDate(2027, 3, 1), bare.cappedUnlock(LocalDate(2027, 3, 1)))
    }

    @Test
    fun `the form knows whether the day stands, and the latest it may offer`() {
        val bare = TodoAttributes.of(Item.newQuickTodo("Steuer", now), today, ExtrasDefaults())
        assertFalse(bare.unlockFixed)

        val dated = TodoAttributes.of(finished(LocalDate(2026, 10, 1)), today, ExtrasDefaults())
        assertTrue(dated.unlockFixed)
        assertEquals(LocalDate(2026, 10, 1), dated.unlockCeiling)

        val atOnce = TodoAttributes.of(finished(null), today, ExtrasDefaults())
        assertTrue(atOnce.unlockFixed)
        assertEquals(null, atOnce.unlockCeiling)
    }

    @Test
    fun `no route through the form can leave a ToDo without a category`() {
        // `TodoAttributes.category` is not nullable, which is the whole guard: the
        // form has no "ohne Kategorie", so saving cannot produce an unplannable
        // card the way a free-form editor could.
        val finished = Item.newQuickTodo("Steuer", now).concretized(
            category = TodoAttributes().category,
            priority = TodoAttributes().priority,
            targetDate = today,
            estimatedDuration = TodoAttributes().duration,
        )

        assertEquals(Category.FOKUS, finished.category)
        assertEquals(Priority.MUST, finished.priority)
        assertTrue(finished.isConcretized)
    }

    @Test
    fun `editing starts from what the card already says`() {
        val card = Item.newTodo(
            name = "Einkaufen",
            category = Category.NEBENBEI,
            priority = Priority.WANT,
            targetDate = LocalDate(2026, 9, 4),
            estimatedDuration = 90.minutes,
            now = now,
        ).copy(travelBefore = 15.minutes, breakAfter = 20.minutes, endSound = true)

        val attributes = TodoAttributes.of(card, today, ExtrasDefaults(endSound = false))

        assertEquals(Category.NEBENBEI, attributes.category)
        assertEquals(Priority.WANT, attributes.priority)
        assertEquals(LocalDate(2026, 9, 4), attributes.unlockFrom)
        assertEquals(90.minutes, attributes.duration)
        assertEquals(15.minutes, attributes.travelBefore)
        assertEquals(20.minutes, attributes.breakAfter)
        assertTrue(attributes.endSound)
    }

    @Test
    fun `an unlock day already past is kept, because the ban clock counts from it`() {
        val overdue = Item.newTodo(
            name = "Steuer",
            category = Category.FOKUS,
            priority = Priority.MUST,
            targetDate = LocalDate(2026, 8, 20),
            estimatedDuration = 1.hours,
            now = now,
        )

        // Dropping it on an edit would wind the one-month clock back to the day
        // the card was written down.
        assertEquals(LocalDate(2026, 8, 20), TodoAttributes.of(overdue, today, ExtrasDefaults()).unlockFrom)
    }

    @Test
    fun `a new card is free at once and carries no unlock day`() {
        assertEquals(null, TodoAttributes().unlockFrom)
    }

    @Test
    fun `a bare recurring note is offered a weekday rather than none`() {
        val bare = Item.newQuickRecurring("Joggen", now)
        assertFalse(bare.isConcretized)

        // An empty set produces no rule at all, so the form must never open on one:
        // "Sichern" would be enabled with nothing to save.
        assertTrue(RecurringAttributes.of(bare, ExtrasDefaults()).weekdays.isNotEmpty())
    }

    @Test
    fun `a rule reads back as the weekdays it fires on`() {
        assertEquals(setOf(DayOfWeek.TUESDAY), RecurrenceRule.Weekly(DayOfWeek.TUESDAY).weekdaysOf())
        assertEquals(DayOfWeek.entries.toSet(), RecurrenceRule.Daily.weekdaysOf())
    }

    @Test
    fun `recurring attributes carry a card's own start and length`() {
        val card = Item.newRecurring(
            name = "Joggen",
            category = Category.ACHTSAM,
            recurrenceRule = RecurrenceRule.Weekly(DayOfWeek.THURSDAY),
            startTime = LocalTime(7, 30),
            estimatedDuration = 45.minutes,
            now = now,
        ).copy(travelBefore = 10.minutes)

        val attributes = RecurringAttributes.of(card, ExtrasDefaults(travelBefore = false))

        assertEquals(Category.ACHTSAM, attributes.category)
        assertEquals(setOf(DayOfWeek.THURSDAY), attributes.weekdays)
        assertEquals(LocalTime(7, 30), attributes.startTime)
        assertEquals(45.minutes, attributes.duration)
        assertEquals(10.minutes, attributes.travelBefore)
    }

    @Test
    fun `a bare note is filled in with the extras switched on for new cards`() {
        val defaults = ExtrasDefaults(endSound = false, travelBefore = true, pomodoro = true, reminder = true)

        val attributes = TodoAttributes.of(Item.newQuickTodo("Steuer", now), today, defaults)

        assertFalse(attributes.endSound)
        assertEquals(15.minutes, attributes.travelBefore)
        assertEquals(null, attributes.returnAfter)
        assertEquals(30.minutes, attributes.extras.pomodoroWork)
        assertEquals(5.minutes, attributes.extras.pomodoroPause)
        assertEquals(1, attributes.extras.reminderLeadHours)
    }

    @Test
    fun `a planned card keeps its own extras whatever the defaults say`() {
        val card = finished(null).copy(endSound = true, returnAfter = 10.minutes)

        val attributes = TodoAttributes.of(card, today, ExtrasDefaults(endSound = false, travelBefore = true))

        assertTrue(attributes.endSound)
        assertEquals(null, attributes.travelBefore)
        assertEquals(10.minutes, attributes.returnAfter)
    }

    @Test
    fun `a new card starts without the end sound once it is switched off by default`() {
        assertFalse(TodoAttributes().withExtrasDefaults(ExtrasDefaults(endSound = false)).endSound)
        assertTrue(TodoAttributes().withExtrasDefaults(ExtrasDefaults()).endSound)
    }

    @Test
    fun `an extra a new form already carries keeps its value under the defaults`() {
        val form = TodoAttributes(travelBefore = 30.minutes, extras = ItemExtras(reminderLeadHours = 3))

        val attributes = form.withExtrasDefaults(ExtrasDefaults(travelBefore = true, reminder = true))

        assertEquals(30.minutes, attributes.travelBefore)
        assertEquals(3, attributes.extras.reminderLeadHours)
    }

    @Test
    fun `a bare recurring note takes the defaults, a standing task keeps its own`() {
        val defaults = ExtrasDefaults(endSound = false, returnAfter = true)
        val bare = RecurringAttributes.of(Item.newQuickRecurring("Joggen", now), defaults)
        assertFalse(bare.endSound)
        assertEquals(15.minutes, bare.returnAfter)

        val standing = Item.newRecurring(
            name = "Joggen",
            category = Category.ACHTSAM,
            recurrenceRule = RecurrenceRule.Weekly(DayOfWeek.THURSDAY),
            startTime = LocalTime(7, 30),
            estimatedDuration = 45.minutes,
            now = now,
        ).copy(endSound = true)
        val kept = RecurringAttributes.of(standing, defaults)
        assertTrue(kept.endSound)
        assertEquals(null, kept.returnAfter)
    }
}
