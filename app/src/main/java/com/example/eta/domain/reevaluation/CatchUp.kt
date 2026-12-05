package com.example.eta.domain.reevaluation

import com.example.eta.domain.model.DayPlan
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/**
 * How far back a missed evening can still be made up: yesterday only. An older
 * one is gone, and with it the streak.
 */
const val DAILY_CATCH_UP_DAYS = 1

/**
 * The past days that had planned blocks and were never settled, oldest first.
 *
 * [daysBack] counts from [today]: 1 is yesterday. A day without a block has
 * nothing to settle and is left alone; a settled day is never offered again.
 */
fun unsettledDays(
    today: LocalDate,
    daysBack: IntRange,
    planned: Collection<LocalDate>,
    settled: Set<LocalDate>,
): List<LocalDate> {
    val plannedDays = planned.toSet()
    return daysBack
        .map { today.minus(DatePeriod(days = it)) }
        .filter { it in plannedDays && it !in settled }
        .sorted()
}

/**
 * Whether a finished catch-up run ends in today's planner.
 *
 * Only while today is still ahead of its evening: a day that is already settled has
 * been closed and there is nothing left to plan in it, however its plan stands.
 */
fun planTodayAfterCatchUp(todayPlan: DayPlan?): Boolean =
    todayPlan?.isConfirmed != true && todayPlan?.isSettled != true
