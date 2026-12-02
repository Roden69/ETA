package com.example.eta.data.repository

import com.example.eta.data.local.BlockWithItem
import com.example.eta.data.local.ItemDao
import com.example.eta.data.local.PlannedBlockDao
import com.example.eta.domain.model.Item
import com.example.eta.domain.model.Stage
import com.example.eta.domain.model.Subtask
import com.example.eta.domain.planning.weekStageOf
import com.example.eta.domain.subtask.remainderDuration
import com.example.eta.domain.reevaluation.DiscardConsequence
import com.example.eta.domain.reevaluation.consequenceOf
import com.example.eta.domain.reevaluation.returnedToCollection
import kotlin.time.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

/**
 * Step 1 of the Tägliche Reevaluation: settling what did and did not happen.
 *
 * Spans items and blocks, which is why it sits beside the two repositories rather
 * than inside either of them.
 */
class DayClosingService(
    private val itemDao: ItemDao,
    private val blockDao: PlannedBlockDao,
    private val subtaskRepository: SubtaskRepository,
    private val clock: Clock = Clock.System,
    private val timeZone: TimeZone = TimeZone.currentSystemDefault(),
) {

    /** Everything on [date] that was neither completed nor already dropped. */
    suspend fun openBlocks(date: LocalDate): List<BlockWithItem> =
        blockDao.findOpenForDateWithItems(date)

    /**
     * Drops an occurrence and applies the consequence for its item. Returns what
     * happened so the caller knows whether to offer a catch-up.
     */
    suspend fun discard(entry: BlockWithItem): DiscardConsequence {
        val now = clock.now()
        blockDao.upsert(entry.block.copy(discardedAt = now, updatedAt = now))

        val consequence = consequenceOf(entry.item)
        if (consequence == DiscardConsequence.RETURN_TO_COLLECTION) {
            itemDao.upsert(entry.item.returnedToCollection(now))
        }
        return consequence
    }

    /**
     * Creates the "Nachholen von …" ToDo for a dropped recurring occurrence, in the
     * Sammelliste. Used where a block is called off by the calendar.
     *
     * Deliberately skips the Sperrliste check: this follows from a commitment the
     * user still holds, not from a fresh idea being hoarded. Idempotent — a block
     * that already spawned a catch-up returns that one instead of a second.
     */
    suspend fun makeUp(entry: BlockWithItem): Item {
        entry.block.makeUpItemId?.let { existingId ->
            itemDao.findById(existingId)?.let { return it }
        }

        val now = clock.now()
        val makeUp = Item.newMakeUpTodo(entry.item, now)
        itemDao.upsert(makeUp)
        linkMakeUp(entry, makeUp, now)
        return makeUp
    }

    /**
     * The evening's "Nachholen": puts what was missed into the week list, so
     * tomorrow's planning can take it up.
     *
     * The one-off ToDo is the same card going from the Sammelliste back into the week,
     * stamped with the running cycle, so a card nobody plans is still an open goal of
     * the next week. A standing task is never offered this. A card that is not
     * concretized cannot be a week goal and waits in the Sammelliste instead (see
     * `weekStageOf`). Same Sperrliste exemption and the same idempotence as [makeUp].
     */
    suspend fun makeUpIntoWeek(entry: BlockWithItem): Item {
        entry.block.makeUpItemId?.let { existingId ->
            itemDao.findById(existingId)?.let { return it }
        }

        val now = clock.now()
        val card = itemDao.findById(entry.item.id) ?: entry.item
        val stage = weekStageOf(card)
        val ready = card.copy(
            stage = stage,
            weekStartedOn = clock.todayIn(timeZone).takeIf { stage == Stage.WEEK },
            enteredCollectionAt = card.enteredCollectionAt ?: now.takeIf { stage == Stage.COLLECTION },
            updatedAt = now,
        )
        itemDao.upsert(ready)
        linkMakeUp(entry, ready, now)
        return ready
    }

    /**
     * Records which card answers the dropped [entry].
     *
     * The offer holds the block as it was before the drop; writing that copy back
     * would open the dropped occurrence again, so the row is read afresh.
     */
    private suspend fun linkMakeUp(entry: BlockWithItem, card: Item, now: kotlin.time.Instant) {
        val current = blockDao.findById(entry.block.id) ?: entry.block
        blockDao.upsert(current.copy(makeUpItemId = card.id, updatedAt = now))
    }

    /**
     * Carries a group's unfinished steps over into a new group in the week list.
     *
     * Shares `makeUpItemId` with [makeUp], and that is the point rather than thrift:
     * for a recurring task this **replaces** the catch-up, so the two can never both
     * stand against one block, and the same column makes it idempotent — a second
     * tap returns the card that already exists.
     *
     * [open] are the steps still unticked and [total] how many there were, which is
     * what the length is a share of. The Sperrliste is not consulted, for the reason
     * a catch-up does not consult it either: this follows from work already begun.
     */
    suspend fun carryOverSubtasks(
        entry: BlockWithItem,
        open: List<Subtask>,
        total: Int,
        today: LocalDate,
    ): Item {
        entry.block.makeUpItemId?.let { existingId ->
            itemDao.findById(existingId)?.let { return it }
        }

        val now = clock.now()
        val group = Item.remainderGroup(
            of = entry.item,
            duration = remainderDuration(entry.block.effectiveDuration, open.size, total),
            today = today,
            now = now,
        )
        itemDao.upsert(group)
        subtaskRepository.copy(open, group.id)
        val current = blockDao.findById(entry.block.id) ?: entry.block
        blockDao.upsert(current.copy(makeUpItemId = group.id, updatedAt = now))
        return group
    }
}
