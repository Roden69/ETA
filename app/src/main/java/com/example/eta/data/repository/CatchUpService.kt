package com.example.eta.data.repository

import com.example.eta.data.local.DayPlanDao
import com.example.eta.data.local.PlannedBlockDao
import com.example.eta.domain.reevaluation.DAILY_CATCH_UP_DAYS
import com.example.eta.domain.reevaluation.unsettledDays
import kotlin.time.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn

/**
 * Making up the evening that was missed.
 *
 * Only yesterday can be made up ([DAILY_CATCH_UP_DAYS]): a missed evening is the most
 * common way the rhythm breaks, and its repair is one tap on the dashboard. Miss two
 * in a row and the older one stays unsettled for good — it costs the streak and its
 * points, and nothing offers it again.
 *
 * **Contracts are not paid retroactively.** A contract is a promise attested to
 * on the day; saying a day later that it was kept is a different act, and one
 * the reevaluation of a caught-up evening is in no position to witness. The
 * harvest of what was actually ticked off is another matter — that record
 * exists, and it is paid.
 */
class CatchUpService(
    private val dayPlanDao: DayPlanDao,
    private val blockDao: PlannedBlockDao,
    private val clock: Clock = Clock.System,
    private val timeZone: TimeZone = TimeZone.currentSystemDefault(),
) {

    /** The dashboard's days: yesterday, if it had a plan and was never settled. */
    suspend fun dailyDays(): List<LocalDate> {
        val today = clock.todayIn(timeZone)
        val from = today.minus(DatePeriod(days = DAILY_CATCH_UP_DAYS))
        val to = today.minus(DatePeriod(days = 1))
        return unsettledDays(
            today = today,
            daysBack = 1..DAILY_CATCH_UP_DAYS,
            planned = blockDao.findDatesWithBlocks(from, to),
            settled = dayPlanDao.findSettledDates(from, to).toSet(),
        )
    }
}
