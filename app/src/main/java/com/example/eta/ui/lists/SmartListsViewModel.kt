package com.example.eta.ui.lists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.eta.alarm.TaskStartCoordinator
import com.example.eta.data.local.BlockWithItem
import com.example.eta.data.repository.ItemRepository
import com.example.eta.data.repository.PlanRepository
import com.example.eta.data.repository.RecurringEdit
import com.example.eta.data.repository.RecurringTaskService
import com.example.eta.data.repository.ReevaluationService
import com.example.eta.data.repository.ScheduleMaintenance
import com.example.eta.data.repository.SetupRepository
import com.example.eta.data.repository.SubtaskRepository
import com.example.eta.data.repository.AddItemResult
import com.example.eta.data.repository.WeekPlanningService
import com.example.eta.domain.model.withExtras
import com.example.eta.ui.attributes.toEdit
import com.example.eta.ui.format.formatLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import com.example.eta.domain.model.BlockOrigin
import com.example.eta.domain.model.Category
import com.example.eta.domain.model.Item
import com.example.eta.domain.model.ItemType
import com.example.eta.domain.model.PlannedBlock
import com.example.eta.domain.model.Stage
import com.example.eta.domain.model.Subtask
import com.example.eta.domain.planning.MINUTES_PER_DAY
import com.example.eta.domain.planning.minuteToLocalTime
import com.example.eta.domain.recurrence.RecurringGroup
import com.example.eta.domain.recurrence.groupRecurring
import com.example.eta.domain.setup.UserSetup
import com.example.eta.domain.staging.daysUntilBan
import com.example.eta.domain.staging.CollectionWindows
import com.example.eta.domain.chain.isOfferedFollowUp
import com.example.eta.domain.chain.isWaitingFollowUp
import com.example.eta.ui.attributes.RecurringAttributes
import com.example.eta.ui.attributes.TodoAttributes
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant
import kotlinx.coroutines.flow.SharingStarted
import com.example.eta.domain.subtask.SubtaskDraft
import com.example.eta.domain.subtask.drafts
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn

/** A Sammelliste entry with how long it has left before the ban. */
data class CollectionEntry(
    val item: Item,
    val daysLeft: Int?,
    val predecessorName: String? = null,
)

/** A banned ToDo and the day it may be written down again. */
data class LockedEntry(
    val item: Item,
    val until: LocalDate?,
)

/** One line of the Erfolgsliste: name, date and time, as `Konzept.md` asks. */
data class DoneEntry(
    val name: String,
    val at: LocalDateTime,
)

data class SmartListsUiState(
    val today: LocalDate,
    val tomorrow: LocalDate,
    val locked: List<LockedEntry> = emptyList(),
    /** The Sammelliste without its recurring notes — those are [incompleteRecurring]. */
    val collection: List<CollectionEntry> = emptyList(),
    /**
     * Recurring notes still in the Sammelliste. Shown at the top of the
     * Wiederkehrend box rather than in the Sammelliste, above the Wochenschema, so
     * that finishing one happens with the free hours of the week in view.
     */
    val incompleteRecurring: List<CollectionEntry> = emptyList(),
    /** Follow-ups their predecessor has released: due now, offered for the week. */
    val offered: List<Item> = emptyList(),
    val week: List<Item> = emptyList(),
    val todayBlocks: List<BlockWithItem> = emptyList(),
    val tomorrowBlocks: List<BlockWithItem> = emptyList(),
    /** The "Liste für Morgen" only exists once tomorrow's plan is confirmed. */
    val tomorrowConfirmed: Boolean = false,
    val done: List<DoneEntry> = emptyList(),
    /** Calendar appointments on days that have not come yet. */
    val upcoming: List<BlockWithItem> = emptyList(),
    /** The standing schedule, one entry per task rather than per weekday. */
    val recurring: List<RecurringGroup> = emptyList(),
    /** Every live recurring definition, which is what an overlap is checked against. */
    val definitions: List<Item> = emptyList(),
    /** The steps inside each card that has any, by item id. */
    val subtasks: Map<String, List<Subtask>> = emptyMap(),
    /** ToDos a group can swallow as steps: the week's goals and the backlog. */
    val foldable: List<Item> = emptyList(),
)

