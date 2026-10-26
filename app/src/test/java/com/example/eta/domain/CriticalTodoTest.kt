package com.example.eta.domain

import com.example.eta.domain.model.Item
import com.example.eta.domain.model.Priority
import com.example.eta.domain.model.Stage
import com.example.eta.domain.staging.CollectionWindows
import com.example.eta.domain.staging.banDate
import com.example.eta.domain.staging.criticalThreshold
import com.example.eta.domain.staging.daysUntilBan
import com.example.eta.domain.staging.isCriticalInCollection
import com.example.eta.domain.staging.isStaleInCollection
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CriticalTodoTest {

    private val tz = TimeZone.of("Europe/Berlin")
    private val entered = Instant.parse("2026-01-10T09:00:00Z")
    private val windows = CollectionWindows(
        urgentMustDays = 15,
        urgentWantDays = 30,
        mustDays = 60,
        wantDays = 90,
        noPriorityDays = 30,
    )
    private val item = Item.newQuickTodo("Keller aufräumen", entered)

    @Test
    fun `the ban date sits one window after entering the Sammelliste`() {
        // No priority: thirty days.
        assertEquals(LocalDate(2026, 2, 9), item.banDate(tz, windows))
    }

    @Test
    fun `each priority bans on its own window`() {
        assertEquals(LocalDate(2026, 1, 25), item.copy(priority = Priority.URGENT_MUST).banDate(tz, windows))
        assertEquals(LocalDate(2026, 2, 9), item.copy(priority = Priority.URGENT_WANT).banDate(tz, windows))
        assertEquals(LocalDate(2026, 3, 11), item.copy(priority = Priority.MUST).banDate(tz, windows))
        assertEquals(LocalDate(2026, 4, 10), item.copy(priority = Priority.WANT).banDate(tz, windows))
    }

    @Test
    fun `the window counts from the unlock day where that is later`() {
        // Written down on the tenth of January, not to be touched before March:
        // it could not have been planned in February, so it is not banned then.
        val later = item.copy(targetDate = LocalDate(2026, 3, 1))

        assertEquals(LocalDate(2026, 3, 31), later.banDate(tz, windows))
        assertFalse(later.isStaleInCollection(Instant.parse("2026-03-30T12:00:00Z"), tz, windows))
        assertTrue(later.isStaleInCollection(Instant.parse("2026-03-31T12:00:00Z"), tz, windows))
    }

    @Test
    fun `an unlock day before the card was written down changes nothing`() {
        val earlier = item.copy(targetDate = LocalDate(2025, 12, 1))

        assertEquals(LocalDate(2026, 2, 9), earlier.banDate(tz, windows))
    }

    @Test
    fun `days until ban counts down`() {
        val now = Instant.parse("2026-02-05T12:00:00Z")
        assertEquals(4, item.daysUntilBan(now, tz, windows))
    }

    @Test
    fun `within a week of the ban the todo counts as critical`() {
        val now = Instant.parse("2026-02-05T12:00:00Z")
        assertTrue(item.isCriticalInCollection(now, tz, windows))
    }

    @Test
    fun `more than a week out it is not yet critical`() {
        val now = Instant.parse("2026-02-01T12:00:00Z")
        assertEquals(8, item.daysUntilBan(now, tz, windows))
        assertFalse(item.isCriticalInCollection(now, tz, windows))
    }

    @Test
    fun `critical is judged against the card's own window`() {
        val urgent = item.copy(priority = Priority.URGENT_MUST)
        // Ban on the twenty-fifth of January: critical from the eighteenth.
        assertTrue(urgent.isCriticalInCollection(Instant.parse("2026-01-18T12:00:00Z"), tz, windows))
        assertFalse(urgent.isCriticalInCollection(Instant.parse("2026-01-17T12:00:00Z"), tz, windows))
        // A want card of the same age is nowhere near.
        assertFalse(item.copy(priority = Priority.WANT).isCriticalInCollection(Instant.parse("2026-02-05T12:00:00Z"), tz, windows))
    }

    @Test
    fun `an overdue todo stays critical rather than dropping off the list`() {
        val now = Instant.parse("2026-02-14T12:00:00Z")
        assertEquals(-5, item.daysUntilBan(now, tz, windows))
        assertTrue(item.isCriticalInCollection(now, tz, windows))
    }

    @Test
    fun `items outside the Sammelliste have no ban date at all`() {
        val planned = item.copy(stage = Stage.WEEK)
        assertNull(planned.banDate(tz, windows))
        assertNull(planned.daysUntilBan(Instant.parse("2026-02-05T12:00:00Z"), tz, windows))
        assertFalse(planned.isCriticalInCollection(Instant.parse("2026-02-05T12:00:00Z"), tz, windows))
    }

    @Test
    fun `the query threshold admits every card inside a warning window`() {
        val now = Instant.parse("2026-02-05T12:00:00Z")
        // The shortest window (15 days) less the 7-day warning: now - 8 days.
        assertEquals(Instant.parse("2026-01-28T12:00:00Z"), criticalThreshold(now, tz, windows))
        assertTrue(entered <= criticalThreshold(now, tz, windows))
    }
}
