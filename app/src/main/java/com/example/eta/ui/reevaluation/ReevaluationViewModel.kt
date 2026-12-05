package com.example.eta.ui.reevaluation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.eta.data.local.BlockWithItem
import com.example.eta.data.repository.DayClosingService
import com.example.eta.alarm.TaskStartCoordinator
import com.example.eta.data.repository.ItemRepository
import com.example.eta.data.repository.PlanRepository
import com.example.eta.data.repository.SubtaskRepository
import com.example.eta.data.repository.RecurringTaskService
import com.example.eta.data.repository.ReevaluationService
import com.example.eta.data.repository.RewardOutlook
import com.example.eta.domain.growth.timerBufferOrZero
import com.example.eta.domain.model.Contract
import com.example.eta.domain.planning.fullTimerGoal
import com.example.eta.domain.planning.timerBilled
import com.example.eta.domain.planning.timerPaused
import com.example.eta.domain.planning.timerWasUsed
import com.example.eta.domain.model.Item
import com.example.eta.domain.model.Subtask
import com.example.eta.domain.reevaluation.ContractVerdict
import com.example.eta.domain.reevaluation.DailySettlement
import com.example.eta.domain.reevaluation.DiscardConsequence
import com.example.eta.domain.subtask.stillOpen
import com.example.eta.domain.recurrence.groupRecurring
import kotlin.time.Clock
import kotlin.time.Duration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import com.example.eta.ui.format.formatLong

/** The self-reflection questions, in the order `Tägliche Reevaluation.md` asks them. */
object JournalQuestions {
    const val WENT_WELL = "Was lief gut an dem Tag?"
    const val MISSING_RECURRING =
        "Ist dir eine wiederkehrende Aufgabe aufgefallen, die der Plan noch nicht berücksichtigt?"
    const val STRESS = "War der Tag stressig?"
    const val STRESS_FROM_PLAN = "War der Tag stressig wegen deines Plans?"
    const val PLAN_CHANGE = "Was könntest du am Plan anpassen?"

    /** Not a question: the note that marks an evening closed on a later day. */
    const val CAUGHT_UP = "Nachgeholt"
}

enum class StressLevel(val label: String) {
    SEHR("Sehr"),
    ETWAS("Etwas"),
    NICHT("Nicht"),
}

/** A recurring occurrence that was dropped and could be caught up. */
data class MakeUpOffer(
    val entry: BlockWithItem,
    val createdItem: Item? = null,
)

/**
 * A group whose day is over with steps still open.
 *
 * Read off the blocks rather than remembered from a gesture, so ticking the last
 * step off in the evening makes the question go away by itself. It is put for a
 * **finished** group as well as a dropped one: the task was called done, but three
 * of its four steps were not, and those three are what is worth carrying over.
 */
data class RemainderOffer(
    val entry: BlockWithItem,
    val open: List<Subtask>,
    val total: Int,
    val createdItem: Item? = null,
)

data class ReevaluationUiState(
    val date: LocalDate,
    val blocks: List<BlockWithItem> = emptyList(),
    val contracts: List<Contract> = emptyList(),
    val verdicts: Map<String, Boolean> = emptyMap(),
    /**
     * For a breach, whether the promise is taken up again anyway.
     *
     * Its own map rather than a third verdict value, because it answers a second
     * question that only exists once the first has been answered with "no" — and
     * letting the contract go is what happens if it is never asked.
     */
    val continuations: Map<String, Boolean> = emptyMap(),
    val recurringDefinitions: List<Item> = emptyList(),
    val makeUpOffers: List<MakeUpOffer> = emptyList(),
    /** Groups with steps still open, once their block has been answered. */
    val remainders: List<RemainderOffer> = emptyList(),
    /** The steps of every task, by item id, to be ticked off before the day is booked. */
    val steps: Map<String, List<Subtask>> = emptyMap(),
    /** The steps ticked off on [date], by block id. */
    val checkedSteps: Map<String, Set<String>> = emptyMap(),
    val preview: DailySettlement? = null,
    /**
     * What tonight would pour into the Belohn-o-mat. Null until it is known, and
     * a null head inside it means there is no reward to fill — and no page.
     */
    val rewards: RewardOutlook? = null,
    val settled: DailySettlement? = null,
    /** Booked by an earlier evening already: nothing is left to settle on this screen. */
    val alreadySettled: Boolean = false,
    /**
     * An earlier evening being caught up. Its contracts are not asked and not paid:
     * a promise is checked on its evening or not at all, and a late "kept" must not
     * credit it or move its last check back to an older day.
     */
    val catchUp: Boolean = false,
    val loading: Boolean = true,
) {
    /**
     * The answers as the settlement and the repository want them.
     *
     * One place rather than three: the preview, the booking and anything that
     * comes later all have to read the two maps the same way, and the defaults —
     * kept unless said otherwise, let go unless said otherwise — are the whole
     * meaning of a question left untouched.
     */
    fun toVerdicts(): List<ContractVerdict> = contracts.map { contract ->
        ContractVerdict(
            contract = contract,
            kept = verdicts[contract.id] ?: true,
            keepServing = continuations[contract.id] ?: false,
        )
    }
}

