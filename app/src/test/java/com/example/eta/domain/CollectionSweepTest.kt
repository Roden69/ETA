package com.example.eta.domain

import com.example.eta.domain.model.Item
import com.example.eta.domain.model.Priority
import com.example.eta.domain.model.Stage
import com.example.eta.domain.staging.CollectionWindows
import com.example.eta.domain.staging.collectionTimeoutThreshold
import com.example.eta.domain.staging.isStaleInCollection
import com.example.eta.domain.staging.lockedForSperrliste
import kotlin.time.Instant
import kotlinx.datetime.DateTimePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CollectionSweepTest {

    private val tz = TimeZone.of("Europe/Berlin")
    private val entered = Instant.parse("2026-01-10T09:00:00Z")
    private val windows = CollectionWindows(
        urgentMustDays = 15,
        urgentWantDays = 30,
        mustDays = 60,
        wantDays = 90,
        noPriorityDays = 30,
    )

    private fun collectionTodo(priority: Priority? = null) =
        Item.newQuickTodo("Keller aufräumen", entered).copy(priority = priority)

    @Test
    fun `a fresh todo is not stale`() {
        val item = collectionTodo()
        val threeWeeksLater = entered.plus(DateTimePeriod(days = 21), tz)
        assertFalse(item.isStaleInCollection(threeWeeksLater, tz, windows))
    }

    @Test
    fun `a todo without priority becomes stale exactly after its own window`() {
        val item = collectionTodo()
        assertFalse(item.isStaleInCollection(entered.plus(DateTimePeriod(days = 29), tz), tz, windows))
        assertTrue(item.isStaleInCollection(entered.plus(DateTimePeriod(days = 30), tz), tz, windows))
    }

    @Test
    fun `an urgent must todo goes stale after fifteen days`() {
        val item = collectionTodo(Priority.URGENT_MUST)
        assertFalse(item.isStaleInCollection(entered.plus(DateTimePeriod(days = 14), tz), tz, windows))
        assertTrue(item.isStaleInCollection(entered.plus(DateTimePeriod(days = 15), tz), tz, windows))
    }

    @Test
    fun `a want todo is still in the Sammelliste at sixty days and stale at ninety`() {
        val item = collectionTodo(Priority.WANT)
        assertFalse(item.isStaleInCollection(entered.plus(DateTimePeriod(days = 60), tz), tz, windows))
        assertTrue(item.isStaleInCollection(entered.plus(DateTimePeriod(days = 90), tz), tz, windows))
    }

    @Test
    fun `items outside the Sammelliste never go stale`() {
        val planned = collectionTodo().copy(stage = Stage.WEEK)
        val muchLater = entered.plus(DateTimePeriod(months = 6), tz)
        assertFalse(planned.isStaleInCollection(muchLater, tz, windows))
    }

    @Test
    fun `locking moves the item to the Sperrliste for half a year`() {
        val now = entered.plus(DateTimePeriod(months = 1), tz)
        val locked = collectionTodo().lockedForSperrliste(now, tz)

        assertEquals(Stage.LOCKED, locked.stage)
        assertEquals(now.plus(DateTimePeriod(months = 6), tz), locked.lockedUntil)
    }

    @Test
    fun `the query threshold uses the shortest window so every card is admitted`() {
        val now = Instant.parse("2026-03-15T12:00:00Z")
        // The shortest window (fifteen days) sets the prefilter; longer windows are narrowed per card.
        assertEquals(
            Instant.parse("2026-02-28T12:00:00Z"),
            collectionTimeoutThreshold(now, tz, windows),
        )
    }

    @Test
    fun `the default windows are one month for every priority`() {
        listOf(null, Priority.URGENT_MUST, Priority.URGENT_WANT, Priority.MUST, Priority.WANT).forEach {
            assertEquals(30, CollectionWindows.DEFAULT.daysFor(it))
        }
    }
}
