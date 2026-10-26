package com.example.eta.data.repository

import com.example.eta.data.local.ItemDao
import com.example.eta.domain.chain.isFinishedForChain
import com.example.eta.domain.chain.isWaitingFollowUp
import com.example.eta.domain.model.Category
import com.example.eta.domain.growth.GrowthSetting
import com.example.eta.domain.growth.withBufferAdded
import com.example.eta.domain.growth.withGrowth
import com.example.eta.domain.model.Item
import com.example.eta.domain.model.ItemExtras
import com.example.eta.domain.model.withExtras
import com.example.eta.domain.model.Priority
import com.example.eta.domain.model.Stage
import com.example.eta.domain.subtask.SubtaskDraft
import com.example.eta.domain.model.normalizeName
import com.example.eta.domain.planning.weekStageOf
import com.example.eta.domain.recurrence.Rhythm
import com.example.eta.domain.recurrence.rulesWithTimes
import com.example.eta.domain.staging.CollectionCountdown
import com.example.eta.domain.staging.CollectionWindows
import com.example.eta.domain.staging.collectionTimeoutThreshold
import com.example.eta.domain.staging.criticalThreshold
import com.example.eta.domain.staging.daysUntilBan
import com.example.eta.domain.staging.isCriticalInCollection
import com.example.eta.domain.staging.isStaleInCollection
import com.example.eta.domain.staging.lockedForSperrliste
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import java.util.UUID

/** Outcome of creating a ToDo and its optional follow-up chain. */
sealed interface AddItemResult {
    data class Added(val item: Item) : AddItemResult
    data class BlockedByLock(val lockedUntil: Instant, val lockedName: String? = null) : AddItemResult
}