/**
 * The "Smart toDos" tab: the six lists, side by side.
 *
 * Read-only about **placement**, which is the part that matters: every one of
 * these lists is the result of a phase — the Sperrliste of the weekly sweep, the
 * Wochenliste of the weekly planning, the Tagesliste of the day planner — so
 * moving a card from here would be a second route around the rules those phases
 * enforce, and there is still no way to do it.
 *
 * The *attributes* of a definition are a different matter. A wrong duration or
 * priority is a typo, and making the user run a whole planning phase to correct
 * one is the tail wagging the dog — so [saveTodo], [saveRecurring] and [delete]
 * exist, and the screen offers them on the Sammelliste and the Wochenliste alone.
 *
 * [completeEarly] is the one exception to the placement rule, and a deliberate
 * one: it does lay a block down. Saying a card is done is not moving it between
 * lists to be dealt with later — it is the end of it, and the Erfolgsliste can
 * only be reached through a completed occurrence.
 */
class SmartListsViewModel(
    private val itemRepository: ItemRepository,
    private val planRepository: PlanRepository,
    private val scheduleMaintenance: ScheduleMaintenance,
    private val recurringTaskService: RecurringTaskService,
    private val taskStartCoordinator: TaskStartCoordinator,
    private val reevaluationService: ReevaluationService,
    private val subtaskRepository: SubtaskRepository,
    private val setupRepository: SetupRepository,
    private val weekPlanningService: WeekPlanningService,
    private val clock: Clock = Clock.System,
    private val timeZone: TimeZone = TimeZone.currentSystemDefault(),
) : ViewModel() {

    val today: LocalDate = clock.todayIn(timeZone)
    private val tomorrow: LocalDate = today.plus(DatePeriod(days = 1))

    private val stages = combine(
        itemRepository.observeStage(Stage.LOCKED),
        itemRepository.observeStage(Stage.COLLECTION),
        itemRepository.observeStage(Stage.WEEK),
        itemRepository.observeFollowUpPredecessorNames(),
        setupRepository.observe(),
    ) { locked, collection, week, predecessors, setup ->
        // Each card counts down its own priority's window, so the stored windows are
        // needed here as well as in the sweep.
        val windows = setup?.collectionWindows ?: CollectionWindows.DEFAULT
        Triple(
            locked.map { LockedEntry(it, it.lockedUntil?.toLocalDateTime(timeZone)?.date) },
            collection.map {
                CollectionEntry(
                    item = it,
                    daysLeft = it.daysUntilBan(clock.now(), timeZone, windows),
                    predecessorName = it.followUpOfId?.let(predecessors::get),
                )
            },
            week,
        )
    }

    private val days = combine(
        planRepository.observeDay(today),
        planRepository.observeDay(tomorrow),
        planRepository.observeDayPlan(tomorrow),
        planRepository.observeErfolgsliste(),
        // Strictly after today: an appointment today is in the Tagesliste, and
        // one tomorrow in the Liste für Morgen once that is confirmed. This
        // list is for the ones no other list on this screen can reach.
        planRepository.observeUpcomingAppointments(today),
    ) { todayBlocks, tomorrowBlocks, dayPlan, done, upcoming ->
        DayLists(
            todayBlocks = todayBlocks,
            tomorrowBlocks = tomorrowBlocks,
            confirmed = dayPlan?.isConfirmed == true,
            done = done.mapNotNull { entry ->
                entry.block.completedAt?.let {
                    DoneEntry(entry.item.name, it.toLocalDateTime(timeZone))
                }
            },
            upcoming = upcoming,
        )
    }

    /** The setup's answers, for the night the Wochenschema books. */
    /** The morning routine's steps — see `SetupRepository.saveMorningSteps`. */
    val morningSteps: StateFlow<List<SubtaskDraft>> = setupRepository.observeMorningSteps()
        .map { it.drafts() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Whether there is a morning routine to hold steps; the dialog shows the editor only then. */
    val morningRoutineOn: StateFlow<Boolean> = setupRepository.observeMorningRoutineOn()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /**
     * Writes the steps. The editor is only offered while a routine exists, so the
     * false answer of the repository is not reachable from here.
     */
    fun saveMorningSteps(steps: List<SubtaskDraft>) {
        viewModelScope.launch { setupRepository.saveMorningSteps(steps) }
    }

    val setup: StateFlow<UserSetup?> = setupRepository.observe().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null,
    )

    val uiState: StateFlow<SmartListsUiState> = combine(
        stages,
        days,
        recurringTaskService.observeDefinitions(),
        subtaskRepository.observeByItem(),
        itemRepository.observeFoldCandidates(),
    ) { staged, dayLists, definitions, subtasks, foldable ->
        SmartListsUiState(
            subtasks = subtasks,
            foldable = foldable,
            recurring = groupRecurring(definitions),
            definitions = definitions,
            today = today,
            tomorrow = tomorrow,
            locked = staged.first,
            collection = staged.second.filter { it.item.type != ItemType.RECURRING },
            incompleteRecurring = staged.second.filter { it.item.type == ItemType.RECURRING },
            offered = staged.second.map { it.item }.filter { it.isOfferedFollowUp() },
            week = staged.third,
            todayBlocks = dayLists.todayBlocks,
            tomorrowBlocks = dayLists.tomorrowBlocks,
            tomorrowConfirmed = dayLists.confirmed,
            done = dayLists.done,
            upcoming = dayLists.upcoming,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SmartListsUiState(today = today, tomorrow = tomorrow),
    )

    private val _notice = MutableStateFlow<String?>(null)

    /** Something a creation has to say back: a ban that vetoed it, or where it landed instead. */
    val notice: StateFlow<String?> = _notice.asStateFlow()

    fun dismissNotice() {
        _notice.value = null
    }

    /**
     * A ToDo made by holding a list down — the Sammelliste, or with [intoWeek] the
     * Wochenliste.
     *
     * **Not a way round the two rules those lists have.** The Sperrliste can veto
     * the name, exactly as it can everywhere else a card is made. And a card for
     * the week is taken on through `takeIntoWeek`, the weekly planning's own
     * call, under that phase's own gate: while goals of an earlier cycle are
     * still lying in the week list, nothing new joins them — the card is kept,
     * in the Sammelliste, and the notice says why. A shortcut to the week that
     * skipped the gate would make the gate optional.
     */
    fun createTodo(
        name: String,
        note: String?,
        attributes: TodoAttributes,
        intoWeek: Boolean,
        onAdded: () -> Unit = {},
    ) {
        viewModelScope.launch {
            val now = clock.now()
            val result = itemRepository.add(
                Item.newTodo(
                    name = name,
                    category = attributes.category,
                    priority = attributes.priority,
                    targetDate = attributes.unlockFrom,
                    estimatedDuration = attributes.duration,
                    now = now,
                ).copy(
                    note = note,
                    travelBefore = attributes.travelBefore,
                    returnAfter = attributes.returnAfter,
                    breakAfter = attributes.breakAfter,
                    endSound = attributes.endSound,
                ).withExtras(attributes.extras),
                subtasks = attributes.subtasks,
                folded = attributes.foldedItemIds,
                followUps = attributes.followUps,
            )
            when (result) {
                is AddItemResult.BlockedByLock -> {
                    val blockedName = result.lockedName ?: name
                    val until = result.lockedUntil.toLocalDateTime(timeZone).date.formatLong()
                    _notice.value = "»$blockedName« steht auf der Sperrliste und kann erst ab " +
                        "$until wieder notiert werden. Die Aufgabe und ihre Folgeaufgaben wurden nicht gespeichert."
                }

                is AddItemResult.Added -> {
                    onAdded()
                    if (intoWeek) {
                        val cycleStart = weekPlanningService.cycleStart()
                        val owed = itemRepository.observeUnfinishedWeekGoals(cycleStart).first()
                        if (owed.isEmpty()) {
                            itemRepository.takeIntoWeek(result.item, cycleStart)
                        } else {
                            _notice.value = "»$name« liegt in der Sammelliste. In der Wochenliste " +
                                (if (owed.size == 1) "wartet noch ein Ziel" else "warten noch ${owed.size} Ziele") +
                                " aus der letzten Woche. Die Wochenplanung zeigt sie oben in der " +
                                "Sammelliste: übernehmen oder zurückgeben, dann nimmt die Woche Neues auf."
                        }
                    }
                }
            }
        }
    }

    /**
     * Takes an offered follow-up into the week — the step that is due now. Same gate
     * as every other way into the week: while goals of an earlier cycle are open, it
     * stays in the Sammelliste and the notice says why.
     */
    fun takeOfferedIntoWeek(item: Item) {
        viewModelScope.launch {
            // A step that was never filled in cannot be a week goal; the editor answers it.
            if (!item.isConcretized) {
                _notice.value = "»${item.name}« ist noch unvollständig. Bitte zuerst über Bearbeiten " +
                    "Kategorie, Priorität und Dauer eintragen — dann kann es in die Woche."
                return@launch
            }
            val cycleStart = weekPlanningService.cycleStart()
            val owed = itemRepository.observeUnfinishedWeekGoals(cycleStart).first()
            if (owed.isEmpty()) {
                itemRepository.takeIntoWeek(item, cycleStart)
            } else {
                _notice.value = "»${item.name}« ist jetzt dran, bleibt aber in der Sammelliste. " +
                    (if (owed.size == 1) "Erst das offene Ziel" else "Erst die ${owed.size} offenen Ziele") +
                    " aus der letzten Woche verplanen oder zurückgeben — sie stehen oben in der " +
                    "Sammelliste der Wochenplanung."
            }
        }
    }

    /** A standing task made by holding the Wiederkehrend box down; laid down at once. */
    fun createRecurring(name: String, note: String?, attributes: RecurringAttributes) {
        if (attributes.weekdays.isEmpty()) return
        viewModelScope.launch {
            recurringTaskService.createGroup(attributes.toEdit(name, note))
            taskStartCoordinator.reschedule()
        }
    }

    /**
     * Saves a ToDo's attributes.
     *
     * Nothing here touches the stage or any block — but it does finish the card:
     * the shared form cannot express "no category", so an entry that was
     * `unvollständig` before is `isConcretized` after.
     */
    fun saveTodo(
        item: Item,
        name: String,
        note: String?,
        attributes: TodoAttributes,
        onSaved: () -> Unit = {},
    ) {
        viewModelScope.launch {
            // Asked before anything is saved: a refused step must not leave the other
            // edits half written, and the form stays open with what was typed.
            itemRepository.lockedFollowUp(attributes.followUps)?.let { blocked ->
                val until = blocked.lockedUntil.toLocalDateTime(timeZone).date.formatLong()
                _notice.value = "»${blocked.lockedName}« steht auf der Sperrliste und kann erst ab " +
                    "$until wieder notiert werden. Die Änderungen wurden nicht gespeichert."
                return@launch
            }
            val now = clock.now()
            val renamed = if (name != item.name) item.renamed(name, now) else item
            // The evening step's own call, so a card finished here is finished by
            // the same rules — and comes out `isConcretized` either way.
            itemRepository.concretize(
                item = renamed.copy(note = note),
                category = attributes.category,
                priority = attributes.priority,
                targetDate = attributes.unlockFrom,
                estimatedDuration = attributes.duration,
                travelBefore = attributes.travelBefore,
                returnAfter = attributes.returnAfter,
                breakAfter = attributes.breakAfter,
                endSound = attributes.endSound,
                extras = attributes.extras,
                subtasks = attributes.subtasks,
                folded = attributes.foldedItemIds,
            )
            // After the save, read fresh by id: the steps inherit the attributes just saved.
            if (attributes.followUps.any { it.isNotBlank() }) {
                itemRepository.appendFollowUps(item.id, attributes.followUps)
            }
            onSaved()
        }
    }

    /**
     * Finishes a recurring note, through the evening step's own call.
     *
     * The visible consequence is that the entry leaves the Sammelliste: several
     * weekdays become several definitions in `Stage.DAY`, `enteredCollectionAt` is
     * cleared — the one-month clock has nothing left to measure — and the
     * occurrences are laid down at once, or the task would exist without a single
     * one while the user is looking at the screen that just said it was done.
     *
     * Nothing needs clearing up first: a definition without a rule lays down no
     * block, so a card reaching this point has no occurrences to go stale.
     */
    fun saveRecurring(item: Item, name: String, note: String?, attributes: RecurringAttributes) {
        if (attributes.weekdays.isEmpty()) return
        viewModelScope.launch {
            val now = clock.now()
            val renamed = if (name != item.name) item.renamed(name, now) else item
            itemRepository.concretizeRecurring(
                item = renamed.copy(note = note),
                category = attributes.category,
                weekdays = attributes.weekdays,
                startTime = attributes.startTime,
                duration = attributes.duration,
                travelBefore = attributes.travelBefore,
                returnAfter = attributes.returnAfter,
                breakAfter = attributes.breakAfter,
                endSound = attributes.endSound,
                extras = attributes.extras,
                growth = attributes.growth,
                subtasks = attributes.subtasks,
                folded = attributes.foldedItemIds,
                startTimes = attributes.ownStartTimes,
            )
            scheduleMaintenance.topUp()
            taskStartCoordinator.reschedule()
        }
    }

    /**
     * Saves an edited standing task.
     *
     * Occurrences on the confirmed days — today, and tomorrow once its plan is
     * confirmed — stay as they are; everything after is laid down again from the
     * new answers. See [RecurringTaskService].
     */
    fun saveRecurringGroup(
        group: RecurringGroup,
        name: String,
        note: String?,
        attributes: RecurringAttributes,
    ) {
        if (attributes.weekdays.isEmpty()) return
        viewModelScope.launch {
            recurringTaskService.saveGroup(
                ids = group.ids,
                edit = attributes.toEdit(name, note),
            )
            taskStartCoordinator.reschedule()
        }
    }

    /** Ends a standing task; past occurrences stay in the Erfolgsliste. */
    fun endRecurringGroup(group: RecurringGroup) {
        viewModelScope.launch {
            recurringTaskService.endGroup(group.ids)
            taskStartCoordinator.reschedule()
        }
    }

    /**
     * Finishing a card ahead of its plan.
     *
     * The Erfolgsliste is the view over **completed blocks**, never over items in
     * `Stage.DONE` — so ticking a card off from a list it has not been planned
     * into means giving it an occurrence to be completed. It gets one on today,
     * starting now, as long as the item says it is; a card that has never been
     * concretized says nothing about its length and so gets a block of no length,
     * which is the honest figure to earn points on.
     *
     * A card that *does* already stand on today is checked off where it stands,
     * margins and hour intact, rather than being given a second occurrence —
     * which the unique index on (itemId, date) would refuse anyway. One that was
     * called off is un-called-off in the same breath: saying it is done is the
     * later statement, and the two cannot both hold.
     *
     * Points are deliberately not credited here. `ReevaluationService` is the only
     * thing that writes `HARVEST` rows, and this block is harvested with the rest
     * of the day in the evening — the dialog says so before it happens.
     */
    fun completeEarly(item: Item, category: Category, duration: Duration) {
        // A follow-up waiting for its predecessor cannot be done ahead of it: that
        // would release the next one while the first is still open.
        if (item.isWaitingFollowUp()) return
        viewModelScope.launch {
            val now = clock.now()
            // Written back before anything else: for a card that was never filled
            // in these are the two answers that decide the yield, and `yieldOf`
            // reads the category off the item rather than off the block.
            val answered = item.copy(
                category = category,
                estimatedDuration = duration,
                updatedAt = now,
            )
            if (answered != item) itemRepository.update(answered)

            val existing = planRepository.findDay(today)
                .firstOrNull { it.block.itemId == item.id }
                ?.block
            val block = existing?.copy(
                completedAt = now,
                // The cancellation is withdrawn with it; a block cannot be both.
                discardedAt = null,
                forceMajeure = null,
                updatedAt = now,
            ) ?: PlannedBlock(
                itemId = item.id,
                date = today,
                start = minuteToLocalTime(startOfEarlyBlock(now, duration)),
                plannedDuration = duration,
                // Placed by hand, by the user, on the day — the same origin a card
                // dropped onto the planner gets.
                origin = BlockOrigin.DRAGGED,
                completedAt = now,
                createdAt = now,
                updatedAt = now,
            )
            planRepository.addBlock(block)
            planRepository.finishFollowUpsOf(item.id)
            // What the evening would have done anyway: a one-shot ToDo whose
            // occurrence is done leaves the active lists.
            itemRepository.retireCompletedTodos(today)
            // And if the evening has already been and gone, the harvest has to be
            // carried to the ledger here — it is not coming round again.
            reevaluationService.harvestLate(BlockWithItem(block = block, item = answered))
        }
    }

    /** Whether tonight's settlement will still pick up what is ticked off now. */
    val todaySettled: StateFlow<Boolean> = planRepository.observeDayPlan(today)
        .map { it?.isSettled == true }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = false,
        )

    /**
     * Where a block made on the spot begins: now, pulled back far enough that it
     * still ends inside the day.
     *
     * A block running past midnight is not a thing the timeline can draw, and a
     * long task ticked off late in the evening would ask for one.
     */
    private fun startOfEarlyBlock(now: Instant, duration: Duration): Int {
        val time = now.toLocalDateTime(timeZone).time
        val minutes = duration.inWholeMinutes.toInt()
        val latest = (MINUTES_PER_DAY - minutes).coerceAtLeast(0)
        return (time.hour * 60 + time.minute).coerceAtMost(latest)
    }

    /**
     * Throws a definition away for good.
     *
     * `planned_blocks` cascades on delete, so this takes its occurrences with it —
     * including completed ones, which leave the Erfolgsliste. That is what
     * "löschen" has to mean for a definition, and the dialog asks twice before
     * calling it.
     */
    fun delete(item: Item) {
        viewModelScope.launch { itemRepository.delete(item) }
    }

    /**
     * Hands a Wochenliste card back to the Sammelliste: the same call the weekly
     * planning's "Zurück in die Sammelliste" makes, so the Sperrliste clock behaves
     * exactly as it does there (see [ItemRepository.moveTo]).
     */
    fun returnToCollection(item: Item) {
        viewModelScope.launch { itemRepository.moveTo(item, Stage.COLLECTION) }
    }

    private data class DayLists(
        val todayBlocks: List<BlockWithItem>,
        val tomorrowBlocks: List<BlockWithItem>,
        val confirmed: Boolean,
        val done: List<DoneEntry>,
        val upcoming: List<BlockWithItem>,
    )
}
