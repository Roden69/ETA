package com.example.eta.domain

import com.example.eta.domain.model.DayPlan
import com.example.eta.domain.reevaluation.DAILY_CATCH_UP_DAYS
import com.example.eta.domain.reevaluation.planTodayAfterCatchUp
import com.example.eta.domain.reevaluation.unsettledDays
import kotlinx.datetime.LocalDate
import kotlin.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Today is the 18th: yesterday is the 17th, the day before it the 16th. */
class CatchUpTest {

    private val today = LocalDate(2026, 10, 18)

    private fun day(dayOfMonth: Int) = LocalDate(2026, 10, dayOfMonth)

    private val window = 1..DAILY_CATCH_UP_DAYS

    @Test
    fun `only yesterday can be made up`() {
        assertEquals(1, DAILY_CATCH_UP_DAYS)
        assertEquals(listOf(day(17)), unsettledDays(today, window, listOf(day(17)), emptySet()))
    }

    @Test
    fun `the day before yesterday is gone`() {
        assertEquals(emptyList<LocalDate>(), unsettledDays(today, window, listOf(day(16)), emptySet()))
        assertEquals(listOf(day(17)), unsettledDays(today, window, listOf(day(16), day(17)), emptySet()))
    }

    @Test
    fun `today is never offered, even with blocks planned for it`() {
        assertEquals(emptyList<LocalDate>(), unsettledDays(today, window, listOf(today), emptySet()))
    }

    @Test
    fun `a settled day is not offered again`() {
        assertEquals(emptyList<LocalDate>(), unsettledDays(today, window, listOf(day(17)), setOf(day(17))))
    }

    @Test
    fun `a day without planned blocks has nothing to catch up`() {
        assertEquals(emptyList<LocalDate>(), unsettledDays(today, window, emptyList(), emptySet()))
    }

    private val stamp = Instant.parse("2026-10-18T20:00:00Z")

    @Test
    fun `an unplanned today is planned after the catch-up`() {
        assertTrue(planTodayAfterCatchUp(null))
        assertTrue(planTodayAfterCatchUp(DayPlan(today)))
    }

    @Test
    fun `a confirmed today is not planned again`() {
        assertFalse(planTodayAfterCatchUp(DayPlan(today, confirmedAt = stamp)))
    }

    @Test
    fun `a settled today is not planned after the catch-up`() {
        assertFalse(planTodayAfterCatchUp(DayPlan(today, settledAt = stamp)))
    }
}