class ItemRepository(
    private val itemDao: ItemDao,
    /**
     * The steps inside a card, written wherever a card is written.
     *
     * Here rather than in each of the six screens that finish a card: a group's
     * list has to land on **every** definition of a family — one definition per
     * weekday — and a screen that had to know that is a screen that can get it
     * wrong. Passing an empty list is the ordinary case and clears nothing that
     * was not passed, since a card with no subtasks is a group with an empty list.
     */
    private val subtaskRepository: SubtaskRepository,
    /**
     * The Sammelliste's waiting time per priority, from the stored setup. A flow,
     * so a change in the settings reaches the dashboard and the Listen tab at once.
     */
    private val collectionWindows: Flow<CollectionWindows>,
    private val clock: Clock = Clock.System,
    private val timeZone: TimeZone = TimeZone.currentSystemDefault(),
) {

    fun observeStage(stage: Stage): Flow<List<Item>> = itemDao.observeByStage(stage)

    fun observeOpenDeadlines(): Flow<List<Item>> = itemDao.observeOpenDeadlines()

    /**
     * Sammelliste entries about to be banned onto the Sperrliste — dashboard box 0.
     * The SQL window is widened slightly and narrowed exactly in Kotlin, so the
     * calendar-aware rule stays in one place.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeCriticalCollectionItems(): Flow<List<CollectionCountdown>> =
        collectionWindows.flatMapLatest { windows ->
            itemDao
                .observeCollectionEnteredBefore(criticalThreshold(clock.now(), timeZone, windows))
                .map { items ->
                    val now = clock.now()
                    items
                        .filter { it.isCriticalInCollection(now, timeZone, windows) }
                        .map { CollectionCountdown(it, checkNotNull(it.daysUntilBan(now, timeZone, windows))) }
                }
        }

    fun observeRecurringDefinitions(): Flow<List<Item>> = itemDao.observeRecurringDefinitions()

    /** ToDos a group can absorb as steps — the week's goals and the backlog. */
    fun observeFoldCandidates(): Flow<List<Item>> = itemDao.observeFoldCandidates()

    /** Retires swallowed tasks while making their successors wait on the survivor. */
    suspend fun retireFolded(ids: Collection<String>, survivorId: String) =
        itemDao.retireFolded(ids, clock.now(), survivorId)

    suspend fun findById(id: String): Item? = itemDao.findById(id)

    /**
     * Quick-Add from the dashboard. Refused when the same name is still banned,
     * so the Sperrliste cannot be circumvented by simply retyping the ToDo.
     */
    suspend fun addQuickTodo(name: String): AddItemResult {
        val now = clock.now()
        itemDao.findActiveLock(normalizeName(name), now)?.let { locked ->
            return AddItemResult.BlockedByLock(locked.lockedUntil ?: now)
        }
        val item = Item.newQuickTodo(name, now)
        itemDao.upsert(item)
        return AddItemResult.Added(item)
    }

    /**
     * The recurring Quick-Add: also name only, and refused by the same lock.
     *
     * It lands in the Sammelliste rather than the schedule, because it has no
     * rule yet — asking for weekdays and a duration at the moment of the thought
     * is what a Quick-Add is supposed to spare the user.
     */
    suspend fun addQuickRecurring(name: String): AddItemResult {
        val now = clock.now()
        itemDao.findActiveLock(normalizeName(name), now)?.let { locked ->
            return AddItemResult.BlockedByLock(locked.lockedUntil ?: now)
        }
        val item = Item.newQuickRecurring(name, now)
        itemDao.upsert(item)
        return AddItemResult.Added(item)
    }

    suspend fun add(
        item: Item,
        subtasks: List<SubtaskDraft> = emptyList(),
        folded: Collection<String> = emptyList(),
        /** The steps after this card, in order; each waits for the one before. */
        followUps: List<String> = emptyList(),
    ): AddItemResult {
        val now = clock.now()
        itemDao.findActiveLock(item.normalizedName, now)?.let { locked ->
            return AddItemResult.BlockedByLock(locked.lockedUntil ?: now, item.name)
        }
        // Before any write: a refused step must not leave the card or half a chain behind.
        lockedFollowUp(followUps)?.let { return it }
        itemDao.upsert(item)
        if (subtasks.isNotEmpty()) subtaskRepository.save(item.id, subtasks)
        itemDao.retireFolded(folded, now, item.id)
        itemDao.writeFollowUps(item, followUps, now)
        return AddItemResult.Added(item)
    }

    /**
     * Writes an item the Sperrliste has no business vetoing.
     *
     * The ban exists to stop an idea being hoarded for a month and then retyped
     * under the same name. An appointment out of a calendar is not that: it is a
     * fact about the world, and refusing to show it would not move it. The same
     * exemption a "Nachholen von …" already has, made explicit rather than
     * arrived at by calling `update` on a row that does not exist yet.
     */
    suspend fun addWithoutLockCheck(item: Item) = itemDao.upsert(item)

    suspend fun update(item: Item) {
        val now = clock.now()
        itemDao.upsert(item.copy(updatedAt = now))
        // A card that is finished releases whatever waits for it — see FollowUps.kt.
        if (item.completedAt != null) itemDao.applyFollowUpTransition(item.id, finished = true, now = now)
    }

    /**
     * Removes a card. A waiting step's successors inherit its predecessor; otherwise
     * successors are released because their predecessor is gone.
     */
    suspend fun delete(item: Item) {
        val now = clock.now()
        val current = itemDao.findById(item.id) ?: return
        val inheritor = current.followUpOfId?.takeIf { current.isWaitingFollowUp() }
        if (inheritor != null) {
            val predecessor = itemDao.findById(inheritor)
            val moved = itemDao.findFollowUpsOf(current.id).map { child ->
                child.copy(
                    followUpOfId = inheritor,
                    enteredCollectionAt = if (predecessor?.isFinishedForChain() == true) now else null,
                    updatedAt = now,
                )
            }
            if (moved.isNotEmpty()) itemDao.upsertAll(moved)
        } else {
            itemDao.applyFollowUpTransition(current.id, finished = true, now = now)
        }
        itemDao.delete(current)
    }

    /** Names of predecessors that a follow-up waits for, by id — for "danach: …". */
    fun observeFollowUpPredecessorNames(): Flow<Map<String, String>> =
        itemDao.observePredecessorNames().map { rows -> rows.associate { it.id to it.name } }

    /**
     * Appends [names] as steps after the last step of the chain of [predecessorId].
     *
     * Read fresh by id: the caller has usually just saved the predecessor's new
     * attributes, and the steps inherit those, not the screen's older copy.
     */
    suspend fun appendFollowUps(predecessorId: String, names: List<String>): AddItemResult? {
        val predecessor = itemDao.findById(predecessorId) ?: return null
        lockedFollowUp(names)?.let { return it }
        var tail = predecessor
        while (true) tail = itemDao.findFollowUpsOf(tail.id).firstOrNull() ?: break
        itemDao.writeFollowUps(tail, names, clock.now())
        return AddItemResult.Added(predecessor)
    }

    /**
     * The first of [names] the Sperrliste still bans, or null. Every name a user
     * typed is checked, not only the card's own: a step is a ToDo like any other,
     * and the ban exists so an idea cannot be retyped under the same name.
     * Read-only, so a screen can ask before it saves anything.
     */
    suspend fun lockedFollowUp(names: List<String>): AddItemResult.BlockedByLock? {
        val now = clock.now()
        for (name in names.map(String::trim).filter(String::isNotEmpty)) {
            val locked = itemDao.findActiveLock(normalizeName(name), now) ?: continue
            return AddItemResult.BlockedByLock(locked.lockedUntil ?: now, name)
        }
        return null
    }

    /**
     * Fills in the attributes a Quick-Add ToDo was created without.
     *
     * [travelBefore] and [breakAfter] are defaults for the blocks this will
     * produce rather than part of the task itself; [endSound] says whether the
     * end of its planned time announces itself.
     */
    suspend fun concretize(
        item: Item,
        category: Category,
        priority: Priority,
        targetDate: LocalDate?,
        estimatedDuration: Duration,
        travelBefore: Duration? = null,
        returnAfter: Duration? = null,
        breakAfter: Duration? = null,
        endSound: Boolean = item.endSound,
        extras: ItemExtras = ItemExtras.of(item),
        subtasks: List<SubtaskDraft>? = null,
        folded: Collection<String> = emptyList(),
    ) {
        subtasks?.let { subtaskRepository.save(item.id, it) }
        itemDao.retireFolded(folded, clock.now(), item.id)
        update(
            item.concretized(
                category = category,
                priority = priority,
                // Enforced here as well as in the form: the rule is about the
                // ban clock, and a form is not the place a rule is kept.
                targetDate = item.cappedUnlock(targetDate),
                estimatedDuration = estimatedDuration,
                travelBefore = travelBefore,
                returnAfter = returnAfter,
                breakAfter = breakAfter,
                endSound = endSound,
            ).withExtras(extras),
        )
    }

    /**
     * Fills in what a bare recurring note was missing, and lays it down.
     *
     * Several weekdays become several definitions — see [rulesForWeekdays] — so
     * the note that was one row can leave as two or three. The one that already
     * exists is updated rather than replaced, which keeps any blocks that somehow
     * point at it, and the rest are copies with fresh ids.
     *
     * It leaves the Sammelliste for `Stage.DAY`, where recurring definitions
     * live, and `enteredCollectionAt` is cleared with it: the waiting window
     * measures hoarding, and this is no longer being hoarded.
     */
    suspend fun concretizeRecurring(
        item: Item,
        category: Category?,
        weekdays: Set<DayOfWeek>,
        startTime: LocalTime,
        duration: Duration,
        travelBefore: Duration? = null,
        returnAfter: Duration? = null,
        breakAfter: Duration? = null,
        endSound: Boolean = item.endSound,
        extras: ItemExtras = ItemExtras.of(item),
        growth: GrowthSetting? = null,
        subtasks: List<SubtaskDraft>? = null,
        folded: Collection<String> = emptyList(),
        /** Hours of their own for single weekdays; see `rulesWithTimes`. */
        startTimes: Map<DayOfWeek, LocalTime> = emptyMap(),
    ) {
        val timed = rulesWithTimes(extras.rhythm ?: Rhythm.Weekly, weekdays, startTime, startTimes)
        if (timed.isEmpty()) return

        val now = clock.now()
        val base = item.copy(
            stage = Stage.DAY,
            category = category,
            startTime = startTime,
            estimatedDuration = duration,
            travelBefore = travelBefore,
            returnAfter = returnAfter,
            breakAfter = breakAfter,
            endSound = endSound,
            enteredCollectionAt = null,
            updatedAt = now,
        )
            .withExtras(extras)
            // Last, because for a growth task the length belongs to growing
            // rather than to the form above it.
            .withGrowth(growth)
            .withBufferAdded()
        val (firstRule, firstStart) = timed.first()
        val written = listOf(base.copy(recurrenceRule = firstRule, startTime = firstStart)) +
            timed.drop(1).map { (rule, start) ->
                base.copy(
                    id = UUID.randomUUID().toString(),
                    recurrenceRule = rule,
                    startTime = start,
                    createdAt = now,
                )
            }
        itemDao.upsertAll(written)
        // Every weekday's row gets the same steps: the standing schedule groups a
        // task by its attributes, so two rows with different lists would start
        // showing up as two tasks.
        subtasks?.let { drafts -> written.forEach { subtaskRepository.save(it.id, drafts) } }
        itemDao.retireFolded(folded, now, written.first().id)
    }

    /** Weekly goals of an earlier cycle that are still in flight. */
    fun observeUnfinishedWeekGoals(cycleStart: LocalDate): Flow<List<Item>> =
        itemDao.observeUnfinishedWeekGoals(cycleStart)

    /**
     * Takes a ToDo on as a goal of the cycle beginning [cycleStart].
     *
     * The stamp is what lets the next cycle ask what this one committed to: the
     * week list itself empties as soon as things are planned into days.
     *
     * **Every way into the week goes through here or [moveTo].** A card that is not
     * concretized cannot be a week goal (see `weekStageOf`); it stays in the
     * Sammelliste instead of being written into the week unplannable.
     */
    suspend fun takeIntoWeek(item: Item, cycleStart: LocalDate) {
        val now = clock.now()
        val stage = weekStageOf(item)
        itemDao.upsert(
            item.copy(
                stage = stage,
                weekStartedOn = cycleStart.takeIf { stage == Stage.WEEK },
                enteredCollectionAt = item.enteredCollectionAt ?: now.takeIf { stage == Stage.COLLECTION },
                updatedAt = now,
            ),
        )
    }

    /**
     * Retires one-shot ToDos whose occurrence on [date] was completed.
     *
     * Stage.DONE was documented as the stage that takes them out of the active
     * lists but nothing ever set it — completion lives on the block. The week-goal
     * gate needs to know an item is finished, so this closes that gap where it
     * belongs: at settlement, the moment the day is accounted for.
     */
    suspend fun retireCompletedTodos(date: LocalDate) {
        val now = clock.now()
        val done = itemDao.findCompletedTodosOn(date)
            .map { it.copy(stage = Stage.DONE, completedAt = it.completedAt ?: now, updatedAt = now) }
        if (done.isNotEmpty()) itemDao.upsertAll(done)
    }

    /**
     * Stages an item forward. Re-entering the Sammelliste on purpose restarts the
     * timeout clock, which is what makes a deliberately deferred ToDo safe from the ban.
     *
     * An unfinished card asked for the week lands in the Sammelliste instead (see
     * [weekStageOf]), and that fallback must not restart the clock: a card that returns
     * to the Sammelliste keeps its `enteredCollectionAt`, so the Sperrliste cannot be dodged.
     */
    suspend fun moveTo(item: Item, stage: Stage) {
        val now = clock.now()
        // Asking for the week with a card that is not finished lands it in the Sammelliste.
        val target = if (stage == Stage.WEEK) weekStageOf(item) else stage
        val fallback = stage == Stage.WEEK && target == Stage.COLLECTION
        itemDao.upsert(
            item.copy(
                stage = target,
                enteredCollectionAt = when {
                    fallback -> item.enteredCollectionAt ?: now
                    target == Stage.COLLECTION -> now
                    else -> item.enteredCollectionAt
                },
                // Handing it back gives up the commitment, so it stops counting
                // against the next cycle's gate.
                weekStartedOn = if (target == Stage.COLLECTION) null else item.weekStartedOn,
                updatedAt = now,
            ),
        )
    }

    /**
     * Moves every ToDo that overstayed the Sammelliste onto the Sperrliste.
     * Runs as part of the planning phases. Returns how many were banned.
     */
    suspend fun sweepStaleCollectionItems(): Int {
        val now = clock.now()
        val windows = collectionWindows.first()
        val stale = itemDao
            .findStaleCollectionItems(collectionTimeoutThreshold(now, timeZone, windows))
            .filter { it.isStaleInCollection(now, timeZone, windows) }
        if (stale.isEmpty()) return 0
        itemDao.upsertAll(stale.map { it.lockedForSperrliste(now, timeZone) })
        return stale.size
    }
}