/**
 * The evening reevaluation.
 *
 * Its steps are worked through in order and only the last one writes: everything
 * before it can be revised, which is why the reward is previewed rather than
 * booked as each answer comes in.
 */
class ReevaluationViewModel(
    /** The day being closed: today on the evening, an earlier one when it is caught up. */
    val date: LocalDate,
    private val reevaluationService: ReevaluationService,
    private val planRepository: PlanRepository,
    private val itemRepository: ItemRepository,
    private val dayClosingService: DayClosingService,
    private val subtaskRepository: SubtaskRepository,
    private val recurringTaskService: RecurringTaskService,
    private val taskStartCoordinator: TaskStartCoordinator,
    private val clock: Clock = Clock.System,
    private val timeZone: TimeZone = TimeZone.currentSystemDefault(),
) : ViewModel() {

    private val catchUp: Boolean = date < clock.todayIn(timeZone)

    private val _state = MutableStateFlow(ReevaluationUiState(date = date, catchUp = catchUp))
    val uiState: StateFlow<ReevaluationUiState> = _state.asStateFlow()

    private val _journal = MutableStateFlow<Map<String, String>>(emptyMap())
    val journal: StateFlow<Map<String, String>> = _journal.asStateFlow()

    /** Set once settling has started; the screen is leaving from then on. */
    private var settling = false

    init {
        refresh()
    }

    private fun refresh() {
        viewModelScope.launch {
            val blocks = reevaluationService.blocksOf(date)
            val contracts = if (catchUp) emptyList() else reevaluationService.contractsAwaitingCheck(date)
            val steps = subtaskRepository.stepsByItem()
            val ticks = subtaskRepository.checkedByBlock(date)
            // A block that has been answered — done or dropped — with steps still
            // unticked. Derived here rather than latched when it happened, so the
            // offer disappears the moment the last step is ticked off.
            val remainders = blocks.mapNotNull { entry ->
                val all = steps[entry.item.id].orEmpty()
                if (all.isEmpty() || entry.block.isOpen) return@mapNotNull null
                val open = all.stillOpen(ticks[entry.block.id].orEmpty())
                if (open.isEmpty()) return@mapNotNull null
                RemainderOffer(
                    entry = entry,
                    open = open,
                    total = all.size,
                    createdItem = entry.block.makeUpItemId?.let { id ->
                        itemRepository.findById(id)
                    },
                )
            }
            val settledOnRecord = planRepository.findDayPlan(date)?.isSettled == true
            _state.update {
                it.copy(
                    blocks = blocks,
                    contracts = contracts,
                    remainders = remainders,
                    steps = steps,
                    checkedSteps = ticks,
                    alreadySettled = !settling && settledOnRecord,
                    // Unanswered contracts count as kept until said otherwise: the
                    // question is "did you keep it", and a breach is the exception.
                    // Answers already given survive — this runs again after every
                    // tick and every drop, and silently un-breaking a contract the
                    // user just admitted to would be the worst kind of quiet.
                    verdicts = contracts.associate { contract ->
                        contract.id to (it.verdicts[contract.id] ?: true)
                    },
                    recurringDefinitions = blocks
                        .map { entry -> entry.item }
                        .filter { item -> item.recurrenceRule != null }
                        .distinctBy { item -> item.id },
                    // A group carries its rest over instead of being caught up
                    // whole — the same column holds both, so they cannot coexist.
                    makeUpOffers = it.makeUpOffers.filterNot { offer ->
                        remainders.any { rest -> rest.entry.block.id == offer.entry.block.id }
                    },
                    loading = false,
                )
            }
            recomputePreview()
        }
    }

    private fun recomputePreview() {
        viewModelScope.launch {
            val state = _state.value
            _state.update {
                it.copy(
                    preview = reevaluationService.preview(date, state.toVerdicts()),
                    // Off the same blocks, so a tick taken back on the first
                    // page takes its points back out of the bar as well.
                    rewards = reevaluationService.previewRewards(date),
                )
            }
        }
    }

    fun toggleCompleted(entry: BlockWithItem) {
        viewModelScope.launch {
            if (entry.block.isCompleted) {
                planRepository.reopen(entry.block)
            } else if (entry.item.timerTask && entry.block.timerWasUsed) {
                // A Timer-Task whose timer was started and never ended: what it
                // counted is what the sitting was. One never started is taken at
                // its word, and the stepper under the row corrects it.
                val now = clock.now()
                val block = entry.block
                planRepository.complete(
                    block.timerPaused(now),
                    actualDuration = block.timerBilled(now, entry.item.timerBufferOrZero)
                        .takeIf { it < block.plannedDuration },
                )
            } else {
                planRepository.complete(entry.block)
            }
            refresh()
        }
    }

    /**
     * A Timer-Task whose timer was never started, ticked in the evening after
     * the screen has asked. [worked] is the time the user says was put in, or
     * null for all of it — stored as the dashboard stores it, so the increment
     * and the yield are decided by the one rule.
     */
    fun completeTimerByHand(entry: BlockWithItem, worked: Duration?) {
        viewModelScope.launch {
            val block = entry.block
            val buffer = entry.item.timerBufferOrZero
            val billed = worked
                ?.takeIf { it < block.fullTimerGoal(buffer) }
                ?.let { (it + buffer).coerceAtMost(block.plannedDuration) }
            planRepository.complete(block.copy(actualDuration = null), actualDuration = billed)
            refresh()
        }
    }

    fun setActualDuration(entry: BlockWithItem, duration: Duration) {
        viewModelScope.launch {
            planRepository.addBlock(
                entry.block.copy(
                    actualDuration = duration.coerceAtLeast(Duration.ZERO),
                    updatedAt = clock.now(),
                ),
            )
            refresh()
        }
    }

    /**
     * Consciously dropping an occurrence. A missed recurring one is offered as a
     * catch-up rather than being turned into one silently — the user still holds
     * the commitment, but they decide whether to reschedule it.
     */
    fun discard(entry: BlockWithItem) {
        viewModelScope.launch {
            val consequence = dayClosingService.discard(entry)
            // A ToDo went back to the Sammelliste on its own; "Nachholen" takes it on from there.
            // A standing task is asked nothing: its next occurrence comes by itself.
            if (consequence == DiscardConsequence.RETURN_TO_COLLECTION) {
                _state.update { it.copy(makeUpOffers = it.makeUpOffers + MakeUpOffer(entry)) }
            }
            refresh()
        }
    }

    /**
     * Marks a cancellation as beyond the user's control.
     *
     * The settlement is recomputed from the blocks, so the line simply is not
     * there any more — nothing is refunded, because nothing was booked yet.
     */
    fun excuse(entry: BlockWithItem, reason: String) {
        viewModelScope.launch {
            planRepository.excuse(entry.block, reason)
            refresh()
        }
    }

    /** A step ticked off, or taken back, in the evening; written at once like on the dashboard. */
    fun setSubtaskChecked(blockId: String, subtaskId: String, checked: Boolean) {
        viewModelScope.launch {
            subtaskRepository.setChecked(blockId, subtaskId, checked)
            refresh()
        }
    }

    fun checkAllSubtasks(blockId: String, subtaskIds: Collection<String>) {
        viewModelScope.launch {
            subtaskIds.forEach { subtaskRepository.setChecked(blockId, it, true) }
            refresh()
        }
    }

    fun makeUp(offer: MakeUpOffer) {
        viewModelScope.launch {
            val created = dayClosingService.makeUpIntoWeek(offer.entry)
            _state.update { state ->
                state.copy(
                    makeUpOffers = state.makeUpOffers.map {
                        if (it.entry.block.id == offer.entry.block.id) it.copy(createdItem = created) else it
                    },
                )
            }
        }
    }

    /**
     * "Reste übernehmen": the open steps become a group of their own in the week
     * list, ready to be planned.
     */
    fun carryOver(offer: RemainderOffer) {
        viewModelScope.launch {
            dayClosingService.carryOverSubtasks(
                entry = offer.entry,
                open = offer.open,
                total = offer.total,
                // The real today, not the evening being closed: a rest stamped with a
                // caught-up day would count as a goal of the last cycle and lock the week.
                today = clock.todayIn(timeZone),
            )
            refresh()
        }
    }

    fun dismissRemainder(offer: RemainderOffer) {
        _state.update { state ->
            state.copy(
                remainders = state.remainders
                    .filterNot { it.entry.block.id == offer.entry.block.id },
            )
        }
    }

    fun dismissMakeUp(offer: MakeUpOffer) {
        _state.update { state ->
            state.copy(makeUpOffers = state.makeUpOffers.filterNot { it.entry.block.id == offer.entry.block.id })
        }
    }

    fun setVerdict(contract: Contract, kept: Boolean) {
        _state.update { it.copy(verdicts = it.verdicts + (contract.id to kept)) }
        recomputePreview()
    }

    /**
     * The follow-up to a breach: hold the promise anyway, or let it go.
     *
     * Neither pays — a broken contract is broken — so the preview does not move
     * and is not recomputed. What it decides is whether the slot goes on holding
     * a contract that is still asked about every evening.
     */
    fun setContinuation(contract: Contract, keepServing: Boolean) {
        _state.update { it.copy(continuations = it.continuations + (contract.id to keepServing)) }
    }

    fun answer(question: String, answer: String) {
        _journal.update { it + (question to answer) }
    }

    /**
     * Ends a standing task the review found obsolete, as "Beenden" on the Listen tab
     * does: every weekday row of it is retired and its open occurrences ahead come off
     * the calendar. Retiring only the row that ran today would have left the task on
     * its other weekdays. [refresh] re-reads the blocks, so the row shows "Ausrangiert".
     */
    fun retireRecurring(item: Item) {
        viewModelScope.launch {
            val ids = groupRecurring(itemRepository.observeRecurringDefinitions().first())
                .firstOrNull { item.id in it.ids }
                ?.ids
                ?: setOf(item.id)
            recurringTaskService.endGroup(ids)
            taskStartCoordinator.reschedule()
            refresh()
        }
    }

    /** The one step that writes: verdicts, ledger rows and journal, in one go. */
    fun settle(onDone: () -> Unit) {
        // Set before the coroutine starts, so a second tap in the same frame, or a
        // screen reopened on a day that is already booked, cannot book it twice.
        if (settling || _state.value.settled != null || _state.value.alreadySettled) return
        settling = true
        viewModelScope.launch {
            val state = _state.value
            // A caught-up day says so in its journal, as the phrase route does: a
            // made-up evening is never indistinguishable from a lived one.
            val journal = if (catchUp) {
                _journal.value + (JournalQuestions.CAUGHT_UP to "Am ${clock.todayIn(timeZone).formatLong()} nachgeholt.")
            } else {
                _journal.value
            }
            val settlement = reevaluationService.settle(date, state.toVerdicts(), journal)
            _state.update { it.copy(settled = settlement) }
            onDone()
        }
    }
}
