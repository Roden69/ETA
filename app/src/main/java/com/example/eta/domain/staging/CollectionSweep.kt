package com.example.eta.domain.staging

import com.example.eta.domain.model.Item
import com.example.eta.domain.model.Priority
import com.example.eta.domain.model.Stage
import kotlin.time.Instant
import kotlinx.datetime.DateTimePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** How long a banned ToDo stays on the Sperrliste and cannot be re-created. */
const val SPERRLISTE_LOCK_MONTHS = 6

/** How far ahead of the ban a ToDo is flagged as critical on the dashboard. */
const val CRITICAL_WARNING_DAYS = 7

/** The shortest window the settings accept, in days. */
const val COLLECTION_DAYS_MIN = 1

/** The longest window the settings accept, in days. */
const val COLLECTION_DAYS_MAX = 365

/** Windows of a new install, by priority; see [CollectionWindows]. */
const val DEFAULT_COLLECTION_DAYS_URGENT_MUST = 15
const val DEFAULT_COLLECTION_DAYS_URGENT_WANT = 30
const val DEFAULT_COLLECTION_DAYS_MUST = 60
const val DEFAULT_COLLECTION_DAYS_WANT = 90
const val DEFAULT_COLLECTION_DAYS_NO_PRIORITY = 30

/**
 * How many days a ToDo may linger in the Sammelliste before it is banned, per
 * priority. A card without a priority — an unconcretized Quick-Add note — has a
 * window of its own.
 *
 * Some cards are ideas that need not happen this month, so the window is the
 * user's to set. [CollectionWindows.DEFAULT] is the one month the app used
 * before the windows existed: a database with no setup row keeps that behaviour.
 */
data class CollectionWindows(
    val urgentMustDays: Int,
    val urgentWantDays: Int,
    val mustDays: Int,
    val wantDays: Int,
    val noPriorityDays: Int,
) {
    /** The window that applies to a card of [priority]. */
    fun daysFor(priority: Priority?): Int = when (priority) {
        Priority.URGENT_MUST -> urgentMustDays
        Priority.URGENT_WANT -> urgentWantDays
        Priority.MUST -> mustDays
        Priority.WANT -> wantDays
        null -> noPriorityDays
    }

    /**
     * The shortest of the five. The SQL prefilter must admit every card that any
     * window could ban, so it runs on this one and each card is narrowed in Kotlin.
     */
    val shortestDays: Int
        get() = minOf(urgentMustDays, urgentWantDays, mustDays, wantDays, noPriorityDays)

    companion object {
        val DEFAULT = CollectionWindows(
            urgentMustDays = 30,
            urgentWantDays = 30,
            mustDays = 30,
            wantDays = 30,
            noPriorityDays = 30,
        )
    }
}

/** A Sammelliste ToDo inside the warning window, with the days it has left. */
data class CollectionCountdown(val item: Item, val daysUntilBan: Int)

/**
 * Items that entered the Sammelliste at or before this instant may be overdue
 * under some window. Used to push the filtering down into the query instead of
 * loading every item; each candidate is then judged by its own window.
 */
fun collectionTimeoutThreshold(now: Instant, timeZone: TimeZone, windows: CollectionWindows): Instant =
    now.minus(DateTimePeriod(days = windows.shortestDays), timeZone)

/**
 * When the waiting clock starts for this item, or null when it has none.
 *
 * [Item.enteredCollectionAt] — not [Item.updatedAt]: editing a ToDo must not buy
 * it another window — **or the day it is unlocked from, where that is later**. A
 * card that says "not before March" cannot be planned before March, and banning
 * it in February for not having been planned would punish the user for the app's
 * own rule. So the window is counted from the first day it could have been used.
 *
 * The two queries that look for old entries still filter on `enteredCollectionAt`
 * alone. That is a superset — this is never earlier — and each caller narrows it
 * here, so the calendar-aware rule stays in one place.
 */
fun Item.collectionClockStart(timeZone: TimeZone): Instant? {
    val entered = enteredCollectionAt ?: return null
    val unlocked = availableFrom?.atStartOfDayIn(timeZone) ?: return entered
    return maxOf(entered, unlocked)
}

/** True once the item has sat in the Sammelliste past its window. */
fun Item.isStaleInCollection(now: Instant, timeZone: TimeZone, windows: CollectionWindows): Boolean {
    if (stage != Stage.COLLECTION) return false
    val start = collectionClockStart(timeZone) ?: return false
    val deadline = start.plus(DateTimePeriod(days = windows.daysFor(priority)), timeZone)
    return now >= deadline
}

/**
 * The date this ToDo would be banned onto the Sperrliste, or null when the rule
 * does not apply to it.
 */
fun Item.banDate(timeZone: TimeZone, windows: CollectionWindows): LocalDate? {
    if (stage != Stage.COLLECTION) return null
    val start = collectionClockStart(timeZone) ?: return null
    return start
        .plus(DateTimePeriod(days = windows.daysFor(priority)), timeZone)
        .toLocalDateTime(timeZone)
        .date
}

/** Days left before the ban; negative once overdue, null when not applicable. */
fun Item.daysUntilBan(now: Instant, timeZone: TimeZone, windows: CollectionWindows): Int? {
    val ban = banDate(timeZone, windows) ?: return null
    return now.toLocalDateTime(timeZone).date.daysUntil(ban)
}

/**
 * Shown in dashboard box 0. "Kritisch" means about to expire *into the Sperrliste* —
 * the rule this warning hangs off in Konzept.md — not about to miss a deadline,
 * which box 3 covers separately.
 */
fun Item.isCriticalInCollection(now: Instant, timeZone: TimeZone, windows: CollectionWindows): Boolean {
    val days = daysUntilBan(now, timeZone, windows) ?: return false
    return days <= CRITICAL_WARNING_DAYS
}

/**
 * ToDos that entered the Sammelliste at or before this instant are within the
 * warning window of at least one priority. Lets the dashboard query filter in SQL.
 */
fun criticalThreshold(now: Instant, timeZone: TimeZone, windows: CollectionWindows): Instant =
    collectionTimeoutThreshold(now, timeZone, windows)
        .plus(DateTimePeriod(days = CRITICAL_WARNING_DAYS), timeZone)

/** Moves the item onto the Sperrliste, banned from re-creation for half a year. */
fun Item.lockedForSperrliste(now: Instant, timeZone: TimeZone): Item = copy(
    stage = Stage.LOCKED,
    lockedUntil = now.plus(DateTimePeriod(months = SPERRLISTE_LOCK_MONTHS), timeZone),
    updatedAt = now,
)
